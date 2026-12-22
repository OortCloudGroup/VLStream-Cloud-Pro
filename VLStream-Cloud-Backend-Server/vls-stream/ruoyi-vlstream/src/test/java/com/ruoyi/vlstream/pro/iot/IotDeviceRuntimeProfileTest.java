package com.ruoyi.vlstream.pro.iot;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceCommandLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceShadowMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductSubModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotProductSubModelService;
import net.sf.jsqlparser.expression.StringValue;
import org.apache.ibatis.mapping.Environment;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("dev")
class IotDeviceRuntimeProfileTest {
    private Connection lifetime;
    private JdbcTemplate db;
    private IotDeviceService service;
    private IotProductService productService;
    private IotProductMapper productMapper;
    private ObjectMapper mapper;

    @BeforeEach
    void setUp() throws Exception {
        mapper = new ObjectMapper();
        TenantContextHolder.setTenantId("t1");
        ProAuthContext.setTestActor("u1", "tester", false);
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
        lifetime = ds.getConnection();
        db = new JdbcTemplate(ds);
        IotTestSchema.createTables(db, "V2_0_0_001__pro_iot_core.sql",
                "iot_device", "iot_device_shadow", "iot_product", "iot_thing_model", "iot_device_command_log", "iot_protocol_codec");
        IotTestSchema.createTables(db, "V2_0_0_006__pro_phase3_protocols_tsdb.sql", "iot_gateway_endpoint");
        IotTestSchema.execute(ds, "V2_0_0_011__pro_template_metadata_and_snmp.sql");
        IotTestSchema.execute(ds, "V2_0_0_017__pro_iot_plaza_source_refs.sql");
        IotTestSchema.createTables(db, "V2_0_0_013__pro_product_sub_models.sql", "iot_product_sub_model");

        MybatisConfiguration cfg = new MybatisConfiguration(new Environment("test", new SpringManagedTransactionFactory(), ds));
        cfg.setMapUnderscoreToCamelCase(true);
        MybatisPlusInterceptor plugins = new MybatisPlusInterceptor();
        plugins.addInnerInterceptor(new TenantLineInnerInterceptor(() -> new StringValue(ProAuthContext.requireTenantId())));
        plugins.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        cfg.addInterceptor(plugins);
        cfg.addMapper(IotDeviceMapper.class);
        cfg.addMapper(IotDeviceShadowMapper.class);
        cfg.addMapper(IotProductMapper.class);
        cfg.addMapper(IotThingModelMapper.class);
        cfg.addMapper(IotDeviceCommandLogMapper.class);
        cfg.addMapper(IotProductSubModelMapper.class);
        SqlSessionTemplate sql = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(cfg));

        productMapper = sql.getMapper(IotProductMapper.class);
        productService = mock(IotProductService.class);
        IotProductSubModelService subModelService = new IotProductSubModelService(
                sql.getMapper(IotProductSubModelMapper.class),
                productMapper,
                productService
        );

        service = new IotDeviceService(
                sql.getMapper(IotDeviceMapper.class),
                sql.getMapper(IotDeviceShadowMapper.class),
                productService
        );
        invokeSetter(service, "setProductMapper", IotProductMapper.class, productMapper);
        invokeSetter(service, "setThingModelMapper", IotThingModelMapper.class, sql.getMapper(IotThingModelMapper.class));
        invokeSetter(service, "setCommandLogMapper", IotDeviceCommandLogMapper.class, sql.getMapper(IotDeviceCommandLogMapper.class));
        invokeSetter(service, "setProductSubModelService", IotProductSubModelService.class, subModelService);

        db.update("INSERT INTO iot_product (id,tenant_id,product_key,name,node_type,protocol_type,trait_codes_json,published_version,status,is_template,del_flag) "
                + "VALUES ('p-main','t1','PK-MAIN','AI 摄像机','GATEWAY','VLS_MQTT_V3','[\"video_stream\"]',2,'PUBLISHED',0,'0')");
        db.update("INSERT INTO iot_product (id,tenant_id,product_key,name,node_type,protocol_type,published_version,status,is_template,del_flag) "
                + "VALUES ('p-sub','t1','PK-SUB','温湿度传感器','SUB_DEVICE','VLS_MQTT_V3',0,'DRAFT',0,'0')");
        db.update("INSERT INTO iot_product_sub_model (id,tenant_id,parent_product_id,sub_product_id,sort_order) "
                + "VALUES ('link-1','t1','p-main','p-sub',1)");

        db.update("INSERT INTO iot_thing_model (id,tenant_id,product_id,version,state,tsl_json) VALUES "
                + "('m-main-2','t1','p-main',2,'PUBLISHED',?)",
                "{\"properties\":[{\"identifier\":\"cpu_usage\",\"name\":\"CPU 使用率\",\"dataType\":\"DOUBLE\",\"accessMode\":\"r\",\"specs\":{\"unit\":\"%\"}},"
                        + "{\"identifier\":\"retention_days\",\"name\":\"保留天数\",\"dataType\":\"INT\",\"accessMode\":\"rw\",\"specs\":{\"unit\":\"天\"}}],"
                        + "\"events\":[{\"identifier\":\"high_temp\",\"name\":\"高温告警\"}],"
                        + "\"services\":[{\"identifier\":\"reboot\",\"name\":\"设备重启\",\"callType\":\"async\"}]}");
        db.update("INSERT INTO iot_thing_model (id,tenant_id,product_id,version,state,tsl_json) VALUES "
                + "('m-sub-1','t1','p-sub',1,'DRAFT',?)",
                "{\"properties\":[{\"identifier\":\"temp\",\"name\":\"温度\",\"dataType\":\"DOUBLE\",\"accessMode\":\"r\",\"specs\":{\"unit\":\"℃\"}}],"
                        + "\"events\":[],\"services\":[]}");

        db.update("INSERT INTO iot_device (id,tenant_id,device_id,product_id,product_key,model_version,device_name,node_type,online_status,external_adapter_ref_json,del_flag) "
                + "VALUES ('d-main','t1','cam-01','p-main','PK-MAIN',2,'前门摄像机','GATEWAY','ONLINE','{\"wvpProtocol\":\"VLSTREAM\",\"wvpRowId\":\"12\"}','0')");
        db.update("INSERT INTO iot_device (id,tenant_id,device_id,product_id,product_key,model_version,device_name,node_type,parent_gateway_device_id,online_status,del_flag) "
                + "VALUES ('d-sub-1','t1','sub-01','p-sub','PK-SUB',1,'RS485探头-1','SUB_DEVICE','cam-01','ONLINE','0')");
        db.update("INSERT INTO iot_device (id,tenant_id,device_id,product_id,product_key,model_version,device_name,node_type,parent_gateway_device_id,online_status,del_flag) "
                + "VALUES ('d-sub-2','t1','sub-02','p-sub','PK-SUB',1,'RS485探头-2','SUB_DEVICE','cam-01','OFFLINE','0')");

        db.update("INSERT INTO iot_device_shadow (tenant_id,device_id,reported_json,desired_json,reported_version,desired_version) "
                + "VALUES ('t1','cam-01','{\"cpu_usage\":42,\"retention_days\":7}','{\"retention_days\":14}',5,2)");
        db.update("INSERT INTO iot_device_command_log (id,tenant_id,device_id,message_id,command_type,identifier,status,created_at) "
                + "VALUES ('cmd-1','t1','cam-01','msg-1','PROPERTY_SET','retention_days','PENDING',CURRENT_TIMESTAMP)");

        IotProduct mainProduct = productMapper.selectByIdScoped("p-main", "t1");
        IotProduct subProduct = productMapper.selectByIdScoped("p-sub", "t1");
        when(productService.requireOwnedProduct("p-main", "t1")).thenReturn(mainProduct);
        when(productService.requireOwnedProduct("p-sub", "t1")).thenReturn(subProduct);
    }

    @AfterEach
    void tearDown() throws Exception {
        TenantContextHolder.clear();
        ProAuthContext.clearTestActor();
        if (lifetime != null) {
            lifetime.close();
        }
    }

    private static void invokeSetter(Object target, String name, Class<?> type, Object value) throws Exception {
        Method method = target.getClass().getDeclaredMethod(name, type);
        method.setAccessible(true);
        method.invoke(target, value);
    }

    @Test
    void unboundDeviceReturnsFalseWithoutAutoEnrolling() {
        JsonNode result = mapper.valueToTree(service.getDeviceRuntimeProfile("unbound-cam", true));
        assertFalse(result.path("bound").asBoolean(true));
        Integer count = db.queryForObject("SELECT COUNT(*) FROM iot_device WHERE device_id = 'unbound-cam'", Integer.class);
        assertEquals(0, count);
    }

    @Test
    void publishedModelWithoutDetailViewConfigReturnsFullBlueprintShadowSubDevicesAndCommands() {
        JsonNode result = mapper.valueToTree(service.getDeviceRuntimeProfile("cam-01", false));
        assertTrue(result.path("bound").asBoolean());
        assertEquals("PUBLISHED", result.path("modelState").asText());
        assertEquals(2, result.path("modelVersion").asInt());
        assertEquals("AI 摄像机", result.at("/product/name").asText());
        assertEquals("video_stream", result.at("/traitCodes/0").asText());
        assertEquals(2, result.at("/tsl/properties").size());
        assertEquals(1, result.at("/tsl/services").size());
        assertEquals(14, result.at("/shadow/delta/retention_days").asInt());
        assertEquals(2, result.path("subDevices").size());
        assertEquals(1, result.path("blueprintSubModels").size());
        assertEquals(1, result.path("commands").size());
        assertFalse(result.toString().contains("deviceSecretEnc"));
        assertFalse(result.toString().contains("tenantBindingProof"));
    }

    @Test
    void subDeviceFallsBackToDraftModelAndResolvesParentAndSiblings() {
        JsonNode result = mapper.valueToTree(service.getDeviceRuntimeProfile("sub-01", true));
        assertTrue(result.path("bound").asBoolean());
        assertEquals("DRAFT", result.path("modelState").asText());
        assertEquals(1, result.path("modelVersion").asInt());
        assertEquals("temp", result.at("/tsl/properties/0/identifier").asText());
        assertEquals("cam-01", result.at("/parentDevice/deviceId").asText());
        assertEquals("前门摄像机", result.at("/parentDevice/deviceName").asText());
        assertEquals(2, result.path("siblingSubDevices").size());
    }

    @Test
    void cameraOnlyReaderIsRestrictedFromNonVlstreamDevicesAndOtherTenants() {
        assertFalse(mapper.valueToTree(service.getDeviceRuntimeProfile("sub-01", false)).path("bound").asBoolean(true));
        assertFalse(service.isOwnedVlstreamCamera("sub-01"));
        assertTrue(service.isOwnedVlstreamCamera("cam-01"));

        TenantContextHolder.setTenantId("t2");
        assertFalse(mapper.valueToTree(service.getDeviceRuntimeProfile("cam-01", true)).path("bound").asBoolean(true));
    }

    @Test
    void bindDeviceModelCreatesNewCameraAndReassignsExistingSubWithoutLosingParentOrShadow() {
        IotDeviceService.BindDeviceModelRequest createReq = new IotDeviceService.BindDeviceModelRequest();
        createReq.setProductId("p-main");
        createReq.setDeviceName("新接入摄像机");
        createReq.setWvpProtocol("VLSTREAM");
        createReq.setWvpRowId("99");
        createReq.setOnlineStatus("ONLINE");

        IotDevice created = service.bindDeviceModel("new-cam-01", createReq);
        assertEquals("p-main", created.getProductId());
        assertEquals("GATEWAY", created.getNodeType());
        assertEquals("ONLINE", created.getOnlineStatus());
        Integer shadowCount = db.queryForObject("SELECT COUNT(*) FROM iot_device_shadow WHERE device_id='new-cam-01'", Integer.class);
        assertEquals(1, shadowCount);

        db.update("UPDATE iot_device_shadow SET reported_json='{\"temp\":25.5}' WHERE device_id='cam-01'");
        IotDeviceService.BindDeviceModelRequest reassignReq = new IotDeviceService.BindDeviceModelRequest();
        reassignReq.setProductId("p-main");
        IotDevice reassigned = service.bindDeviceModel("sub-01", reassignReq);
        assertEquals("p-main", reassigned.getProductId());
        assertEquals("cam-01", reassigned.getParentGatewayDeviceId());

        TenantContextHolder.setTenantId("t2");
        IotProduct t2Product = new IotProduct();
        t2Product.setId("p-t2");
        t2Product.setTenantId("t2");
        t2Product.setProductKey("PK-T2");
        t2Product.setPublishedVersion(1);
        t2Product.setNodeType("DIRECT");
        when(productService.requireOwnedProduct("p-t2", "t2")).thenReturn(t2Product);
        IotDeviceService.BindDeviceModelRequest t2Req = new IotDeviceService.BindDeviceModelRequest();
        t2Req.setProductId("p-t2");
        ServiceException crossTenant = assertThrows(ServiceException.class, () -> service.bindDeviceModel("cam-01", t2Req));
        assertEquals(409, crossTenant.getCode());
    }
}
