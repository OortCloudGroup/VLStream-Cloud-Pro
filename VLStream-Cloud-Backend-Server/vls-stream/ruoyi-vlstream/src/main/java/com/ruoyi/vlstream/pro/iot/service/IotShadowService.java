package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceShadow;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceShadowMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Digital device shadow service (Reported vs Desired vs Delta) with best-effort Redis write-through.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IotShadowService {

    private static final String REDIS_KEY_PREFIX = "vls:iot:shadow:";

    private final IotDeviceShadowMapper shadowMapper;
    private final IotDeviceService deviceService;
    private final IotProductService productService;
    private final IotTslValidator tslValidator;

    @Autowired(required = false)
    private RedissonClient redissonClient;

    public Map<String, Object> getShadow(String tenantId, String deviceId) {
        deviceService.requireOwnedDevice(deviceId, tenantId);
        IotDeviceShadow shadow = getOrCreateShadow(tenantId, deviceId, false);
        return toShadowView(shadow);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateReported(String tenantId, String deviceId, Map<String, Object> reportedProps) {
        deviceService.requireOwnedDevice(deviceId, tenantId);
        IotDeviceShadow shadow = getOrCreateShadow(tenantId, deviceId, true);

        JSONObject reported = parseObj(shadow.getReportedJson());
        JSONObject metadata = parseObj(shadow.getMetadataJson());
        long nowMs = System.currentTimeMillis();
        if (reportedProps != null) {
            for (Map.Entry<String, Object> entry : reportedProps.entrySet()) {
                if (entry.getValue() == null) reported.remove(entry.getKey());
                else reported.set(entry.getKey(), entry.getValue());
                JSONObject keyMeta = new JSONObject();
                keyMeta.set("reportedAt", nowMs);
                metadata.set(entry.getKey(), keyMeta);
            }
        }
        shadow.setReportedJson(reported.toString());
        shadow.setMetadataJson(metadata.toString());
        shadow.setReportedVersion((shadow.getReportedVersion() == null ? 0L : shadow.getReportedVersion()) + 1L);
        shadow.setUpdatedAt(new Date(nowMs));
        shadowMapper.updateById(shadow);
        cacheCommittedShadow(tenantId, deviceId, shadow);
        return toShadowView(shadow);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateDesired(String tenantId, String deviceId, Map<String, Object> desiredProps) {
        IotDevice device = deviceService.requireOwnedDevice(deviceId, tenantId);
        String tslJson = productService.resolveEffectiveTslJson(device.getProductId(), tenantId);
        tslValidator.validateDesiredProperties(tslJson, desiredProps);

        IotDeviceShadow shadow = getOrCreateShadow(tenantId, deviceId, true);
        JSONObject desired = parseObj(shadow.getDesiredJson());
        JSONObject metadata = parseObj(shadow.getMetadataJson());
        long nowMs = System.currentTimeMillis();
        for (Map.Entry<String, Object> entry : desiredProps.entrySet()) {
            desired.set(entry.getKey(), entry.getValue());
            JSONObject keyMeta = metadata.getJSONObject(entry.getKey());
            if (keyMeta == null) {
                keyMeta = new JSONObject();
            }
            keyMeta.set("desiredAt", nowMs);
            metadata.set(entry.getKey(), keyMeta);
        }
        shadow.setDesiredJson(desired.toString());
        shadow.setMetadataJson(metadata.toString());
        shadow.setDesiredVersion((shadow.getDesiredVersion() == null ? 0L : shadow.getDesiredVersion()) + 1L);
        shadow.setUpdatedAt(new Date(nowMs));
        shadowMapper.updateById(shadow);
        cacheCommittedShadow(tenantId, deviceId, shadow);
        return toShadowView(shadow);
    }

    public Map<String, Object> toShadowView(IotDeviceShadow shadow) {
        JSONObject reported = parseObj(shadow.getReportedJson());
        JSONObject desired = parseObj(shadow.getDesiredJson());
        JSONObject delta = computeDelta(desired, reported);
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("deviceId", shadow.getDeviceId());
        view.put("reported", reported);
        view.put("desired", desired);
        view.put("delta", delta);
        view.put("metadata", parseObj(shadow.getMetadataJson()));
        view.put("reportedVersion", shadow.getReportedVersion() == null ? 0L : shadow.getReportedVersion());
        view.put("desiredVersion", shadow.getDesiredVersion() == null ? 0L : shadow.getDesiredVersion());
        view.put("updatedAt", shadow.getUpdatedAt());
        return view;
    }

    public static JSONObject computeDelta(JSONObject desired, JSONObject reported) {
        JSONObject delta = new JSONObject();
        if (desired == null || desired.isEmpty()) {
            return delta;
        }
        for (String key : desired.keySet()) {
            Object desiredVal = desired.get(key);
            Object reportedVal = reported == null ? null : reported.get(key);
            if (!valuesEqual(desiredVal, reportedVal)) {
                delta.set(key, desiredVal);
            }
        }
        return delta;
    }

    private static boolean valuesEqual(Object a, Object b) {
        if (Objects.equals(a, b)) {
            return true;
        }
        if (a instanceof Number && b instanceof Number) {
            try {
                return new java.math.BigDecimal(a.toString()).compareTo(new java.math.BigDecimal(b.toString())) == 0;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return false;
    }

    private IotDeviceShadow getOrCreateShadow(String tenantId, String deviceId, boolean lock) {
        IotDeviceShadow shadow = shadowMapper.selectOne(new LambdaQueryWrapper<IotDeviceShadow>()
                .eq(IotDeviceShadow::getTenantId, tenantId)
                .eq(IotDeviceShadow::getDeviceId, deviceId).last(lock, "FOR UPDATE"));
        if (shadow != null) {
            return shadow;
        }
        IotDeviceShadow created = new IotDeviceShadow();
        created.setDeviceId(deviceId);
        created.setTenantId(tenantId);
        created.setReportedJson("{}");
        created.setDesiredJson("{}");
        created.setMetadataJson("{}");
        created.setReportedVersion(0L);
        created.setDesiredVersion(0L);
        created.setUpdatedAt(new Date());
        shadowMapper.insert(created);
        return created;
    }

    private void cacheCommittedShadow(String tenantId, String deviceId, IotDeviceShadow shadow) {
        if (redissonClient == null) return;
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            writeThroughRedis(tenantId, deviceId, shadow);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                writeThroughRedis(tenantId, deviceId, shadow);
            }
        });
    }

    private void writeThroughRedis(String tenantId, String deviceId, IotDeviceShadow shadow) {
        if (redissonClient == null) {
            return;
        }
        try {
            String key = REDIS_KEY_PREFIX + tenantId + ":" + deviceId;
            redissonClient.getBucket(key).set(JSONUtil.toJsonStr(toShadowView(shadow)), 24L, TimeUnit.HOURS);
        } catch (Throwable ex) {
            log.debug("Redis shadow cache update skipped: deviceId={}, reason={}", deviceId, ex.getMessage());
        }
    }

    private static JSONObject parseObj(String raw) {
        if (StringUtils.isBlank(raw)) {
            return new JSONObject();
        }
        try {
            return JSONUtil.parseObj(raw);
        } catch (Exception ignored) {
            return new JSONObject();
        }
    }
}
