package com.ruoyi.vlstream.pro.iot.observation;

import cn.hutool.json.JSONObject;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static com.ruoyi.vlstream.pro.iot.observation.CameraReport.*;

@Service
@RequiredArgsConstructor
public class ObservationService {
    private final ObservationRepository repository;
    private final IotDeviceService devices;
    private final IotTslValidator validator;
    private final IotShadowService shadow;
    private final IotTelemetryStore telemetry;
    private final IotRuleEngineService rules;
    private final ApplicationEventPublisher publisher;

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public JSONObject accept(ObservationBindings.Camera binding, ObjectNode e, JSONObject ok) {
        String kind = kind(text(e, "mainBizType"), text(e, "subBizType"));
        CameraReport r = new CameraReport(kind, (ObjectNode) e.get("payload"));
        ObservationScope s = repository.resolve(binding, r.sensor, true);
        String message = text(e, "messageId"), requestHash = digest(e);
        JSONObject previous = repository.receipt(s, message, requestHash);
        if (previous != null) return previous;
        String hash = digest(r.payload);
        if (!repository.duplicate(s, r, hash)) {
            if (FLOW.equals(kind)) {
                if (!binding.getFlowRules().contains(r.rule) || binding.isSnapshotOnly()) throw ObservationRepository.denied();
                repository.verifyInterval(s, r);
            }
            if (DOA.equals(kind) && repository.linkedDirection(s, r.observation) != null) throw ObservationRepository.conflict();
            persist(s, r, hash, r.payload.deepCopy().put("source", "mqtt"));
        }
        repository.saveReceipt(s, message, requestHash, ok);
        return ok;
    }

    void persist(ObservationScope s, CameraReport r, String hash, ObjectNode data) {
        long now = System.currentTimeMillis();
        data.put("camera", s.camera.getDeviceId()).put("device", s.device()).put("sampledMs", r.time).put("receivedMs", now);
        String alarmRule = null;
        if (SOUND.equals(r.kind)) {
            JsonNode label = AudioSettings.classify(data, repository.settings(s));
            if (label != null && label.get("enabled").booleanValue() && !data.get("low_confidence").booleanValue()) {
                String rule = UUID.nameUUIDFromBytes((s.parent() + "/" + s.instance() + "/" + label.get("model").textValue()
                    + "/" + label.get("type").textValue()).getBytes(StandardCharsets.UTF_8)).toString();
                long cooldown = label.get("cooldown").longValue() * 1000L;
                if (cooldown == 0 || !repository.cooling(s, rule, data.get("sound_type").textValue(), now - cooldown)) {
                    alarmRule = rule;
                } else data.put("cooling", true);
            }
            data.put("alarm", alarmRule != null);
            event(s, r, CLASSIFICATION, data);
        } else if (FLOW.equals(r.kind)) {
            event(s, r, PEDESTRIAN, data);
        } else {
            if (DOA.equals(r.kind)) AudioSettings.mapDirection(data, repository.settings(s));
            properties(s, r, now);
        }
        if (alarmRule != null) {
            rules.recordSoundAlarm(s.tenant(), s.product(), s.device(), alarmRule, data.get("sound_type").textValue(),
                data.get("zh").textValue(), data.get("confidence").doubleValue(), new Date(now));
        }
        repository.insert(s, r, hash, data, now, alarmRule);
    }

    private void event(ObservationScope s, CameraReport report, String id, ObjectNode data) {
        JSONObject definition = validator.indexEvents(s.tsl).get(id);
        if (definition == null || definition.getJSONArray("outputParams") == null) throw ObservationRepository.denied();
        Map<String, Object> params = new LinkedHashMap<>();
        for (Object field : definition.getJSONArray("outputParams")) {
            String key = ((JSONObject) field).getStr("identifier");
            if (data.has(key)) {
                String expected = eventType(key);
                if (expected == null) continue;
                require(expected.equals(((JSONObject) field).getStr("dataType")), "wrong event parameter type");
                params.put(key, JSON.convertValue(data.get(key), Object.class));
            }
        }
        require(params.containsKey("record_id") && (FLOW.equals(report.kind)
            ? params.containsKey("rule_id") && params.containsKey("observed") && params.containsKey("window_start")
                && params.containsKey("window_end") && (!data.path("observed").asBoolean()
                || params.containsKey("enter_count") && params.containsKey("leave_count"))
            : params.containsKey("sound_type") && params.containsKey("confidence") && params.containsKey("raw_label")
                && params.containsKey("model_version") && params.containsKey("sampled_at")), "incomplete event model");
        validator.validateEventPayload(s.tsl, id, params);
        telemetry.writeEvent(s.tenant(), s.device(), s.product(), id, params, Instant.ofEpochMilli(report.time));
        publisher.publishEvent(new ObservationDelivery.Result(s, id, params, false));
    }

    private static String eventType(String key) {
        switch (key) {
            case "record_id": case "source": case "rule_id": case "raw_label": case "model_version":
            case "sound_type": case "sensor_id": case "observation_id": return "STRING";
            case "sampled_at": case "window_start": case "window_end": return "TIMESTAMP";
            case "observed": case "low_confidence": case "alarm": return "BOOL";
            case "enter_count": case "leave_count": return "INT";
            case "confidence": return "DOUBLE";
            default: return null;
        }
    }

    private void properties(ObservationScope s, CameraReport report, long now) {
        Map<String, JSONObject> props = validator.indexProperties(s.tsl);
        for (String key : report.values.keySet()) {
            JSONObject prop = props.get(key);
            if (key.equals("doa_sector") && prop == null && report.values.get(key) == null) continue;
            if (prop == null || !"r".equals(prop.getStr("accessMode", "r"))) throw ObservationRepository.denied();
            String expected = key.endsWith("_at") ? "TIMESTAMP" : key.endsWith("_valid") ? "BOOL"
                : key.endsWith("_status") || key.endsWith("_sector") ? "STRING" : "DOUBLE";
            require(expected.equals(prop.getStr("dataType")), "wrong property type");
        }
        if (!props.containsKey("doa_sector")) report.values.remove("doa_sector");
        validator.validateReportedProperties(s.tsl, report.values);
        Map<String, Object> valid = new LinkedHashMap<>(report.values);
        valid.values().removeIf(java.util.Objects::isNull);
        telemetry.writeTelemetry(s.tenant(), s.device(), s.product(), valid, Instant.ofEpochMilli(report.time));
        ObjectNode latest = repository.latest(s, report.kind, "");
        if (latest != null && latest.path("sampledMs").asLong() >= report.time) return;
        shadow.updateReported(s.tenant(), s.device(), report.values);
        long timeout = repository.settings(s).path("timeoutSeconds").asLong() * 1000L;
        if (now - report.time <= timeout && s.cameraOnline) {
            if (!s.parent().equals(s.instance())) devices.updateOnlineStatus(s.tenant(), s.device(), "ONLINE", new Date(now));
            publisher.publishEvent(new ObservationDelivery.Result(s, null, report.values,
                latest == null || report.time - latest.path("sampledMs").asLong() > timeout
                || now - latest.path("receivedMs").asLong() > timeout));
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ObjectNode saveSettings(String tenant, String device, ObjectNode settings) {
        ObservationScope s = repository.forUser(tenant, device, true);
        if (!ObservationBindings.hasAudioModel(cn.hutool.json.JSONUtil.parseObj(s.tsl))) throw ObservationRepository.denied();
        try {
            AudioSettings.validate(settings);
        } catch (IllegalArgumentException ex) {
            throw new ServiceException("阵列配置不合法 " + ex.getMessage(), 400);
        }
        return repository.save(s, settings);
    }
}
