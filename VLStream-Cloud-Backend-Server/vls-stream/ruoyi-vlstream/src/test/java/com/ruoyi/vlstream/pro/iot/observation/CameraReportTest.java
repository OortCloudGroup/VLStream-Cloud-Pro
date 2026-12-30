package com.ruoyi.vlstream.pro.iot.observation;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static com.ruoyi.vlstream.pro.iot.observation.CameraReport.*;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
class CameraReportTest {
    static final String TIME = "2026-12-16T10:01:00Z";
    static final String MESSAGE = "98ca9021-e7c3-4150-9245-97e2d545c2c1";

    static ObjectNode obj(String body) {
        return read(body.replace('\'', '"'));
    }

    static ObjectNode header() {
        ObjectNode e = obj("{'protocolVersion':'2.2','deviceId':'cam','msgDir':'dev2platform',"
            + "'mainBizType':'aiBiz','subBizType':'audioClassReport'}").put("messageId", MESSAGE).put("sentAt", TIME);
        e.set("payload", sound());
        return e;
    }

    static ObjectNode sound() {
        return obj("{'record_id':'a','sensor_id':'mic','model_version':'fixture-v1','raw_label':'Music','confidence':0.5}")
            .put("sampled_at", TIME);
    }

    static ObjectNode direction() {
        return obj("{'record_id':'d','doa_valid':true,'sensor_id':'mic'}").put("sampled_at", TIME);
    }

    static ObjectNode level(String rows) {
        return obj("{'record_id':'b','window_ms':1000,'channels':[" + rows + "]}").put("sampled_at", TIME);
    }

    @Test void acceptsOnlyTheFourBusinessPairs() {
        assertEquals(FLOW, kind("aiBiz", "passengerFlowReport"));
        assertEquals(LEVEL, kind("device", "audioLevelReport"));
        assertEquals(DOA, kind("aiBiz", "audioDoaReport"));
        assertEquals(SOUND, kind("aiBiz", "audioClassReport"));
        assertNull(kind("device", "audioClassReport"));
        assertNull(kind("aiBiz", "modelReport"));
        assertNull(kind("aiBiz", "audioLevelReport"));
    }

    @Test void rejectsWrongDeviceDirectionVersionIdAndHeaderFields() {
        assertEquals(header(), envelope(header().toString(), "cam"));
        for (ObjectNode e : new ObjectNode[]{header().put("deviceId", "other"), header().put("msgDir", "platform2dev"),
            header().put("protocolVersion", "3.0"), header().put("tenantId", "spoof"),
            header().put("messageId", "98ca9021-e7c3-1150-9245-97e2d545c2c1"), header().put("sentAt", 1)}) {
            assertThrows(IllegalArgumentException.class, () -> envelope(e.toString(), "cam"));
        }
    }

    @Test void rejectsDuplicateJsonTrailingGarbageAndOversize() {
        assertThrows(IllegalArgumentException.class, () -> obj("{'a':1,'a':2}"));
        assertThrows(IllegalArgumentException.class, () -> read("{} {}"));
        assertThrows(IllegalArgumentException.class, () -> envelope(header() + new String(new char[16384]), "cam"));
        assertEquals(digest(obj("{'a':1,'b':{'x':2,'z':3}}")), digest(obj("{'b':{'z':3,'x':2},'a':1}")));
    }

    @Test void distinguishesAbsentAndZeroIntervals() {
        ObjectNode p = obj("{'record_id':'f','rule_id':'line','window_start':'2026-12-16T10:00:00Z','observed':false}")
            .put("window_end", TIME);
        assertEquals(60000L, new CameraReport(FLOW, p).time - new CameraReport(FLOW, p).start);
        assertThrows(IllegalArgumentException.class, () -> new CameraReport(FLOW, p.put("enter_count", 0)));
        p.put("observed", true);
        assertThrows(IllegalArgumentException.class, () -> new CameraReport(FLOW, p));
        assertDoesNotThrow(() -> new CameraReport(FLOW, p.put("leave_count", 0)));
        assertThrows(IllegalArgumentException.class, () -> new CameraReport(FLOW, p.deepCopy().put("window_start", TIME)));
        assertThrows(IllegalArgumentException.class, () -> new CameraReport(FLOW, p.deepCopy().put("leave_count", -1)));
        assertThrows(IllegalArgumentException.class, () -> new CameraReport(FLOW, p.deepCopy().put("enter_count", .1)));
        p.remove("window_start");
        p.remove("enter_count");
        p.remove("leave_count");
        p.put("observed", false);
        assertThrows(IllegalArgumentException.class, () -> new CameraReport(FLOW, p));
        assertNull(snapshot(p).start);
    }

    @Test void levelsKeepIndependentValuesAndExplicitlyClearMissingData() {
        CameraReport r = new CameraReport(LEVEL, level("{'channel':7,'status':'ok','rms_dbfs':0,'laeq_dba':44.4},"
            + "{'channel':5,'status':'fault'},{'channel':2,'status':'uncalibrated','rms_dbfs':-24.4}"));
        assertEquals(22, r.values.size());
        assertEquals("no_sample", r.values.get("mic1_status"));
        assertEquals(0D, r.values.get("mic7_dbfs"));
        assertEquals(44.4D, r.values.get("mic7_dba"));
        assertEquals(-24.4D, r.values.get("mic2_dbfs"));
        assertNull(r.values.get("mic2_dba"));
        assertNull(r.values.get("mic5_dbfs"));
        assertNull(r.sensor);
    }

    @Test void rejectsBadChannelsAndImpossibleCalibration() {
        String one = "{'channel':1,'status':'fault'}";
        for (String rows : new String[]{"", one + "," + one, "{'channel':0,'status':'fault'}",
                "{'channel':8,'status':'fault'}", "{'channel':1,'status':'ok','rms_dbfs':0}",
                "{'channel':1,'status':'uncalibrated','rms_dbfs':-1,'laeq_dba':15}",
                "{'channel':1,'status':'uncalibrated','rms_dbfs':0.1}",
                "{'channel':1,'status':'no_sample','rms_dbfs':0}"}) {
            assertThrows(IllegalArgumentException.class, () -> new CameraReport(LEVEL, level(rows)), rows);
        }
        assertThrows(IllegalArgumentException.class, () -> new CameraReport(LEVEL, level(one).put("window_ms", 0)));
    }

    @Test void refusesTypeCoercionsUnexpectedMediaAndFutureTimes() {
        for (ObjectNode p : new ObjectNode[]{sound().put("audio", "clip"), sound().put("confidence", "0.5"),
                sound().put("raw_label", ""), sound().put("model_version", " "), sound().put("confidence", 1.01),
                sound().put("confidence", -.001), sound().put("confidence", Double.NaN),
                sound().put("sampled_at", "2999-01-01T00:00:00Z"), sound().put("sampled_at", "2026-12-16T10:01:00"),
                sound().put("sampled_at", "2026-12-16T10:01:00.000123Z"), sound().put("record_id", "../other")}) {
            assertThrows(IllegalArgumentException.class, () -> new CameraReport(SOUND, p));
        }
    }

    @Test void zeroIsValidButInvalidDirectionClearsOldAngle() {
        for (double angle : new double[]{0, 90, 180, 270, 359, 359.999}) {
            ObjectNode p = direction().put("doa_angle", angle);
            assertEquals(angle, new CameraReport(DOA, p).values.get("doa_angle"));
            AudioSettings.mapDirection(p, AudioSettings.defaults());
            assertEquals(angle, p.path("relative_angle").asDouble(), .0001);
        }
        ObjectNode invalid = direction().put("doa_valid", false);
        assertNull(new CameraReport(DOA, invalid).values.get("doa_angle"));
        assertThrows(IllegalArgumentException.class, () -> new CameraReport(DOA, invalid.put("doa_angle", 0)));
        for (double angle : new double[]{-1, 360, 450, Double.POSITIVE_INFINITY})
            assertThrows(IllegalArgumentException.class, () -> new CameraReport(DOA, direction().put("doa_angle", angle)));
    }

    @Test void directionRotationAndCounterclockwiseSectorPreserveBounds() {
        ObjectNode settings = AudioSettings.defaults().put("offset", 1);
        ObjectNode p = direction().put("doa_angle", 359);
        AudioSettings.mapDirection(p, settings);
        assertEquals(0, p.get("relative_angle").intValue());
        settings.put("clockwise", false).put("offset", -10);
        p = direction().put("doa_angle", 90);
        AudioSettings.mapDirection(p, settings);
        assertEquals(260, p.get("relative_angle").intValue());
        ObjectNode sector = direction();
        sector.set("sector", obj("{'name':'A','start':335,'end':5}"));
        assertDoesNotThrow(() -> new CameraReport(DOA, sector));
        AudioSettings.mapDirection(sector, settings);
        assertFalse(sector.has("relative_angle"));
        assertEquals(345, sector.get("relative_start").asInt());
        assertEquals(15, sector.get("relative_end").asInt());
        assertEquals("A", sector.path("sector").path("name").asText());
    }

    @Test void acceptsOnlySixDistinctChannelsAndUnambiguousLabels() {
        ObjectNode s = AudioSettings.defaults();
        AudioSettings.validate(s);
        s.withArray("channels").remove(5);
        assertThrows(IllegalArgumentException.class, () -> AudioSettings.validate(s));
        s.withArray("channels").add(1);
        assertThrows(IllegalArgumentException.class, () -> AudioSettings.validate(s));
        s.withArray("channels").remove(5);
        s.withArray("channels").add(7);
        s.withArray("labels").add(s.get("labels").get(0).deepCopy());
        assertThrows(IllegalArgumentException.class, () -> AudioSettings.validate(s));
        assertThrows(IllegalArgumentException.class, () -> AudioSettings.validate(AudioSettings.defaults().put("timeoutSeconds", 0)));
    }

    @Test void classificationIsVersionSpecificAndUnknownIsNotOther() {
        ObjectNode s = AudioSettings.defaults();
        for (com.fasterxml.jackson.databind.JsonNode label : s.path("labels")) {
            ObjectNode p = sound().put("raw_label", label.path("label").textValue());
            assertFalse(AudioSettings.classify(p, s).get("enabled").asBoolean());
            assertEquals(label.get("type"), p.get("sound_type"));
            assertFalse(p.get("low_confidence").asBoolean());
            AudioSettings.classify(p.put("confidence", .49), s);
            assertTrue(p.get("low_confidence").asBoolean());
        }
        ObjectNode p = sound().put("model_version", "v2");
        assertNull(AudioSettings.classify(p, s));
        assertEquals("unknown", p.path("sound_type").asText());
        assertEquals("Unknown", p.path("en").asText());
    }
}
