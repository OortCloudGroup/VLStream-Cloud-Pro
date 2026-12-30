package com.ruoyi.vlstream.pro.iot.observation;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static com.ruoyi.vlstream.pro.iot.observation.CameraReportTest.obj;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
class ObservationFlowTest {
    private final ObjectNode config = obj("{'revision':12,'runtime_instance':'boot',"
        + "'capabilities':{'execution_supported':true,'execution_event_types':['passenger_flow']},"
        + "'rules':[{'id':'gate','enabled':true,'event_type':'passenger_flow','parameters':{'counting_mode':'directional'}}],"
        + "'runtime':[{'id':'gate','state':'armed','counting_mode':'directional','counter_scope':'runtime_session',"
        + "'enter_count':100,'leave_count':70,'observation_gaps':0,'uncertain_tracks':0}]}");
    private final ObjectNode runtime = (ObjectNode) config.get("runtime").get(0);
    private final ObjectNode first = FlowSnapshots.sample(config, "gate", null, 10000, 5).put("sampledMs", 10000);

    private ObjectNode next() {
        return FlowSnapshots.sample(config, "gate", first, 11000, 5);
    }

    @Test void firstBuildsBaselineAndEqualTotalsAreObservedZeros() {
        assertEquals("baseline", first.get("reason").asText());
        assertFalse(first.has("enter_count"));
        assertTrue(next().get("observed").asBoolean());
        assertEquals(0, next().get("enter_count").intValue());
        assertEquals(0, next().get("leave_count").intValue());
    }

    @Test void usesDeltasAndDoesNotAddCumulativeCounts() {
        runtime.put("enter_count", 102).put("leave_count", 71);
        assertEquals(2, next().get("enter_count").asInt());
        assertEquals(1, next().get("leave_count").asInt());
    }

    @Test void resetsOnNewSessionRevisionRuleChangeAndRegression() {
        config.put("runtime_instance", "reboot");
        assertEquals("reset", next().get("reason").asText());
        config.put("runtime_instance", "boot").put("revision", 13);
        assertEquals("reset", next().get("reason").asText());
        config.put("revision", 12);
        runtime.put("leave_count", 69);
        assertEquals("reset", next().get("reason").asText());
        runtime.put("leave_count", 71);
        ((ObjectNode) config.path("rules").get(0).path("parameters")).put("direction", "out");
        assertEquals("reset", next().get("reason").asText());
        assertFalse(next().has("leave_count"));
    }

    @Test void marksClockRegressionGapsAndTimeoutAsIncomplete() {
        for (long t : new long[]{9999, 10000, 15001}) {
            assertEquals("gap", FlowSnapshots.sample(config, "gate", first, t, 5).get("reason").asText());
        }
        runtime.put("observation_gaps", 1);
        assertEquals("gap", next().get("reason").asText());
        runtime.put("observation_gaps", 0).put("uncertain_tracks", 1);
        ObjectNode dropped = next();
        assertFalse(dropped.has("inTotal"));
        runtime.put("uncertain_tracks", 0);
        assertEquals("baseline", FlowSnapshots.sample(config, "gate", dropped, 12000, 5).get("reason").asText());
    }

    @Test void cannotTrustMissingCapabilityNonDirectionalOrMalformedCounters() {
        for (String key : new String[]{"state", "counter_scope", "id", "counting_mode", "enter_count", "leave_count",
                "observation_gaps", "uncertain_tracks"}) {
            ObjectNode copy = config.deepCopy();
            ((ObjectNode) copy.get("runtime").get(0)).put(key, "invalid");
            assertFalse(FlowSnapshots.sample(copy, "gate", first, 11000, 5).has("inTotal"), key);
        }
        ((ObjectNode) config.get("capabilities")).put("execution_supported", false);
        assertFalse(next().has("inTotal"));
    }
}
