package com.ruoyi.vlstream.pro.iot;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.oss.core.OssClient;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.adapter.WvpVideoTraitAdapter;
import com.ruoyi.vlstream.pro.iot.codec.IotPayloadCodecDecoder;
import com.ruoyi.vlstream.pro.iot.codec.IotSandboxCodecRunner;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotProtocolCodec;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleAlarmLog;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleTrigger;
import com.ruoyi.vlstream.pro.iot.entity.IotScheduleLog;
import com.ruoyi.vlstream.pro.iot.entity.IotScheduleTask;
import com.ruoyi.vlstream.pro.iot.entity.IotThingModel;
import com.ruoyi.vlstream.pro.iot.entity.IotVideoRestreamTask;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceCommandLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceFileRecordMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceShadowMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotGatewayEndpointMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleAlarmLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleTriggerMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleTaskMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotTraitTemplateMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotVideoRestreamTaskMapper;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceFileService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotExternalDbDispatcher;
import com.ruoyi.vlstream.pro.iot.service.IotOssFileRouteDispatcher;
import com.ruoyi.vlstream.pro.iot.service.IotProductMediaService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotRouteSecretCipher;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTemplateProtocolService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.service.IotWebhookDispatcher;
import com.ruoyi.vlstream.pro.iot.service.IotScheduleDispatcherJob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("dev")
public class IotBatch1AuditFixesTest {

    @BeforeEach
    void setupTenant() {
        TenantContextHolder.setTenantId("t1");
        ProAuthContext.setTestActor("u1", "tester", false);
    }

    @AfterEach
    void clearTenant() {
        ProAuthContext.clearTestActor();
        TenantContextHolder.clear();
    }

    @Test
    void directionsOverlapSeparatesUplinkAndDownlink() {
        assertFalse(IotPayloadCodecDecoder.directionsOverlap("UPLINK", "DOWNLINK"));
        assertFalse(IotPayloadCodecDecoder.directionsOverlap("UP", "DOWN"));
        assertTrue(IotPayloadCodecDecoder.directionsOverlap("UPLINK", "BOTH"));
        assertTrue(IotPayloadCodecDecoder.directionsOverlap("DOWNLINK", "ENCODE"));
        assertTrue(IotPayloadCodecDecoder.directionsOverlap("UP", "UPLINK"));
    }

    @Test
    void saveCodecDoesNotDisableOppositeDirectionSibling() {
        IotProtocolCodecMapper codecMapper = mock(IotProtocolCodecMapper.class);
        IotProductService productService = mock(IotProductService.class);
        when(productService.requireOwnedProduct("p1", "t1")).thenReturn(product("p1", "VLS_MQTT_V3"));

        IotProtocolCodec uplink = new IotProtocolCodec();
        uplink.setId("c-up");
        uplink.setProductId("p1");
        uplink.setTenantId("t1");
        uplink.setDirection("UPLINK");
        uplink.setEnabled(1);
        IotProtocolCodec sameDown = new IotProtocolCodec();
        sameDown.setId("c-down-old");
        sameDown.setProductId("p1");
        sameDown.setTenantId("t1");
        sameDown.setDirection("DOWN");
        sameDown.setEnabled(1);
        when(codecMapper.selectList(any())).thenReturn(Arrays.asList(uplink, sameDown));

        IotRuleEngineService svc = new IotRuleEngineService(
                mock(IotRuleTriggerMapper.class), mock(IotRuleAlarmLogMapper.class),
                mock(IotScheduleTaskMapper.class), mock(IotRouteRuleMapper.class),
                codecMapper, productService, new IotTslValidator(), new IotSecurityGuard(),
                mock(IotCommandService.class));

        IotProtocolCodec incoming = new IotProtocolCodec();
        incoming.setName("down-lua");
        incoming.setCodecType("SANDBOX_SCRIPT");
        incoming.setDirection("DOWNLINK");
        incoming.setScriptContent("function encode(cmd) return 'AA01' end");
        incoming.setEnabled(1);

        svc.saveCodec("p1", incoming);

        assertEquals(1, uplink.getEnabled(), "UPLINK codec must stay active when saving DOWNLINK Lua");
        assertEquals(0, sameDown.getEnabled(), "Old DOWNLINK sibling should be disabled");
        verify(codecMapper, times(1)).updateById(sameDown);
        verify(codecMapper, never()).updateById(uplink);
    }

    @Test
    void webhookHmacSignatureUsesDecryptedSecretAndTestConnection() throws Exception {
        IotRouteSecretCipher cipher = new IotRouteSecretCipher();
        String enc = cipher.encryptSecret("my-plain-secret");
        IotSecurityGuard guard = mock(IotSecurityGuard.class);
        IotWebhookDispatcher dispatcher = new IotWebhookDispatcher(mock(IotRouteRuleMapper.class), guard);
        ReflectionTestUtils.setField(dispatcher, "secretCipher", cipher);

        final String[] captured = new String[1];
        dispatcher.setHttpSender((url, body, secret) -> {
            captured[0] = secret;
            return 200;
        });

        JSONObject cfg = new JSONObject().set("url", "https://hooks.example.com/vls").set("secret", enc);
        Map<String, Object> res = dispatcher.testConnection(cfg);
        assertEquals(Boolean.TRUE, res.get("connected"));
        assertEquals(200, res.get("statusCode"));
        assertEquals("my-plain-secret", captured[0]);

        String sig = IotWebhookDispatcher.computeHmacSignatureHeader("my-plain-secret", "1700000000", "{\"a\":1}");
        assertTrue(sig.startsWith("sha256="));
        assertEquals(71, sig.length());
    }

    @Test
    void externalDbTestConnectionReportsFalseWhenIsValidReturnsFalse() throws Exception {
        IotSecurityGuard guard = mock(IotSecurityGuard.class);
        when(guard.validateTableIdentifier("telemetry_out")).thenReturn("telemetry_out");
        when(guard.validateSqlIdentifier(anyString(), anyString())).thenAnswer(i -> i.getArgument(0));
        IotRouteSecretCipher cipher = new IotRouteSecretCipher();
        IotExternalDbDispatcher dispatcher = new IotExternalDbDispatcher(mock(IotRouteRuleMapper.class), guard, cipher);

        Connection conn = mock(Connection.class);
        DatabaseMetaData meta = mock(DatabaseMetaData.class);
        ResultSet rs = mock(ResultSet.class);
        when(conn.isValid(3)).thenReturn(false);
        when(conn.getMetaData()).thenReturn(meta);
        when(meta.getTables(any(), any(), any(), any())).thenReturn(rs);
        when(rs.next()).thenReturn(false);
        dispatcher.setConnectionOpener((u, user, pwd) -> conn);

        JSONObject cfg = new JSONObject()
                .set("dbType", "MYSQL")
                .set("host", "8.8.8.8")
                .set("port", 3306)
                .set("database", "ext_iot")
                .set("tableName", "telemetry_out")
                .set("username", "writer")
                .set("password", cipher.encryptSecret("pw"))
                .set("writeMode", "STANDARD_JSON");

        Map<String, Object> res = dispatcher.testConnection(cfg);
        assertEquals(Boolean.FALSE, res.get("connected"));
        assertTrue(String.valueOf(res.get("message")).contains("false"));
    }

    @Test
    void scheduleSavePreservesScopeResetsIntervalDaysAndRejectsInvalidJson() {
        IotScheduleTaskMapper taskMapper = mock(IotScheduleTaskMapper.class);
        IotProductService productService = mock(IotProductService.class);
        IotTslValidator validator = new IotTslValidator();
        when(productService.requireOwnedProduct("p1", "t1")).thenReturn(product("p1", "VLS_MQTT_V3"));
        when(productService.resolveEffectiveTslJson("p1", "t1"))
                .thenReturn("{\"properties\":[],\"events\":[],\"services\":[{\"identifier\":\"reboot\",\"name\":\"重启\",\"inputParams\":[]}]}");

        IotScheduleTask existing = new IotScheduleTask();
        existing.setId("sch-1");
        existing.setTenantId("t1");
        existing.setProductId("p1");
        existing.setTargetDeviceScope("SPECIFIED_DEVICES");
        existing.setTargetDeviceIdsJson("[\"dev-a\"]");
        existing.setIntervalDays(5);
        when(taskMapper.selectOne(any())).thenReturn(existing);

        IotRuleEngineService svc = new IotRuleEngineService(
                mock(IotRuleTriggerMapper.class), mock(IotRuleAlarmLogMapper.class),
                taskMapper, mock(IotRouteRuleMapper.class),
                mock(IotProtocolCodecMapper.class), productService, validator, new IotSecurityGuard(),
                mock(IotCommandService.class));

        IotScheduleTask patch = new IotScheduleTask();
        patch.setId("sch-1");
        patch.setName("每日重启");
        patch.setServiceIdentifier("reboot");
        patch.setCycleType("DAILY");
        patch.setIntervalDays(7);
        patch.setCommandPayloadJson("{}");
        IotScheduleTask saved = svc.saveSchedule("p1", patch);
        assertEquals("SPECIFIED_DEVICES", saved.getTargetDeviceScope());
        assertEquals("[\"dev-a\"]", saved.getTargetDeviceIdsJson());
        assertEquals(1, saved.getIntervalDays());

        patch.setCommandPayloadJson("not-json");
        assertThrows(ServiceException.class, () -> svc.saveSchedule("p1", patch));
    }

    @Test
    void scheduleDispatcherRecordsPendingAndKeepsOnceTaskEnabledOnFailure() {
        IotScheduleTaskMapper taskMapper = mock(IotScheduleTaskMapper.class);
        IotScheduleLogMapper logMapper = mock(IotScheduleLogMapper.class);
        IotDeviceMapper deviceMapper = mock(IotDeviceMapper.class);
        IotProductService productService = mock(IotProductService.class);
        IotCommandService commandService = mock(IotCommandService.class);

        IotScheduleTask task = new IotScheduleTask();
        task.setId("sch-once");
        task.setTenantId("t1");
        task.setProductId("p1");
        task.setExecMode("ONCE");
        task.setServiceIdentifier("reboot");
        task.setTargetDeviceScope("ALL_PRODUCT_DEVICES");
        task.setEnabled(1);
        when(productService.requireOwnedProduct("p1", "t1")).thenReturn(product("p1", "VLS_MQTT_V3"));
        when(taskMapper.selectOne(any())).thenReturn(task);

        IotDevice dev = new IotDevice();
        dev.setDeviceId("dev-offline");
        dev.setProductId("p1");
        dev.setTenantId("t1");
        when(deviceMapper.selectList(any())).thenReturn(Collections.singletonList(dev));

        IotDeviceCommandLog cmdLog = new IotDeviceCommandLog();
        cmdLog.setMessageId("m-1");
        cmdLog.setStatus("PENDING");
        cmdLog.setErrorMessage("设备当前离线");
        when(commandService.invokeServiceScoped(eq("t1"), eq("dev-offline"), eq("reboot"), any(), any()))
                .thenReturn(cmdLog);

        IotScheduleDispatcherJob job = new IotScheduleDispatcherJob(taskMapper, logMapper, deviceMapper, productService, commandService);
        List<IotScheduleLog> logs = job.runTaskNow("p1", "sch-once");
        assertEquals(1, logs.size());
        assertEquals("PENDING", logs.get(0).getStatus());
        assertEquals(0, task.getEnabled(), "Non-FAILED PENDING command counts as staged once");

        when(commandService.invokeServiceScoped(eq("t1"), eq("dev-offline"), eq("reboot"), any(), any()))
                .thenThrow(new ServiceException("不支持下行", 400));
        task.setEnabled(1);
        List<IotScheduleLog> failedLogs = job.runTaskNow("p1", "sch-once");
        assertEquals("FAILED", failedLogs.get(0).getStatus());
        assertEquals(1, task.getEnabled(), "ONCE task must stay enabled when every target failed");
    }

    @Test
    void triggerCooldownIsIsolatedPerDevice() {
        IotRuleTriggerMapper triggerMapper = mock(IotRuleTriggerMapper.class);
        IotRuleAlarmLogMapper alarmMapper = mock(IotRuleAlarmLogMapper.class);
        IotRuleTrigger trig = new IotRuleTrigger();
        trig.setId("tr-1");
        trig.setTenantId("t1");
        trig.setProductId("p1");
        trig.setIdentifier("temp");
        trig.setConditionOp("GT");
        trig.setThresholdX(30.0);
        trig.setCooldownSeconds(300);
        trig.setEnabled(1);
        when(triggerMapper.selectList(any())).thenReturn(Collections.singletonList(trig));

        IotRuleEngineService svc = new IotRuleEngineService(
                triggerMapper, alarmMapper, mock(IotScheduleTaskMapper.class), mock(IotRouteRuleMapper.class),
                mock(IotProtocolCodecMapper.class), mock(IotProductService.class), new IotTslValidator(),
                new IotSecurityGuard(), mock(IotCommandService.class));

        List<IotRuleAlarmLog> devAFirst = svc.evaluateTelemetry("t1", "p1", "dev-A", Collections.singletonMap("temp", 40), 0);
        List<IotRuleAlarmLog> devASecond = svc.evaluateTelemetry("t1", "p1", "dev-A", Collections.singletonMap("temp", 41), 0);
        List<IotRuleAlarmLog> devBFirst = svc.evaluateTelemetry("t1", "p1", "dev-B", Collections.singletonMap("temp", 42), 0);

        assertEquals(1, devAFirst.size());
        assertEquals(0, devASecond.size(), "Device A should be in cooldown");
        assertEquals(1, devBFirst.size(), "Device B must NOT be suppressed by Device A cooldown");
    }

    @Test
    void templateProtocolServiceCopiesUdpGateway() {
        IotProtocolCodecMapper codecMapper = mock(IotProtocolCodecMapper.class);
        IotGatewayEndpointMapper endpointMapper = mock(IotGatewayEndpointMapper.class);
        when(codecMapper.selectTemplateRules(any(), any())).thenReturn(Collections.emptyList());

        IotGatewayEndpoint udp = new IotGatewayEndpoint();
        udp.setId("gw-udp");
        udp.setName("UDP Listener");
        udp.setProtocolType("UDP");
        udp.setTransportMode("SERVER");
        udp.setPort(9900);
        when(endpointMapper.selectTemplateMappings("t0", "src-p")).thenReturn(Collections.singletonList(udp));

        IotTemplateProtocolService svc = new IotTemplateProtocolService(codecMapper, endpointMapper, new IotSecurityGuard());
        IotProduct src = product("src-p", "UDP");
        src.setTenantId("t0");
        IotProduct dst = product("dst-p", "UDP");
        dst.setTenantId("t1");
        dst.setCreateBy("tester");

        ReflectionTestUtils.invokeMethod(svc, "copy", src, dst);
        verify(endpointMapper, times(1)).insert(argThat(ep -> "UDP".equals(ep.getProtocolType()) && "STOPPED".equals(ep.getStatus())));
    }

    @Test
    void integrationDocGeneratesAccurateNonMqttDocsAndRespectsTslConstraints() {
        IotProductMapper prodMapper = mock(IotProductMapper.class);
        IotThingModelMapper modelMapper = mock(IotThingModelMapper.class);
        IotProductService svc = new IotProductService(prodMapper, modelMapper,
                mock(IotTraitTemplateMapper.class), mock(IotDeviceMapper.class), new IotTslValidator(),
                mock(IotTemplateProtocolService.class));

        IotProduct modbusProd = product("p-mb", "MODBUS");
        when(prodMapper.selectOne(any())).thenReturn(modbusProd);
        IotThingModel model = new IotThingModel();
        model.setState("PUBLISHED");
        model.setVersion(1);
        model.setTslJson("{\"properties\":[{\"identifier\":\"temp\",\"name\":\"温度\",\"dataType\":\"DOUBLE\",\"specs\":{\"min\":10,\"max\":20}},{\"identifier\":\"mode\",\"name\":\"模式\",\"dataType\":\"ENUM\",\"specs\":{\"enumMap\":{\"AUTO\":\"自动\"}}}],\"events\":[],\"services\":[]}");
        when(modelMapper.selectList(any())).thenReturn(Collections.singletonList(model));

        Map<String, Object> docModbus = svc.generateIntegrationDoc("p-mb", null);
        assertEquals("MODBUS", docModbus.get("protocolType"));
        assertNull(docModbus.get("upTopic"), "MODBUS must never fall through to MQTT doc");
        JSONObject sampleProps = ((JSONObject) docModbus.get("samplePayload")).getJSONObject("properties");
        assertEquals(15.0, sampleProps.getDouble("temp"), 0.01);
        assertEquals("AUTO", sampleProps.getStr("mode"));

        Map<String, Object> docSerial = svc.generateIntegrationDoc("p-mb", "SERIAL");
        assertEquals("SERIAL", docSerial.get("protocolType"));
        assertNull(docSerial.get("upTopic"));
        assertTrue(String.valueOf(docSerial.get("transportMode")).contains("串口服务器"));

        Map<String, Object> docMqtt = svc.generateIntegrationDoc("p-mb", "mqtt");
        assertEquals("VLS_MQTT_V3", docMqtt.get("protocolType"));
        assertEquals(Boolean.FALSE, docMqtt.get("isModelProtocol"));
        assertNotNull(docMqtt.get("rawSamplePayload"));
    }

    @Test
    void deviceFileServicePureValidateAndSignedTokenAndMqttAttachment() {
        IotDeviceFileRecordMapper fileMapper = mock(IotDeviceFileRecordMapper.class);
        IotProductService productService = mock(IotProductService.class);
        IotDeviceService deviceService = mock(IotDeviceService.class);
        IotProductMediaService mediaService = new IotProductMediaService() {
            @Override
            protected OssClient resolveOssClient() { return null; }
        };
        ReflectionTestUtils.setField(mediaService, "localMediaDir", System.getProperty("java.io.tmpdir") + "/vls-batch1-media-test");
        ReflectionTestUtils.setField(mediaService, "signingKey", "0123456789abcdef0123456789abcdef");

        when(productService.requireOwnedProduct("p1", "t1")).thenReturn(product("p1", "HTTP_JSON"));
        IotDeviceFileService svc = new IotDeviceFileService(fileMapper, productService, deviceService, mediaService);

        byte[] content = "hello-vls".getBytes(StandardCharsets.UTF_8);
        String expected = IotDeviceFileService.sha256Hex(content);
        MockMultipartFile file = new MockMultipartFile("file", "a.txt", "text/plain", content);

        Map<String, Object> okVal = svc.uploadOrValidate("p1", file, null, true, 5, "txt", expected);
        assertEquals(Boolean.TRUE, okVal.get("checksumMatched"));
        assertEquals(Boolean.FALSE, okVal.get("persisted"));
        verify(fileMapper, never()).insert(any());

        Map<String, Object> badVal = svc.uploadOrValidate("p1", file, null, true, 5, "txt", "deadbeef");
        assertEquals(Boolean.FALSE, badVal.get("checksumMatched"));
        assertEquals("MISMATCH", badVal.get("status"));

        Map<String, Object> issued = svc.issueSignedUploadToken("p1", null, 5, "txt", 300);
        String token = String.valueOf(issued.get("token"));
        String sig = String.valueOf(issued.get("sig"));
        Map<String, Object> uploaded = svc.handleSignedUpload(token, sig, file, expected);
        assertEquals("STORED", uploaded.get("status"));
        assertEquals("signed-upload", uploaded.get("createBy"));

        String b64 = Base64.getEncoder().encodeToString(content);
        Map<String, Object> mqttFile = svc.ingestMqttAttachmentScoped("t1", "p1", "dev-1", "alarm_snap", "snap.txt", "text/plain", b64, expected);
        assertEquals("STORED", mqttFile.get("status"));
        assertEquals("mqtt-event:alarm_snap", mqttFile.get("createBy"));
    }

    @Test
    void videoIntegrationHasNoHardcodedGbEnabledAndSupportsRestreamUpdate() {
        IotProductService productService = mock(IotProductService.class);
        IotVideoRestreamTaskMapper taskMapper = mock(IotVideoRestreamTaskMapper.class);
        IotDeviceMapper deviceMapper = mock(IotDeviceMapper.class);
        when(productService.requireOwnedProduct("p-av", "t1")).thenReturn(product("p-av", "RTSP"));
        when(taskMapper.selectList(any())).thenReturn(Collections.emptyList());

        IotDevice cam = new IotDevice();
        cam.setDeviceId("cam-1");
        cam.setOnlineStatus("ONLINE");
        cam.setExternalAdapterRefJson("{\"wvpRowId\":\"1\"}");
        when(deviceMapper.selectList(any())).thenReturn(Collections.singletonList(cam));

        WvpVideoTraitAdapter adapter = new WvpVideoTraitAdapter(productService, taskMapper);
        ReflectionTestUtils.setField(adapter, "baseUrl", "");
        ReflectionTestUtils.setField(adapter, "secret", "");
        ReflectionTestUtils.setField(adapter, "wvpBaseUrl", "");
        ReflectionTestUtils.setField(adapter, "deviceMapper", deviceMapper);

        Map<String, Object> overview = adapter.getVideoIntegrationOverview("p-av");
        assertNull(overview.get("gb28181"), "Hardcoded gb28181.enabled=true must be removed");
        assertEquals(Boolean.FALSE, overview.get("zlmReachable"));
        assertEquals(Boolean.FALSE, overview.get("wvpConfigured"));
        assertEquals(1, overview.get("boundDeviceCount"));
        assertEquals(1, overview.get("onlineDeviceCount"));
        assertEquals(1, overview.get("videoDeviceCount"));

        IotVideoRestreamTask existing = new IotVideoRestreamTask();
        existing.setId("rt-1");
        existing.setTenantId("t1");
        existing.setProductId("p-av");
        existing.setStatus("READY");
        when(taskMapper.selectOne(any())).thenReturn(existing);

        IotVideoRestreamTask update = new IotVideoRestreamTask();
        update.setName("主码流转推");
        update.setSourceStreamUrl("rtsp://10.0.0.2:554/stream1");
        update.setTargetRtmpUrl("rtmp://live.example.com/app/s1");
        IotVideoRestreamTask saved = adapter.updateRestreamTask("p-av", "rt-1", update);
        assertEquals("主码流转推", saved.getName());
        assertEquals("rtsp://10.0.0.2:554/stream1", saved.getSourceStreamUrl());
    }

    @Test
    void deviceRegisterReturnsOneTimeCredentialsAndRotateRefreshesThem() {
        IotDeviceMapper devMapper = mock(IotDeviceMapper.class);
        IotDeviceShadowMapper shadowMapper = mock(IotDeviceShadowMapper.class);
        IotProductService productService = mock(IotProductService.class);
        when(productService.requireOwnedProduct("p1", "t1")).thenReturn(product("p1", "HTTP_JSON"));
        when(devMapper.selectByDeviceIdUnscoped("dev-cred")).thenReturn(null);

        IotDeviceService svc = new IotDeviceService(devMapper, shadowMapper, productService);
        IotDevice req = new IotDevice();
        req.setProductId("p1");
        req.setDeviceId("dev-cred");
        req.setDeviceName("测试设备");

        IotDevice created = svc.registerDevice(req);
        assertNotNull(created.getIssuedDeviceSecret());
        assertNotNull(created.getIssuedBindingProof());

        when(devMapper.selectOne(any())).thenReturn(created);
        String oldSecret = created.getIssuedDeviceSecret();
        IotDevice rotated = svc.rotateCredentials("dev-cred");
        assertNotNull(rotated.getIssuedDeviceSecret());
        assertNotEquals(oldSecret, rotated.getIssuedDeviceSecret());
    }

    @Test
    void commandServiceEncodesDownlinkPayloadWithActiveLuaCodec() {
        IotDeviceCommandLogMapper cmdMapper = mock(IotDeviceCommandLogMapper.class);
        IotDeviceService deviceService = mock(IotDeviceService.class);
        IotProductService productService = mock(IotProductService.class);
        IotShadowService shadowService = mock(IotShadowService.class);
        IotPayloadCodecDecoder decoder = mock(IotPayloadCodecDecoder.class);

        IotDevice online = new IotDevice();
        online.setDeviceId("d-1");
        online.setProductId("p1");
        online.setTenantId("t1");
        online.setOnlineStatus("ONLINE");
        when(deviceService.requireOwnedDevice("d-1", "t1")).thenReturn(online);
        when(productService.requireOwnedProduct("p1", "t1")).thenReturn(product("p1", "VLS_MQTT_V3"));
        when(productService.resolveEffectiveTslJson("p1", "t1"))
                .thenReturn("{\"properties\":[],\"events\":[],\"services\":[{\"identifier\":\"setTemp\",\"name\":\"设温\",\"inputParams\":[]}]}");

        Map<String, Object> encoded = new LinkedHashMap<String, Object>();
        encoded.put("encodedHex", "55000102");
        encoded.put("encodedBy", "LUA");
        when(decoder.encodeWithActiveCodec(eq("t1"), eq("p1"), any())).thenReturn(java.util.Optional.of(encoded));

        IotCommandService svc = new IotCommandService(cmdMapper, deviceService, productService, new IotTslValidator(), shadowService);
        ReflectionTestUtils.setField(svc, "payloadCodecDecoder", decoder);

        IotDeviceCommandLog res = svc.invokeServiceScoped("t1", "d-1", "setTemp", Collections.singletonMap("val", 26), "msg-dl-1");
        JSONObject payload = JSONUtil.parseObj(res.getRequestPayloadJson());
        assertEquals("55000102", payload.getStr("encodedHex"));
        assertEquals("LUA", payload.getStr("encodedBy"));
    }

    private static IotProduct product(String id, String protocol) {
        IotProduct p = new IotProduct();
        p.setId(id);
        p.setTenantId("t1");
        p.setName("测试模型");
        p.setProductKey("PK-" + id);
        p.setNodeType("DIRECT");
        p.setProtocolType(protocol);
        return p;
    }
}
