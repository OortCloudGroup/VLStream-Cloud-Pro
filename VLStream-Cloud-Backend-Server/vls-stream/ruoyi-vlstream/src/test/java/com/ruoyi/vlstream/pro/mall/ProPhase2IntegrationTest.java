package com.ruoyi.vlstream.pro.mall;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.oss.core.OssClient;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.adapter.WvpVideoTraitAdapter;
import com.ruoyi.vlstream.pro.iot.entity.*;
import com.ruoyi.vlstream.pro.iot.mapper.*;
import com.ruoyi.vlstream.pro.iot.service.*;
import com.ruoyi.vlstream.pro.mall.entity.*;
import com.ruoyi.vlstream.pro.mall.mapper.*;
import com.ruoyi.vlstream.pro.mall.service.*;
import com.ruoyi.vlstream.pro.mall.spi.*;
import com.ruoyi.vlstream.test.vlstream.config.WvpVlStreamDeviceProperties;
import com.ruoyi.vlstream.test.vlstream.recording.PlatformRecordingService;
import com.ruoyi.vlstream.test.vlstream.recording.RecordingDeviceAccess;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class ProPhase2IntegrationTest {
    private JdbcTemplate jdbc;
    private HttpServer server;
    private String address;

    @BeforeEach void setup() throws IOException {
        TenantContextHolder.setTenantId("tenant-a");
        ProAuthContext.setTestActor("user-a", "operator", false);
        jdbc = new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false", "sa", ""));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        address = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach void cleanup() {
        server.stop(0);
        jdbc.execute("DROP ALL OBJECTS");
        TenantContextHolder.clear();
        ProAuthContext.clearTestActor();
    }

    private void reply(HttpExchange exchange, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try { exchange.getResponseBody().write(bytes); } finally { exchange.close(); }
    }

    @Test void renewalsAuthorizeChargeAndPersistOnlyOnce() {
        jdbc.execute("CREATE TABLE renewal(biz varchar primary key,mode varchar,cents bigint,payer varchar,remark varchar)");
        VlsDeviceEntitlementMapper ents = mock(VlsDeviceEntitlementMapper.class);
        VlsDeviceEntitlement ent = new VlsDeviceEntitlement();
        ent.setId("ent-1"); ent.setSkuCode("storage"); ent.setCategory("CLOUD_STORAGE"); ent.setPlanLabel("云存储");
        Date original = new Date(System.currentTimeMillis() + 1000000L); ent.setExpiresAt(original);
        when(ents.selectOne(any())).thenReturn(ent);
        DeviceEntitlementService service = new DeviceEntitlementService(ents, mock(VlsMallPolicyConfigMapper.class), jdbc);
        VlsServiceCatalogMapper catalog = mock(VlsServiceCatalogMapper.class);
        VlsSubscriptionOrderMapper orders = mock(VlsSubscriptionOrderMapper.class);
        MallOortCloudBillingService billing = mock(MallOortCloudBillingService.class);
        ReflectionTestUtils.setField(service,"catalogMapper",catalog); ReflectionTestUtils.setField(service,"orderMapper",orders);
        VlsServiceCatalog sku = new VlsServiceCatalog(); sku.setPriceCents(100L); when(catalog.selectOne(any())).thenReturn(sku);
        AtomicReference<VlsSubscriptionOrder> saved = new AtomicReference<>();
        when(orders.insert(any())).thenAnswer(invocation -> {
            VlsSubscriptionOrder row = invocation.getArgument(0); saved.set(row);
            return jdbc.update("INSERT INTO renewal VALUES(?,?,?,?,?)",row.getBillingBusinessId(),row.getGrantMode(),
                    row.getAmountCents(),row.getPayerPlatformUserId(),row.getRemark());
        });
        assertEquals(400, assertThrows(ServiceException.class, () -> service.renew("ent-1",31,"FREE_TRIAL","bad")).getCode().intValue());
        assertEquals(403, assertThrows(ServiceException.class, () -> service.renew("ent-1",31,"ADMIN_GRANT","grant")).getCode().intValue());
        assertEquals(503, assertThrows(ServiceException.class, () -> service.renew("ent-1",31)).getCode().intValue());
        assertEquals(original, ent.getExpiresAt()); verify(ents,never()).updateById(any());
        ReflectionTestUtils.setField(service,"mallBillingService",billing);
        when(billing.charge("paid",200,"VLStream云存储续费:云存储")).thenReturn(new MallOortCloudBillingService.ChargeReceipt("12","11","2","72","v1"));
        service.renew("ent-1",31,null,"paid");
        assertEquals("72",jdbc.queryForObject("SELECT payer FROM renewal WHERE biz='paid' AND cents=200",String.class));
        assertEquals("ACTIVE",ent.getStatus()); assertEquals(original.getTime() + 31 * 86400000L, ent.getExpiresAt().getTime());
        when(orders.selectOne(any())).thenReturn(saved.get());
        service.renew("ent-1",31,null,"paid"); verify(ents,times(1)).updateById(any());
        assertEquals(409,assertThrows(ServiceException.class, () -> service.renew("ent-1",1,null,"paid")).getCode().intValue());
        when(orders.selectOne(any())).thenReturn(null);
        ProAuthContext.setTestActor("admin", "admin", true); service.renew("ent-1",30,"ADMIN_GRANT","grant");
        assertEquals(0L,jdbc.queryForObject("SELECT cents FROM renewal WHERE mode='ADMIN_GRANT'",Long.class).longValue());
        verify(billing,times(1)).charge(anyString(),anyLong(),anyString());
    }

    @Test void enrollmentMergesTenantSourcesAndRemainsIdempotent() {
        jdbc.execute("CREATE TABLE vls_mqtt_device_stream(id bigint,tenant_id varchar,device_row_id bigint,source_url varchar,is_deleted int,available int,is_default int)");
        jdbc.execute("CREATE TABLE vls_mqtt_device(id bigint,tenant_id varchar,device_id varchar,device_name varchar,online int,is_deleted int)");
        jdbc.execute("INSERT INTO vls_mqtt_device VALUES(1,'tenant-a','cam-a','Camera',1,0),(2,'tenant-b','cam-b','Other',1,0),(3,'000000','official','Other',1,0)");
        jdbc.execute("CREATE TABLE vls_platform_record_source(device_row_id varchar,tenant_id varchar,protocol varchar,stream_id varchar,source_json varchar)");
        jdbc.update("INSERT INTO vls_platform_record_source VALUES('12','tenant-a','VLSTREAM','1',?)", "{\"deviceId\":\"record-only\",\"url\":\"rtsp://camera/test\"}");
        AtomicReference<String> token = new AtomicReference<>();
        server.createContext("/video/device/list", exchange -> {
            token.set(exchange.getRequestHeaders().getFirst("X-VLStream-Token"));
            reply(exchange, "{\"data\":{\"rows\":[{\"deviceId\":\"cam-a\",\"id\":11,\"protocol\":\"VLSTREAM\"},{\"deviceId\":\"remote\",\"id\":13,\"protocol\":\"VLSTREAM\"},{\"deviceId\":\"wrong\",\"tenantId\":\"tenant-b\",\"protocol\":\"VLSTREAM\"}],\"total\":3}}");
        });
        IotProductMapper products = mock(IotProductMapper.class);
        IotProduct camera = new IotProduct(); camera.setId("product"); camera.setProductKey("VLS-AI-IPC-A");
        IotProduct template = new IotProduct(); template.setId("official"); template.setProductKey("VLS-AI-IPC"); template.setTenantId("000000");
        when(products.selectOne(any())).thenReturn(null, camera);
        when(products.selectVisibleTemplates("tenant-a")).thenReturn(Collections.singletonList(template));
        IotProductService clones = mock(IotProductService.class);
        when(clones.cloneFromTemplate(eq("official"), anyString())).thenReturn(camera);
        IotDeviceMapper devices = mock(IotDeviceMapper.class);
        Map<String,IotDevice> saved = new HashMap<>();
        when(devices.selectByDeviceIdUnscoped(anyString())).thenAnswer(inv -> saved.get(inv.getArgument(0)));
        when(devices.insert(any())).thenAnswer(inv -> { IotDevice device = inv.getArgument(0); saved.put(device.getDeviceId(),device); return 1; });
        IotDeviceShadowMapper shadows = mock(IotDeviceShadowMapper.class);
        WvpVlStreamDeviceProperties wvp = new WvpVlStreamDeviceProperties(); wvp.setBaseUrl(address);
        WvpCameraEnrollmentService enrollment = new WvpCameraEnrollmentService(devices, shadows, products, clones, wvp, jdbc);
        assertEquals(3, enrollment.sync(null, null, "fixture").get("createdCount"));
        assertEquals("fixture", token.get());
        assertEquals(new HashSet<>(Arrays.asList("cam-a","record-only","remote")), saved.keySet());
        assertTrue(saved.get("cam-a").getExternalAdapterRefJson().contains("\"wvpRowId\":\"11\""));
        assertEquals(3, enrollment.sync(null,null,"fixture").get("updatedCount"));
        verify(shadows,times(3)).insert(any());
        server.removeContext("/video/device/list");
        assertEquals(2, enrollment.sync(null,null,(String) null).get("syncedCount"));
    }

    @Test void zlmLifecycleUsesTaskScopedMediaAndPersistsFailures() {
        IotVideoRestreamTaskMapper tasks = mock(IotVideoRestreamTaskMapper.class);
        WvpVideoTraitAdapter adapter = new WvpVideoTraitAdapter(mock(IotProductService.class),tasks);
        ReflectionTestUtils.setField(adapter,"baseUrl",address);
        ReflectionTestUtils.setField(adapter,"secret","test-secret");
        ReflectionTestUtils.setField(adapter,"vhost","vh");
        ReflectionTestUtils.setField(adapter,"app","live");
        IotVideoRestreamTask task = new IotVideoRestreamTask(); task.setId("task"); task.setTargetRtmpUrl("rtmp://sink/live?foo=1&bar=2");
        when(tasks.selectOne(any())).thenReturn(task);
        assertEquals(400, assertThrows(ServiceException.class, () -> adapter.startRestreamTask("product","task")).getCode().intValue());
        AtomicBoolean pulled = new AtomicBoolean(false), online = new AtomicBoolean(true), allowStop = new AtomicBoolean(false);
        AtomicReference<String> destination = new AtomicReference<>();
        server.createContext("/index/api/", exchange -> {
            String api = exchange.getRequestURI().getPath().substring(11);
            Map<String,String> query = new HashMap<>();
            for (String part : exchange.getRequestURI().getRawQuery().split("&")) {
                String[] pair = part.split("=",2); query.put(pair[0], URLDecoder.decode(pair[1], "UTF-8"));
            }
            String result = "{\"code\":0}";
            if (!"test-secret".equals(query.get("secret"))) result = "{\"code\":-1}";
            else if ("addStreamPusherProxy".equals(api)) {
                destination.set(query.get("dst_url")); result = pulled.get() ? "{\"code\":0,\"data\":{\"key\":\"key/1\"}}" : "{\"code\":-1,\"msg\":\"stream not found\"}";
            } else if ("addStreamProxy".equals(api)) pulled.set("rtsp://camera/live".equals(query.get("url")));
            else if ("getMediaList".equals(api)) result = online.get() ? "{\"code\":0,\"data\":[{\"app\":\"live\",\"vhost\":\"vh\",\"stream\":\"task\"}]}" : "{\"code\":0,\"data\":[]}";
            else if ("delStreamPusherProxy".equals(api)) result = allowStop.get() && "key/1".equals(query.get("key")) ? result : "{\"code\":-1,\"msg\":\"stop failed\"}";
            reply(exchange,result);
        });
        task.setSourceStreamUrl("rtsp://camera/live");
        assertEquals("PUSHING",adapter.startRestreamTask("product","task").getStatus());
        assertEquals(task.getTargetRtmpUrl(),destination.get());
        assertEquals("key/1",task.getZlmProxyKey());
        assertEquals("PUSHING",adapter.syncRestreamStatus("product","task").getStatus());
        online.set(false);
        assertEquals("ERROR",adapter.syncRestreamStatus("product","task").getStatus());
        assertNotNull(task.getLastError());
        assertEquals("ERROR",adapter.stopRestreamTask("product","task").getStatus());
        assertEquals("key/1",task.getZlmProxyKey());
        allowStop.set(true);
        assertEquals("STOPPED",adapter.stopRestreamTask("product","task").getStatus());
        assertNull(task.getZlmProxyKey()); assertNull(task.getLastError()); assertNotNull(task.getLastSyncedAt());
        verify(tasks,times(5)).updateById(task);
    }

    @Test void tenantPolicyOverridesYamlAndGatesRecordingRetention() {
        jdbc.execute("CREATE TABLE vls_mall_policy_config(tenant_id varchar PRIMARY KEY,enforce_recording_entitlement int,enforce_retention_limit int,auto_oss_archive int,updated_by varchar)");
        jdbc.execute("CREATE TABLE vls_platform_record_source(id varchar,tenant_id varchar,protocol varchar,device_row_id varchar,retention_days int,updated_at timestamp)");
        jdbc.execute("INSERT INTO vls_platform_record_source VALUES('source','tenant-a','VLSTREAM','11',7,NULL)");
        VlsMallPolicyConfigMapper policyMapper = mock(VlsMallPolicyConfigMapper.class);
        when(policyMapper.selectById(anyString())).thenAnswer(inv -> jdbc.query("SELECT * FROM vls_mall_policy_config WHERE tenant_id=?",
                new BeanPropertyRowMapper<>(VlsMallPolicyConfig.class), (String)inv.getArgument(0)).stream().findFirst().orElse(null));
        VlsDeviceEntitlementMapper plans = mock(VlsDeviceEntitlementMapper.class);
        DeviceEntitlementService gates = new DeviceEntitlementService(plans, policyMapper, jdbc);
        ReflectionTestUtils.setField(gates,"enforceRecordingEntitlement",true);
        assertThrows(ServiceException.class,() -> gates.enforceCloudStorageEntitlement("tenant-a","11"));
        gates.updateGatePolicy(0,1,0);
        gates.enforceCloudStorageEntitlement("tenant-a","11");
        assertThrows(ServiceException.class,() -> gates.enforceCloudStorageEntitlement("tenant-b","11"));
        assertEquals(1,gates.updateGatePolicy(1,1,0).getEnforceRecordingEntitlement().intValue());
        VlsDeviceEntitlement plan = new VlsDeviceEntitlement(); plan.setRetentionDays(7); plan.setStatus("ACTIVE");
        when(plans.selectActiveForDevice("tenant-a","CLOUD_STORAGE","11")).thenReturn(plan);
        PlatformRecordingService recordings = new PlatformRecordingService(jdbc,new ObjectMapper(),null,mock(RecordingDeviceAccess.class));
        ReflectionTestUtils.setField(recordings,"entitlementService",gates);
        assertEquals(403, assertThrows(ServiceException.class, () -> recordings.retention("source",30)).getCode().intValue());
        assertEquals(403, assertThrows(ServiceException.class, () -> recordings.retention("source",0)).getCode().intValue());
        assertEquals(7,jdbc.queryForObject("SELECT retention_days FROM vls_platform_record_source",Integer.class).intValue());
        jdbc.execute("CREATE TABLE vls_service_catalog(sku_code varchar,category varchar,spec_json varchar)");
        jdbc.update("INSERT INTO vls_service_catalog VALUES('retention','CLOUD_STORAGE',?)", "{\"retentionDays\":30}");
        plan.setRetentionDays(null); plan.setSkuCode("retention");
        recordings.retention("source",30);
        assertEquals(30,jdbc.queryForObject("SELECT retention_days FROM vls_platform_record_source",Integer.class).intValue());
    }

    @Test void archiveTracksUploadsMissingFilesAndRetriesWithoutCrossTenantReads() throws Exception {
        jdbc.execute("CREATE TABLE vls_platform_record_source(id varchar,tenant_id varchar,device_row_id varchar)");
        jdbc.execute("CREATE TABLE vls_platform_record_segment(id varchar,source_id varchar,end_ms bigint)");
        jdbc.execute("CREATE TABLE vls_recording_oss_archive(tenant_id varchar,segment_id varchar,status varchar,create_time timestamp DEFAULT CURRENT_TIMESTAMP)");
        jdbc.execute("INSERT INTO vls_platform_record_source VALUES('source','tenant-a','11'),('other','tenant-b','22')");
        jdbc.execute("INSERT INTO vls_platform_record_segment VALUES('present','source',3),('absent','source',2),('private','other',1)");
        VlsRecordingOssArchiveMapper logs = mock(VlsRecordingOssArchiveMapper.class);
        when(logs.insert(any())).thenAnswer(inv -> { VlsRecordingOssArchive row=inv.getArgument(0);
            return jdbc.update("INSERT INTO vls_recording_oss_archive(tenant_id,segment_id,status) VALUES(?,?,?)",row.getTenantId(),row.getSegmentId(),row.getStatus()); });
        OssClient storage = mock(OssClient.class);
        when(storage.getConfigKey()).thenReturn("test-bucket");
        CloudStorageOssArchiveService service = new CloudStorageOssArchiveService(jdbc,logs) {
            @Override protected OssClient storage() { return storage; }
        };
        Path fixtures = Paths.get("..","codex").toAbsolutePath().normalize();
        Files.createDirectories(fixtures);
        Path root = Files.createTempDirectory(fixtures,"archive-test-");
        Path folder = Files.createDirectory(root.resolve("source"));
        Path file = folder.resolve("present.mp4");
        try {
            Files.write(file,new byte[]{1,2,3});
            ReflectionTestUtils.setField(service,"directory",root.toString());
            List<VlsRecordingOssArchive> results = service.runArchiveScan();
            assertEquals(2, results.size());
            assertEquals("ARCHIVED", results.get(0).getStatus());
            assertEquals("test-bucket", results.get(0).getOssConfigKey());
            String key = "tenant/tenant-a/recordings/source/present.mp4";
            assertEquals(key,results.get(0).getOssObjectKey());
            assertEquals("SKIPPED_NO_LOCAL_FILE",results.get(1).getStatus());
            assertNull(results.get(1).getArchivedAt());
            assertEquals(1,service.runArchiveScan().size());
            verify(storage).uploadFile(file.toFile(),key,"video/mp4");
        } finally { Files.deleteIfExists(file); Files.deleteIfExists(folder); Files.deleteIfExists(root); }
    }

    @Test void smartServicesRecordCommandReceiptsAndDistinguishGpuBinding() {
        DefaultSmartServiceProvisioner service = new DefaultSmartServiceProvisioner();
        IotDeviceMapper devices = mock(IotDeviceMapper.class);
        IotCommandService commands = mock(IotCommandService.class);
        ReflectionTestUtils.setField(service,"devices",devices);
        ReflectionTestUtils.setField(service,"commands",commands);
        ReflectionTestUtils.setField(service,"jdbc",jdbc);
        VlsSmartServiceBinding binding = new VlsSmartServiceBinding();
        binding.setTenantId("tenant-a"); binding.setDeviceId("device"); binding.setRoiPolygonsJson("[[[0,0],[1,0],[1,1]]]");
        VlsServiceCatalog sku = new VlsServiceCatalog(); sku.setSkuCode("test"); sku.setRouteMode("EDGE_OM"); sku.setSpecJson("{\"requiresRoi\":true}");
        IotDevice device = new IotDevice(); device.setTenantId("tenant-a"); device.setOnlineStatus("ONLINE");
        when(devices.selectByDeviceIdUnscoped("device")).thenReturn(device);
        IotDeviceCommandLog receipt = new IotDeviceCommandLog(); receipt.setId("command-1"); receipt.setStatus("DISPATCHED");
        when(commands.invokeService(eq("device"),eq("deploy_smart_service"),anyMap(),anyString())).thenReturn(receipt);
        SmartServiceProvisioner.ProvisionResult result = service.provision(binding,sku);
        assertEquals("DISPATCHED",result.getDispatchStatus()); assertEquals("command-1",result.getExternalProvisionRef());
        sku.setRouteMode("EDGE_EVENT"); receipt.setId("shadow-command");
        when(commands.setDesiredProperties(eq("device"), anyMap(), anyString())).thenReturn(receipt);
        assertEquals("PROVISIONED",service.provision(binding,sku).getDispatchStatus());
        device.setOnlineStatus("OFFLINE");
        result=service.provision(binding,sku);
        assertEquals("QUEUED_OFFLINE",result.getDispatchStatus()); assertEquals("shadow-command",result.getExternalProvisionRef());
        sku.setRouteMode("CLOUD_AI"); sku.setSkuCode("SS-CROWD-COUNT");
        ReflectionTestUtils.setField(service,"jdbc",mock(JdbcTemplate.class));
        result=service.provision(binding,sku);
        assertEquals("PENDING_GPU_BINDING",result.getDispatchStatus()); assertEquals("cloud:SS-CROWD-COUNT:device",result.getExternalProvisionRef());
        binding.setRoiPolygonsJson("[[[2,0]]]");
        assertEquals(400,assertThrows(ServiceException.class,()->service.provision(binding,sku)).getCode().intValue());
    }
}
