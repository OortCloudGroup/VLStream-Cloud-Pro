package com.ruoyi.vlstream.pro.iot.notify;

import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import org.springframework.stereotype.Component;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class GuardedHttpClient {
    private final IotSecurityGuard guard;

    @Value
    public static class Reply {
        int status;
        String body;
        public boolean ok() { return status >= 200 && status < 300; }
    }

    public Reply request(String url, String method, Map<String, String> headers, String json, int timeout) throws IOException {
        guard.validateWebhookUrl(url);
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setRequestMethod(method);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(timeout);
            connection.setReadTimeout(timeout);
            for (Map.Entry<String, String> header : headers.entrySet()) {
                String name = header.getKey();
                if (!name.matches("[A-Za-z0-9_-]{1,64}") || header.getValue().matches("(?s).*[\r\n].*")
                        || name.matches("(?i)host|content-length|transfer-encoding|connection|proxy-.*")) {
                    throw new IOException("Invalid HTTP header");
                }
                connection.setRequestProperty(name, header.getValue());
            }
            if (json != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream out = connection.getOutputStream()) { out.write(json.getBytes(StandardCharsets.UTF_8)); }
            }
            int status = connection.getResponseCode();
            try (InputStream in = status >= 400 ? connection.getErrorStream() : connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int length;
                while (in != null && (length = in.read(buffer)) != -1) {
                    if (out.size() + length > 65536) throw new IOException("Response exceeds 64 KiB");
                    out.write(buffer, 0, length);
                }
                return new Reply(status, out.toString("UTF-8"));
            }
        } finally { connection.disconnect(); }
    }
}
