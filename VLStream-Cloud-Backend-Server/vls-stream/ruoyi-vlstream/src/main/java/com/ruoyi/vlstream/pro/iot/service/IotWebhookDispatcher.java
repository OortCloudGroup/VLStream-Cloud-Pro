package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.entity.IotRouteRule;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleAlarmLog;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Asynchronous outbound HTTP Webhook forwarder with SSRF re-validation and disabled redirect following.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IotWebhookDispatcher {

    @FunctionalInterface
    public interface HttpSender {
        int postJson(String url, String jsonBody, String secret) throws Exception;
    }

    private final IotRouteRuleMapper routeRuleMapper;
    private final IotSecurityGuard securityGuard;
    private HttpSender httpSender = IotWebhookDispatcher::defaultPostJson;

    @Autowired(required = false)
    private IotRouteSecretCipher secretCipher;

    @Autowired(required = false)
    private IotRouteDeliveryLogService deliveryLogService;

    void setSecretCipher(IotRouteSecretCipher secretCipher) {
        this.secretCipher = secretCipher;
    }

    void setDeliveryLogService(IotRouteDeliveryLogService deliveryLogService) {
        this.deliveryLogService = deliveryLogService;
    }

    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "vls-iot-webhook");
        thread.setDaemon(true);
        return thread;
    });

    public void setHttpSender(HttpSender httpSender) {
        this.httpSender = httpSender == null ? IotWebhookDispatcher::defaultPostJson : httpSender;
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    public void dispatchTelemetryAsync(String tenantId, String productId, String deviceId,
                                       Map<String, Object> values, List<IotRuleAlarmLog> alarms) {
        if (StringUtils.isAnyBlank(tenantId, productId, deviceId) || values == null || values.isEmpty()) {
            return;
        }
        final Map<String, Object> valuesCopy = new LinkedHashMap<String, Object>(values);
        final List<IotRuleAlarmLog> alarmsCopy = alarms == null ? Collections.<IotRuleAlarmLog>emptyList() : alarms;
        executor.submit(() -> {
            String prevTenant = TenantContextHolder.getTenantId();
            TenantContextHolder.setTenantId(tenantId);
            try {
                dispatchTelemetrySync(tenantId, productId, deviceId, valuesCopy, alarmsCopy);
            } catch (Exception ex) {
                log.warn("Async IoT webhook dispatch error: productId={}, deviceId={}, err={}",
                        productId, deviceId, ex.getMessage());
            } finally {
                if (StringUtils.isBlank(prevTenant)) {
                    TenantContextHolder.clear();
                } else {
                    TenantContextHolder.setTenantId(prevTenant);
                }
            }
        });
    }

    public void dispatchEventAsync(String tenantId, String productId, String deviceId,
                                   String eventId, Map<String, Object> params) {
        if (StringUtils.isAnyBlank(tenantId, productId, deviceId, eventId)) {
            return;
        }
        final Map<String, Object> paramsCopy = params == null ? Collections.<String, Object>emptyMap() : new LinkedHashMap<String, Object>(params);
        executor.submit(() -> {
            String prevTenant = TenantContextHolder.getTenantId();
            TenantContextHolder.setTenantId(tenantId);
            try {
                dispatchEventSync(tenantId, productId, deviceId, eventId, paramsCopy);
            } catch (Exception ex) {
                log.warn("Async IoT webhook event dispatch error: productId={}, deviceId={}, err={}",
                        productId, deviceId, ex.getMessage());
            } finally {
                if (StringUtils.isBlank(prevTenant)) {
                    TenantContextHolder.clear();
                } else {
                    TenantContextHolder.setTenantId(prevTenant);
                }
            }
        });
    }

    public int dispatchEventSync(String tenantId, String productId, String deviceId,
                                 String eventId, Map<String, Object> params) {
        if (StringUtils.isAnyBlank(tenantId, productId, deviceId, eventId)) {
            return 0;
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("event", "iot.event");
        body.put("messageType", "EVENT");
        body.put("eventId", eventId);
        body.put("tenantId", tenantId);
        body.put("productId", productId);
        body.put("deviceId", deviceId);
        body.put("timestamp", Instant.now().toString());
        body.put("data", params == null ? Collections.emptyMap() : params);
        body.put("alarms", Collections.emptyList());
        return deliverPayload(tenantId, productId, deviceId, "EVENT", JSONUtil.toJsonStr(body));
    }

    public int dispatchTelemetrySync(String tenantId, String productId, String deviceId,
                                     Map<String, Object> values, List<IotRuleAlarmLog> alarms) {
        if (StringUtils.isAnyBlank(tenantId, productId, deviceId) || values == null || values.isEmpty()) {
            return 0;
        }
        boolean hasAlarms = alarms != null && !alarms.isEmpty();
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("event", hasAlarms ? "iot.alarm_and_telemetry" : "iot.telemetry");
        body.put("messageType", hasAlarms ? "ALARM" : "TELEMETRY");
        body.put("tenantId", tenantId);
        body.put("productId", productId);
        body.put("deviceId", deviceId);
        body.put("timestamp", Instant.now().toString());
        body.put("data", values);
        body.put("alarms", alarms == null ? Collections.emptyList() : alarms);
        return deliverPayload(tenantId, productId, deviceId, hasAlarms ? "ALARM" : "TELEMETRY", JSONUtil.toJsonStr(body));
    }

    private int deliverPayload(String tenantId, String productId, String deviceId, String eventType, String jsonBody) {
        List<IotRouteRule> rules = routeRuleMapper.selectList(new LambdaQueryWrapper<IotRouteRule>()
                .eq(IotRouteRule::getTenantId, tenantId)
                .eq(IotRouteRule::getProductId, productId)
                .eq(IotRouteRule::getRouteType, "API_WEBHOOK")
                .eq(IotRouteRule::getEnabled, 1)
                .eq(IotRouteRule::getDelFlag, "0"));
        if (rules == null || rules.isEmpty()) {
            return 0;
        }

        int delivered = 0;
        for (IotRouteRule rule : rules) {
            if (StringUtils.isBlank(rule.getConfigJson())) {
                continue;
            }
            JSONObject cfg = JSONUtil.parseObj(rule.getConfigJson());
            String url = cfg.getStr("url");
            String plainSecret = resolvePlainSecret(cfg.getStr("secret"));
            Integer httpStatus = null;
            boolean ok = false;
            String err = null;
            try {
                securityGuard.validateWebhookUrl(url);
                int status = httpSender.postJson(url.trim(), jsonBody, plainSecret);
                httpStatus = status;
                if (status >= 200 && status < 300) {
                    delivered++;
                    ok = true;
                } else {
                    err = "HTTP " + status;
                    log.warn("Webhook route returned non-2xx: ruleId={}, status={}", rule.getId(), status);
                }
            } catch (ServiceException secEx) {
                err = secEx.getMessage();
                log.warn("Webhook dispatch blocked by SSRF guard: ruleId={}, err={}", rule.getId(), err);
            } catch (Exception ex) {
                err = StringUtils.left(StringUtils.defaultIfBlank(ex.getMessage(), ex.getClass().getSimpleName()), 240);
                log.warn("Webhook HTTP POST failed: ruleId={}, url={}, err={}", rule.getId(), url, err);
            }
            if (deliveryLogService != null) {
                deliveryLogService.record(tenantId, productId, rule.getId(), "API_WEBHOOK",
                        deviceId, eventType, StringUtils.left(url, 255), jsonBody, ok, httpStatus, err);
            }
        }
        return delivered;
    }

    public boolean retryDelivery(IotRouteRule rule, String deviceId, String eventType, String jsonBody) {
        if (rule == null || StringUtils.isBlank(rule.getConfigJson())) {
            throw new ServiceException("Webhook 规则配置不存在或已删除", 404);
        }
        JSONObject cfg = JSONUtil.parseObj(rule.getConfigJson());
        String url = cfg.getStr("url");
        String plainSecret = resolvePlainSecret(cfg.getStr("secret"));
        Integer httpStatus = null;
        boolean ok = false;
        String err = null;
        try {
            securityGuard.validateWebhookUrl(url);
            int status = httpSender.postJson(url.trim(), StringUtils.defaultIfBlank(jsonBody, "{}"), plainSecret);
            httpStatus = status;
            ok = status >= 200 && status < 300;
            if (!ok) {
                err = "HTTP " + status;
            }
        } catch (Exception ex) {
            err = StringUtils.left(StringUtils.defaultIfBlank(ex.getMessage(), ex.getClass().getSimpleName()), 240);
        }
        if (deliveryLogService != null) {
            deliveryLogService.record(rule.getTenantId(), rule.getProductId(), rule.getId(), "API_WEBHOOK",
                    deviceId, StringUtils.defaultIfBlank(eventType, "RETRY"), StringUtils.left(url, 255), jsonBody, ok, httpStatus, err);
        }
        return ok;
    }

    public Map<String, Object> testConnection(JSONObject cfg) {
        if (cfg == null) {
            throw new ServiceException("Webhook 配置不能为空", 400);
        }
        String url = StringUtils.trimToEmpty(cfg.getStr("url"));
        securityGuard.validateWebhookUrl(url);
        String plainSecret = resolvePlainSecret(cfg.getStr("secret"));
        Map<String, Object> sample = new LinkedHashMap<String, Object>();
        sample.put("event", "iot.webhook.test");
        sample.put("timestamp", Instant.now().toString());
        sample.put("message", "VLStream Pro Webhook connectivity and HMAC signature check");
        String jsonBody = JSONUtil.toJsonStr(sample);
        long start = System.currentTimeMillis();
        try {
            int status = httpSender.postJson(url, jsonBody, plainSecret);
            long latencyMs = Math.max(1L, System.currentTimeMillis() - start);
            boolean ok = status >= 200 && status < 300;
            Map<String, Object> res = new LinkedHashMap<String, Object>();
            res.put("connected", ok);
            res.put("statusCode", status);
            res.put("latencyMs", latencyMs);
            res.put("message", ok
                    ? "Webhook 推送测试成功（HTTP " + status + "，已附带 HMAC-SHA256 签名头）"
                    : "Webhook 目标返回非 2xx 状态（HTTP " + status + "）");
            return res;
        } catch (ServiceException se) {
            throw se;
        } catch (Exception ex) {
            throw new ServiceException("Webhook 连通性测试失败: " + StringUtils.left(StringUtils.defaultIfBlank(ex.getMessage(), ex.getClass().getSimpleName()), 240), 400);
        }
    }

    private String resolvePlainSecret(String storedSecret) {
        if (StringUtils.isBlank(storedSecret)) {
            return "";
        }
        if (secretCipher != null) {
            return secretCipher.decryptSecret(storedSecret);
        }
        if (storedSecret.startsWith(IotRouteSecretCipher.ENC_PREFIX)) {
            return new IotRouteSecretCipher().decryptSecret(storedSecret);
        }
        return storedSecret;
    }

    public static String computeHmacSignatureHeader(String plainSecret, String timestampEpochSec, String jsonBody) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(plainSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal((timestampEpochSec + "\n" + jsonBody).getBytes(StandardCharsets.UTF_8));
        char[] hexChars = "0123456789abcdef".toCharArray();
        char[] out = new char[digest.length * 2];
        for (int i = 0; i < digest.length; i++) {
            int v = digest[i] & 0xFF;
            out[i * 2] = hexChars[v >>> 4];
            out[i * 2 + 1] = hexChars[v & 0x0F];
        }
        return "sha256=" + new String(out);
    }

    private static int defaultPostJson(String targetUrl, String jsonBody, String secret) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(targetUrl).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(5000);
            conn.setInstanceFollowRedirects(false);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            String timestamp = String.valueOf(Instant.now().getEpochSecond());
            conn.setRequestProperty("X-VLS-Webhook-Timestamp", timestamp);
            if (StringUtils.isNotBlank(secret)) {
                conn.setRequestProperty("X-VLS-Webhook-Signature", computeHmacSignatureHeader(secret.trim(), timestamp, jsonBody));
            }
            byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
            return conn.getResponseCode();
        } finally {
            conn.disconnect();
        }
    }
}
