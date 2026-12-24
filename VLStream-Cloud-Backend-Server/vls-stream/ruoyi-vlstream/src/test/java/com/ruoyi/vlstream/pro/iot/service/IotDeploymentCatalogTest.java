package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONObject;
import com.ruoyi.vlstream.pro.iot.controller.IotPlazaCatalogController;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.test.vlstream.config.ModelHubProperties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

@Tag("dev")
class IotDeploymentCatalogTest {
    private final RestTemplate rest = new RestTemplate();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
    private final IotDeploymentCatalogService catalog;

    IotDeploymentCatalogTest() {
        ModelHubProperties config = new ModelHubProperties();
        config.setBaseUrl("https://catalog/");
        config.setGuestToken("guest");
        config.setAppId("app");
        config.setSecretKey("test");
        catalog = new IotDeploymentCatalogService(new IotDeploymentCatalogClient(config, rest), new IotSecurityGuard());
    }

    @Test
    void publicContract() {
        server.expect(requestTo("https://catalog/thingModel/v1/publicList")).andExpect(method(HttpMethod.POST))
            .andExpect(header("accesstoken","guest")).andExpect(header("appid","app"))
            .andExpect(header("secretkey","test")).andExpect(header("requesttype","app"))
            .andExpect(content().json("{\"accessToken\":\"guest\",\"node_scope\":\"SUB_DEVICE\",\"mapped_only\":true,\"page\":2,\"pagesize\":12,\"protocol_type\":\"SNMP\",\"sort\":\"comprehensive\"}"))
            .andRespond(withSuccess("{code:200,data:{list:[{uid:'tm',has_snmp:true}],count:15}}",MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://catalog/thingModel/v1/publicDetail")).andExpect(content().json("{\"uid\":\"tm\",\"accessToken\":\"guest\"}",true))
            .andRespond(withSuccess("{code:200,data:{uid:'tm',properties:[]}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://catalog/parser/v1/publicList")).andExpect(content().json(
            "{\"prefer_thing_model_uid\":\"tm\",\"codec_type\":\"TAG_RULE\",\"parser_kind\":\"SCRIPT\",\"verify_status\":\"TEMPLATE\"}"))
            .andRespond(withSuccess("{code:200,data:{list:[{uid:'p',codec_type:'TAG_RULE',verify_status:'TEMPLATE',source_reference:'Manual'}],"
                + "count:1,codec_types:['TAG_RULE'],verify_statuses:['TEMPLATE']}}",MediaType.APPLICATION_JSON));
        parser("{\"rule\":\"[D[1]]\"}");
        assertEquals(15L,catalog.listPublicThingModels(null,null,"SNMP",true,"SUB_DEVICE",2,12).get("total"));
        assertNotNull(catalog.getPublicThingModelDetail("tm").getJSONArray("properties"));
        Object body = new IotPlazaCatalogController(catalog).list(null,null,"TAG_RULE",null,null,"tm","SCRIPT","TEMPLATE",1,10).getBody();
        Map<?, ?> list = (Map<?, ?>) ((org.springblade.core.tool.api.R<?>) body).getData();
        assertNotNull(list.get("codecTypes"));
        assertEquals("[\"TEMPLATE\"]", list.get("verifyStatuses").toString());
        Map<?, ?> row = (Map<?, ?>) ((java.util.List<?>) list.get("rows")).get(0);
        assertEquals("Manual", row.get("sourceReference"));
        assertEquals("TEMPLATE", row.get("verifyStatus"));
        Map<String,Object> info = catalog.getPublicParserDetail("p");
        assertEquals("[D[1]]",info.get("scriptContent"));
        assertEquals("",info.get("mappingJson"));
        server.verify();
    }

    private void parser(String script) {
        parser("TAG_RULE", script);
    }

    private void parser(String type, String script) {
        JSONObject data = new JSONObject().set("uid","p").set("name","rule").set("codec_type",type).set("script",script)
            .set("verify_status", "VERIFIED").set("source_reference", "Manual");
        server.expect(requestTo("https://catalog/parser/v1/publicDetail"))
            .andRespond(withSuccess(new JSONObject().set("code",200).set("data",data).toString(),MediaType.APPLICATION_JSON));
    }

    @Test
    void acceptsOnlyPortableReadMaps() {
        String snmp = "{\"protocol_type\":\"SNMP\",\"register_mappings\":[{\"identifier\":\"temp\",\"oid\":\"1.3.6.1.2.1\"}]}";
        String modbus = "{\"protocol_type\":\"MODBUS_TCP\",\"register_mappings\":[{\"identifier\":\"temp\",\"address\":2}]}";
        parser("SNMP_OID", snmp);
        parser("MODBUS_MAP", modbus);
        parser("SNMP_OID", snmp.replace("1.3.6.1.2.1", "bad"));
        parser("MODBUS_MAP", modbus.replace(":2", ":65536"));
        parser("MODBUS_MAP", modbus.replace(":2", ":2,\"writeFunctionCode\":6"));
        parser("SNMP_OID", modbus);
        parser("SNMP_OID", snmp + " {}");
        for (String key : new String[]{"host", "snmpCommunity", "credentials", "password"}) {
            parser("SNMP_OID", new JSONObject(snmp).set(key, "private").toString());
        }
        for (String protocol : new String[]{"SNMP", "MODBUS_TCP"}) {
            Map<String, Object> result = catalog.getPublicParserDetail("p");
            assertEquals(protocol, ((Map<?, ?>) result.get("pointMap")).get("protocol_type"));
            assertEquals(1, result.get("pointCount"));
            assertEquals("Manual", result.get("sourceReference"));
            assertEquals("VERIFIED", result.get("verifyStatus"));
            assertTrue(result.get("registerMappingJson").toString().contains("temp"));
            assertTrue(result.get("scriptContent").toString().contains("\n"));
        }
        for (int index = 0; index < 9; index++) {
            assertEquals(400, assertThrows(ServiceException.class, () -> catalog.getPublicParserDetail("p")).getCode());
        }
        server.verify();
    }

    @Test
    void blocksUnsafeDefinitionsAndReportsFailures() {
        parser("bad.dll");
        parser("os.execute('bad')");
        parser("password=bad");
        server.expect(anything()).andRespond(withServerError());
        server.expect(anything()).andRespond(withSuccess("{code:500}",MediaType.APPLICATION_JSON));
        server.expect(anything()).andRespond(withSuccess("{code:4009}",MediaType.APPLICATION_JSON));
        server.expect(anything()).andRespond(request -> { throw new java.io.IOException(); });
        for (int status : new int[]{400,400,400,502,502,404,502}) {
            assertEquals(status,assertThrows(ServiceException.class, () -> catalog.getPublicParserDetail("p")).getCode());
        }
        server.verify();
    }
}
