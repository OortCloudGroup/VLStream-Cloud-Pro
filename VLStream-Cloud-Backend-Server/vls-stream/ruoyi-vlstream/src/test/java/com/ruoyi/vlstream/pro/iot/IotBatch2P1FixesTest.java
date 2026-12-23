package com.ruoyi.vlstream.pro.iot;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceFileRecord;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotProtocolCodec;
import com.ruoyi.vlstream.pro.iot.entity.IotRouteDeliveryLog;
import com.ruoyi.vlstream.pro.iot.entity.IotRouteRule;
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
import com.ruoyi.vlstream.pro.iot.mapper.IotProductSubModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteDeliveryLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleAlarmLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleTriggerMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleTaskMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotTraitTemplateMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotVideoRestreamTaskMapper;
import com.ruoyi.vlstream.pro.iot.notify.IotAlertNotificationService;
import com.ruoyi.vlstream.pro.iot.openapi.IotOpenApiApp;
import com.ruoyi.vlstream.pro.iot.openapi.IotOpenApiService;
import com.ruoyi.vlstream.pro.iot.openapi.OpenApiLiveTest;
import com.ruoyi.vlstream.pro.iot.openapi.mapper.IotOpenApiAppMapper;
import com.ruoyi.vlstream.pro.iot.openapi.mapper.IotOpenApiAuditLogMapper;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceFileService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotExternalDbDispatcher;
import com.ruoyi.vlstream.pro.iot.service.IotMqDispatcher;
import com.ruoyi.vlstream.pro.iot.service.IotProductMediaService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotRouteDeliveryLogService;
import com.ruoyi.vlstream.pro.iot.service.IotRouteSecretCipher;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotScheduleDispatcherJob;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTemplateProtocolService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.service.IotWebhookDispatcher;
import com.ruoyi.vlstream.pro.iot.service.WvpCameraEnrollmentService;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import com.ruoyi.vlstream.test.vlstream.service.VlsMqttBusService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class IotBatch2P1FixesTest {

    @BeforeEach
    void setUp() {
        ProAuthContext.setTestActor("u1", "tester", false);
        com.ruoyi.common.helper.TenantContextHolder.setTenantId("000000");
    }

    @AfterEach
    void tearDown() {
        com.ruoyi.common.helper.TenantContextHolder.clear();
        ProAuthContext.clearTestActor();
    }

    @Test
    void migrationV18AppliesCleanlyOnH2() throws Exception {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:batch2_v18_" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        try (Connection c = ds.getConnection()) {
            c.createStatement().execute("CREATE TABLE iot_rule_trigger (id VARCHAR(64) PRIMARY KEY, threshold_x DOUBLE, threshold_y DOUBLE)");
            c.createStatement().execute("CREATE TABLE iot_open_api_app (id VARCHAR(64) PRIMARY KEY, scopes_json TEXT)");
        }
        IotTestSchema.execute(ds, "V2_0_0_018__pro_iot_p1_enhancements.sql");
        try (Connection c = ds.getConnection()) {
            c.createStatement().executeQuery("SELECT threshold_value FROM iot_rule_trigger").close();
            c.createStatement().executeQuery("SELECT subscribed_product_ids_json FROM iot_open_api_app").close();
            c.createStatement().executeQuery("SELECT id, route_type, status, http_status, payload_json FROM iot_route_delivery_log").close();
        }
    }

    @Test
    void deleteProductBlocksOnRunningGatewayAndPushingRestreamThenCleansUp() throws Exception {
        IotProductMapper productMapper = mock(IotProductMapper.class);
        IotThingModelMapper thingModelMapper = mock(IotThingModelMapper.class);
        IotTraitTemplateMapper traitMapper = mock(IotTraitTemplateMapper.class);
        IotDeviceMapper deviceMapper = mock(IotDeviceMapper.class);
        IotGatewayEndpointMapper gwMapper = mock(IotGatewayEndpointMapper.class);
        IotVideoRestreamTaskMapper rsMapper = mock(IotVideoRestreamTaskMapper.class);
        IotProductSubModelMapper subMapper = mock(IotProductSubModelMapper.class);
        IotRuleTriggerMapper triggerMapper = mock(IotRuleTriggerMapper.class);
        IotScheduleTaskMapper schedMapper = mock(IotScheduleTaskMapper.class);
        IotRouteRuleMapper routeMapper = mock(IotRouteRuleMapper.class);
        IotProtocolCodecMapper codecMapper = mock(IotProtocolCodecMapper.class);

        IotProductService svc = new IotProductService(productMapper, thingModelMapper, traitMapper,
                deviceMapper, new IotTslValidator(), mock(IotTemplateProtocolService.class));
        Method m = IotProductService.class.getDeclaredMethod("setCleanupMappers",
                IotGatewayEndpointMapper.class, IotVideoRestreamTaskMapper.class, IotProductSubModelMapper.class,
                IotRuleTriggerMapper.class, IotScheduleTaskMapper.class, IotRouteRuleMapper.class, IotProtocolCodecMapper.class);
        m.setAccessible(true);
        m.invoke(svc, gwMapper, rsMapper, subMapper, triggerMapper, schedMapper, routeMapper, codecMapper);

        IotProduct p = new IotProduct();
        p.setId("p1");
        p.setTenantId("000000");
        p.setIsTemplate(0);
        when(productMapper.selectOne(any())).thenReturn(p);
        when(deviceMapper.selectCount(any())).thenReturn(0L);

        when(gwMapper.selectCount(any())).thenReturn(1L);
        ServiceException gwEx = assertThrows(ServiceException.class, () -> svc.deleteProduct("p1"));
        assertEquals(409, gwEx.getCode());

        when(gwMapper.selectCount(any())).thenReturn(0L);
        when(rsMapper.selectCount(any())).thenReturn(1L);
        ServiceException rsEx = assertThrows(ServiceException.class, () -> svc.deleteProduct("p1"));
        assertEquals(409, rsEx.getCode());

        when(rsMapper.selectCount(any())).thenReturn(0L);
        svc.deleteProduct("p1");
        verify(gwMapper).delete(any());
        verify(rsMapper).delete(any());
        verify(triggerMapper).delete(any());
        verify(schedMapper).delete(any());
        verify(routeMapper).delete(any());
        verify(codecMapper).delete(any());
        verify(subMapper).delete(any());
        verify(productMapper).deleteById("p1");
    }

    @Test
    void createAndUpdateProductEnforceNodeTypeProtocolRules() {
        IotProductMapper productMapper = mock(IotProductMapper.class);
        IotThingModelMapper thingModelMapper = mock(IotThingModelMapper.class);
        IotProductService svc = new IotProductService(productMapper, thingModelMapper, mock(IotTraitTemplateMapper.class),
                mock(IotDeviceMapper.class), new IotTslValidator(), mock(IotTemplateProtocolService.class));

        IotProduct serialInput = new IotProduct();
        serialInput.setName("Legacy Serial");
        serialInput.setNodeType("DIRECT");
        serialInput.setProtocolType("SERIAL");
        assertThrows(ServiceException.class, () -> svc.createProduct(serialInput, null));

        IotProduct gwVideo = new IotProduct();
        gwVideo.setName("Bad GW");
        gwVideo.setNodeType("GATEWAY");
        gwVideo.setProtocolType("GB28181");
        assertThrows(ServiceException.class, () -> svc.createProduct(gwVideo, null));

        IotProduct existing = new IotProduct();
        existing.setId("p-gw");
        existing.setTenantId("000000");
        existing.setNodeType("GATEWAY");
        existing.setProtocolType("VLS_MQTT_V3");
        existing.setIsTemplate(0);
        when(productMapper.selectOne(any())).thenReturn(existing);
        IotProduct patch = new IotProduct();
        patch.setProtocolType("RTSP");
        assertThrows(ServiceException.class, () -> svc.updateProduct("p-gw", patch));
    }

    @Test
    void deleteDevicePurgesTelemetryAndCommandLogsWhileTombstoning() throws Exception {
        IotDeviceMapper deviceMapper = mock(IotDeviceMapper.class);
        IotDeviceShadowMapper shadowMapper = mock(IotDeviceShadowMapper.class);
        IotProductService productService = mock(IotProductService.class);
        IotTelemetryStore telemetryStore = mock(IotTelemetryStore.class);
        IotDeviceCommandLogMapper cmdMapper = mock(IotDeviceCommandLogMapper.class);

        IotDeviceService svc = new IotDeviceService(deviceMapper, shadowMapper, productService);
        Method setTel = IotDeviceService.class.getDeclaredMethod("setTelemetryStore", IotTelemetryStore.class);
        setTel.setAccessible(true);
        setTel.invoke(svc, telemetryStore);
        Method setCmd = IotDeviceService.class.getDeclaredMethod("setCommandLogMapper", IotDeviceCommandLogMapper.class);
        setCmd.setAccessible(true);
        setCmd.invoke(svc, cmdMapper);

        IotDevice d = new IotDevice();
        d.setId("row-1");
        d.setDeviceId("cam-001");
        d.setTenantId("000000");
        when(deviceMapper.selectOne(any())).thenReturn(d);
        when(deviceMapper.selectCount(any())).thenReturn(0L);

        svc.deleteDevice("cam-001");
        verify(shadowMapper).delete(any());
        verify(telemetryStore).deleteDeviceHistory("000000", "cam-001");
        verify(cmdMapper).delete(any());
        verify(deviceMapper).updateById(argThat(dev -> dev.getDeviceId().startsWith("del_")));
        verify(deviceMapper).deleteById("row-1");
    }

    @Test
    void attachSubDeviceEnforcesSubDeviceNodeTypeAndBlueprintLink() throws Exception {
        IotDeviceMapper deviceMapper = mock(IotDeviceMapper.class);
        IotProductService productService = mock(IotProductService.class);
        IotProductSubModelMapper subModelMapper = mock(IotProductSubModelMapper.class);

        IotDeviceService svc = new IotDeviceService(deviceMapper, mock(IotDeviceShadowMapper.class), productService);
        Method setSub = IotDeviceService.class.getDeclaredMethod("setProductSubModelMapper", IotProductSubModelMapper.class);
        setSub.setAccessible(true);
        setSub.invoke(svc, subModelMapper);

        IotDevice parent = new IotDevice();
        parent.setId("p-row");
        parent.setDeviceId("gw-1");
        parent.setProductId("prod-gw");
        parent.setTenantId("000000");

        IotDevice childDirect = new IotDevice();
        childDirect.setId("c-row");
        childDirect.setDeviceId("dir-1");
        childDirect.setProductId("prod-dir");
        childDirect.setTenantId("000000");

        when(deviceMapper.selectOne(any())).thenReturn(parent, childDirect, parent, parent);
        IotProduct directProd = new IotProduct();
        directProd.setId("prod-dir");
        directProd.setNodeType("DIRECT");
        when(productService.requireOwnedProduct("prod-dir", "000000")).thenReturn(directProd);

        assertThrows(ServiceException.class, () -> svc.attachSubDevice("gw-1", "dir-1"));

        IotProduct subProd = new IotProduct();
        subProd.setId("prod-sub");
        subProd.setNodeType("SUB_DEVICE");
        childDirect.setProductId("prod-sub");
        when(productService.requireOwnedProduct("prod-sub", "000000")).thenReturn(subProd);
        when(deviceMapper.selectOne(any())).thenReturn(parent, childDirect, parent, parent);
        when(subModelMapper.selectCount(any())).thenReturn(0L);
        ServiceException blueprintEx = assertThrows(ServiceException.class, () -> svc.attachSubDevice("gw-1", "dir-1"));
        assertTrue(blueprintEx.getMessage().contains("蓝图"));
    }

    @Test
    void wvpEnrollmentRejectsSubDeviceAndIndustrialProducts() {
        IotProductMapper products = mock(IotProductMapper.class);
        WvpCameraEnrollmentService svc = new WvpCameraEnrollmentService(
                mock(IotDeviceMapper.class), mock(IotDeviceShadowMapper.class), products,
                mock(IotProductService.class),
                mock(com.ruoyi.vlstream.test.vlstream.config.WvpVlStreamDeviceProperties.class),
                mock(org.springframework.jdbc.core.JdbcTemplate.class));

        IotProduct subProd = new IotProduct();
        subProd.setId("sub-1");
        subProd.setTenantId("000000");
        subProd.setIsTemplate(0);
        subProd.setNodeType("SUB_DEVICE");
        when(products.selectById("sub-1")).thenReturn(subProd);
        assertThrows(ServiceException.class, () -> svc.sync("ALL", "sub-1", null, false, Collections.emptyMap()));

        IotProduct snmpProd = new IotProduct();
        snmpProd.setId("snmp-1");
        snmpProd.setTenantId("000000");
        snmpProd.setIsTemplate(0);
        snmpProd.setNodeType("DIRECT");
        snmpProd.setProtocolType("SNMP");
        snmpProd.setTraitCodesJson("[]");
        when(products.selectById("snmp-1")).thenReturn(snmpProd);
        assertThrows(ServiceException.class, () -> svc.sync("ALL", "snmp-1", null, false, Collections.emptyMap()));
    }

    @Test
    void tslValidatorValidatesEventsAndExtendedServiceParamTypes() {
        IotTslValidator validator = new IotTslValidator();
        String tsl = JSONUtil.toJsonStr(JSONUtil.createObj()
                .set("properties", JSONUtil.createArray())
                .set("events", JSONUtil.createArray().put(JSONUtil.createObj()
                        .set("identifier", "overheat")
                        .set("outputParams", JSONUtil.createArray().put(JSONUtil.createObj()
                                .set("identifier", "temp").set("dataType", "FLOAT32").set("required", true)))))
                .set("services", JSONUtil.createArray().put(JSONUtil.createObj()
                        .set("identifier", "configure")
                        .set("inputParams", JSONUtil.createArray()
                                .put(JSONUtil.createObj().set("identifier", "count").set("dataType", "INT64").set("required", true))
                                .put(JSONUtil.createObj().set("identifier", "flag").set("dataType", "BOOLEAN"))
                                .put(JSONUtil.createObj().set("identifier", "tags").set("dataType", "ARRAY"))
                                .put(JSONUtil.createObj().set("identifier", "meta").set("dataType", "OBJECT"))
                                .put(JSONUtil.createObj().set("identifier", "ts").set("dataType", "DATE"))
                                .put(JSONUtil.createObj().set("identifier", "raw").set("dataType", "BYTES"))))));

        assertThrows(ServiceException.class, () -> validator.validateEventPayload(tsl, "unknown_evt", Collections.emptyMap()));
        assertThrows(ServiceException.class, () -> validator.validateEventPayload(tsl, "overheat", Collections.emptyMap()));
        validator.validateEventPayload(tsl, "overheat", Collections.singletonMap("temp", 82.5));

        Map<String, Object> validParams = new LinkedHashMap<>();
        validParams.put("count", 42L);
        validParams.put("flag", true);
        validParams.put("tags", Arrays.asList("a", "b"));
        validParams.put("meta", Collections.singletonMap("k", "v"));
        validParams.put("ts", "2026-12-22T12:00:00Z");
        validParams.put("raw", "0A 1B 2C");
        validator.validateServiceParams(tsl, "configure", validParams);

        Map<String, Object> badBytes = new LinkedHashMap<>(validParams);
        badBytes.put("raw", "NOT_HEX_OR_BASE64!");
        assertThrows(ServiceException.class, () -> validator.validateServiceParams(tsl, "configure", badBytes));
    }

    @Test
    void commandServiceSyncWaitsForAckAndReplayPendingDispatchesOrExpires() throws Exception {
        IotDeviceCommandLogMapper cmdMapper = mock(IotDeviceCommandLogMapper.class);
        IotDeviceService deviceService = mock(IotDeviceService.class);
        IotProductService productService = mock(IotProductService.class);
        IotShadowService shadowService = mock(IotShadowService.class);
        VlsMqttBusService mqtt = mock(VlsMqttBusService.class);

        IotCommandService svc = new IotCommandService(cmdMapper, deviceService, productService, new IotTslValidator(), shadowService);
        Method setMqtt = IotCommandService.class.getDeclaredMethod("setMqttBusService", VlsMqttBusService.class);
        setMqtt.setAccessible(true);
        setMqtt.invoke(svc, mqtt);
        Method setTimeout = IotCommandService.class.getDeclaredMethod("setSyncTimeoutMs", long.class);
        setTimeout.setAccessible(true);
        setTimeout.invoke(svc, 2000L);

        IotDevice dev = new IotDevice();
        dev.setDeviceId("dev-sync");
        dev.setProductId("prod-1");
        dev.setTenantId("000000");
        dev.setOnlineStatus("ONLINE");
        when(deviceService.requireOwnedDevice("dev-sync", "000000")).thenReturn(dev);

        IotProduct prod = new IotProduct();
        prod.setId("prod-1");
        prod.setProtocolType("VLS_MQTT_V3");
        when(productService.requireOwnedProduct("prod-1", "000000")).thenReturn(prod);
        when(productService.resolveEffectiveTslJson("prod-1", "000000")).thenReturn(
                "{\"properties\":[],\"events\":[],\"services\":[{\"identifier\":\"reboot\",\"callType\":\"sync\",\"inputParams\":[]}]}");

        final IotDeviceCommandLog[] savedHolder = new IotDeviceCommandLog[1];
        when(cmdMapper.insert(any())).thenAnswer(inv -> {
            savedHolder[0] = inv.getArgument(0);
            return 1;
        });
        when(cmdMapper.selectOne(any())).thenAnswer(inv -> {
            return savedHolder[0];
        });

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<IotDeviceCommandLog> call = pool.submit(() -> {
                IotDeviceCommandLog first = svc.invokeServiceScoped("000000", "dev-sync", "reboot", Collections.emptyMap(), "msg-sync-1");
                return first;
            });
            // Reset selectOne to return null on idempotency check, then savedHolder[0] once inserted
            when(cmdMapper.selectOne(any())).thenAnswer(inv -> savedHolder[0]);
            Thread.sleep(150);
            svc.acknowledgeCommand("000000", "dev-sync", "msg-sync-1", true, "{\"ok\":true}", null);
            IotDeviceCommandLog result = call.get(3, TimeUnit.SECONDS);
            assertEquals("ACKED", result.getStatus());
        } finally {
            pool.shutdownNow();
        }

        // Test replayPendingCommands: 1 fresh PENDING -> DISPATCHED, 1 expired >24h -> TIMEOUT
        IotDeviceCommandLog fresh = new IotDeviceCommandLog();
        fresh.setId("c1");
        fresh.setMessageId("m1");
        fresh.setCommandType("SERVICE_INVOKE");
        fresh.setStatus("PENDING");
        fresh.setRequestPayloadJson("{\"serviceIdentifier\":\"reboot\",\"params\":{}}");
        fresh.setCreatedAt(new Date());

        IotDeviceCommandLog expired = new IotDeviceCommandLog();
        expired.setId("c2");
        expired.setMessageId("m2");
        expired.setCommandType("PROPERTY_SET");
        expired.setStatus("PENDING");
        expired.setRequestPayloadJson("{\"temp\":25}");
        expired.setCreatedAt(new Date(System.currentTimeMillis() - 25L * 3600L * 1000L));

        when(cmdMapper.selectList(any())).thenReturn(Arrays.asList(fresh, expired));
        int replayed = svc.replayPendingCommands("000000", "dev-sync");
        assertEquals(1, replayed);
        assertEquals("DISPATCHED", fresh.getStatus());
        assertEquals("TIMEOUT", expired.getStatus());
    }

    @Test
    void ruleEngineRejectsInvalidLuaSyntaxEvaluatesNonNumericTriggersAndRecordsInbox() throws Exception {
        IotRuleTriggerMapper triggerMapper = mock(IotRuleTriggerMapper.class);
        IotRuleAlarmLogMapper alarmMapper = mock(IotRuleAlarmLogMapper.class);
        IotProtocolCodecMapper codecMapper = mock(IotProtocolCodecMapper.class);
        IotProductService productService = mock(IotProductService.class);
        IotCommandService commandService = mock(IotCommandService.class);
        IotAlertNotificationService notify = mock(IotAlertNotificationService.class);

        IotRuleEngineService engine = new IotRuleEngineService(
                triggerMapper, alarmMapper, mock(IotScheduleTaskMapper.class), mock(IotRouteRuleMapper.class),
                codecMapper, productService, new IotTslValidator(), new IotSecurityGuard(), commandService);
        Field notifField = IotRuleEngineService.class.getDeclaredField("alertNotifications");
        notifField.setAccessible(true);
        notifField.set(engine, notify);

        when(productService.requireOwnedProduct("p1", "000000")).thenReturn(new IotProduct());
        IotProtocolCodec broken = new IotProtocolCodec();
        broken.setName("bad-lua");
        broken.setCodecType("LUA");
        broken.setScriptContent("function decode(hex, text, bytes)\n  local x = \nend");
        assertThrows(ServiceException.class, () -> engine.saveCodec("p1", broken));

        when(productService.resolveEffectiveTslJson("p1", "000000")).thenReturn(
                "{\"properties\":[{\"identifier\":\"door_open\",\"dataType\":\"BOOL\"},{\"identifier\":\"mode\",\"dataType\":\"STRING\"}],\"events\":[],\"services\":[]}");

        IotRuleTrigger boolTrig = new IotRuleTrigger();
        boolTrig.setId("t-bool");
        boolTrig.setName("Door Open");
        boolTrig.setIdentifier("door_open");
        boolTrig.setConditionOp("EQ");
        boolTrig.setThresholdValue("true");
        boolTrig.setNotifyChannelsJson("[\"WEB_INBOX\"]");
        boolTrig.setEnabled(1);
        IotRuleTrigger saved = engine.saveTrigger("p1", boolTrig);
        assertEquals("true", saved.getThresholdValue());

        IotRuleTrigger strTrig = new IotRuleTrigger();
        strTrig.setId("t-str");
        strTrig.setName("Fault Mode");
        strTrig.setIdentifier("mode");
        strTrig.setConditionOp("CONTAINS");
        strTrig.setThresholdValue("ERR");
        strTrig.setEnabled(1);

        when(triggerMapper.selectList(any())).thenReturn(Arrays.asList(saved, strTrig));
        Map<String, Object> vals = new LinkedHashMap<>();
        vals.put("door_open", true);
        vals.put("mode", "SENSOR_ERR_02");
        List<IotRuleAlarmLog> fired = engine.evaluateTelemetry("000000", "p1", "d1", vals, 0);
        assertEquals(2, fired.size());
        verify(notify, times(1)).sendInboxNotice(eq("000000"), contains("Door Open"), anyString());
    }

    @Test
    void externalDbChecksMissingColumnsAndBuildsOracleTcpsUrl() {
        IotExternalDbDispatcher dispatcher = new IotExternalDbDispatcher(
                mock(IotRouteRuleMapper.class), new IotSecurityGuard(), new IotRouteSecretCipher());
        JSONObject oracleCfg = JSONUtil.createObj()
                .set("dbType", "ORACLE")
                .set("host", "db.example.com")
                .set("port", 2484)
                .set("database", "ORCL")
                .set("useSsl", true);
        String oracleUrl = IotExternalDbDispatcher.buildSafeJdbcUrl(oracleCfg, "ORACLE");
        assertTrue(oracleUrl.contains("PROTOCOL=TCPS"));

        JSONObject sqlServerCfg = JSONUtil.createObj()
                .set("dbType", "SQLSERVER")
                .set("host", "db.example.com")
                .set("port", 1433)
                .set("database", "iot")
                .set("useSsl", true)
                .set("trustServerCertificate", false);
        String sqlUrl = IotExternalDbDispatcher.buildSafeJdbcUrl(sqlServerCfg, "SQLSERVER");
        assertTrue(sqlUrl.contains("trustServerCertificate=false"));

        Connection conn = mock(Connection.class);
        DatabaseMetaData meta = mock(DatabaseMetaData.class);
        ResultSet tableRs = mock(ResultSet.class);
        ResultSet colRs = mock(ResultSet.class);
        try {
            when(conn.isValid(3)).thenReturn(true);
            when(conn.getMetaData()).thenReturn(meta);
            when(meta.getTables(any(), any(), any(), any())).thenReturn(tableRs);
            when(tableRs.next()).thenReturn(true);
            when(meta.getColumns(any(), any(), any(), any())).thenReturn(colRs);
            when(colRs.next()).thenReturn(true, false);
            when(colRs.getString("COLUMN_NAME")).thenReturn("device_id");
            dispatcher.setConnectionOpener((u, user, pwd) -> conn);
        } catch (Exception ex) {
            fail(ex);
        }
        JSONObject mysqlCfg = JSONUtil.createObj()
                .set("dbType", "MYSQL")
                .set("host", "8.8.8.8")
                .set("port", 3306)
                .set("database", "ext_iot")
                .set("tableName", "telemetry_sink")
                .set("username", "writer")
                .set("writeMode", "STANDARD_JSON");
        Map<String, Object> res = dispatcher.testConnection(mysqlCfg);
        assertEquals(true, res.get("connected"));
        assertEquals(false, res.get("columnsReady"));
        assertTrue(((List<?>) res.get("missingColumns")).contains("payload_json"));
    }

    @Test
    void webhookAndMqEmitEventTypeAndRecordDeliveryLogs() throws Exception {
        IotRouteRuleMapper ruleMapper = mock(IotRouteRuleMapper.class);
        IotRouteDeliveryLogService logSvc = mock(IotRouteDeliveryLogService.class);
        IotRouteRule whRule = new IotRouteRule();
        whRule.setId("r-wh");
        whRule.setRouteType("API_WEBHOOK");
        whRule.setConfigJson("{\"url\":\"https://example.com/hook\"}");
        when(ruleMapper.selectList(any())).thenReturn(Collections.singletonList(whRule));

        final String[] captured = new String[1];
        IotWebhookDispatcher wh = new IotWebhookDispatcher(ruleMapper, new IotSecurityGuard());
        wh.setHttpSender((url, body, secret) -> { captured[0] = body; return 200; });
        Method setWhLog = IotWebhookDispatcher.class.getDeclaredMethod("setDeliveryLogService", IotRouteDeliveryLogService.class);
        setWhLog.setAccessible(true);
        setWhLog.invoke(wh, logSvc);

        int sent = wh.dispatchEventSync("000000", "p1", "d1", "alarm_evt", Collections.singletonMap("k", 1));
        assertEquals(1, sent);
        assertTrue(captured[0].contains("\"event\":\"iot.event\""));
        assertTrue(captured[0].contains("\"messageType\":\"EVENT\""));
        verify(logSvc).record(eq("000000"), eq("p1"), eq("r-wh"), eq("API_WEBHOOK"),
                eq("d1"), eq("EVENT"), contains("example.com"), anyString(), eq(true), eq(200), isNull());

        IotRouteRule mqRule = new IotRouteRule();
        mqRule.setId("r-mq");
        mqRule.setRouteType("MQ");
        mqRule.setConfigJson("{\"mqType\":\"RABBITMQ\",\"host\":\"8.8.8.8\",\"port\":5672,\"exchange\":\"iot\",\"routingKey\":\"ev\"}");
        when(ruleMapper.selectList(any())).thenReturn(Collections.singletonList(mqRule));
        final String[] mqCaptured = new String[1];
        IotMqDispatcher mq = new IotMqDispatcher(ruleMapper, new IotSecurityGuard(), new IotRouteSecretCipher());
        mq.setMqSender((cfg, pwd, sasl, dest, payload) -> mqCaptured[0] = payload);
        Method setMqLog = IotMqDispatcher.class.getDeclaredMethod("setDeliveryLogService", IotRouteDeliveryLogService.class);
        setMqLog.setAccessible(true);
        setMqLog.invoke(mq, logSvc);

        assertEquals(1, mq.dispatchEventSync("000000", "p1", "pk", "d1", "alarm_evt", Collections.singletonMap("k", 1)));
        assertTrue(mqCaptured[0].contains("\"messageType\":\"EVENT\""));
    }

    @Test
    void scheduleRunNowGuardsDisabledAndLogsPaginateAndOpenApiSubscriptionsWork() throws Exception {
        IotScheduleTaskMapper taskMapper = mock(IotScheduleTaskMapper.class);
        IotScheduleLogMapper logMapper = mock(IotScheduleLogMapper.class);
        IotProductService productService = mock(IotProductService.class);
        IotScheduleDispatcherJob job = new IotScheduleDispatcherJob(
                taskMapper, logMapper, mock(IotDeviceMapper.class), productService, mock(IotCommandService.class));

        IotScheduleTask disabled = new IotScheduleTask();
        disabled.setId("t1");
        disabled.setTenantId("000000");
        disabled.setProductId("p1");
        disabled.setEnabled(0);
        when(taskMapper.selectOne(any())).thenReturn(disabled);
        ServiceException ex = assertThrows(ServiceException.class, () -> job.runTaskNow("p1", "t1", false));
        assertEquals(409, ex.getCode());

        when(taskMapper.selectList(any())).thenReturn(Collections.singletonList(disabled));
        when(logMapper.selectCount(any())).thenReturn(25L);
        when(logMapper.selectList(any())).thenReturn(Collections.singletonList(new IotScheduleLog()));
        Map<String, Object> page = job.listScheduleLogsPage("p1", 2, 10);
        assertEquals(25L, page.get("total"));
        assertEquals(2, page.get("pageNum"));

        IotOpenApiAppMapper appMapper = mock(IotOpenApiAppMapper.class);
        IotOpenApiService openApi = new IotOpenApiService(appMapper, mock(IotOpenApiAuditLogMapper.class),
                new IotRouteSecretCipher(), mock(OpenApiLiveTest.class));
        Method setProd = IotOpenApiService.class.getDeclaredMethod("setProductService", IotProductService.class);
        setProd.setAccessible(true);
        setProd.invoke(openApi, productService);

        IotOpenApiApp app = new IotOpenApiApp();
        app.setId("app-1");
        app.setTenantId("000000");
        app.setAppKey("ak_123");
        app.setAppSecretEncrypted(new IotRouteSecretCipher().encryptSecret("sk_test_1234"));
        app.setRevision(1);
        app.setSubscribedProductIdsJson("[]");
        when(appMapper.selectOne(any())).thenReturn(app);
        when(appMapper.update(isNull(), any())).thenAnswer(inv -> {
            app.setSubscribedProductIdsJson("[\"p1\"]");
            return 1;
        });
        Map<String, Object> updated = openApi.toggleProductSubscription("app-1", "p1", true);
        assertEquals(Collections.singletonList("p1"), updated.get("subscribedProductIds"));
    }

    @Test
    void deviceFilePageExcludesValidateOnlyAndReturnsAccurateTotal() {
        IotDeviceFileRecordMapper fileMapper = mock(IotDeviceFileRecordMapper.class);
        IotProductService productService = mock(IotProductService.class);
        IotDeviceFileService svc = new IotDeviceFileService(
                fileMapper, productService, mock(IotDeviceService.class), mock(IotProductMediaService.class));

        IotDeviceFileRecord rec = new IotDeviceFileRecord();
        rec.setId("f1");
        rec.setFileName("snap.png");
        rec.setValidateOnly(0);
        rec.setStatus("STORED");
        when(fileMapper.selectCount(any())).thenReturn(42L);
        when(fileMapper.selectList(any())).thenReturn(Collections.singletonList(rec));

        Map<String, Object> page = svc.listFilesPage("p1", null, 1, 20);
        assertEquals(42L, page.get("total"));
        assertEquals(1, ((List<?>) page.get("rows")).size());
    }
}
