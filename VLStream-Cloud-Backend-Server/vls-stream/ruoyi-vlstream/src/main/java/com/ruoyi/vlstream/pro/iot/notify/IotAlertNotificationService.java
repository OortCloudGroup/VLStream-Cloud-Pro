package com.ruoyi.vlstream.pro.iot.notify;

import com.ruoyi.vlstream.pro.iot.notify.mapper.IotNotificationChannelMapper;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.service.IotRouteSecretCipher;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
@RequiredArgsConstructor
public class IotAlertNotificationService {
    private final IotNotificationChannelMapper mapper;
    private final IotRouteSecretCipher cipher;
    private final IotSecurityGuard guard;
    private final GuardedHttpClient http;
    private final SmtpAlertSender smtp;

    public List<IotNotificationChannel> list() {
        List<IotNotificationChannel> rows = mapper.selectList(scope(ProAuthContext.requireTenantId()).orderByAsc("name"));
        for (IotNotificationChannel channel : rows) channel.setEndpointUrl(maskEndpoint(channel.getEndpointUrl()));
        return rows;
    }

    private static String maskEndpoint(String url) {
        return url != null && url.contains("?") ? url.substring(0, url.indexOf('?')) + "?******" : url;
    }

    public String save(IotNotificationChannel input) {
        String tenant = ProAuthContext.requireTenantId();
        boolean fresh = StringUtils.isBlank(input.getId());
        IotNotificationChannel row = fresh ? new IotNotificationChannel() : owned(input.getId());
        String type = input.getChannelType();
        if (StringUtils.isBlank(input.getName()) || !Arrays.asList("WEBHOOK", "WECOM", "DINGTALK", "SMTP_EMAIL", "UNIFIED_MSG").contains(type))
            throw new ServiceException("Invalid channel name or type", 400);
        String endpoint = input.getEndpointUrl();
        if (!fresh && Objects.equals(endpoint, maskEndpoint(row.getEndpointUrl()))) endpoint = row.getEndpointUrl();
        if (!"SMTP_EMAIL".equals(type) && !("UNIFIED_MSG".equals(type) && StringUtils.isBlank(endpoint))) guard.validateWebhookUrl(endpoint);
        if (StringUtils.isNotBlank(input.getExtraConfigJson())) {
            JSONObject config = JSONUtil.parseObj(input.getExtraConfigJson());
            for (String key : config.keySet()) if (!Arrays.asList("host", "port", "from", "to", "username").contains(key))
                throw new ServiceException("Unknown channel option; store passwords in secret", 400);
        }
        if (!fresh && (!Objects.equals(endpoint, row.getEndpointUrl()) || !type.equals(row.getChannelType())
                || ("SMTP_EMAIL".equals(type) && !Objects.equals(input.getExtraConfigJson(), row.getExtraConfigJson())))) {
            row.setSecretEncrypted("");
        }
        row.setName(input.getName()); row.setChannelType(type); row.setEndpointUrl(StringUtils.defaultString(endpoint));
        row.setEnabled(input.getEnabled() == null ? 1 : input.getEnabled());
        row.setExtraConfigJson(StringUtils.defaultIfBlank(input.getExtraConfigJson(), "{}"));
        if (StringUtils.isNotBlank(input.getSecret()) && !"******".equals(input.getSecret())) row.setSecretEncrypted(cipher.encryptSecret(input.getSecret()));
        if (fresh) {
            row.setId(UUID.randomUUID().toString()); row.setTenantId(tenant); row.setRevision(1);
            row.setCreateBy(ProAuthContext.currentUsername()); mapper.insert(row);
        } else {
            row.setRevision(row.getRevision() + 1);
            mapper.update(row, new UpdateWrapper<IotNotificationChannel>().eq("tenant_id", tenant).eq("id", row.getId()));
        }
        return row.getId();
    }

    private QueryWrapper<IotNotificationChannel> scope(String tenant) { return new QueryWrapper<IotNotificationChannel>().eq("tenant_id", tenant); }
    private IotNotificationChannel owned(String id) {
        IotNotificationChannel row = mapper.selectOne(scope(ProAuthContext.requireTenantId()).eq("id", id));
        if (row == null) throw new ServiceException("Channel not found", 404);
        return row;
    }
    public void delete(String id) { mapper.delete(scope(ProAuthContext.requireTenantId()).eq("id", id)); }

    public Map<String, Object> testChannel(String id) {
        IotNotificationChannel channel = owned(id);
        Map<String, Object> result = deliver(channel, "Channel test", "Test notification", Collections.emptyMap());
        mapper.update(null, new UpdateWrapper<IotNotificationChannel>().eq("id", id).eq("tenant_id", channel.getTenantId())
                .set("last_test_at", new Date()).set("last_test_status", Boolean.TRUE.equals(result.get("success")) ? "SUCCESS" : "FAILED")
                .set("last_error", result.get("error")));
        return result;
    }

    public boolean sendInboxNotice(String tenantId, String title, String content) {
        if (StringUtils.isAnyBlank(tenantId, content)) {
            return false;
        }
        try {
            return mapper.insertInbox(IdWorker.getId(), tenantId, StringUtils.left(StringUtils.defaultIfBlank(title, "IoT 告警通知"), 50), content) > 0;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    public List<Map<String, Object>> notifyChannels(String tenant, List<String> selectors, String title, String content, Map<String, Object> extra) {
        List<Map<String, Object>> results = new ArrayList<>();
        if (StringUtils.isBlank(tenant) || selectors == null || selectors.isEmpty()) return results;
        try {
            List<IotNotificationChannel> channels = mapper.selectList(scope(tenant).eq("enabled", 1)
                    .and(query -> query.in("id", selectors).or().in("channel_type", selectors)));
            Set<String> missing = new LinkedHashSet<>(selectors);
            for (IotNotificationChannel channel : channels) {
                missing.remove(channel.getId()); missing.remove(channel.getChannelType());
                results.add(deliver(channel, title, content, extra == null ? Collections.emptyMap() : extra));
            }
            for (String selector : missing) results.add(result(selector, false, 0, "", "No enabled channel"));
        } catch (RuntimeException ex) { results.add(result(null, false, 0, "", "Channel lookup failed")); }
        return results;
    }

    private Map<String, Object> deliver(IotNotificationChannel channel, String title, String content, Map<String, Object> extra) {
        String endpoint = channel.getEndpointUrl();
        String type = channel.getChannelType();
        try {
            String secret = cipher.decryptSecret(channel.getSecretEncrypted());
            long now = System.currentTimeMillis();
            List<String> contacts = new ArrayList<>();
            Object rawContacts = extra.get("contacts");
            if (rawContacts instanceof Collection) {
                for (Object item : (Collection<?>) rawContacts) {
                    if (item != null && StringUtils.isNotBlank(String.valueOf(item))) {
                        contacts.add(String.valueOf(item).trim());
                    }
                }
            }
            Map<String, Object> message = new LinkedHashMap<>();
            message.put("title", title); message.put("message", content); message.put("tenantId", channel.getTenantId());
            message.put("deviceId", extra.get("deviceId")); message.put("sourceType", extra.get("sourceType"));
            if (!contacts.isEmpty()) message.put("contacts", contacts);
            message.put("timestamp", now); message.put("payload", extra.getOrDefault("payload", extra));
            String body = new JSONObject(message, false).toString();
            String effectiveContent = contacts.isEmpty() ? content : content + "\n通知联系人: " + String.join(", ", contacts);
            if ("SMTP_EMAIL".equals(type)) {
                JSONObject config = JSONUtil.parseObj(StringUtils.defaultIfBlank(channel.getExtraConfigJson(), "{}"));
                if (StringUtils.isBlank(config.getStr("host", endpoint))) return result(channel.getId(), false, 0, "", "SMTP host missing");
                List<String> emails = new ArrayList<>();
                for (String c : contacts) {
                    if (c.contains("@")) emails.add(c);
                }
                if (!emails.isEmpty()) {
                    config.set("to", String.join(",", emails));
                }
                smtp.send(endpoint, config, secret, title, effectiveContent);
                return result(channel.getId(), true, 0, "", null);
            }
            if ("UNIFIED_MSG".equals(type)) {
                mapper.insertInbox(IdWorker.getId(), channel.getTenantId(), StringUtils.left(title, 50), body);
                if (StringUtils.isBlank(endpoint)) return result(channel.getId(), true, 0, "", null);
            } else if ("DINGTALK".equals(type) || "WECOM".equals(type)) {
                boolean ding = "DINGTALK".equals(type);
                if (ding && StringUtils.isNotBlank(secret)) {
                    Mac mac = Mac.getInstance("HmacSHA256");
                    mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
                    String sign = Base64.getEncoder().encodeToString(mac.doFinal((now + "\n" + secret).getBytes(StandardCharsets.UTF_8)));
                    endpoint += (endpoint.contains("?") ? "&" : "?") + "timestamp=" + now + "&sign=" + URLEncoder.encode(sign, "UTF-8");
                }
                JSONObject markdown = new JSONObject();
                if (ding) markdown.set("title", title);
                markdown.set(ding ? "text" : "content", "**" + title + "**\n" + effectiveContent);
                body = new JSONObject().set("msgtype", "markdown").set("markdown", markdown).toString();
            } else if (!"WEBHOOK".equals(type)) return result(channel.getId(), false, 0, "", "Unknown channel type");
            GuardedHttpClient.Reply reply = http.request(endpoint, "POST", Collections.emptyMap(), body, 5000);
            boolean success = reply.ok();
            if (success && ("DINGTALK".equals(type) || "WECOM".equals(type)) && JSONUtil.isTypeJSONObject(reply.getBody()))
                success = JSONUtil.parseObj(reply.getBody()).getInt("errcode", 0) == 0;
            String response = reply.getBody();
            if (StringUtils.isNotEmpty(secret)) response = response.replace(secret, "******");
            return result(channel.getId(), success, reply.getStatus(), StringUtils.left(response, 1024), success ? null : "Remote delivery rejected");
        } catch (Exception ex) { return result(channel.getId(), false, 0, "", type + " delivery failed: " + ex.getClass().getSimpleName()); }
    }

    private Map<String, Object> result(String id, boolean success, int status, String body, String error) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("channelId", id); result.put("success", success); result.put("statusCode", status);
        result.put("responseBody", body); result.put("error", error);
        return result;
    }
}
