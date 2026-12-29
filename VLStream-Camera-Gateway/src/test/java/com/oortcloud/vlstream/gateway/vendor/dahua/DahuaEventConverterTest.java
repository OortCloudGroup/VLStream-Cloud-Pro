package com.oortcloud.vlstream.gateway.vendor.dahua;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.core.DeviceSession;
import com.oortcloud.vlstream.gateway.model.AiEvent;
import com.oortcloud.vlstream.gateway.model.StandardEventType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.jna.Memory;
import com.sun.jna.NativeLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DahuaEventConverterTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private DeviceSession session() {
        DeviceSession s = new DeviceSession();
        s.setAdapter(DahuaNetSdkAdapter.NAME);
        s.setDeviceId("DH-SN-001");
        s.setDeviceCode("DH-CODE-001");
        s.setSerial("DH-SN-001");
        return s;
    }

    @ParameterizedTest
    @CsvSource({
            "0x00000260, GARBAGE_OVERFLOW",
            "0x0000025F, GARBAGE_EXPOSED",
            "0x00000261, GARBAGE_EXPOSED",
            "0x00000373, GARBAGE_EXPOSED",
            "0x00000425, GARBAGE_MIXED",
            "0x00000426, GARBAGE_MIXED",
            "0x00000459, GARBAGE_SCATTERED",
            "0x00000427, GARBAGE_OFF_HOURS",
            "0x00000247, ILLEGAL_DUMPING",
            "0x00000349, ILLEGAL_DUMPING",
            "0x00000246, ILLEGAL_STALL",
            "0x0000024E, ILLEGAL_STALL",
            "0x0000033B, ILLEGAL_STALL",
            "0x0000024F, ILLEGAL_PARKING",
            "0x00000250, ILLEGAL_PARKING",
            "0x00000116, ILLEGAL_PARKING",
            "0x00000108, ILLEGAL_PARKING",
            "0x00000347, HANG_CLOTHES",
            "0x00000348, ILLEGAL_ADVERTISEMENT",
            "0x0000023B, ILLEGAL_ADVERTISEMENT",
            "0x00000299, ROAD_TOSS",
            "0x0000012E, ROAD_TOSS",
            "0x00000248, ROAD_TOSS",
            "0x0000030F, ILLEGAL_BUILDING",
            "0x0000040E, ROAD_DAMAGE",
            "0x000004CA, ROAD_DAMAGE",
            "0x0000025D, ROAD_WATERLOGGING",
            "0x0000030D, ROAD_WATERLOGGING",
            "0x0000046A, ROAD_WATERLOGGING",
            "0x00000002, LINE_CROSSING",
            "0x00000151, LINE_CROSSING",
            "0x00000003, REGION_INTRUSION",
            "0x00000007, LOITERING",
            "0x00000006, STAY",
            "0x0000000B, CROWD_GATHER",
            "0x0000022C, CROWD_GATHER",
            "0x00000121, CROWD_DENSITY",
            "0x00000395, CROWD_DENSITY",
            "0x00000005, OBJECT_LEFT",
            "0x00000369, OBJECT_LEFT",
            "0x00000115, OBJECT_REMOVED",
            "0x0000036A, OBJECT_REMOVED",
            "0x0000000E, FIGHT",
            "0x00000177, FALL_DOWN",
            "0x00000112, ABNORMAL_RUN",
            "0x0000000C, FIRE",
            "0x00000245, FIRE",
            "0x0000000D, SMOKE",
            "0x00000126, AUDIO_ABNORMAL",
            "0x00000153, DEVICE_FAULT",
            "0x00000013, DEVICE_FAULT",
            "0x00000256, DEVICE_FAULT",
            "0x0000001A, FACE_CAPTURE",
            "0x00000117, FACE_CAPTURE",
            "0x00000215, PERSON_DETECT",
            "0x00000175, PERSON_DETECT",
            "0x00000279, PERSON_DETECT",
            "0x00000202, VEHICLE_DETECT",
            "0x0000023F, VEHICLE_DETECT",
            "0x00000176, VEHICLE_DETECT",
            "0x0000027A, VEHICLE_DETECT",
            "0x00000017, LPR",
            "0x00000018, LPR",
            "0x00000120, LPR"
    })
    void mapsAllNetSdkHexConstants(String hex, String expectedType) {
        int dwAlarmType = Integer.decode(hex);
        DahuaRawAlarm raw = new DahuaRawAlarm();
        raw.setDwAlarmType(dwAlarmType);
        raw.setChannel(0);
        raw.setAction(1);
        raw.setEventTime("2026-12-08T10:00:00+08:00");

        AiEvent event = DahuaEventConverter.fromNetSdk(raw, session(), new CameraGatewayProperties.Dahua());
        assertNotNull(event);
        assertEquals(expectedType, event.getEventType());
        assertEquals("DAHUA", event.getVendor());
        assertEquals("NETSDK", event.getAccessProtocol());
        assertEquals(1, event.getChannel());
        assertTrue(event.getEventId().startsWith("DH-"));
    }

    @Test
    void openIntelliDispatchesByRuleTypeAndFallsBackToOther() {
        DahuaRawAlarm crossLine = new DahuaRawAlarm();
        crossLine.setDwAlarmType(DahuaNetSdkLib.EVENT_IVS_OPEN_INTELLI);
        crossLine.setOpenCode("OPEN_001");
        crossLine.setOpenRuleType("CrossLineDetection");
        crossLine.setAction(1);
        AiEvent e1 = DahuaEventConverter.fromNetSdk(crossLine, session(), new CameraGatewayProperties.Dahua());
        assertEquals(StandardEventType.LINE_CROSSING, e1.getEventType());

        DahuaRawAlarm unknownOpen = new DahuaRawAlarm();
        unknownOpen.setDwAlarmType(DahuaNetSdkLib.EVENT_IVS_OPEN_INTELLI);
        unknownOpen.setOpenCode("CUSTOM_ALGO_X");
        unknownOpen.setOpenRuleType("CustomRule");
        unknownOpen.setAction(0);
        AiEvent e2 = DahuaEventConverter.fromNetSdk(unknownOpen, session(), new CameraGatewayProperties.Dahua());
        assertEquals(StandardEventType.OTHER, e2.getEventType());
        assertEquals("CUSTOM_ALGO_X", e2.getAttributes().get("vendorEventName"));
    }

    @Test
    void crossRegionIllegalDumpingSubTypeMapsToIllegalDumping() {
        DahuaRawAlarm raw = new DahuaRawAlarm();
        raw.setDwAlarmType(DahuaNetSdkLib.EVENT_IVS_CROSSREGIONDETECTION);
        raw.setRealEventType("IllegalDumping");
        raw.setAction(1);
        AiEvent e = DahuaEventConverter.fromNetSdk(raw, session(), new CameraGatewayProperties.Dahua());
        assertEquals(StandardEventType.ILLEGAL_DUMPING, e.getEventType());
    }

    @Test
    void structlessEventsCopySafelyWithoutDereferencingUnverifiedStructs() {
        int[] structless = {
                DahuaNetSdkLib.EVENT_IVS_WASTEDUMPED,
                DahuaNetSdkLib.EVENT_IVS_OBJECTSTRUCTLIZE_PERSON,
                DahuaNetSdkLib.EVENT_IVS_VEHICLEANALYSE,
                DahuaNetSdkLib.EVENT_IVS_ROADOCCUPATION_BY_FOREIGNOBJECT
        };
        Memory alarmMem = new Memory(4);
        alarmMem.setInt(0, 2); // 0-based channel 2 -> 1-based channel 3
        byte[] jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, 0x01, 0x02, (byte) 0xFF, (byte) 0xD9};
        Memory picMem = new Memory(jpeg.length);
        picMem.write(0, jpeg, 0, jpeg.length);

        for (int dwType : structless) {
            DahuaRawAlarm raw = DahuaRawAlarm.copyFromNetSdk(dwType, alarmMem, picMem, jpeg.length, 5 * 1024 * 1024);
            AiEvent event = DahuaEventConverter.fromNetSdk(raw, session(), new CameraGatewayProperties.Dahua());
            assertNotNull(event);
            assertEquals(3, event.getChannel());
            assertNotEquals(StandardEventType.OTHER, event.getEventType());
            assertNotNull(event.getImageBase64());
        }
    }

    @Test
    void eventMappingOverrideAndUnknownFallback() {
        CameraGatewayProperties.Dahua cfg = new CameraGatewayProperties.Dahua();
        cfg.getEventMapping().put("0x00000397", "GARBAGE_MIXED");
        cfg.getEventMapping().put("MyCustomCode", "ILLEGAL_BUILDING");

        DahuaRawAlarm raw = new DahuaRawAlarm();
        raw.setDwAlarmType(DahuaNetSdkLib.EVENT_IVS_DUSTBIN_DETECTION);
        AiEvent overridden = DahuaEventConverter.fromNetSdk(raw, session(), cfg);
        assertEquals(StandardEventType.GARBAGE_MIXED, overridden.getEventType());

        DahuaRawAlarm unknown = new DahuaRawAlarm();
        unknown.setDwAlarmType(0x00099999);
        unknown.setSzName("FutureAiEvent");
        AiEvent fallback = DahuaEventConverter.fromNetSdk(unknown, session(), cfg);
        assertNotNull(fallback);
        assertEquals(StandardEventType.OTHER, fallback.getEventType());
        assertEquals("FutureAiEvent", fallback.getAttributes().get("vendorEventName"));
    }

    @Test
    void filtersStopPreAlarmAndIgnoredTypesWhileAllowingSmartMotion() throws Exception {
        CameraGatewayProperties.Dahua cfg = new CameraGatewayProperties.Dahua();

        DahuaRawAlarm stop = new DahuaRawAlarm();
        stop.setDwAlarmType(DahuaNetSdkLib.EVENT_IVS_CROSSLINEDETECTION);
        stop.setAction(2);
        assertNull(DahuaEventConverter.fromNetSdk(stop, session(), cfg));

        DahuaRawAlarm preAlarm = new DahuaRawAlarm();
        preAlarm.setDwAlarmType(DahuaNetSdkLib.EVENT_IVS_CITY_MOTORPARKING);
        preAlarm.setPreAlarm(true);
        assertNull(DahuaEventConverter.fromNetSdk(preAlarm, session(), cfg));

        DahuaRawAlarm motion = new DahuaRawAlarm();
        motion.setDwAlarmType(DahuaNetSdkLib.NET_EVENT_MOTIONDETECT);
        motion.setSzName("VideoMotion");
        assertNull(DahuaEventConverter.fromNetSdk(motion, session(), cfg));

        DahuaRawAlarm smdHuman = new DahuaRawAlarm();
        smdHuman.setDwAlarmType(DahuaNetSdkLib.EVENT_ALARM_SMARTMOTION_HUMAN);
        smdHuman.setSzName("VideoMotion"); // 即使名称带 VideoMotion 也不能屏蔽 SmartMotionHuman
        assertEquals(StandardEventType.PERSON_DETECT,
                DahuaEventConverter.fromNetSdk(smdHuman, session(), cfg).getEventType());

        JsonNode httpStop = mapper.readTree("{\"Code\":\"CrossRegionDetection\",\"Action\":\"Stop\",\"SerialNo\":\"DH1\"}");
        assertNull(DahuaEventConverter.fromHttpJson(httpStop, "DH1", null, null, cfg));

        JsonNode httpSmd = mapper.readTree("{\"Code\":\"SmartMotionVehicle\",\"Action\":\"Start\",\"SerialNo\":\"DH1\"}");
        assertEquals(StandardEventType.VEHICLE_DETECT,
                DahuaEventConverter.fromHttpJson(httpSmd, "DH1", null, null, cfg).getEventType());
    }

    @Test
    void normalizes8192BboxConfidenceAndExtractsSceneImageSlice() {
        DahuaNetSdkLib.DEV_EVENT_DUSTBIN_OVER_FLOW_INFO struct = new DahuaNetSdkLib.DEV_EVENT_DUSTBIN_OVER_FLOW_INFO();
        struct.nChannelID = 1;
        struct.nAction = 1;
        DahuaNetSdkLib.put(struct.szName, "DustbinOverflow");
        struct.UTC.dwYear = 2026;
        struct.UTC.dwMonth = 12;
        struct.UTC.dwDay = 8;
        struct.UTC.dwHour = 14;
        struct.UTC.dwMinute = 30;
        struct.UTC.dwSecond = 0;
        struct.nObjectNum = 1;
        struct.stuObjects[0].nObjectID = 42;
        DahuaNetSdkLib.put(struct.stuObjects[0].szObjectType, "Dustbin");
        struct.stuObjects[0].nConfidence = 204; // 204 / 255 = 0.8
        struct.stuObjects[0].BoundingBox.left = new NativeLong(819);
        struct.stuObjects[0].BoundingBox.top = new NativeLong(1638);
        struct.stuObjects[0].BoundingBox.right = new NativeLong(4915);
        struct.stuObjects[0].BoundingBox.bottom = new NativeLong(6554);

        // 模拟 pBuffer：[0..4]=cutout 噪音, [4..10]=scene JPEG
        byte[] buf = new byte[]{0x01, 0x02, 0x03, 0x04, (byte) 0xFF, (byte) 0xD8, 0x11, 0x22, (byte) 0xFF, (byte) 0xD9};
        struct.stuSceneImage.nOffSet = 4;
        struct.stuSceneImage.nLength = 6;
        struct.write();

        Memory picMem = new Memory(buf.length);
        picMem.write(0, buf, 0, buf.length);

        DahuaRawAlarm raw = DahuaRawAlarm.copyFromNetSdk(
                DahuaNetSdkLib.EVENT_IVS_DUSTBIN_OVER_FLOW, struct.getPointer(), picMem, buf.length, 5 * 1024 * 1024);
        AiEvent event = DahuaEventConverter.fromNetSdk(raw, session(), new CameraGatewayProperties.Dahua());

        assertNotNull(event);
        assertEquals(StandardEventType.GARBAGE_OVERFLOW, event.getEventType());
        assertEquals(2, event.getChannel());
        assertEquals("2026-12-08T14:30:00+08:00", event.getEventTime());
        assertEquals("EXACT", event.getAttributes().get("bboxImageRelation"));
        assertEquals("ALARM_ATTACHMENT", event.getAttributes().get("imageSource"));

        byte[] decoded = java.util.Base64.getDecoder().decode(event.getImageBase64());
        assertEquals(6, decoded.length);
        assertEquals((byte) 0xFF, decoded[0]);
        assertEquals((byte) 0xD8, decoded[1]);

        assertEquals(1, event.getTargets().size());
        AiEvent.Target t = event.getTargets().get(0);
        assertEquals("42", t.getTargetId());
        assertEquals(0.8, t.getScore(), 0.01);
        assertEquals("NORMALIZED", t.getAttributes().get("bboxCoordinateSystem"));
        Map<String, Object> bbox = t.getBbox();
        assertEquals(819 / 8192.0, ((Number) bbox.get("x")).doubleValue(), 1e-4);
        assertEquals(1638 / 8192.0, ((Number) bbox.get("y")).doubleValue(), 1e-4);
        assertEquals((4915 - 819) / 8192.0, ((Number) bbox.get("w")).doubleValue(), 1e-4);
        assertEquals((6554 - 1638) / 8192.0, ((Number) bbox.get("h")).doubleValue(), 1e-4);
    }

    @Test
    void deterministicEventIdMatchesSameInputs() {
        String id1 = DahuaEventConverter.deterministicEventId("DH1", 1, "EVENT_IVS_FIRE", "2026-12-08T14:00:00+08:00");
        String id2 = DahuaEventConverter.deterministicEventId("DH1", 1, "EVENT_IVS_FIRE", "2026-12-08T14:00:00+08:00");
        String id3 = DahuaEventConverter.deterministicEventId("DH1", 2, "EVENT_IVS_FIRE", "2026-12-08T14:00:00+08:00");
        assertEquals(id1, id2);
        assertNotEquals(id1, id3);
    }

    @Test
    void cityMotorParkingFiltersEmPreAlarm1AndProcessesEmPreAlarm0() {
        DahuaNetSdkLib.DEV_EVENT_CITY_MOTORPARKING_INFO warning = new DahuaNetSdkLib.DEV_EVENT_CITY_MOTORPARKING_INFO();
        warning.nChannelID = 0;
        warning.nAction = 1;
        warning.nEventID = 501;
        warning.emPreAlarm = 1; // EM_PREALARM_VIOLATION_WARNING_EVENT
        warning.UTC.dwYear = 2026;
        warning.UTC.dwMonth = 12;
        warning.UTC.dwDay = 8;
        warning.UTC.dwHour = 15;
        warning.UTC.dwMinute = 0;
        warning.UTC.dwSecond = 0;
        warning.write();

        DahuaRawAlarm warningRaw = DahuaRawAlarm.copyFromNetSdk(
                DahuaNetSdkLib.EVENT_IVS_CITY_MOTORPARKING, warning.getPointer(), null, 0, 5 * 1024 * 1024);
        assertTrue(warningRaw.isPreAlarm());
        assertNull(DahuaEventConverter.fromNetSdk(warningRaw, session(), new CameraGatewayProperties.Dahua()));

        DahuaNetSdkLib.DEV_EVENT_CITY_MOTORPARKING_INFO confirmed = new DahuaNetSdkLib.DEV_EVENT_CITY_MOTORPARKING_INFO();
        confirmed.nChannelID = 0;
        confirmed.nAction = 1;
        confirmed.nEventID = 502;
        confirmed.emPreAlarm = 0; // EM_PREALARM_VIOLATION_EVENT
        confirmed.UTC.dwYear = 2026;
        confirmed.UTC.dwMonth = 12;
        confirmed.UTC.dwDay = 8;
        confirmed.UTC.dwHour = 15;
        confirmed.UTC.dwMinute = 0;
        confirmed.UTC.dwSecond = 1;
        confirmed.write();

        DahuaRawAlarm confirmedRaw = DahuaRawAlarm.copyFromNetSdk(
                DahuaNetSdkLib.EVENT_IVS_CITY_MOTORPARKING, confirmed.getPointer(), null, 0, 5 * 1024 * 1024);
        assertFalse(confirmedRaw.isPreAlarm());
        AiEvent event = DahuaEventConverter.fromNetSdk(confirmedRaw, session(), new CameraGatewayProperties.Dahua());
        assertNotNull(event);
        assertEquals(StandardEventType.ILLEGAL_PARKING, event.getEventType());
    }

    @Test
    void bannerDetectionExtractsSceneSliceAtIndex1FromNetImageInfoEx3Array() {
        DahuaNetSdkLib.NET_IMAGE_INFO_EX3[] imgs =
                (DahuaNetSdkLib.NET_IMAGE_INFO_EX3[]) new DahuaNetSdkLib.NET_IMAGE_INFO_EX3().toArray(2);
        imgs[0].emType = 1; // 非全景小图
        imgs[0].nOffset = 0;
        imgs[0].nLength = 3;
        imgs[1].emType = 7; // SCENE 全景图
        imgs[1].nOffset = 3;
        imgs[1].nLength = 5;
        imgs[0].write();
        imgs[1].write();

        DahuaNetSdkLib.DEV_EVENT_BANNER_DETECTION_INFO banner = new DahuaNetSdkLib.DEV_EVENT_BANNER_DETECTION_INFO();
        banner.nChannelID = 0;
        banner.nAction = 1;
        banner.nEventID = 601;
        banner.bSceneImage = 0;
        banner.pstuImageInfo = imgs[0].getPointer();
        banner.nImageInfoNum = 2;
        banner.write();

        byte[] buf = new byte[]{0x01, 0x02, 0x03, (byte) 0xFF, (byte) 0xD8, 0x77, (byte) 0xFF, (byte) 0xD9};
        Memory picMem = new Memory(buf.length);
        picMem.write(0, buf, 0, buf.length);

        DahuaRawAlarm raw = DahuaRawAlarm.copyFromNetSdk(
                DahuaNetSdkLib.EVENT_IVS_BANNER_DETECTION, banner.getPointer(), picMem, buf.length, 5 * 1024 * 1024);
        assertArrayEquals(new byte[]{(byte) 0xFF, (byte) 0xD8, 0x77, (byte) 0xFF, (byte) 0xD9}, raw.getPictureBytes());
    }

    @Test
    void normalizesNetSdkConfidence1OutOf255AndPreservesJsonFloatConfidence() throws Exception {
        DahuaNetSdkLib.DEV_EVENT_DUSTBIN_OVER_FLOW_INFO info = new DahuaNetSdkLib.DEV_EVENT_DUSTBIN_OVER_FLOW_INFO();
        info.nChannelID = 0;
        info.nAction = 1;
        info.nEventID = 801;
        info.nObjectNum = 1;
        info.stuObjects[0].nConfidence = 1; // 1 / 255，不能被误判为 1.0
        info.stuObjects[0].BoundingBox.left = new NativeLong(100);
        info.stuObjects[0].BoundingBox.top = new NativeLong(100);
        info.stuObjects[0].BoundingBox.right = new NativeLong(2000);
        info.stuObjects[0].BoundingBox.bottom = new NativeLong(2000);
        info.write();

        DahuaRawAlarm raw = DahuaRawAlarm.copyFromNetSdk(
                DahuaNetSdkLib.EVENT_IVS_DUSTBIN_OVER_FLOW, info.getPointer(), null, 0, 5 * 1024 * 1024);
        AiEvent netSdkEvent = DahuaEventConverter.fromNetSdk(raw, session(), new CameraGatewayProperties.Dahua());
        assertNotNull(netSdkEvent);
        assertEquals(1.0 / 255.0, netSdkEvent.getTargets().get(0).getScore(), 1e-6);

        CameraGatewayProperties.Dahua cfg = new CameraGatewayProperties.Dahua();
        JsonNode json85 = mapper.readTree("""
                {
                  "SerialNo": "DH1",
                  "Code": "CrossRegionDetection",
                  "Action": "Start",
                  "UTC": "2026-12-08T15:00:00+08:00",
                  "Data": {"Objects": [{"ObjectID": 1, "Confidence": 0.85, "BoundingBox": [100, 100, 1000, 1000]}]}
                }
                """);
        AiEvent ev85 = DahuaEventConverter.fromHttpJson(json85, "DH1", null, null, cfg);
        assertEquals(0.85, ev85.getTargets().get(0).getScore(), 1e-6);

        JsonNode json40 = mapper.readTree("""
                {
                  "SerialNo": "DH1",
                  "Code": "CrossRegionDetection",
                  "Action": "Start",
                  "UTC": "2026-12-08T15:00:00+08:00",
                  "Data": {"Objects": [{"ObjectID": 2, "Confidence": 0.4, "BoundingBox": [100, 100, 1000, 1000]}]}
                }
                """);
        AiEvent ev40 = DahuaEventConverter.fromHttpJson(json40, "DH1", null, null, cfg);
        assertEquals(0.4, ev40.getTargets().get(0).getScore(), 1e-6);
    }

    @Test
    void separatesSameSecondDistinctEventsWhilePreservingRetryIdempotency() throws Exception {
        CameraGatewayProperties.Dahua cfg = new CameraGatewayProperties.Dahua();

        DahuaRawAlarm net1 = new DahuaRawAlarm();
        net1.setDwAlarmType(DahuaNetSdkLib.EVENT_IVS_DUSTBIN_OVER_FLOW);
        net1.setEventId(1001);
        net1.setEventTime("2026-12-08T15:00:00+08:00");

        DahuaRawAlarm net2 = new DahuaRawAlarm();
        net2.setDwAlarmType(DahuaNetSdkLib.EVENT_IVS_DUSTBIN_OVER_FLOW);
        net2.setEventId(1002);
        net2.setEventTime("2026-12-08T15:00:00+08:00");

        AiEvent e1 = DahuaEventConverter.fromNetSdk(net1, session(), cfg);
        AiEvent e1Retry = DahuaEventConverter.fromNetSdk(net1, session(), cfg);
        AiEvent e2 = DahuaEventConverter.fromNetSdk(net2, session(), cfg);
        assertEquals(e1.getEventId(), e1Retry.getEventId());
        assertNotEquals(e1.getEventId(), e2.getEventId());

        JsonNode http1 = mapper.readTree("""
                {
                  "SerialNo": "DH1",
                  "Code": "CrossRegionDetection",
                  "Action": "Start",
                  "UTC": "2026-12-08T15:00:00+08:00",
                  "Data": {"Objects": [{"ObjectID": 1, "BoundingBox": [100, 100, 1000, 1000]}]}
                }
                """);
        JsonNode http2 = mapper.readTree("""
                {
                  "SerialNo": "DH1",
                  "Code": "CrossRegionDetection",
                  "Action": "Start",
                  "UTC": "2026-12-08T15:00:00+08:00",
                  "Data": {"Objects": [{"ObjectID": 2, "BoundingBox": [100, 100, 1000, 1000]}]}
                }
                """);
        AiEvent h1 = DahuaEventConverter.fromHttpJson(http1, "DH1", null, null, cfg);
        AiEvent h1Retry = DahuaEventConverter.fromHttpJson(http1, "DH1", null, null, cfg);
        AiEvent h2 = DahuaEventConverter.fromHttpJson(http2, "DH1", null, null, cfg);
        assertEquals(h1.getEventId(), h1Retry.getEventId());
        assertNotEquals(h1.getEventId(), h2.getEventId());
    }
}
