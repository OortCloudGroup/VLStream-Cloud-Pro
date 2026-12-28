package com.ruoyi.vlstream.test.vlstream.scene;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.LoginHelper;
import com.ruoyi.common.helper.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class SceneScheduleService {

    private final SceneScheduleRuleMapper ruleMapper;
    private final CameraScheduleStateMapper stateMapper;
    private final SceneScheduleCoordinator coordinator;
    private final ObjectMapper objectMapper;

    public static String currentTenant() {
        try {
            return StringUtils.defaultIfBlank(TenantContextHolder.getTenantId(), "000000");
        } catch (Exception ex) {
            return "000000";
        }
    }

    public static Long currentActorId() {
        try {
            String raw = LoginHelper.getUserId();
            return StringUtils.isNumeric(raw) ? Long.valueOf(raw) : null;
        } catch (Exception ex) {
            return null;
        }
    }

    public List<SceneScheduleRule> listRules(String cameraKey, String sceneId, Boolean enabled) {
        String tenant = currentTenant();
        LambdaQueryWrapper<SceneScheduleRule> q = new LambdaQueryWrapper<SceneScheduleRule>()
                .eq(SceneScheduleRule::getTenantId, tenant)
                .eq(StringUtils.isNotBlank(sceneId), SceneScheduleRule::getSceneId, sceneId)
                .eq(enabled != null, SceneScheduleRule::getEnabled, enabled);
        if (StringUtils.isNotBlank(cameraKey)) {
            String[] parts = cameraKey.split(":", 3);
            if (parts.length >= 2) {
                q.eq(SceneScheduleRule::getDeviceProtocol, parts[0].trim().toUpperCase(Locale.ROOT))
                        .eq(SceneScheduleRule::getDeviceRowId, parts[1].trim());
            }
            if (parts.length == 3) {
                q.eq(SceneScheduleRule::getChannelId, parts[2].trim());
            }
        }
        q.orderByAsc(SceneScheduleRule::getPriority).orderByAsc(SceneScheduleRule::getStartTime);
        List<SceneScheduleRule> rows = ruleMapper.selectList(q);
        for (SceneScheduleRule r : rows) {
            r.setCameraKey(r.resolvedCameraKey());
        }
        return rows;
    }

    @Transactional(rollbackFor = Exception.class)
    public SceneScheduleRule createRule(SceneScheduleRule req) {
        return createRuleInternal(req, true);
    }

    private SceneScheduleRule createRuleInternal(SceneScheduleRule req, boolean syncImmediately) {
        validateRule(req);
        String tenant = currentTenant();
        Date now = new Date();
        req.setId(IdWorker.getId());
        req.setTenantId(tenant);
        req.setActorId(currentActorId());
        normalizeDefaults(req);
        validateNormalized(req);
        req.setCreateTime(now);
        req.setUpdateTime(now);
        ruleMapper.insert(req);
        req.setCameraKey(req.resolvedCameraKey());
        if (syncImmediately) {
            coordinator.applyCameraNow(tenant, req.resolvedCameraKey(), ZonedDateTime.now(SceneTimeWindowEvaluator.BEIJING));
        }
        return req;
    }

    @Transactional(rollbackFor = Exception.class)
    public SceneScheduleRule updateRule(Long id, SceneScheduleRule req) {
        SceneScheduleRule existing = requireOwned(id);
        String oldKey = existing.resolvedCameraKey();
        if (StringUtils.isNotBlank(req.getRuleName())) existing.setRuleName(req.getRuleName().trim());
        if (req.getSceneId() != null) existing.setSceneId(req.getSceneId());
        if (StringUtils.isNotBlank(req.getExecutionMode())) existing.setExecutionMode(req.getExecutionMode().toUpperCase(Locale.ROOT));
        if (StringUtils.isNotBlank(req.getDeviceProtocol())) existing.setDeviceProtocol(req.getDeviceProtocol().toUpperCase(Locale.ROOT));
        if (StringUtils.isNotBlank(req.getDeviceRowId())) existing.setDeviceRowId(req.getDeviceRowId().trim());
        if (req.getDeviceBusinessId() != null) existing.setDeviceBusinessId(req.getDeviceBusinessId().trim());
        if (req.getDeviceName() != null) existing.setDeviceName(req.getDeviceName().trim());
        if (StringUtils.isNotBlank(req.getChannelId())) existing.setChannelId(req.getChannelId().trim());
        if (req.getStreamGrantId() != null) existing.setStreamGrantId(req.getStreamGrantId());
        if (req.getAlgorithmId() != null) existing.setAlgorithmId(req.getAlgorithmId());
        if (req.getModelId() != null) existing.setModelId(req.getModelId());
        if (StringUtils.isNotBlank(req.getAlgorithmName())) existing.setAlgorithmName(req.getAlgorithmName().trim());
        if (StringUtils.isNotBlank(req.getEventType())) existing.setEventType(req.getEventType().trim());
        if (req.getEventLabel() != null) existing.setEventLabel(req.getEventLabel());
        if (req.getTargetClassesJson() != null) existing.setTargetClassesJson(req.getTargetClassesJson());
        if (req.getConfidence() != null) existing.setConfidence(req.getConfidence());
        if (req.getConfirmFrames() != null) existing.setConfirmFrames(req.getConfirmFrames());
        if (req.getCooldownSeconds() != null) existing.setCooldownSeconds(req.getCooldownSeconds());
        if (req.getRoiPolygonsJson() != null) existing.setRoiPolygonsJson(req.getRoiPolygonsJson());
        if (req.getNodeId() != null) existing.setNodeId(req.getNodeId());
        if (StringUtils.isNotBlank(req.getScheduleKind())) existing.setScheduleKind(req.getScheduleKind().toUpperCase(Locale.ROOT));
        if (req.getWeekdaysJson() != null) existing.setWeekdaysJson(req.getWeekdaysJson());
        if (StringUtils.isNotBlank(req.getStartTime())) existing.setStartTime(req.getStartTime().trim());
        if (StringUtils.isNotBlank(req.getEndTime())) existing.setEndTime(req.getEndTime().trim());
        if (req.getValidFrom() != null) existing.setValidFrom(req.getValidFrom());
        if (req.getValidTo() != null) existing.setValidTo(req.getValidTo());
        if (req.getPriority() != null) existing.setPriority(req.getPriority());
        if (req.getEnabled() != null) existing.setEnabled(req.getEnabled());
        if (req.getVlmReviewEnabled() != null) existing.setVlmReviewEnabled(req.getVlmReviewEnabled());
        if (req.getAutoWorkOrder() != null) existing.setAutoWorkOrder(req.getAutoWorkOrder());
        if (StringUtils.isNotBlank(req.getSeverity())) existing.setSeverity(req.getSeverity().toUpperCase(Locale.ROOT));
        if (StringUtils.isNotBlank(req.getColor())) existing.setColor(req.getColor());
        validateRule(existing);
        validateNormalized(existing);
        existing.setUpdateTime(new Date());
        ruleMapper.updateById(existing);
        existing.setCameraKey(existing.resolvedCameraKey());

        ZonedDateTime now = ZonedDateTime.now(SceneTimeWindowEvaluator.BEIJING);
        coordinator.applyCameraNow(existing.getTenantId(), existing.resolvedCameraKey(), now);
        if (!Objects.equals(oldKey, existing.resolvedCameraKey())) {
            coordinator.applyCameraNow(existing.getTenantId(), oldKey, now);
        }
        return existing;
    }

    @Transactional(rollbackFor = Exception.class)
    public SceneScheduleRule toggleEnabled(Long id, boolean enabled) {
        SceneScheduleRule rule = requireOwned(id);
        rule.setEnabled(enabled);
        rule.setUpdateTime(new Date());
        ruleMapper.updateById(rule);
        rule.setCameraKey(rule.resolvedCameraKey());
        coordinator.applyCameraNow(rule.getTenantId(), rule.resolvedCameraKey(), ZonedDateTime.now(SceneTimeWindowEvaluator.BEIJING), enabled ? null : rule);
        return rule;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean deleteRule(Long id) {
        SceneScheduleRule rule = requireOwned(id);
        int deleted = ruleMapper.deleteById(id);
        if (deleted > 0) {
            coordinator.applyCameraNow(rule.getTenantId(), rule.resolvedCameraKey(), ZonedDateTime.now(SceneTimeWindowEvaluator.BEIJING), rule);
        }
        return deleted > 0;
    }

    public List<Map<String, Object>> checkConflicts(List<SceneScheduleRule> candidateRules) {
        if (candidateRules != null && !candidateRules.isEmpty()) {
            return SceneTimeWindowEvaluator.detectOverlaps(candidateRules);
        }
        List<SceneScheduleRule> existing = listRules(null, null, Boolean.TRUE);
        return SceneTimeWindowEvaluator.detectOverlaps(existing);
    }

    public List<Map<String, Object>> listCameras() {
        String tenant = currentTenant();
        List<SceneScheduleRule> rules = listRules(null, null, null);
        List<CameraScheduleState> states = stateMapper.selectList(new LambdaQueryWrapper<CameraScheduleState>()
                .eq(CameraScheduleState::getTenantId, tenant));
        Map<String, CameraScheduleState> stateMap = new LinkedHashMap<String, CameraScheduleState>();
        if (states != null) {
            for (CameraScheduleState st : states) {
                stateMap.put(st.getCameraKey(), st);
            }
        }
        Map<String, List<SceneScheduleRule>> grouped = new LinkedHashMap<String, List<SceneScheduleRule>>();
        for (SceneScheduleRule r : rules) {
            grouped.computeIfAbsent(r.resolvedCameraKey(), k -> new ArrayList<SceneScheduleRule>()).add(r);
        }
        ZonedDateTime now = ZonedDateTime.now(SceneTimeWindowEvaluator.BEIJING);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, List<SceneScheduleRule>> e : grouped.entrySet()) {
            String key = e.getKey();
            List<SceneScheduleRule> camRules = e.getValue();
            CameraScheduleState st = stateMap.get(key);
            SceneScheduleRule first = camRules.get(0);
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("cameraKey", key);
            item.put("deviceProtocol", first.getDeviceProtocol());
            item.put("deviceRowId", first.getDeviceRowId());
            item.put("deviceBusinessId", first.getDeviceBusinessId());
            item.put("deviceName", StringUtils.defaultIfBlank(first.getDeviceName(), key));
            item.put("channelId", first.getChannelId());
            item.put("ruleCount", camRules.size());
            item.put("activeAlgorithms", st != null ? parseList(st.getActiveAlgorithmsJson()) : activeSummaries(camRules, now));
            item.put("nextSwitchAt", st != null ? st.getNextSwitchAt() : null);
            item.put("nextAlgorithms", st != null ? parseList(st.getNextAlgorithmsJson()) : new ArrayList<Object>());
            item.put("syncChannel", st != null ? st.getSyncChannel() : "NONE");
            item.put("syncStatus", st != null ? st.getSyncStatus() : "PENDING");
            item.put("syncMessage", st != null ? st.getSyncMessage() : "尚未执行同步");
            item.put("lastSyncedAt", st != null ? st.getLastSyncedAt() : null);
            item.put("conflicts", SceneTimeWindowEvaluator.detectOverlaps(camRules));
            item.put("rules", camRules);
            out.add(item);
        }
        return out;
    }

    public CameraScheduleState applyNow(String cameraKey) {
        return coordinator.applyCameraNow(currentTenant(), cameraKey, ZonedDateTime.now(SceneTimeWindowEvaluator.BEIJING));
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> applyTemplate(String sceneId, List<Map<String, Object>> targets, List<SceneScheduleRule> templateRules) {
        if (templateRules == null || templateRules.isEmpty()) {
            throw new ServiceException("模板规则不能为空", 400);
        }
        if (targets == null || targets.isEmpty()) {
            throw new ServiceException("请选择至少一个目标摄像头", 400);
        }
        int createdCount = 0;
        List<String> affectedKeys = new ArrayList<String>();
        for (Map<String, Object> target : targets) {
            String proto = StringUtils.upperCase(Objects.toString(target.get("deviceProtocol"), ""), Locale.ROOT);
            String rowId = Objects.toString(target.get("deviceRowId"), "").trim();
            String bizId = Objects.toString(target.get("deviceBusinessId"), null);
            String name = Objects.toString(target.get("deviceName"), rowId);
            String channel = StringUtils.defaultIfBlank(Objects.toString(target.get("channelId"), "1"), "1");
            if (StringUtils.isBlank(proto) || StringUtils.isBlank(rowId)) {
                continue;
            }
            for (SceneScheduleRule tpl : templateRules) {
                SceneScheduleRule copy = new SceneScheduleRule();
                copy.setSceneId(StringUtils.defaultIfBlank(sceneId, tpl.getSceneId()));
                copy.setRuleName(tpl.getRuleName());
                copy.setExecutionMode(tpl.getExecutionMode());
                copy.setDeviceProtocol(proto);
                copy.setDeviceRowId(rowId);
                copy.setDeviceBusinessId(bizId);
                copy.setDeviceName(name);
                copy.setChannelId(channel);
                copy.setAlgorithmId(tpl.getAlgorithmId());
                copy.setModelId(tpl.getModelId());
                copy.setAlgorithmName(tpl.getAlgorithmName());
                copy.setEventType(tpl.getEventType());
                copy.setEventLabel(tpl.getEventLabel());
                copy.setConfidence(tpl.getConfidence());
                copy.setConfirmFrames(tpl.getConfirmFrames());
                copy.setCooldownSeconds(tpl.getCooldownSeconds());
                copy.setScheduleKind(tpl.getScheduleKind());
                copy.setWeekdaysJson(tpl.getWeekdaysJson());
                copy.setStartTime(tpl.getStartTime());
                copy.setEndTime(tpl.getEndTime());
                copy.setPriority(tpl.getPriority());
                copy.setEnabled(Boolean.TRUE);
                copy.setSeverity(tpl.getSeverity());
                copy.setColor(tpl.getColor());
                copy.setVlmReviewEnabled(tpl.getVlmReviewEnabled());
                copy.setAutoWorkOrder(tpl.getAutoWorkOrder());
                createRuleInternal(copy, false);
                createdCount++;
                String key = copy.resolvedCameraKey();
                if (!affectedKeys.contains(key)) {
                    affectedKeys.add(key);
                }
            }
        }
        String tenant = currentTenant();
        ZonedDateTime now = ZonedDateTime.now(SceneTimeWindowEvaluator.BEIJING);
        for (String key : affectedKeys) {
            coordinator.applyCameraNow(tenant, key, now);
        }
        Map<String, Object> res = new LinkedHashMap<String, Object>();
        res.put("createdRules", createdCount);
        res.put("affectedCameras", affectedKeys);
        return res;
    }

    public Map<String, Object> activeMap() {
        String tenant = currentTenant();
        List<CameraScheduleState> states = stateMapper.selectList(new LambdaQueryWrapper<CameraScheduleState>()
                .eq(CameraScheduleState::getTenantId, tenant));
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        if (states != null) {
            for (CameraScheduleState st : states) {
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("cameraKey", st.getCameraKey());
                item.put("activeAlgorithms", parseList(st.getActiveAlgorithmsJson()));
                item.put("nextSwitchAt", st.getNextSwitchAt());
                item.put("syncChannel", st.getSyncChannel());
                item.put("syncStatus", st.getSyncStatus());
                map.put(st.getCameraKey(), item);
            }
        }
        return map;
    }

    public SceneScheduleRule requireOwned(Long id) {
        SceneScheduleRule rule = ruleMapper.selectById(id);
        if (rule == null || !Objects.equals(currentTenant(), rule.getTenantId())) {
            throw new ServiceException("排班规则不存在或无权访问", 404);
        }
        return rule;
    }

    private void validateRule(SceneScheduleRule r) {
        if (r == null) {
            throw new ServiceException("规则内容不能为空", 400);
        }
        if (StringUtils.isBlank(r.getRuleName())) {
            throw new ServiceException("请输入规则名称", 400);
        }
        if (StringUtils.isBlank(r.getDeviceProtocol()) || StringUtils.isBlank(r.getDeviceRowId())) {
            throw new ServiceException("请选择目标摄像头", 400);
        }
        if (StringUtils.isBlank(r.getAlgorithmName())) {
            throw new ServiceException("请选择识别算法", 400);
        }
        if (StringUtils.isBlank(r.getEventType())) {
            throw new ServiceException("请输入识别事件类型", 400);
        }
    }

    private void validateNormalized(SceneScheduleRule r) {
        if (!r.getStartTime().matches("^([01]\\d|2[0-3]):[0-5]\\d$")
                || !r.getEndTime().matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            throw new ServiceException("时间格式必须为 HH:mm（00:00 ~ 23:59）", 400);
        }
        String mode = r.getExecutionMode();
        if (!"AUTO".equals(mode) && !"EDGE".equals(mode) && !"CLOUD".equals(mode)) {
            throw new ServiceException("执行模式仅支持 AUTO / EDGE / CLOUD", 400);
        }
        String kind = r.getScheduleKind();
        if (!"DAILY".equals(kind) && !"WEEKLY".equals(kind) && !"ONCE".equals(kind)) {
            throw new ServiceException("周期类型仅支持 DAILY / WEEKLY / ONCE", 400);
        }
    }

    private void normalizeDefaults(SceneScheduleRule r) {
        r.setDeviceProtocol(r.getDeviceProtocol().trim().toUpperCase(Locale.ROOT));
        r.setDeviceRowId(r.getDeviceRowId().trim());
        r.setChannelId(StringUtils.defaultIfBlank(r.getChannelId(), "1").trim());
        r.setExecutionMode(StringUtils.upperCase(StringUtils.defaultIfBlank(r.getExecutionMode(), "AUTO"), Locale.ROOT));
        r.setScheduleKind(StringUtils.upperCase(StringUtils.defaultIfBlank(r.getScheduleKind(), "DAILY"), Locale.ROOT));
        r.setWeekdaysJson(StringUtils.defaultIfBlank(r.getWeekdaysJson(), "[1,2,3,4,5,6,7]"));
        r.setStartTime(StringUtils.defaultIfBlank(r.getStartTime(), "00:00"));
        r.setEndTime(StringUtils.defaultIfBlank(r.getEndTime(), "23:59"));
        r.setConfidence(r.getConfidence() == null ? new BigDecimal("0.4500") : r.getConfidence());
        r.setConfirmFrames(r.getConfirmFrames() == null ? 3 : r.getConfirmFrames());
        r.setCooldownSeconds(r.getCooldownSeconds() == null ? 60 : r.getCooldownSeconds());
        r.setPriority(r.getPriority() == null ? 10 : r.getPriority());
        r.setEnabled(r.getEnabled() == null ? Boolean.TRUE : r.getEnabled());
        r.setVlmReviewEnabled(Boolean.TRUE.equals(r.getVlmReviewEnabled()));
        r.setAutoWorkOrder(Boolean.TRUE.equals(r.getAutoWorkOrder()));
        r.setSeverity(StringUtils.upperCase(StringUtils.defaultIfBlank(r.getSeverity(), "P2"), Locale.ROOT));
        r.setColor(StringUtils.defaultIfBlank(r.getColor(), "#3b82f6"));
    }

    private List<Map<String, Object>> activeSummaries(List<SceneScheduleRule> rules, ZonedDateTime now) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (SceneScheduleRule r : SceneTimeWindowEvaluator.activeRulesAt(rules, now)) {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("ruleId", String.valueOf(r.getId()));
            m.put("algorithmName", r.getAlgorithmName());
            m.put("eventType", r.getEventType());
            m.put("color", r.getColor());
            out.add(m);
        }
        return out;
    }

    private List<Object> parseList(String raw) {
        if (StringUtils.isBlank(raw)) {
            return new ArrayList<Object>();
        }
        try {
            return objectMapper.readValue(raw, new TypeReference<List<Object>>() {
            });
        } catch (Exception ex) {
            return new ArrayList<Object>();
        }
    }
}
