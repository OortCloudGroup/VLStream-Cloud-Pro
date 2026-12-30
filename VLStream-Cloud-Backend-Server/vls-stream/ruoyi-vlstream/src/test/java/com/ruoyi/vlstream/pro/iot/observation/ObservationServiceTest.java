package com.ruoyi.vlstream.pro.iot.observation;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.service.*;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import com.ruoyi.vlstream.test.vlstream.config.VlsMqttProperties;
import com.ruoyi.vlstream.test.vlstream.service.WvpVlStreamDeviceResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Collections;
import java.util.Date;

import static com.ruoyi.vlstream.pro.iot.observation.CameraReport.*;
import static com.ruoyi.vlstream.pro.iot.observation.CameraReportTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class ObservationServiceTest {
    private final ObservationBindings.Camera binding = new ObservationBindings.Camera();
    private final VlsMqttProperties props = new VlsMqttProperties();
    private final ObservationBindings bindings = new ObservationBindings(props);
    private final IotDevice camera = new IotDevice();
    private final IotDevice sensor = new IotDevice();
    private final ObservationRepository repo = mock(ObservationRepository.class);
    private final IotDeviceService devices = mock(IotDeviceService.class);
    private final IotShadowService shadow = mock(IotShadowService.class);
    private final IotTelemetryStore store = mock(IotTelemetryStore.class);
    private final IotRuleEngineService rules = mock(IotRuleEngineService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final ObservationService service = new ObservationService(repo, devices, new IotTslValidator(), shadow, store, rules, events);
    private final CameraReportHandler handler = new CameraReportHandler(bindings, service);
    private final ObjectNode settings = AudioSettings.defaults();
    private ObservationScope scope;

    @BeforeEach void setup() {
        binding.setDeviceId("cam");
        binding.setTenantId("tenant");
        binding.setWvpRowId("71001");
        bindings.setCameras(Collections.singletonList(binding));
        camera.setDeviceId("cam");
        camera.setId("row");
        camera.setTenantId("tenant");
        camera.setProductId("video");
        camera.setExternalAdapterRefJson("{\"wvpProtocol\":\"VLSTREAM\",\"wvpRowId\":\"71001\"}");
        sensor.setDeviceId("mic");
        sensor.setId("array");
        sensor.setParentGatewayDeviceId("cam");
        sensor.setTenantId("tenant");
        sensor.setNodeType("SUB_DEVICE");
        sensor.setProductId("audio");
        ObjectNode model = obj("{'events':[{'identifier':'sound_classification','outputParams':[]}]}");
        for (String key : new String[]{"record_id", "sound_type", "confidence", "raw_label", "model_version", "sampled_at"}) {
            ((ObjectNode) model.get("events").get(0)).withArray("outputParams").addObject().put("identifier", key)
                .put("dataType", key.equals("confidence") ? "DOUBLE" : key.equals("sampled_at") ? "TIMESTAMP" : "STRING");
        }
        scope = new ObservationScope(binding, camera, sensor, model.toString(), true);
        when(repo.resolve(binding, "mic", true)).thenReturn(scope);
        when(repo.settings(any(ObservationScope.class))).thenReturn(settings);
        TenantContextHolder.setTenantId("previous");
    }

    @AfterEach void clear() { TenantContextHolder.clear(); }

    private JSONObject handle(ObjectNode e) {
        JSONObject result = handler.handle(JSONUtil.parseObj(e.toString()), e.toString());
        assertEquals("previous", TenantContextHolder.getTenantId());
        return result == null ? null : result.getJSONObject("payload");
    }

    @Test void deploymentRequiresTlsUnambiguousIdsAndBoundRules() {
        assertThrows(IllegalStateException.class, bindings::check);
        props.setBusTls(true);
        bindings.check();
        binding.setSnapshotOnly(true);
        assertThrows(IllegalStateException.class, bindings::check);
        binding.setFlowRules(Collections.singletonList("gate"));
        bindings.check();
        assertThrows(ServiceException.class, () -> bindings.requireMedia("cam"));
        assertThrows(ServiceException.class, () -> bindings.requireMediaRow("71001"));
        assertDoesNotThrow(() -> bindings.requireMedia("other", "71001"));
        assertDoesNotThrow(() -> bindings.requireMediaRow("71002"));
    }

    @Test void unboundAndUnauthorizedEnvelopesDoNotGetBusinessReplies() {
        assertNull(handle(header().put("deviceId", "untrusted")));
        assertNull(handle(header().put("msgDir", "platform2dev")));
        when(repo.resolve(binding, "mic", true)).thenThrow(ObservationRepository.denied());
        assertNull(handle(header()));
        verifyNoInteractions(store, shadow, events, rules);
    }

    @Test void mismatchedParentAndWvpRowAreRejectedEvenWithAValidBinding() {
        IotDeviceMapper mapper = mock(IotDeviceMapper.class);
        WvpVlStreamDeviceResolver wvp = mock(WvpVlStreamDeviceResolver.class);
        ObservationRepository real = new ObservationRepository(mock(JdbcTemplate.class), mapper, devices, bindings, wvp);
        when(devices.requireOwnedDevice("cam", "tenant")).thenReturn(camera);
        when(devices.requireOwnedDevice("mic", "tenant")).thenReturn(sensor);
        IotDeviceMapper.DetailSource model = new IotDeviceMapper.DetailSource();
        model.setProductId("video");
        model.setTslJson("{}");
        when(mapper.selectPublishedDetail("tenant", "cam")).thenReturn(model);
        sensor.setParentGatewayDeviceId("different");
        assertThrows(ServiceException.class, () -> real.resolve(binding, "mic", false));
        verify(devices).requireOwnedDevice("mic", "tenant");
        assertThrows(ServiceException.class, () -> real.forUser("tenant", "mic", false));
        camera.setExternalAdapterRefJson("{\"wvpProtocol\":\"VLSTREAM\",\"wvpRowId\":\"71002\"}");
        assertThrows(ServiceException.class, () -> real.resolve(binding, null, false));
        verify(wvp, times(2)).verifyObservationOwner("cam", "tenant", "71001");
    }

    @Test void publishedTenantAndModelMustMatchAndShadowNeverCrossesTenants() {
        IotDeviceMapper mapper = mock(IotDeviceMapper.class);
        ObservationRepository real = new ObservationRepository(mock(JdbcTemplate.class), mapper, devices, bindings,
            mock(WvpVlStreamDeviceResolver.class));
        when(devices.requireOwnedDevice("cam", "tenant")).thenReturn(camera);
        assertThrows(ServiceException.class, () -> real.resolve(binding, null, false));
        IotDeviceMapper.DetailSource model = new IotDeviceMapper.DetailSource();
        model.setProductId("video");
        model.setTslJson("{}");
        when(mapper.selectPublishedDetail("tenant", "cam")).thenReturn(model);
        camera.setTenantId("other");
        assertThrows(ServiceException.class, () -> real.resolve(binding, null, false));
    }

    @Test void anUnrelatedChildOrFlowGatewayDoesNotExposeArraySettings() {
        assertTrue(ObservationBindings.hasAudioModel(JSONUtil.parseObj(scope.tsl)));
        assertTrue(ObservationBindings.hasAudioModel(JSONUtil.parseObj("{\"properties\":[{\"identifier\":\"doa_valid\"}]}")));
        assertFalse(ObservationBindings.hasAudioModel(JSONUtil.parseObj("{\"properties\":[{\"identifier\":\"temperature\"}]}")));
        when(repo.forUser("tenant", "cam", true)).thenReturn(
            new ObservationScope(binding, camera, camera, "{\"events\":[{\"identifier\":\"pedestrian_flow\"}]}", true));
        assertThrows(ServiceException.class, () -> service.saveSettings("tenant", "cam", settings));
        verify(repo, never()).save(any(), any());
    }

    @Test void failedStorageReturnsTemporaryFailureWithoutSuccessReceiptOrNotification() {
        doThrow(new IllegalStateException("failure")).when(store).writeEvent(any(), any(), any(), any(), any(), any());
        JSONObject payload = handle(header());
        assertEquals(503, payload.getInt("code").intValue());
        assertEquals(MESSAGE, payload.getStr("sourceMsgId"));
        verify(repo, never()).saveReceipt(any(), any(), any(), any());
        verifyNoInteractions(events, rules);
    }

    @Test void sameMessageReturnsOriginalReceiptAndSameRecordDoesNotRepeatNotifications() {
        JSONObject reply = new JSONObject().set("payload", new JSONObject().set("original", true));
        when(repo.receipt(eq(scope), eq(MESSAGE), any())).thenReturn(reply);
        assertTrue(handle(header()).getBool("original"));
        when(repo.duplicate(eq(scope), any(), any())).thenReturn(true);
        assertEquals(200, handle(header().put("messageId", java.util.UUID.randomUUID().toString())).getInt("code").intValue());
        verify(repo, times(1)).saveReceipt(eq(scope), any(), any(), any());
        verifyNoInteractions(events, rules, store);
    }

    @Test void conflictsAndUnknownFieldsDoNotTouchIngestion() {
        ObjectNode e = header();
        ((ObjectNode) e.get("payload")).put("clip", "none");
        assertEquals(400, handle(e).getInt("code").intValue());
        when(repo.duplicate(eq(scope), any(), any())).thenThrow(ObservationRepository.conflict());
        assertEquals(409, handle(header()).getInt("code").intValue());
        verifyNoInteractions(events, rules, store);
    }

    @Test void thresholdIncludesEqualityAndCooldownOnlySuppressesAlarms() {
        ((ObjectNode) settings.get("labels").get(2)).put("enabled", true);
        assertEquals(200, handle(header()).getInt("code").intValue());
        when(repo.cooling(eq(scope), any(), eq("music"), anyLong())).thenReturn(true);
        assertEquals(200, handle(header()).getInt("code").intValue());
        verify(rules).recordSoundAlarm(eq("tenant"), eq("audio"), eq("mic"), any(), eq("music"), eq("音乐"), eq(.5), any(Date.class));
        verify(store, times(2)).writeEvent(eq("tenant"), eq("mic"), eq("audio"), eq(CLASSIFICATION), any(), any());
        verify(events, times(2)).publishEvent(any(ObservationDelivery.Result.class));
    }

    @Test void invalidEventModelIsRejectedBeforeStorage() {
        when(repo.resolve(binding, "mic", true)).thenReturn(new ObservationScope(binding, camera, sensor,
            scope.tsl.replace("DOUBLE", "STRING"), true));
        assertEquals(400, handle(header()).getInt("code").intValue());
        verifyNoInteractions(events, rules, store);
    }
}
