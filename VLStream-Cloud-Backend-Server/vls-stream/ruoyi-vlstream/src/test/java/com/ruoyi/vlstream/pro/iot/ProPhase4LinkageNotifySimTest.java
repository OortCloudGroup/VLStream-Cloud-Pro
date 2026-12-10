package com.ruoyi.vlstream.pro.iot;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.entity.*;
import com.ruoyi.vlstream.pro.iot.linkage.*;
import com.ruoyi.vlstream.pro.iot.linkage.mapper.*;
import com.ruoyi.vlstream.pro.iot.mqtt.VlsMqttV3Dispatcher;
import com.ruoyi.vlstream.pro.iot.mqtt.VlsMqttV3Protocol;
import com.ruoyi.vlstream.pro.iot.store.*;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.notify.*;
import com.ruoyi.vlstream.pro.iot.notify.mapper.IotNotificationChannelMapper;
import com.ruoyi.vlstream.pro.iot.service.*;
import com.ruoyi.vlstream.pro.mall.entity.VlsSimCard;
import com.ruoyi.vlstream.pro.mall.sim.*;
import com.ruoyi.vlstream.pro.mall.sim.mapper.VlsSimCarrierConfigMapper;
import com.ruoyi.vlstream.pro.mall.spi.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class ProPhase4LinkageNotifySimTest {
    private HttpServer server;
    private String origin;
    private final AtomicReference<String> path = new AtomicReference<>(), body = new AtomicReference<>(), auth = new AtomicReference<>();
    private final IotSecurityGuard guard = new IotSecurityGuard();
    private final IotRouteSecretCipher cipher = new IotRouteSecretCipher();
    private final GuardedHttpClient http = new GuardedHttpClient(guard);

    @BeforeEach void open() throws IOException {
        TenantContextHolder.setTenantId("tenant-A");
        ReflectionTestUtils.setField(guard, "configuredWhitelist", "127.0.0.1");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        origin = "http://127.0.0.1:" + server.getAddress().getPort();
        server.createContext("/", exchange -> {
            path.set(exchange.getRequestURI().toString()); auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            ByteArrayOutputStream request = new ByteArrayOutputStream(); byte[] buffer = new byte[1024]; int read;
            while ((read = exchange.getRequestBody().read(buffer)) != -1) request.write(buffer, 0, read);
            body.set(request.toString("UTF-8"));
            byte[] response = (path.get().startsWith("/sim/") ? "{\"data\":{\"usedMb\":97,\"monthlyQuotaMb\":512}}" : "{\"errcode\":0}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream out = exchange.getResponseBody()) { out.write(response); }
        });
        server.start();
    }
    @AfterEach void close() { server.stop(0); TenantContextHolder.clear(); }

    @Test void realNotificationFormatsAndDingSignature() throws Exception {
        IotNotificationChannelMapper mapper = mock(IotNotificationChannelMapper.class);
        IotAlertNotificationService service = new IotAlertNotificationService(mapper, cipher, guard, http, new SmtpAlertSender(guard));
        IotNotificationChannel channel = new IotNotificationChannel(); channel.setId("one"); channel.setTenantId("tenant-A");
        channel.setSecretEncrypted(cipher.encryptSecret("signing-secret")); channel.setEndpointUrl(origin + "/hook?key=demo");
        when(mapper.selectList(any())).thenReturn(Collections.singletonList(channel));
        for (String type : Arrays.asList("WEBHOOK", "DINGTALK", "WECOM")) {
            channel.setChannelType(type);
            Map<String, Object> result = service.notifyChannels("tenant-A", Collections.singletonList(type), "Warning", "hot", Collections.singletonMap("deviceId", "cam-01")).get(0);
            assertEquals(true, result.get("success"), result.toString());
            JSONObject json = JSONUtil.parseObj(body.get());
            if ("WEBHOOK".equals(type)) {
                assertEquals("tenant-A", json.getStr("tenantId")); assertEquals("cam-01", json.getStr("deviceId"));
                assertEquals("hot", json.getStr("message")); assertTrue(json.containsKey("timestamp"));
            } else {
                assertEquals("markdown", json.getStr("msgtype"));
                if ("DINGTALK".equals(type)) {
                    String[] query = path.get().split("&"); assertTrue(query[1].startsWith("timestamp="));
                    Mac mac = Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec("signing-secret".getBytes("UTF-8"), "HmacSHA256"));
                    String expected = Base64.getEncoder().encodeToString(mac.doFinal((query[1].substring(10) + "\nsigning-secret").getBytes("UTF-8")));
                    assertEquals("sign=" + expected, URLDecoder.decode(query[2], "UTF-8")); assertEquals("Warning", json.getJSONObject("markdown").getStr("title"));
                } else assertTrue(json.getJSONObject("markdown").getStr("content").contains("hot"));
            }
        }
        channel.setSecret("plaintext"); String view = new ObjectMapper().writeValueAsString(service.list());
        assertTrue(view.contains("\"hasSecret\":true")); assertFalse(view.contains("plaintext")); assertFalse(view.contains("key=demo"));
        assertFalse(view.contains(channel.getSecretEncrypted()));
        ReflectionTestUtils.setField(guard, "configuredWhitelist", ""); path.set(null);
        assertEquals(false, service.notifyChannels("tenant-A", Collections.singletonList("WECOM"), "no", "no", null).get(0).get("success"));
        assertNull(path.get());
    }

    @Test void authorizedV3CustomEventUsesCorrelationDepthOnce() {
        IotSceneLinkageService scenes = mock(IotSceneLinkageService.class);
        SceneIngressContext context = new SceneIngressContext(scenes);
        AspectJProxyFactory storage = new AspectJProxyFactory(new DelegatingIotTelemetryStore(mock(MysqlIotTelemetryStoreImpl.class), mock(TDengineIotTelemetryStoreImpl.class), "MYSQL"));
        storage.addAspect(context);
        IotDeviceMapper mapper = mock(IotDeviceMapper.class);
        IotDevice camera = new IotDevice(); camera.setTenantId("tenant-A"); camera.setDeviceId("cam-01"); camera.setProductId("camera");
        when(mapper.selectByDeviceIdUnscoped("cam-01")).thenReturn(camera);
        AspectJProxyFactory dispatcher = new AspectJProxyFactory(new VlsMqttV3Dispatcher(mapper, mock(IotDeviceService.class), mock(IotProductService.class),
                mock(IotTslValidator.class), mock(IotShadowService.class), storage.getProxy(), mock(IotCommandService.class), mock(IotRuleEngineService.class)));
        dispatcher.addAspect(context);
        VlsMqttV3Dispatcher runtime = dispatcher.getProxy();
        JSONObject envelope = JSONUtil.parseObj("{protocolVersion:'3.0',deviceId:'cam-01',action:'event.post',sourceMsgId:'scene-test-d2',data:{identifier:'vision_custom',params:{confidence:0.9}}}");
        assertEquals(200, runtime.dispatch(VlsMqttV3Protocol.deviceUpTopic("cam-01"), envelope.toString()).getInt("code").intValue());
        verify(scenes).evaluateAiEvent(eq("tenant-A"), eq("camera"), eq("cam-01"), eq("vision_custom"), anyMap(), eq(2));
        envelope.set("tenantId", "another");
        assertEquals(403, runtime.dispatch(VlsMqttV3Protocol.deviceUpTopic("cam-01"), envelope.toString()).getInt("code").intValue());
        verifyNoMoreInteractions(scenes); assertEquals(0, SceneIngressContext.depth());
    }

    @Test void carrierDrawerCanTestWithoutSaving() {
        VlsSimCarrierConfigMapper mapper = mock(VlsSimCarrierConfigMapper.class);
        SimCarrierConfigService service = new SimCarrierConfigService(mapper, cipher, guard, http);
        Map<String, Object> draft = new LinkedHashMap<>();
        draft.put("endpointTemplate", origin + "/sim/{iccid}"); draft.put("sampleIccid", "8901");
        assertEquals(97L, service.testConfig(draft).get("usedMb")); assertEquals("/sim/8901", path.get());
        verify(mapper, never()).insert(any()); verify(mapper, never()).update(any(), any());
    }

    @Test void unifiedInboxAndMissingSmtpHostHaveExplicitResults() {
        IotNotificationChannelMapper mapper = mock(IotNotificationChannelMapper.class);
        IotAlertNotificationService service = new IotAlertNotificationService(mapper, cipher, guard, http, new SmtpAlertSender(guard));
        IotNotificationChannel channel = new IotNotificationChannel(); channel.setId("local"); channel.setTenantId("tenant-A");
        when(mapper.selectOne(any())).thenReturn(channel);
        channel.setChannelType("UNIFIED_MSG"); assertEquals(true, service.testChannel("local").get("success"));
        verify(mapper).insertInbox(anyLong(), eq("tenant-A"), eq("Channel test"), contains("Test notification"));
        channel.setChannelType("SMTP_EMAIL"); assertEquals("SMTP host missing", service.testChannel("local").get("error"));
        assertNull(path.get());
    }

    @Test void migrationCanReplayWithoutDuplicateTenantGrants() throws Exception {
        java.nio.file.Path file = java.nio.file.Paths.get("../ruoyi-admin/src/main/resources/db/migration/V2_0_0_007__pro_phase4_ecosystem_openapi.sql");
        String migration = new String(java.nio.file.Files.readAllBytes(file), StandardCharsets.UTF_8);
        try (java.sql.Connection db = java.sql.DriverManager.getConnection("jdbc:h2:mem:phase4;MODE=MySQL"); java.sql.Statement sql = db.createStatement()) {
            sql.execute("CREATE TABLE sys_menu(menu_id BIGINT PRIMARY KEY, menu_name VARCHAR, parent_id BIGINT, order_num INT, path VARCHAR, component VARCHAR, is_frame INT, is_cache INT, menu_type VARCHAR, visible VARCHAR, status VARCHAR, perms VARCHAR, icon VARCHAR, create_by VARCHAR, create_time DATETIME)");
            sql.execute("CREATE TABLE sys_role(role_id BIGINT, tenant_id VARCHAR, status VARCHAR, del_flag VARCHAR)");
            sql.execute("CREATE TABLE sys_role_menu(role_id BIGINT, tenant_id VARCHAR, menu_id BIGINT, PRIMARY KEY(role_id, menu_id))");
            sql.execute("INSERT INTO sys_menu(menu_id,perms) VALUES (1,'vls:iot:product:list'),(2,'vls:menu:vlstream:device')");
            sql.execute("INSERT INTO sys_role VALUES (3,'A','0','0'),(4,'B','1','0'),(5,'C','0','0')");
            sql.execute("INSERT INTO sys_role_menu VALUES (3,'A',1),(3,'A',2),(4,'B',1),(5,'C',2)");
            for (int pass = 0; pass < 2; pass++) org.h2.tools.RunScript.execute(db, new StringReader(migration));
            try (java.sql.ResultSet grants = sql.executeQuery("SELECT COUNT(*) FROM sys_role_menu WHERE menu_id IN (930110,930111) AND role_id IN (3,5)")) {
                assertTrue(grants.next()); assertEquals(4, grants.getInt(1));
            }
            try (java.sql.ResultSet grants = sql.executeQuery("SELECT COUNT(*) FROM sys_role_menu WHERE menu_id IN (930110,930111) AND role_id=4")) {
                assertTrue(grants.next()); assertEquals(0, grants.getInt(1));
            }
        }
    }

    @Test void liveCarrierAndDisabledFallback() {
        VlsSimCarrierConfigMapper mapper = mock(VlsSimCarrierConfigMapper.class);
        SimCarrierConfigService configs = new SimCarrierConfigService(mapper, cipher, guard, http);
        HttpSimCarrierProvider provider = new HttpSimCarrierProvider(configs, new ManualMockSimProvider());
        VlsSimCarrierConfig config = new VlsSimCarrierConfig(); config.setId("cfg"); config.setTenantId("tenant-A"); config.setEnabled(1);
        config.setEndpointTemplate(origin + "/sim/usage/{iccid}?carrier={carrier}"); config.setHttpMethod("GET"); config.setTimeoutMs(3000);
        config.setAuthHeaderName("Authorization"); config.setApiKeyEncrypted(cipher.encryptSecret("carrier-key")); config.setProviderName("REAL");
        config.setUsedMbJsonPath("data.usedMb"); config.setQuotaMbJsonPath("data.monthlyQuotaMb"); when(mapper.selectOne(any())).thenReturn(config);
        VlsSimCard card = new VlsSimCard(); card.setIccid("12345"); card.setTenantId("tenant-A"); card.setCarrier("demo");
        SimCarrierProvider.SimUsageSnapshot snapshot = provider.queryUsage(card);
        assertEquals(97, snapshot.getUsedMb()); assertEquals(512, snapshot.getMonthlyQuotaMb()); assertEquals("REAL", snapshot.getProviderCode());
        assertEquals("/sim/usage/12345?carrier=demo", path.get()); assertEquals("carrier-key", auth.get()); verify(mapper).update(isNull(), any());
        config.setHttpMethod("POST"); assertEquals(97, provider.queryUsage(card).getUsedMb()); assertEquals("12345", JSONUtil.parseObj(body.get()).getStr("iccid"));
        config.setUsedMbJsonPath("missing"); assertThrows(RuntimeException.class, () -> provider.queryUsage(card));
        config.setEnabled(0); path.set(null); assertEquals("MANUAL_MOCK", provider.queryUsage(card).getProviderCode()); assertNull(path.get());
        when(mapper.selectOne(any())).thenReturn(null); assertEquals("MANUAL_MOCK", provider.queryUsage(card).getProviderCode()); assertNull(path.get());
    }

    @Test void crossDeviceSceneRequiresIncomingMatchAndClaimsCooldownBeforeActions() {
        IotSceneLinkageMapper rules = mock(IotSceneLinkageMapper.class); IotSceneLinkageLogMapper logs = mock(IotSceneLinkageLogMapper.class);
        IotCommandService commands = mock(IotCommandService.class); IotAlertNotificationService alerts = mock(IotAlertNotificationService.class);
        IotShadowService shadows = mock(IotShadowService.class); IotDeviceMapper devices = mock(IotDeviceMapper.class);
        IotDeviceService registry = mock(IotDeviceService.class);
        IotSceneLinkageService service = new IotSceneLinkageService(rules, logs, new SceneConditions(shadows, devices), commands, alerts, registry);
        IotSceneLinkage rule = new IotSceneLinkage(); rule.setId("rule"); rule.setTenantId("tenant-A"); rule.setEnabled(1); rule.setRevision(1); rule.setTriggerLogic("AND");
        rule.setConditionsJson("[{sourceType:'AI_EVENT', deviceId:'cam-01', identifier:'face_recognition_event',op:'EXISTS'},"
                + "{sourceType:'PROPERTY',deviceId:'temp-01',identifier:'temperature',op:'GT',value:35}]");
        rule.setActionsJson("[{actionType:'DEVICE_COMMAND',targetDeviceId:'fan',serviceIdentifier:'start',params:{}},{actionType:'ALERT_CHANNEL',channelIds:['channel'],title:'hot',content:'alert'}]");
        IotDevice sensor = new IotDevice(); sensor.setDeviceId("temp-01"); when(devices.selectList(any())).thenReturn(Collections.singletonList(sensor));
        when(shadows.getShadow("tenant-A", "temp-01")).thenReturn(Collections.singletonMap("reported", Collections.singletonMap("temperature", 40)));
        when(rules.selectList(any())).thenReturn(Collections.singletonList(rule)); when(rules.claim("rule", "tenant-A", 1)).thenReturn(1, 0);
        IotDeviceCommandLog command = new IotDeviceCommandLog(); command.setStatus("PENDING");
        when(commands.invokeServiceScoped(eq("tenant-A"), eq("fan"), eq("start"), any(), anyString())).thenReturn(command);
        when(alerts.notifyChannels(eq("tenant-A"), eq(Collections.singletonList("channel")), eq("hot"), eq("alert"), any())).thenReturn(Collections.singletonList(Collections.singletonMap("success", true)));
        service.evaluateAiEvent("tenant-A", "camera", "cam-01", "face_recognition_event", null, 4); verifyNoInteractions(rules);
        service.evaluateAiEvent("tenant-A", "camera", "cam-01", "unrelated", null, 0); verifyNoInteractions(commands, alerts);
        for (int attempt = 0; attempt < 2; attempt++) service.evaluateAiEvent("tenant-A", "camera", "cam-01", "face_recognition_event", null, 0);
        verify(commands).invokeServiceScoped(eq("tenant-A"), eq("fan"), eq("start"), any(), endsWith("-d1"));
        verify(alerts).notifyChannels(eq("tenant-A"), anyList(), eq("hot"), eq("alert"), anyMap());
        ArgumentCaptor<IotSceneLinkageLog> capture = ArgumentCaptor.forClass(IotSceneLinkageLog.class); verify(logs).insert(capture.capture());
        assertEquals("SUCCESS", capture.getValue().getStatus()); assertTrue(capture.getValue().getMatchedConditionsJson().contains("temp-01"));
        when(rules.selectOne(any())).thenReturn(rule); when(registry.requireOwnedDevice("cam-01", "tenant-A")).thenReturn(sensor);
        Map<String, Object> sample = new HashMap<>(); sample.put("deviceId", "cam-01"); sample.put("eventIdentifier", "face_recognition_event");
        assertEquals("DRY_RUN", service.simulateTrigger("rule", sample).getStatus()); verifyNoMoreInteractions(commands, alerts);
    }
}
