package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.oss.core.OssClient;
import com.ruoyi.oss.factory.OssFactory;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceFileRecord;
import com.ruoyi.vlstream.pro.iot.entity.IotRouteRule;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleAlarmLog;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceFileRecordMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Real OSS_FILE outbound route archiver. Always writes real objects through OssFactory.instance()
 * and persists honest ARCHIVED / FAILED ledger entries in iot_device_file_record (never fakes success).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IotOssFileRouteDispatcher {

    public static final String ROUTE_TYPE = "OSS_FILE";

    private final IotRouteRuleMapper routeRuleMapper;
    private final IotDeviceFileRecordMapper fileRecordMapper;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private IotRouteDeliveryLogService deliveryLogService;

    void setDeliveryLogService(IotRouteDeliveryLogService deliveryLogService) {
        this.deliveryLogService = deliveryLogService;
    }

    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "vls-iot-oss-archive");
        thread.setDaemon(true);
        return thread;
    });

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    protected OssClient resolveOssClient(String ossConfigKey) {
        return StringUtils.isBlank(ossConfigKey) ? OssFactory.instance() : OssFactory.instance(ossConfigKey.trim());
    }

    public void dispatchTelemetryAsync(String tenantId, String productId, String productKey, String deviceId,
                                       Map<String, Object> values, List<IotRuleAlarmLog> alarms) {
        dispatchAsync(tenantId, productId, productKey, deviceId, "TELEMETRY", values, alarms);
    }

    public void dispatchEventAsync(String tenantId, String productId, String productKey, String deviceId,
                                   String eventId, Map<String, Object> params) {
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("eventId", eventId);
        payload.put("params", params == null ? Collections.emptyMap() : params);
        dispatchAsync(tenantId, productId, productKey, deviceId, "EVENT", payload, Collections.emptyList());
    }

    private void dispatchAsync(String tenantId, String productId, String productKey, String deviceId,
                               String sourceKind, Map<String, Object> values, List<IotRuleAlarmLog> alarms) {
        if (StringUtils.isAnyBlank(tenantId, productId, deviceId) || values == null || values.isEmpty()) {
            return;
        }
        final Map<String, Object> valuesCopy = new LinkedHashMap<String, Object>(values);
        final List<IotRuleAlarmLog> alarmsCopy = alarms == null ? Collections.<IotRuleAlarmLog>emptyList() : alarms;
        executor.submit(() -> {
            String prevTenant = TenantContextHolder.getTenantId();
            TenantContextHolder.setTenantId(tenantId);
            try {
                dispatchSync(tenantId, productId, productKey, deviceId, sourceKind, valuesCopy, alarmsCopy);
            } catch (Exception ex) {
                log.warn("Async IoT OSS archive error: productId={}, deviceId={}, err={}",
                        productId, deviceId, ex.getMessage());
            } finally {
                if (StringUtils.isBlank(prevTenant)) {
                    TenantContextHolder.clear();
                } else {
                    TenantContextHolder.setTenantId(prevTenant);
                }
            }
        });
    }

    public int dispatchSync(String tenantId, String productId, String productKey, String deviceId,
                            String sourceKind, Map<String, Object> values, List<IotRuleAlarmLog> alarms) {
        if (StringUtils.isAnyBlank(tenantId, productId, deviceId) || values == null || values.isEmpty()) {
            return 0;
        }
        List<IotRouteRule> rules = routeRuleMapper.selectList(new LambdaQueryWrapper<IotRouteRule>()
                .eq(IotRouteRule::getTenantId, tenantId)
                .eq(IotRouteRule::getProductId, productId)
                .eq(IotRouteRule::getRouteType, ROUTE_TYPE)
                .eq(IotRouteRule::getEnabled, 1)
                .eq(IotRouteRule::getDelFlag, "0"));
        if (rules == null || rules.isEmpty()) {
            return 0;
        }

        Date now = new Date();
        SimpleDateFormat dayFmt = new SimpleDateFormat("yyyyMMdd");
        dayFmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        String day = dayFmt.format(now);

        Map<String, Object> snapshot = new LinkedHashMap<String, Object>();
        snapshot.put("sourceKind", sourceKind);
        snapshot.put("tenantId", tenantId);
        snapshot.put("productId", productId);
        snapshot.put("productKey", StringUtils.defaultString(productKey));
        snapshot.put("deviceId", deviceId);
        snapshot.put("timestamp", Instant.ofEpochMilli(now.getTime()).toString());
        snapshot.put("properties", values);
        snapshot.put("alarms", alarms == null ? Collections.emptyList() : alarms);
        byte[] jsonBytes = JSONUtil.toJsonPrettyStr(snapshot).getBytes(StandardCharsets.UTF_8);
        String sha256 = IotDeviceFileService.sha256Hex(jsonBytes);

        int archived = 0;
        for (IotRouteRule rule : rules) {
            JSONObject cfg = StringUtils.isBlank(rule.getConfigJson()) ? new JSONObject() : JSONUtil.parseObj(rule.getConfigJson());
            String ossConfigKey = StringUtils.trimToNull(cfg.getStr("ossConfigKey"));
            String prefix = resolvePrefix(tenantId, cfg);
            String fileName = sanitizeSegment(StringUtils.defaultIfBlank(productKey, productId))
                    + "-" + sanitizeSegment(deviceId) + "-" + now.getTime() + ".json";
            String objectKey = prefix + "/" + sanitizeSegment(StringUtils.defaultIfBlank(productKey, productId))
                    + "/" + sanitizeSegment(deviceId) + "/" + day + "/" + UUID.randomUUID().toString().replace("-", "") + ".json";

            IotDeviceFileRecord record = new IotDeviceFileRecord();
            record.setId(UUID.randomUUID().toString());
            record.setTenantId(tenantId);
            record.setProductId(productId);
            record.setDeviceId(deviceId);
            record.setFileName(fileName);
            record.setContentType("application/json");
            record.setSizeBytes((long) jsonBytes.length);
            record.setSha256(sha256);
            record.setValidateOnly(0);
            record.setCreateBy("system:oss-route:" + StringUtils.left(rule.getName(), 40));
            record.setCreateTime(now);
            record.setDelFlag("0");

            try {
                OssClient oss = resolveOssClient(ossConfigKey);
                if (oss == null) {
                    throw new IllegalStateException("对象存储服务未配置");
                }
                oss.upload(jsonBytes, objectKey, "application/json");
                record.setStorageBackend("OSS_ARCHIVE");
                String ref = (ossConfigKey != null && !"default".equalsIgnoreCase(ossConfigKey))
                        ? IotProductMediaService.buildConfigOssRef(ossConfigKey, objectKey)
                        : (IotProductMediaService.REF_PREFIX_OSS + objectKey);
                record.setObjectKey(ref);
                record.setStatus("ARCHIVED");
                archived++;
            } catch (Exception ex) {
                log.warn("OSS_FILE route archive failed: ruleId={}, key={}, err={}", rule.getId(), objectKey, ex.getMessage());
                record.setStorageBackend("OSS_ARCHIVE");
                record.setObjectKey(objectKey);
                record.setStatus("FAILED");
                record.setErrorMessage(StringUtils.left(StringUtils.defaultIfBlank(ex.getMessage(), ex.getClass().getSimpleName()), 512));
            }
            fileRecordMapper.insert(record);
            if (deliveryLogService != null) {
                deliveryLogService.record(tenantId, productId, rule.getId(), ROUTE_TYPE,
                        deviceId, sourceKind, objectKey, JSONUtil.toJsonStr(snapshot),
                        "ARCHIVED".equals(record.getStatus()), null, record.getErrorMessage());
            }
        }
        return archived;
    }

    private static String resolvePrefix(String tenantId, JSONObject cfg) {
        String raw = StringUtils.defaultIfBlank(cfg.getStr("resolvedPrefix"), cfg.getStr("pathSuffix"));
        String safeTenant = sanitizeSegment(tenantId);
        String iotRoot = "tenant/" + safeTenant + "/iot/";
        String base = iotRoot + "files";
        if (StringUtils.isBlank(raw)) {
            return base + "/archive";
        }
        String cleaned = raw.trim().replace('\\', '/').replaceAll("\\.\\.", "").replaceAll("^/+|/+$", "");
        if (cleaned.startsWith(iotRoot)) {
            return cleaned;
        }
        cleaned = cleaned.replaceAll("[^a-zA-Z0-9_/-]", "_");
        if (cleaned.isEmpty()) {
            return base + "/archive";
        }
        return base + "/" + cleaned;
    }

    private static String sanitizeSegment(String value) {
        String cleaned = StringUtils.defaultIfBlank(value, "default").replaceAll("[^a-zA-Z0-9_-]", "_");
        return cleaned.length() > 48 ? cleaned.substring(0, 48) : cleaned;
    }
}
