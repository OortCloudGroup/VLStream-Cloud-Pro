package com.ruoyi.vlstream.test.vlstream.service;

import cn.hutool.json.JSONObject;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.iot.mqtt.VlsMqttV2CompatBridge;
import com.ruoyi.vlstream.pro.iot.observation.CameraReportHandler;
import com.ruoyi.vlstream.pro.iot.observation.ObservationBindings;
import com.ruoyi.vlstream.pro.iot.observation.ObservationService;
import com.ruoyi.vlstream.test.vlstream.cloudai.CloudAiSources;
import com.ruoyi.vlstream.test.vlstream.compute.ComputeCredentialCipher;
import com.ruoyi.vlstream.test.vlstream.config.VlsDeviceMediaProperties;
import com.ruoyi.vlstream.test.vlstream.config.VlsMqttProperties;
import com.ruoyi.vlstream.test.vlstream.pojo.dto.DeviceMediaUploadRequest;
import com.ruoyi.vlstream.test.vlstream.recording.RecordingDeviceAccess;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class ObservationMediaPolicyTest {
    private final VlsMqttProperties mqtt = new VlsMqttProperties();
    private final ObservationBindings bindings = new ObservationBindings(mqtt);

    @BeforeEach void configure() {
        mqtt.setBusTls(true);
        ObservationBindings.Camera camera = new ObservationBindings.Camera();
        camera.setTenantId("tenant");
        camera.setDeviceId("cam");
        camera.setWvpRowId("71001");
        bindings.setCameras(Collections.singletonList(camera));
    }

    @Test void recordingIsBlockedBeforeMakingAnyWvpCallAndOtherProtocolsRemainUsable() throws Exception {
        AuthorizedVideoCatalog catalog = mock(AuthorizedVideoCatalog.class);
        RecordingDeviceAccess access = new RecordingDeviceAccess(catalog);
        ReflectionTestUtils.setField(access, "observations", bindings);
        assertThrows(ServiceException.class, () -> access.require("VLSTREAM", "71001"));
        verifyNoInteractions(catalog);
        when(catalog.page(1)).thenReturn(new ObjectMapper().readTree("{\"total\":1,\"rows\":[{\"sources\":["
            + "{\"protocol\":\"ONVIF\",\"rowId\":\"71001\"},{\"protocol\":\"VLSTREAM\",\"rowId\":\"71003\"}]}]}"));
        access.require("ONVIF", "71001");
        access.require("VLSTREAM", "71003");
    }

    @Test void authorizedDirectoryKeepsStatusAndPaginationButRemovesMediaEvenOnMixedRows() throws Exception {
        AuthorizedVideoCatalog catalog = new AuthorizedVideoCatalog(null);
        ReflectionTestUtils.setField(catalog, "observations", bindings);
        com.fasterxml.jackson.databind.JsonNode data = catalog.applyMediaPolicy(new ObjectMapper().readTree(
            "{\"total\":4,\"rows\":[{\"deviceId\":\"cam\",\"status\":\"ONLINE\",\"sources\":[{}]},"
            + "{\"sources\":[{\"protocol\":\"VLSTREAM\",\"rowId\":\"71001\"},{\"protocol\":\"RTSP\"}]},"
            + "{\"sources\":[{\"protocol\":\"ONVIF\",\"rowId\":\"71001\"}]},"
            + "{\"sources\":[{\"protocol\":\"VLSTREAM\",\"deviceId\":\"cam\",\"rowId\":\"changed\"}]}]}"));
        assertEquals(4, data.get("total").asInt());
        assertEquals(4, data.get("rows").size());
        assertEquals("ONLINE", data.at("/rows/0/status").asText());
        for (int index : new int[]{0, 1, 3}) {
            assertTrue(data.at("/rows/" + index + "/dataOnly").asBoolean());
            assertEquals(0, data.at("/rows/" + index + "/sources").size());
        }
        assertEquals(1, data.at("/rows/2/sources").size());
    }

    @Test void restrictedGrantNeverResolvesAStreamOrDecryptsCredentials() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        ComputeCredentialCipher cipher = mock(ComputeCredentialCipher.class);
        CloudAiSources ai = new CloudAiSources(null, cipher, db, new ObjectMapper());
        ReflectionTestUtils.setField(ai, "observations", bindings);
        when(db.queryForList(anyString(), eq(String.class), eq("id"), eq("tenant"), eq("actor")))
            .thenReturn(Collections.singletonList("unused"));
        when(db.queryForObject(anyString(), eq(String.class), eq("id"), eq("tenant"), eq("actor")))
            .thenReturn("{\"protocol\":\"VLSTREAM\",\"deviceRowId\":71001}");
        assertThrows(ServiceException.class, () -> ai.resolve("id", "tenant", "actor", "run"));
        verifyNoInteractions(cipher);
    }

    @Test void mediaUploadAndReviewAreBlockedEvenWhenTheOldUploadApiIsEnabled() {
        DeviceMediaUploadService service = new DeviceMediaUploadService();
        VlsDeviceMediaProperties properties = new VlsDeviceMediaProperties();
        properties.setAllowUnauthenticated(true);
        ReflectionTestUtils.setField(service, "observations", bindings);
        ReflectionTestUtils.setField(service, "properties", properties);
        DeviceMediaUploadRequest request = new DeviceMediaUploadRequest();
        request.setDeviceId("cam");
        request.setContentType("image/jpeg");
        request.setFileSize(1024L);
        request.setSha256(String.join("", Collections.nCopies(64, "1")));
        assertEquals(403, assertThrows(ServiceException.class, () -> service.issueUploadUrl(request)).getCode().intValue());
        assertEquals(403, assertThrows(ServiceException.class, () ->
            service.readBoundImage("id", "tenant", "cam", "event", 1024)).getCode().intValue());
        assertEquals(403, assertThrows(ServiceException.class, () ->
            service.readBoundVideo("id", "tenant", "cam", "event")).getCode().intValue());
    }

    @Test void restrictedEventsAreDroppedWithoutBlockingOrdinaryDevices() {
        VlsMqttMessageHandler handler = mock(VlsMqttMessageHandler.class);
        when(handler.supports(anyString(), anyString())).thenReturn(true);
        VlsMqttInboundDispatcher dispatcher = new VlsMqttInboundDispatcher(Collections.singletonList(handler));
        ReflectionTestUtils.setField(dispatcher, "observations", bindings);
        for (String sub : new String[]{"faceEvent", "struct", "snapshot"}) {
            dispatcher.dispatch(VlsMqttProtocol.deviceBusTopic("cam"), message("cam", sub));
            dispatcher.dispatch(VlsMqttProtocol.deviceBusTopic("other"), message("other", sub));
        }
        verify(handler, times(3)).handle(any(JSONObject.class), anyString());
        verify(handler, never()).handle(any(), contains("\"deviceId\":\"cam\""));
    }

    @Test void onlySmartRepliesUseTheControlLaneAndAllStillPassThroughTheDispatcher() {
        String topic = VlsMqttProtocol.deviceBusTopic("cam");
        String reply = message("cam", "smartRule");
        assertTrue(VlsMqttBusService.isSmartReply(topic, reply));
        assertFalse(VlsMqttBusService.isSmartReply(topic, reply.replace("dev2platform", "platform2dev")));
        assertFalse(VlsMqttBusService.isSmartReply(topic, message("cam", "audioClassReport")));
        assertFalse(VlsMqttBusService.isSmartReply(topic, "smartRule"));
        assertFalse(VlsMqttBusService.isSmartReply("vlstream/v3.0/dev/cam/up", reply));
    }

    @Test void newReportsNeverFallThroughToCompatEvenWhenInvalid() {
        ObservationService service = mock(ObservationService.class);
        VlsMqttV2CompatBridge compat = mock(VlsMqttV2CompatBridge.class);
        VlsMqttInboundDispatcher dispatcher = new VlsMqttInboundDispatcher(
            Collections.singletonList(new CameraReportHandler(bindings, service)));
        ReflectionTestUtils.setField(dispatcher, "v2CompatBridge", compat);
        dispatcher.dispatch(VlsMqttProtocol.deviceBusTopic("cam"), message("cam", "audioClassReport"));
        dispatcher.dispatch(VlsMqttProtocol.deviceBusTopic("other"), message("cam", "audioClassReport"));
        verifyNoInteractions(service, compat);
    }

    private static String message(String deviceId, String sub) {
        return new JSONObject().set("protocolVersion", "2.2").set("deviceId", deviceId).set("msgDir", "dev2platform")
            .set("mainBizType", "aiBiz").set("subBizType", sub).set("payload", new JSONObject()).toString();
    }
}
