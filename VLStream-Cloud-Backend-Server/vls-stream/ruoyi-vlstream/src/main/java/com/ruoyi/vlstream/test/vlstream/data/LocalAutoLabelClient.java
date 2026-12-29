package com.ruoyi.vlstream.test.vlstream.data;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import lombok.RequiredArgsConstructor;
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
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 本地双模自动标注客户端：
 * 1) LOCAL_VLM：调用 OpenAI-compatible Vision API（如本地 vLLM/Ollama Qwen-VL）生成归一化目标框；
 * 2) LOCAL_ONNX：调用与 VLStream-Cloud-V2 workers/auto-label/app.py 兼容的 /setup & /predict 接口。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LocalAutoLabelClient {

    private static final MediaType JSON_TYPE = MediaType.parse("application/json; charset=utf-8");

    private final LocalAutoLabelProperties properties;
    private final ObjectMapper objectMapper;
    private volatile OkHttpClient httpClient;

    private OkHttpClient http() {
        OkHttpClient local = httpClient;
        if (local == null) {
            synchronized (this) {
                local = httpClient;
                if (local == null) {
                    int timeout = Math.max(10, properties.getTimeoutSeconds());
                    local = new OkHttpClient.Builder()
                            .connectTimeout(10, TimeUnit.SECONDS)
                            .readTimeout(timeout, TimeUnit.SECONDS)
                            .writeTimeout(timeout, TimeUnit.SECONDS)
                            .build();
                    httpClient = local;
                }
            }
        }
        return local;
    }

    public Map<String, Object> capabilities() {
        Map<String, Object> caps = new LinkedHashMap<String, Object>();
        caps.put("localVlmAvailable", StringUtils.isNotBlank(properties.getVlmBaseUrl()));
        caps.put("localVlmModel", properties.getVlmModel());
        caps.put("localOnnxAvailable", StringUtils.isNotBlank(properties.getOnnxWorkerUrl()));
        caps.put("defaultAcceptThreshold", properties.getDefaultAcceptThreshold());
        caps.put("defaultReviewThreshold", properties.getDefaultReviewThreshold());
        return caps;
    }

    public List<Map<String, Object>> predictWithLocalVlm(byte[] imageBytes, String mimeType, List<String> labels,
                                                         String promptHint, double acceptThreshold, double reviewThreshold) {
        String baseUrl = trimSlash(properties.getVlmBaseUrl());
        if (StringUtils.isBlank(baseUrl)) {
            throw new ServiceException("未配置本地视觉大模型地址（vlstream.auto-label.local.vlm-base-url）", 503);
        }
        String b64 = Base64.getEncoder().encodeToString(imageBytes);
        String mime = StringUtils.defaultIfBlank(mimeType, "image/jpeg");
        String labelList = labels == null ? "" : String.join(", ", labels);
        String systemPrompt = "你是目标检测自动标注助手。请识别图片中属于 [" + labelList + "] 的目标，"
                + "只输出 JSON 数组，每项格式为 {\"label\":\"类别名\",\"confidence\":0.0-1.0,\"bbox\":[x1,y1,x2,y2]}，"
                + "坐标使用 0-1000 归一化值。无目标返回 []。";
        if (StringUtils.isNotBlank(promptHint)) {
            systemPrompt = systemPrompt + " 额外要求：" + promptHint.trim();
        }

        Map<String, Object> textPart = new LinkedHashMap<String, Object>();
        textPart.put("type", "text");
        textPart.put("text", systemPrompt);
        Map<String, Object> imageUrl = new LinkedHashMap<String, Object>();
        imageUrl.put("url", "data:" + mime + ";base64," + b64);
        Map<String, Object> imgPart = new LinkedHashMap<String, Object>();
        imgPart.put("type", "image_url");
        imgPart.put("image_url", imageUrl);

        List<Object> content = new ArrayList<Object>();
        content.add(textPart);
        content.add(imgPart);

        Map<String, Object> message = new LinkedHashMap<String, Object>();
        message.put("role", "user");
        message.put("content", content);

        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("model", StringUtils.defaultIfBlank(properties.getVlmModel(), "Qwen3-VL-4B-Instruct"));
        payload.put("temperature", 0.1);
        payload.put("max_tokens", 4096);
        payload.put("messages", Collections.singletonList(message));

        String endpoint = baseUrl.endsWith("/chat/completions") ? baseUrl : baseUrl + "/v1/chat/completions";
        Request.Builder rb = new Request.Builder().url(endpoint);
        if (StringUtils.isNotBlank(properties.getVlmApiKey())) {
            rb.header("Authorization", "Bearer " + properties.getVlmApiKey().trim());
        }
        try {
            byte[] body = objectMapper.writeValueAsBytes(payload);
            try (Response resp = http().newCall(rb.post(RequestBody.create(JSON_TYPE, body)).build()).execute()) {
                ResponseBody resBody = resp.body();
                String raw = resBody == null ? "" : resBody.string();
                if (!resp.isSuccessful()) {
                    throw new ServiceException("本地视觉大模型调用失败（HTTP " + resp.code() + "）", 502);
                }
                JsonNode root = objectMapper.readTree(raw);
                String text = root.path("choices").path(0).path("message").path("content").asText("[]");
                return routePredictions(parseVlmBoxes(text, labels), acceptThreshold, reviewThreshold, 0.70);
            }
        } catch (IOException ex) {
            throw new ServiceException("连接本地视觉大模型失败，请检查模型服务是否在线", 503);
        }
    }

    public List<Map<String, Object>> predictWithOnnxWorker(String modelPath, String imageRef, List<String> labels,
                                                           double acceptThreshold, double reviewThreshold) {
        String baseUrl = trimSlash(properties.getOnnxWorkerUrl());
        if (StringUtils.isBlank(baseUrl)) {
            throw new ServiceException("未配置本地 ONNX 自动标注服务地址（vlstream.auto-label.local.onnx-worker-url）", 503);
        }
        try {
            Map<String, Object> setup = new LinkedHashMap<String, Object>();
            setup.put("mode", "onnx");
            setup.put("onnx_model", modelPath);
            setup.put("accept_threshold", acceptThreshold);
            setup.put("min_threshold", reviewThreshold);
            setup.put("conflict_iou_threshold", 0.70);
            postJson(baseUrl + "/setup", setup);

            Map<String, Object> taskData = new LinkedHashMap<String, Object>();
            taskData.put("image", imageRef);
            Map<String, Object> task = new LinkedHashMap<String, Object>();
            task.put("id", 1);
            task.put("data", taskData);
            Map<String, Object> predictBody = new LinkedHashMap<String, Object>();
            predictBody.put("tasks", Collections.singletonList(task));
            JsonNode resp = postJson(baseUrl + "/predict", predictBody);

            List<Map<String, Object>> rawBoxes = new ArrayList<Map<String, Object>>();
            JsonNode results = resp.path("results").path(0).path("result");
            if (results.isArray()) {
                for (JsonNode item : results) {
                    JsonNode val = item.path("value");
                    double x = val.path("x").asDouble(0) / 100.0;
                    double y = val.path("y").asDouble(0) / 100.0;
                    double w = val.path("width").asDouble(0) / 100.0;
                    double h = val.path("height").asDouble(0) / 100.0;
                    String label = val.path("rectanglelabels").path(0).asText("");
                    double score = item.path("score").asDouble(0.0);
                    if (StringUtils.isNotBlank(label) && w > 0 && h > 0) {
                        Map<String, Object> box = new LinkedHashMap<String, Object>();
                        box.put("label", label);
                        box.put("confidence", score);
                        box.put("x", x);
                        box.put("y", y);
                        box.put("width", w);
                        box.put("height", h);
                        rawBoxes.add(box);
                    }
                }
            }
            return routePredictions(rawBoxes, acceptThreshold, reviewThreshold, 0.70);
        } catch (ServiceException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ServiceException("调用本地 ONNX 自动标注服务失败：" + ex.getMessage(), 502);
        }
    }

    /**
     * 参考 VLStream-Cloud-V2 route_predictions：三档置信度分流 + 异类高 IoU 冲突标记。
     */
    public static List<Map<String, Object>> routePredictions(List<Map<String, Object>> predictions,
                                                             double acceptThreshold, double reviewThreshold,
                                                             double conflictIouThreshold) {
        if (predictions == null || predictions.isEmpty()) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> kept = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> p : predictions) {
            double conf = toDouble(p.get("confidence"), 0.0);
            if (conf < reviewThreshold) {
                continue;
            }
            Map<String, Object> copy = new LinkedHashMap<String, Object>(p);
            copy.put("route", conf >= acceptThreshold ? "AUTO_ACCEPT" : "HUMAN_REVIEW");
            copy.put("classConflict", false);
            kept.add(copy);
        }
        for (int i = 0; i < kept.size(); i++) {
            for (int j = i + 1; j < kept.size(); j++) {
                Map<String, Object> a = kept.get(i);
                Map<String, Object> b = kept.get(j);
                String la = String.valueOf(a.get("label"));
                String lb = String.valueOf(b.get("label"));
                if (!la.equals(lb) && iou(a, b) >= conflictIouThreshold) {
                    a.put("classConflict", true);
                    b.put("classConflict", true);
                    a.put("route", "HUMAN_REVIEW");
                    b.put("route", "HUMAN_REVIEW");
                }
            }
        }
        return kept;
    }

    List<Map<String, Object>> parseVlmBoxes(String text, List<String> allowedLabels) {
        List<Map<String, Object>> boxes = new ArrayList<Map<String, Object>>();
        try {
            String cleaned = extractJsonArrayCandidate(text);
            int start = cleaned.indexOf('[');
            int end = cleaned.lastIndexOf(']');
            if (start < 0 || end <= start) {
                return boxes;
            }
            Map<String, String> canonicalLabels = null;
            if (allowedLabels != null && !allowedLabels.isEmpty()) {
                canonicalLabels = new HashMap<String, String>();
                for (String allowed : allowedLabels) {
                    if (StringUtils.isNotBlank(allowed)) {
                        canonicalLabels.put(allowed.trim().toLowerCase(Locale.ROOT), allowed);
                    }
                }
            }
            JsonNode arr = objectMapper.readTree(cleaned.substring(start, end + 1));
            if (!arr.isArray()) {
                return boxes;
            }
            for (JsonNode n : arr) {
                String label = n.path("label").asText("").trim();
                if (StringUtils.isBlank(label)) {
                    continue;
                }
                if (canonicalLabels != null) {
                    String canonical = canonicalLabels.get(label.toLowerCase(Locale.ROOT));
                    if (canonical == null) {
                        continue;
                    }
                    label = canonical;
                }
                double conf = readConfidence(n.path("confidence"), 0.6);
                JsonNode bb = n.path("bbox");
                if (!bb.isArray() || bb.size() != 4) {
                    continue;
                }
                double b0 = readFiniteNumber(bb.get(0));
                double b1 = readFiniteNumber(bb.get(1));
                double b2 = readFiniteNumber(bb.get(2));
                double b3 = readFiniteNumber(bb.get(3));
                if (!Double.isFinite(b0) || !Double.isFinite(b1) || !Double.isFinite(b2) || !Double.isFinite(b3)) {
                    continue;
                }
                boolean unitScale = b0 >= 0.0 && b1 >= 0.0 && b2 >= 0.0 && b3 >= 0.0
                        && b0 <= 1.0 && b1 <= 1.0 && b2 <= 1.0 && b3 <= 1.0;
                double scale = unitScale ? 1.0 : 1000.0;
                double rawX1 = b0 / scale;
                double rawY1 = b1 / scale;
                double rawX2 = b2 / scale;
                double rawY2 = b3 / scale;
                double x1 = Math.max(0.0, Math.min(1.0, Math.min(rawX1, rawX2)));
                double y1 = Math.max(0.0, Math.min(1.0, Math.min(rawY1, rawY2)));
                double x2 = Math.max(0.0, Math.min(1.0, Math.max(rawX1, rawX2)));
                double y2 = Math.max(0.0, Math.min(1.0, Math.max(rawY1, rawY2)));
                double w = x2 - x1;
                double h = y2 - y1;
                if (w <= 0.001 || h <= 0.001) {
                    continue;
                }
                Map<String, Object> box = new HashMap<String, Object>();
                box.put("label", label);
                box.put("confidence", Math.max(0.0, Math.min(1.0, conf)));
                box.put("x", x1);
                box.put("y", y1);
                box.put("width", w);
                box.put("height", h);
                boxes.add(box);
            }
        } catch (Exception ex) {
            log.warn("解析本地 VLM 标注输出失败：{}", ex.getMessage());
        }
        return boxes;
    }

    private static double readFiniteNumber(JsonNode node) {
        if (node == null || !node.isNumber()) {
            return Double.NaN;
        }
        double value = node.doubleValue();
        return Double.isFinite(value) ? value : Double.NaN;
    }

    private static double readConfidence(JsonNode node, double fallback) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return fallback;
        }
        double value = node.isNumber() ? node.doubleValue() : Double.NaN;
        return Double.isFinite(value) ? value : fallback;
    }

    private static String extractJsonArrayCandidate(String text) {
        String cleaned = StringUtils.trimToEmpty(text);
        int searchFrom = 0;
        String firstBlock = null;
        while (true) {
            int fenceStart = cleaned.indexOf("```", searchFrom);
            if (fenceStart < 0) {
                break;
            }
            int firstLine = cleaned.indexOf('\n', fenceStart);
            int fenceEnd = firstLine >= 0 ? cleaned.indexOf("```", firstLine + 1) : -1;
            if (firstLine < 0 || fenceEnd <= firstLine) {
                break;
            }
            String block = cleaned.substring(firstLine + 1, fenceEnd).trim();
            if (firstBlock == null) {
                firstBlock = block;
            }
            int arrStart = block.indexOf('[');
            int arrEnd = block.lastIndexOf(']');
            if (arrStart >= 0 && arrEnd > arrStart) {
                return block;
            }
            searchFrom = fenceEnd + 3;
        }
        return firstBlock != null ? firstBlock : cleaned;
    }

    private JsonNode postJson(String url, Map<String, Object> payload) throws IOException {
        byte[] bytes = objectMapper.writeValueAsBytes(payload);
        Request req = new Request.Builder()
                .url(url)
                .post(RequestBody.create(JSON_TYPE, bytes))
                .build();
        try (Response resp = http().newCall(req).execute()) {
            ResponseBody rb = resp.body();
            String text = rb == null ? "{}" : rb.string();
            if (!resp.isSuccessful()) {
                throw new ServiceException("ONNX 自动标注服务异常（HTTP " + resp.code() + "）", 502);
            }
            return objectMapper.readTree(text);
        }
    }

    private static double iou(Map<String, Object> a, Map<String, Object> b) {
        double ax1 = toDouble(a.get("x"), 0);
        double ay1 = toDouble(a.get("y"), 0);
        double ax2 = ax1 + toDouble(a.get("width"), 0);
        double ay2 = ay1 + toDouble(a.get("height"), 0);
        double bx1 = toDouble(b.get("x"), 0);
        double by1 = toDouble(b.get("y"), 0);
        double bx2 = bx1 + toDouble(b.get("width"), 0);
        double by2 = by1 + toDouble(b.get("height"), 0);
        double ix1 = Math.max(ax1, bx1);
        double iy1 = Math.max(ay1, by1);
        double ix2 = Math.min(ax2, bx2);
        double iy2 = Math.min(ay2, by2);
        double iw = Math.max(0, ix2 - ix1);
        double ih = Math.max(0, iy2 - iy1);
        double inter = iw * ih;
        double union = (ax2 - ax1) * (ay2 - ay1) + (bx2 - bx1) * (by2 - by1) - inter;
        return union <= 0 ? 0 : inter / union;
    }

    private static double toDouble(Object v, double fallback) {
        return v instanceof Number ? ((Number) v).doubleValue() : fallback;
    }

    private static String trimSlash(String s) {
        String t = StringUtils.trimToEmpty(s);
        while (t.endsWith("/")) {
            t = t.substring(0, t.length() - 1);
        }
        return t;
    }
}
