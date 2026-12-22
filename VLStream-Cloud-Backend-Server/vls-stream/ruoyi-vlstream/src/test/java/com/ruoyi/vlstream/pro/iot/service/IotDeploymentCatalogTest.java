package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONObject;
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
        server.expect(requestTo("https://catalog/parser/v1/publicList")).andExpect(content().json("{\"prefer_thing_model_uid\":\"tm\",\"codec_type\":\"TAG_RULE\"}"))
            .andRespond(withSuccess("{code:200,data:{list:[{uid:'p',codec_type:'TAG_RULE'}],count:1,codec_types:['TAG_RULE']}}",MediaType.APPLICATION_JSON));
        parser("{\"rule\":\"[D[1]]\"}");
        assertEquals(15L,catalog.listPublicThingModels(null,null,"SNMP",true,"SUB_DEVICE",2,12).get("total"));
        assertNotNull(catalog.getPublicThingModelDetail("tm").getJSONArray("properties"));
        assertNotNull(catalog.listPublicParsers(null,null,"TAG_RULE",null,null,"tm",1,10).get("codecTypes"));
        Map<String,String> info = catalog.getPublicParserDetail("p");
        assertEquals("[D[1]]",info.get("scriptContent"));
        assertEquals("",info.get("mappingJson"));
        server.verify();
    }

    private void parser(String script) {
        JSONObject data = new JSONObject().set("uid","p").set("name","rule").set("codec_type","TAG_RULE").set("script",script);
        server.expect(requestTo("https://catalog/parser/v1/publicDetail"))
            .andRespond(withSuccess(new JSONObject().set("code",200).set("data",data).toString(),MediaType.APPLICATION_JSON));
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
