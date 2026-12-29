package com.oortcloud.vlstream.gateway.vendor.hik.isup;

import com.oortcloud.vlstream.gateway.model.AiEvent;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class HikCityTargetTest {
    private AiEvent convert(String rules) {
        HikRawAlarm alarm = new HikRawAlarm();
        alarm.alarmType = 13;
        alarm.isapiData = ("{\"eventType\":\"cityManagement\",\"Result\":" + rules + "}").getBytes(StandardCharsets.UTF_8);
        return HikAlarmConverter.convert(alarm, Set.of()).event;
    }

    @Test
    void recoversActualCameraRectangleWithoutConfusingRulePolygon() {
        AiEvent event = convert("""
                [{"subEventType":"illegalParkingofNon-MotorVehicle","confidence":56,
                  "Target":[{"targetID":1184,"Rect":{"height":0.08,"width":0.045,"x":0.186,"y":0.459},
                    "detectRect":{"polygon":[{"x":0.019,"y":0.949},{"x":0.98,"y":0.019}]}}]}]
                """);
        assertEquals(1, event.getTargets().size());
        AiEvent.Target target = event.getTargets().get(0);
        assertEquals("1184", target.getTargetId());
        assertEquals(0.186, ((Number) target.getBbox().get("x")).doubleValue());
        assertEquals(0.045, ((Number) target.getBbox().get("w")).doubleValue());
        assertEquals(0.56, target.getScore());
        assertEquals("NORMALIZED", target.getAttributes().get("bboxCoordinateSystem"));
    }

    @Test
    void keepsMultipleTargetsAndConfidenceScopedToMatchingSubtype() {
        AiEvent event = convert("""
                [{"subEventType":"illegalParkingofNon-MotorVehicle","confidence":56,
                  "Target":[{"targetID":1,"Rect":{"x":0.1,"y":0.2,"width":0.1,"height":0.2}},
                             {"targetID":2,"Rect":{"x":0.3,"y":0.4,"width":0.1,"height":0.2},"confidence":85}]},
                 {"subEventType":"garbageExposure","confidence":99,
                  "Target":[{"targetID":3,"Rect":{"x":0.1,"y":0.2,"width":0.1,"height":0.2}}]}]
                """);
        assertEquals(2, event.getTargets().size());
        assertEquals(0.56, event.getTargets().get(0).getScore());
        assertEquals(0.85, event.getTargets().get(1).getScore());
    }

    @Test
    void coordinateExtractionDoesNotRequireConfidence() {
        AiEvent event = convert("""
                [{"subEventType":"illegalParkingofNon-MotorVehicle",
                  "Target":[{"Rect":{"x":0.1,"y":0.2,"width":0.1,"height":0.2}}]}]
                """);
        assertEquals(1, event.getTargets().size());
        assertNotNull(event.getTargets().get(0).getBbox());
        assertNull(event.getTargets().get(0).getScore());
    }

    @Test
    void ignoresRuleAreasAndMalformedOrOutOfImageRectangles() {
        for (String rect : new String[]{"{}", "{\"x\":-0.1,\"y\":0,\"width\":0.2,\"height\":0.2}",
                "{\"x\":0.9,\"y\":0,\"width\":0.2,\"height\":0.2}",
                "{\"x\":0,\"y\":0,\"width\":0,\"height\":0.2}",
                "{\"x\":\"0.1\",\"y\":0,\"width\":0.2,\"height\":0.2}"}) {
            AiEvent event = convert("[{\"subEventType\":\"illegalParkingofNon-MotorVehicle\",\"Target\":[{\"Rect\":" + rect
                    + ",\"detectRect\":{\"polygon\":[{\"x\":0,\"y\":0}]}}]}]");
            assertTrue(event.getTargets().isEmpty());
        }
    }

    @Test
    void missingPrimaryRuleConfidenceNeverBorrowsAnotherRulesScore() {
        AiEvent event = convert("""
                [{"subEventType":"illegalParkingofNon-MotorVehicle","Target":[]},
                 {"subEventType":"garbageExposure","confidence":99,"Target":[]}]
                """);
        assertTrue(event.getTargets().isEmpty());
    }

    @Test
    void motionAlarmWithoutCoordinatesNeverGetsInventedBox() {
        HikRawAlarm alarm = new HikRawAlarm();
        alarm.alarmType = 13;
        alarm.isapiData = "<EventNotificationAlert><eventType>VMD</eventType><targetType>human</targetType></EventNotificationAlert>".getBytes(StandardCharsets.UTF_8);
        assertTrue(HikAlarmConverter.convert(alarm, Set.of()).event.getTargets().isEmpty());
    }
}
