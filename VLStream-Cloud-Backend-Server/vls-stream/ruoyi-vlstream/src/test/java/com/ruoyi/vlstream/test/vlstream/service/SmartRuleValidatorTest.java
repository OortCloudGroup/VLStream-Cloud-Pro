package com.ruoyi.vlstream.test.vlstream.service;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
class SmartRuleValidatorTest {

    private JSONObject baseParams() {
        return new JSONObject()
            .set("abnormal_audio_input", false)
            .set("sound_intensity_rises_steeply", false)
            .set("sound_intensity_drops_sharply", false)
            .set("sensitivity1", 50)
            .set("sensitivity2", 50)
            .set("sound_intensity_threshold", 50)
            .set("confidence", 40)
            .set("duration_seconds", 0)
            .set("direction", "both");
    }

    private JSONObject baseSchedule() {
        return new JSONObject()
            .set("frequency", "每天")
            .set("anchor_date", "2026-12-23")
            .set("time_periods", new JSONArray().put(
                new JSONObject().set("start", "00:00").set("end", "24:00")));
    }

    private JSONObject baseLinkage() {
        return new JSONObject()
            .set("email_linkage", false)
            .set("upload_center", true)
            .set("alarm_output", false)
            .set("recording", false)
            .set("storage", false);
    }

    private JSONObject rectGeometry() {
        return new JSONObject().set("points", new JSONArray()
            .put(new JSONObject().set("x", 0.1).set("y", 0.1))
            .put(new JSONObject().set("x", 0.9).set("y", 0.1))
            .put(new JSONObject().set("x", 0.9).set("y", 0.9))
            .put(new JSONObject().set("x", 0.1).set("y", 0.9)));
    }

    private JSONObject rule(String id, String eventType, String modelId, boolean enabled) {
        return new JSONObject()
            .set("id", id)
            .set("name", "测试规则-" + id)
            .set("event_type", eventType)
            .set("model_id", modelId)
            .set("enabled", enabled)
            .set("parameters", baseParams())
            .set("schedule_time", baseSchedule())
            .set("linkage_mode", baseLinkage());
    }

    @Test
    void acceptsValidRegionAndStaticRules() {
        JSONObject intrusion = rule("r1", "region_intrusion", "builtin-person-vehicle-6cls", true);
        intrusion.getJSONObject("parameters")
            .set("geometry", rectGeometry())
            .set("class_ids", new JSONArray().put(0))
            .set("class_names", new JSONArray().put("人员"))
            .set("cooldown_seconds", 30);

        JSONObject left = rule("r2", "object_left", "", true);
        left.getJSONObject("parameters")
            .set("geometry", rectGeometry())
            .set("duration_seconds", 10)
            .set("sensitivity1", 60);

        assertDoesNotThrow(() -> SmartRuleValidator.validateSetConfig(
            42, new JSONArray().put(intrusion).put(left)));
    }

    @Test
    void rejectsRevisionBoundariesAndReservedOrdinaryPrefix() {
        SmartRuleProtocolException maxRev = assertThrows(
            SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(1_000_000_000, new JSONArray()));
        assertEquals(409, maxRev.getProtocolCode());
        assertEquals(4091, maxRev.getErrCode());

        JSONObject badId = rule("ordinary_motion", "motion_detection", "", false);
        SmartRuleProtocolException prefixEx = assertThrows(
            SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(0, new JSONArray().put(badId)));
        assertEquals(4007, prefixEx.getErrCode());
    }

    @Test
    void enforcesRuleEnabledAndModelLimits() {
        JSONArray tooMany = new JSONArray();
        for (int i = 0; i < 25; i++) {
            tooMany.put(rule("r" + i, "motion_detection", "", false));
        }
        assertEquals(4003, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(0, tooMany)).getErrCode());

        JSONArray nineEnabled = new JSONArray();
        for (int i = 0; i < 9; i++) {
            JSONObject r = rule("m" + i, "motion_detection", "", true);
            r.getJSONObject("parameters").set("geometry", rectGeometry()).set("duration_seconds", 5);
            nineEnabled.put(r);
        }
        assertEquals(4003, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(0, nineEnabled)).getErrCode());

        JSONObject m1 = rule("a1", "face_detection", "builtin-face-detection", true);
        m1.getJSONObject("parameters").set("geometry", rectGeometry()).set("duration_seconds", 1)
            .set("class_ids", new JSONArray().put(0)).set("class_names", new JSONArray().put("人脸"));
        JSONObject m2 = rule("a2", "no_helmet", "builtin-helmet-detection", true);
        m2.getJSONObject("parameters").set("geometry", rectGeometry()).set("duration_seconds", 1)
            .set("class_ids", new JSONArray().put(1)).set("class_names", new JSONArray().put("未戴安全帽"));
        JSONObject m3 = rule("a3", "no_mask", "builtin-mask-detection", true);
        m3.getJSONObject("parameters").set("geometry", rectGeometry()).set("duration_seconds", 1)
            .set("class_ids", new JSONArray().put(1)).set("class_names", new JSONArray().put("未佩戴口罩"));

        assertEquals(4003, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(1, new JSONArray().put(m1).put(m2).put(m3))).getErrCode());
    }

    @Test
    void validatesAudioConstraintsAndDraftOnlyTypes() {
        JSONObject audio = rule("aud1", "audio_anomaly_detection", "", true);
        audio.set("linkage_mode", new JSONObject()
            .set("email_linkage", false).set("upload_center", false)
            .set("alarm_output", false).set("recording", false).set("storage", false));
        audio.getJSONObject("parameters")
            .set("low_level_enabled", true)
            .set("low_level_dbfs", -55)
            .set("low_level_seconds", 10)
            .set("geometry", new JSONObject().set("points", new JSONArray()));
        assertDoesNotThrow(() -> SmartRuleValidator.validateSetConfig(1, new JSONArray().put(audio)));

        audio.getJSONObject("parameters").set("geometry", rectGeometry());
        assertEquals(4004, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(1, new JSONArray().put(audio))).getErrCode());

        audio.getJSONObject("parameters").set("geometry", new JSONObject().set("points", new JSONArray()));
        audio.getJSONObject("linkage_mode").set("upload_center", true);
        assertEquals(4006, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(1, new JSONArray().put(audio))).getErrCode());

        JSONObject draft = rule("dr1", "structured_detection", "", true);
        assertEquals(4002, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(1, new JSONArray().put(draft))).getErrCode());
    }

    @Test
    void validatesGeometryForConvexStaticAndPassengerFlowDirectionalPolygon() {
        // Concave L-shape polygon rejected for region_intrusion
        JSONObject concave = new JSONObject().set("points", new JSONArray()
            .put(new JSONObject().set("x", 0.1).set("y", 0.1))
            .put(new JSONObject().set("x", 0.6).set("y", 0.1))
            .put(new JSONObject().set("x", 0.6).set("y", 0.4))
            .put(new JSONObject().set("x", 0.9).set("y", 0.4))
            .put(new JSONObject().set("x", 0.9).set("y", 0.9))
            .put(new JSONObject().set("x", 0.1).set("y", 0.9)));

        JSONObject intrusion = rule("c1", "region_intrusion", "custom-model", true);
        intrusion.getJSONObject("parameters")
            .set("geometry", concave)
            .set("class_ids", new JSONArray().put(0))
            .set("class_names", new JSONArray().put("person"));
        assertEquals(4004, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(0, new JSONArray().put(intrusion))).getErrCode());

        // Concave simple polygon ALLOWED for passenger_flow directional with entry_edge/exit_edge
        JSONObject flow = rule("f1", "passenger_flow", "custom-model", true);
        flow.getJSONObject("parameters")
            .set("geometry", concave)
            .set("counting_mode", "directional")
            .set("flow_shape", "polygon")
            .set("entry_edge", 0)
            .set("exit_edge", 4)
            .set("class_ids", new JSONArray().put(0))
            .set("class_names", new JSONArray().put("person"));
        assertDoesNotThrow(() -> SmartRuleValidator.validateSetConfig(0, new JSONArray().put(flow)));

        flow.getJSONObject("parameters").set("exit_edge", 0);
        assertEquals(4004, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(0, new JSONArray().put(flow))).getErrCode());

        // Non-axis-aligned quad rejected for motion_detection
        JSONObject motion = rule("mv1", "motion_detection", "", true);
        motion.getJSONObject("parameters")
            .set("duration_seconds", 5)
            .set("geometry", new JSONObject().set("points", new JSONArray()
                .put(new JSONObject().set("x", 0.1).set("y", 0.1))
                .put(new JSONObject().set("x", 0.8).set("y", 0.2))
                .put(new JSONObject().set("x", 0.9).set("y", 0.9))
                .put(new JSONObject().set("x", 0.1).set("y", 0.8))));
        assertEquals(4004, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(0, new JSONArray().put(motion))).getErrCode());
    }

    @Test
    void validatesCountThresholdSchedulesLinkagesAndCustomWhitelists() {
        JSONObject motionWithCount = rule("mc1", "motion_detection", "", false);
        motionWithCount.getJSONObject("parameters").set("count_threshold", 3);
        assertEquals(4001, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(0, new JSONArray().put(motionWithCount))).getErrCode());

        JSONObject badLink = rule("lk1", "motion_detection", "", false);
        badLink.getJSONObject("linkage_mode").set("recording", true).set("upload_center", false);
        assertEquals(4006, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(0, new JSONArray().put(badLink))).getErrCode());

        JSONObject overlap = rule("ov1", "motion_detection", "", false);
        overlap.getJSONObject("schedule_time").set("time_periods", new JSONArray()
            .put(new JSONObject().set("start", "08:00").set("end", "12:00"))
            .put(new JSONObject().set("start", "11:30").set("end", "14:00")));
        assertEquals(4005, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(0, new JSONArray().put(overlap))).getErrCode());

        JSONObject everyN = rule("en1", "motion_detection", "", false);
        everyN.getJSONObject("schedule_time")
            .set("frequency", "隔天")
            .set("anchor_date", "2026-12-23")
            .set("time_periods", new JSONArray()
                .put(new JSONObject().set("interval", 2))
                .put(new JSONObject().set("start", "09:00").set("end", "18:00")));
        assertDoesNotThrow(() -> SmartRuleValidator.validateSetConfig(0, new JSONArray().put(everyN)));

        JSONObject hotWork = rule("hw1", "unattended_hot_work", "custom-hw", true);
        hotWork.getJSONObject("parameters")
            .set("geometry", rectGeometry())
            .set("duration_seconds", 10)
            .set("class_ids", new JSONArray().put(0).put(1))
            .set("class_names", new JSONArray().put("FIRE_SPARK").put("Person"));
        assertDoesNotThrow(() -> SmartRuleValidator.validateSetConfig(0, new JSONArray().put(hotWork)));

        JSONObject badCenter = rule("nh1", "no_helmet", "custom-ppe", true);
        badCenter.getJSONObject("parameters")
            .set("geometry", rectGeometry())
            .set("duration_seconds", 5)
            .set("class_ids", new JSONArray().put(0))
            .set("class_names", new JSONArray().put("helmet_on"));
        assertEquals(4007, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateSetConfig(0, new JSONArray().put(badCenter))).getErrCode());
    }

    @Test
    void validatesLabelFaceConstraints() {
        assertDoesNotThrow(() -> SmartRuleValidator.validateLabelFace(
            "rule-face-01", "face-1", "", "张三", true, false));
        assertDoesNotThrow(() -> SmartRuleValidator.validateLabelFace(
            "rule-face-01", "face-1", "张三", "", null, null));

        assertEquals(4008, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateLabelFace("rule-face-01", "face-1", "", "张三", true, null)).getErrCode());
        assertEquals(4008, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateLabelFace("rule-face-01", "face-1", "", "", true, false)).getErrCode());
        assertEquals(4008, assertThrows(SmartRuleProtocolException.class,
            () -> SmartRuleValidator.validateLabelFace("rule-face-01", "face-1", "", "张\n三", false, false)).getErrCode());
    }
}
