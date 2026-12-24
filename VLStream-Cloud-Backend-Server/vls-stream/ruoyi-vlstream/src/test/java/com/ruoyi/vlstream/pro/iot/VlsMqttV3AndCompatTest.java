package com.ruoyi.vlstream.pro.iot;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.vlstream.pro.iot.codec.CodecExecutionResult;
import com.ruoyi.vlstream.pro.iot.codec.IotLuaSandboxEngine;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotThingModel;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceCommandLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceShadowMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotTraitTemplateMapper;
import com.ruoyi.vlstream.pro.iot.mqtt.VlsMqttV2CompatBridge;
import com.ruoyi.vlstream.pro.iot.mqtt.VlsMqttV3Dispatcher;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import com.ruoyi.vlstream.test.vlstream.service.DeviceStateMqttMessageHandler;
import com.ruoyi.vlstream.test.vlstream.service.MqttDeviceStateService;
import com.ruoyi.vlstream.test.vlstream.service.VlsMqttBusService;
import com.ruoyi.vlstream.test.vlstream.service.VlsMqttInboundDispatcher;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@Tag("dev")
class VlsMqttV3AndCompatTest {

    private IotDeviceMapper deviceMapper;
    private IotDeviceService deviceService;
    private IotProductService productService;
    private IotShadowService shadowService;
    private IotTelemetryStore telemetryStore;
    private IotCommandService commandService;
    private IotRuleEngineService ruleEngineService;
    private VlsMqttV3Dispatcher v3Dispatcher;

    @BeforeEach
    void setUp() {
        deviceMapper = mock(IotDeviceMapper.class);
        deviceService = mock(IotDeviceService.class);
        productService = mock(IotProductService.class);
        shadowService = mock(IotShadowService.class);
        telemetryStore = mock(IotTelemetryStore.class);
        commandService = mock(IotCommandService.class);
        ruleEngineService = mock(IotRuleEngineService.class);

        v3Dispatcher = new VlsMqttV3Dispatcher(
                deviceMapper, deviceService, productService, new IotTslValidator(),
                shadowService, telemetryStore, commandService, ruleEngineService);
    }

    @Test
    void handlesPropertyReportEventPostShadowSyncAndCommandAcks() {
        IotDevice sensor = new IotDevice();
        sensor.setDeviceId("th-01");
        sensor.setTenantId("tenant-A");
        sensor.setProductId("prod-th");
        sensor.setNodeType("DIRECT");
        sensor.setTenantBindingProof("sig-valid");

        when(deviceMapper.selectByDeviceIdUnscoped("th-01")).thenReturn(sensor);
        when(productService.resolveEffectiveTslJson("prod-th", "tenant-A"))
                .thenReturn("{\"properties\":[{\"identifier\":\"temperature\",\"dataType\":\"DOUBLE\",\"accessMode\":\"r\",\"specs\":{\"min\":-40,\"max\":125}}],\"events\":[],\"services\":[]}");
        when(shadowService.updateReported(eq("tenant-A"), eq("th-01"), any()))
                .thenReturn(Collections.<String, Object>singletonMap("reportedVersion", 3L));

        // 1. property.report
        String reportPayload = "{\"protocolVersion\":\"3.0\",\"messageId\":\"m1\",\"deviceId\":\"th-01\",\"tenantId\":\"tenant-A\",\"tenantBindingProof\":\"sig-valid\",\"action\":\"property.report\",\"data\":{\"temperature\":24.5}}";
        JSONObject reportReply = v3Dispatcher.dispatch("vlstream/v3.0/dev/th-01/up", reportPayload);
        assertEquals(200, reportReply.getInt("code"));
        assertEquals("property.report.ack", reportReply.getStr("action"));
        verify(telemetryStore).writeTelemetry(eq("tenant-A"), eq("th-01"), eq("prod-th"), any(), any());
        verify(ruleEngineService).evaluateTelemetry(eq("tenant-A"), eq("prod-th"), eq("th-01"), any(), eq(0));

        // 2. event.post
        String eventPayload = "{\"protocolVersion\":\"3.0\",\"messageId\":\"m2\",\"deviceId\":\"th-01\",\"tenantBindingProof\":\"sig-valid\",\"action\":\"event.post\",\"data\":{\"identifier\":\"high_temp_alert\",\"params\":{\"temperature\":45.2}}}";
        JSONObject eventReply = v3Dispatcher.dispatch("vlstream/v3.0/dev/th-01/up", eventPayload);
        assertEquals(200, eventReply.getInt("code"));
        verify(telemetryStore).writeEvent(eq("tenant-A"), eq("th-01"), eq("prod-th"), eq("high_temp_alert"), any(), any());

        // 3. shadow.sync returns desired & delta
        Map<String, Object> shadowView = new LinkedHashMap<String, Object>();
        shadowView.put("desired", Collections.singletonMap("report_interval_sec", 30));
        shadowView.put("delta", Collections.singletonMap("report_interval_sec", 30));
        shadowView.put("desiredVersion", 2L);
        shadowView.put("reportedVersion", 1L);
        when(shadowService.getShadow("tenant-A", "th-01")).thenReturn(shadowView);
        String syncPayload = "{\"protocolVersion\":\"3.0\",\"messageId\":\"m3\",\"deviceId\":\"th-01\",\"tenantBindingProof\":\"sig-valid\",\"action\":\"shadow.sync\",\"data\":{}}";
        JSONObject syncReply = v3Dispatcher.dispatch("vlstream/v3.0/dev/th-01/up", syncPayload);
        assertEquals(200, syncReply.getInt("code"));
        assertEquals(30, syncReply.getJSONObject("data").getJSONObject("delta").getInt("report_interval_sec"));

        // 4 & 5. property.set & service.invoke acks update command log
        String propAck = "{\"protocolVersion\":\"3.0\",\"messageId\":\"m4\",\"sourceMsgId\":\"cmd-1\",\"deviceId\":\"th-01\",\"tenantBindingProof\":\"sig-valid\",\"action\":\"property.set\",\"data\":{\"success\":true}}";
        assertNull(v3Dispatcher.dispatch("vlstream/v3.0/dev/th-01/up", propAck));
        verify(commandService).acknowledgeCommand(eq("tenant-A"), eq("th-01"), eq("cmd-1"), eq(true), any(), isNull());

        String svcAck = "{\"protocolVersion\":\"3.0\",\"messageId\":\"m5\",\"sourceMsgId\":\"cmd-2\",\"deviceId\":\"th-01\",\"tenantBindingProof\":\"sig-valid\",\"action\":\"service.invoke\",\"data\":{\"success\":true}}";
        assertNull(v3Dispatcher.dispatch("vlstream/v3.0/dev/th-01/up", svcAck));
        verify(commandService).acknowledgeCommand(eq("tenant-A"), eq("th-01"), eq("cmd-2"), eq(true), any(), isNull());
    }

    @Test
    void rejectsTopicSpoofingInvalidSignatureAndCrossTenantGatewayProxy() {
        IotDevice gw = new IotDevice();
        gw.setDeviceId("gw-01");
        gw.setTenantId("tenant-A");
        gw.setProductId("prod-gw");
        gw.setNodeType("GATEWAY");
        gw.setTenantBindingProof("sig-gw");

        IotDevice validChild = new IotDevice();
        validChild.setDeviceId("sw-01");
        validChild.setTenantId("tenant-A");
        validChild.setProductId("prod-sw");
        validChild.setNodeType("SUB_DEVICE");
        validChild.setParentGatewayDeviceId("gw-01");

        IotDevice alienChild = new IotDevice();
        alienChild.setDeviceId("sw-alien");
        alienChild.setTenantId("tenant-B");
        alienChild.setParentGatewayDeviceId("gw-01");

        when(deviceMapper.selectByDeviceIdUnscoped("gw-01")).thenReturn(gw);
        when(deviceMapper.selectByDeviceIdUnscoped("sw-01")).thenReturn(validChild);
        when(deviceMapper.selectByDeviceIdUnscoped("sw-alien")).thenReturn(alienChild);
        when(productService.resolveEffectiveTslJson("prod-sw", "tenant-A"))
                .thenReturn("{\"properties\":[{\"identifier\":\"power_switch\",\"dataType\":\"BOOL\",\"accessMode\":\"rw\",\"specs\":{}}],\"events\":[],\"services\":[]}");
        when(shadowService.updateReported(eq("tenant-A"), eq("sw-01"), any()))
                .thenReturn(Collections.<String, Object>singletonMap("reportedVersion", 1L));

        // Topic spoofing
        assertNull(v3Dispatcher.dispatch("vlstream/v3.0/dev/gw-other/up",
                "{\"protocolVersion\":\"3.0\",\"messageId\":\"x1\",\"deviceId\":\"gw-01\",\"action\":\"shadow.sync\"}"));

        // Bad tenantBindingProof
        JSONObject badSig = v3Dispatcher.dispatch("vlstream/v3.0/dev/gw-01/up",
                "{\"protocolVersion\":\"3.0\",\"messageId\":\"x2\",\"deviceId\":\"gw-01\",\"tenantBindingProof\":\"wrong\",\"action\":\"shadow.sync\"}");
        assertEquals(403, badSig.getInt("code"));

        // Gateway subdev status
        JSONObject statusReply = v3Dispatcher.dispatch("vlstream/v3.0/dev/gw-01/up",
                "{\"protocolVersion\":\"3.0\",\"messageId\":\"x3\",\"deviceId\":\"gw-01\",\"tenantBindingProof\":\"sig-gw\",\"action\":\"gateway.subdev.status\",\"data\":{\"subDevices\":[{\"subDeviceId\":\"sw-01\",\"onlineStatus\":\"ONLINE\"}]}}");
        assertEquals(200, statusReply.getInt("code"));
        assertEquals(1, statusReply.getJSONObject("data").getInt("updatedCount"));

        // Gateway proxy valid child
        JSONObject proxyOk = v3Dispatcher.dispatch("vlstream/v3.0/dev/gw-01/up",
                "{\"protocolVersion\":\"3.0\",\"messageId\":\"x4\",\"deviceId\":\"gw-01\",\"tenantBindingProof\":\"sig-gw\",\"action\":\"gateway.subdev.proxy\",\"data\":{\"subDeviceId\":\"sw-01\",\"action\":\"property.report\",\"payload\":{\"power_switch\":true}}}");
        assertEquals(200, proxyOk.getInt("code"));

        // Gateway proxy cross-tenant child rejected
        JSONObject proxyAlien = v3Dispatcher.dispatch("vlstream/v3.0/dev/gw-01/up",
                "{\"protocolVersion\":\"3.0\",\"messageId\":\"x5\",\"deviceId\":\"gw-01\",\"tenantBindingProof\":\"sig-gw\",\"action\":\"gateway.subdev.proxy\",\"data\":{\"subDeviceId\":\"sw-alien\",\"action\":\"property.report\",\"payload\":{\"power_switch\":true}}}");
        assertEquals(400, proxyAlien.getInt("code"));
    }

    @Test
    void v2InboundPreservesLegacyAckAndSyncsProShadowAndTelemetry() throws Exception {
        MqttDeviceStateService legacyStateService = mock(MqttDeviceStateService.class);
        JSONObject legacyAck = new JSONObject().set("messageId", "legacy-ack-1");
        when(legacyStateService.handle(any())).thenReturn(legacyAck);

        IotDevice cam = new IotDevice();
        cam.setDeviceId("CAM-LEGACY-1");
        cam.setTenantId("tenant-A");
        cam.setProductId("prod-ipc");
        when(deviceMapper.selectByDeviceIdUnscoped("CAM-LEGACY-1")).thenReturn(cam);

        VlsMqttV2CompatBridge bridge = new VlsMqttV2CompatBridge(deviceMapper, deviceService, shadowService, telemetryStore);
        VlsMqttInboundDispatcher dispatcher = new VlsMqttInboundDispatcher(
                Collections.singletonList(new DeviceStateMqttMessageHandler(legacyStateService)));
        Field bridgeField = VlsMqttInboundDispatcher.class.getDeclaredField("v2CompatBridge");
        bridgeField.setAccessible(true);
        bridgeField.set(dispatcher, bridge);

        String v2Payload = "{\"protocolVersion\":\"2.2\",\"messageId\":\"m-v2\",\"deviceId\":\"CAM-LEGACY-1\",\"sentAt\":\"2026-12-09T02:00:00Z\",\"msgDir\":\"dev2platform\",\"mainBizType\":\"device\",\"subBizType\":\"state\",\"payload\":{\"cpuUsage\":32.5},\"extend\":{}}";
        JSONObject result = dispatcher.dispatch("vlstream/v2.2/dev/CAM-LEGACY-1/bus", v2Payload);

        assertSame(legacyAck, result);
        verify(legacyStateService).handle(any());
        verify(deviceService).updateOnlineStatus(eq("tenant-A"), eq("CAM-LEGACY-1"), eq("ONLINE"), any());
        verify(shadowService).updateReported(eq("tenant-A"), eq("CAM-LEGACY-1"), any());
        verify(telemetryStore).writeTelemetry(eq("tenant-A"), eq("CAM-LEGACY-1"), eq("prod-ipc"), any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void v2BridgeSyncsFullCameraTelemetryWithoutLegacyHandlerAndHandlesOfflineSmartOtaAndAcks() {
        IotDevice cam = new IotDevice();
        cam.setDeviceId("CAM-FULL-1");
        cam.setTenantId("tenant-A");
        cam.setProductId("prod-ipc");
        when(deviceMapper.selectByDeviceIdUnscoped("CAM-FULL-1")).thenReturn(cam);

        VlsMqttV2CompatBridge bridge = new VlsMqttV2CompatBridge(deviceMapper, deviceService, shadowService, telemetryStore);
        bridge.setCommandService(commandService);
        ReflectionTestUtils.setField(bridge, "ruleEngineService", ruleEngineService);
        VlsMqttInboundDispatcher dispatcher = new VlsMqttInboundDispatcher(Collections.emptyList());
        ReflectionTestUtils.setField(dispatcher, "v2CompatBridge", bridge);

        // 1. Full §3.6 state payload with sensitive RTSP URL that MUST NOT be stored
        String statePayload = "{\"protocolVersion\":\"2.2\",\"messageId\":\"s1\",\"deviceId\":\"CAM-FULL-1\",\"sentAt\":\"2026-12-24T08:00:00Z\",\"msgDir\":\"dev2platform\",\"mainBizType\":\"device\",\"subBizType\":\"state\",\"payload\":{\"online\":true,\"heartbeatIndex\":12,\"version\":\"1.0.2.86\",\"deviceSerial\":\"SN-01\",\"ipAddr\":\"192.168.75.188\",\"mac\":\"AA:BB:CC:DD:EE:FF\",\"telemetry\":{\"cpu\":31,\"mem\":46,\"diskUsed\":58,\"diskTotalMB\":512,\"temp\":49,\"netUpMbps\":4.2,\"netDownMbps\":1.5},\"serviceStatus\":{\"rtsp\":true,\"gb28181\":false,\"aiInfer\":true},\"location\":{\"longitude\":113.123,\"latitude\":22.456},\"capabilities\":[\"video\",\"aiInfer\"],\"models\":[{\"modelId\":\"m1\",\"status\":\"running\"}],\"streams\":[{\"channelId\":\"CH-1\",\"available\":true,\"url\":\"rtsp://admin:secret@192.168.75.188/live\"},{\"channelId\":\"CH-2\",\"available\":false,\"url\":\"rtsp://admin:secret@192.168.75.188/sub\"}]}}";
        assertNull(dispatcher.dispatch("vlstream/v2.2/dev/CAM-FULL-1/bus", statePayload));

        ArgumentCaptor<Map<String, Object>> propsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(shadowService).updateReported(eq("tenant-A"), eq("CAM-FULL-1"), propsCaptor.capture());
        Map<String, Object> props = propsCaptor.getValue();
        assertEquals(true, props.get("online"));
        assertEquals("1.0.2.86", props.get("firmware_version"));
        assertEquals("SN-01", props.get("device_serial"));
        assertEquals("192.168.75.188", props.get("ip_addr"));
        assertEquals("AA:BB:CC:DD:EE:FF", props.get("mac_addr"));
        assertEquals(12, props.get("heartbeat_index"));
        assertEquals(31, props.get("cpu_usage"));
        assertEquals(46, props.get("mem_usage"));
        assertEquals(58, props.get("disk_used"));
        assertEquals(512, props.get("disk_total_mb"));
        assertEquals(49, props.get("device_temp"));
        assertEquals(true, props.get("stream_online"));
        assertEquals(1, props.get("stream_count"));
        assertEquals(false, props.get("gb28181_enabled"));
        assertEquals(true, props.get("ai_enabled"));
        assertEquals(113.123, props.get("longitude"));
        assertEquals(22.456, props.get("latitude"));
        assertFalse(props.toString().contains("secret"));
        assertFalse(props.toString().contains("rtsp://"));

        // 2. Offline will must NOT overwrite location/models
        reset(shadowService, deviceService);
        String offlinePayload = "{\"protocolVersion\":\"2.2\",\"messageId\":\"s2\",\"deviceId\":\"CAM-FULL-1\",\"msgDir\":\"dev2platform\",\"mainBizType\":\"device\",\"subBizType\":\"state\",\"payload\":{\"online\":false,\"reason\":\"mqtt_connection_lost\"}}";
        dispatcher.dispatch("vlstream/v2.2/dev/CAM-FULL-1/bus", offlinePayload);
        verify(deviceService).updateOnlineStatus(eq("tenant-A"), eq("CAM-FULL-1"), eq("OFFLINE"), any());
        verify(shadowService).updateReported(eq("tenant-A"), eq("CAM-FULL-1"), propsCaptor.capture());
        assertEquals(Collections.singletonMap("online", false), propsCaptor.getValue());

        // 3. Smart rules modelReport summary
        reset(shadowService, telemetryStore);
        String smartPayload = "{\"protocolVersion\":\"2.2\",\"messageId\":\"s3\",\"deviceId\":\"CAM-FULL-1\",\"msgDir\":\"dev2platform\",\"mainBizType\":\"aiBiz\",\"subBizType\":\"modelReport\",\"payload\":{\"contentType\":\"smartRules\",\"revision\":\"78\",\"configRevision\":75,\"models\":[{\"modelId\":\"r1\",\"runningCount\":2},{\"modelId\":\"r2\",\"runningCount\":1}]}}";
        dispatcher.dispatch("vlstream/v2.2/dev/CAM-FULL-1/bus", smartPayload);
        verify(shadowService).updateReported(eq("tenant-A"), eq("CAM-FULL-1"), propsCaptor.capture());
        assertEquals(3, propsCaptor.getValue().get("smart_rules_running"));
        assertEquals("78", propsCaptor.getValue().get("smart_rules_revision"));
        verify(telemetryStore).writeEvent(eq("tenant-A"), eq("CAM-FULL-1"), eq("prod-ipc"), eq("smart_rules_reported"), any(), any());

        // 4. OTA progress + v2.2 command ACK
        reset(shadowService, telemetryStore, commandService);
        String otaPayload = "{\"protocolVersion\":\"2.2\",\"messageId\":\"s4\",\"deviceId\":\"CAM-FULL-1\",\"msgDir\":\"dev2platform\",\"mainBizType\":\"device\",\"subBizType\":\"firmwareDeploy\",\"payload\":{\"sourceMsgId\":\"ota-1\",\"code\":200,\"errCode\":0,\"bizData\":{\"status\":\"DOWNLOADING\",\"progress\":55,\"version\":\"1.0.3\"}}}";
        dispatcher.dispatch("vlstream/v2.2/dev/CAM-FULL-1/bus", otaPayload);
        verify(commandService).acknowledgeCommand(eq("tenant-A"), eq("CAM-FULL-1"), eq("ota-1"), eq(true), any(), isNull());
        verify(shadowService).updateReported(eq("tenant-A"), eq("CAM-FULL-1"), propsCaptor.capture());
        assertEquals("DOWNLOADING", propsCaptor.getValue().get("ota_status"));
        assertEquals(55, propsCaptor.getValue().get("ota_progress"));
        verify(telemetryStore).writeEvent(eq("tenant-A"), eq("CAM-FULL-1"), eq("prod-ipc"), eq("ota_status_changed"), any(), any());

        // 5. device/ctrl reply ACK
        String ctrlAck = "{\"protocolVersion\":\"2.2\",\"messageId\":\"s5\",\"deviceId\":\"CAM-FULL-1\",\"msgDir\":\"dev2platform\",\"mainBizType\":\"device\",\"subBizType\":\"ctrl\",\"payload\":{\"sourceMsgId\":\"cmd-reboot\",\"code\":200,\"errCode\":0,\"msg\":\"ok\"}}";
        dispatcher.dispatch("vlstream/v2.2/dev/CAM-FULL-1/bus", ctrlAck);
        verify(commandService).acknowledgeCommand(eq("tenant-A"), eq("CAM-FULL-1"), eq("cmd-reboot"), eq(true), any(), isNull());
    }

    @Test
    void commandServiceRoutesCameraServicesToV2BusAndKeepsSensorsOnV3() {
        IotDeviceCommandLogMapper cmdMapper = mock(IotDeviceCommandLogMapper.class);
        VlsMqttBusService mqttBus = mock(VlsMqttBusService.class);
        IotCommandService svc = new IotCommandService(
                cmdMapper, deviceService, productService, new IotTslValidator(), shadowService);
        ReflectionTestUtils.setField(svc, "mqttBusService", mqttBus);

        IotDevice cam = new IotDevice();
        cam.setDeviceId("CAM-BUS-1");
        cam.setTenantId("tenant-A");
        cam.setProductId("prod-cam");
        cam.setOnlineStatus("ONLINE");
        IotProduct camProduct = new IotProduct();
        camProduct.setId("prod-cam");
        camProduct.setProtocolType("VLS_MQTT_V3");
        camProduct.setTraitCodesJson("[\"basic_hardware\",\"video_stream\"]");

        when(deviceService.requireOwnedDevice("CAM-BUS-1", "tenant-A")).thenReturn(cam);
        when(productService.requireOwnedProduct("prod-cam", "tenant-A")).thenReturn(camProduct);
        when(productService.resolveEffectiveTslJson("prod-cam", "tenant-A")).thenReturn(
                "{\"properties\":[],\"events\":[],\"services\":["
                        + "{\"identifier\":\"reboot\",\"callType\":\"async\",\"inputParams\":[]},"
                        + "{\"identifier\":\"snapshot\",\"callType\":\"async\",\"inputParams\":[{\"identifier\":\"snapChannel\",\"dataType\":\"INT\"}]},"
                        + "{\"identifier\":\"time_sync\",\"callType\":\"async\",\"inputParams\":[{\"identifier\":\"time\",\"dataType\":\"STRING\"}]},"
                        + "{\"identifier\":\"record_start\",\"callType\":\"async\",\"inputParams\":[]},"
                        + "{\"identifier\":\"record_stop\",\"callType\":\"async\",\"inputParams\":[]},"
                        + "{\"identifier\":\"query_models\",\"callType\":\"async\",\"inputParams\":[]}"
                        + "]}");

        svc.invokeServiceScoped("tenant-A", "CAM-BUS-1", "reboot", Collections.emptyMap(), "m-reboot");
        svc.invokeServiceScoped("tenant-A", "CAM-BUS-1", "snapshot", Collections.singletonMap("snapChannel", 2), "m-snap");
        svc.invokeServiceScoped("tenant-A", "CAM-BUS-1", "time_sync", Collections.singletonMap("time", "2026-12-24 16:00:00"), "m-time");
        svc.invokeServiceScoped("tenant-A", "CAM-BUS-1", "query_models", Collections.emptyMap(), "m-models");

        ArgumentCaptor<String> topicCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object> bodyCaptor = ArgumentCaptor.forClass(Object.class);
        verify(mqttBus, times(4)).publish(topicCaptor.capture(), bodyCaptor.capture());
        assertTrue(topicCaptor.getAllValues().stream().allMatch(t -> t.equals("vlstream/v2.2/dev/CAM-BUS-1/bus")));
        JSONObject rebootEnv = (JSONObject) bodyCaptor.getAllValues().get(0);
        assertEquals("2.2", rebootEnv.getStr("protocolVersion"));
        assertEquals("device", rebootEnv.getStr("mainBizType"));
        assertEquals("ctrl", rebootEnv.getStr("subBizType"));
        assertEquals("reboot", rebootEnv.getJSONObject("payload").getStr("ctrlAction"));
        JSONObject snapEnv = (JSONObject) bodyCaptor.getAllValues().get(1);
        assertEquals("snapshot", snapEnv.getStr("subBizType"));
        assertEquals(2, snapEnv.getJSONObject("payload").getInt("snapChannel"));
        JSONObject timeEnv = (JSONObject) bodyCaptor.getAllValues().get(2);
        assertEquals("2026-12-24 16:00:00", timeEnv.getJSONObject("payload").getStr("time"));
        JSONObject queryEnv = (JSONObject) bodyCaptor.getAllValues().get(3);
        assertEquals("aiBiz", queryEnv.getStr("mainBizType"));
        assertEquals("modelQuery", queryEnv.getStr("subBizType"));

        // Non-camera sensor keeps v3.0 topic
        reset(mqttBus);
        IotDevice sensor = new IotDevice();
        sensor.setDeviceId("TH-BUS-1");
        sensor.setTenantId("tenant-A");
        sensor.setProductId("prod-th");
        sensor.setOnlineStatus("ONLINE");
        IotProduct thProduct = new IotProduct();
        thProduct.setId("prod-th");
        thProduct.setProtocolType("VLS_MQTT_V3");
        thProduct.setTraitCodesJson("[\"basic_hardware\"]");
        when(deviceService.requireOwnedDevice("TH-BUS-1", "tenant-A")).thenReturn(sensor);
        when(productService.requireOwnedProduct("prod-th", "tenant-A")).thenReturn(thProduct);
        when(productService.resolveEffectiveTslJson("prod-th", "tenant-A"))
                .thenReturn("{\"properties\":[],\"events\":[],\"services\":[{\"identifier\":\"reboot\",\"callType\":\"async\",\"inputParams\":[]}]}");

        svc.invokeServiceScoped("tenant-A", "TH-BUS-1", "reboot", Collections.emptyMap(), "m-th-1");
        verify(mqttBus).publish(eq("vlstream/v3.0/dev/TH-BUS-1/down"), any());
    }

    @Test
    void migrationV2_0_0_019ProducesValidFullCameraTslAndWorkingLuaCodec() throws Exception {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
        try (Connection lifetime = ds.getConnection()) {
            IotTestSchema.initialize(ds);
            JdbcTemplate db = new JdbcTemplate(ds);
            db.update("INSERT INTO iot_product (id, tenant_id, product_key, name, is_template, published_version, status) VALUES ('prod-tpl-vls-ai-ipc', '000000', 'VLS-AI-IPC', 'AI 智能视觉摄像机（官方样板）', 1, 1, 'PUBLISHED')");
            db.update("INSERT INTO iot_thing_model (id, tenant_id, product_id, version, state, tsl_json) VALUES ('tm-tpl-vls-ai-ipc-v1', '000000', 'prod-tpl-vls-ai-ipc', 1, 'PUBLISHED', '{\"properties\":[],\"events\":[],\"services\":[]}')");
            IotTestSchema.execute(ds, "V2_0_0_019__pro_vls_camera_full_template.sql");

            String tslJson = db.queryForObject(
                    "SELECT tsl_json FROM iot_thing_model WHERE id='tm-tpl-vls-ai-ipc-v1'", String.class);
            assertNotNull(tslJson);
            JSONObject tsl = new IotTslValidator().normalizeAndValidateTsl(tslJson);
            assertEquals(27, tsl.getJSONArray("properties").size());
            assertEquals(4, tsl.getJSONArray("events").size());
            assertEquals(6, tsl.getJSONArray("services").size());
            assertNotNull(tsl.getJSONObject("viewConfig"));

            String lua = db.queryForObject(
                    "SELECT script_content FROM iot_protocol_codec WHERE id='codec-tpl-vls-camera-v22-lua'", String.class);
            assertNotNull(lua);
            new IotSecurityGuard().validateCodecDefinition("SANDBOX_SCRIPT", "VLStream 摄像机 V2.2 协议编解码器", lua);

            IotLuaSandboxEngine.validateSyntax(lua);

            String hb = "{\"protocolVersion\":\"2.2\",\"mainBizType\":\"device\",\"subBizType\":\"state\",\"payload\":{\"online\":true,\"heartbeatIndex\":5,\"version\":\"1.0.2.86\",\"telemetry\":{\"cpu\":32,\"mem\":45,\"diskUsed\":60,\"temp\":48},\"serviceStatus\":{\"rtsp\":true,\"gb28181\":false,\"aiInfer\":true},\"location\":{\"longitude\":113.1,\"latitude\":22.2},\"streams\":[{\"channelId\":\"CH-1\",\"available\":true}]}}";
            Map<String, Object> decHb = IotLuaSandboxEngine.decode(lua, "", hb, hb.getBytes(StandardCharsets.UTF_8));
            assertEquals(32, ((Number) decHb.get("cpu_usage")).intValue());
            assertEquals(1, ((Number) decHb.get("stream_count")).intValue());
            assertEquals(true, decHb.get("stream_online"));

            String smart = "{\"protocolVersion\":\"2.2\",\"mainBizType\":\"aiBiz\",\"subBizType\":\"modelReport\",\"payload\":{\"contentType\":\"smartRules\",\"revision\":\"78\",\"models\":[{\"runningCount\":2},{\"runningCount\":3}]}}";
            Map<String, Object> decSmart = IotLuaSandboxEngine.decode(lua, "", smart, smart.getBytes(StandardCharsets.UTF_8));
            assertEquals(5, ((Number) decSmart.get("smart_rules_running")).intValue());
            assertEquals("78", decSmart.get("smart_rules_revision"));

            String flat = "{\"cpu_usage\":18.5,\"stream_online\":true}";
            Map<String, Object> decFlat = IotLuaSandboxEngine.decode(lua, "", flat, flat.getBytes(StandardCharsets.UTF_8));
            assertEquals(18.5, ((Number) decFlat.get("cpu_usage")).doubleValue(), 0.001);

            Map<String, Object> cmd = new LinkedHashMap<String, Object>();
            cmd.put("serviceIdentifier", "snapshot");
            cmd.put("params", Collections.singletonMap("snapChannel", 2));
            IotLuaSandboxEngine.EncodeResult enc = IotLuaSandboxEngine.encode(lua, cmd);
            JSONObject encJson = JSONUtil.parseObj(enc.getEncodedText());
            assertEquals("2.2", encJson.getStr("protocolVersion"));
            assertEquals("snapshot", encJson.getStr("subBizType"));
            assertEquals(2, encJson.getJSONObject("payload").getInt("snapChannel"));
        }
    }

    @Test
    void migrationV2_0_0_020RestoresTheSmartServiceIdentifiersOnlyOnce() throws Exception {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
        try (Connection lifetime = ds.getConnection()) {
            IotTestSchema.initialize(ds);
            JdbcTemplate db = new JdbcTemplate(ds);
            db.update("INSERT INTO iot_product (id, tenant_id, product_key, name, is_template, published_version, status) VALUES ('prod-tpl-vls-ai-ipc', '000000', 'VLS-AI-IPC', 'AI 智能视觉摄像机（官方样板）', 1, 1, 'PUBLISHED')");
            db.update("INSERT INTO iot_thing_model (id, tenant_id, product_id, version, state, tsl_json) VALUES ('tm-tpl-vls-ai-ipc-v1', '000000', 'prod-tpl-vls-ai-ipc', 1, 'PUBLISHED', '{\"properties\":[],\"events\":[],\"services\":[]}')");
            IotTestSchema.execute(ds, "V2_0_0_019__pro_vls_camera_full_template.sql");

            String query = "SELECT tsl_json FROM iot_thing_model WHERE id='tm-tpl-vls-ai-ipc-v1'";
            String before = db.queryForObject(query, String.class);
            JSONObject beforeTsl = new IotTslValidator().normalizeAndValidateTsl(before);
            assertFalse(before.contains("deploy_smart_service"));
            assertFalse(before.contains("smart_service_sku"));
            assertFalse(before.contains("smart_service_roi"));

            IotTestSchema.execute(ds, "V2_0_0_020__pro_vls_camera_template_smart_service.sql");

            String restored = db.queryForObject(query, String.class);
            JSONObject tsl = new IotTslValidator().normalizeAndValidateTsl(restored);
            JSONArray services = tsl.getJSONArray("services");
            JSONArray properties = tsl.getJSONArray("properties");
            assertEquals(7, services.size());
            assertEquals(29, properties.size());

            JSONObject deploy = byIdentifier(services, "deploy_smart_service");
            assertNotNull(deploy);
            assertEquals("async", deploy.getStr("callType"));

            JSONObject sku = byIdentifier(properties, "smart_service_sku");
            assertNotNull(sku);
            assertEquals("STRING", sku.getStr("dataType"));
            assertEquals("rw", sku.getStr("accessMode"));

            JSONObject roi = byIdentifier(properties, "smart_service_roi");
            assertNotNull(roi);
            assertEquals("JSON", roi.getStr("dataType"));
            assertEquals("rw", roi.getStr("accessMode"));

            assertNotNull(byIdentifier(services, "reboot"));
            assertNotNull(byIdentifier(properties, "online"));
            assertEquals(beforeTsl.getJSONObject("viewConfig"), tsl.getJSONObject("viewConfig"));

            IotTestSchema.execute(ds, "V2_0_0_020__pro_vls_camera_template_smart_service.sql");
            assertEquals(restored, db.queryForObject(query, String.class));
        }
    }

    private static JSONObject byIdentifier(JSONArray items, String identifier) {
        for (int i = 0; i < items.size(); i++) {
            JSONObject item = items.getJSONObject(i);
            if (identifier.equals(item.getStr("identifier"))) return item;
        }
        return null;
    }
}
