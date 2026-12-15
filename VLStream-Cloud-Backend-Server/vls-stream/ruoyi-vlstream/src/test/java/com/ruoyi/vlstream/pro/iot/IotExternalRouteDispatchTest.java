package com.ruoyi.vlstream.pro.iot;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotRouteRule;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleAlarmLog;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleAlarmLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleTriggerMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleTaskMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotTraitTemplateMapper;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.service.IotExternalDbDispatcher;
import com.ruoyi.vlstream.pro.iot.service.IotMqDispatcher;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotRouteSecretCipher;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.service.IotTemplateProtocolService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("dev")
class IotExternalRouteDispatchTest {

    private IotRouteRuleMapper routeRuleMapper;
    private IotProductMapper productMapper;
    private IotSecurityGuard securityGuard;
    private IotRouteSecretCipher secretCipher;
    private IotExternalDbDispatcher dbDispatcher;
    private IotMqDispatcher mqDispatcher;
    private IotRuleEngineService ruleEngineService;

    @BeforeEach
    void setUp() {
        routeRuleMapper = mock(IotRouteRuleMapper.class);
        productMapper = mock(IotProductMapper.class);
        securityGuard = new IotSecurityGuard();
        secretCipher = new IotRouteSecretCipher();
        dbDispatcher = new IotExternalDbDispatcher(routeRuleMapper, securityGuard, secretCipher);
        mqDispatcher = new IotMqDispatcher(routeRuleMapper, securityGuard, secretCipher);

        IotProductService productService = new IotProductService(
                productMapper, mock(IotThingModelMapper.class), mock(IotTraitTemplateMapper.class),
                mock(IotDeviceMapper.class), new IotTslValidator(), mock(IotTemplateProtocolService.class));

        ruleEngineService = new IotRuleEngineService(
                mock(IotRuleTriggerMapper.class), mock(IotRuleAlarmLogMapper.class),
                mock(IotScheduleTaskMapper.class), routeRuleMapper, mock(IotProtocolCodecMapper.class),
                productService, new IotTslValidator(), securityGuard, mock(IotCommandService.class));

        TenantContextHolder.setTenantId("tenant-A");
        ProAuthContext.setTestActor("user-1", "alice", false);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        ProAuthContext.clearTestActor();
    }

    @Test
    void enforcesInfraSsrfSelfDbAndSqlIdentifierGuards() {
        // Always blocked loopback / metadata / local domains
        assertThrows(ServiceException.class, () -> securityGuard.validateInfraEndpoint("127.0.0.1", 3306, "MySQL", true));
        assertThrows(ServiceException.class, () -> securityGuard.validateInfraEndpoint("localhost", 5672, "RabbitMQ", true));
        assertThrows(ServiceException.class, () -> securityGuard.validateInfraEndpoint("169.254.169.254", 9092, "Kafka", true));
        assertThrows(ServiceException.class, () -> securityGuard.validateInfraEndpoint("::1", 1883, "MQTT", true));

        // Private LAN IPs allowed by default, blocked when strict mode enabled
        assertDoesNotThrow(() -> securityGuard.validateInfraEndpoint("192.168.60.77", 3306, "MySQL", true));
        assertThrows(ServiceException.class, () -> securityGuard.validateInfraEndpoint("192.168.60.77", 3306, "MySQL", false));

        // Self-DB protection against VLStream master datasource
        String master = "jdbc:mysql://192.168.60.77:32443/oortcloud_workflowforms_vls_pro?useSSL=true";
        assertThrows(ServiceException.class,
                () -> securityGuard.validateExternalDbNotSelf("192.168.60.77", 32443, "oortcloud_workflowforms_vls_pro", null, master));
        assertThrows(ServiceException.class,
                () -> securityGuard.validateExternalDbNotSelf("192.168.60.77", 32443, "other_db", "oortcloud_workflowforms_vls_pro.iot_device", master));
        assertDoesNotThrow(
                () -> securityGuard.validateExternalDbNotSelf("192.168.60.77", 32443, "customer_iot_dw", "telemetry_logs", master));

        // SQL identifier injection guard
        assertThrows(ServiceException.class, () -> securityGuard.validateTableIdentifier("users; DROP TABLE sys_user"));
        assertThrows(ServiceException.class, () -> securityGuard.validateSqlIdentifier("1bad_col", "列名"));
        assertEquals("iot_telemetry_records", securityGuard.validateTableIdentifier("iot_telemetry_records"));
        assertEquals("analytics.iot_telemetry", securityGuard.validateTableIdentifier("analytics.iot_telemetry"));
    }

    @Test
    void encryptsPasswordsAtRestMasksViewAndPreservesOnEdit() {
        IotProduct prod = new IotProduct();
        prod.setId("prod-1");
        prod.setTenantId("tenant-A");
        when(productMapper.selectOne(any())).thenReturn(prod);

        IotRouteRule createReq = new IotRouteRule();
        createReq.setName("Customer MySQL");
        createReq.setRouteType("EXTERNAL_DB");
        createReq.setConfigJson("{\"dbType\":\"MYSQL\",\"host\":\"192.168.60.88\",\"port\":3306,\"database\":\"customer_dw\",\"tableName\":\"iot_records\",\"username\":\"etl_writer\",\"password\":\"s3cr3tPass!\",\"writeMode\":\"STANDARD_JSON\"}");

        ArgumentCaptor<IotRouteRule> insertedCaptor = ArgumentCaptor.forClass(IotRouteRule.class);
        IotRouteRule savedView = ruleEngineService.saveRoute("prod-1", createReq);
        verify(routeRuleMapper).insert(insertedCaptor.capture());

        // DB entity stores ENC: ciphertext, API response masks secret & sets hasPassword
        IotRouteRule stored = insertedCaptor.getValue();
        JSONObject storedCfg = JSONUtil.parseObj(stored.getConfigJson());
        assertTrue(storedCfg.getStr("password").startsWith(IotRouteSecretCipher.ENC_PREFIX));
        assertEquals("s3cr3tPass!", secretCipher.decryptSecret(storedCfg.getStr("password")));

        JSONObject viewCfg = JSONUtil.parseObj(savedView.getConfigJson());
        assertEquals("", viewCfg.getStr("password"));
        assertTrue(viewCfg.getBool("hasPassword"));

        // Edit without changing password keeps existing ciphertext untouched
        when(routeRuleMapper.selectOne(any())).thenReturn(stored);
        IotRouteRule editReq = new IotRouteRule();
        editReq.setId(stored.getId());
        editReq.setName("Customer MySQL Renamed");
        editReq.setRouteType("EXTERNAL_DB");
        editReq.setConfigJson("{\"dbType\":\"MYSQL\",\"host\":\"192.168.60.88\",\"port\":3306,\"database\":\"customer_dw\",\"tableName\":\"iot_records\",\"username\":\"etl_writer\",\"password\":\"******\",\"writeMode\":\"STANDARD_JSON\"}");

        ruleEngineService.saveRoute("prod-1", editReq);
        assertEquals("s3cr3tPass!", secretCipher.decryptSecret(JSONUtil.parseObj(stored.getConfigJson()).getStr("password")));

        // listRoutes also masks
        when(routeRuleMapper.selectList(any())).thenReturn(Collections.singletonList(stored));
        List<IotRouteRule> listed = ruleEngineService.listRoutes("prod-1");
        assertEquals(1, listed.size());
        assertEquals("", JSONUtil.parseObj(listed.get(0).getConfigJson()).getStr("password"));
        assertTrue(JSONUtil.parseObj(listed.get(0).getConfigJson()).getBool("hasPassword"));
    }

    @Test
    void dispatchesExternalDbStandardJsonAndFieldMappingAgainstRealJdbc() throws Exception {
        final String h2Url = "jdbc:h2:mem:extdb_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        Connection keepAlive = DriverManager.getConnection(h2Url, "sa", "");
        try (Statement stmt = keepAlive.createStatement()) {
            stmt.execute("CREATE TABLE iot_records ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY,"
                    + "device_id VARCHAR(64),"
                    + "product_key VARCHAR(64),"
                    + "tenant_id VARCHAR(64),"
                    + "payload_json TEXT,"
                    + "alarms_json TEXT,"
                    + "reported_at TIMESTAMP)");
            stmt.execute("CREATE TABLE sensor_metrics ("
                    + "dev_id VARCHAR(64),"
                    + "temp_val DOUBLE,"
                    + "hum_val DOUBLE,"
                    + "reported_ts TIMESTAMP)");
        }

        dbDispatcher.setConnectionOpener((url, user, pass) -> DriverManager.getConnection(h2Url, "sa", ""));

        // Test connection against real H2 table
        JSONObject stdCfg = JSONUtil.parseObj("{"
                + "\"dbType\":\"MYSQL\","
                + "\"host\":\"192.168.60.88\","
                + "\"port\":3306,"
                + "\"database\":\"customer_dw\","
                + "\"tableName\":\"iot_records\","
                + "\"username\":\"sa\","
                + "\"password\":\"" + secretCipher.encryptSecret("dbpass") + "\","
                + "\"writeMode\":\"STANDARD_JSON\""
                + "}");
        Map<String, Object> connTest = dbDispatcher.testConnection(stdCfg);
        assertEquals(Boolean.TRUE, connTest.get("connected"));
        assertEquals(Boolean.TRUE, connTest.get("tableExists"));

        IotRouteRule stdRule = new IotRouteRule();
        stdRule.setId("db-std");
        stdRule.setRouteType("EXTERNAL_DB");
        stdRule.setConfigJson(stdCfg.toString());

        IotRouteRule mapRule = new IotRouteRule();
        mapRule.setId("db-map");
        mapRule.setRouteType("EXTERNAL_DB");
        mapRule.setConfigJson("{"
                + "\"dbType\":\"POSTGRESQL\","
                + "\"host\":\"192.168.60.89\","
                + "\"port\":5432,"
                + "\"database\":\"iot_pg\","
                + "\"tableName\":\"sensor_metrics\","
                + "\"username\":\"pguser\","
                + "\"password\":\"" + secretCipher.encryptSecret("pgpass") + "\","
                + "\"writeMode\":\"FIELD_MAPPING\","
                + "\"fieldMappings\":["
                + "  {\"sourceField\":\"$deviceId\",\"targetColumn\":\"dev_id\"},"
                + "  {\"sourceField\":\"temperature\",\"targetColumn\":\"temp_val\"},"
                + "  {\"sourceField\":\"humidity\",\"targetColumn\":\"hum_val\"},"
                + "  {\"sourceField\":\"$reportedAt\",\"targetColumn\":\"reported_ts\"}"
                + "]}");

        when(routeRuleMapper.selectList(any())).thenReturn(java.util.Arrays.asList(stdRule, mapRule));

        Map<String, Object> telemetry = new LinkedHashMap<String, Object>();
        telemetry.put("temperature", 31.5);
        telemetry.put("humidity", 58.0);
        int written = dbDispatcher.dispatchTelemetrySync("tenant-A", "prod-1", "PK-TH-01", "dev-th-01",
                telemetry, Collections.<IotRuleAlarmLog>emptyList());
        assertEquals(2, written);

        try (PreparedStatement ps1 = keepAlive.prepareStatement("SELECT device_id, product_key, payload_json FROM iot_records");
             ResultSet rs1 = ps1.executeQuery()) {
            assertTrue(rs1.next());
            assertEquals("dev-th-01", rs1.getString("device_id"));
            assertEquals("PK-TH-01", rs1.getString("product_key"));
            assertTrue(rs1.getString("payload_json").contains("31.5"));
        }

        try (PreparedStatement ps2 = keepAlive.prepareStatement("SELECT dev_id, temp_val, hum_val FROM sensor_metrics");
             ResultSet rs2 = ps2.executeQuery()) {
            assertTrue(rs2.next());
            assertEquals("dev-th-01", rs2.getString("dev_id"));
            assertEquals(31.5, rs2.getDouble("temp_val"), 0.001);
            assertEquals(58.0, rs2.getDouble("hum_val"), 0.001);
        }

        keepAlive.close();
    }

    @Test
    void validatesAndDispatchesRabbitMqKafkaAndMqttRoutes() {
        List<String> sentLog = new ArrayList<String>();
        mqDispatcher.setMqSender((cfg, pass, saslPass, destination, jsonPayload) ->
                sentLog.add(cfg.getStr("mqType") + "|" + destination + "|" + pass + "|" + saslPass + "|" + jsonPayload));

        IotRouteRule rabbit = new IotRouteRule();
        rabbit.setId("mq-rabbit");
        rabbit.setRouteType("MQ");
        rabbit.setConfigJson("{\"mqType\":\"RABBITMQ\",\"host\":\"192.168.60.90\",\"port\":5672,\"virtualHost\":\"/iot\",\"exchange\":\"vls.events\",\"routingKey\":\"iot.${productKey}.${deviceId}\",\"username\":\"mq\",\"password\":\"" + secretCipher.encryptSecret("rabbit-pw") + "\"}");

        IotRouteRule kafka = new IotRouteRule();
        kafka.setId("mq-kafka");
        kafka.setRouteType("MQ");
        kafka.setConfigJson("{\"mqType\":\"KAFKA\",\"bootstrapServers\":\"192.168.60.91:9092\",\"topic\":\"vls-telemetry\",\"securityProtocol\":\"SASL_PLAINTEXT\",\"saslMechanism\":\"PLAIN\",\"saslUsername\":\"kuser\",\"saslPassword\":\"" + secretCipher.encryptSecret("kafka-pw") + "\"}");

        IotRouteRule mqtt = new IotRouteRule();
        mqtt.setId("mq-mqtt");
        mqtt.setRouteType("MQ");
        mqtt.setConfigJson("{\"mqType\":\"MQTT\",\"host\":\"192.168.60.92\",\"port\":1883,\"topic\":\"bridge/${deviceId}/telemetry\",\"qos\":1}");

        // Reject MQTT wildcard topic
        JSONObject badMqtt = JSONUtil.parseObj("{\"mqType\":\"MQTT\",\"host\":\"192.168.60.92\",\"port\":1883,\"topic\":\"bridge/+/up\",\"qos\":1}");
        assertThrows(ServiceException.class, () -> mqDispatcher.validateConfig(badMqtt));

        when(routeRuleMapper.selectList(any())).thenReturn(java.util.Arrays.asList(rabbit, kafka, mqtt));
        int count = mqDispatcher.dispatchTelemetrySync("tenant-A", "prod-1", "PK-TH-01", "dev-01",
                Collections.<String, Object>singletonMap("temperature", 26.8), Collections.<IotRuleAlarmLog>emptyList());
        assertEquals(3, count);
        assertTrue(sentLog.get(0).startsWith("RABBITMQ|iot.PK-TH-01.dev-01|rabbit-pw|"));
        assertTrue(sentLog.get(1).startsWith("KAFKA|vls-telemetry||kafka-pw|"));
        assertTrue(sentLog.get(2).startsWith("MQTT|bridge/dev-01/telemetry|"));
        assertTrue(sentLog.get(2).contains("\"temperature\":26.8"));
    }
}
