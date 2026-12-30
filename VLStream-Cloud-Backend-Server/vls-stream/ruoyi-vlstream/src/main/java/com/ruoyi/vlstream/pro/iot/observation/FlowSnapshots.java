package com.ruoyi.vlstream.pro.iot.observation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static com.ruoyi.vlstream.pro.iot.observation.CameraReport.*;

/** Only a matched getConfig reply is eligible. An interval camera never adds session counters. */
@Service
@RequiredArgsConstructor
public class FlowSnapshots {
    private final ObservationRepository repository;
    private final ObservationService service;

    public boolean canCollect(ObservationBindings.Camera camera) {
        return camera.isSnapshotOnly() && repository.resolve(camera, null, false).cameraOnline;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void capture(ObservationBindings.Camera binding, String sentAt, String messageId, String config) {
        if (!binding.isSnapshotOnly()) return;
        ObjectNode current = read(config);
        long time = millis(JSON.createObjectNode().put("sentAt", sentAt), "sentAt");
        ObservationScope s = repository.resolve(binding, null, true);
        for (String rule : binding.getFlowRules()) {
            ObjectNode previous = repository.latest(s, FLOW, rule);
            if (previous != null && previous.path("sampledMs").asLong() >= time) continue;
            ObjectNode data = sample(current, rule, previous, time, binding.getFlowTimeoutSeconds());
            ObjectNode payload = JSON.createObjectNode().put("record_id", messageId).put("rule_id", rule)
                .put("window_end", sentAt).put("observed", data.path("observed").asBoolean());
            if (previous != null) payload.put("window_start", Instant.ofEpochMilli(previous.get("sampledMs").asLong()).toString());
            if (payload.path("observed").asBoolean()) {
                payload.set("enter_count", data.get("enter_count"));
                payload.set("leave_count", data.get("leave_count"));
            }
            data.setAll(payload);
            CameraReport report = CameraReport.snapshot(payload);
            String hash = digest(payload);
            if (repository.duplicate(s, report, hash)) continue;
            if (previous == null) {
                long now = System.currentTimeMillis();
                data.put("camera", s.camera.getDeviceId()).put("device", s.device()).put("sampledMs", time).put("receivedMs", now);
                repository.insert(s, report, hash, data, now, null);
            } else {
                service.persist(s, report, hash, data);
            }
        }
    }

    static ObjectNode sample(JsonNode config, String rule, ObjectNode previous, long time, int timeout) {
        JsonNode definition = find(config.path("rules"), rule);
        JsonNode rt = find(config.path("runtime"), rule);
        ObjectNode data = JSON.createObjectNode().put("source", "runtime").put("observed", false);
        if (definition == null || rt == null || !"passenger_flow".equals(definition.path("event_type").asText())
                || !"directional".equals(definition.path("parameters").path("counting_mode").asText())
                || !definition.path("enabled").isBoolean() || !definition.path("enabled").asBoolean()
                || !"directional".equals(rt.path("counting_mode").asText())
                || !executable(config.path("capabilities")) || !"armed".equals(rt.path("state").asText())
                || !"runtime_session".equals(rt.path("counter_scope").asText())
                || !nonNegative(config.path("revision")) || !config.path("runtime_instance").isTextual()
                || config.path("runtime_instance").asText().trim().isEmpty()
                || !nonNegative(rt.path("enter_count")) || !nonNegative(rt.path("leave_count"))
                || !nonNegative(rt.path("uncertain_tracks")) || rt.path("uncertain_tracks").asInt() > 0
                || rt.has("observation_gaps") && !nonNegative(rt.get("observation_gaps"))) return data.put("reason", "gap");
        data.put("instance", config.path("runtime_instance").asText()).put("revision", config.path("revision").intValue())
            .put("config", digest(definition)).put("gaps", rt.path("observation_gaps").asInt(-1))
            .put("inTotal", rt.path("enter_count").intValue()).put("outTotal", rt.path("leave_count").intValue());
        if (previous == null || !previous.has("inTotal")) return data.put("reason", "baseline");
        if (!data.get("instance").equals(previous.get("instance")) || !data.get("revision").equals(previous.get("revision"))
                || !data.get("config").equals(previous.get("config"))) return data.put("reason", "reset");
        if (time <= previous.path("sampledMs").asLong() || time - previous.path("sampledMs").asLong() > timeout * 1000L
                || !data.get("gaps").equals(previous.get("gaps"))) return data.put("reason", "gap");
        int enter = data.get("inTotal").intValue() - previous.get("inTotal").intValue();
        int leave = data.get("outTotal").intValue() - previous.get("outTotal").intValue();
        if (enter < 0 || leave < 0) return data.put("reason", "reset");
        return data.put("observed", true).put("enter_count", enter).put("leave_count", leave);
    }

    private static JsonNode find(JsonNode rows, String rule) {
        JsonNode match = null;
        if (rows.isArray()) for (JsonNode row : rows) {
            if (!rule.equals(row.path("id").asText())) continue;
            if (match != null) return null;
            match = row;
        }
        return match;
    }

    private static boolean executable(JsonNode caps) {
        if (!caps.path("execution_supported").asBoolean() || !caps.path("execution_event_types").isArray()) return false;
        for (JsonNode event : caps.get("execution_event_types")) if ("passenger_flow".equals(event.textValue())) return true;
        return false;
    }

    private static boolean nonNegative(JsonNode value) {
        return value.isIntegralNumber() && value.canConvertToInt() && value.intValue() >= 0;
    }
}
