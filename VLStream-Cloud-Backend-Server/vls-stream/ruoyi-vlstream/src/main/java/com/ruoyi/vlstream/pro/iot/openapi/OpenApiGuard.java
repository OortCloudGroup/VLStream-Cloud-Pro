package com.ruoyi.vlstream.pro.iot.openapi;

import cn.hutool.json.JSONUtil;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.openapi.mapper.IotOpenApiAppMapper;
import com.ruoyi.vlstream.pro.iot.openapi.mapper.IotOpenApiAuditLogMapper;
import com.ruoyi.vlstream.pro.iot.service.IotRouteSecretCipher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class OpenApiGuard {
    static final String ROOT = "/open/v1/iot";
    private final IotOpenApiAppMapper apps;
    private final IotOpenApiAuditLogMapper logs;
    private final IotRouteSecretCipher cipher;
    private final LinkedHashMap<String, Long> nonces = new LinkedHashMap<>();
    private final Map<String, Deque<Long>> recent = new HashMap<>();
    private long lastSweep;

    enum Route {
        PRODUCTS("GET", "/products", "iot:product:read"), DEVICES("GET", "/devices", "iot:device:read"),
        SHADOW("GET", "/devices/([^/;]+)/shadow", "iot:device:read"),
        TELEMETRY("GET", "/devices/([^/;]+)/telemetry", "iot:telemetry:read"),
        TELEMETRY_INGEST("POST", "/devices/([^/;]+)/telemetry", "iot:telemetry:write"),
        COMMAND("POST", "/devices/([^/;]+)/commands", "iot:command:write");

        final String method, scope;
        final Pattern path;
        Route(String method, String path, String scope) {
            this.method = method;
            this.path = Pattern.compile(ROOT + path);
            this.scope = scope;
        }
        static Route find(String method, String path) {
            for (Route route : values()) if (route.method.equals(method) && route.path.matcher(path).matches()) return route;
            return null;
        }
    }

    static final class Denied extends RuntimeException {
        final int status;
        Denied(int status, String reason) { super(reason); this.status = status; }
    }

    static final class Call {
        final String priorTenant = TenantContextHolder.getTenantId();
        final long start = System.nanoTime();
        final String method, path, ip, key, nonce;
        IotOpenApiApp app;
        Call(String method, String path, String ip, String key, String nonce) {
            this.method = method; this.path = path; this.ip = ip; this.key = key; this.nonce = nonce;
        }
    }

    void authorize(Call call, String timestamp, String signature, byte[] body) {
        if (call.key != null && call.key.length() <= 64) call.app = apps.findByAppKey(call.key);
        IotOpenApiApp app = call.app;
        if (app == null || !call.key.equals(app.getAppKey()) || !Integer.valueOf(1).equals(app.getEnabled())
            || app.getTenantId() == null || app.getTenantId().trim().isEmpty()) throw unauthorized();
        long seconds;
        try {
            seconds = Long.parseLong(timestamp);
        } catch (NumberFormatException ex) { throw new Denied(401, "Invalid timestamp"); }
        if (seconds > 1_000_000_000_000L) seconds /= 1000;
        long now = System.currentTimeMillis() / 1000;
        if (seconds < now - 300 || seconds > now + 300) throw new Denied(401, "Timestamp outside allowed window");
        if (call.nonce == null || call.nonce.trim().isEmpty() || call.nonce.length() < 8 || call.nonce.length() > 128)
            throw new Denied(401, "Invalid nonce");
        if (signature == null || signature.length() != 64 || body == null) throw unauthorized();
        String expected = OpenApiSignature.sign(cipher.decryptSecret(app.getAppSecretEncrypted()), call.method,
            call.path, timestamp, call.nonce, body);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII), signature.getBytes(StandardCharsets.US_ASCII)))
            throw unauthorized();
        if (app.getIpAllowlistJson() != null && !app.getIpAllowlistJson().trim().isEmpty()) {
            List<?> ips = JSONUtil.parseArray(app.getIpAllowlistJson());
            if (!ips.isEmpty() && !ips.contains(call.ip)) throw new Denied(403, "IP not allowed");
        }
        Route route = Route.find(call.method, call.path);
        if (route == null || app.getScopesJson() == null || !JSONUtil.parseArray(app.getScopesJson()).contains(route.scope))
            throw new Denied(403, "Missing scope");
        reserve(app, call.nonce);
        TenantContextHolder.setTenantId(app.getTenantId());
        if (apps.recordUse(app) != 1) throw unauthorized();
    }

    private static Denied unauthorized() { return new Denied(401, "Invalid application credentials"); }

    private synchronized void reserve(IotOpenApiApp app, String nonce) {
        long now = TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
        Iterator<Long> expiry = nonces.values().iterator();
        while (expiry.hasNext() && expiry.next() <= now) expiry.remove();
        if (now - lastSweep >= 1000) {
            recent.values().removeIf(bucket -> bucket.isEmpty() || bucket.peekLast() <= now - 1000);
            lastSweep = now;
        }
        String requestKey = app.getAppKey() + ":" + nonce;
        if (nonces.containsKey(requestKey)) throw new Denied(401, "Nonce replayed");
        Deque<Long> bucket = recent.computeIfAbsent(app.getAppKey(), key -> new ArrayDeque<>());
        while (!bucket.isEmpty() && bucket.peekFirst() <= now - 1000) bucket.removeFirst();
        if (app.getRateLimitQps() == null || bucket.size() >= app.getRateLimitQps()) throw new Denied(429, "Rate limit exceeded");
        bucket.addLast(now);
        nonces.put(requestKey, now + 600_000);
    }

    void finish(Call call, int status, String error) {
        try {
            IotOpenApiAuditLog row = new IotOpenApiAuditLog();
            row.setId(UUID.randomUUID().toString());
            row.setTenantId(call.app == null ? "" : call.app.getTenantId());
            row.setAppId(call.app == null ? "" : call.app.getId());
            row.setAppKey(clip(call.key, 64));
            row.setHttpMethod(clip(call.method, 8));
            row.setRequestPath(clip(call.path, 255));
            row.setClientIp(clip(call.ip, 64));
            row.setNonce(clip(call.nonce, 128));
            row.setResponseStatus(status);
            row.setLatencyMs(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - call.start));
            row.setErrorMessage(error);
            row.setCreatedAt(new Date());
            TenantContextHolder.setTenantId(row.getTenantId());
            logs.insert(row);
        } finally {
            TenantContextHolder.setTenantId(call.priorTenant);
        }
    }

    private static String clip(String value, int max) {
        return value == null ? "" : value.substring(0, Math.min(value.length(), max));
    }
}
