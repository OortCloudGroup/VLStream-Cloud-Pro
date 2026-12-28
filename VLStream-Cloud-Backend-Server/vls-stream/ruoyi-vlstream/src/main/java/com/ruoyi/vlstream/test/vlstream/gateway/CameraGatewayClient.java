package com.ruoyi.vlstream.test.vlstream.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * VLStream-Camera-Gateway HTTP 客户端（OkHttp）。
 * 严禁在日志或异常文本中打印网关 Token 或设备明文密码。
 */
@Slf4j
@Component
public class CameraGatewayClient {

    public static final String TOKEN_HEADER = "X-VLS-Gateway-Token";
    private static final MediaType JSON_TYPE = MediaType.parse("application/json; charset=utf-8");

    private final CameraGatewayProperties properties;
    private final ObjectMapper objectMapper;
    private volatile OkHttpClient client;

    public CameraGatewayClient(CameraGatewayProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    private OkHttpClient http() {
        if (client == null) {
            int timeout = Math.max(3, properties.getTimeoutSeconds());
            client = new OkHttpClient.Builder()
                    .connectTimeout(Math.min(5, timeout), TimeUnit.SECONDS)
                    .readTimeout(timeout, TimeUnit.SECONDS)
                    .writeTimeout(timeout, TimeUnit.SECONDS)
                    .build();
        }
        return client;
    }

    private String baseUrl() {
        String base = StringUtils.trimToEmpty(properties.getBaseUrl());
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (StringUtils.isBlank(base)) {
            throw new ServiceException("未配置 vlstream.camera-gateway.base-url", 503);
        }
        return base;
    }

    private Request.Builder requestBuilder(String path) {
        Request.Builder b = new Request.Builder().url(baseUrl() + path);
        if (StringUtils.isNotBlank(properties.getToken())) {
            b.header(TOKEN_HEADER, properties.getToken());
        }
        return b;
    }

    public JsonNode status() {
        return getJson("/gateway/status");
    }

    public JsonNode listOnlineDevices() {
        return getJson("/gateway/devices");
    }

    public JsonNode restartAdapter(String name) {
        return postJson("/gateway/adapters/" + enc(name) + "/restart", Collections.<String, Object>emptyMap());
    }

    public JsonNode openLive(String deviceId) {
        return postJson("/gateway/devices/" + enc(deviceId) + "/live", Collections.<String, Object>emptyMap());
    }

    public JsonNode stopLive(String deviceId) {
        return postJson("/gateway/devices/" + enc(deviceId) + "/stop", Collections.<String, Object>emptyMap());
    }

    public JsonNode ptzControl(String deviceId, int channel, String action, int speed, boolean stop) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("channel", Math.max(1, channel));
        body.put("action", StringUtils.defaultIfBlank(action, "stop"));
        body.put("speed", Math.max(1, Math.min(100, speed)));
        body.put("stop", stop);
        return postJson("/gateway/devices/" + enc(deviceId) + "/ptz", body);
    }

    public byte[] snapshot(String deviceId, int channel) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("channel", Math.max(1, channel));
        try {
            byte[] payload = objectMapper.writeValueAsBytes(body);
            Request req = requestBuilder("/gateway/devices/" + enc(deviceId) + "/snapshot")
                    .post(RequestBody.create(JSON_TYPE, payload))
                    .build();
            try (Response resp = http().newCall(req).execute()) {
                ResponseBody rb = resp.body();
                byte[] bytes = rb == null ? new byte[0] : rb.bytes();
                if (!resp.isSuccessful()) {
                    throw new ServiceException("网关抓图失败（HTTP " + resp.code() + "）：" + extractErrorMsg(bytes), resp.code());
                }
                return bytes;
            }
        } catch (IOException ex) {
            throw new ServiceException("摄像头网关连接失败，请确认网关服务已启动", 503);
        }
    }

    public JsonNode connectDahua(String deviceId, String ip, Integer port, String username, String password) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("deviceId", deviceId);
        body.put("ip", ip);
        body.put("port", port == null ? 37777 : port);
        body.put("username", username);
        body.put("password", password);
        return postJson("/gateway/dahua/devices/connect", body);
    }

    public void disconnectDahua(String deviceId) {
        Request req = requestBuilder("/gateway/dahua/devices/" + enc(deviceId)).delete().build();
        try (Response resp = http().newCall(req).execute()) {
            if (!resp.isSuccessful() && resp.code() != 404) {
                ResponseBody rb = resp.body();
                log.warn("断开大华设备 {} 返回 HTTP {}", deviceId, resp.code());
                if (rb != null) {
                    rb.close();
                }
            }
        } catch (IOException ex) {
            log.warn("断开大华设备 {} 连接网关失败", deviceId);
        }
    }

    private JsonNode getJson(String path) {
        Request req = requestBuilder(path).get().build();
        return executeJson(req);
    }

    private JsonNode postJson(String path, Map<String, Object> body) {
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(body == null ? Collections.emptyMap() : body);
            Request req = requestBuilder(path).post(RequestBody.create(JSON_TYPE, bytes)).build();
            return executeJson(req);
        } catch (IOException ex) {
            throw new ServiceException("序列化网关请求失败", 500);
        }
    }

    private JsonNode executeJson(Request req) {
        try (Response resp = http().newCall(req).execute()) {
            ResponseBody rb = resp.body();
            byte[] bytes = rb == null ? new byte[0] : rb.bytes();
            if (!resp.isSuccessful()) {
                throw new ServiceException("网关调用失败（HTTP " + resp.code() + "）：" + extractErrorMsg(bytes),
                        resp.code() == 404 ? 404 : 502);
            }
            if (bytes.length == 0) {
                return objectMapper.createObjectNode();
            }
            return objectMapper.readTree(bytes);
        } catch (ServiceException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new ServiceException("摄像头协议网关暂不可达，请检查服务状态", 503);
        }
    }

    private String extractErrorMsg(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "无响应内容";
        }
        try {
            JsonNode node = objectMapper.readTree(bytes);
            if (node.has("msg")) {
                return node.path("msg").asText();
            }
            if (node.has("message")) {
                return node.path("message").asText();
            }
        } catch (Exception ignored) {
            // fallback
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        return text.length() > 160 ? text.substring(0, 160) : text;
    }

    private static String enc(String val) {
        try {
            return URLEncoder.encode(StringUtils.defaultString(val), StandardCharsets.UTF_8.name());
        } catch (Exception ex) {
            return StringUtils.defaultString(val);
        }
    }
}
