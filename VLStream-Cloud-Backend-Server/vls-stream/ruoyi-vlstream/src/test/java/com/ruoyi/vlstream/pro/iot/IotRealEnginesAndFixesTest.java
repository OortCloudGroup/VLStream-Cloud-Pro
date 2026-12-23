package com.ruoyi.vlstream.pro.iot;

import cn.hutool.json.JSONObject;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.oss.core.OssClient;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.codec.CodecExecutionResult;
import com.ruoyi.vlstream.pro.iot.codec.IotSandboxCodecRunner;
import com.ruoyi.vlstream.pro.iot.controller.IotHttpIngestionController;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceFileRecord;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotRouteRule;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleAlarmLog;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleTrigger;
import com.ruoyi.vlstream.pro.iot.entity.IotScheduleTask;
import com.ruoyi.vlstream.pro.iot.gateway.IotGatewayIngestionService;
import com.ruoyi.vlstream.pro.iot.gateway.IotModbusCommandService;
import com.ruoyi.vlstream.pro.iot.gateway.IotProtocolGatewayService;
import com.ruoyi.vlstream.pro.iot.gateway.IotUdpGatewayServer;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceCommandLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceFileRecordMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotGatewayEndpointMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleAlarmLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleTriggerMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleTaskMapper;
import com.ruoyi.vlstream.pro.iot.notify.IotAlertNotificationService;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceFileService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotOssFileRouteDispatcher;
import com.ruoyi.vlstream.pro.iot.service.IotProductMediaService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotScheduleDispatcherJob;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class IotRealEnginesAndFixesTest {

    @TempDir
    Path tempDir;

    private static final byte[] MINIMAL_PNG = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
    };

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId("t1");
        ProAuthContext.setTestActor("u1", "tester", false);
    }

    @AfterEach
    void tearDown() {
        ProAuthContext.clearTestActor();
        TenantContextHolder.clear();
    }

    @Test
    void productMediaUploadSignVerifyAndSecurityChecks() {
        IotProductMediaService media = new IotProductMediaService() {
            @Override
            protected OssClient resolveOssClient() {
                throw new IllegalStateException("OSS offline");
            }
        };
        ReflectionTestUtils.setField(media, "localMediaDir", tempDir.toString());
        ReflectionTestUtils.setField(media, "signingKey", "test-signing-key-32-bytes-long!!");

        MockMultipartFile png = new MockMultipartFile("file", "cam.png", "image/png", MINIMAL_PNG);
        Map<String, Object> uploaded = media.uploadProductMedia("icon", png);
        String ref = String.valueOf(uploaded.get("storageRef"));
        String previewUrl = String.valueOf(uploaded.get("previewUrl"));
        assertTrue(ref.startsWith(IotProductMediaService.REF_PREFIX_LOCAL));
        assertEquals("LOCAL_FS", uploaded.get("storageBackend"));
        assertTrue(ref.length() < 160);
        assertEquals(ref, media.normalizeIncomingMediaRef(previewUrl));

        // Extract exp and sig from signed URL
        long exp = Long.parseLong(extractQuery(previewUrl, "exp"));
        String sig = extractQuery(previewUrl, "sig");
        IotProductMediaService.MediaPayload payload = media.loadSignedMedia(ref, exp, sig);
        assertArrayEquals(MINIMAL_PNG, payload.getBytes());
        assertEquals("image/png", payload.getContentType());

        // Tampered sig, expired timestamp, traversal key, fake PNG must fail
        assertThrows(ServiceException.class, () -> media.loadSignedMedia(ref, exp, "0000"));
        assertThrows(ServiceException.class, () -> media.loadSignedMedia(ref, exp - 7200, sig));
        assertThrows(ServiceException.class, () -> IotProductMediaService.validateObjectKey("tenant/t1/iot/products/../secret.png"));
        MockMultipartFile fakePng = new MockMultipartFile("file", "evil.png", "image/png", "not-a-real-png-header".getBytes(StandardCharsets.UTF_8));
        assertThrows(ServiceException.class, () -> media.uploadProductMedia("icon", fakePng));
    }

    @Test
    void deviceFileValidateAndOssRouteHonestFailureLogging() {
        IotProductService products = mock(IotProductService.class);
        IotDeviceService devices = mock(IotDeviceService.class);
        IotDeviceFileRecordMapper fileMapper = mock(IotDeviceFileRecordMapper.class);
        IotProductMediaService media = new IotProductMediaService() {
            @Override
            protected OssClient resolveOssClient() {
                throw new IllegalStateException("OSS offline");
            }
        };
        ReflectionTestUtils.setField(media, "localMediaDir", tempDir.toString());
        ReflectionTestUtils.setField(media, "signingKey", "test-signing-key-32-bytes-long!!");

        IotDeviceFileService fileService = new IotDeviceFileService(fileMapper, products, devices, media);
        byte[] content = "hello-iot-file".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile csv = new MockMultipartFile("file", "data.csv", "text/csv", content);
        Map<String, Object> validated = fileService.uploadOrValidate("p1", csv, null, true, 10, "csv,json");
        assertEquals("VALIDATED", validated.get("status"));
        assertEquals(Boolean.FALSE, validated.get("persisted"));
        verify(fileMapper, never()).insert(any());
        assertEquals(IotDeviceFileService.sha256Hex(content), validated.get("sha256"));
        assertNull(validated.get("downloadUrl"));
        assertThrows(ServiceException.class, () -> fileService.uploadOrValidate("p1", csv, null, true, 10, "png"));

        Map<String, Object> stored = fileService.uploadOrValidate("p1", csv, null, false, 10, "csv");
        assertEquals("STORED", stored.get("status"));
        assertNotNull(stored.get("downloadUrl"));

        // OSS_FILE route must honestly record FAILED when OSS is unavailable (never fake success)
        IotRouteRuleMapper routeMapper = mock(IotRouteRuleMapper.class);
        IotRouteRule rule = new IotRouteRule();
        rule.setId("r1");
        rule.setTenantId("t1");
        rule.setProductId("p1");
        rule.setName("archive-rule");
        rule.setRouteType("OSS_FILE");
        rule.setEnabled(1);
        rule.setConfigJson("{\"ossConfigKey\":\"default\",\"pathSuffix\":\"logs\"}");
        when(routeMapper.selectList(any())).thenReturn(Collections.singletonList(rule));

        IotOssFileRouteDispatcher dispatcher = new IotOssFileRouteDispatcher(routeMapper, fileMapper) {
            @Override
            protected OssClient resolveOssClient(String ossConfigKey) {
                throw new IllegalStateException("MinIO unreachable");
            }
        };
        int archived = dispatcher.dispatchSync("t1", "p1", "PK1", "dev1", "TELEMETRY",
                Collections.<String, Object>singletonMap("temp", 22.5), Collections.<IotRuleAlarmLog>emptyList());
        assertEquals(0, archived);
        ArgumentCaptor<IotDeviceFileRecord> captor = ArgumentCaptor.forClass(IotDeviceFileRecord.class);
        verify(fileMapper, times(2)).insert(captor.capture());
        IotDeviceFileRecord last = captor.getAllValues().get(captor.getAllValues().size() - 1);
        assertEquals("FAILED", last.getStatus());
        assertTrue(last.getErrorMessage().contains("MinIO unreachable"));
    }

    @Test
    void udpGatewayReceivesRealDatagram() throws Exception {
        IotGatewayIngestionService ingestion = mock(IotGatewayIngestionService.class);
        CountDownLatch latch = new CountDownLatch(1);
        when(ingestion.ingest(any(), any(), any(), any())).thenAnswer(inv -> {
            latch.countDown();
            return Collections.singletonMap("temp", 23.1);
        });
        IotUdpGatewayServer server = new IotUdpGatewayServer(ingestion);
        IotGatewayEndpoint ep = new IotGatewayEndpoint();
        ep.setId("udp-1");
        ep.setTenantId("t1");
        ep.setProductId("p1");
        ep.setProtocolType("UDP");
        ep.setHost("127.0.0.1");
        ep.setPort(0);
        int boundPort = server.start(ep);
        assertTrue(boundPort > 0);
        try (DatagramSocket client = new DatagramSocket()) {
            byte[] buf = "{\"deviceId\":\"d-udp\",\"properties\":{\"temp\":23.1}}".getBytes(StandardCharsets.UTF_8);
            client.send(new DatagramPacket(buf, buf.length, InetAddress.getByName("127.0.0.1"), boundPort));
            assertTrue(latch.await(3, TimeUnit.SECONDS), "UDP datagram should reach ingestion");
            verify(ingestion, timeout(1000)).ingest(eq(ep), eq("d-udp"), any(), argThat(m -> m != null && m.containsKey("temp")));
        } finally {
            server.stop("udp-1");
        }
    }

    @Test
    void httpIngestionAuthenticatesDeviceSecretAndRejectsInvalid() {
        IotDeviceMapper deviceMapper = mock(IotDeviceMapper.class);
        IotDeviceService deviceService = mock(IotDeviceService.class);
        IotProductService productService = mock(IotProductService.class);
        IotTslValidator validator = new IotTslValidator();
        IotShadowService shadowService = mock(IotShadowService.class);
        IotTelemetryStore telemetryStore = mock(IotTelemetryStore.class);
        IotRuleEngineService ruleEngine = mock(IotRuleEngineService.class);

        IotDevice dev = new IotDevice();
        dev.setTenantId("t1");
        dev.setDeviceId("http-1");
        dev.setProductId("p1");
        dev.setDelFlag("0");
        dev.setTenantBindingProof(IotDeviceService.computeBindingProof("http-1", "t1", "my-secret"));
        when(deviceMapper.selectByDeviceIdUnscoped("http-1")).thenReturn(dev);
        when(productService.resolveEffectiveTslJson("p1", "t1"))
                .thenReturn("{\"properties\":[{\"identifier\":\"temp\",\"dataType\":\"DOUBLE\",\"accessMode\":\"r\"}],\"events\":[],\"services\":[]}");

        IotHttpIngestionController ctrl = new IotHttpIngestionController(
                deviceMapper, deviceService, productService, validator, shadowService, telemetryStore, ruleEngine);

        ResponseEntity<Map<String, Object>> bad = ctrl.ingest("http-1", "wrong-secret", null, "{\"temp\":24.5}");
        assertEquals(401, bad.getStatusCodeValue());

        ResponseEntity<Map<String, Object>> ok = ctrl.ingest("http-1", "my-secret", null, "{\"temp\":24.5}");
        assertEquals(200, ok.getStatusCodeValue());
        assertEquals(Boolean.TRUE, ok.getBody().get("accepted"));
        verify(shadowService).updateReported(eq("t1"), eq("http-1"), any());
        verify(telemetryStore).writeTelemetry(eq("t1"), eq("http-1"), eq("p1"), any(), any(Instant.class));
        verify(ruleEngine).evaluateTelemetry(eq("t1"), eq("p1"), eq("http-1"), any(), eq(0));
    }

    @Test
    void commandServiceProtocolAwareDispatchAndValidation() {
        IotDeviceCommandLogMapper cmdMapper = mock(IotDeviceCommandLogMapper.class);
        IotDeviceService deviceService = mock(IotDeviceService.class);
        IotProductService productService = mock(IotProductService.class);
        IotTslValidator validator = new IotTslValidator();
        IotShadowService shadowService = mock(IotShadowService.class);
        IotProtocolGatewayService gatewayService = mock(IotProtocolGatewayService.class);
        IotGatewayEndpointMapper gatewayMapper = mock(IotGatewayEndpointMapper.class);

        IotCommandService commands = new IotCommandService(cmdMapper, deviceService, productService, validator, shadowService);
        ReflectionTestUtils.invokeMethod(commands, "setProtocolGatewayService", gatewayService);
        ReflectionTestUtils.invokeMethod(commands, "setGatewayEndpointMapper", gatewayMapper);

        IotDevice dev = new IotDevice();
        dev.setTenantId("t1");
        dev.setDeviceId("d1");
        dev.setProductId("p1");
        dev.setOnlineStatus("OFFLINE");
        when(deviceService.requireOwnedDevice("d1", "t1")).thenReturn(dev);

        IotProduct mqttProd = new IotProduct();
        mqttProd.setId("p1");
        mqttProd.setProtocolType("VLS_MQTT_V3");
        when(productService.requireOwnedProduct("p1", "t1")).thenReturn(mqttProd);
        when(productService.resolveEffectiveTslJson("p1", "t1")).thenReturn(
                "{\"properties\":[{\"identifier\":\"mode\",\"dataType\":\"INT\",\"accessMode\":\"rw\"}],"
                        + "\"events\":[],\"services\":[{\"identifier\":\"reboot\",\"callType\":\"async\",\"inputParams\":[{\"identifier\":\"delay\",\"dataType\":\"INT\",\"required\":true}]}]}");

        // Offline MQTT property set -> honest PENDING message
        IotDeviceCommandLog pendingProp = commands.setDesiredProperties("d1", Collections.<String, Object>singletonMap("mode", 1), "m1");
        assertEquals("PENDING", pendingProp.getStatus());
        assertNotNull(pendingProp.getErrorMessage());

        // Missing required service param -> 400
        assertThrows(ServiceException.class, () -> commands.invokeService("d1", "reboot", Collections.<String, Object>emptyMap(), "m2"));
        // Offline MQTT service invoke -> honest PENDING message
        IotDeviceCommandLog pendingSvc = commands.invokeService("d1", "reboot", Collections.<String, Object>singletonMap("delay", 5), "m3");
        assertEquals("PENDING", pendingSvc.getStatus());
        assertTrue(pendingSvc.getErrorMessage().contains("离线"));

        // Read-only SNMP protocol -> explicit 400 rejection
        IotProduct snmpProd = new IotProduct();
        snmpProd.setId("p1");
        snmpProd.setProtocolType("SNMP");
        when(productService.requireOwnedProduct("p1", "t1")).thenReturn(snmpProd);
        assertThrows(ServiceException.class, () -> commands.setDesiredProperties("d1", Collections.<String, Object>singletonMap("mode", 1), "m4"));
        assertThrows(ServiceException.class, () -> commands.invokeService("d1", "reboot", Collections.<String, Object>singletonMap("delay", 1), "m5"));

        // Modbus without running gateway -> 400; with running gateway -> bridges write
        IotProduct modbusProd = new IotProduct();
        modbusProd.setId("p1");
        modbusProd.setProtocolType("MODBUS_TCP");
        when(productService.requireOwnedProduct("p1", "t1")).thenReturn(modbusProd);
        when(gatewayMapper.selectOne(any())).thenReturn(null);
        assertThrows(ServiceException.class, () -> commands.setDesiredProperties("d1", Collections.<String, Object>singletonMap("mode", 2), "m6"));
        assertThrows(ServiceException.class, () -> commands.invokeService("d1", "reboot", Collections.<String, Object>singletonMap("delay", 1), "m7"));

        IotGatewayEndpoint ep = new IotGatewayEndpoint();
        ep.setId("gw-1");
        ep.setRevision(3);
        IotDeviceCommandLog acked = new IotDeviceCommandLog();
        acked.setStatus("ACKED");
        when(gatewayMapper.selectOne(any())).thenReturn(ep);
        when(gatewayService.write(eq("gw-1"), any(IotModbusCommandService.WriteRequest.class))).thenReturn(acked);
        IotDeviceCommandLog bridged = commands.setDesiredProperties("d1", Collections.<String, Object>singletonMap("mode", 2), "m8");
        assertEquals("ACKED", bridged.getStatus());
    }

    @Test
    void ruleDurationAndScheduleImmediateMonthlyAndShadowAndSecretsAndCodecs() throws Exception {
        // 1. Sustained duration + notifyContacts
        IotRuleTriggerMapper triggerMapper = mock(IotRuleTriggerMapper.class);
        IotRuleAlarmLogMapper alarmMapper = mock(IotRuleAlarmLogMapper.class);
        IotAlertNotificationService notifier = mock(IotAlertNotificationService.class);
        when(notifier.notifyChannels(anyString(), anyList(), anyString(), anyString(), anyMap()))
                .thenReturn(Collections.<Map<String, Object>>emptyList());
        IotRuleTrigger trigger = new IotRuleTrigger();
        trigger.setId("tr1");
        trigger.setTenantId("t1");
        trigger.setProductId("p1");
        trigger.setIdentifier("temp");
        trigger.setConditionOp("GT");
        trigger.setThresholdX(30.0);
        trigger.setDurationMinutes(1);
        trigger.setCooldownSeconds(10);
        trigger.setEnabled(1);
        trigger.setNotifyChannelsJson("[\"ch-1\"]");
        trigger.setNotifyContactsJson("[\"ops@example.com\"]");
        when(triggerMapper.selectList(any())).thenReturn(Collections.singletonList(trigger));

        IotRuleEngineService rules = new IotRuleEngineService(
                triggerMapper, alarmMapper, mock(IotScheduleTaskMapper.class), mock(IotRouteRuleMapper.class),
                mock(IotProtocolCodecMapper.class), mock(IotProductService.class), new IotTslValidator(),
                new IotSecurityGuard(), mock(IotCommandService.class));
        ReflectionTestUtils.setField(rules, "alertNotifications", notifier);
        assertTrue(rules.evaluateTelemetry("t1", "p1", "d1", Collections.<String, Object>singletonMap("temp", 40.0), 0).isEmpty());
        // Simulate elapsed > 1 min
        @SuppressWarnings("unchecked")
        Map<String, Long> since = (Map<String, Long>) ReflectionTestUtils.getField(rules, "conditionMatchSince");
        since.put("t1:tr1:d1", System.currentTimeMillis() - 65_000L);
        List<IotRuleAlarmLog> fired = rules.evaluateTelemetry("t1", "p1", "d1", Collections.<String, Object>singletonMap("temp", 40.0), 0);
        assertEquals(1, fired.size());
        verify(notifier).notifyChannels(eq("t1"), eq(Collections.singletonList("ch-1")), anyString(), anyString(),
                argThat(extra -> extra.containsKey("contacts")));

        // 2. Schedule IMMEDIATE & MONTHLY calendar math
        IotScheduleTaskMapper taskMapper = mock(IotScheduleTaskMapper.class);
        IotScheduleLogMapper logMapper = mock(IotScheduleLogMapper.class);
        IotDeviceMapper devMapper = mock(IotDeviceMapper.class);
        IotCommandService cmdSvc = mock(IotCommandService.class);
        IotDevice dev = new IotDevice();
        dev.setDeviceId("d1");
        when(devMapper.selectList(any())).thenReturn(Collections.singletonList(dev));
        IotDeviceCommandLog cmdLog = new IotDeviceCommandLog();
        cmdLog.setMessageId("s-msg");
        when(cmdSvc.invokeServiceScoped(anyString(), anyString(), anyString(), any(), anyString())).thenReturn(cmdLog);

        IotScheduleTask imm = new IotScheduleTask();
        imm.setId("t-imm");
        imm.setTenantId("t1");
        imm.setProductId("p1");
        imm.setExecMode("IMMEDIATE");
        imm.setServiceIdentifier("ping");
        imm.setEnabled(1);
        imm.setTriggerTime("23:59:59");
        IotScheduleTask monthly = new IotScheduleTask();
        monthly.setId("t-mon");
        monthly.setTenantId("t1");
        monthly.setProductId("p1");
        monthly.setExecMode("RECURRING");
        monthly.setCycleType("MONTHLY");
        monthly.setTriggerTime("08:00:00");
        monthly.setEnabled(1);
        ZonedDateTime refNow = ZonedDateTime.of(2026, 3, 15, 9, 0, 0, 0, ZoneId.of("Asia/Shanghai"));
        monthly.setLastRunAt(Date.from(refNow.minusDays(10).toInstant()));
        when(taskMapper.selectEnabledTasksUnscoped()).thenReturn(java.util.Arrays.asList(imm, monthly));
        IotScheduleDispatcherJob job = new IotScheduleDispatcherJob(taskMapper, logMapper, devMapper, mock(IotProductService.class), cmdSvc);
        int ran = job.dispatchDueTasks(refNow);
        assertEquals(1, ran);
        assertEquals(Integer.valueOf(0), imm.getEnabled());

        // 3. Shadow numeric equality (25 == 25.0)
        JSONObject delta = IotShadowService.computeDelta(new JSONObject().set("temp", 25), new JSONObject().set("temp", 25.0));
        assertTrue(delta.isEmpty());

        // 4. Device secret fields excluded from JSON serialization
        dev.setDeviceSecretEnc("secret-value");
        dev.setTenantBindingProof("proof-value");
        String json = new ObjectMapper().writeValueAsString(dev);
        assertFalse(json.contains("secret-value"));
        assertFalse(json.contains("proof-value"));

        // 5. Codec runner: BADC, CDAB, 4-field NMEA GPS, and all editor TAG_RULE presets
        IotSandboxCodecRunner runner = new IotSandboxCodecRunner(new IotSecurityGuard());
        CodecExecutionResult badc = runner.execute("TAG_RULE", "[DE[4]|BADC]", new byte[]{0x00, 0x01, 0x00, 0x02});
        assertTrue(badc.isSuccess(), badc.getError());
        assertEquals(0x01000200L, ((Number) badc.getParsedProperties().get("field0")).longValue());
        CodecExecutionResult cdab = runner.execute("TAG_RULE", "[DE[4]|CDAB]", new byte[]{0x00, 0x01, 0x00, 0x02});
        assertTrue(cdab.isSuccess(), cdab.getError());
        assertEquals(0x00020001L, ((Number) cdab.getParsedProperties().get("field0")).longValue());
        CodecExecutionResult gps4 = runner.execute("TAG_RULE", "[GPS]", null, "22.55,S,114.11,W");
        assertTrue(gps4.isSuccess(), gps4.getError());
        Map<?, ?> gpsMap = (Map<?, ?>) gps4.getParsedProperties().get("field0");
        assertEquals("-22.55", gpsMap.get("lat").toString());
        assertEquals("-114.11", gpsMap.get("lon").toString());
        assertTrue(runner.execute("TAG_RULE", "[H:+NVn:3] [S:,] [STR?] [TE:0D0A]", null, "+NVn:3,01A4\r\n").isSuccess());
        assertTrue(runner.execute("TAG_RULE", "[H:#AA] [S:,] [D?] [TE:0D0A]", null, "#AA,26.5,60\r\n").isSuccess());
    }

    private static String extractQuery(String url, String key) {
        String query = url.substring(url.indexOf('?') + 1);
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && key.equals(pair.substring(0, eq))) {
                return pair.substring(eq + 1);
            }
        }
        return "";
    }
}
