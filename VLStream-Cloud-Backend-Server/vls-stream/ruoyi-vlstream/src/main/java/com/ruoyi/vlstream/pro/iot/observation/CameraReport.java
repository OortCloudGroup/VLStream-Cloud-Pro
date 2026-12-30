package com.ruoyi.vlstream.pro.iot.observation;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Strict parsing is deliberately local to the four result envelopes. */
final class CameraReport {
    static final ObjectMapper JSON = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
    private static final Pattern UUID4 = Pattern.compile("(?i)[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
    private static final Pattern ID = Pattern.compile("[a-zA-Z0-9_.:-]{1,128}");
    static final String FLOW = "flow", LEVEL = "level", DOA = "doa", SOUND = "sound";
    static final String PEDESTRIAN = "pedestrian_flow", CLASSIFICATION = "sound_classification";

    final String kind;
    final ObjectNode payload;
    final String record;
    final String sensor;
    final String rule;
    final String observation;
    final long time;
    final Long start;
    final Map<String, Object> values = new LinkedHashMap<>();

    static String kind(String main, String sub) {
        if ("device".equals(main) && "audioLevelReport".equals(sub)) return LEVEL;
        if (!"aiBiz".equals(main)) return null;
        if ("passengerFlowReport".equals(sub)) return FLOW;
        if ("audioDoaReport".equals(sub)) return DOA;
        if ("audioClassReport".equals(sub)) return SOUND;
        return null;
    }

    static ObjectNode read(String raw) {
        try {
            JsonNode node = JSON.readTree(raw);
            require(node != null && node.isObject(), "invalid object");
            return (ObjectNode) node;
        } catch (IOException ex) {
            throw new IllegalArgumentException("invalid JSON");
        }
    }

    static ObjectNode envelope(String raw, String deviceId) {
        require(raw.getBytes(StandardCharsets.UTF_8).length <= 16384, "report too large");
        ObjectNode e = read(raw);
        only(e, "protocolVersion messageId sentAt deviceId msgDir mainBizType subBizType payload");
        require("2.2".equals(e.path("protocolVersion").textValue()) && deviceId.equals(e.path("deviceId").textValue())
            && "dev2platform".equals(e.path("msgDir").textValue()) && UUID4.matcher(text(e, "messageId")).matches()
            && kind(text(e, "mainBizType"), text(e, "subBizType")) != null && e.path("payload").isObject(), "invalid header");
        millis(e, "sentAt");
        return e;
    }

    CameraReport(String kind, ObjectNode p) {
        this(kind, p, false);
    }

    // A first runtime snapshot is a point, never a made-up one-millisecond interval.
    static CameraReport snapshot(ObjectNode payload) {
        return new CameraReport(FLOW, payload, !payload.has("window_start"));
    }

    private CameraReport(String kind, ObjectNode p, boolean firstSnapshot) {
        this.kind = kind;
        this.payload = p;
        record = id(p, "record_id");
        sensor = p.has("sensor_id") ? id(p, "sensor_id") : null;
        rule = FLOW.equals(kind) ? id(p, "rule_id") : "";
        observation = p.has("observation_id") ? id(p, "observation_id") : null;
        time = millis(p, FLOW.equals(kind) ? "window_end" : "sampled_at");
        start = FLOW.equals(kind) && !firstSnapshot ? millis(p, "window_start") : null;
        switch (kind) {
            case FLOW:
                only(p, "record_id rule_id window_start window_end observed enter_count leave_count");
                require(firstSnapshot ? !flag(p, "observed") : start < time, "invalid interval");
                if (flag(p, "observed")) {
                    integer(p, "enter_count", 0, Integer.MAX_VALUE);
                    integer(p, "leave_count", 0, Integer.MAX_VALUE);
                } else {
                    require(!p.has("enter_count") && !p.has("leave_count"), "missing interval must omit counts");
                }
                break;
            case LEVEL:
                levels(p);
                break;
            case DOA:
                direction(p);
                break;
            case SOUND:
                only(p, "record_id sensor_id sampled_at observation_id raw_label confidence model_version");
                text(p, "raw_label");
                text(p, "model_version");
                double score = number(p, "confidence");
                require(score >= 0 && score <= 1, "invalid confidence");
                break;
            default: throw new IllegalArgumentException("unknown report");
        }
    }

    private void levels(ObjectNode p) {
        only(p, "record_id sensor_id sampled_at window_ms channels");
        integer(p, "window_ms", 1, Integer.MAX_VALUE);
        JsonNode channels = p.path("channels");
        require(channels.isArray() && channels.size() > 0 && channels.size() <= 7, "invalid channels");
        values.put("sampled_at", time);
        for (int i = 1; i <= 7; i++) {
            values.put("mic" + i + "_status", "no_sample");
            values.put("mic" + i + "_dbfs", null);
            values.put("mic" + i + "_dba", null);
        }
        Set<Integer> seen = new HashSet<>();
        for (JsonNode row : channels) {
            int channel = integer(row, "channel", 1, 7);
            require(seen.add(channel), "duplicate channel");
            String prefix = "mic" + channel + "_";
            String status = text(row, "status");
            values.put(prefix + "status", status);
            if ("ok".equals(status) || "uncalibrated".equals(status)) {
                double level = number(row, "rms_dbfs");
                require(level <= 0, "invalid rms_dbfs");
                values.put(prefix + "dbfs", level);
                if ("ok".equals(status)) {
                    only(row, "channel status rms_dbfs laeq_dba");
                    values.put(prefix + "dba", number(row, "laeq_dba"));
                } else only(row, "channel status rms_dbfs");
            } else {
                require("fault".equals(status) || "no_sample".equals(status), "invalid channel status");
                only(row, "channel status");
            }
        }
    }

    private void direction(ObjectNode p) {
        boolean valid = flag(p, "doa_valid");
        String fields = "record_id sensor_id sampled_at observation_id doa_valid";
        values.put("doa_sampled_at", time);
        values.put("doa_valid", valid);
        values.put("doa_angle", null);
        values.put("doa_sector", null);
        if (!valid) only(p, fields);
        else if (p.has("sector")) {
            only(p, fields + " sector");
            JsonNode sector = p.get("sector");
            only(sector, "name start end");
            text(sector, "name");
            require(angle(sector, "start") != angle(sector, "end"), "invalid sector");
            values.put("doa_sector", sector.toString());
        } else {
            only(p, fields + " doa_angle");
            values.put("doa_angle", angle(p, "doa_angle"));
        }
    }

    static String digest(JsonNode node) {
        try {
            byte[] canonical = JSON.writeValueAsBytes(JSON.convertValue(node, Map.class));
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(canonical));
        } catch (IOException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static void require(boolean valid, String why) {
        if (!valid) throw new IllegalArgumentException(why);
    }

    static void only(JsonNode node, String keys) {
        require(node.isObject(), "expected object");
        Set<String> allowed = new HashSet<>(Arrays.asList(keys.split(" ")));
        node.fieldNames().forEachRemaining(k -> require(allowed.contains(k), "unexpected field"));
    }

    static String text(JsonNode n, String key) {
        String s = n.path(key).textValue();
        require(s != null && !s.trim().isEmpty() && s.length() <= 128 && s.trim().equals(s)
            && s.chars().noneMatch(Character::isISOControl), "invalid " + key);
        return s;
    }

    private static String id(JsonNode n, String key) {
        String s = text(n, key);
        require(ID.matcher(s).matches(), "invalid " + key);
        return s;
    }

    static long millis(JsonNode n, String key) {
        String s = text(n, key);
        try {
            Instant instant = Instant.parse(s);
            require(s.endsWith("Z") && instant.getNano() % 1000000 == 0 && instant.getEpochSecond() >= 0
                && !instant.isAfter(Instant.now().plusSeconds(60)), "invalid " + key);
            return instant.toEpochMilli();
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("invalid " + key);
        }
    }

    static boolean flag(JsonNode n, String key) {
        require(n.path(key).isBoolean(), "invalid " + key);
        return n.get(key).booleanValue();
    }

    static int integer(JsonNode n, String key, int min, int max) {
        JsonNode value = n.path(key);
        require(value.isIntegralNumber() && value.canConvertToInt() && value.intValue() >= min && value.intValue() <= max,
            "invalid " + key);
        return value.intValue();
    }

    static double number(JsonNode n, String key) {
        JsonNode value = n.path(key);
        require(value.isNumber() && Double.isFinite(value.doubleValue()), "invalid " + key);
        return value.doubleValue();
    }

    private static double angle(JsonNode n, String key) {
        double angle = number(n, key);
        require(angle >= 0 && angle < 360, "invalid angle");
        return angle;
    }
}
