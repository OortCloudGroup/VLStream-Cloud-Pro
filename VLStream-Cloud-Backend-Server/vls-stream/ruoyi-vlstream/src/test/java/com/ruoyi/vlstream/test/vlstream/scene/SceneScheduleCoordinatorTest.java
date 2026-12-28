package com.ruoyi.vlstream.test.vlstream.scene;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.vlstream.test.vlstream.cloudai.CloudDeviceService;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsAlgorithmModelMapper;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.AlgorithmModel;
import com.ruoyi.vlstream.test.vlstream.service.ModelArtifactObjectStore;
import com.ruoyi.vlstream.test.vlstream.service.VlsMqttBusService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@Tag("dev")
class SceneScheduleCoordinatorTest {

    private SceneScheduleRuleMapper ruleMapper;
    private CameraScheduleStateMapper stateMapper;
    private VlsAlgorithmModelMapper modelMapper;
    private VlsMqttBusService mqttBusService;
    private SceneScheduleCoordinator coordinator;

    @BeforeEach
    void setUp() {
        ruleMapper = mock(SceneScheduleRuleMapper.class);
        stateMapper = mock(CameraScheduleStateMapper.class);
        modelMapper = mock(VlsAlgorithmModelMapper.class);
        mqttBusService = mock(VlsMqttBusService.class);
        coordinator = new SceneScheduleCoordinator(ruleMapper, stateMapper, modelMapper, new ObjectMapper());
        ReflectionTestUtils.setField(coordinator, "mqttBusService", mqttBusService);
        when(stateMapper.selectOne(any())).thenReturn(null);
    }

    @Test
    void edgeCameraPublishesSceneGovernanceSyncOverMqtt() {
        SceneScheduleRule r = new SceneScheduleRule();
        r.setId(11L);
        r.setTenantId("000000");
        r.setRuleName("白班安全帽");
        r.setDeviceProtocol("VLSTREAM");
        r.setDeviceRowId("501");
        r.setDeviceBusinessId("BOX-001");
        r.setDeviceName("大门盒子");
        r.setChannelId("1");
        r.setExecutionMode("EDGE");
        r.setAlgorithmName("安全帽识别");
        r.setEventType("NO_HELMET");
        r.setModelId(99L);
        r.setScheduleKind("DAILY");
        r.setStartTime("00:00");
        r.setEndTime("23:59");
        r.setEnabled(true);

        AlgorithmModel model = new AlgorithmModel();
        model.setId(99L);
        model.setOmModelOutputPath("models/helmet.om");
        when(modelMapper.selectById(99L)).thenReturn(model);

        CameraScheduleState state = coordinator.reconcileCameraGroup(
                "000000", "VLSTREAM:501:1", Collections.singletonList(r),
                ZonedDateTime.parse("2026-12-28T10:00:00+08:00"), true);

        assertEquals("EDGE_MQTT", state.getSyncChannel());
        assertEquals("SYNCED", state.getSyncStatus());
        ArgumentCaptor<Map> payloadCap = ArgumentCaptor.forClass(Map.class);
        verify(mqttBusService).publish(eq("vlstream/v2.2/dev/BOX-001/bus"), payloadCap.capture());
        assertEquals("sceneGovernanceSync", payloadCap.getValue().get("action"));
    }

    @Test
    void missingModelArtifactReportsModelMissing() {
        SceneScheduleRule r = new SceneScheduleRule();
        r.setId(12L);
        r.setTenantId("000000");
        r.setRuleName("缺模型规则");
        r.setDeviceProtocol("VLSTREAM");
        r.setDeviceRowId("502");
        r.setDeviceBusinessId("BOX-002");
        r.setChannelId("1");
        r.setExecutionMode("EDGE");
        r.setAlgorithmName("烟火识别");
        r.setEventType("FIRE");
        r.setModelId(88L);
        r.setScheduleKind("DAILY");
        r.setStartTime("00:00");
        r.setEndTime("23:59");
        r.setEnabled(true);

        when(modelMapper.selectById(88L)).thenReturn(new AlgorithmModel());

        CameraScheduleState state = coordinator.reconcileCameraGroup(
                "000000", "VLSTREAM:502:1", Collections.singletonList(r),
                ZonedDateTime.parse("2026-12-28T10:00:00+08:00"), true);

        assertEquals("MODEL_MISSING", state.getSyncStatus());
        verifyNoInteractions(mqttBusService);
    }

    @Test
    void cloudCameraSyncsCloudAiChannelWithoutMqtt() {
        SceneScheduleRule r = new SceneScheduleRule();
        r.setId(13L);
        r.setTenantId("000000");
        r.setRuleName("大华周界检测");
        r.setDeviceProtocol("DAHUA");
        r.setDeviceRowId("701");
        r.setChannelId("1");
        r.setExecutionMode("CLOUD");
        r.setAlgorithmName("人员入侵");
        r.setEventType("INTRUSION");
        r.setScheduleKind("DAILY");
        r.setStartTime("00:00");
        r.setEndTime("23:59");
        r.setEnabled(true);

        CameraScheduleState state = coordinator.reconcileCameraGroup(
                "000000", "DAHUA:701:1", Collections.singletonList(r),
                ZonedDateTime.parse("2026-12-28T10:00:00+08:00"), true);

        assertEquals("CLOUD_AI", state.getSyncChannel());
        assertEquals("SYNCED", state.getSyncStatus());
        verifyNoInteractions(mqttBusService);
    }

    @Test
    void deletingLastEdgeRulePublishesEmptyActiveRules() {
        SceneScheduleRule removed = new SceneScheduleRule();
        removed.setId(21L);
        removed.setTenantId("000000");
        removed.setDeviceProtocol("VLSTREAM");
        removed.setDeviceRowId("509");
        removed.setDeviceBusinessId("BOX-009");
        removed.setChannelId("1");
        removed.setExecutionMode("EDGE");
        when(ruleMapper.selectList(any())).thenReturn(Collections.emptyList());

        CameraScheduleState state = coordinator.applyCameraNow(
                "000000", "VLSTREAM:509:1", ZonedDateTime.parse("2026-12-28T10:00:00+08:00"), removed);

        assertEquals("EDGE_MQTT", state.getSyncChannel());
        assertEquals("SYNCED", state.getSyncStatus());
        ArgumentCaptor<Map> payloadCap = ArgumentCaptor.forClass(Map.class);
        verify(mqttBusService).publish(eq("vlstream/v2.2/dev/BOX-009/bus"), payloadCap.capture());
        Map data = (Map) payloadCap.getValue().get("data");
        assertTrue(((java.util.List<?>) data.get("activeRules")).isEmpty());
    }

    @Test
    void cloudScheduleTogglesBoundCloudDeviceAndCancelsActiveRun() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        CloudDeviceService cloudDeviceService = mock(CloudDeviceService.class);
        ReflectionTestUtils.setField(coordinator, "jdbcTemplate", jdbc);
        ReflectionTestUtils.setField(coordinator, "cloudDeviceService", cloudDeviceService);
        when(cloudDeviceService.executionScope()).thenReturn("dev:single");

        String camKey = "DAHUA:702:1";
        String hashedCam = ModelArtifactObjectStore.hash(camKey);
        Map<String, Object> existingBinding = new java.util.LinkedHashMap<String, Object>();
        existingBinding.put("id", "bind-1");
        existingBinding.put("group_id", "grp-1");
        existingBinding.put("enabled", 0);
        when(jdbc.queryForList(contains("vls_cloud_device_binding"), eq("000000"), eq("10"), eq("dev:single"), eq(hashedCam), eq("44")))
                .thenReturn(Collections.singletonList(existingBinding));

        SceneScheduleRule r = new SceneScheduleRule();
        r.setId(31L);
        r.setTenantId("000000");
        r.setActorId(10L);
        r.setAlgorithmId(44L);
        r.setRuleName("大华夜间入侵");
        r.setDeviceProtocol("DAHUA");
        r.setDeviceRowId("702");
        r.setChannelId("1");
        r.setExecutionMode("CLOUD");
        r.setAlgorithmName("人员入侵");
        r.setEventType("INTRUSION");
        r.setScheduleKind("DAILY");
        r.setStartTime("00:00");
        r.setEndTime("23:59");
        r.setEnabled(true);

        CameraScheduleState state = coordinator.reconcileCameraGroup(
                "000000", camKey, Collections.singletonList(r),
                ZonedDateTime.parse("2026-12-28T10:00:00+08:00"), true);

        assertEquals("SYNCED", state.getSyncStatus());
        verify(jdbc).update(contains("UPDATE vls_cloud_device_binding"), eq(1), eq("bind-1"));
        verify(jdbc).update(contains("UPDATE vls_cloud_device_group"), eq("grp-1"));
        verify(jdbc).update(contains("UPDATE vls_cloud_device_run"), eq("grp-1"));
    }
}
