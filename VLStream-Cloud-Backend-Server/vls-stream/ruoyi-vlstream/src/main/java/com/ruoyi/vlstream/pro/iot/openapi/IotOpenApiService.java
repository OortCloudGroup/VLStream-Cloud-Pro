package com.ruoyi.vlstream.pro.iot.openapi;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.openapi.mapper.IotOpenApiAppMapper;
import com.ruoyi.vlstream.pro.iot.openapi.mapper.IotOpenApiAuditLogMapper;
import com.ruoyi.vlstream.pro.iot.service.IotRouteSecretCipher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class IotOpenApiService {
    private final IotOpenApiAppMapper apps;
    private final IotOpenApiAuditLogMapper logs;
    private final IotRouteSecretCipher cipher;
    private final OpenApiLiveTest liveTest;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.ruoyi.vlstream.pro.iot.service.IotProductService productService;

    void setProductService(com.ruoyi.vlstream.pro.iot.service.IotProductService productService) {
        this.productService = productService;
    }

    public static class UpdateAppRequest {
        public String appName, scopesJson, ipAllowlistJson, description, subscribedProductIdsJson;
        public List<String> subscribedProductIds;
        public Integer rateLimitQps, enabled;
    }
    public static class CreateAppRequest extends UpdateAppRequest { }
    public static class LiveTestRequest { public String method, path, body; }

    private QueryWrapper<IotOpenApiApp> owned() {
        return new QueryWrapper<IotOpenApiApp>().eq("tenant_id", ProAuthContext.requireTenantId());
    }

    private IotOpenApiApp owned(String id) {
        IotOpenApiApp app = apps.selectOne(owned().eq("id", id));
        if (app == null) throw new ServiceException("Application not found", 404);
        return app;
    }

    public List<Map<String, Object>> listApps() {
        return apps.selectList(owned().orderByDesc("create_time", "id")).stream().map(this::view).collect(Collectors.toList());
    }

    @Transactional
    public Map<String, Object> createApp(CreateAppRequest request) {
        if (request.appName == null) throw invalid("appName");
        IotOpenApiApp app = new IotOpenApiApp();
        app.setId(UUID.randomUUID().toString()); app.setTenantId(ProAuthContext.requireTenantId());
        app.setAppKey("ak_" + OpenApiSignature.randomHex(8));
        app.setScopesJson("[]"); app.setIpAllowlistJson("[]"); app.setSubscribedProductIdsJson("[]"); app.setRateLimitQps(20); app.setEnabled(1);
        apply(app, request);
        String secret = "sk_" + OpenApiSignature.randomHex(16);
        app.setAppSecretEncrypted(cipher.encryptSecret(secret));
        app.setCreateBy(ProAuthContext.currentUsername()); app.setCreateTime(new Date()); app.setUpdateTime(app.getCreateTime());
        app.setRevision(1); app.setCallCount(0L); app.setDelFlag("0");
        if (apps.insert(app) != 1) throw new ServiceException("Application creation failed");
        return oneTime(app, secret);
    }

    @Transactional
    public Map<String, Object> updateApp(String id, UpdateAppRequest request) {
        IotOpenApiApp app = owned(id);
        apply(app, request);
        save(change(app).set("app_name", app.getAppName()).set("scopes_json", app.getScopesJson())
            .set("ip_allowlist_json", app.getIpAllowlistJson()).set("subscribed_product_ids_json", app.getSubscribedProductIdsJson())
            .set("rate_limit_qps", app.getRateLimitQps())
            .set("enabled", app.getEnabled()).set("description", app.getDescription()));
        return view(owned(id));
    }

    @Transactional
    public Map<String, Object> toggleProductSubscription(String id, String productId, boolean subscribed) {
        if (productId == null || productId.trim().isEmpty()) throw invalid("productId");
        String cleanPid = productId.trim();
        IotOpenApiApp app = owned(id);
        if (productService != null) {
            productService.requireOwnedProduct(cleanPid, app.getTenantId());
        }
        Set<String> set = new LinkedHashSet<>(parseSubscribedIds(app.getSubscribedProductIdsJson()));
        if (subscribed) set.add(cleanPid);
        else set.remove(cleanPid);
        String nextJson = JSONUtil.toJsonStr(new ArrayList<>(set));
        save(change(app).set("subscribed_product_ids_json", nextJson));
        return view(owned(id));
    }

    static List<String> parseSubscribedIds(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) return Collections.emptyList();
        try {
            if (!JSONUtil.isTypeJSONArray(rawJson.trim())) return Collections.emptyList();
            JSONArray arr = JSONUtil.parseArray(rawJson.trim());
            List<String> ids = new ArrayList<>();
            for (Object item : arr) {
                if (item != null && !String.valueOf(item).trim().isEmpty()) {
                    ids.add(String.valueOf(item).trim());
                }
            }
            return ids;
        } catch (RuntimeException ex) {
            return Collections.emptyList();
        }
    }

    @Transactional
    public Map<String, Object> rotateSecret(String id) {
        IotOpenApiApp app = owned(id);
        String raw = "sk_" + OpenApiSignature.randomHex(16);
        save(change(app).set("app_secret_encrypted", cipher.encryptSecret(raw)));
        return oneTime(owned(id), raw);
    }

    private UpdateWrapper<IotOpenApiApp> change(IotOpenApiApp app) {
        return new UpdateWrapper<IotOpenApiApp>().eq("tenant_id", app.getTenantId()).eq("id", app.getId())
            .eq("revision", app.getRevision()).set("revision", app.getRevision() + 1).set("update_time", new Date());
    }

    private void save(UpdateWrapper<IotOpenApiApp> changes) {
        if (apps.update(null, changes) != 1) throw new ServiceException("Application changed; reload and retry", 409);
    }

    public void deleteApp(String id) {
        if (apps.delete(owned().eq("id", id)) != 1) throw new ServiceException("Application not found", 404);
    }

    public List<IotOpenApiAuditLog> listAuditLogs(String appKey, int limit) {
        return logs.selectList(new QueryWrapper<IotOpenApiAuditLog>().eq("tenant_id", ProAuthContext.requireTenantId())
            .eq(appKey != null && !appKey.trim().isEmpty(), "app_key", appKey).orderByDesc("created_at", "id")
            .last("LIMIT " + Math.max(1, Math.min(500, limit))));
    }

    public Map<String, Object> executeLiveSelfTest(String appId, LiveTestRequest request) {
        return liveTest.execute(owned(appId), request);
    }

    private static void apply(IotOpenApiApp app, UpdateAppRequest request) {
        if (request.appName != null) {
            if (request.appName.trim().isEmpty() || request.appName.length() > 128) throw invalid("appName");
            app.setAppName(request.appName.trim());
        }
        if (request.description != null) {
            if (request.description.length() > 512) throw invalid("description");
            app.setDescription(request.description);
        }
        if (request.enabled != null) {
            if (request.enabled != 0 && request.enabled != 1) throw invalid("enabled");
            app.setEnabled(request.enabled);
        }
        if (request.rateLimitQps != null) {
            if (request.rateLimitQps < 1 || request.rateLimitQps > 1000) throw invalid("rateLimitQps");
            app.setRateLimitQps(request.rateLimitQps);
        }
        if (request.scopesJson != null) app.setScopesJson(array(request.scopesJson, "scopesJson"));
        if (request.ipAllowlistJson != null) app.setIpAllowlistJson(array(request.ipAllowlistJson, "ipAllowlistJson"));
        if (request.subscribedProductIds != null) {
            List<String> cleaned = new ArrayList<>();
            for (String pid : request.subscribedProductIds) {
                if (pid != null && !pid.trim().isEmpty()) cleaned.add(pid.trim());
            }
            app.setSubscribedProductIdsJson(JSONUtil.toJsonStr(new LinkedHashSet<>(cleaned)));
        } else if (request.subscribedProductIdsJson != null) {
            app.setSubscribedProductIdsJson(array(request.subscribedProductIdsJson, "subscribedProductIdsJson"));
        }
    }

    private static String array(String text, String field) {
        try {
            if (text.length() > 1024 || !JSONUtil.isTypeJSONArray(text)) throw invalid(field);
            JSONArray values = JSONUtil.parseArray(text);
            for (Object item : values) if (!(item instanceof String) || ((String)item).trim().isEmpty()) throw invalid(field);
            return values.toString();
        } catch (RuntimeException ex) { throw invalid(field); }
    }

    private static ServiceException invalid(String field) { return new ServiceException("Invalid " + field, 400); }

    private Map<String, Object> view(IotOpenApiApp app) {
        String secret = cipher.decryptSecret(app.getAppSecretEncrypted());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", app.getId()); data.put("appKey", app.getAppKey()); data.put("appName", app.getAppName());
        data.put("appSecretMasked", "vls_sec_****" + secret.substring(Math.max(0, secret.length() - 4)));
        List<String> subscribed = parseSubscribedIds(app.getSubscribedProductIdsJson());
        data.put("scopesJson", app.getScopesJson()); data.put("ipAllowlistJson", app.getIpAllowlistJson());
        data.put("subscribedProductIdsJson", app.getSubscribedProductIdsJson() == null ? "[]" : app.getSubscribedProductIdsJson());
        data.put("subscribedProductIds", subscribed);
        data.put("rateLimitQps", app.getRateLimitQps()); data.put("enabled", app.getEnabled());
        data.put("description", app.getDescription()); data.put("lastUsedAt", app.getLastUsedAt());
        data.put("callCount", app.getCallCount()); data.put("revision", app.getRevision());
        data.put("createTime", app.getCreateTime()); data.put("updateTime", app.getUpdateTime());
        return data;
    }

    private Map<String, Object> oneTime(IotOpenApiApp app, String secret) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("app", view(app)); data.put("rawSecret", secret);
        return data;
    }
}
