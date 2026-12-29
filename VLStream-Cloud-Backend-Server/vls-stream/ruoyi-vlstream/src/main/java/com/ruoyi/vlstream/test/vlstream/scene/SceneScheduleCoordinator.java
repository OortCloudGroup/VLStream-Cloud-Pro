package com.ruoyi.vlstream.test.vlstream.scene;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.vlstream.test.vlstream.cloudai.CloudDeviceService;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsAlgorithmModelMapper;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.AlgorithmModel;
import com.ruoyi.vlstream.test.vlstream.service.ModelArtifactObjectStore;
import com.ruoyi.vlstream.test.vlstream.service.VlsMqttBusService;
import com.ruoyi.vlstream.test.vlstream.service.VlsMqttProtocol;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 端云协同场景治理调度器。
 * - 每 30 秒按北京时间评估各摄像头当前生效的算法规则集合与下次切换时刻；
 * - VLSTREAM 边缘盒子优先经 VlsMqttBusService 下发 action=sceneGovernanceSync 指令（缺少模型标记 MODEL_MISSING）；
 * - RTSP/ONVIF/GB28181/ISUP/DAHUA/CUSTOM 等云端源记录 CLOUD_AI 生效快照供云端协调器消费。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SceneScheduleCoordinator {

    private final SceneScheduleRuleMapper ruleMapper;
    private final CameraScheduleStateMapper stateMapper;
    private final VlsAlgorithmModelMapper modelMapper;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private VlsMqttBusService mqttBusService;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private CloudDeviceService cloudDeviceService;

    @Scheduled(fixedDelayString = "${vlstream.scene-schedule.poll-delay-ms:30000}", initialDelay = 25000)
    public void scheduledTick() {
        try {
            reconcileAll(ZonedDateTime.now(SceneTimeWindowEvaluator.BEIJING));
        } catch (Exception ex) {
            log.debug("场景治理定时调度跳过：{}", ex.getMessage());
        }
    }

    public int reconcileAll(ZonedDateTime now) {
        List<SceneScheduleRule> rules = ruleMapper.selectList(new LambdaQueryWrapper<SceneScheduleRule>()
                .eq(SceneScheduleRule::getEnabled, Boolean.TRUE));
        if (rules == null || rules.isEmpty()) {
            return 0;
        }
        Map<String, List<SceneScheduleRule>> byCamera = new LinkedHashMap<String, List<SceneScheduleRule>>();
        for (SceneScheduleRule r : rules) {
            String key = r.getTenantId() + "|" + r.resolvedCameraKey();
            byCamera.computeIfAbsent(key, k -> new ArrayList<SceneScheduleRule>()).add(r);
        }
        int updated = 0;
        for (List<SceneScheduleRule> group : byCamera.values()) {
            reconcileCameraGroup(group.get(0).getTenantId(), group.get(0).resolvedCameraKey(), group, now, false);
            updated++;
        }
        return updated;
    }

    public CameraScheduleState applyCameraNow(String tenantId, String cameraKey, ZonedDateTime now) {
        return applyCameraNow(tenantId, cameraKey, now, null);
    }

    public CameraScheduleState applyCameraNow(String tenantId, String cameraKey, ZonedDateTime now, SceneScheduleRule removedRule) {
        String[] parts = cameraKey.split(":", 3);
        LambdaQueryWrapper<SceneScheduleRule> q = new LambdaQueryWrapper<SceneScheduleRule>()
                .eq(SceneScheduleRule::getTenantId, tenantId)
                .eq(SceneScheduleRule::getEnabled, Boolean.TRUE);
        if (parts.length >= 2) {
            q.eq(SceneScheduleRule::getDeviceProtocol, parts[0])
                    .eq(SceneScheduleRule::getDeviceRowId, parts[1]);
        }
        if (parts.length == 3) {
            q.eq(SceneScheduleRule::getChannelId, parts[2]);
        }
        List<SceneScheduleRule> rules = ruleMapper.selectList(q);
        List<SceneScheduleRule> activePool = rules == null ? new ArrayList<SceneScheduleRule>() : new ArrayList<SceneScheduleRule>(rules);
        List<SceneScheduleRule> channelPool = new ArrayList<SceneScheduleRule>(activePool);
        if (removedRule != null) {
            channelPool.add(removedRule);
        }
        return reconcileCameraGroup(tenantId, cameraKey, activePool, channelPool, now, true);
    }

    CameraScheduleState reconcileCameraGroup(String tenantId, String cameraKey,
                                             List<SceneScheduleRule> rules,
                                             ZonedDateTime now, boolean forceDispatch) {
        return reconcileCameraGroup(tenantId, cameraKey, rules, rules, now, forceDispatch);
    }

    CameraScheduleState reconcileCameraGroup(String tenantId, String cameraKey,
                                             List<SceneScheduleRule> rules,
                                             List<SceneScheduleRule> channelContextRules,
                                             ZonedDateTime now, boolean forceDispatch) {
        List<SceneScheduleRule> active = SceneTimeWindowEvaluator.activeRulesAt(rules, now);
        ZonedDateTime nextSwitch = SceneTimeWindowEvaluator.nextSwitchAfter(rules, now);
        List<SceneScheduleRule> nextActive = nextSwitch == null
                ? new ArrayList<SceneScheduleRule>()
                : SceneTimeWindowEvaluator.activeRulesAt(rules, nextSwitch.plusSeconds(1));

        List<String> activeIds = new ArrayList<String>();
        List<Map<String, Object>> activeAlgos = new ArrayList<Map<String, Object>>();
        for (SceneScheduleRule r : active) {
            activeIds.add(String.valueOf(r.getId()));
            activeAlgos.add(algoSummary(r));
        }
        List<Map<String, Object>> nextAlgos = new ArrayList<Map<String, Object>>();
        for (SceneScheduleRule r : nextActive) {
            nextAlgos.add(algoSummary(r));
        }

        String activeIdsJson = writeJson(activeIds);
        String activeAlgosJson = writeJson(activeAlgos);
        String nextAlgosJson = writeJson(nextAlgos);
        Date nextSwitchDate = nextSwitch == null ? null : Date.from(nextSwitch.toInstant());
        String deviceName = !rules.isEmpty() ? StringUtils.defaultIfBlank(rules.get(0).getDeviceName(), cameraKey)
                : (!channelContextRules.isEmpty() ? StringUtils.defaultIfBlank(channelContextRules.get(0).getDeviceName(), cameraKey) : cameraKey);

        CameraScheduleState existing = stateMapper.selectOne(new LambdaQueryWrapper<CameraScheduleState>()
                .eq(CameraScheduleState::getTenantId, tenantId)
                .eq(CameraScheduleState::getCameraKey, cameraKey)
                .last("LIMIT 1"));

        boolean changed = forceDispatch
                || existing == null
                || !Objects.equals(existing.getActiveRuleIdsJson(), activeIdsJson)
                || !Objects.equals(existing.getActiveAlgorithmsJson(), activeAlgosJson)
                || "PENDING".equals(existing.getSyncStatus())
                || "FAILED".equals(existing.getSyncStatus())
                || "MODEL_MISSING".equals(existing.getSyncStatus());

        String syncChannel = resolveSyncChannel(channelContextRules);
        String syncStatus = existing == null ? "IDLE" : existing.getSyncStatus();
        String syncMessage = existing == null ? "当前时段无激活算法" : existing.getSyncMessage();

        if (changed) {
            DispatchResult res = dispatch(tenantId, cameraKey, channelContextRules, active, nextSwitchDate, syncChannel);
            syncChannel = res.channel;
            syncStatus = res.status;
            syncMessage = res.message;
        }

        Date nowDate = Date.from(now.toInstant());
        if (existing == null) {
            CameraScheduleState created = new CameraScheduleState();
            created.setId(IdWorker.getId());
            created.setTenantId(tenantId);
            created.setCameraKey(cameraKey);
            created.setDeviceName(deviceName);
            created.setActiveRuleIdsJson(activeIdsJson);
            created.setActiveAlgorithmsJson(activeAlgosJson);
            created.setNextSwitchAt(nextSwitchDate);
            created.setNextAlgorithmsJson(nextAlgosJson);
            created.setSyncChannel(syncChannel);
            created.setSyncStatus(syncStatus);
            created.setSyncMessage(syncMessage);
            created.setLastSyncedAt(changed ? nowDate : null);
            created.setCreateTime(nowDate);
            created.setUpdateTime(nowDate);
            stateMapper.insert(created);
            return created;
        }

        existing.setDeviceName(deviceName);
        existing.setActiveRuleIdsJson(activeIdsJson);
        existing.setActiveAlgorithmsJson(activeAlgosJson);
        existing.setNextSwitchAt(nextSwitchDate);
        existing.setNextAlgorithmsJson(nextAlgosJson);
        existing.setSyncChannel(syncChannel);
        existing.setSyncStatus(syncStatus);
        existing.setSyncMessage(syncMessage);
        if (changed) {
            existing.setLastSyncedAt(nowDate);
        }
        existing.setUpdateTime(nowDate);
        stateMapper.updateById(existing);
        return existing;
    }

    private DispatchResult dispatch(String tenantId, String cameraKey, List<SceneScheduleRule> allRules,
                                    List<SceneScheduleRule> active, Date nextSwitchAt, String channel) {
        if ("NONE".equals(channel)) {
            return new DispatchResult("NONE", "IDLE", "当前时段无激活算法，已释放推理槽位");
        }
        // 检查是否存在缺失模型文件的规则
        for (SceneScheduleRule r : active) {
            if (r.getModelId() != null) {
                AlgorithmModel m = modelMapper.selectById(r.getModelId());
                boolean crossTenant = m != null && StringUtils.isNotBlank(m.getTenantId())
                        && StringUtils.isNotBlank(r.getTenantId()) && !Objects.equals(r.getTenantId(), m.getTenantId());
                if (m == null || crossTenant || (StringUtils.isBlank(m.getModelPath())
                        && StringUtils.isBlank(m.getOmModelOutputPath())
                        && StringUtils.isBlank(m.getRknnModelPath()))) {
                    return new DispatchResult(channel, "MODEL_MISSING",
                            "算法「" + r.getAlgorithmName() + "」缺少可用模型产物，请先在模型库完成训练或转换");
                }
            }
        }
        List<SceneScheduleRule> activeEdge = new ArrayList<SceneScheduleRule>();
        List<SceneScheduleRule> activeCloud = new ArrayList<SceneScheduleRule>();
        for (SceneScheduleRule r : active) {
            if (isEdgeRule(r)) {
                activeEdge.add(r);
            } else {
                activeCloud.add(r);
            }
        }
        boolean edgeSynced = true;
        String edgeMsg = "";
        if ("EDGE_MQTT".equals(channel) || "HYBRID".equals(channel)) {
            String businessId = findBusinessId(allRules);
            if (StringUtils.isBlank(businessId)) {
                edgeSynced = false;
                edgeMsg = "边缘设备缺少 MQTT 业务设备号，无法下发切换指令";
            } else if (mqttBusService == null) {
                edgeSynced = false;
                edgeMsg = "MQTT 消息总线未启用";
            } else {
                try {
                    Map<String, Object> body = new LinkedHashMap<String, Object>();
                    body.put("cameraKey", cameraKey);
                    body.put("channelId", allRules.isEmpty() ? "1" : allRules.get(0).getChannelId());
                    body.put("nextSwitchAt", nextSwitchAt == null ? null : nextSwitchAt.getTime());
                    List<Map<String, Object>> tasks = new ArrayList<Map<String, Object>>();
                    for (SceneScheduleRule r : activeEdge) {
                        tasks.add(algoSummary(r));
                    }
                    body.put("activeRules", tasks);

                    Map<String, Object> payload = new LinkedHashMap<String, Object>();
                    payload.put("ver", VlsMqttProtocol.VERSION);
                    payload.put("msgId", UUID.randomUUID().toString());
                    payload.put("from", VlsMqttProtocol.PLATFORM_TO_DEVICE);
                    payload.put("mainBizType", VlsMqttProtocol.AI_BIZ);
                    payload.put("subBizType", "sceneGovernance");
                    payload.put("action", "sceneGovernanceSync");
                    payload.put("timestamp", System.currentTimeMillis());
                    payload.put("data", body);

                    String topic = VlsMqttProtocol.deviceBusTopic(businessId);
                    mqttBusService.publish(topic, payload);
                    edgeMsg = activeEdge.isEmpty() ? "已下发空闲指令停用当前边缘算法" : ("已下发 " + activeEdge.size() + " 条生效算法至边缘设备");
                } catch (Exception ex) {
                    log.warn("sceneGovernanceSync MQTT 下发失败 cameraKey={} err={}", cameraKey, ex.getMessage());
                    edgeSynced = false;
                    edgeMsg = "MQTT 下发失败：" + ex.getMessage();
                }
            }
        }
        String cloudMsg = "";
        if ("CLOUD_AI".equals(channel) || "HYBRID".equals(channel)) {
            cloudMsg = reconcileCloudBindings(tenantId, cameraKey, allRules, activeCloud);
        }
        if ("EDGE_MQTT".equals(channel)) {
            return new DispatchResult(channel, edgeSynced ? "SYNCED" : "FAILED", edgeMsg);
        }
        if ("HYBRID".equals(channel)) {
            return new DispatchResult(channel, edgeSynced ? "SYNCED" : "FAILED", edgeMsg + "；" + cloudMsg);
        }
        if (activeCloud.isEmpty() && cloudMsg.isEmpty()) {
            return new DispatchResult("CLOUD_AI", "IDLE", "当前时段无激活算法，已释放推理槽位");
        }
        return new DispatchResult("CLOUD_AI", "SYNCED", cloudMsg);
    }

    /**
     * 当规则关联的摄像头与算法已在「算法配置(vls_cloud_device_binding)」完成准入绑定时，
     * 按排班窗口自动启停该绑定并通知 CloudDeviceCoordinator 收尾/重拉 GPU 任务。
     */
    private String reconcileCloudBindings(String tenantId, String cameraKey,
                                          List<SceneScheduleRule> allRules,
                                          List<SceneScheduleRule> activeCloud) {
        if (jdbcTemplate == null || cloudDeviceService == null) {
            return "已刷新云端推理排班快照（当前激活 " + activeCloud.size() + " 条算法）";
        }
        String scope;
        try {
            scope = cloudDeviceService.executionScope();
        } catch (Exception ex) {
            return "已刷新云端排班快照（执行环境未就绪，未切换 GPU 绑定）";
        }
        Map<String, Boolean> desired = new LinkedHashMap<String, Boolean>();
        Map<String, Long> actorByAlgo = new LinkedHashMap<String, Long>();
        for (SceneScheduleRule r : allRules) {
            if (!isEdgeRule(r) && r.getAlgorithmId() != null && r.getActorId() != null) {
                desired.put(String.valueOf(r.getAlgorithmId()), Boolean.FALSE);
                actorByAlgo.put(String.valueOf(r.getAlgorithmId()), r.getActorId());
            }
        }
        for (SceneScheduleRule r : activeCloud) {
            if (r.getAlgorithmId() != null && r.getActorId() != null) {
                desired.put(String.valueOf(r.getAlgorithmId()), Boolean.TRUE);
                actorByAlgo.put(String.valueOf(r.getAlgorithmId()), r.getActorId());
            }
        }
        if (desired.isEmpty()) {
            return "已刷新云端排班快照（未绑定算法ID，仅作展示；如需自动启停 GPU 请在算法配置中完成绑定）";
        }
        String hashedCam = ModelArtifactObjectStore.hash(cameraKey);
        int toggled = 0;
        int missingBinding = 0;
        try {
            for (Map.Entry<String, Boolean> entry : desired.entrySet()) {
                String algoId = entry.getKey();
                boolean wantEnabled = Boolean.TRUE.equals(entry.getValue());
                String actorId = String.valueOf(actorByAlgo.get(algoId));
                List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                        "SELECT id, group_id, enabled FROM vls_cloud_device_binding "
                                + "WHERE tenant_id=? AND actor_id=? AND scope=? AND camera_key=? AND algorithm_id=?",
                        tenantId, actorId, scope, hashedCam, algoId);
                if (rows == null || rows.isEmpty()) {
                    missingBinding++;
                    continue;
                }
                for (Map<String, Object> row : rows) {
                    boolean curEnabled = Boolean.TRUE.equals(row.get("enabled"))
                            || "1".equals(String.valueOf(row.get("enabled")));
                    if (curEnabled != wantEnabled) {
                        jdbcTemplate.update("UPDATE vls_cloud_device_binding SET enabled=?, revision=revision+1 WHERE id=?",
                                wantEnabled ? 1 : 0, row.get("id"));
                        String groupId = String.valueOf(row.get("group_id"));
                        jdbcTemplate.update("UPDATE vls_cloud_device_group SET revision=revision+1, retry_at=0 WHERE id=?",
                                groupId);
                        jdbcTemplate.update("UPDATE vls_cloud_device_run SET cancel_requested=1, message='场景治理排班切换，正在重应用' "
                                + "WHERE scene_id=? AND state NOT IN ('COMPLETED','FAILED','CANCELLED','SKIPPED')", groupId);
                        toggled++;
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("云端 GPU 绑定排班切换异常 cameraKey={} err={}", cameraKey, ex.getMessage());
            return "已刷新云端排班快照，但切换 GPU 绑定失败：" + ex.getMessage();
        }
        if (toggled > 0) {
            return "已自动切换 " + toggled + " 条云端 GPU 推理绑定（当前激活 " + activeCloud.size() + " 条）";
        }
        if (missingBinding > 0) {
            return "已刷新云端排班快照（" + missingBinding + " 条规则尚未在「算法配置」绑定 GPU 推理任务）";
        }
        return "已刷新云端推理排班快照（当前激活 " + activeCloud.size() + " 条算法）";
    }

    private static boolean isEdgeRule(SceneScheduleRule r) {
        String mode = StringUtils.upperCase(StringUtils.defaultIfBlank(r.getExecutionMode(), "AUTO"), Locale.ROOT);
        String proto = StringUtils.upperCase(StringUtils.defaultIfBlank(r.getDeviceProtocol(), ""), Locale.ROOT);
        return "EDGE".equals(mode) || ("AUTO".equals(mode) && "VLSTREAM".equals(proto));
    }

    private String resolveSyncChannel(List<SceneScheduleRule> allRules) {
        if (allRules == null || allRules.isEmpty()) {
            return "NONE";
        }
        boolean hasEdge = false;
        boolean hasCloud = false;
        for (SceneScheduleRule r : allRules) {
            if (isEdgeRule(r)) {
                hasEdge = true;
            } else {
                hasCloud = true;
            }
        }
        if (hasEdge && hasCloud) {
            return "HYBRID";
        }
        if (hasEdge) {
            return "EDGE_MQTT";
        }
        return "CLOUD_AI";
    }

    private static String findBusinessId(List<SceneScheduleRule> rules) {
        for (SceneScheduleRule r : rules) {
            if (StringUtils.isNotBlank(r.getDeviceBusinessId())) {
                return r.getDeviceBusinessId().trim();
            }
        }
        return null;
    }

    private static Map<String, Object> algoSummary(SceneScheduleRule r) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("ruleId", String.valueOf(r.getId()));
        m.put("ruleName", r.getRuleName());
        m.put("algorithmId", r.getAlgorithmId() == null ? null : String.valueOf(r.getAlgorithmId()));
        m.put("modelId", r.getModelId() == null ? null : String.valueOf(r.getModelId()));
        m.put("algorithmName", r.getAlgorithmName());
        m.put("eventType", r.getEventType());
        m.put("eventLabel", r.getEventLabel());
        m.put("confidence", r.getConfidence());
        m.put("confirmFrames", r.getConfirmFrames());
        m.put("cooldownSeconds", r.getCooldownSeconds());
        m.put("severity", r.getSeverity());
        m.put("color", r.getColor());
        m.put("startTime", r.getStartTime());
        m.put("endTime", r.getEndTime());
        m.put("executionMode", r.getExecutionMode());
        m.put("vlmReviewEnabled", Boolean.TRUE.equals(r.getVlmReviewEnabled()));
        m.put("autoWorkOrder", Boolean.TRUE.equals(r.getAutoWorkOrder()));
        return m;
    }

    private String writeJson(Object v) {
        try {
            return objectMapper.writeValueAsString(v);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private static final class DispatchResult {
        final String channel;
        final String status;
        final String message;

        DispatchResult(String channel, String status, String message) {
            this.channel = channel;
            this.status = status;
            this.message = message;
        }
    }
}
