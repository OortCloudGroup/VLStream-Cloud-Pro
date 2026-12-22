package com.ruoyi.vlstream.pro.iot.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleAlarmLog;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Authenticated HTTP telemetry ingestion endpoint for HTTP_JSON devices.
 * Devices authenticate with X-Device-Secret (or X-Device-Proof).
 */
@RestController
@RequestMapping("/vls/iot/ingest/http")
@RequiredArgsConstructor
public class IotHttpIngestionController {

    private final IotDeviceMapper deviceMapper;
    private final IotDeviceService deviceService;
    private final IotProductService productService;
    private final IotTslValidator tslValidator;
    private final IotShadowService shadowService;
    private final IotTelemetryStore telemetryStore;
    private final IotRuleEngineService ruleEngineService;

    @SaIgnore
    @PostMapping("/{deviceId}")
    public ResponseEntity<Map<String, Object>> ingest(
            @PathVariable("deviceId") String deviceId,
            @RequestHeader(value = "X-Device-Secret", required = false) String deviceSecret,
            @RequestHeader(value = "X-Device-Proof", required = false) String deviceProof,
            @RequestBody(required = false) String rawBody) {
        if (StringUtils.isBlank(deviceId) || (StringUtils.isBlank(deviceSecret) && StringUtils.isBlank(deviceProof))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Collections.<String, Object>singletonMap("error", "缺少设备凭证请求头（X-Device-Secret 或 X-Device-Proof）"));
        }
        IotDevice device = deviceMapper.selectByDeviceIdUnscoped(deviceId.trim());
        if (device == null || !"0".equals(device.getDelFlag()) || StringUtils.isBlank(device.getTenantId())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Collections.<String, Object>singletonMap("error", "设备不存在或凭证无效"));
        }
        if (!verifyCredential(device, deviceSecret, deviceProof)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Collections.<String, Object>singletonMap("error", "设备凭证校验失败"));
        }
        if (StringUtils.isBlank(rawBody) || !JSONUtil.isTypeJSONObject(rawBody)) {
            return ResponseEntity.badRequest()
                    .body(Collections.<String, Object>singletonMap("error", "请求体必须为有效 JSON 对象"));
        }

        String previousTenant = TenantContextHolder.getTenantId();
        TenantContextHolder.setTenantId(device.getTenantId());
        try {
            JSONObject root = JSONUtil.parseObj(rawBody);
            JSONObject candidate = root.get("properties") instanceof JSONObject ? root.getJSONObject("properties") : root;
            String tslJson = productService.resolveEffectiveTslJson(device.getProductId(), device.getTenantId());
            Map<String, JSONObject> defs = tslValidator.indexProperties(tslJson);
            Map<String, Object> accepted = new LinkedHashMap<String, Object>();
            for (String key : candidate.keySet()) {
                JSONObject def = defs.get(key);
                Object val = candidate.get(key);
                if (def != null && !JSONUtil.isNull(val)) {
                    tslValidator.validatePropertyValue(key, def, val);
                    accepted.put(key, coerceValue(def.getStr("dataType"), val));
                }
            }
            if (accepted.isEmpty()) {
                return ResponseEntity.badRequest()
                        .body(Collections.<String, Object>singletonMap("error", "报文未包含物模型中定义的有效属性"));
            }

            Instant now = Instant.now();
            deviceService.updateOnlineStatus(device.getTenantId(), device.getDeviceId(), "ONLINE", Date.from(now));
            shadowService.updateReported(device.getTenantId(), device.getDeviceId(), accepted);
            telemetryStore.writeTelemetry(device.getTenantId(), device.getDeviceId(), device.getProductId(), accepted, now);
            List<IotRuleAlarmLog> alarms = ruleEngineService.evaluateTelemetry(
                    device.getTenantId(), device.getProductId(), device.getDeviceId(), accepted, 0);

            Map<String, Object> result = new LinkedHashMap<String, Object>();
            result.put("accepted", true);
            result.put("deviceId", device.getDeviceId());
            result.put("reportedCount", accepted.size());
            result.put("alarmsTriggered", alarms == null ? 0 : alarms.size());
            return ResponseEntity.ok(result);
        } catch (ServiceException ex) {
            int code = ex.getCode() != null && ex.getCode() >= 400 && ex.getCode() <= 599 ? ex.getCode() : 400;
            return ResponseEntity.status(code)
                    .body(Collections.<String, Object>singletonMap("error", ex.getMessage()));
        } finally {
            if (StringUtils.isBlank(previousTenant)) {
                TenantContextHolder.clear();
            } else {
                TenantContextHolder.setTenantId(previousTenant);
            }
        }
    }

    private static boolean verifyCredential(IotDevice device, String deviceSecret, String deviceProof) {
        String storedProof = StringUtils.trimToEmpty(device.getTenantBindingProof());
        if (storedProof.isEmpty()) {
            return false;
        }
        if (StringUtils.isNotBlank(deviceProof)) {
            if (MessageDigest.isEqual(
                    storedProof.getBytes(StandardCharsets.US_ASCII),
                    deviceProof.trim().getBytes(StandardCharsets.US_ASCII))) {
                return true;
            }
        }
        if (StringUtils.isNotBlank(deviceSecret)) {
            String computed = IotDeviceService.computeBindingProof(device.getDeviceId(), device.getTenantId(), deviceSecret.trim());
            if (MessageDigest.isEqual(
                    storedProof.getBytes(StandardCharsets.US_ASCII),
                    computed.getBytes(StandardCharsets.US_ASCII))) {
                return true;
            }
        }
        return false;
    }

    private static Object coerceValue(String dataType, Object value) {
        String text = String.valueOf(value).trim();
        if ("INT".equals(dataType)) return new BigDecimal(text).intValueExact();
        if ("FLOAT".equals(dataType) || "DOUBLE".equals(dataType) || "NUMERIC".equals(dataType)) {
            double num = Double.parseDouble(text);
            if (!Double.isFinite(num)) throw new ServiceException("非有限数值: " + text, 400);
            return num;
        }
        if ("BOOL".equals(dataType)) return "1".equals(text) || Boolean.parseBoolean(text);
        if ("STRING".equals(dataType)) return String.valueOf(value);
        return value;
    }
}
