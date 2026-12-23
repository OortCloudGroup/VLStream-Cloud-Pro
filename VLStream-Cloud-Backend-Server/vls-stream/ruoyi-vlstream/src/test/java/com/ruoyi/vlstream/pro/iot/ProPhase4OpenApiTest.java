package com.ruoyi.vlstream.pro.iot;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.openapi.*;
import com.ruoyi.vlstream.pro.iot.openapi.mapper.*;
import com.ruoyi.vlstream.pro.iot.service.*;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import net.sf.jsqlparser.expression.StringValue;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.LocalCacheScope;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Tag("dev")
class ProPhase4OpenApiTest {
    private static final String DEVICES = "/open/v1/iot/devices", COMMAND = DEVICES + "/dev-1/commands";
    private static final String TENANT = "tenant-A", PRIOR = "unrelated-tenant";
    private static final String JSON = "{ \"serviceIdentifier\": \"probe\", \"params\": {\"label\": \"温度\"} }";
    private MockMvc mvc;
    private SqlSession session;
    private java.sql.Connection databaseLifetime;
    private JdbcTemplate db;
    private IotOpenApiService admin;
    private IotCommandService commands;
    private String key, secret, appId;

    @BeforeEach void setup() throws Exception {
        JdbcDataSource source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
        databaseLifetime = source.getConnection();
        db = new JdbcTemplate(source);
        Path migrations = Paths.get("../ruoyi-admin/src/main/resources/db/migration");
        if (!Files.isDirectory(migrations)) migrations = Paths.get("ruoyi-admin/src/main/resources/db/migration");
        String schema = new String(Files.readAllBytes(migrations.resolve("V2_0_0_007__pro_phase4_ecosystem_openapi.sql")), StandardCharsets.UTF_8);
        for (String table : Arrays.asList("iot_open_api_app", "iot_open_api_audit_log")) {
            int start = schema.indexOf("CREATE TABLE IF NOT EXISTS " + table + " (");
            db.execute(schema.substring(start, schema.indexOf(") ENGINE=", start) + 1));
        }
        // V2_0_0_018 adds the product subscription column; this schema is built from V2_0_0_007 alone.
        db.execute("ALTER TABLE iot_open_api_app ADD COLUMN subscribed_product_ids_json TEXT NULL");
        MybatisConfiguration cfg = new MybatisConfiguration(new Environment("test", new JdbcTransactionFactory(), source));
        cfg.setMapUnderscoreToCamelCase(true);
        cfg.setLocalCacheScope(LocalCacheScope.STATEMENT);
        MybatisPlusInterceptor plugins = new MybatisPlusInterceptor();
        plugins.addInnerInterceptor(new TenantLineInnerInterceptor(() -> new StringValue(
            Optional.ofNullable(TenantContextHolder.getTenantId()).orElse("no-session"))));
        cfg.addInterceptor(plugins);
        cfg.addMapper(IotOpenApiAppMapper.class); cfg.addMapper(IotOpenApiAuditLogMapper.class);
        session = new MybatisSqlSessionFactoryBuilder().build(cfg).openSession(true);
        IotOpenApiAppMapper apps = session.getMapper(IotOpenApiAppMapper.class);
        IotOpenApiAuditLogMapper logs = session.getMapper(IotOpenApiAuditLogMapper.class);
        IotRouteSecretCipher cipher = new IotRouteSecretCipher();
        OpenApiGuard guard = new OpenApiGuard(apps, logs, cipher);
        IotDeviceMapper devices = mock(IotDeviceMapper.class);
        when(devices.selectList(any())).thenAnswer(invocation -> {
            assertEquals(TENANT, TenantContextHolder.getTenantId());
            return Collections.emptyList();
        });
        commands = mock(IotCommandService.class);
        // Endpoints resolve the owned device before checking the app's product subscriptions.
        IotDeviceService deviceService = mock(IotDeviceService.class);
        IotDevice owned = new IotDevice(); owned.setDeviceId("dev-1"); owned.setTenantId(TENANT); owned.setProductId("prod-1");
        when(deviceService.requireOwnedDevice("dev-1", TENANT)).thenReturn(owned);
        IotOpenApiV1Controller endpoints = new IotOpenApiV1Controller(mock(IotProductMapper.class), devices,
            deviceService, mock(IotShadowService.class), mock(IotTelemetryStore.class), commands);
        admin = new IotOpenApiService(apps, logs, cipher, new OpenApiLiveTest(guard, cipher, endpoints, new ObjectMapper(), new MockHttpServletRequest()));
        mvc = MockMvcBuilders.standaloneSetup(endpoints).addFilters(new IotOpenApiBodyCachingFilter())
            .addInterceptors(new IotOpenApiAuthInterceptor(guard)).build();
        TenantContextHolder.setTenantId(TENANT);
        ProAuthContext.setTestActor("admin", "owner", false);
        IotOpenApiService.CreateAppRequest create = new IotOpenApiService.CreateAppRequest();
        create.appName = "Integration"; create.scopesJson = "[\"iot:device:read\",\"iot:command:write\"]";
        Map<String,Object> issued = admin.createApp(create);
        Map<?,?> app = (Map<?,?>)issued.get("app");
        secret = (String)issued.get("rawSecret"); key = (String)app.get("appKey"); appId = (String)app.get("id");
        TenantContextHolder.setTenantId(PRIOR);
    }

    @AfterEach void close() throws Exception {
        TenantContextHolder.clear(); ProAuthContext.clearTestActor();
        if (session != null) session.close();
        if (databaseLifetime != null) databaseLifetime.close();
    }

    @Test void getWithoutSessionPersistsUsageAndAudit() throws Exception {
        TenantContextHolder.clear();
        mvc.perform(signed("GET", DEVICES, "", now(), nonce()).param("status", "ONLINE"))
            .andExpect(status().isOk()).andExpect(content().json("[]"));
        assertNull(TenantContextHolder.getTenantId());
        assertEquals(1, count("iot_open_api_app WHERE call_count=1 AND last_used_at IS NOT NULL"));
        assertEquals(1, count("iot_open_api_audit_log WHERE tenant_id='tenant-A' AND response_status=200"));
    }

    @Test void jsonBodyVerifiedAndStillReadableByController() throws Exception {
        when(commands.invokeServiceScoped(TENANT, "dev-1", "probe", Collections.singletonMap("label", "温度"), null))
            .thenReturn(new IotDeviceCommandLog());
        mvc.perform(signed("POST", COMMAND, JSON, String.valueOf(System.currentTimeMillis()), nonce())).andExpect(status().isOk());
        verify(commands).invokeServiceScoped(TENANT, "dev-1", "probe", Collections.singletonMap("label", "温度"), null);
        assertEquals(PRIOR, TenantContextHolder.getTenantId());
    }

    @Test void alteredBodyRejectedAndAudited() throws Exception {
        mvc.perform(signed("POST", COMMAND, JSON, now(), nonce()).content("{}")) .andExpect(status().isUnauthorized());
        verifyNoInteractions(commands);
        assertEquals(1, count("iot_open_api_audit_log WHERE response_status=401"));
        assertEquals(PRIOR, TenantContextHolder.getTenantId());
    }

    @Test void expiredAndFutureTimestampsRejected() throws Exception {
        for (int offset : new int[] {-360, 360}) mvc.perform(signed("GET", DEVICES, "", String.valueOf(System.currentTimeMillis()/1000 + offset), nonce()))
            .andExpect(status().isUnauthorized());
        assertEquals(2, count("iot_open_api_audit_log WHERE response_status=401"));
    }

    @Test void replayDeniedAfterFirstSuccess() throws Exception {
        MockHttpServletRequestBuilder same = signed("GET", DEVICES, "", now(), nonce());
        mvc.perform(same).andExpect(status().isOk());
        mvc.perform(same).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("Nonce replayed"));
        assertEquals(1, count("iot_open_api_app WHERE call_count=1"));
    }

    @Test void missingScopeAndUnlistedIpAreForbidden() throws Exception {
        mvc.perform(signed("GET", "/open/v1/iot/products", "", now(), nonce())).andExpect(status().isForbidden());
        db.update("UPDATE iot_open_api_app SET ip_allowlist_json=?", "[\"10.0.0.1\"]");
        mvc.perform(signed("GET", DEVICES, "", now(), nonce()).header("X-Forwarded-For", "10.0.0.1")).andExpect(status().isForbidden());
        assertEquals(2, count("iot_open_api_audit_log WHERE response_status=403"));
    }

    @Test void thirdRequestInWindowIsRateLimited() throws Exception {
        db.update("UPDATE iot_open_api_app SET rate_limit_qps=2");
        for (int expected : new int[]{200, 200, 429}) mvc.perform(signed("GET", DEVICES, "", now(), nonce())).andExpect(status().is(expected));
        assertEquals(1, count("iot_open_api_audit_log WHERE response_status=429"));
    }

    @Test void unknownOrDisabledAppAndMissingHeadersAreAudited() throws Exception {
        mvc.perform(request(HttpMethod.GET, DEVICES)).andExpect(status().isUnauthorized());
        db.update("UPDATE iot_open_api_app SET enabled=0");
        mvc.perform(signed("GET", DEVICES, "", now(), nonce())).andExpect(status().isUnauthorized());
        key = "unknown";
        mvc.perform(signed("GET", DEVICES, "", now(), nonce())).andExpect(status().isUnauthorized());
        assertEquals(3, count("iot_open_api_audit_log WHERE response_status=401"));
    }

    @Test void rotationIsolationMaskingAndSoftDelete() throws Exception {
        assertTrue(admin.listApps().isEmpty());
        assertThrows(ServiceException.class, () -> admin.rotateSecret(appId));
        assertThrows(ServiceException.class, () -> admin.deleteApp(appId));
        TenantContextHolder.setTenantId(TENANT);
        Map<String,Object> view = admin.listApps().get(0);
        assertFalse(view.containsKey("appSecretEncrypted")); assertFalse(view.containsValue(secret));
        assertEquals("vls_sec_****" + secret.substring(secret.length()-4), view.get("appSecretMasked"));
        assertNotEquals(secret, db.queryForObject("SELECT app_secret_encrypted FROM iot_open_api_app", String.class));
        String rotated = (String) admin.rotateSecret(appId).get("rawSecret");
        mvc.perform(signed("GET", DEVICES, "", now(), nonce())).andExpect(status().isUnauthorized());
        secret = rotated;
        mvc.perform(signed("GET", DEVICES, "", now(), nonce())).andExpect(status().isOk());
        admin.deleteApp(appId);
        mvc.perform(signed("GET", DEVICES, "", now(), nonce())).andExpect(status().isUnauthorized());
        assertEquals(1, count("iot_open_api_app WHERE del_flag='1'"));
    }

    @Test void consoleRunsGuardAndReturnsActualSignatureAndStatus() throws Exception {
        TenantContextHolder.setTenantId(TENANT);
        IotOpenApiService.LiveTestRequest input = new IotOpenApiService.LiveTestRequest();
        input.method="GET"; input.path=DEVICES + "?nodeType=DEVICE";
        Map<String,Object> result = admin.executeLiveSelfTest(appId, input);
        assertEquals(200, result.get("statusCode")); assertEquals(Collections.emptyList(), result.get("response"));
        Map<?,?> headers = (Map<?,?>)result.get("headers");
        assertEquals(sign("GET", DEVICES, "", (String)headers.get("X-Vls-Timestamp"), (String)headers.get("X-Vls-Nonce")), headers.get("X-Vls-Signature"));
        input.path="/open/v1/iot/products";
        assertEquals(403, admin.executeLiveSelfTest(appId,input).get("statusCode"));
        assertEquals(2, admin.listAuditLogs(key, 10).size());
        TenantContextHolder.setTenantId(PRIOR);
        assertTrue(admin.listAuditLogs(key, 10).isEmpty());
    }

    private MockHttpServletRequestBuilder signed(String method, String path, String body, String timestamp, String nonce) throws Exception {
        return request(HttpMethod.valueOf(method), path).contentType("application/json").content(body.getBytes(StandardCharsets.UTF_8))
            .header("X-Vls-App-Key", key).header("X-Vls-Timestamp", timestamp).header("X-Vls-Nonce", nonce)
            .header("X-Vls-Signature", sign(method, path, body, timestamp, nonce));
    }
    private String sign(String method, String path, String body, String timestamp, String nonce) throws Exception {
        String hash = hex(MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8)));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return hex(mac.doFinal(String.join("\n", method, path, timestamp, nonce, hash).getBytes(StandardCharsets.UTF_8)));
    }
    private static String hex(byte[] bytes) { return javax.xml.bind.DatatypeConverter.printHexBinary(bytes).toLowerCase(Locale.ROOT); }
    private int count(String tableAndPredicate) { return db.queryForObject("SELECT COUNT(*) FROM " + tableAndPredicate, Integer.class); }
    private static String now() { return Long.toString(System.currentTimeMillis()/1000); }
    private static String nonce() { return UUID.randomUUID().toString(); }
}
