package com.oortcloud.vlstream.gateway.vendor.dahua;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.core.AiEventDispatcher;
import com.oortcloud.vlstream.gateway.model.AiEvent;
import com.oortcloud.vlstream.gateway.model.StandardEventType;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.MultipartConfigElement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.web.servlet.MultipartAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DahuaHttpEventControllerTest {

    private CameraGatewayProperties properties;
    private AiEventDispatcher dispatcher;
    private DahuaNetSdkAdapter adapter;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        properties = new CameraGatewayProperties();
        properties.getDahua().setMode("off"); // 即使 mode=off，只要 httpPushEnabled=true 也应接收 HTTP 主动上传
        properties.getDahua().setHttpPushEnabled(true);
        properties.getDahua().setHttpPushToken("push-test-token");
        properties.getSink().setToken("sink-fallback-token");
        dispatcher = mock(AiEventDispatcher.class);
        adapter = new DahuaNetSdkAdapter(properties);
        @SuppressWarnings("unchecked")
        ObjectProvider<DahuaNetSdkAdapter> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(adapter);
        DahuaHttpEventController controller =
                new DahuaHttpEventController(properties, dispatcher, new ObjectMapper(), provider);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void enforcesAuthAcrossAllThreeModesAndDisabled403() throws Exception {
        mockMvc.perform(post("/ai-camera/dahua/http-event"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/ai-camera/dahua/http-event")
                        .header("X-VLS-Gateway-Token", "wrong"))
                .andExpect(status().isUnauthorized());

        // 1. Header token
        mockMvc.perform(post("/ai-camera/dahua/http-event")
                        .header("X-VLS-Gateway-Token", "push-test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.testAck").value(true));

        // 2. Query param token
        mockMvc.perform(post("/ai-camera/dahua/http-event?token=push-test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.testAck").value(true));

        // 3. Basic auth password
        String basic = Base64.getEncoder().encodeToString("admin:push-test-token".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(post("/ai-camera/dahua/http-event")
                        .header("Authorization", "Basic " + basic))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.testAck").value(true));

        // Disabled -> 403
        properties.getDahua().setHttpPushEnabled(false);
        mockMvc.perform(post("/ai-camera/dahua/http-event")
                        .header("X-VLS-Gateway-Token", "push-test-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    void fallsBackToSinkTokenWhenHttpPushTokenBlank() throws Exception {
        properties.getDahua().setHttpPushToken("");
        mockMvc.perform(post("/ai-camera/dahua/http-event")
                        .header("X-VLS-Gateway-Token", "sink-fallback-token"))
                .andExpect(status().isOk());
    }

    @Test
    void handlesMultipartWithJsonAndJpegAndUpdatesHttpHeartbeat() throws Exception {
        String infoJson = """
                {
                  "SerialNo": "CH0A440PHAFD73F",
                  "Channel": 0,
                  "Code": "CrossRegionDetection",
                  "Action": "Start",
                  "UTC": "2026-12-08 14:35:00",
                  "Data": {
                    "Objects": [
                      {"ObjectID": 11, "ObjectType": "Human", "Confidence": 88, "BoundingBox": [1024, 2048, 3072, 6144]}
                    ]
                  }
                }
                """;
        byte[] jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, 0x01, 0x02, (byte) 0xFF, (byte) 0xD9};
        MockMultipartFile infoPart = new MockMultipartFile("info", "event.json", "application/json",
                infoJson.getBytes(StandardCharsets.UTF_8));
        MockMultipartFile imgPart = new MockMultipartFile("image", "snap.jpg", "image/jpeg", jpeg);

        mockMvc.perform(multipart("/ai-camera/dahua/http-event")
                        .file(infoPart)
                        .file(imgPart)
                        .header("X-VLS-Gateway-Token", "push-test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.queued").value(1));

        ArgumentCaptor<AiEvent> captor = ArgumentCaptor.forClass(AiEvent.class);
        verify(dispatcher).submit(captor.capture());
        AiEvent ev = captor.getValue();
        assertEquals("CH0A440PHAFD73F", ev.getDeviceCode());
        assertEquals(StandardEventType.REGION_INTRUSION, ev.getEventType());
        assertEquals("HTTP_PUSH", ev.getAccessProtocol());
        assertEquals(1, ev.getChannel());
        assertEquals("EXACT", ev.getAttributes().get("bboxImageRelation"));
        assertNotNull(ev.getImageBase64());
        assertEquals(1, ev.getTargets().size());
        assertEquals("NORMALIZED", ev.getTargets().get(0).getAttributes().get("bboxCoordinateSystem"));

        // HTTP 设备只出现在 onlineDevices()，不能声明 NetSDK live 所有权
        assertEquals(1, adapter.onlineDevices().size());
        assertFalse(adapter.ownsDevice("CH0A440PHAFD73F"));
    }

    @Test
    void handlesEventsArrayWithBase64AndFiltersStopAction() throws Exception {
        String b64 = Base64.getEncoder().encodeToString(new byte[]{(byte) 0xFF, (byte) 0xD8, 0x00, (byte) 0xFF, (byte) 0xD9});
        String payload = """
                {
                  "SerialNo": "CH0A440PHAFD73F",
                  "Events": [
                    {
                      "Code": "CrossLineDetection",
                      "Action": "Start",
                      "Channel": 1,
                      "UTC": "2026-12-08T15:00:00+08:00",
                      "Image": "data:image/jpeg;base64,%s",
                      "Data": {"Objects": [{"ObjectType": "Human", "BoundingBox": [0, 0, 4096, 4096]}]}
                    },
                    {
                      "Code": "CrossLineDetection",
                      "Action": "Stop",
                      "Channel": 1,
                      "UTC": "2026-12-08T15:00:05+08:00"
                    }
                  ]
                }
                """.formatted(b64);

        mockMvc.perform(post("/ai-camera/dahua/http-event")
                        .header("X-VLS-Gateway-Token", "push-test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queued").value(1));

        ArgumentCaptor<AiEvent> captor = ArgumentCaptor.forClass(AiEvent.class);
        verify(dispatcher, times(1)).submit(captor.capture());
        List<AiEvent> events = captor.getAllValues();
        assertEquals(1, events.size());
        assertEquals(StandardEventType.LINE_CROSSING, events.get(0).getEventType());
        assertNotNull(events.get(0).getImageBase64());
    }

    @Test
    void configuresMultipartLimitsAbovePictureMaxBytesAndAcceptsOver1MiBSnapshot() throws Exception {
        new WebApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(MultipartAutoConfiguration.class))
                .run(ctx -> {
                    MultipartProperties mpProps = ctx.getBean(MultipartProperties.class);
                    MultipartConfigElement mpCfg = ctx.getBean(MultipartConfigElement.class);
                    assertEquals(10L * 1024 * 1024, mpProps.getMaxFileSize().toBytes());
                    assertEquals(15L * 1024 * 1024, mpProps.getMaxRequestSize().toBytes());
                    assertEquals(10L * 1024 * 1024, mpCfg.getMaxFileSize());
                    assertEquals(15L * 1024 * 1024, mpCfg.getMaxRequestSize());
                });

        // 1.5 MiB 抓拍图（大于 Spring 默认 1 MiB 上限，小于 pictureMaxBytes 5 MiB）
        byte[] bigJpeg = new byte[1_500_000];
        bigJpeg[0] = (byte) 0xFF;
        bigJpeg[1] = (byte) 0xD8;
        bigJpeg[bigJpeg.length - 2] = (byte) 0xFF;
        bigJpeg[bigJpeg.length - 1] = (byte) 0xD9;

        String infoJson = """
                {
                  "SerialNo": "CH0A440PHAFD73F",
                  "Channel": 0,
                  "Code": "CrossLineDetection",
                  "Action": "Start",
                  "UTC": "2026-12-08 16:00:00"
                }
                """;
        MockMultipartFile infoPart = new MockMultipartFile("info", "event.json", "application/json",
                infoJson.getBytes(StandardCharsets.UTF_8));
        MockMultipartFile imgPart = new MockMultipartFile("image", "snap-4k.jpg", "image/jpeg", bigJpeg);

        mockMvc.perform(multipart("/ai-camera/dahua/http-event")
                        .file(infoPart)
                        .file(imgPart)
                        .header("X-VLS-Gateway-Token", "push-test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queued").value(1));

        ArgumentCaptor<AiEvent> captor = ArgumentCaptor.forClass(AiEvent.class);
        verify(dispatcher).submit(captor.capture());
        assertNotNull(captor.getValue().getImageBase64());
        assertEquals(bigJpeg.length, Base64.getDecoder().decode(captor.getValue().getImageBase64()).length);
    }

    @Test
    void separatesSameSecondBatchEventsWithoutEventIdAndPreservesBatchRetryIdempotency() throws Exception {
        String payload = """
                {
                  "SerialNo": "CH0A440PHAFD73F",
                  "Events": [
                    {"Code": "CrossLineDetection", "Action": "Start", "Channel": 1, "UTC": "2026-12-08T15:00:00+08:00"},
                    {"Code": "CrossLineDetection", "Action": "Start", "Channel": 1, "UTC": "2026-12-08T15:00:00+08:00"}
                  ]
                }
                """;

        mockMvc.perform(post("/ai-camera/dahua/http-event")
                        .header("X-VLS-Gateway-Token", "push-test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queued").value(2));

        mockMvc.perform(post("/ai-camera/dahua/http-event")
                        .header("X-VLS-Gateway-Token", "push-test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queued").value(2));

        ArgumentCaptor<AiEvent> captor = ArgumentCaptor.forClass(AiEvent.class);
        verify(dispatcher, times(4)).submit(captor.capture());
        List<AiEvent> all = captor.getAllValues();
        assertNotEquals(all.get(0).getEventId(), all.get(1).getEventId());
        assertEquals(all.get(0).getEventId(), all.get(2).getEventId());
        assertEquals(all.get(1).getEventId(), all.get(3).getEventId());
    }

    @Test
    void rejectsMalformedJsonWithBadRequest() throws Exception {
        mockMvc.perform(post("/ai-camera/dahua/http-event")
                        .header("X-VLS-Gateway-Token", "push-test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok").value(false));
    }
}
