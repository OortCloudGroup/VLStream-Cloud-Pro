package com.ruoyi.vlstream.pro.iot;

import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.iot.service.IotAiCopywritingService;
import com.ruoyi.vlstream.pro.iot.service.IotAiCopywritingService.GenerateDescriptionRequest;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.LlmProvider;
import com.ruoyi.vlstream.test.vlstream.service.LlmSystemProviderService;
import com.ruoyi.vlstream.test.vlstream.service.OpenAiVisionClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class IotAiCopywritingServiceTest {

    private LlmSystemProviderService llmSystemProviderService;
    private OpenAiVisionClient openAiVisionClient;
    private IotAiCopywritingService copywritingService;

    @BeforeEach
    void setUp() {
        llmSystemProviderService = mock(LlmSystemProviderService.class);
        openAiVisionClient = mock(OpenAiVisionClient.class);
        copywritingService = new IotAiCopywritingService(llmSystemProviderService, openAiVisionClient);
    }

    @Test
    void rejectsBlankModelName() {
        GenerateDescriptionRequest req = new GenerateDescriptionRequest();
        req.setName("   ");
        ServiceException ex = assertThrows(ServiceException.class, () -> copywritingService.generateModelDescription(req));
        assertEquals(Integer.valueOf(400), ex.getCode());
        verifyNoInteractions(llmSystemProviderService, openAiVisionClient);
    }

    @Test
    void propagatesUnauthorizedOortCloudError() {
        GenerateDescriptionRequest req = new GenerateDescriptionRequest();
        req.setName("智能视觉摄像机");
        when(llmSystemProviderService.requireAuthorized())
                .thenThrow(new ServiceException("请在大模型管理中授权 OortCloud 后再使用"));

        ServiceException ex = assertThrows(ServiceException.class, () -> copywritingService.generateModelDescription(req));
        assertTrue(ex.getMessage().contains("OortCloud"));
        verifyNoInteractions(openAiVisionClient);
    }

    @Test
    void generatesAndSanitizesDescriptionThroughOortCloudProvider() {
        LlmProvider provider = new LlmProvider();
        provider.setId(1L);
        provider.setName(LlmSystemProviderService.SYSTEM_PROVIDER_NAME);
        provider.setModelName("qwen3.6-flash");
        provider.setEnabled(true);
        when(llmSystemProviderService.requireAuthorized()).thenReturn(provider);

        StringBuilder longReply = new StringBuilder("\"面向园区的智能视觉摄像机，支持 VLS MQTT v3.0 与边缘 AI 推理。");
        for (int i = 0; i < 30; i++) {
            longReply.append("支持实时事件上报与远程控制");
        }
        longReply.append("\"");

        ArgumentCaptor<String> userPromptCaptor = ArgumentCaptor.forClass(String.class);
        when(openAiVisionClient.generateText(eq(provider), anyString(), userPromptCaptor.capture(), eq(1024), anyString()))
                .thenReturn(longReply.toString());

        GenerateDescriptionRequest req = new GenerateDescriptionRequest();
        req.setName("园区 AI 枪机");
        req.setNodeType("DIRECT");
        req.setProtocolType("VLS_MQTT_V3");
        req.setTraitCodes(Arrays.asList("basic_hardware", "video_stream"));
        req.setExistingText("高清监控");
        req.setMaxLength(120);
        req.setScene("CREATE_DESCRIPTION");

        Map<String, Object> out = copywritingService.generateModelDescription(req);
        String text = String.valueOf(out.get("text"));
        assertFalse(text.startsWith("\""));
        assertTrue(text.length() <= 120);
        assertEquals("qwen3.6-flash", out.get("modelName"));
        assertEquals("OortCloud", out.get("providerName"));

        String prompt = userPromptCaptor.getValue();
        assertTrue(prompt.contains("园区 AI 枪机"));
        assertTrue(prompt.contains("VLStream MQTT 协议"));
        assertTrue(prompt.contains("音视频流媒体"));
        assertFalse(prompt.contains("VLS_MQTT_V3"));
        assertFalse(prompt.contains("video_stream"));
        assertTrue(prompt.contains("高清监控"));
    }

    @Test
    void generatesScheduleDescriptionUsingScheduleScenePrompt() {
        LlmProvider provider = new LlmProvider();
        provider.setId(2L);
        provider.setName(LlmSystemProviderService.SYSTEM_PROVIDER_NAME);
        provider.setModelName("qwen3.6-flash");
        provider.setEnabled(true);
        when(llmSystemProviderService.requireAuthorized()).thenReturn(provider);

        ArgumentCaptor<String> sysPromptCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> userPromptCaptor = ArgumentCaptor.forClass(String.class);
        when(openAiVisionClient.generateText(eq(provider), sysPromptCaptor.capture(), userPromptCaptor.capture(), eq(1024), anyString()))
                .thenReturn("每天早晨八点自动巡检温湿度传感器状态并采集数据。");

        GenerateDescriptionRequest req = new GenerateDescriptionRequest();
        req.setName("每日早晨定时采集");
        req.setNodeType("DIRECT");
        req.setExistingText("8点自动巡检");
        req.setMaxLength(150);
        req.setScene("SCHEDULE_DESC");

        Map<String, Object> out = copywritingService.generateModelDescription(req);
        assertEquals("每天早晨八点自动巡检温湿度传感器状态并采集数据。", out.get("text"));
        assertTrue(sysPromptCaptor.getValue().contains("定时任务说明"));
        assertTrue(userPromptCaptor.getValue().contains("设备模型定时任务描述"));
    }
}
