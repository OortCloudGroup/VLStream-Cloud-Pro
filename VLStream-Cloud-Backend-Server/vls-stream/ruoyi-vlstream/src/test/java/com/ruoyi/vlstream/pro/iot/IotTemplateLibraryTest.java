package com.ruoyi.vlstream.pro.iot;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotTemplateSummary;
import com.ruoyi.vlstream.pro.iot.entity.IotThingModel;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotGatewayEndpointMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductSubModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotTraitTemplateMapper;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotDeploymentCatalogClient;
import com.ruoyi.vlstream.pro.iot.service.IotDeploymentCatalogService;
import cn.hutool.json.JSONUtil;
import cn.hutool.json.JSONObject;
import org.springframework.test.util.ReflectionTestUtils;
import static org.mockito.Mockito.when;
import com.ruoyi.vlstream.pro.iot.service.IotProductSubModelService;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import com.ruoyi.vlstream.pro.iot.service.IotTemplateProtocolService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import net.sf.jsqlparser.expression.StringValue;
import org.apache.ibatis.mapping.Environment;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@Tag("dev")
class IotTemplateLibraryTest {
    private Connection lifetime;
    private JdbcTemplate db;
    private IotProductService service;
    private IotProductSubModelService subModelService;
    private final IotDeploymentCatalogClient client = mock(IotDeploymentCatalogClient.class);

    @BeforeEach
    void setUp() throws Exception {
        TenantContextHolder.setTenantId("tenant-a");
        ProAuthContext.setTestActor("alice", "alice", false);
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
        lifetime = ds.getConnection();
        db = new JdbcTemplate(ds);
        IotTestSchema.initialize(ds);
        IotTestSchema.execute(ds, "V2_0_0_013__pro_product_sub_models.sql");
        MybatisConfiguration cfg = new MybatisConfiguration(new Environment("test", new SpringManagedTransactionFactory(), ds));
        cfg.setMapUnderscoreToCamelCase(true);
        MybatisPlusInterceptor plugins = new MybatisPlusInterceptor();
        plugins.addInnerInterceptor(new TenantLineInnerInterceptor(() -> new StringValue(ProAuthContext.requireTenantId())));
        plugins.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        plugins.addInnerInterceptor(new PaginationInnerInterceptor());
        cfg.addInterceptor(plugins);
        cfg.addMapper(IotProductMapper.class);
        cfg.addMapper(IotProductSubModelMapper.class);
        cfg.addMapper(IotThingModelMapper.class);
        cfg.addMapper(IotProtocolCodecMapper.class);
        cfg.addMapper(IotGatewayEndpointMapper.class);
        SqlSessionTemplate sql = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(cfg));
        IotTemplateProtocolService protocols = new IotTemplateProtocolService(sql.getMapper(IotProtocolCodecMapper.class),
            sql.getMapper(IotGatewayEndpointMapper.class), new IotSecurityGuard());
        IotProductService target = new IotProductService(sql.getMapper(IotProductMapper.class),
            sql.getMapper(IotThingModelMapper.class), mock(IotTraitTemplateMapper.class), mock(IotDeviceMapper.class),
            new IotTslValidator(), protocols);
        ReflectionTestUtils.setField(target, "catalog", new IotDeploymentCatalogService(client, new IotSecurityGuard()));
        TransactionInterceptor tx = new TransactionInterceptor(new DataSourceTransactionManager(ds), new AnnotationTransactionAttributeSource());
        ProxyFactory proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(tx);
        service = (IotProductService) proxy.getProxy();
        IotProductSubModelService subTarget = new IotProductSubModelService(
            sql.getMapper(IotProductSubModelMapper.class), sql.getMapper(IotProductMapper.class), service);
        ProxyFactory subProxy = new ProxyFactory(subTarget);
        subProxy.setProxyTargetClass(true);
        subProxy.addAdvice(tx);
        subModelService = (IotProductSubModelService) subProxy.getProxy();

        db.update("INSERT INTO iot_product (id,tenant_id,product_key,name,vendor,category,protocol_type,serial_params," +
            "description,is_template,status,published_version) VALUES " +
            "('ups','000000','UPS-001','机柜','Example','动力','SNMP','9600 8N1','适配型号 ACE',1,'PUBLISHED',1)," +
            "('mine','tenant-a','mine','机房',NULL,NULL,'TCP',NULL,NULL,1,'PUBLISHED',1)," +
            "('other','tenant-b','other','它租户',NULL,'其他','COAP',NULL,NULL,1,'PUBLISHED',1)," +
            "('hidden','000000','draft','草稿',NULL,'草稿','TCP',NULL,NULL,1,'DRAFT',0)");
        db.update("INSERT INTO iot_thing_model(id,tenant_id,product_id,version,state,tsl_json) VALUES " +
            "('v1','000000','ups',1,'PUBLISHED',?),('v2','000000','ups',2,'DRAFT','{}')",
            "{\"properties\":[{\"identifier\":\"uptime\",\"dataType\":\"DOUBLE\"}]}");
        db.update("INSERT INTO iot_protocol_codec(id,tenant_id,product_id,name,codec_type,script_content,mapping_json,enabled,del_flag) VALUES " +
            "('ok','000000','ups','有效','TAG_RULE','[D[1]]',?,1,'0')," +
            "('off','000000','ups','停用','TAG_RULE','[D[1]]',NULL,0,'0')," +
            "('del','000000','ups','删除','TAG_RULE','[D[1]]',NULL,1,'1')," +
            "('bad','tenant-b','ups','错绑','TAG_RULE','[D[1]]',NULL,1,'0')", "{\"field0\":\"uptime\"}");
        db.update("INSERT INTO iot_gateway_endpoint(id,tenant_id,product_id,name,protocol_type,port,transport_mode," +
            "register_mapping_json,snmp_version,codec_id,del_flag) VALUES " +
            "('e1','000000','ups','SNMP','SNMP',161,'CLIENT_POLL',?,'v2c',NULL,'0')," +
            "('e2','000000','ups','TCP','TCP',3000,'SERVER',NULL,NULL,'ok','0')," +
            "('e3','000000','ups','删除','MODBUS_TCP',502,'CLIENT_POLL','[{}]',NULL,NULL,'1')," +
            "('e4','tenant-b','ups','错绑','MODBUS_TCP',502,'CLIENT_POLL','[{}]',NULL,NULL,'0')",
            "[{\"identifier\":\"uptime\",\"oid\":\"1.3.6.1.2.1.1.3.0\",\"scale\":0.01}]");
    }

    @AfterEach
    void close() throws Exception {
        ProAuthContext.clearTestActor();
        TenantContextHolder.clear();
        if (lifetime != null) lifetime.close();
    }

    @Test
    void searchFiltersAndCountsAreScopedByBothProductAndTenant() {
        // A newly created template with no mappings must not bury ready-to-use templates.
        db.update("UPDATE iot_product SET create_time='2000-01-01 00:00:00' WHERE id='ups'");
        Map<String, Object> result = service.pageTemplates(null, null, null, 1, 1);
        assertEquals(2L, result.get("total"));
        assertEquals(2, ((List<?>) result.get("categories")).size());
        assertFalse(((List<?>) result.get("protocols")).contains("COAP"));
        IotTemplateSummary first = row(result);
        assertEquals("ups", first.getId());
        assertEquals("9600 8N1", first.getSerialParams());
        assertTrue(first.isHasSnmp());
        assertFalse(first.isHasModbus());
        assertEquals(1, first.getCodecCount());
        assertEquals(2, first.getEndpointCount());
        assertEquals("mine", row(service.pageTemplates(null, null, null, 2, 1)).getId());
        assertEquals("ups", row(service.pageTemplates(" ACE ", "动力", "SNMP", 1, 12)).getId());
        assertEquals("ups", row(service.pageTemplates("Example", null, null, 1, 12)).getId());
        assertEquals("mine", row(service.pageTemplates(null, "未分类", "TCP", 1, 12)).getId());
        assertEquals(1L, service.pageTemplates(null, null, null, 1, 1, true).get("total"));
        assertEquals(0L, service.pageTemplates(null, "未分类", "TCP", 1, 12, true).get("total"));
        assertEquals(0L, service.pageTemplates("Example", null, "TCP", 1, 12).get("total"));
        assertEquals(0L, service.pageTemplates("%", null, null, 1, 12).get("total"));
        assertEquals(0L, service.pageTemplates("_", null, null, 1, 12).get("total"));
        assertEquals(0L, service.pageTemplates("' OR 'x'='x", null, null, 1, 12).get("total"));
        assertEquals(0L, service.pageTemplates(null, "动力' OR 1=1 --", null, 1, 12).get("total"));
        assertEquals("ups", row(service.pageTemplates("example", null, null, 1, 12)).getId());
        db.update("INSERT INTO iot_product(id,tenant_id,product_key,name,is_template,status,published_version) " +
            "VALUES('fresh','000000','fresh','无映射',1,'PUBLISHED',1)");
        assertEquals("ups", row(service.pageTemplates(null, null, null, 1, 1)).getId());
    }

    @Test
    void plazaScopeImportAndTenantIsolation() {
        String uid = "model-1234567890123456789012345678901234567890";
        JSONObject detail = JSONUtil.parseObj("{name:'机柜',code:'UPS',version:'1.2',node_type:'GATEWAY',protocol_type:'SNMP',"
            + "data_format:'TSL_JSON',properties:[{identifier:'uptime',dataType:'DOUBLE'}],events:[],services:[],"
            + "protocol_mappings:[{name:'read',protocol_type:'SNMP',snmp_version:'v2c',port:161,transport_mode:'CLIENT_POLL',"
            + "host:'private',community:'private',register_mappings:[{identifier:'uptime',oid:'1.3.6.1.2.1.1.3.0',writeFunctionCode:6}]}],"
            + "parsers:[{uid:'rule',version:'2',name:'温度',codec_type:'TAG_RULE',status:1},{status:0},"
            + "{codec_type:'SNMP_OID'},{codec_type:'MODBUS_MAP'}]}").set("uid", uid);
        detail.getJSONArray("parsers").getJSONObject(0).set("script", "{\"rule\":\"[D[1]]\"}");
        when(client.getPublicThingModelDetail(uid)).thenReturn(detail);
        when(client.listPublicThingModels(null,null,null,false,"MAIN",1,12))
            .thenReturn(new JSONObject().set("list", java.util.Collections.singletonList(detail)).set("count", 1));
        String id = "plaza:" + uid;
        assertEquals(id, row(service.pageTemplates(null,null,null,1,12,false,null,"PLAZA")).getId());
        assertEquals(400, assertThrows(ServiceException.class, () -> service.cloneSubDeviceFromTemplate(id,null)).getCode());
        IotProduct parent = service.cloneFromTemplate(id,null);
        assertEquals(id, parent.getSourceTemplateId());
        assertEquals(uid, parent.getSourceDeploymentUid());
        assertEquals(1, db.queryForObject("select count(*) from iot_protocol_codec where product_id=?", Integer.class, parent.getId()));
        assertEquals("1.2", parent.getSourceDeploymentVersion());
        assertTrue(db.queryForObject("select tsl_json from iot_thing_model where product_id=? and state='DRAFT' and version=1", String.class,parent.getId()).contains("uptime"));
        assertFalse(db.queryForObject("select register_mapping_json from iot_gateway_endpoint where product_id=? and status='STOPPED' and host is null and snmp_community is null",String.class,parent.getId()).contains("writeFunctionCode"));
        assertEquals("[D[1]]",db.queryForObject("select script_content from iot_protocol_codec where product_id=? and source_parser_uid='rule' and source_parser_version='2'",String.class,parent.getId()));
        service.saveAsTemplate(parent.getId());
        Map<String,Object> saved = service.pageTemplates(null,null,null,1,12,false,"MAIN","TENANT");
        assertEquals(1L,saved.get("total"));
        assertEquals("TENANT",row(saved).getTemplateSource());
        detail.set("node_type", "SUB_DEVICE");
        assertEquals(400,assertThrows(ServiceException.class, () -> service.cloneFromTemplate(id,null)).getCode());
        subModelService.cloneTemplateAndAttachSubModel(parent.getId(),id,null,"room");
        assertEquals(1,subModelService.listSubModels(parent.getId()).size());
        detail.getJSONArray("parsers").getJSONObject(0).set("script", "os.execute('bad')");
        assertThrows(ServiceException.class, () -> service.cloneSubDeviceFromTemplate(id,null));
        assertEquals(2,db.queryForObject("select count(*) from iot_product where source_template_id=?",Integer.class,id));
    }

    @Test
    void serialTemplateKeepsLua() {
        JSONObject detail = JSONUtil.parseObj("{uid:'serial',name:'Meter',code:'Meter',version:'1',node_type:'DIRECT',"
            + "protocol_type:'SERIAL',data_format:'TSL_JSON',properties:[{identifier:'value',dataType:'DOUBLE'}],events:[],services:[],"
            + "parsers:[{uid:'lua',name:'Meter',language:'Lua',verify_status:'TEMPLATE',codec_type:'SANDBOX_SCRIPT',"
            + "script:'function decode(hex,text,bytes) return {value=1} end'}]}");
        when(client.getPublicThingModelDetail("serial")).thenReturn(detail);
        IotProduct product = service.cloneFromTemplate("plaza:serial", null);
        assertEquals(detail.getJSONArray("parsers").getJSONObject(0).getStr("script"), db.queryForObject(
            "select script_content from iot_protocol_codec where product_id=? and source_parser_uid='lua'", String.class, product.getId()));
    }

    private IotTemplateSummary row(Map<String, Object> results) {
        List<?> records = (List<?>) results.get("rows");
        assertEquals(1, records.size());
        return (IotTemplateSummary) records.get(0);
    }

    @Test
    void cloneThenSaveAndCloneAgainKeepsRulesWithoutIdentityCredentialsOrWrites() {
        IotProduct clone = service.cloneFromTemplate("ups", "电源");
        assertEquals("DRAFT", clone.getStatus());
        assertEquals(0, clone.getPublishedVersion());
        assertEquals("动力", clone.getCategory());
        assertEquals("9600 8N1", clone.getSerialParams());
        assertEquals("tenant-a", clone.getTenantId());
        assertTrue(service.resolveEffectiveTslJson(clone.getId(), "tenant-a").contains("uptime"));
        String draftCodec = checkCopiedProtocol(clone.getId(), "ok");

        db.update("UPDATE iot_gateway_endpoint SET status='RUNNING',host='192.0.2.2',device_id='device-x',active_port=161," +
            "snmp_community='ENC:placeholder',last_error='test',received_count=88,last_message_at=CURRENT_TIMESTAMP " +
            "WHERE product_id=? AND protocol_type='SNMP'", clone.getId());
        db.update("INSERT INTO iot_gateway_endpoint(id,tenant_id,product_id,name,protocol_type,port,transport_mode," +
            "register_mapping_json) VALUES('mb','tenant-a',?,'test','MODBUS_TCP',502,'CLIENT_POLL',?)", clone.getId(),
            "[{\"identifier\":\"uptime\",\"address\":0,\"functionCode\":3,\"writeFunctionCode\":6," +
            "\"dataType\":\"UINT16\",\"scale\":0.5,\"password\":\"private\"}]");

        IotProduct saved = service.saveAsTemplate(clone.getId());
        assertEquals(1, saved.getIsTemplate());
        assertEquals("PUBLISHED", saved.getStatus());
        assertEquals(1, saved.getPublishedVersion());
        String savedCodec = checkCopiedProtocol(saved.getId(), draftCodec);
        IotProduct next = service.cloneFromTemplate(saved.getId(), null);
        checkCopiedProtocol(next.getId(), savedCodec);
        for (String id : new String[]{saved.getId(), next.getId(), service.saveAsTemplate(next.getId()).getId()}) {
            String mapping = db.queryForObject("SELECT register_mapping_json FROM iot_gateway_endpoint " +
                "WHERE product_id=? AND protocol_type='MODBUS_TCP'", String.class, id);
            assertFalse(mapping.contains("writeFunctionCode"));
            assertFalse(mapping.contains("private"));
            assertTrue(mapping.contains("UINT16"));
        }
        assertTrue(row(service.pageTemplates("电源", "动力", "SNMP", 1, 1)).isHasModbus());
    }

    private String checkCopiedProtocol(String product, String oldCodec) {
        String codec = db.queryForObject("SELECT id FROM iot_protocol_codec WHERE product_id=? AND tenant_id='tenant-a' " +
            "AND enabled=1 AND codec_type='TAG_RULE' AND script_content='[D[1]]' AND mapping_json LIKE '%uptime%'", String.class, product);
        assertNotEquals(oldCodec, codec);
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM iot_protocol_codec WHERE product_id=?", Integer.class, product));
        assertEquals(codec, db.queryForObject("SELECT codec_id FROM iot_gateway_endpoint WHERE product_id=? " +
            "AND tenant_id='tenant-a' AND protocol_type='TCP'", String.class, product));
        String json = db.queryForObject("SELECT register_mapping_json FROM iot_gateway_endpoint WHERE product_id=? " +
            "AND tenant_id='tenant-a' AND protocol_type='SNMP' AND port=161 AND snmp_version='v2c' " +
            "AND host IS NULL AND device_id IS NULL AND snmp_community IS NULL AND status='STOPPED' AND received_count=0 " +
            "AND active_port IS NULL AND last_message_at IS NULL AND last_error IS NULL AND revision=1", String.class, product);
        JSONObject point = JSONUtil.parseArray(json).getJSONObject(0);
        assertEquals("1.3.6.1.2.1.1.3.0", point.getStr("oid"));
        assertEquals(0.01, point.getDouble("scale"));
        return codec;
    }

    @Test
    void detailSelectionsFollowThePublishedSchemaAndSurviveCopying() {
        String initial = "{properties:[{identifier:'cpu_usage',dataType:'INT'}],"
            + "viewConfig:{defaultViewKeys:['detail','shadow'],detail:{"
            + "baseFields:['deviceName','online'],properties:['cpu_usage']}}}";
        String edited = "{properties:[{identifier:'cpu_usage',dataType:'INT'}],"
            + "viewConfig:{defaultViewKeys:[],detail:{baseFields:[],properties:[]}}}";
        IotProduct input = new IotProduct();
        input.setName("边缘网关");
        String id = service.createProduct(input, initial).getId();
        JSONObject v1 = new IotTslValidator().normalizeAndValidateTsl(initial).getJSONObject("viewConfig");
        JSONObject v2 = new IotTslValidator().normalizeAndValidateTsl(edited).getJSONObject("viewConfig");
        assertEquals(1, v1.getJSONObject("detail").getJSONArray("properties").size());
        assertEquals(0, v2.getJSONArray("defaultViewKeys").size());
        assertEquals(0, v2.getJSONObject("detail").getJSONArray("baseFields").size());
        assertEquals(v1, ((JSONObject) service.getTslOverview(id).get("tsl")).getJSONObject("viewConfig"));
        assertEquals(1, service.publishTsl(id).getVersion());
        IotProduct patch = new IotProduct();
        patch.setName("新网关");
        patch.setTenantId("tenant-b");
        patch.setPublishedVersion(55);
        IotThingModel draft = service.saveTsl(id, edited, null, patch, false);
        assertEquals(2, draft.getVersion());
        assertEquals("DRAFT", draft.getState());
        assertEquals("新网关", service.getProduct(id).getName());
        assertEquals(1, service.getProduct(id).getPublishedVersion());
        assertEquals(v2, ((JSONObject) service.getTslOverview(id).get("tsl")).getJSONObject("viewConfig"));
        assertEquals(v1, JSONUtil.parseObj(service.resolveEffectiveTslJson(id, "tenant-a")).getJSONObject("viewConfig"));
        String cloneId = service.cloneFromTemplate(service.saveAsTemplate(id).getId(), null).getId();
        assertEquals(v1, JSONUtil.parseObj(service.resolveLatestTslJson(cloneId, "tenant-a")).getJSONObject("viewConfig"));
        IotThingModel published = service.saveTsl(id, edited, null, patch, true);
        assertEquals(draft.getId(), published.getId());
        assertEquals("PUBLISHED", published.getState());
        assertEquals(2, service.getProduct(id).getPublishedVersion());
        assertEquals(v2, JSONUtil.parseObj(service.resolveEffectiveTslJson(id, "tenant-a")).getJSONObject("viewConfig"));
        assertEquals(3, service.saveTsl(id, initial, null, null, true).getVersion());
        List<IotThingModel> versions = service.listModelVersions(id, "tenant-a");
        assertEquals(3, versions.size());
        assertEquals(v2, JSONUtil.parseObj(versions.get(1).getTslJson()).getJSONObject("viewConfig"));
        assertEquals(v1, JSONUtil.parseObj(versions.get(2).getTslJson()).getJSONObject("viewConfig"));
    }

    @Test
    void invalidDetailFieldsCannotPublishOrPartiallyUpdateTheProduct() {
        IotProduct input = new IotProduct();
        input.setName("网关");
        String id = service.createProduct(input, "{}").getId();
        assertFalse(((JSONObject) service.getTslOverview(id).get("tsl")).containsKey("viewConfig"));
        input.setName("错误草稿");
        for (String schema : new String[] {
            "", "{", "{properties:{}}", "{events:[1]}", "{viewConfig:[]}",
            "{viewConfig:{defaultViewKeys:['unknown']}}",
            "{viewConfig:{defaultViewKeys:['detail','detail']}}",
            "{viewConfig:{detail:{baseFields:[]}}}",
            "{viewConfig:{detail:{baseFields:'deviceId',properties:[]}}}",
            "{viewConfig:{detail:{baseFields:['secret'],properties:[]}}}",
            "{viewConfig:{detail:{baseFields:[],properties:['missing']}}}"
        }) {
            ServiceException error = assertThrows(ServiceException.class,
                () -> service.saveTsl(id, schema, null, input, true), schema);
            assertEquals(400, error.getCode());
        }
        assertEquals("网关", service.getProduct(id).getName());
        assertEquals(0, service.getProduct(id).getPublishedVersion());
        assertEquals(1, service.listModelVersions(id, "tenant-a").size());
        assertEquals("DRAFT", service.listModelVersions(id, "tenant-a").get(0).getState());
        TenantContextHolder.setTenantId("tenant-b");
        assertThrows(ServiceException.class, () -> service.saveTsl(id, "{}", null, input, true));
    }

    @Test
    void actualFacilitySeedRoundTripsAcrossTenantsWithNoRuntimeState() throws Exception {
        IotTestSchema.execute(db.getDataSource(), "V2_0_0_012__pro_facility_templates.sql");
        IotTestSchema.execute(db.getDataSource(), "V2_0_0_015__pro_template_node_type_and_sub_library.sql");
        Long mainMapped = db.queryForObject("SELECT COUNT(DISTINCT e.product_id) FROM iot_gateway_endpoint e " +
            "JOIN iot_product p ON p.id=e.product_id WHERE e.product_id LIKE 'env-%' AND p.node_type<>'SUB_DEVICE' " +
            "AND e.protocol_type IN ('MODBUS_TCP','MODBUS_RTU','SNMP')", Long.class);
        Long subMapped = db.queryForObject("SELECT COUNT(DISTINCT e.product_id) FROM iot_gateway_endpoint e " +
            "JOIN iot_product p ON p.id=e.product_id WHERE e.product_id LIKE 'env-%' AND p.node_type='SUB_DEVICE' " +
            "AND e.protocol_type IN ('MODBUS_TCP','MODBUS_RTU','SNMP')", Long.class);
        // Include the one mapped DIRECT fixture installed by setUp().
        assertEquals(mainMapped + 1, service.pageTemplates(null, null, null, 1, 12, true, "MAIN").get("total"));
        assertEquals(subMapped, service.pageTemplates(null, null, null, 1, 12, true, "SUB_DEVICE").get("total"));

        // Top-level library must exclude SUB_DEVICE categories like 漏水 / 电量仪; sub-device library must exclude 服务器 / 交换机.
        List<?> mainCategories = (List<?>) service.pageTemplates(null, null, null, 1, 12, false, "MAIN").get("categories");
        List<?> subCategories = (List<?>) service.pageTemplates(null, null, null, 1, 12, false, "SUB_DEVICE").get("categories");
        assertFalse(mainCategories.contains("漏水"));
        assertFalse(mainCategories.contains("电量仪"));
        assertTrue(subCategories.contains("漏水"));
        assertTrue(subCategories.contains("电量仪"));
        assertFalse(subCategories.contains("服务器"));
        assertFalse(subCategories.contains("交换机"));

        // Sub-device template cannot be cloned as a standalone top-level model.
        ServiceException blockedTop = assertThrows(ServiceException.class, () -> service.cloneFromTemplate("env-a223", null));
        assertEquals(400, blockedTop.getCode());
        // Main template cannot be cloned via sub-device template endpoint.
        ServiceException blockedSub = assertThrows(ServiceException.class, () -> service.cloneSubDeviceFromTemplate("env-a76", null));
        assertEquals(400, blockedSub.getCode());

        ObjectMapper json = new ObjectMapper();
        // 1. Main SNMP template round-trip via top-level cloneFromTemplate
        JsonNode snmpPoints = json.readTree(db.queryForObject("SELECT register_mapping_json FROM iot_gateway_endpoint " +
            "WHERE product_id='env-a76' AND tenant_id='000000' AND protocol_type='SNMP'", String.class));
        IotProduct mainFirst = service.cloneFromTemplate("env-a76", null);
        IotProduct mainTemplate = service.saveAsTemplate(mainFirst.getId());
        IotProduct mainSecond = service.cloneFromTemplate(mainTemplate.getId(), null);
        assertEquals("env-a76", mainFirst.getSourceTemplateId());
        assertEquals(mainFirst.getId(), mainTemplate.getSourceTemplateId());
        assertEquals(mainTemplate.getId(), mainSecond.getSourceTemplateId());
        for (IotProduct target : new IotProduct[]{mainFirst, mainTemplate, mainSecond}) {
            String copied = db.queryForObject("SELECT register_mapping_json FROM iot_gateway_endpoint " +
                "WHERE product_id=? AND tenant_id='tenant-a' AND protocol_type='SNMP' AND host IS NULL AND device_id IS NULL " +
                "AND snmp_community IS NULL AND status='STOPPED' AND received_count=0 AND active_port IS NULL " +
                "AND last_message_at IS NULL AND last_error IS NULL", String.class, target.getId());
            assertEquals(snmpPoints, json.readTree(copied));
            String tsl = service.resolveEffectiveTslJson(target.getId(), "tenant-a");
            Map<String, JSONObject> properties = new IotTslValidator().indexProperties(tsl);
            for (JsonNode point : snmpPoints) {
                assertTrue(properties.containsKey(point.path("identifier").asText()));
            }
        }

        // 2. Sub-device Modbus RTU template clones & attaches atomically to a parent gateway product
        IotProduct parentGw = service.cloneFromTemplate("env-a533", "机房采集主机");
        assertEquals("GATEWAY", parentGw.getNodeType());
        JsonNode modbusPoints = json.readTree(db.queryForObject("SELECT register_mapping_json FROM iot_gateway_endpoint " +
            "WHERE product_id='env-a223' AND tenant_id='000000' AND protocol_type='MODBUS_RTU'", String.class));
        Map<String, Object> attached = subModelService.cloneTemplateAndAttachSubModel(parentGw.getId(), "env-a223", null, "配电室电表");
        IotProduct subCloned = (IotProduct) attached.get("subProduct");
        assertEquals("SUB_DEVICE", subCloned.getNodeType());
        assertEquals("配电室电表", attached.get("displayAlias"));
        assertEquals("env-a223", subCloned.getSourceTemplateId());
        assertEquals(1, subModelService.listSubModels(parentGw.getId()).size());
        // Top-level MAIN product list excludes attached sub-device models; unfiltered list preserves them for selectors.
        assertEquals(3, service.listProducts(null, null, "MAIN").size());
        assertEquals(4, service.listProducts(null, null).size());
        // Saving a sub-device model as template puts it into SUB_DEVICE template library, not MAIN.
        IotProduct savedSubTpl = service.saveAsTemplate(subCloned.getId());
        assertEquals("SUB_DEVICE", savedSubTpl.getNodeType());
        assertEquals(0L, service.pageTemplates(savedSubTpl.getName(), null, null, 1, 12, false, "MAIN").get("total"));
        assertEquals(1L, service.pageTemplates(savedSubTpl.getName(), null, null, 1, 12, false, "SUB_DEVICE").get("total"));
        String copiedModbus = db.queryForObject("SELECT register_mapping_json FROM iot_gateway_endpoint " +
            "WHERE product_id=? AND tenant_id='tenant-a' AND protocol_type='MODBUS_RTU' AND host IS NULL AND device_id IS NULL " +
            "AND status='STOPPED' AND received_count=0", String.class, subCloned.getId());
        assertEquals(modbusPoints, json.readTree(copiedModbus));
    }

    @Test
    void topLevelProductCannotBeMutatedIntoSubDeviceAndInvalidScopeIsRejected() {
        IotProduct main = service.cloneFromTemplate("ups", "测试主设备");
        IotProduct patch = new IotProduct();
        patch.setNodeType("SUB_DEVICE");
        ServiceException ex = assertThrows(ServiceException.class, () -> service.updateProduct(main.getId(), patch));
        assertEquals(400, ex.getCode());
        ServiceException badScope = assertThrows(ServiceException.class,
            () -> service.pageTemplates(null, null, null, 1, 12, false, "INVALID"));
        assertEquals(400, badScope.getCode());
    }

    @Test
    void savedTemplatesRemainPrivateEvenWhenCreatedBySystemTenant() {
        TenantContextHolder.setTenantId("000000");
        IotProduct input = new IotProduct();
        input.setTenantId("tenant-b");
        input.setIsTemplate(1);
        input.setName("私有机柜");
        input.setDetailHtml("<p>安装说明</p>");
        IotProduct blank = service.createProduct(input, "{}");
        assertEquals(0, blank.getIsTemplate());
        assertEquals("000000", blank.getTenantId());
        IotProduct fromBlank = service.saveAsTemplate(blank.getId());
        IotProduct cloned = service.cloneFromTemplate("ups", "私有电源");
        IotProduct fromSeed = service.saveAsTemplate(cloned.getId());
        IotProduct roundTrip = service.cloneFromTemplate(fromBlank.getId(), null);
        assertEquals("<p>安装说明</p>", service.getProduct(roundTrip.getId()).getDetailHtml());
        IotProduct fromSaved = service.saveAsTemplate(roundTrip.getId());
        assertEquals(3L, service.pageTemplates("私有", null, null, 1, 12).get("total"));
        assertEquals(4, service.listTemplates().size());
        TenantContextHolder.setTenantId("tenant-a");
        assertEquals(0L, service.pageTemplates("私有", null, null, 1, 12).get("total"));
        assertEquals(2, service.listTemplates().size());
        for (IotProduct template : new IotProduct[]{fromBlank, fromSeed, fromSaved}) {
            assertThrows(ServiceException.class, () -> service.cloneFromTemplate(template.getId(), null));
        }
        assertThrows(ServiceException.class, () -> service.cloneFromTemplate("ups' OR 1=1 --", null));
    }

    @Test
    void anotherTenantDraftOrTemplateCannotActAsARegularProduct() {
        assertThrows(ServiceException.class, () -> service.cloneFromTemplate("other", null));
        assertThrows(ServiceException.class, () -> service.cloneFromTemplate("hidden", null));
        assertThrows(ServiceException.class, () -> service.saveAsTemplate("mine"));
        assertThrows(ServiceException.class, () -> service.getProduct("mine"));
        db.update("UPDATE iot_thing_model SET tenant_id='tenant-b' WHERE id='v1'");
        assertThrows(ServiceException.class, () -> service.cloneFromTemplate("ups", null));
        TenantContextHolder.clear();
        assertThrows(ServiceException.class, () -> service.pageTemplates(null, null, null, 1, 10));
    }

    @Test
    void orphanedRuleOrEmbeddedCredentialRollsBackEntireCopy() {
        db.update("UPDATE iot_gateway_endpoint SET codec_id='off' WHERE id='e2'");
        assertThrows(ServiceException.class, () -> service.cloneFromTemplate("ups", null));
        db.update("UPDATE iot_gateway_endpoint SET codec_id='ok' WHERE id='e2'");
        db.update("UPDATE iot_protocol_codec SET script_content=? WHERE id='ok'", "let snmpCommunity='sensitive'");
        ServiceException rejected = assertThrows(ServiceException.class, () -> service.cloneFromTemplate("ups", null));
        assertFalse(rejected.getMessage().contains("sensitive"));
        db.update("UPDATE iot_protocol_codec SET script_content='load(driver.dll)' WHERE id='ok'");
        assertThrows(ServiceException.class, () -> service.cloneFromTemplate("ups", null));
        for (String table : new String[]{"iot_product", "iot_gateway_endpoint", "iot_protocol_codec", "iot_thing_model"}) {
            int rows = db.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE tenant_id='tenant-a'", Integer.class);
            assertEquals("iot_product".equals(table) ? 1 : 0, rows);
        }
    }
}
