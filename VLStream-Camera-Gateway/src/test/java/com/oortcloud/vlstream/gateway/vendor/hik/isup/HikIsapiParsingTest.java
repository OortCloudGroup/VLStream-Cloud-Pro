package com.oortcloud.vlstream.gateway.vendor.hik.isup;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.model.AiEvent;
import com.oortcloud.vlstream.gateway.model.StandardEventType;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class HikIsapiParsingTest {

    private static final String CAMERA = "GL7186749";

    private static class ParkingCaptureAdapter extends HikIsupAdapter {
        private final boolean moving;
        int reads;

        ParkingCaptureAdapter(boolean moving) {
            super(parkingConfig());
            this.moving = moving;
        }

        @Override
        HikIsapiPayloadParser.PtzPosition readPtzPosition(String deviceId) {
            assertEquals(CAMERA, deviceId);
            reads++;
            return new HikIsapiPayloadParser.PtzPosition(moving ? reads : 710, 51, 10);
        }

        @Override
        byte[] captureLiveFrame(String deviceId, AiEvent event) {
            assertEquals(CAMERA, deviceId);
            assertEquals(1, event.getChannel());
            return new byte[]{(byte) 0xff, (byte) 0xd8, 0, (byte) 0xff, (byte) 0xd9};
        }
    }

    private static CameraGatewayProperties parkingConfig() {
        CameraGatewayProperties config = new CameraGatewayProperties();
        config.getIsup().setTrafficEventDevices(Set.of(CAMERA));
        return config;
    }

    private static HikAlarmConverter.Draft parkingDraft(String payload) {
        HikAlarmConverter.Draft draft = HikAlarmConverter.convert(isapiAlarm(payload), Set.of());
        draft.event.setDeviceSerial(CAMERA);
        draft.applyTrafficRules(Set.of(CAMERA));
        return draft;
    }

    @Test
    void cityAndTrafficParkingCaptureFreshStationaryChannelOneOnly() {
        String context = "\"channelID\":1,\"dateTime\":\"" + OffsetDateTime.now() + "\",";
        for (String type : java.util.List.of(
                "\"eventType\":\"cityManagement\",\"Result\":[{\"subEventType\":\"illegalParkingofNon-MotorVehicle\"}]",
                "\"eventType\":\"TFS\",\"TFS\":{\"illegalTrafficEvent\":\"illegalParking\"}")) {
            String json = "{" + context + type + "}";
            HikAlarmConverter.Draft draft = parkingDraft(json);
            ParkingCaptureAdapter adapter = new ParkingCaptureAdapter(false);
            adapter.attachPicture(draft, isapiAlarm(json), CAMERA);
            assertNotNull(draft.event.getImageBase64());
            assertEquals("LIVE_STREAM", draft.event.getAttributes().get("imageSource"));
            assertEquals(2, adapter.reads);
            draft = parkingDraft(json);
            new ParkingCaptureAdapter(true).attachPicture(draft, isapiAlarm(json), CAMERA);
            assertNull(draft.event.getImageBase64());
            assertFalse(draft.event.getAttributes().containsKey("imageSource"));
        }
    }

    @Test
    void delayedOrUnidentifiedParkingNeverBorrowsCurrentPictureButAcceptsAttachedImage() {
        for (String context : java.util.List.of(
                "\"channelID\":1,\"dateTime\":\"" + OffsetDateTime.now().minusMinutes(1) + "\"",
                "\"channelID\":2,\"dateTime\":\"" + OffsetDateTime.now() + "\"",
                "\"dateTime\":\"" + OffsetDateTime.now() + "\"",
                "\"channelID\":1,\"dateTime\":\"bad-clock\"",
                "\"channelID\":1,\"dateTime\":\"" + OffsetDateTime.now() + "\",\"isDataRetransmission\":true")) {
            String json = "{\"eventType\":\"TFS_illegalParking\"," + context + "}";
            HikAlarmConverter.Draft draft = parkingDraft(json);
            HikRawAlarm raw = isapiAlarm(json);
            ParkingCaptureAdapter adapter = new ParkingCaptureAdapter(false);
            adapter.attachPicture(draft, raw, CAMERA);
            assertNull(draft.event.getImageBase64());
            HikRawAlarm.Picture original = new HikRawAlarm.Picture();
            original.fileName = "background.jpg";
            original.data = new byte[]{1, 2};
            raw.pictures.add(original);
            adapter.attachPicture(draft, raw, CAMERA);
            assertEquals("AQI=", draft.event.getImageBase64());
            assertEquals(0, adapter.reads);
        }
    }

    @Test
    void trafficParkingResolvesOnlyForSelectedDeviceAfterSessionResolution() {
        for (String packet : java.util.List.of(
                "<EventNotificationAlert><eventType>TFS</eventType><TFS><illegalTrafficEvent>illegalParking</illegalTrafficEvent></TFS></EventNotificationAlert>",
                "{\"eventType\":\"AID\",\"AID\":{\"illegalTrafficEvent\":\"illegalParking\"}}",
                "{\"eventType\":\"TFS_illegalParking\"}")) {
            HikRawAlarm raw = new HikRawAlarm();
            raw.alarmType = 13;
            raw.isapiData = packet.getBytes(StandardCharsets.UTF_8);
            HikAlarmConverter.Draft draft = HikAlarmConverter.convert(raw, Set.of());
            draft.event.setDeviceCode("other");
            draft.applyTrafficRules(Set.of("GL7186749"));
            assertEquals(StandardEventType.OTHER, draft.event.getEventType());
            draft.event.setDeviceSerial("GL7186749");
            draft.applyTrafficRules(Set.of("GL7186749"));
            assertEquals(StandardEventType.ILLEGAL_PARKING, draft.event.getEventType());
        }
    }

    private static final String XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <EventNotificationAlert version="2.0" xmlns="http://www.isapi.org/ver20/XMLSchema">
              <ipAddress>192.168.1.64</ipAddress>
              <macAddress>44:19:b6:00:00:01</macAddress>
              <channelID>1</channelID>
              <dateTime>2026-11-24T19:08:31+08:00</dateTime>
              <activePostCount>1</activePostCount>
              <eventType>fielddetection</eventType>
              <eventState>active</eventState>
              <eventDescription>fielddetection alarm</eventDescription>
              <DetectionRegionList><DetectionRegionEntry><regionID>1</regionID></DetectionRegionEntry></DetectionRegionList>
              <bkgUrl>http://1.2.3.4:6011/pic?=d1e5i0f8e*abc</bkgUrl>
            </EventNotificationAlert>
            """;

    private static final String JSON = """
            {"ipAddress":"192.168.1.64","channelID":2,"dateTime":"2026-11-24T11:08:31Z","activePostCount":1,
             "eventType":"smokeDetection","eventState":"active","eventDescription":"smoke detection","deviceID":"GL7186749",
             "SmokeDetection":{"targetList":[{"confidence":93,"targetType":"smoke","picUrl":"/pic?=abc"}]}}
            """;

    @Test
    void parseXml_fieldDetection() {
        HikIsapiPayloadParser.IsapiEvent e = HikIsapiPayloadParser.parse(XML);
        assertNotNull(e);
        assertEquals("fielddetection", e.getEventType());
        assertEquals("active", e.getEventState());
        assertEquals(1, e.getChannelId());
        assertEquals("192.168.1.64", e.getIpAddress());
        assertEquals(1, e.getPictureUrls().size());
        assertTrue(e.getPictureUrls().get(0).contains(":6011/pic"));
        assertEquals(StandardEventType.REGION_INTRUSION, HikIsapiEventMapper.map(e.getEventType(), e.getTargetType()));
    }

    @Test
    void parseJson_smokeWithConfidenceAndRelativePic() {
        HikIsapiPayloadParser.IsapiEvent e = HikIsapiPayloadParser.parse(JSON);
        assertNotNull(e);
        assertEquals("smokeDetection", e.getEventType());
        assertEquals("GL7186749", e.getDeviceId());
        assertEquals(2, e.getChannelId());
        assertEquals(93d, e.getConfidence());
        assertEquals("/pic?=abc", e.getPictureUrls().get(0));
        assertEquals(StandardEventType.SMOKE, HikIsapiEventMapper.map(e.getEventType(), null));
    }

    @Test
    void convertIsapi_buildsUnifiedEvent_andSkipsInactiveAndIgnored() {
        HikRawAlarm raw = new HikRawAlarm();
        raw.alarmType = 13;
        raw.isapiData = JSON.getBytes(StandardCharsets.UTF_8);
        HikAlarmConverter.Draft d = HikAlarmConverter.convert(raw, Set.of("vmd"));
        assertNotNull(d);
        AiEvent e = d.event;
        assertEquals(StandardEventType.SMOKE, e.getEventType());
        assertEquals("HIKVISION", e.getVendor());
        assertEquals("ISUP", e.getAccessProtocol());
        assertEquals("AI_EVENT", e.getSourceType());
        assertEquals(0.93, e.getTargets().get(0).getScore(), 1e-6);
        // UTC 时间保留时区
        assertTrue(e.getEventTime().startsWith("2026-11-24T11:08:31"));
        assertEquals("GL7186749", d.payloadDeviceId);

        HikRawAlarm inactive = new HikRawAlarm();
        inactive.alarmType = 13;
        inactive.isapiData = XML.replace("<eventState>active", "<eventState>inactive").getBytes(StandardCharsets.UTF_8);
        assertNull(HikAlarmConverter.convert(inactive, Set.of()));

        HikRawAlarm vmd = new HikRawAlarm();
        vmd.alarmType = 13;
        vmd.isapiData = XML.replace("fielddetection</eventType>", "VMD</eventType>").getBytes(StandardCharsets.UTF_8);
        assertNull(HikAlarmConverter.convert(vmd, Set.of("vmd")));
    }

    @Test
    void parseJson_cityManagementUsesSubEventType() {
        String json = "{\"ipAddress\":\"10.0.0.8\",\"channelID\":1,\"dateTime\":\"2026-11-24T17:10:00+08:00\","
                + "\"activePostCount\":1,\"eventType\":\"cityManagement\",\"eventState\":\"active\","
                + "\"CityManagement\":{\"subEventType\":\"exposeGarbage\",\"confidence\":88}}";
        HikIsapiPayloadParser.IsapiEvent e = HikIsapiPayloadParser.parse(json);
        assertEquals("cityManagement", e.getEventType());
        assertEquals("exposeGarbage", e.getSubEventType());
        HikRawAlarm raw = new HikRawAlarm();
        raw.alarmType = 13;
        raw.isapiData = json.getBytes(StandardCharsets.UTF_8);
        HikAlarmConverter.Draft d = HikAlarmConverter.convert(raw, Set.of("vmd"));
        assertNotNull(d);
        assertEquals(StandardEventType.GARBAGE_EXPOSED, d.event.getEventType());
        assertEquals("cityManagement/exposeGarbage", d.event.getVendorEventType());
    }

    @Test
    void cityManagementSubEvents_mapToStandardTypes() {
        assertEquals(StandardEventType.ILLEGAL_STALL, HikIsapiEventMapper.map("stallOccupyingRoad", null));
        assertEquals(StandardEventType.ILLEGAL_STALL, HikIsapiEventMapper.map("unregisteredStreetVendor", null));
        assertEquals(StandardEventType.GARBAGE_OVERFLOW, HikIsapiEventMapper.map("dustbinOverflow", null));
        assertEquals(StandardEventType.ILLEGAL_DUMPING, HikIsapiEventMapper.map("illegalHeap", null));
        assertEquals(StandardEventType.ILLEGAL_PARKING, HikIsapiEventMapper.map("illegalParkingofNon-MotorVehicle", null));
    }

    private static HikRawAlarm isapiAlarm(String json) {
        HikRawAlarm raw = new HikRawAlarm();
        raw.alarmType = 13;
        raw.isapiData = json.getBytes(StandardCharsets.UTF_8);
        return raw;
    }

    @Test
    void ptzGisInfo_isIgnoredByDefault() {
        String json = "{\"channelID\":1,\"dateTime\":\"2026-11-24T15:43:08+08:00\",\"activePostCount\":1,"
                + "\"eventType\":\"GISInfo\",\"eventState\":\"active\",\"GISInfo\":{\"azimuth\":226.96}}";
        assertNull(HikAlarmConverter.convert(isapiAlarm(json), new CameraGatewayProperties().getIsup().getIgnoreVendorEventTypes()));
    }

    @Test
    void motionDetection_onlyHumanOrVehicleTargetsAreAiEvents() {
        Set<String> ignore = new CameraGatewayProperties().getIsup().getIgnoreVendorEventTypes();
        String base = "{\"channelID\":1,\"dateTime\":\"2026-11-24T16:40:00+08:00\",\"activePostCount\":1,\"eventType\":\"VMD\",\"eventState\":\"active\"";
        HikAlarmConverter.Draft human = HikAlarmConverter.convert(isapiAlarm(base + ",\"targetType\":\"human\"}"), ignore);
        HikAlarmConverter.Draft vehicle = HikAlarmConverter.convert(isapiAlarm(base + ",\"targetType\":\"vehicle\"}"), ignore);
        assertNotNull(human);
        assertNotNull(vehicle);
        assertEquals(StandardEventType.PERSON_DETECT, human.event.getEventType());
        assertEquals(StandardEventType.VEHICLE_DETECT, vehicle.event.getEventType());
        assertNull(HikAlarmConverter.convert(isapiAlarm(base + "}"), ignore));
    }

    @Test
    void cityManagement_allConfiguredSubEventsMapToAiTypes() {
        assertEquals(StandardEventType.ILLEGAL_STALL, HikIsapiEventMapper.map("stallOutsideShop", null));
        assertEquals(StandardEventType.GARBAGE_EXPOSED, HikIsapiEventMapper.map("packGarbage", null));
        assertEquals(StandardEventType.GARBAGE_EXPOSED, HikIsapiEventMapper.map("exposeGarbage", null));
        assertEquals(StandardEventType.HANG_CLOTHES, HikIsapiEventMapper.map("hangClothingAlongStreet", null));
        assertEquals(StandardEventType.ROAD_WATERLOGGING, HikIsapiEventMapper.map("stagnantRoad", null));
        assertEquals(StandardEventType.ILLEGAL_ADVERTISEMENT, HikIsapiEventMapper.map("illegalOutdoorAdvertisement", null));
    }

    @Test
    void unknownVendorType_mapsToOther() {
        assertEquals(StandardEventType.OTHER, HikIsapiEventMapper.map("someNewAlgorithm", null));
        assertEquals(StandardEventType.VEHICLE_DETECT, HikIsapiEventMapper.map("mixedTargetDetection", "vehicle"));
        assertEquals(StandardEventType.PERSON_DETECT, HikIsapiEventMapper.map("mixedTargetDetection", "human"));
        assertNull(HikIsapiEventMapper.mapBasicAlarm(8));
        assertEquals(StandardEventType.DEVICE_FAULT, HikIsapiEventMapper.mapBasicAlarm(5));
        assertEquals(StandardEventType.REGION_INTRUSION, HikIsapiEventMapper.mapBasicAlarm(104));
    }

    @Test
    void normalizeTime_and_offset() {
        assertEquals("2026-11-24T19:08:31+08:00", HikAlarmConverter.normalizeTime("2026-11-24 19:08:31", null));
        assertEquals("2026-11-24T19:08:31+08:00", HikAlarmConverter.normalizeTime("2026-11-24T19:08:31+08:00", null));
        assertNull(HikAlarmConverter.offset((byte) 0xff, (byte) 0xff));
        assertEquals("+08:00", HikAlarmConverter.offset((byte) 8, (byte) 0).toString());
    }

    @Test
    void eventId_isDeterministic() {
        AiEvent a = new AiEvent();
        a.setDeviceCode("D1");
        a.setChannel(1);
        a.setVendorEventType("fielddetection");
        a.setEventTime("2026-11-24T19:08:31+08:00");
        AiEvent b = new AiEvent();
        b.setDeviceCode("D1");
        b.setChannel(1);
        b.setVendorEventType("fielddetection");
        b.setEventTime("2026-11-24T19:08:31+08:00");
        assertEquals(HikAlarmConverter.eventId(a), HikAlarmConverter.eventId(b));
        b.setChannel(2);
        assertNotEquals(HikAlarmConverter.eventId(a), HikAlarmConverter.eventId(b));
    }

    @Test
    void cityManagementFallsBackToLiveStreamWhenSnapshotFails() {
        String now = OffsetDateTime.now().toString();
        String json = "{\"channelID\":1,\"dateTime\":\"" + now + "\",\"isDataRetransmission\":false,"
                + "\"eventType\":\"cityManagement\",\"eventState\":\"active\","
                + "\"Result\":[{\"subEventType\":\"stallOccupyingRoad\",\"confidence\":86}]}";
        HikRawAlarm raw = isapiAlarm(json);
        HikAlarmConverter.Draft draft = HikAlarmConverter.convert(raw, Set.of());
        byte[] jpeg = new byte[]{(byte) 0xff, (byte) 0xd8, 1, (byte) 0xff, (byte) 0xd9};

        HikIsupAdapter liveFallback = new HikIsupAdapter(new CameraGatewayProperties()) {
            int snapshotCalls;
            int liveCalls;

            @Override
            byte[] captureSnapshot(String deviceId) {
                snapshotCalls++;
                return null;
            }

            @Override
            byte[] captureLiveFrame(String deviceId, AiEvent event) {
                liveCalls++;
                assertEquals("GU2431059", deviceId);
                assertEquals(StandardEventType.ILLEGAL_STALL, event.getEventType());
                return jpeg;
            }
        };
        liveFallback.attachPicture(draft, raw, "GU2431059");
        assertNotNull(draft.event.getImageBase64());
        assertEquals("LIVE_STREAM", draft.event.getAttributes().get("imageSource"));

        // Prefer DEVICE_SNAPSHOT when native snapshot succeeds (does not call live stream)
        HikAlarmConverter.Draft draftSnap = HikAlarmConverter.convert(raw, Set.of());
        HikIsupAdapter nativeSnap = new HikIsupAdapter(new CameraGatewayProperties()) {
            @Override
            byte[] captureSnapshot(String deviceId) {
                return jpeg;
            }

            @Override
            byte[] captureLiveFrame(String deviceId, AiEvent event) {
                fail("should not fall back to live stream when captureSnapshot succeeds");
                return null;
            }
        };
        nativeSnap.attachPicture(draftSnap, raw, "GU2431059");
        assertNotNull(draftSnap.event.getImageBase64());
        assertEquals("DEVICE_SNAPSHOT", draftSnap.event.getAttributes().get("imageSource"));

        // Retransmitted cityManagement alarm must not borrow current live stream frame
        String retransJson = json.replace("\"isDataRetransmission\":false", "\"isDataRetransmission\":true");
        HikRawAlarm retransRaw = isapiAlarm(retransJson);
        HikAlarmConverter.Draft retransDraft = HikAlarmConverter.convert(retransRaw, Set.of());
        HikIsupAdapter retransAdapter = new HikIsupAdapter(new CameraGatewayProperties()) {
            @Override
            byte[] captureSnapshot(String deviceId) {
                return null;
            }

            @Override
            byte[] captureLiveFrame(String deviceId, AiEvent event) {
                fail("retransmitted event must not borrow live stream");
                return null;
            }
        };
        retransAdapter.attachPicture(retransDraft, retransRaw, "GU2431059");
        assertNull(retransDraft.event.getImageBase64());
    }

    @Test
    void toLocalUrl_rewritesSsAddressToLocalhost() {
        CameraGatewayProperties p = new CameraGatewayProperties();
        p.getIsup().setPublicHost("frp.example.com");
        p.getIsup().setPublicPicPort(36011);
        p.getIsup().setPicPort(6011);
        HikIsupAdapter adapter = new HikIsupAdapter(p);
        assertEquals("http://127.0.0.1:6011/pic?=abc", adapter.toLocalUrl("/pic?=abc"));
        assertEquals("http://127.0.0.1:6011/pic?=abc", adapter.toLocalUrl("http://frp.example.com:36011/pic?=abc"));
        assertEquals("http://other.host/a.jpg", adapter.toLocalUrl("http://other.host/a.jpg"));
        assertNull(adapter.toLocalUrl(""));
    }
}
