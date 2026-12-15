package com.ruoyi.vlstream.pro.iot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.service.IotAiTslGeneratorService;
import com.ruoyi.vlstream.pro.iot.service.IotAiTslGeneratorService.GenerateTslRequest;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.LlmProvider;
import com.ruoyi.vlstream.test.vlstream.service.LlmSystemProviderService;
import com.ruoyi.vlstream.test.vlstream.service.OpenAiVisionClient;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class IotAiTslGeneratorServiceTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String EXISTING = "{\"properties\":[{\"identifier\":\"temp\",\"dataType\":\"INT\",\"name\":\"原属性\"}],"
            + "\"events\":[{\"identifier\":\"alarm\",\"level\":\"error\"}],\"services\":[{\"identifier\":\"reset\",\"callType\":\"async\"}]}";
    private final LlmSystemProviderService providers = mock(LlmSystemProviderService.class);
    private final OpenAiVisionClient client = mock(OpenAiVisionClient.class);
    private final IotAiTslGeneratorService service = new IotAiTslGeneratorService(providers, client, new IotTslValidator());
    private final LlmProvider provider = new LlmProvider();
    private final GenerateTslRequest request = new GenerateTslRequest();

    @BeforeEach
    void setUp() {
        request.setName("温控摄像机");
        provider.setName("OortCloud");
        provider.setModelName("test-model");
        when(providers.requireAuthorized()).thenReturn(provider);
    }

    private void reply(String json) {
        when(client.generateText(eq(provider), anyString(), anyString(), eq(3072), eq("物模型主表 AI 自动生成"))).thenReturn(json);
    }

    @Test
    void sanitizesFencedResponseAndReturnsSerializableSchema() throws Exception {
        reply("```json\n{\"summary\":\" 温控与告警  \",\"properties\":[null,{\"identifier\":\"--Temp C!\",\"dataType\":\"NUMBER\","
                + "\"accessMode\":\"readwrite\",\"specs\":{\"min\":\"-40.5\",\"max\":\"bad\",\"unit\":\" ℃ \"}},"
                + "{\"identifier\":\"temp_c\"},{\"identifier\":\"samples\",\"dataType\":\"INTEGER\"},"
                + "{\"identifier\":\"online\",\"dataType\":\"BOOLEAN\"},{\"identifier\":\"state\",\"dataType\":\"ENUM\"}],"
                + "\"events\":[{\"identifier\":\"alarm\",\"level\":\"warning\",\"outputParams\":[{\"identifier\":\"Temp C\",\"dataType\":\"NUM\"}]}],"
                + "\"services\":[{\"identifier\":\"capture\",\"callType\":\"ASYNC\",\"inputParams\":[{\"identifier\":\"2D\",\"dataType\":\"STRUCT\"}]}]}\n```");
        Map<String, Object> result = service.generateTsl(request);
        JsonNode serialized = JSON.readTree(JSON.writeValueAsString(result));
        JsonNode tsl = serialized.get("tsl");
        assertEquals(serialized.get("generated"), tsl);
        assertEquals("temp_c", tsl.at("/properties/0/identifier").asText());
        assertEquals("DOUBLE", tsl.at("/properties/0/dataType").asText());
        assertEquals("rw", tsl.at("/properties/0/accessMode").asText());
        assertEquals(-40.5, tsl.at("/properties/0/specs/min").doubleValue());
        assertTrue(tsl.at("/properties/0/specs/max").isMissingNode());
        assertEquals("℃", tsl.at("/properties/0/specs/unit").asText());
        assertEquals("INT", tsl.at("/properties/1/dataType").asText());
        assertEquals("BOOL", tsl.at("/properties/2/dataType").asText());
        assertEquals("默认", tsl.at("/properties/3/specs/enumMap/0").asText());
        assertEquals("alert", tsl.at("/events/0/level").asText());
        assertEquals("DOUBLE", tsl.at("/events/0/outputParams/0/dataType").asText());
        assertEquals("async", tsl.at("/services/0/callType").asText());
        assertEquals("JSON", tsl.at("/services/0/inputParams/0/dataType").asText());
        assertEquals(4, result.get("addedProperties"));
        assertEquals(1, result.get("addedEvents"));
        assertEquals(1, result.get("addedServices"));
        assertEquals("温控与告警", result.get("summary"));
        assertEquals("test-model", result.get("modelName"));
        assertEquals("OortCloud", result.get("providerName"));
    }

    @Test
    void mergePreservesOriginalsAndCountsOnlyAppendedItems() {
        request.setExistingTslJson(EXISTING);
        reply("{\"properties\":[{\"identifier\":\"temp\"},{\"identifier\":\"voltage\"}],"
                + "\"events\":[{\"identifier\":\"alarm\"},{\"identifier\":\"fault\"}],\"services\":[{\"identifier\":\"reset\"},{\"identifier\":\"capture\"}]}");
        Map<String, Object> result = service.generateTsl(request);
        JsonNode schema = JSON.valueToTree(result.get("tsl"));
        assertEquals("MERGE", result.get("mode"));
        assertEquals(3, result.get("skippedDuplicates"));
        assertEquals("原属性", schema.at("/properties/0/name").asText());
        assertEquals("error", schema.at("/events/0/level").asText());
        assertEquals("async", schema.at("/services/0/callType").asText());
        assertEquals("voltage", schema.at("/properties/1/identifier").asText());
        assertEquals("fault", schema.at("/events/1/identifier").asText());
        assertEquals("capture", schema.at("/services/1/identifier").asText());
        assertEquals(1, result.get("addedProperties"));
        assertEquals(1, result.get("addedEvents"));
        assertEquals(1, result.get("addedServices"));
        assertEquals("STRING", JSON.valueToTree(result.get("generated")).at("/properties/0/dataType").asText());
    }

    @Test
    void replaceDropsAllPriorItems() {
        request.setMode("replace");
        request.setExistingTslJson(EXISTING);
        reply("{\"properties\":[{\"identifier\":\"temp\",\"dataType\":\"DOUBLE\"}]}");
        Map<String, Object> result = service.generateTsl(request);
        assertEquals("REPLACE", result.get("mode"));
        assertEquals(result.get("generated"), result.get("tsl"));
        assertEquals(1, result.get("addedProperties"));
        assertEquals(0, result.get("addedEvents"));
        assertEquals(0, result.get("addedServices"));
        assertEquals(0, result.get("skippedDuplicates"));
    }

    @Test
    void aiGenerationKeepsUserViewsAndDropsOnlyRemovedProperties() {
        request.setExistingTslJson("{\"properties\":[{\"identifier\":\"temp\",\"dataType\":\"INT\"},"
            + "{\"identifier\":\"humidity\",\"dataType\":\"INT\"}],\"viewConfig\":{\"defaultViewKeys\":[\"detail\"],"
            + "\"detail\":{\"baseFields\":[\"deviceId\"],\"properties\":[\"humidity\",\"temp\"]}}}");
        reply("{\"properties\":[{\"identifier\":\"temp\"},{\"identifier\":\"power\"}],\"viewConfig\":{}}");
        JsonNode merged = JSON.valueToTree(service.generateTsl(request).get("tsl"));
        assertEquals(2, merged.at("/viewConfig/detail/properties").size());
        request.setMode("REPLACE");
        JsonNode replaced = JSON.valueToTree(service.generateTsl(request).get("tsl"));
        assertEquals("detail", replaced.at("/viewConfig/defaultViewKeys/0").asText());
        assertEquals("deviceId", replaced.at("/viewConfig/detail/baseFields/0").asText());
        assertEquals(1, replaced.at("/viewConfig/detail/properties").size());
        assertEquals("temp", replaced.at("/viewConfig/detail/properties/0").asText());
    }

    @Test
    void rejectsMissingNameAndUnknownModeBeforeAuthorization() {
        assertEquals(400, assertThrows(ServiceException.class, () -> service.generateTsl(null)).getCode().intValue());
        request.setName(" ");
        assertError(400);
        request.setName("摄像机");
        request.setMode("APPEND");
        assertError(400);
        verifyNoInteractions(providers, client);
    }

    @Test
    void rejectsInvalidExistingJsonBeforeCallingRelay() {
        request.setExistingTslJson("{} trailing");
        assertError(400);
        request.setExistingTslJson("{\"properties\":[{\"identifier\":\"!\"}]}");
        assertError(400);
        verifyNoInteractions(client);
    }

    @Test
    void rejectsMalformedOrEmptyAiSchemaEvenWithExistingItems() {
        request.setExistingTslJson(EXISTING);
        for (String invalid : new String[]{null, "", "prose", "{bad}", "{}", "{\"events\":[null,{},42]}"}) {
            reply(invalid);
            assertError(502);
        }
    }

    @Test
    void propagatesAuthorizationFailureWithoutCallingRelay() {
        ServiceException failure = new ServiceException("未授权 OortCloud", 403);
        when(providers.requireAuthorized()).thenThrow(failure);
        assertSame(failure, assertThrows(ServiceException.class, () -> service.generateTsl(request)));
        verifyNoInteractions(client);
    }

    @Test
    void loadsOnlyOwnedProductAndPreservesUserOverridesInPrompt() {
        IotProductMapper mapper = mock(IotProductMapper.class);
        ReflectionTestUtils.setField(service, "productMapper", mapper);
        request.setName(null);
        request.setProductId(" p1 ");
        request.setVendor("本次厂商");
        request.setUserHint("需要抓拍");
        request.setExistingTslJson(EXISTING);
        IotProduct product = new IotProduct();
        product.setTenantId("other");
        product.setName("巡检设备");
        product.setVendor("原厂商");
        product.setNodeType("GATEWAY");
        product.setProtocolType("VLS_MQTT_V3");
        product.setDescription("巡检描述");
        product.setDetailHtml("<p>" + StringUtils.repeat("温", 805) + "</p>");
        product.setTraitCodesJson("[\"video_stream\"]");
        when(mapper.selectById("p1")).thenReturn(product);
        TenantContextHolder.setTenantId("owner");
        try {
            assertError(400);
            verifyNoInteractions(providers, client);
            product.setTenantId("owner");
            reply("{\"services\":[{\"identifier\":\"capture\"}]}");
            service.generateTsl(request);
            ArgumentCaptor<String> input = ArgumentCaptor.forClass(String.class);
            verify(client).generateText(eq(provider), anyString(), input.capture(), eq(3072), anyString());
            String prompt = input.getValue();
            for (String value : new String[]{"巡检设备", "本次厂商", "网关主设备", "VLStream MQTT v3", "巡检描述", "video_stream", "需要抓拍",
                    "temp", "alarm", "reset", StringUtils.repeat("温", 800)}) assertTrue(prompt.contains(value), value);
            assertFalse(prompt.contains("<p>"));
            assertFalse(prompt.contains(StringUtils.repeat("温", 801)));
            assertFalse(prompt.contains("原厂商"));
        } finally {
            TenantContextHolder.clear();
        }
    }

    private void assertError(int code) {
        assertEquals(code, assertThrows(ServiceException.class, () -> service.generateTsl(request)).getCode().intValue());
    }
}
