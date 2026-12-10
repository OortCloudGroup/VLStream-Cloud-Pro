package com.ruoyi.vlstream.pro.iot.linkage;

import com.ruoyi.vlstream.pro.iot.linkage.mapper.IotSceneLinkageMapper;
import com.ruoyi.vlstream.pro.iot.linkage.mapper.IotSceneLinkageLogMapper;
import cn.hutool.json.*;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.notify.IotAlertNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import java.time.LocalTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class IotSceneLinkageService {
    public static final int MAX_LINKAGE_DEPTH = 3;
    private final IotSceneLinkageMapper rules;
    private final IotSceneLinkageLogMapper logs;
    private final SceneConditions conditions;
    private final IotCommandService commands;
    private final IotAlertNotificationService alerts;
    private final IotDeviceService devices;

    public List<IotSceneLinkage> list() { return rules.selectList(scope(ProAuthContext.requireTenantId()).orderByDesc("create_time")); }
    public List<IotSceneLinkageLog> logs(String ruleId) {
        return logs.selectList(new QueryWrapper<IotSceneLinkageLog>().eq("tenant_id", ProAuthContext.requireTenantId())
                .eq(StringUtils.isNotBlank(ruleId), "rule_id", ruleId).orderByDesc("triggered_at").last("LIMIT 200"));
    }
    private QueryWrapper<IotSceneLinkage> scope(String tenant) { return new QueryWrapper<IotSceneLinkage>().eq("tenant_id", tenant); }
    private IotSceneLinkage owned(String id) {
        IotSceneLinkage rule = rules.selectOne(scope(ProAuthContext.requireTenantId()).eq("id", id));
        if (rule == null) throw new ServiceException("Scene rule not found", 404);
        return rule;
    }
    public void delete(String id) { rules.delete(scope(ProAuthContext.requireTenantId()).eq("id", id)); }
    public String save(IotSceneLinkage input) {
        String tenant = ProAuthContext.requireTenantId();
        boolean fresh = StringUtils.isBlank(input.getId());
        IotSceneLinkage rule = fresh ? new IotSceneLinkage() : owned(input.getId());
        String logic = StringUtils.defaultIfBlank(input.getTriggerLogic(), "AND");
        if (StringUtils.isBlank(input.getName()) || !Arrays.asList("AND", "OR").contains(logic)) throw new ServiceException("Invalid scene name or logic", 400);
        validate(input);
        rule.setName(input.getName()); rule.setDescription(StringUtils.defaultString(input.getDescription())); rule.setTriggerLogic(logic);
        rule.setConditionsJson(input.getConditionsJson()); rule.setActionsJson(input.getActionsJson());
        rule.setTimeWindowJson(StringUtils.defaultString(input.getTimeWindowJson()));
        rule.setCooldownSeconds(input.getCooldownSeconds() == null ? 60 : Math.max(0, input.getCooldownSeconds()));
        rule.setEnabled(input.getEnabled() == null ? 1 : input.getEnabled());
        if (fresh) {
            rule.setId(UUID.randomUUID().toString()); rule.setTenantId(tenant); rule.setRevision(1);
            rule.setCreateBy(ProAuthContext.currentUsername()); rules.insert(rule);
        } else {
            int revision = rule.getRevision(); rule.setRevision(revision + 1); rule.setLastTriggeredAt(null);
            if (rules.update(rule, new UpdateWrapper<IotSceneLinkage>().eq("tenant_id", tenant).eq("id", rule.getId()).eq("revision", revision)) != 1)
                throw new ServiceException("Scene rule changed, reload before saving", 409);
        }
        return rule.getId();
    }

    private void validate(IotSceneLinkage rule) {
        JSONArray checks = JSONUtil.parseArray(rule.getConditionsJson()), actions = JSONUtil.parseArray(rule.getActionsJson());
        if (checks.isEmpty() || actions.isEmpty()) throw new ServiceException("Add at least one condition and action", 400);
        for (int index = 0; index < checks.size(); index++) {
            JSONObject item = checks.getJSONObject(index);
            if (!Arrays.asList("PROPERTY", "AI_EVENT", "DEVICE_ONLINE").contains(item.getStr("sourceType"))
                    || (!"DEVICE_ONLINE".equals(item.getStr("sourceType")) && StringUtils.isBlank(item.getStr("identifier")))
                    || !Arrays.asList("GT", "GTE", "LT", "LTE", "EQ", "NEQ", "BETWEEN", "CONTAINS", "EXISTS").contains(item.getStr("op", "EXISTS")))
                throw new ServiceException("Invalid scene condition", 400);
        }
        for (int index = 0; index < actions.size(); index++) {
            JSONObject action = actions.getJSONObject(index);
            if (!Arrays.asList("ALERT_CHANNEL", "DEVICE_COMMAND", "PTZ_OR_RECORD").contains(action.getStr("actionType"))) throw new ServiceException("Unknown scene action", 400);
        }
        inWindow(rule);
    }

    private boolean inWindow(IotSceneLinkage rule) {
        if (StringUtils.isBlank(rule.getTimeWindowJson())) return true;
        JSONObject window = JSONUtil.parseObj(rule.getTimeWindowJson());
        int start = window.getInt("startHour", 0), end = window.getInt("endHour", 24), hour = LocalTime.now().getHour();
        if (start < 0 || start > 23 || end < 0 || end > 24) throw new ServiceException("Invalid hour window", 400);
        return start < end ? start <= hour && hour < end : hour >= start || hour < end;
    }
    public void evaluateTelemetry(String tenant, String product, String device, Map<String, Object> props, int depth) {
        evaluate(new SceneConditions.Event(tenant, product, device, null, props), depth);
    }
    public void evaluateAiEvent(String tenant, String product, String device, String identifier, Map<String, Object> payload, int depth) {
        if (StringUtils.isNotBlank(identifier)) evaluate(new SceneConditions.Event(tenant, product, device, identifier, payload), depth);
    }
    private void evaluate(SceneConditions.Event event, int depth) {
        if (depth < 0 || depth > MAX_LINKAGE_DEPTH || StringUtils.isBlank(event.tenant)) return;
        for (IotSceneLinkage rule : rules.selectList(scope(event.tenant).eq("enabled", 1))) {
            try { run(rule, event, depth, false, false); }
            catch (RuntimeException ex) { log.warn("Scene evaluation failed: rule={}, error={}", rule.getId(), ex.getClass().getSimpleName()); }
        }
    }
    public IotSceneLinkageLog simulateTrigger(String id, Map<String, Object> testInput) {
        IotSceneLinkage rule = owned(id);
        JSONObject input = new JSONObject(testInput);
        String device = input.getStr("deviceId"), product = null;
        if (StringUtils.isNotBlank(device)) {
            IotDevice owned = devices.requireOwnedDevice(device, rule.getTenantId());
            product = owned.getProductId();
        }
        String identifier = input.getStr("eventIdentifier");
        JSONObject payload = input.getJSONObject(identifier == null ? "reportedProps" : "payload");
        SceneConditions.Event event = new SceneConditions.Event(rule.getTenantId(), product, device, identifier, payload);
        return run(rule, event, input.getInt("depth", 0), input.getBool("dryRun", !input.getBool("live", false)), true);
    }

    private IotSceneLinkageLog run(IotSceneLinkage rule, SceneConditions.Event event, int depth, boolean dry, boolean test) {
        JSONArray matches = new JSONArray(), results = new JSONArray();
        String status = null;
        if (depth < 0 || depth > MAX_LINKAGE_DEPTH) status = "DEPTH_LIMIT";
        else if (!dry && !Integer.valueOf(1).equals(rule.getEnabled())) status = "DISABLED";
        else if (!inWindow(rule)) status = "OUTSIDE_WINDOW";
        if (status == null) {
            JSONArray checks = JSONUtil.parseArray(rule.getConditionsJson());
            boolean incoming = false; int count = 0;
            for (int index = 0; index < checks.size(); index++) {
                JSONObject match = conditions.match(checks.getJSONObject(index), event); matches.add(match);
                if (match.getBool("matched")) count++;
                incoming |= match.getBool("incoming");
            }
            if (!incoming || ("AND".equals(rule.getTriggerLogic()) ? count != checks.size() : count == 0)) status = "NO_MATCH";
            else if (!dry && rules.claim(rule.getId(), event.tenant, rule.getRevision()) == 0) status = "COOLDOWN";
        }
        if (status != null && !test) return null;
        String logId = UUID.randomUUID().toString();
        if (status == null) {
            status = dry ? "DRY_RUN" : "SUCCESS";
            JSONArray actions = JSONUtil.parseArray(rule.getActionsJson());
            for (int index = 0; index < actions.size(); index++) {
                JSONObject action = actions.getJSONObject(index);
                JSONObject result = new JSONObject().set("actionType", action.getStr("actionType"));
                try {
                    if (dry) result.set("status", "SIMULATED");
                    else execute(action, event, rule, depth, logId + "-" + index, result);
                } catch (Exception ex) {
                    result.set("status", "FAILED").set("error", ex instanceof ServiceException ? ex.getMessage() : ex.getClass().getSimpleName());
                    status = "FAILED";
                }
                results.add(result);
            }
        }
        IotSceneLinkageLog entry = new IotSceneLinkageLog();
        entry.setId(logId); entry.setTenantId(event.tenant); entry.setRuleId(rule.getId()); entry.setRuleName(rule.getName());
        entry.setSourceDeviceId(event.device); entry.setTriggerEvent(StringUtils.defaultString(event.identifier, "PROPERTY"));
        entry.setMatchedConditionsJson(matches.toString()); entry.setActionResultsJson(results.toString()); entry.setStatus(status);
        entry.setTriggeredAt(new Date()); logs.insert(entry); return entry;
    }

    private void execute(JSONObject action, SceneConditions.Event event, IotSceneLinkage rule, int depth, String id, JSONObject result) {
        String type = action.getStr("actionType");
        if ("ALERT_CHANNEL".equals(type)) {
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("deviceId", event.device); extra.put("sourceType", event.identifier == null ? "PROPERTY" : "AI_EVENT"); extra.put("payload", event.payload);
            List<Map<String, Object>> delivered = alerts.notifyChannels(event.tenant, action.getBeanList("channelIds", String.class),
                    action.getStr("title", rule.getName()), action.getStr("content", rule.getName()), extra);
            result.set("deliveries", delivered);
            if (delivered.isEmpty() || delivered.stream().anyMatch(item -> !Boolean.TRUE.equals(item.get("success")))) throw new ServiceException("Channel delivery incomplete");
            result.set("status", "DELIVERED"); return;
        }
        if (depth >= MAX_LINKAGE_DEPTH) throw new ServiceException("Command depth exceeded");
        String service = action.getStr("serviceIdentifier");
        if ("PTZ_OR_RECORD".equals(type)) {
            service = StringUtils.defaultIfBlank(service, "ptz_control");
            if (!Arrays.asList("ptz_control", "cloud_record_control").contains(service)) throw new ServiceException("Invalid camera service");
        } else if (!"DEVICE_COMMAND".equals(type)) throw new ServiceException("Unsupported action");
        IotDeviceCommandLog command = commands.invokeServiceScoped(event.tenant, action.getStr("targetDeviceId"), service, action.getJSONObject("params"), "scene-" + id + "-d" + (depth + 1));
        result.set("status", command.getStatus()).set("messageId", command.getMessageId());
    }
}
