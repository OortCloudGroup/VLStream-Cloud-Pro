package com.oortcloud.vlstream.gateway.sink;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.model.AiEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * HTTP 推送至 VLStream 主后端：POST /vlsCameraGateway/internal/events，Header X-VLS-Gateway-Token
 */
@Slf4j
@Component
public class HttpAiEventSink implements AiEventSink {

    public static final String TOKEN_HEADER = "X-VLS-Gateway-Token";

    private final CameraGatewayProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient client;

    public HttpAiEventSink(CameraGatewayProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(1000, properties.getSink().getTimeoutMs())))
                .build();
    }

    @Override
    public SendResult send(AiEvent event) throws Exception {
        CameraGatewayProperties.Sink cfg = properties.getSink();
        if (cfg.getUrl() == null || cfg.getUrl().isBlank()) {
            throw new IllegalStateException("未配置 ai-camera.sink.url");
        }
        byte[] body = objectMapper.writeValueAsBytes(event);
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(cfg.getUrl()))
                .timeout(Duration.ofMillis(cfg.getTimeoutMs()))
                .header("Content-Type", "application/json;charset=UTF-8")
                .header(TOKEN_HEADER, cfg.getToken() == null ? "" : cfg.getToken())
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));
        if (cfg.getTenantId() != null && !cfg.getTenantId().isBlank()) {
            builder.header("tenant-id", cfg.getTenantId().trim());
        }
        HttpRequest request = builder.build();
        HttpResponse<String> resp = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() == 413 || resp.statusCode() == 422) {
            throw new InvalidEventException("HTTP " + resp.statusCode());
        }
        if (resp.statusCode() / 100 != 2) {
            throw new IllegalStateException("HTTP " + resp.statusCode() + ": " + abbreviate(resp.body()));
        }
        JsonNode json = objectMapper.readTree(resp.body());
        int code = json.path("code").asInt(-1);
        boolean ok = code == 200 || code == 0 || json.path("success").asBoolean(false);
        if (!ok) {
            String message = json.path("msg").asText();
            if (code == 400 && ("deviceCode 不能为空".equals(message) || "AI 事件不能为空".equals(message))) {
                throw new InvalidEventException(message);
            }
            throw new IllegalStateException("业务码 " + code + ": " + message);
        }
        JsonNode data = json.path("data");
        return new SendResult(true, data.path("processStatus").asText("ACCEPTED"), data.path("message").asText(null));
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }
}
