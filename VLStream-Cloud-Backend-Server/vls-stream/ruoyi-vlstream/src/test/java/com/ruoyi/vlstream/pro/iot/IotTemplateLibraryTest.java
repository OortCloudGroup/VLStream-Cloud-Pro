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
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotTraitTemplateMapper;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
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

    @BeforeEach
    void setUp() throws Exception {
        TenantContextHolder.setTenantId("tenant-a");
        ProAuthContext.setTestActor("alice", "alice", false);
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
        lifetime = ds.getConnection();
        db = new JdbcTemplate(ds);
        IotTestSchema.initialize(ds);
        MybatisConfiguration cfg = new MybatisConfiguration(new Environment("test", new SpringManagedTransactionFactory(), ds));
        cfg.setMapUnderscoreToCamelCase(true);
        MybatisPlusInterceptor plugins = new MybatisPlusInterceptor();
        plugins.addInnerInterceptor(new TenantLineInnerInterceptor(() -> new StringValue(ProAuthContext.requireTenantId())));
        plugins.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        plugins.addInnerInterceptor(new PaginationInnerInterceptor());
        cfg.addInterceptor(plugins);
        cfg.addMapper(IotProductMapper.class);
        cfg.addMapper(IotThingModelMapper.class);
        cfg.addMapper(IotProtocolCodecMapper.class);
        cfg.addMapper(IotGatewayEndpointMapper.class);
        SqlSessionTemplate sql = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(cfg));
        IotTemplateProtocolService protocols = new IotTemplateProtocolService(sql.getMapper(IotProtocolCodecMapper.class),
            sql.getMapper(IotGatewayEndpointMapper.class), new IotSecurityGuard());
        IotProductService target = new IotProductService(sql.getMapper(IotProductMapper.class),
            sql.getMapper(IotThingModelMapper.class), mock(IotTraitTemplateMapper.class), mock(IotDeviceMapper.class),
            new IotTslValidator(), protocols);
        ProxyFactory proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(ds), new AnnotationTransactionAttributeSource()));
        service = (IotProductService) proxy.getProxy();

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
        Long count = db.queryForObject("SELECT COUNT(DISTINCT product_id) FROM iot_gateway_endpoint " +
            "WHERE product_id LIKE 'env-%' AND protocol_type IN ('MODBUS_TCP','MODBUS_RTU','SNMP')", Long.class);
        // Include the one mapped fixture installed by setUp().
        assertEquals(count + 1, service.pageTemplates(null, null, null, 1, 12, true).get("total"));
        ObjectMapper json = new ObjectMapper();
        for (String seedId : new String[]{"env-a76", "env-a223"}) {
            String protocol = "env-a76".equals(seedId) ? "SNMP" : "MODBUS_RTU";
            JsonNode points = json.readTree(db.queryForObject("SELECT register_mapping_json FROM iot_gateway_endpoint " +
                "WHERE product_id=? AND tenant_id='000000' AND protocol_type=?", String.class, seedId, protocol));
            assertTrue(points.isArray() && !points.isEmpty());
            IotProduct first = service.cloneFromTemplate(seedId, null);
            IotProduct template = service.saveAsTemplate(first.getId());
            IotProduct second = service.cloneFromTemplate(template.getId(), null);
            assertEquals(seedId, first.getSourceTemplateId());
            assertEquals(first.getId(), template.getSourceTemplateId());
            assertEquals(template.getId(), second.getSourceTemplateId());
            for (IotProduct target : new IotProduct[]{first, template, second}) {
                String copied = db.queryForObject("SELECT register_mapping_json FROM iot_gateway_endpoint " +
                    "WHERE product_id=? AND tenant_id='tenant-a' AND protocol_type=? AND host IS NULL AND device_id IS NULL " +
                    "AND snmp_community IS NULL AND status='STOPPED' AND received_count=0 AND active_port IS NULL " +
                    "AND last_message_at IS NULL AND last_error IS NULL", String.class, target.getId(), protocol);
                assertEquals(points, json.readTree(copied));
                String tsl = service.resolveEffectiveTslJson(target.getId(), "tenant-a");
                Map<String, JSONObject> properties = new IotTslValidator().indexProperties(tsl);
                for (JsonNode point : points) {
                    assertTrue(properties.containsKey(point.path("identifier").asText()));
                }
            }
        }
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
