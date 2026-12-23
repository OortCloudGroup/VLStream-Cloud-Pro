package com.ruoyi.vlstream.pro.iot.codec;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.iot.entity.IotProtocolCodec;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Shared uplink/downlink payload codec dispatcher: whenever a product has an enabled codec
 * matching the message direction (Lua, TAG_RULE, JSONPATH, or SANDBOX_SCRIPT), run it through
 * the unified Lua sandbox pipeline.
 */
@Service
@RequiredArgsConstructor
public class IotPayloadCodecDecoder {

    private final IotProtocolCodecMapper codecMapper;
    private final IotSandboxCodecRunner codecRunner;

    public static String normalizeDirection(String raw) {
        String d = StringUtils.upperCase(StringUtils.trimToEmpty(raw), Locale.ROOT);
        if ("UP".equals(d) || "UPLINK".equals(d) || "DECODE".equals(d)) {
            return "UPLINK";
        }
        if ("DOWN".equals(d) || "DOWNLINK".equals(d) || "ENCODE".equals(d)) {
            return "DOWNLINK";
        }
        return "BOTH";
    }

    public static boolean directionsOverlap(String left, String right) {
        String a = normalizeDirection(left);
        String b = normalizeDirection(right);
        return "BOTH".equals(a) || "BOTH".equals(b) || a.equals(b);
    }

    public Optional<IotProtocolCodec> findActiveUplinkCodec(String tenantId, String productId) {
        if (StringUtils.isAnyBlank(tenantId, productId)) {
            return Optional.empty();
        }
        IotProtocolCodec codec = codecMapper.selectOne(new LambdaQueryWrapper<IotProtocolCodec>()
                .eq(IotProtocolCodec::getTenantId, tenantId)
                .eq(IotProtocolCodec::getProductId, productId)
                .eq(IotProtocolCodec::getEnabled, 1)
                .eq(IotProtocolCodec::getDelFlag, "0")
                .notIn(IotProtocolCodec::getDirection, Arrays.asList("DOWN", "DOWNLINK", "ENCODE"))
                .orderByDesc(IotProtocolCodec::getUpdateTime, IotProtocolCodec::getId)
                .last("LIMIT 1"));
        return Optional.ofNullable(codec);
    }

    public Optional<IotProtocolCodec> findActiveDownlinkCodec(String tenantId, String productId) {
        if (StringUtils.isAnyBlank(tenantId, productId)) {
            return Optional.empty();
        }
        IotProtocolCodec codec = codecMapper.selectOne(new LambdaQueryWrapper<IotProtocolCodec>()
                .eq(IotProtocolCodec::getTenantId, tenantId)
                .eq(IotProtocolCodec::getProductId, productId)
                .eq(IotProtocolCodec::getEnabled, 1)
                .eq(IotProtocolCodec::getDelFlag, "0")
                .in(IotProtocolCodec::getDirection, Arrays.asList("DOWN", "DOWNLINK", "ENCODE", "BOTH"))
                .orderByDesc(IotProtocolCodec::getUpdateTime, IotProtocolCodec::getId)
                .last("LIMIT 1"));
        return Optional.ofNullable(codec);
    }

    public Optional<Map<String, Object>> decodeWithActiveCodec(String tenantId, String productId,
                                                               byte[] rawBytes, String rawText) {
        Optional<IotProtocolCodec> activeOpt = findActiveUplinkCodec(tenantId, productId);
        if (!activeOpt.isPresent()) {
            return Optional.empty();
        }
        IotProtocolCodec codec = activeOpt.get();
        CodecExecutionResult res = codecRunner.execute(
                codec.getCodecType(),
                codec.getScriptContent(),
                codec.getMappingJson(),
                rawBytes,
                rawText,
                "DECODE");
        if (!res.isSuccess()) {
            throw new ServiceException("编解码器 [" + StringUtils.defaultIfBlank(codec.getName(), codec.getId())
                    + "] Lua 解析失败: " + res.getError(), 400);
        }
        return Optional.ofNullable(res.getParsedProperties());
    }

    public Optional<Map<String, Object>> encodeWithActiveCodec(String tenantId, String productId,
                                                               Map<String, Object> commandData) {
        Optional<IotProtocolCodec> activeOpt = findActiveDownlinkCodec(tenantId, productId);
        if (!activeOpt.isPresent()) {
            return Optional.empty();
        }
        IotProtocolCodec codec = activeOpt.get();
        String jsonPayload = JSONUtil.toJsonStr(commandData == null ? new LinkedHashMap<String, Object>() : commandData);
        CodecExecutionResult res = codecRunner.execute(
                codec.getCodecType(),
                codec.getScriptContent(),
                codec.getMappingJson(),
                null,
                jsonPayload,
                "ENCODE");
        if (!res.isSuccess()) {
            throw new ServiceException("下行编码器 [" + StringUtils.defaultIfBlank(codec.getName(), codec.getId())
                    + "] Lua 编码失败: " + res.getError(), 400);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("codecId", codec.getId());
        out.put("codecName", codec.getName());
        out.put("encodedBy", StringUtils.defaultIfBlank(res.getExecutionEngine(), "LUA"));
        if (StringUtils.isNotBlank(res.getEncodedHex())) {
            out.put("encodedHex", res.getEncodedHex());
        }
        if (res.getEncodedText() != null) {
            out.put("encodedText", res.getEncodedText());
        }
        return Optional.of(out);
    }

    public byte[] parseHexPayload(String hexPayload) {
        return IotSandboxCodecRunner.unhex(hexPayload == null ? "" : hexPayload);
    }
}
