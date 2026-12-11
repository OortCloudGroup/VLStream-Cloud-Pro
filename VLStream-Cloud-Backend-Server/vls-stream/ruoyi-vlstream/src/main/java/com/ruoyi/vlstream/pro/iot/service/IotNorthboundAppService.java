package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotNorthboundApp;
import com.ruoyi.vlstream.pro.iot.mapper.IotNorthboundAppMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Manages tenant-scoped Northbound Open API credentials (AppKey/AppSecret pool)
 * that can be shared and subscribed across multiple device models.
 */
@Service
@RequiredArgsConstructor
public class IotNorthboundAppService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private final IotNorthboundAppMapper appMapper;
    private final IotRouteSecretCipher secretCipher;
    private final IotSecurityGuard securityGuard;
    private final IotProductService productService;

    public List<Map<String, Object>> listApps(String productIdFilter) {
        String tenantId = ProAuthContext.requireTenantId();
        List<IotNorthboundApp> apps = appMapper.selectList(new LambdaQueryWrapper<IotNorthboundApp>()
                .eq(IotNorthboundApp::getTenantId, tenantId)
                .eq(IotNorthboundApp::getDelFlag, "0")
                .orderByDesc(IotNorthboundApp::getCreateTime));
        if (apps == null || apps.isEmpty()) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>(apps.size());
        for (IotNorthboundApp app : apps) {
            result.add(toView(app, productIdFilter));
        }
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createApp(AppUpsertRequest req) {
        String tenantId = ProAuthContext.requireTenantId();
        if (req == null || StringUtils.isBlank(req.getAppName())) {
            throw new ServiceException("北向应用名称不能为空", 400);
        }
        String webhookUrl = StringUtils.trimToEmpty(req.getWebhookUrl());
        if (StringUtils.isNotBlank(webhookUrl)) {
            securityGuard.validateWebhookUrl(webhookUrl);
        }
        List<String> subscribed = normalizeSubscribedIds(req.getSubscribedProductIds(), tenantId);

        String appKey = "ak_" + randomHex(24);
        String plainSecret = "sk_" + randomHex(32);
        Date now = new Date();

        IotNorthboundApp app = new IotNorthboundApp();
        app.setId(UUID.randomUUID().toString());
        app.setTenantId(tenantId);
        app.setAppName(req.getAppName().trim());
        app.setAppKey(appKey);
        app.setAppSecretEnc(secretCipher.encryptSecret(plainSecret));
        app.setWebhookUrl(webhookUrl);
        app.setSubscribedProductIdsJson(JSONUtil.toJsonStr(subscribed));
        app.setDescription(StringUtils.trimToEmpty(req.getDescription()));
        app.setStatus(normalizeStatus(req.getStatus()));
        app.setRevision(1);
        app.setDelFlag("0");
        app.setCreateBy(ProAuthContext.currentUsername());
        app.setCreateTime(now);
        app.setUpdateTime(now);
        appMapper.insert(app);

        Map<String, Object> view = toView(app, null);
        view.put("plainAppSecret", plainSecret);
        return view;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateApp(String id, AppUpsertRequest req) {
        String tenantId = ProAuthContext.requireTenantId();
        IotNorthboundApp app = requireOwnedApp(id, tenantId);
        if (req == null) {
            return toView(app, null);
        }
        if (StringUtils.isNotBlank(req.getAppName())) {
            app.setAppName(req.getAppName().trim());
        }
        if (req.getWebhookUrl() != null) {
            String url = req.getWebhookUrl().trim();
            if (StringUtils.isNotBlank(url)) {
                securityGuard.validateWebhookUrl(url);
            }
            app.setWebhookUrl(url);
        }
        if (req.getDescription() != null) {
            app.setDescription(req.getDescription().trim());
        }
        if (StringUtils.isNotBlank(req.getStatus())) {
            app.setStatus(normalizeStatus(req.getStatus()));
        }
        if (req.getSubscribedProductIds() != null) {
            List<String> subscribed = normalizeSubscribedIds(req.getSubscribedProductIds(), tenantId);
            app.setSubscribedProductIdsJson(JSONUtil.toJsonStr(subscribed));
        }
        app.setUpdateTime(new Date());
        appMapper.updateById(app);
        return toView(app, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> toggleProductSubscription(String id, String productId, boolean subscribed) {
        String tenantId = ProAuthContext.requireTenantId();
        IotNorthboundApp app = requireOwnedApp(id, tenantId);
        productService.requireOwnedProduct(productId, tenantId);

        Set<String> set = new LinkedHashSet<String>(parseSubscribedIds(app.getSubscribedProductIdsJson()));
        String pid = productId.trim();
        if (subscribed) {
            set.add(pid);
        } else {
            set.remove(pid);
        }
        app.setSubscribedProductIdsJson(JSONUtil.toJsonStr(new ArrayList<String>(set)));
        app.setUpdateTime(new Date());
        appMapper.updateById(app);
        return toView(app, pid);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> rotateSecret(String id) {
        String tenantId = ProAuthContext.requireTenantId();
        IotNorthboundApp app = requireOwnedApp(id, tenantId);
        String plainSecret = "sk_" + randomHex(32);
        app.setAppSecretEnc(secretCipher.encryptSecret(plainSecret));
        app.setUpdateTime(new Date());
        appMapper.updateById(app);

        Map<String, Object> view = toView(app, null);
        view.put("plainAppSecret", plainSecret);
        return view;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteApp(String id) {
        String tenantId = ProAuthContext.requireTenantId();
        IotNorthboundApp app = requireOwnedApp(id, tenantId);
        appMapper.deleteById(app.getId());
    }

    private IotNorthboundApp requireOwnedApp(String id, String tenantId) {
        if (StringUtils.isBlank(id)) {
            throw new ServiceException("北向应用ID不能为空", 400);
        }
        IotNorthboundApp app = appMapper.selectOne(new LambdaQueryWrapper<IotNorthboundApp>()
                .eq(IotNorthboundApp::getId, id.trim())
                .eq(IotNorthboundApp::getTenantId, tenantId)
                .eq(IotNorthboundApp::getDelFlag, "0"));
        if (app == null) {
            throw new ServiceException("北向应用凭据不存在或无权访问", 404);
        }
        return app;
    }

    private List<String> normalizeSubscribedIds(List<String> rawIds, String tenantId) {
        if (rawIds == null || rawIds.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> set = new LinkedHashSet<String>();
        for (String pid : rawIds) {
            if (StringUtils.isNotBlank(pid)) {
                String trimmed = pid.trim();
                productService.requireOwnedProduct(trimmed, tenantId);
                set.add(trimmed);
            }
        }
        return new ArrayList<String>(set);
    }

    private static List<String> parseSubscribedIds(String rawJson) {
        if (StringUtils.isBlank(rawJson)) {
            return Collections.emptyList();
        }
        try {
            JSONArray arr = JSONUtil.parseArray(rawJson);
            List<String> ids = new ArrayList<String>(arr.size());
            for (int i = 0; i < arr.size(); i++) {
                String id = StringUtils.trimToEmpty(arr.getStr(i));
                if (StringUtils.isNotBlank(id) && !ids.contains(id)) {
                    ids.add(id);
                }
            }
            return ids;
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    private static String normalizeStatus(String status) {
        if (StringUtils.isBlank(status)) {
            return "ACTIVE";
        }
        String upper = status.trim().toUpperCase(Locale.ROOT);
        if (!"ACTIVE".equals(upper) && !"DISABLED".equals(upper)) {
            throw new ServiceException("无效的北向应用状态: " + status, 400);
        }
        return upper;
    }

    private static Map<String, Object> toView(IotNorthboundApp app, String productIdFilter) {
        List<String> subscribed = parseSubscribedIds(app.getSubscribedProductIdsJson());
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("id", app.getId());
        view.put("appName", app.getAppName());
        view.put("appKey", app.getAppKey());
        view.put("appSecretMasked", IotRouteSecretCipher.MASK_PLACEHOLDER);
        view.put("webhookUrl", app.getWebhookUrl());
        view.put("subscribedProductIds", subscribed);
        view.put("subscribedToProduct", StringUtils.isNotBlank(productIdFilter) && subscribed.contains(productIdFilter.trim()));
        view.put("description", app.getDescription());
        view.put("status", app.getStatus());
        view.put("lastUsedAt", app.getLastUsedAt());
        view.put("createBy", app.getCreateBy());
        view.put("createTime", app.getCreateTime());
        view.put("updateTime", app.getUpdateTime());
        return view;
    }

    private static String randomHex(int length) {
        byte[] bytes = new byte[(length + 1) / 2];
        RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(HEX[(b >> 4) & 0xF]).append(HEX[b & 0xF]);
        }
        return sb.substring(0, length);
    }

    @Data
    public static class AppUpsertRequest {
        private String appName;
        private String webhookUrl;
        private List<String> subscribedProductIds;
        private String description;
        private String status;
    }
}
