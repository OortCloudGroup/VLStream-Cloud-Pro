package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.codec.IotPayloadCodecDecoder;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotProtocolCodec;
import com.ruoyi.vlstream.pro.iot.entity.IotRouteRule;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleAlarmLog;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleTrigger;
import com.ruoyi.vlstream.pro.iot.entity.IotScheduleTask;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleAlarmLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleTriggerMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleTaskMapper;
import com.ruoyi.vlstream.pro.iot.linkage.IotSceneLinkageService;
import com.ruoyi.vlstream.pro.iot.linkage.SceneIngressContext;
import com.ruoyi.vlstream.pro.iot.notify.IotAlertNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Manages triggers, alarm logs, scheduled dispatch tasks, external routes, and protocol codecs.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IotRuleEngineService {

    @Autowired(required = false)
    private IotSceneLinkageService sceneLinkageService;
    @Autowired(required = false)
    private IotAlertNotificationService alertNotifications;

    public static final int MAX_LINKAGE_DEPTH = 3;
    private static final Set<String> SUPPORTED_ROUTE_TYPES = new HashSet<String>(
            Arrays.asList("API_WEBHOOK", "OSS_FILE", IotMqDispatcher.ROUTE_TYPE, IotExternalDbDispatcher.ROUTE_TYPE, "M2M")
    );

    private final IotRuleTriggerMapper triggerMapper;
    private final IotRuleAlarmLogMapper alarmLogMapper;
    private final IotScheduleTaskMapper scheduleTaskMapper;
    private final IotRouteRuleMapper routeRuleMapper;
    private final IotProtocolCodecMapper codecMapper;
    private final IotProductService productService;
    private final IotTslValidator tslValidator;
    private final IotSecurityGuard securityGuard;
    private final IotCommandService commandService;

    @Autowired(required = false)
    private IotWebhookDispatcher webhookDispatcher;

    @Autowired(required = false)
    private IotRouteSecretCipher routeSecretCipher;

    @Autowired(required = false)
    private IotMqDispatcher mqDispatcher;

    @Autowired(required = false)
    private IotExternalDbDispatcher externalDbDispatcher;

    @Autowired(required = false)
    private IotOssFileRouteDispatcher ossFileRouteDispatcher;

    private final java.util.concurrent.ConcurrentHashMap<String, Long> conditionMatchSince =
            new java.util.concurrent.ConcurrentHashMap<String, Long>();

    private final java.util.concurrent.ConcurrentHashMap<String, Long> lastTriggeredByDevice =
            new java.util.concurrent.ConcurrentHashMap<String, Long>();

    void setOssFileRouteDispatcher(IotOssFileRouteDispatcher ossFileRouteDispatcher) {
        this.ossFileRouteDispatcher = ossFileRouteDispatcher;
    }

    @Autowired(required = false)
    private IotDeviceMapper deviceMapper;

    @Autowired(required = false)
    private IotProductMapper productMapper;

    @Autowired(required = false)
    private IotDeviceService deviceService;

    @Autowired(required = false)
    private IotRouteDeliveryLogService deliveryLogService;

    void setDeviceService(IotDeviceService deviceService) {
        this.deviceService = deviceService;
    }

    void setDeliveryLogService(IotRouteDeliveryLogService deliveryLogService) {
        this.deliveryLogService = deliveryLogService;
    }

    void setWebhookDispatcher(IotWebhookDispatcher webhookDispatcher) {
        this.webhookDispatcher = webhookDispatcher;
    }

    void setRouteSecretCipher(IotRouteSecretCipher routeSecretCipher) {
        this.routeSecretCipher = routeSecretCipher;
    }

    void setMqDispatcher(IotMqDispatcher mqDispatcher) {
        this.mqDispatcher = mqDispatcher;
    }

    void setExternalDbDispatcher(IotExternalDbDispatcher externalDbDispatcher) {
        this.externalDbDispatcher = externalDbDispatcher;
    }

    public void setDeviceMapper(IotDeviceMapper deviceMapper) {
        this.deviceMapper = deviceMapper;
    }

    public void setProductMapper(IotProductMapper productMapper) {
        this.productMapper = productMapper;
    }

    // --- Triggers ---

    public List<Map<String, Object>> listReferencedTriggers(String targetProductId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(targetProductId, tenantId);
        if (deviceMapper == null) {
            return Collections.emptyList();
        }
        List<IotDevice> targetDevices = deviceMapper.selectList(new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getTenantId, tenantId)
                .eq(IotDevice::getProductId, targetProductId)
                .eq(IotDevice::getDelFlag, "0"));
        if (targetDevices == null || targetDevices.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, IotDevice> targetDeviceMap = new HashMap<String, IotDevice>();
        for (IotDevice d : targetDevices) {
            if (d != null && StringUtils.isNotBlank(d.getDeviceId())) {
                targetDeviceMap.put(d.getDeviceId(), d);
            }
        }
        if (targetDeviceMap.isEmpty()) {
            return Collections.emptyList();
        }
        List<IotRuleTrigger> triggers = triggerMapper.selectList(new LambdaQueryWrapper<IotRuleTrigger>()
                .eq(IotRuleTrigger::getTenantId, tenantId)
                .eq(IotRuleTrigger::getDelFlag, "0")
                .eq(IotRuleTrigger::getLinkageEnabled, 1)
                .in(IotRuleTrigger::getLinkageTargetDeviceId, targetDeviceMap.keySet())
                .orderByDesc(IotRuleTrigger::getCreateTime));
        if (triggers == null || triggers.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> sourceProductIds = new HashSet<String>();
        for (IotRuleTrigger t : triggers) {
            if (StringUtils.isNotBlank(t.getProductId())) {
                sourceProductIds.add(t.getProductId());
            }
        }
        Map<String, String> sourceProductNames = new HashMap<String, String>();
        if (productMapper != null && !sourceProductIds.isEmpty()) {
            List<IotProduct> prods = productMapper.selectList(new LambdaQueryWrapper<IotProduct>()
                    .eq(IotProduct::getTenantId, tenantId)
                    .eq(IotProduct::getDelFlag, "0")
                    .in(IotProduct::getId, sourceProductIds));
            if (prods != null) {
                for (IotProduct p : prods) {
                    sourceProductNames.put(p.getId(), p.getName());
                }
            }
        }
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>(triggers.size());
        for (IotRuleTrigger t : triggers) {
            IotDevice targetDev = targetDeviceMap.get(t.getLinkageTargetDeviceId());
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("id", t.getId());
            item.put("name", t.getName());
            item.put("sourceProductId", t.getProductId());
            item.put("sourceProductName", sourceProductNames.getOrDefault(t.getProductId(), t.getProductId()));
            item.put("identifier", t.getIdentifier());
            item.put("conditionOp", t.getConditionOp());
            item.put("thresholdX", t.getThresholdX());
            item.put("thresholdY", t.getThresholdY());
            item.put("linkageTargetDeviceId", t.getLinkageTargetDeviceId());
            item.put("linkageTargetDeviceName", targetDev != null ? targetDev.getDeviceName() : t.getLinkageTargetDeviceId());
            item.put("linkageServiceIdentifier", t.getLinkageServiceIdentifier());
            item.put("linkageParamsJson", t.getLinkageParamsJson());
            item.put("enabled", t.getEnabled());
            item.put("crossModel", !targetProductId.equals(t.getProductId()));
            result.add(item);
        }
        return result;
    }

    public List<IotRuleTrigger> listTriggers(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        return triggerMapper.selectList(new LambdaQueryWrapper<IotRuleTrigger>()
                .eq(IotRuleTrigger::getTenantId, tenantId)
                .eq(IotRuleTrigger::getProductId, productId)
                .eq(IotRuleTrigger::getDelFlag, "0")
                .orderByDesc(IotRuleTrigger::getCreateTime));
    }

    @Transactional(rollbackFor = Exception.class)
    public IotRuleTrigger saveTrigger(String productId, IotRuleTrigger input) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        if (input == null || StringUtils.isBlank(input.getName()) || StringUtils.isBlank(input.getIdentifier())) {
            throw new ServiceException("触发器名称与监控字段（identifier）不能为空", 400);
        }
        String tslJson = productService.resolveEffectiveTslJson(productId, tenantId);
        Map<String, JSONObject> props = tslValidator.indexProperties(tslJson);
        if (!props.containsKey(input.getIdentifier().trim())) {
            throw new ServiceException("监控字段未在当前物模型属性中定义: " + input.getIdentifier(), 400);
        }
        Date now = new Date();
        IotRuleTrigger entity = StringUtils.isNotBlank(input.getId())
                ? triggerMapper.selectOne(new LambdaQueryWrapper<IotRuleTrigger>()
                        .eq(IotRuleTrigger::getId, input.getId())
                        .eq(IotRuleTrigger::getTenantId, tenantId)
                        .eq(IotRuleTrigger::getProductId, productId))
                : null;
        boolean isNew = entity == null;
        if (isNew) {
            entity = new IotRuleTrigger();
            entity.setId(UUID.randomUUID().toString());
            entity.setTenantId(tenantId);
            entity.setProductId(productId);
            entity.setRevision(1);
            entity.setDelFlag("0");
            entity.setCreateBy(ProAuthContext.currentUsername());
            entity.setCreateTime(now);
        }
        entity.setName(input.getName().trim());
        entity.setIdentifier(input.getIdentifier().trim());
        entity.setConditionOp(StringUtils.defaultIfBlank(input.getConditionOp(), "GT").trim().toUpperCase(Locale.ROOT));
        entity.setThresholdX(input.getThresholdX());
        entity.setThresholdY(input.getThresholdY());
        entity.setThresholdValue(StringUtils.trimToNull(input.getThresholdValue()));
        validateTriggerConditionForType(props.get(entity.getIdentifier()), entity);
        if (Integer.valueOf(1).equals(input.getLinkageEnabled())) {
            validateM2mLinkageTarget(tenantId, input.getLinkageTargetDeviceId(),
                    input.getLinkageServiceIdentifier(), input.getLinkageParamsJson());
        }
        entity.setDurationMinutes(input.getDurationMinutes() == null ? 0 : Math.max(0, input.getDurationMinutes()));
        entity.setCooldownSeconds(input.getCooldownSeconds() == null ? 60 : Math.max(1, input.getCooldownSeconds()));
        entity.setAlarmTemplate(StringUtils.defaultIfBlank(input.getAlarmTemplate(), "设备 ${deviceId} 指标 ${identifier} 触发告警 (${value})"));
        entity.setNotifyChannelsJson(StringUtils.defaultIfBlank(input.getNotifyChannelsJson(), "[\"WEB_INBOX\"]"));
        entity.setNotifyContactsJson(StringUtils.defaultIfBlank(input.getNotifyContactsJson(), "[]"));
        entity.setLinkageEnabled(input.getLinkageEnabled() == null ? 0 : input.getLinkageEnabled());
        entity.setLinkageTargetDeviceId(input.getLinkageTargetDeviceId());
        entity.setLinkageServiceIdentifier(input.getLinkageServiceIdentifier());
        entity.setLinkageParamsJson(input.getLinkageParamsJson());
        entity.setEnabled(input.getEnabled() == null ? 1 : input.getEnabled());
        entity.setUpdateTime(now);

        if (isNew) {
            triggerMapper.insert(entity);
        } else {
            triggerMapper.updateById(entity);
        }
        return entity;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteTrigger(String productId, String triggerId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        IotRuleTrigger existing = triggerMapper.selectOne(new LambdaQueryWrapper<IotRuleTrigger>()
                .eq(IotRuleTrigger::getId, triggerId)
                .eq(IotRuleTrigger::getTenantId, tenantId)
                .eq(IotRuleTrigger::getProductId, productId));
        if (existing != null) {
            triggerMapper.deleteById(existing.getId());
        }
    }

    public List<IotRuleAlarmLog> listAlarmLogs(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        return alarmLogMapper.selectList(new LambdaQueryWrapper<IotRuleAlarmLog>()
                .eq(IotRuleAlarmLog::getTenantId, tenantId)
                .eq(IotRuleAlarmLog::getProductId, productId)
                .orderByDesc(IotRuleAlarmLog::getTriggeredAt)
                .last("LIMIT 100"));
    }

    public List<IotRuleAlarmLog> evaluateTelemetry(String tenantId, String productId, String deviceId,
                                                 Map<String, Object> values, int depth) {
        return evaluateTelemetry(tenantId, productId, deviceId, values, depth, false);
    }

    public List<IotRuleAlarmLog> evaluateTelemetry(String tenantId, String productId, String deviceId,
                                                  Map<String, Object> values, int depth, boolean interrupted) {
        if (depth > MAX_LINKAGE_DEPTH) {
            log.warn("Rule linkage depth exceeded maxDepth={}: tenantId={}, productId={}, deviceId={}",
                    MAX_LINKAGE_DEPTH, tenantId, productId, deviceId);
            return Collections.emptyList();
        }
        if (values == null || values.isEmpty()) {
            return Collections.emptyList();
        }
        if (sceneLinkageService != null) {
            try { sceneLinkageService.evaluateTelemetry(tenantId, productId, deviceId, values, Math.max(depth, SceneIngressContext.depth())); }
            catch (RuntimeException ex) { log.warn("Scene telemetry evaluation failed for device {}", deviceId, ex); }
        }
        List<IotRuleTrigger> triggers = triggerMapper.selectList(new LambdaQueryWrapper<IotRuleTrigger>()
                .eq(IotRuleTrigger::getTenantId, tenantId)
                .eq(IotRuleTrigger::getProductId, productId)
                .eq(IotRuleTrigger::getEnabled, 1)
                .eq(IotRuleTrigger::getDelFlag, "0"));
        List<IotRuleAlarmLog> fired = new ArrayList<IotRuleAlarmLog>();
        if (triggers != null && !triggers.isEmpty()) {
            Date now = new Date();
            for (IotRuleTrigger trigger : triggers) {
                if (!values.containsKey(trigger.getIdentifier())) {
                    continue;
                }
                Object rawVal = values.get(trigger.getIdentifier());
                String durationKey = tenantId + ":" + trigger.getId() + ":" + deviceId;
                if (interrupted) conditionMatchSince.remove(durationKey);
                if (!matchesCondition(trigger, rawVal)) {
                    conditionMatchSince.remove(durationKey);
                    continue;
                }
                int durationMinutes = trigger.getDurationMinutes() == null ? 0 : Math.max(0, trigger.getDurationMinutes());
                if (durationMinutes > 0) {
                    long firstMatched = conditionMatchSince.computeIfAbsent(durationKey, k -> now.getTime());
                    if (now.getTime() - firstMatched < durationMinutes * 60_000L) {
                        continue;
                    }
                }
                if (isInCooldown(trigger, tenantId, deviceId, now)) {
                    continue;
                }
                conditionMatchSince.remove(durationKey);
                IotRuleAlarmLog logEntry = new IotRuleAlarmLog();
                logEntry.setId(UUID.randomUUID().toString());
                logEntry.setTenantId(tenantId);
                logEntry.setTriggerId(trigger.getId());
                logEntry.setProductId(productId);
                logEntry.setDeviceId(deviceId);
                logEntry.setIdentifier(trigger.getIdentifier());
                logEntry.setTriggerValue(String.valueOf(rawVal));
                logEntry.setAlarmMessage(formatAlarmMessage(trigger, deviceId, rawVal));
                logEntry.setSendStatus("SENT");
                logEntry.setTriggeredAt(now);
                if (alertNotifications != null && StringUtils.isNotBlank(trigger.getNotifyChannelsJson())) {
                    try {
                        List<String> channels = JSONUtil.toList(trigger.getNotifyChannelsJson(), String.class);
                        boolean wantsInbox = channels.removeIf("WEB_INBOX"::equalsIgnoreCase);
                        if (wantsInbox) {
                            alertNotifications.sendInboxNotice(tenantId, "IoT 设备告警: " + trigger.getName(), logEntry.getAlarmMessage());
                        }
                        if (!channels.isEmpty()) {
                            Map<String, Object> extra = new java.util.LinkedHashMap<>();
                            extra.put("deviceId", deviceId); extra.put("sourceType", "PROPERTY"); extra.put("payload", values);
                            if (StringUtils.isNotBlank(trigger.getNotifyContactsJson())) {
                                extra.put("contacts", JSONUtil.toList(trigger.getNotifyContactsJson(), String.class));
                            }
                            boolean failed = alertNotifications.notifyChannels(tenantId, channels, "IoT alert", logEntry.getAlarmMessage(), extra)
                                    .stream().anyMatch(result -> !Boolean.TRUE.equals(result.get("success")));
                            if (failed) logEntry.setSendStatus("FAILED");
                        }
                    } catch (RuntimeException ex) { logEntry.setSendStatus("FAILED"); }
                }
                alarmLogMapper.insert(logEntry);
                fired.add(logEntry);

                lastTriggeredByDevice.put(durationKey, now.getTime());
                trigger.setLastTriggeredAt(now);
                triggerMapper.updateById(trigger);

                if (Integer.valueOf(1).equals(trigger.getLinkageEnabled())
                        && StringUtils.isNotBlank(trigger.getLinkageTargetDeviceId())
                        && StringUtils.isNotBlank(trigger.getLinkageServiceIdentifier())
                        && depth + 1 <= MAX_LINKAGE_DEPTH) {
                    try {
                        Map<String, Object> params = StringUtils.isBlank(trigger.getLinkageParamsJson())
                                ? Collections.<String, Object>emptyMap()
                                : JSONUtil.parseObj(trigger.getLinkageParamsJson());
                        com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog linkCmd = commandService.invokeServiceScoped(
                                tenantId,
                                trigger.getLinkageTargetDeviceId(),
                                trigger.getLinkageServiceIdentifier(),
                                params,
                                "linkage-" + logEntry.getId() + "-d" + (depth + 1));
                        String linkStatus = linkCmd == null ? "DISPATCHED" : StringUtils.defaultIfBlank(linkCmd.getStatus(), "DISPATCHED");
                        logEntry.setAlarmMessage(StringUtils.left(logEntry.getAlarmMessage() + " [M2M联动:" + linkStatus + "]", 512));
                        if ("FAILED".equalsIgnoreCase(linkStatus) || "TIMEOUT".equalsIgnoreCase(linkStatus)) {
                            logEntry.setSendStatus("PARTIAL_FAILED");
                        }
                        alarmLogMapper.updateById(logEntry);
                    } catch (Exception ex) {
                        log.warn("Rule linkage command failed: triggerId={}, reason={}", trigger.getId(), ex.getMessage());
                        logEntry.setAlarmMessage(StringUtils.left(logEntry.getAlarmMessage() + " [M2M联动失败:" + StringUtils.left(ex.getMessage(), 100) + "]", 512));
                        logEntry.setSendStatus("PARTIAL_FAILED");
                        alarmLogMapper.updateById(logEntry);
                    }
                }
            }
        }
        String productKey = (webhookDispatcher != null || mqDispatcher != null || externalDbDispatcher != null || ossFileRouteDispatcher != null)
                ? productService.resolveProductKeyBestEffort(productId, tenantId) : "";
        if (webhookDispatcher != null) {
            webhookDispatcher.dispatchTelemetryAsync(tenantId, productId, deviceId, values, fired);
        }
        if (mqDispatcher != null) {
            mqDispatcher.dispatchTelemetryAsync(tenantId, productId, productKey, deviceId, values, fired);
        }
        if (externalDbDispatcher != null) {
            externalDbDispatcher.dispatchTelemetryAsync(tenantId, productId, productKey, deviceId, values, fired);
        }
        if (ossFileRouteDispatcher != null) {
            ossFileRouteDispatcher.dispatchTelemetryAsync(tenantId, productId, productKey, deviceId, values, fired);
        }
        return fired;
    }

    /** A result-only alarm never implies an attachment or a successful external delivery. */
    public void recordSoundAlarm(String tenant, String product, String device, String rule, String type,
                                 String name, double confidence, Date now) {
        IotRuleAlarmLog entry = new IotRuleAlarmLog();
        entry.setId(UUID.randomUUID().toString());
        entry.setTenantId(tenant);
        entry.setProductId(product);
        entry.setDeviceId(device);
        entry.setTriggerId(rule);
        entry.setIdentifier("sound_classification");
        entry.setTriggerValue(type);
        entry.setTriggeredAt(now);
        entry.setAlarmMessage(device + " · " + name + " (" + confidence + ")");
        entry.setSendStatus("LOCAL");
        alarmLogMapper.insert(entry);
    }

    public void evaluateEvent(String tenantId, String productId, String deviceId, String eventId, Map<String, Object> params) {
        if (StringUtils.isAnyBlank(tenantId, productId, deviceId, eventId)) {
            return;
        }
        Map<String, Object> eventEnvelope = new LinkedHashMap<String, Object>();
        eventEnvelope.put("eventId", eventId);
        eventEnvelope.put("params", params == null ? Collections.emptyMap() : params);
        String productKey = (mqDispatcher != null || externalDbDispatcher != null || ossFileRouteDispatcher != null)
                ? productService.resolveProductKeyBestEffort(productId, tenantId) : "";
        if (webhookDispatcher != null) {
            webhookDispatcher.dispatchEventAsync(tenantId, productId, deviceId, eventId, params);
        }
        if (mqDispatcher != null) {
            mqDispatcher.dispatchEventAsync(tenantId, productId, productKey, deviceId, eventId, params);
        }
        if (externalDbDispatcher != null) {
            externalDbDispatcher.dispatchTelemetryAsync(tenantId, productId, productKey, deviceId, eventEnvelope, Collections.emptyList());
        }
        if (ossFileRouteDispatcher != null) {
            ossFileRouteDispatcher.dispatchEventAsync(tenantId, productId, productKey, deviceId, eventId, params);
        }
    }

    /** Pure read-only trigger match preview for safe dry-run Feed simulation (no DB writes or notifications). */
    public List<Map<String, Object>> previewMatchingTriggers(String tenantId, String productId, Map<String, Object> values) {
        if (StringUtils.isAnyBlank(tenantId, productId) || values == null || values.isEmpty()) {
            return Collections.emptyList();
        }
        List<IotRuleTrigger> triggers = triggerMapper.selectList(new LambdaQueryWrapper<IotRuleTrigger>()
                .eq(IotRuleTrigger::getTenantId, tenantId)
                .eq(IotRuleTrigger::getProductId, productId)
                .eq(IotRuleTrigger::getEnabled, 1)
                .eq(IotRuleTrigger::getDelFlag, "0"));
        if (triggers == null || triggers.isEmpty()) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> matched = new ArrayList<Map<String, Object>>();
        for (IotRuleTrigger trigger : triggers) {
            if (!values.containsKey(trigger.getIdentifier())) {
                continue;
            }
            Object rawVal = values.get(trigger.getIdentifier());
            if (matchesCondition(trigger, rawVal)) {
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("triggerId", trigger.getId());
                item.put("name", trigger.getName());
                item.put("identifier", trigger.getIdentifier());
                item.put("conditionOp", trigger.getConditionOp());
                item.put("actualValue", rawVal);
                item.put("previewMessage", formatAlarmMessage(trigger, "SIMULATION", rawVal));
                item.put("linkageEnabled", Integer.valueOf(1).equals(trigger.getLinkageEnabled()));
                matched.add(item);
            }
        }
        return matched;
    }

    // --- Schedules ---

    public List<IotScheduleTask> listSchedules(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        return scheduleTaskMapper.selectList(new LambdaQueryWrapper<IotScheduleTask>()
                .eq(IotScheduleTask::getTenantId, tenantId)
                .eq(IotScheduleTask::getProductId, productId)
                .eq(IotScheduleTask::getDelFlag, "0")
                .orderByDesc(IotScheduleTask::getCreateTime));
    }

    @Transactional(rollbackFor = Exception.class)
    public IotScheduleTask saveSchedule(String productId, IotScheduleTask input) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        if (input == null || StringUtils.isBlank(input.getName()) || StringUtils.isBlank(input.getServiceIdentifier())) {
            throw new ServiceException("定时任务名称与下发指令标识不能为空", 400);
        }
        String tslJson = productService.resolveEffectiveTslJson(productId, tenantId);
        if (!tslValidator.indexServices(tslJson).containsKey(input.getServiceIdentifier().trim())) {
            throw new ServiceException("下发指令未在物模型服务中定义: " + input.getServiceIdentifier(), 400);
        }
        Date now = new Date();
        IotScheduleTask task = StringUtils.isNotBlank(input.getId())
                ? scheduleTaskMapper.selectOne(new LambdaQueryWrapper<IotScheduleTask>()
                        .eq(IotScheduleTask::getId, input.getId())
                        .eq(IotScheduleTask::getTenantId, tenantId)
                        .eq(IotScheduleTask::getProductId, productId))
                : null;
        boolean isNew = task == null;
        if (isNew) {
            task = new IotScheduleTask();
            task.setId(UUID.randomUUID().toString());
            task.setTenantId(tenantId);
            task.setProductId(productId);
            task.setRevision(1);
            task.setDelFlag("0");
            task.setCreateBy(ProAuthContext.currentUsername());
            task.setCreateTime(now);
        }
        task.setName(input.getName().trim());
        task.setExecMode(StringUtils.defaultIfBlank(input.getExecMode(), "RECURRING"));
        String cycleType = StringUtils.defaultIfBlank(input.getCycleType(), "DAILY");
        task.setCycleType(cycleType);
        task.setIntervalDays("EVERY_N_DAYS".equalsIgnoreCase(cycleType)
                ? (input.getIntervalDays() == null ? 1 : Math.max(1, input.getIntervalDays()))
                : 1);
        task.setTriggerTime(StringUtils.defaultIfBlank(input.getTriggerTime(), "00:00:00"));
        task.setStartTime(input.getStartTime());
        task.setEndTime(input.getEndTime());
        task.setTimezone("Asia/Shanghai");
        if (StringUtils.isNotBlank(input.getTargetDeviceScope())) {
            task.setTargetDeviceScope(input.getTargetDeviceScope().trim());
        } else if (isNew || StringUtils.isBlank(task.getTargetDeviceScope())) {
            task.setTargetDeviceScope("ALL_PRODUCT_DEVICES");
        }
        if (input.getTargetDeviceIdsJson() != null) {
            String trimmedIds = input.getTargetDeviceIdsJson().trim();
            if (!trimmedIds.isEmpty()) {
                try {
                    JSONUtil.parseArray(trimmedIds);
                } catch (Exception ex) {
                    throw new ServiceException("目标设备列表 JSON 格式不合法", 400);
                }
                task.setTargetDeviceIdsJson(trimmedIds);
            } else if (isNew) {
                task.setTargetDeviceIdsJson("[]");
            }
        } else if (isNew || StringUtils.isBlank(task.getTargetDeviceIdsJson())) {
            task.setTargetDeviceIdsJson("[]");
        }
        task.setServiceIdentifier(input.getServiceIdentifier().trim());
        String cmdPayload = StringUtils.defaultIfBlank(input.getCommandPayloadJson(), "{}").trim();
        try {
            if (!JSONUtil.isTypeJSONObject(cmdPayload)) {
                throw new ServiceException("下发参数必须为合法的 JSON 对象", 400);
            }
            JSONUtil.parseObj(cmdPayload);
        } catch (ServiceException se) {
            throw se;
        } catch (Exception ex) {
            throw new ServiceException("下发参数 JSON 格式不合法", 400);
        }
        task.setCommandPayloadJson(cmdPayload);
        task.setDescription(input.getDescription());
        Integer prevEnabled = task.getEnabled();
        String prevTriggerTime = task.getTriggerTime();
        Date prevStartTime = task.getStartTime();
        int nextEnabled = input.getEnabled() == null ? 1 : input.getEnabled();
        task.setEnabled(nextEnabled);
        if (!isNew && ("ONCE".equalsIgnoreCase(task.getExecMode()) || "IMMEDIATE".equalsIgnoreCase(task.getExecMode()))) {
            boolean reEnabled = !Integer.valueOf(1).equals(prevEnabled) && nextEnabled == 1;
            boolean scheduleChanged = !StringUtils.equals(prevTriggerTime, task.getTriggerTime())
                    || !java.util.Objects.equals(prevStartTime, task.getStartTime());
            if (reEnabled || scheduleChanged) {
                task.setLastRunAt(null);
            }
        }
        task.setUpdateTime(now);

        if (isNew) {
            scheduleTaskMapper.insert(task);
        } else {
            scheduleTaskMapper.updateById(task);
        }
        return task;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSchedule(String productId, String taskId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        IotScheduleTask existing = scheduleTaskMapper.selectOne(new LambdaQueryWrapper<IotScheduleTask>()
                .eq(IotScheduleTask::getId, taskId)
                .eq(IotScheduleTask::getTenantId, tenantId)
                .eq(IotScheduleTask::getProductId, productId));
        if (existing != null) {
            scheduleTaskMapper.deleteById(existing.getId());
        }
    }

    // --- External Routes ---

    public List<IotRouteRule> listRoutes(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        List<IotRouteRule> rows = routeRuleMapper.selectList(new LambdaQueryWrapper<IotRouteRule>()
                .eq(IotRouteRule::getTenantId, tenantId)
                .eq(IotRouteRule::getProductId, productId)
                .eq(IotRouteRule::getDelFlag, "0")
                .orderByDesc(IotRouteRule::getCreateTime));
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        List<IotRouteRule> masked = new ArrayList<IotRouteRule>(rows.size());
        for (IotRouteRule row : rows) {
            masked.add(toMaskedCopy(row));
        }
        return masked;
    }

    @Transactional(rollbackFor = Exception.class)
    public IotRouteRule saveRoute(String productId, IotRouteRule input) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        if (input == null || StringUtils.isBlank(input.getName()) || StringUtils.isBlank(input.getRouteType())) {
            throw new ServiceException("转发规则名称与类型不能为空", 400);
        }
        String routeType = input.getRouteType().trim().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_ROUTE_TYPES.contains(routeType)) {
            throw new ServiceException("不支持的转发规则类型: " + routeType, 400);
        }

        IotRouteRule existingRule = StringUtils.isNotBlank(input.getId())
                ? routeRuleMapper.selectOne(new LambdaQueryWrapper<IotRouteRule>()
                        .eq(IotRouteRule::getId, input.getId())
                        .eq(IotRouteRule::getTenantId, tenantId)
                        .eq(IotRouteRule::getProductId, productId))
                : null;
        JSONObject incomingCfg = parseConfigSafe(input.getConfigJson(), "转发配置 JSON 格式不合法");
        JSONObject existingCfg = existingRule == null || StringUtils.isBlank(existingRule.getConfigJson())
                ? null
                : parseConfigSafe(existingRule.getConfigJson(), "历史转发配置格式异常");
        IotRouteSecretCipher cipher = resolveCipher();
        JSONObject cfg = cipher.prepareConfigForSave(incomingCfg, existingCfg);

        validateRouteConfig(routeType, tenantId, cfg);

        Date now = new Date();
        IotRouteRule rule = existingRule;
        boolean isNew = rule == null;
        if (isNew) {
            rule = new IotRouteRule();
            rule.setId(UUID.randomUUID().toString());
            rule.setTenantId(tenantId);
            rule.setProductId(productId);
            rule.setRevision(1);
            rule.setDelFlag("0");
            rule.setCreateBy(ProAuthContext.currentUsername());
            rule.setCreateTime(now);
        }
        rule.setName(input.getName().trim());
        rule.setRouteType(routeType);
        rule.setConfigJson(cfg.toString());
        rule.setEnabled(input.getEnabled() == null ? 1 : input.getEnabled());
        rule.setUpdateTime(now);

        if (isNew) {
            routeRuleMapper.insert(rule);
        } else {
            routeRuleMapper.updateById(rule);
        }
        return toMaskedCopy(rule);
    }

    public Map<String, Object> testRouteConnection(String productId, IotRouteRule input) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        if (input == null || StringUtils.isBlank(input.getRouteType())) {
            throw new ServiceException("请指定要测试的转发规则类型", 400);
        }
        String routeType = input.getRouteType().trim().toUpperCase(Locale.ROOT);
        IotRouteRule existingRule = StringUtils.isNotBlank(input.getId())
                ? routeRuleMapper.selectOne(new LambdaQueryWrapper<IotRouteRule>()
                        .eq(IotRouteRule::getId, input.getId())
                        .eq(IotRouteRule::getTenantId, tenantId)
                        .eq(IotRouteRule::getProductId, productId))
                : null;
        JSONObject incomingCfg = parseConfigSafe(input.getConfigJson(), "转发配置 JSON 格式不合法");
        JSONObject existingCfg = existingRule == null || StringUtils.isBlank(existingRule.getConfigJson())
                ? null
                : parseConfigSafe(existingRule.getConfigJson(), "历史转发配置格式异常");
        IotRouteSecretCipher cipher = resolveCipher();
        JSONObject cfg = cipher.prepareConfigForSave(incomingCfg, existingCfg);

        if (IotMqDispatcher.ROUTE_TYPE.equals(routeType)) {
            return resolveMqDispatcher(cipher).testConnection(cfg);
        }
        if (IotExternalDbDispatcher.ROUTE_TYPE.equals(routeType)) {
            return resolveExternalDbDispatcher(cipher).testConnection(cfg);
        }
        if ("API_WEBHOOK".equals(routeType)) {
            IotWebhookDispatcher dispatcher = webhookDispatcher != null
                    ? webhookDispatcher
                    : new IotWebhookDispatcher(routeRuleMapper, securityGuard);
            dispatcher.setSecretCipher(cipher);
            return dispatcher.testConnection(cfg);
        }
        throw new ServiceException("仅 Webhook、MQ 与外部数据库路由支持连通性测试", 400);
    }

    private void validateRouteConfig(String routeType, String tenantId, JSONObject cfg) {
        if ("API_WEBHOOK".equals(routeType)) {
            securityGuard.validateWebhookUrl(cfg.getStr("url"));
        } else if ("OSS_FILE".equals(routeType)) {
            String safePrefix = securityGuard.validateOssFileRoute(cfg.getStr("ossConfigKey"), tenantId, cfg.getStr("pathSuffix"));
            cfg.set("resolvedPrefix", safePrefix);
        } else if (IotMqDispatcher.ROUTE_TYPE.equals(routeType)) {
            resolveMqDispatcher(resolveCipher()).validateConfig(cfg);
        } else if (IotExternalDbDispatcher.ROUTE_TYPE.equals(routeType)) {
            resolveExternalDbDispatcher(resolveCipher()).validateConfig(cfg);
        }
    }

    private IotRouteSecretCipher resolveCipher() {
        return routeSecretCipher != null ? routeSecretCipher : new IotRouteSecretCipher();
    }

    private IotMqDispatcher resolveMqDispatcher(IotRouteSecretCipher cipher) {
        return mqDispatcher != null ? mqDispatcher : new IotMqDispatcher(routeRuleMapper, securityGuard, cipher);
    }

    private IotExternalDbDispatcher resolveExternalDbDispatcher(IotRouteSecretCipher cipher) {
        return externalDbDispatcher != null ? externalDbDispatcher : new IotExternalDbDispatcher(routeRuleMapper, securityGuard, cipher);
    }

    private IotRouteRule toMaskedCopy(IotRouteRule source) {
        IotRouteRule copy = new IotRouteRule();
        copy.setId(source.getId());
        copy.setTenantId(source.getTenantId());
        copy.setProductId(source.getProductId());
        copy.setName(source.getName());
        copy.setRouteType(source.getRouteType());
        copy.setConfigJson(resolveCipher().maskConfigForView(source.getConfigJson()));
        copy.setEnabled(source.getEnabled());
        copy.setRevision(source.getRevision());
        copy.setDelFlag(source.getDelFlag());
        copy.setCreateBy(source.getCreateBy());
        copy.setCreateTime(source.getCreateTime());
        copy.setUpdateTime(source.getUpdateTime());
        return copy;
    }

    private static JSONObject parseConfigSafe(String rawJson, String errMsg) {
        if (StringUtils.isBlank(rawJson)) {
            return new JSONObject();
        }
        try {
            return JSONUtil.parseObj(rawJson);
        } catch (Exception ex) {
            throw new ServiceException(errMsg, 400);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteRoute(String productId, String routeId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        IotRouteRule existing = routeRuleMapper.selectOne(new LambdaQueryWrapper<IotRouteRule>()
                .eq(IotRouteRule::getId, routeId)
                .eq(IotRouteRule::getTenantId, tenantId)
                .eq(IotRouteRule::getProductId, productId));
        if (existing != null) {
            routeRuleMapper.deleteById(existing.getId());
        }
    }

    public Map<String, Object> listRouteLogs(String productId, String routeType, String status, int pageNum, int pageSize) {
        if (deliveryLogService == null) {
            Map<String, Object> empty = new LinkedHashMap<String, Object>();
            empty.put("rows", Collections.emptyList());
            empty.put("total", 0L);
            empty.put("pageNum", Math.max(1, pageNum));
            empty.put("pageSize", Math.max(1, pageSize));
            return empty;
        }
        return deliveryLogService.listPage(productId, routeType, status, pageNum, pageSize);
    }

    public Map<String, Object> retryRouteLog(String productId, String logId) {
        String tenantId = ProAuthContext.requireTenantId();
        if (deliveryLogService == null) {
            throw new ServiceException("投递日志服务不可用", 503);
        }
        com.ruoyi.vlstream.pro.iot.entity.IotRouteDeliveryLog entry = deliveryLogService.requireOwnedLog(productId, logId, tenantId);
        IotRouteRule rule = routeRuleMapper.selectOne(new LambdaQueryWrapper<IotRouteRule>()
                .eq(IotRouteRule::getId, entry.getRouteId())
                .eq(IotRouteRule::getTenantId, tenantId)
                .eq(IotRouteRule::getProductId, productId)
                .eq(IotRouteRule::getDelFlag, "0"));
        if (rule == null) {
            throw new ServiceException("原转发规则已删除，无法重试", 404);
        }
        String productKey = productService.resolveProductKeyBestEffort(productId, tenantId);
        IotRouteSecretCipher cipher = resolveCipher();
        boolean ok;
        if ("API_WEBHOOK".equalsIgnoreCase(rule.getRouteType())) {
            ok = (webhookDispatcher != null ? webhookDispatcher : new IotWebhookDispatcher(routeRuleMapper, securityGuard))
                    .retryDelivery(rule, entry.getDeviceId(), entry.getEventType(), entry.getPayloadJson());
        } else if (IotMqDispatcher.ROUTE_TYPE.equalsIgnoreCase(rule.getRouteType())) {
            ok = resolveMqDispatcher(cipher).retryDelivery(rule, productKey, entry.getDeviceId(), entry.getEventType(), entry.getPayloadJson());
        } else if (IotExternalDbDispatcher.ROUTE_TYPE.equalsIgnoreCase(rule.getRouteType())) {
            ok = resolveExternalDbDispatcher(cipher).retryDelivery(rule, productKey, entry.getDeviceId(), entry.getEventType(), entry.getPayloadJson());
        } else {
            throw new ServiceException("该路由类型暂不支持手动重试: " + rule.getRouteType(), 400);
        }
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("retried", true);
        result.put("success", ok);
        result.put("routeId", rule.getId());
        result.put("routeType", rule.getRouteType());
        return result;
    }

    // --- Protocol Codecs ---

    public List<IotProtocolCodec> listCodecs(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        return codecMapper.selectList(new LambdaQueryWrapper<IotProtocolCodec>()
                .eq(IotProtocolCodec::getTenantId, tenantId)
                .eq(IotProtocolCodec::getProductId, productId)
                .eq(IotProtocolCodec::getDelFlag, "0")
                .orderByDesc(IotProtocolCodec::getCreateTime));
    }

    @Transactional(rollbackFor = Exception.class)
    public IotProtocolCodec saveCodec(String productId, IotProtocolCodec input) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        if (input == null || StringUtils.isBlank(input.getName())) {
            throw new ServiceException("编解码器名称不能为空", 400);
        }
        securityGuard.validateCodecDefinition(input.getCodecType(), input.getName(), input.getScriptContent());
        securityGuard.validateCodecDefinition(input.getCodecType(), input.getName(), input.getMappingJson());
        validateCodecCompilation(input.getCodecType(), input.getScriptContent(), input.getMappingJson(),
                input.getEnabled() == null || Integer.valueOf(1).equals(input.getEnabled()));

        Date now = new Date();
        IotProtocolCodec codec = StringUtils.isNotBlank(input.getId())
                ? codecMapper.selectOne(new LambdaQueryWrapper<IotProtocolCodec>()
                        .eq(IotProtocolCodec::getId, input.getId())
                        .eq(IotProtocolCodec::getTenantId, tenantId)
                        .eq(IotProtocolCodec::getProductId, productId))
                : null;
        boolean isNew = codec == null;
        if (isNew) {
            codec = new IotProtocolCodec();
            codec.setId(UUID.randomUUID().toString());
            codec.setTenantId(tenantId);
            codec.setProductId(productId);
            codec.setRevision(1);
            codec.setDelFlag("0");
            codec.setCreateBy(ProAuthContext.currentUsername());
            codec.setCreateTime(now);
        }
        codec.setName(input.getName().trim());
        codec.setCodecType(StringUtils.defaultIfBlank(input.getCodecType(), "JSONPATH"));
        codec.setDirection(StringUtils.defaultIfBlank(input.getDirection(), StringUtils.defaultIfBlank(codec.getDirection(), "BOTH")));
        if (StringUtils.isNotBlank(input.getSourceParserUid())) {
            codec.setSourceParserUid(input.getSourceParserUid());
            codec.setSourceParserVersion(input.getSourceParserVersion());
        }
        codec.setScriptContent(input.getScriptContent());
        codec.setMappingJson(StringUtils.defaultIfBlank(input.getMappingJson(), "{}"));
        codec.setEnabled(input.getEnabled() == null ? 1 : input.getEnabled());
        codec.setUpdateTime(now);

        if (isNew) {
            codecMapper.insert(codec);
        } else {
            codecMapper.updateById(codec);
        }
        // Keep a single active codec per overlapping direction (UPLINK and DOWNLINK can coexist independently).
        if (Integer.valueOf(1).equals(codec.getEnabled())) {
            List<IotProtocolCodec> siblings = codecMapper.selectList(new LambdaQueryWrapper<IotProtocolCodec>()
                    .eq(IotProtocolCodec::getTenantId, tenantId)
                    .eq(IotProtocolCodec::getProductId, productId)
                    .eq(IotProtocolCodec::getEnabled, 1)
                    .eq(IotProtocolCodec::getDelFlag, "0")
                    .ne(IotProtocolCodec::getId, codec.getId()));
            if (siblings != null) {
                for (IotProtocolCodec sibling : siblings) {
                    if (IotPayloadCodecDecoder.directionsOverlap(codec.getDirection(), sibling.getDirection())) {
                        sibling.setEnabled(0);
                        sibling.setUpdateTime(now);
                        codecMapper.updateById(sibling);
                    }
                }
            }
        }
        return codec;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteCodec(String productId, String codecId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        IotProtocolCodec existing = codecMapper.selectOne(new LambdaQueryWrapper<IotProtocolCodec>()
                .eq(IotProtocolCodec::getId, codecId)
                .eq(IotProtocolCodec::getTenantId, tenantId)
                .eq(IotProtocolCodec::getProductId, productId));
        if (existing != null) {
            codecMapper.deleteById(existing.getId());
        }
    }

    private boolean isInCooldown(IotRuleTrigger trigger, String tenantId, String deviceId, Date now) {
        int cooldown = trigger.getCooldownSeconds() == null ? 60 : trigger.getCooldownSeconds();
        String key = tenantId + ":" + trigger.getId() + ":" + deviceId;
        Long lastDeviceTs = lastTriggeredByDevice.get(key);
        if (lastDeviceTs != null) {
            return now.getTime() - lastDeviceTs < cooldown * 1000L;
        }
        return false;
    }

    private static void validateCodecCompilation(String rawType, String scriptContent, String mappingJson, boolean enabled) {
        String codecType = StringUtils.upperCase(StringUtils.defaultIfBlank(rawType, "JSONPATH").trim(), Locale.ROOT);
        try {
            if ("TAG_RULE".equals(codecType) || "PROTO_TAG".equals(codecType)) {
                if (StringUtils.isBlank(scriptContent)) {
                    throw new ServiceException("协议标签规则不能为空", 400);
                }
                com.ruoyi.vlstream.pro.iot.codec.IotCodecLuaCompiler.CompiledCodec compiled =
                        com.ruoyi.vlstream.pro.iot.codec.IotCodecLuaCompiler.compileTagRule(scriptContent, mappingJson);
                com.ruoyi.vlstream.pro.iot.codec.IotLuaSandboxEngine.validateSyntax(compiled.getLuaScript());
            } else if ("JSONPATH".equals(codecType)) {
                if (StringUtils.isNotBlank(mappingJson) && !JSONUtil.isTypeJSONObject(mappingJson.trim())) {
                    throw new ServiceException("JSONPath 映射必须为合法的 JSON 对象", 400);
                }
                com.ruoyi.vlstream.pro.iot.codec.IotCodecLuaCompiler.CompiledCodec compiled =
                        com.ruoyi.vlstream.pro.iot.codec.IotCodecLuaCompiler.compileJsonPath(scriptContent, mappingJson);
                com.ruoyi.vlstream.pro.iot.codec.IotLuaSandboxEngine.validateSyntax(compiled.getLuaScript());
            } else if (enabled && StringUtils.isBlank(scriptContent)) {
                throw new ServiceException("启用编解码器前请先填写脚本内容", 400);
            } else if (StringUtils.isNotBlank(scriptContent) && com.ruoyi.vlstream.pro.iot.codec.IotSandboxCodecRunner.isLuaScript(codecType, scriptContent)) {
                com.ruoyi.vlstream.pro.iot.codec.IotLuaSandboxEngine.validateSyntax(scriptContent);
            }
        } catch (ServiceException se) {
            throw se;
        } catch (Exception ex) {
            throw new ServiceException("编解码脚本编译/语法校验未通过: " + StringUtils.left(ex.getMessage(), 220), 400);
        }
    }

    private void validateM2mLinkageTarget(String tenantId, String targetDeviceId, String serviceId, String paramsJson) {
        if (StringUtils.isAnyBlank(targetDeviceId, serviceId)) {
            throw new ServiceException("开启 M2M 联动时必须选择目标设备与目标服务", 400);
        }
        String targetProductId = null;
        if (deviceService != null) {
            com.ruoyi.vlstream.pro.iot.entity.IotDevice targetDev = deviceService.requireOwnedDevice(targetDeviceId.trim(), tenantId);
            targetProductId = targetDev.getProductId();
        } else if (deviceMapper != null) {
            com.ruoyi.vlstream.pro.iot.entity.IotDevice targetDev = deviceMapper.selectOne(
                    new LambdaQueryWrapper<com.ruoyi.vlstream.pro.iot.entity.IotDevice>()
                            .eq(com.ruoyi.vlstream.pro.iot.entity.IotDevice::getTenantId, tenantId)
                            .eq(com.ruoyi.vlstream.pro.iot.entity.IotDevice::getDeviceId, targetDeviceId.trim())
                            .eq(com.ruoyi.vlstream.pro.iot.entity.IotDevice::getDelFlag, "0"));
            if (targetDev == null) {
                throw new ServiceException("M2M 联动目标设备不存在或无权访问", 400);
            }
            targetProductId = targetDev.getProductId();
        }
        if (StringUtils.isNotBlank(targetProductId)) {
            String targetTsl = productService.resolveEffectiveTslJson(targetProductId, tenantId);
            if (!tslValidator.indexServices(targetTsl).containsKey(serviceId.trim())) {
                throw new ServiceException("M2M 目标设备模型未定义服务: " + serviceId, 400);
            }
            if (StringUtils.isNotBlank(paramsJson)) {
                if (!JSONUtil.isTypeJSONObject(paramsJson.trim())) {
                    throw new ServiceException("M2M 联动参数必须为合法 JSON 对象", 400);
                }
                tslValidator.validateServiceParams(targetTsl, serviceId.trim(), JSONUtil.parseObj(paramsJson.trim()));
            }
        }
    }

    private static void validateTriggerConditionForType(JSONObject propDef, IotRuleTrigger trigger) {
        if (propDef == null || trigger == null) return;
        String dt = StringUtils.upperCase(StringUtils.trimToEmpty(propDef.getStr("dataType")), Locale.ROOT);
        String op = StringUtils.upperCase(StringUtils.defaultIfBlank(trigger.getConditionOp(), "GT"), Locale.ROOT);
        boolean isNumeric = "INT".equals(dt) || "INT32".equals(dt) || "INT64".equals(dt) || "LONG".equals(dt)
                || "FLOAT".equals(dt) || "FLOAT32".equals(dt) || "DOUBLE".equals(dt) || "FLOAT64".equals(dt) || "NUMERIC".equals(dt);
        if (isNumeric) {
            if (!Arrays.asList("GT", "GTE", "LT", "LTE", "EQ", "NEQ", "OUT_OF_RANGE").contains(op)) {
                throw new ServiceException("数值属性不支持操作符: " + op, 400);
            }
            return;
        }
        if ("BOOL".equals(dt) || "BOOLEAN".equals(dt) || "ENUM".equals(dt)) {
            if (!"EQ".equals(op) && !"NEQ".equals(op)) {
                throw new ServiceException(dt + " 属性仅支持等于(EQ)或不等于(NEQ)条件", 400);
            }
            if (StringUtils.isBlank(trigger.getThresholdValue()) && trigger.getThresholdX() == null) {
                throw new ServiceException("请填写目标匹配值", 400);
            }
            return;
        }
        if (!Arrays.asList("EQ", "NEQ", "CONTAINS", "NOT_CONTAINS").contains(op)) {
            throw new ServiceException(dt + " 属性仅支持等于/不等于/包含/不包含条件", 400);
        }
        if (StringUtils.isBlank(trigger.getThresholdValue()) && trigger.getThresholdX() == null) {
            throw new ServiceException("请填写目标匹配文本", 400);
        }
    }

    private static boolean matchesCondition(IotRuleTrigger trigger, Object rawValue) {
        if (rawValue == null) {
            return false;
        }
        String op = StringUtils.upperCase(trigger.getConditionOp(), Locale.ROOT);
        String rawStr = String.valueOf(rawValue);
        String targetStr = StringUtils.trimToNull(trigger.getThresholdValue());
        if ("CONTAINS".equals(op)) {
            return targetStr != null && rawStr.contains(targetStr);
        }
        if ("NOT_CONTAINS".equals(op)) {
            return targetStr != null && !rawStr.contains(targetStr);
        }
        if ("EQ".equals(op) || "NEQ".equals(op)) {
            boolean equal;
            if (targetStr != null) {
                if (rawValue instanceof Boolean || "true".equalsIgnoreCase(targetStr) || "false".equalsIgnoreCase(targetStr)) {
                    boolean actualBool = rawValue instanceof Boolean ? (Boolean) rawValue : ("true".equalsIgnoreCase(rawStr) || "1".equals(rawStr));
                    boolean expectedBool = "true".equalsIgnoreCase(targetStr) || "1".equals(targetStr);
                    equal = actualBool == expectedBool;
                } else if (rawValue instanceof Number) {
                    try {
                        equal = Double.compare(((Number) rawValue).doubleValue(), Double.parseDouble(targetStr)) == 0;
                    } catch (NumberFormatException ex) {
                        equal = rawStr.equals(targetStr);
                    }
                } else {
                    equal = rawStr.equals(targetStr);
                }
            } else if (trigger.getThresholdX() != null && rawValue instanceof Number) {
                equal = Double.compare(((Number) rawValue).doubleValue(), trigger.getThresholdX()) == 0;
            } else {
                equal = rawStr.equals(String.valueOf(trigger.getThresholdX()));
            }
            return "EQ".equals(op) ? equal : !equal;
        }
        double val;
        if (rawValue instanceof Number) {
            val = ((Number) rawValue).doubleValue();
        } else {
            try {
                val = Double.parseDouble(rawStr);
            } catch (NumberFormatException ex) {
                return false;
            }
        }
        Double x = trigger.getThresholdX();
        Double y = trigger.getThresholdY();
        if ("GT".equals(op) && x != null) return val > x;
        if ("GTE".equals(op) && x != null) return val >= x;
        if ("LT".equals(op) && x != null) return val < x;
        if ("LTE".equals(op) && x != null) return val <= x;
        if ("OUT_OF_RANGE".equals(op) && x != null && y != null) return val > x || val < y;
        return false;
    }

    private static String formatAlarmMessage(IotRuleTrigger trigger, String deviceId, Object rawVal) {
        String tpl = StringUtils.defaultIfBlank(trigger.getAlarmTemplate(), "设备 ${deviceId} 触发告警: ${identifier}=${value}");
        return tpl.replace("${deviceId}", StringUtils.defaultString(deviceId))
                .replace("${identifier}", StringUtils.defaultString(trigger.getIdentifier()))
                .replace("${value}", String.valueOf(rawVal));
    }
}
