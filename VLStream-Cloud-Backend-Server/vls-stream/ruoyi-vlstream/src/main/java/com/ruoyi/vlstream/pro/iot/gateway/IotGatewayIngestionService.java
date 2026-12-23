package com.ruoyi.vlstream.pro.iot.gateway;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.codec.CodecExecutionResult;
import com.ruoyi.vlstream.pro.iot.codec.IotSandboxCodecRunner;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.entity.IotProtocolCodec;
import com.ruoyi.vlstream.pro.iot.mapper.IotGatewayEndpointMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class IotGatewayIngestionService {
    private final IotDeviceService devices;
    private final IotProductService products;
    private final IotTslValidator validator;
    private final IotShadowService shadows;
    private final IotTelemetryStore telemetry;
    private final IotRuleEngineService rules;
    private final IotProtocolCodecMapper codecs;
    private final IotSandboxCodecRunner runner;
    private final IotGatewayEndpointMapper endpoints;

    public Map<String, Object> ingest(IotGatewayEndpoint endpoint, String explicitDevice, byte[] raw,
                                      Map<String, Object> preDecodedProps) {
        String previous = TenantContextHolder.getTenantId();
        String tenant = endpoint.getTenantId();
        String product = endpoint.getProductId();
        TenantContextHolder.setTenantId(tenant);
        try {
            String text = raw == null ? "" : new String(raw, StandardCharsets.UTF_8);
            if ("TCP_JSON".equals(endpoint.getProtocolType()) || "TCP".equals(endpoint.getProtocolType())) {
                if (JSONUtil.isTypeJSONObject(text)) {
                    JSONObject frame = JSONUtil.parseObj(text);
                    if (frame.containsKey("deviceId") && frame.containsKey("payload")) {
                        String frameDevice = frame.getStr("deviceId");
                        if (StringUtils.isNotBlank(explicitDevice) && !explicitDevice.equals(frameDevice)) {
                            throw bad("Conflicting device identifiers");
                        }
                        explicitDevice = frameDevice;
                        text = frame.getStr("payload", "");
                        raw = text.getBytes(StandardCharsets.UTF_8);
                    }
                }
            }
            String deviceId = StringUtils.defaultIfBlank(explicitDevice, endpoint.getDeviceId());
            IotDevice device = devices.requireOwnedDevice(deviceId, tenant);
            if (!product.equals(device.getProductId())) throw bad("Device is not in gateway product");
            Map<String, Object> decoded = preDecodedProps;
            if (decoded == null || decoded.isEmpty()) {
                boolean pinned = StringUtils.isNotBlank(endpoint.getCodecId());
                IotProtocolCodec codec = codecs.selectOne(Wrappers.<IotProtocolCodec>lambdaQuery()
                    .eq(IotProtocolCodec::getTenantId, tenant).eq(IotProtocolCodec::getProductId, product)
                    .eq(IotProtocolCodec::getEnabled, 1).eq(pinned, IotProtocolCodec::getId, endpoint.getCodecId())
                    .notIn(!pinned, IotProtocolCodec::getDirection, java.util.Arrays.asList("DOWN", "DOWNLINK", "ENCODE"))
                    .orderByDesc(IotProtocolCodec::getUpdateTime, IotProtocolCodec::getId).last("LIMIT 1"));
                if (codec != null) {
                    CodecExecutionResult result = runner.execute(
                        codec.getCodecType(),
                        codec.getScriptContent(),
                        codec.getMappingJson(),
                        raw,
                        text);
                    if (!result.isSuccess()) throw bad(result.getError());
                    decoded = result.getParsedProperties();
                } else {
                    if (pinned || !JSONUtil.isTypeJSONObject(text)) throw bad("No enabled codec for this payload");
                    decoded = JSONUtil.parseObj(text);
                }
            }
            Map<String, JSONObject> definitions = validator.indexProperties(products.resolveEffectiveTslJson(product, tenant));
            Map<String, Object> accepted = new LinkedHashMap<>();
            if (decoded != null) decoded.forEach((key, value) -> {
                JSONObject definition = definitions.get(key);
                if (definition != null && !JSONUtil.isNull(value)) {
                    validator.validatePropertyValue(key, definition, value);
                    accepted.put(key, convert(definition.getStr("dataType"), value));
                }
            });
            if (accepted.isEmpty()) throw bad("Payload has no recognized telemetry properties");
            Instant now = Instant.now();
            devices.updateOnlineStatus(tenant, deviceId, "ONLINE", Date.from(now));
            shadows.updateReported(tenant, deviceId, accepted);
            telemetry.writeTelemetry(tenant, deviceId, product, accepted, now);
            rules.evaluateTelemetry(tenant, product, deviceId, accepted, 0);
            endpoints.received(tenant, endpoint.getId());
            return accepted;
        } catch (RuntimeException failure) {
            recordError(endpoint, failure);
            throw failure;
        } finally {
            TenantContextHolder.setTenantId(previous);
        }
    }

    void recordError(IotGatewayEndpoint endpoint, Exception failure) {
        String previous = TenantContextHolder.getTenantId();
        try {
            TenantContextHolder.setTenantId(endpoint.getTenantId());
            endpoints.error(endpoint.getTenantId(), endpoint.getId(), StringUtils.left(
                StringUtils.defaultIfBlank(failure.getMessage(), failure.getClass().getSimpleName()), 512));
        } finally {
            TenantContextHolder.setTenantId(previous);
        }
    }

    void markBoundDeviceOffline(IotGatewayEndpoint endpoint) {
        if (endpoint == null || StringUtils.isAnyBlank(endpoint.getTenantId(), endpoint.getDeviceId())) {
            return;
        }
        String previous = TenantContextHolder.getTenantId();
        try {
            TenantContextHolder.setTenantId(endpoint.getTenantId());
            devices.updateOnlineStatus(endpoint.getTenantId(), endpoint.getDeviceId(), "OFFLINE", new Date());
        } catch (RuntimeException ignored) {
            // Best-effort offline mark after repeated polling failures.
        } finally {
            TenantContextHolder.setTenantId(previous);
        }
    }

    private static Object convert(String type, Object value) {
        String text = String.valueOf(value).trim();
        switch (type) {
            case "INT": return new BigDecimal(text).intValueExact();
            case "FLOAT": case "DOUBLE": case "NUMERIC":
                double number = Double.parseDouble(text);
                if (!Double.isFinite(number)) throw bad("Non-finite number");
                return number;
            case "BOOL": return "1".equals(text) || Boolean.parseBoolean(text);
            case "STRING": return String.valueOf(value);
            default: return value;
        }
    }

    static ServiceException bad(String message) {
        return new ServiceException(message, 400);
    }
}
