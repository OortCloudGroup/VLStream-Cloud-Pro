package com.ruoyi.vlstream.pro.iot.observation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;

import static com.ruoyi.vlstream.pro.iot.observation.CameraReport.*;

/** Per installation. Save a snapshot of the calibration and label mapping on each result. */
final class AudioSettings {
    private AudioSettings() {}

    static ObjectNode defaults() {
        ObjectNode result = JSON.createObjectNode().put("revision", 0).put("timeoutSeconds", 3)
            .put("clockwise", true).put("offset", 0);
        ArrayNode channels = result.putArray("channels");
        for (int i = 1; i <= 6; i++) channels.add(i);
        ArrayNode labels = result.putArray("labels");
        fixture(labels, "Crowd", "crowd", "人群喧闹", "Crowd noise");
        fixture(labels, "Shout", "shouting", "喊叫", "Shouting");
        fixture(labels, "Music", "music", "音乐", "Music");
        fixture(labels, "Traffic", "traffic", "车辆噪声", "Vehicle noise");
        fixture(labels, "Other", "other", "其他", "Other");
        return result;
    }

    private static void fixture(ArrayNode labels, String raw, String type, String zh, String en) {
        labels.addObject().put("model", "fixture-v1").put("label", raw).put("type", type)
            .put("zh", zh).put("en", en).put("enabled", false).put("threshold", .5).put("cooldown", 30);
    }

    static void validate(ObjectNode s) {
        only(s, "revision timeoutSeconds clockwise offset channels labels");
        integer(s, "revision", 0, Integer.MAX_VALUE - 1);
        integer(s, "timeoutSeconds", 1, 86400);
        flag(s, "clockwise");
        require(Math.abs(number(s, "offset")) <= 360, "invalid offset");
        require(s.path("channels").isArray() && s.get("channels").size() == 6, "six channels required");
        Set<Integer> channels = new HashSet<>();
        for (JsonNode ch : s.get("channels")) {
            require(ch.isIntegralNumber() && ch.canConvertToInt() && ch.intValue() >= 1 && ch.intValue() <= 7
                && channels.add(ch.intValue()), "invalid channel mapping");
        }
        Set<String> keys = new HashSet<>();
        require(s.path("labels").isArray() && s.get("labels").size() <= 100, "invalid labels");
        for (JsonNode row : s.get("labels")) {
            only(row, "model label type zh en enabled threshold cooldown");
            require(keys.add(text(row, "model") + "\n" + text(row, "label")), "duplicate label");
            String type = text(row, "type");
            require(type.matches("[a-z][a-z0-9_]{0,63}") && !"unknown".equals(type), "invalid category");
            text(row, "zh");
            text(row, "en");
            flag(row, "enabled");
            double threshold = number(row, "threshold");
            require(threshold >= 0 && threshold <= 1, "invalid threshold");
            integer(row, "cooldown", 0, 86400);
        }
        require(s.toString().length() < 20000, "settings too large");
    }

    static JsonNode classify(ObjectNode data, ObjectNode settings) {
        for (JsonNode label : settings.path("labels")) {
            if (label.get("model").equals(data.get("model_version")) && label.get("label").equals(data.get("raw_label"))) {
                data.put("sound_type", label.get("type").textValue()).put("zh", label.get("zh").textValue())
                    .put("en", label.get("en").textValue())
                    .put("low_confidence", data.get("confidence").doubleValue() < label.get("threshold").doubleValue());
                return label;
            }
        }
        data.put("sound_type", "unknown").put("zh", "未知").put("en", "Unknown");
        return null;
    }

    static void mapDirection(ObjectNode data, ObjectNode settings) {
        data.set("channels", settings.get("channels"));
        data.set("clockwise", settings.get("clockwise"));
        data.set("offset", settings.get("offset"));
        if (!data.path("doa_valid").asBoolean()) return;
        if (data.has("sector")) {
            JsonNode sector = data.get("sector");
            boolean cw = settings.get("clockwise").booleanValue();
            data.put("relative_start", relative(sector.get(cw ? "start" : "end"), settings));
            data.put("relative_end", relative(sector.get(cw ? "end" : "start"), settings));
        } else data.put("relative_angle", relative(data.get("doa_angle"), settings));
    }

    private static BigDecimal relative(JsonNode angle, ObjectNode settings) {
        BigDecimal full = BigDecimal.valueOf(360);
        BigDecimal value = angle.decimalValue();
        return settings.get("offset").decimalValue().add(settings.get("clockwise").asBoolean() ? value : value.negate())
            .remainder(full).add(full).remainder(full).stripTrailingZeros();
    }
}
