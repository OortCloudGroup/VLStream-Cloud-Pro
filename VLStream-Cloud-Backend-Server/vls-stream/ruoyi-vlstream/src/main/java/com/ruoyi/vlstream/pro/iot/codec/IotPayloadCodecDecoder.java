package com.ruoyi.vlstream.pro.iot.codec;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.iot.entity.IotProtocolCodec;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;

/**
 * Shared uplink payload decoder: whenever a product has an enabled uplink codec
 * (Lua, TAG_RULE, JSONPATH, or SANDBOX_SCRIPT), decode raw payloads through the
 * unified Lua sandbox pipeline before TSL validation.
 */
@Service
@RequiredArgsConstructor
public class IotPayloadCodecDecoder {

    private final IotProtocolCodecMapper codecMapper;
    private final IotSandboxCodecRunner codecRunner;

    public Optional<IotProtocolCodec> findActiveUplinkCodec(String tenantId, String productId) {
        if (StringUtils.isAnyBlank(tenantId, productId)) {
            return Optional.empty();
        }
        IotProtocolCodec codec = codecMapper.selectOne(new LambdaQueryWrapper<IotProtocolCodec>()
                .eq(IotProtocolCodec::getTenantId, tenantId)
                .eq(IotProtocolCodec::getProductId, productId)
                .eq(IotProtocolCodec::getEnabled, 1)
                .eq(IotProtocolCodec::getDelFlag, "0")
                .notIn(IotProtocolCodec::getDirection, Arrays.asList("DOWNLINK", "ENCODE"))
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

    public byte[] parseHexPayload(String hexPayload) {
        return IotSandboxCodecRunner.unhex(hexPayload == null ? "" : hexPayload);
    }
}
