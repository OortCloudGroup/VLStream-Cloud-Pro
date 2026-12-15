package com.ruoyi.vlstream.pro.iot;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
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

import java.sql.Connection;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class IotDeviceDetailViewTest {
    private Connection lifetime;
    private JdbcTemplate db;
    private IotDeviceService service;

    @BeforeEach
    void setUp() throws Exception {
        TenantContextHolder.setTenantId("a");
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
        lifetime = ds.getConnection();
        db = new JdbcTemplate(ds);
        IotTestSchema.createTables(db, "V2_0_0_001__pro_iot_core.sql",
            "iot_device", "iot_device_shadow", "iot_product", "iot_thing_model");
        MybatisConfiguration cfg = new MybatisConfiguration(new Environment("test", new SpringManagedTransactionFactory(), ds));
        cfg.setMapUnderscoreToCamelCase(true);
        MybatisPlusInterceptor plugins = new MybatisPlusInterceptor();
        plugins.addInnerInterceptor(new TenantLineInnerInterceptor(() -> new StringValue(ProAuthContext.requireTenantId())));
        cfg.addInterceptor(plugins);
        cfg.addMapper(IotDeviceMapper.class);
        SqlSessionTemplate sql = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(cfg));
        service = new IotDeviceService(sql.getMapper(IotDeviceMapper.class), null, null);

        db.update("INSERT INTO iot_device (id,tenant_id,device_id,product_id,product_key,device_name,external_adapter_ref_json) " +
            "VALUES ('1','a','cam','p','p','Camera','{\"wvpProtocol\":\"VLSTREAM\"}')");
        db.update("INSERT INTO iot_product (id,tenant_id,product_key,name,published_version) VALUES ('p','a','p','Test',2)");
        db.update("INSERT INTO iot_thing_model(id,tenant_id,product_id,version,state,tsl_json) VALUES " +
            "('old','a','p',1,'PUBLISHED','{}'),('cur','a','p',2,'PUBLISHED',?),('next','a','p',3,'DRAFT','{}')",
            "{\"properties\":[{\"identifier\":\"cpu\",\"name\":\"CPU\",\"dataType\":\"INT\",\"specs\":{\"unit\":\"%\"}}," +
            "{\"identifier\":\"active\",\"dataType\":\"BOOL\"},{\"identifier\":\"hidden\",\"dataType\":\"STRING\"}]," +
            "\"viewConfig\":{\"detail\":{\"baseFields\":[\"deviceName\"],\"properties\":[\"active\",\"cpu\"]}}}");
        db.update("INSERT INTO iot_device_shadow(tenant_id,device_id,reported_json) VALUES ('a','cam',?)",
            "{\"cpu\":0,\"active\":false,\"hidden\":\"secret\",\"orphan\":1}");
    }

    @AfterEach
    void close() throws Exception {
        TenantContextHolder.clear();
        if (lifetime != null) lifetime.close();
    }

    private JsonNode view() {
        return new ObjectMapper().valueToTree(service.getPublishedDetailView("cam", false));
    }

    @Test
    void usesPublishedVersionInSelectionOrderWithoutLeakingOtherShadowValues() {
        JsonNode result = view();
        assertEquals(2, result.path("version").asInt());
        assertEquals("deviceName", result.at("/view/baseFields/0").asText());
        assertEquals(2, result.path("properties").size());
        assertEquals("active", result.at("/properties/0/identifier").asText());
        assertEquals("%", result.at("/properties/1/specs/unit").asText());
        assertEquals(2, result.path("reported").size());
        assertFalse(result.at("/reported/active").asBoolean(true));
        assertEquals(0, result.at("/reported/cpu").asInt(-1));
        assertFalse(result.toString().contains("hidden"));
    }

    @Test
    void includesEnumLabelsForBothEnumAndLegacyStringFields() {
        db.update("UPDATE iot_thing_model SET tsl_json=? WHERE id='cur'",
            "{\"properties\":[{\"identifier\":\"mode\",\"dataType\":\"ENUM\",\"specs\":{\"enumMap\":{\"0\":\"关闭\"}}}," +
            "{\"identifier\":\"resolution\",\"dataType\":\"STRING\",\"specs\":{\"enumMap\":{\"1920x1080\":\"1080P\"}}}]," +
            "\"viewConfig\":{\"detail\":{\"baseFields\":[],\"properties\":[\"mode\",\"resolution\"]}}}");
        db.update("UPDATE iot_device_shadow SET reported_json=?", "{\"mode\":0,\"resolution\":\"1920x1080\"}");
        JsonNode result = view();
        assertEquals("关闭", result.at("/properties/0/specs/enumMap/0").asText());
        assertEquals("1080P", result.at("/properties/1/specs/enumMap/1920x1080").asText());
        assertEquals(0, result.at("/reported/mode").asInt(-1));
        assertEquals("1920x1080", result.at("/reported/resolution").asText());
    }

    @Test
    void preservesDeliberatelyEmptySelectionsButIgnoresLegacyAndDraftModels() {
        db.update("UPDATE iot_thing_model SET tsl_json=? WHERE id='cur'",
            "{\"viewConfig\":{\"detail\":{\"baseFields\":[],\"properties\":[]}}}");
        assertTrue(view().at("/view/baseFields").isArray());
        assertEquals(0, view().path("reported").size());
        db.update("UPDATE iot_product SET published_version=1");
        assertEquals(0, view().size());
        db.update("UPDATE iot_product SET published_version=3");
        assertEquals(0, view().size());
        db.update("UPDATE iot_product SET published_version=0");
        assertEquals(0, view().size());
        assertTrue(service.getPublishedDetailView("unbound", true).isEmpty());
    }

    @Test
    void scopesByTenantAndRestrictsCameraOnlyReadersToVlstreamBindings() {
        TenantContextHolder.setTenantId("other");
        assertEquals(0, view().size());
        TenantContextHolder.setTenantId("a");
        db.update("UPDATE iot_device_shadow SET tenant_id='other'");
        assertEquals(2, view().path("properties").size());
        assertEquals(0, view().path("reported").size());
        db.update("UPDATE iot_device SET external_adapter_ref_json='{\"wvpProtocol\":\"RTSP\"}'");
        assertEquals(0, view().size());
        assertFalse(service.getPublishedDetailView("cam", true).isEmpty());
        db.update("UPDATE iot_product SET del_flag='1'");
        assertTrue(service.getPublishedDetailView("cam", true).isEmpty());
    }
}
