package com.oortcloud.vlstream.gateway.core.media;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ZLMediaKit 播放地址拼接与 getSnap 抓拍兜底工具。
 */
public final class ZlmMediaHelper {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    private ZlmMediaHelper() {
    }

    public static Map<String, Object> enrichPlayUrls(Map<String, Object> resp, String zlmHttpBase, String zlmRtpHost) {
        if (resp == null) {
            return new LinkedHashMap<>();
        }
        String app = String.valueOf(resp.getOrDefault("app", "rtp"));
        String stream = String.valueOf(resp.getOrDefault("stream", ""));
        if (stream.isBlank()) {
            return resp;
        }
        String httpBase = normalizeHttpBase(zlmHttpBase, zlmRtpHost);
        String wsBase = httpBase.startsWith("https://")
                ? "wss://" + httpBase.substring("https://".length())
                : "ws://" + httpBase.substring("http://".length());
        String host = extractHost(httpBase, zlmRtpHost);

        resp.putIfAbsent("flvUrl", httpBase + "/" + app + "/" + stream + ".live.flv");
        resp.putIfAbsent("wsFlvUrl", wsBase + "/" + app + "/" + stream + ".live.flv");
        resp.putIfAbsent("hlsUrl", httpBase + "/" + app + "/" + stream + "/hls.m3u8");
        resp.putIfAbsent("webrtcUrl", httpBase + "/index/api/webrtc?app=" + enc(app) + "&stream=" + enc(stream) + "&type=play");
        resp.putIfAbsent("rtspUrl", "rtsp://" + host + ":554/" + app + "/" + stream);
        return resp;
    }

    public static byte[] getSnap(String zlmHttpBase, String zlmRtpHost, String streamUrl, int timeoutSec, String secret) {
        if (streamUrl == null || streamUrl.isBlank()) {
            return null;
        }
        try {
            String base = normalizeHttpBase(zlmHttpBase, zlmRtpHost);
            StringBuilder query = new StringBuilder();
            query.append("url=").append(enc(streamUrl))
                    .append("&timeout_sec=").append(Math.max(3, timeoutSec))
                    .append("&expire_sec=0");
            if (secret != null && !secret.isBlank()) {
                query.append("&secret=").append(enc(secret));
            }
            HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/index/api/getSnap?" + query))
                    .timeout(Duration.ofSeconds(Math.max(5, timeoutSec + 3)))
                    .GET()
                    .build();
            HttpResponse<byte[]> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (resp.statusCode() != 200) {
                return null;
            }
            byte[] data = resp.body();
            if (data != null && data.length > 3 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8) {
                return data;
            }
            return null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static String normalizeHttpBase(String zlmHttpBase, String zlmRtpHost) {
        if (zlmHttpBase != null && !zlmHttpBase.isBlank()) {
            String trimmed = zlmHttpBase.trim();
            while (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            return trimmed;
        }
        String host = (zlmRtpHost == null || zlmRtpHost.isBlank()) ? "127.0.0.1" : zlmRtpHost.trim();
        return "http://" + host;
    }

    private static String extractHost(String httpBase, String fallback) {
        try {
            String host = URI.create(httpBase).getHost();
            if (host != null && !host.isBlank()) {
                return host;
            }
        } catch (Exception ignored) {
            // fallback below
        }
        return (fallback == null || fallback.isBlank()) ? "127.0.0.1" : fallback.trim();
    }

    private static String enc(String v) {
        return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8);
    }
}
