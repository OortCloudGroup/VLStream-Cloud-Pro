package com.ruoyi.vlstream.pro.mall.sim;

import com.ruoyi.vlstream.pro.mall.sim.mapper.VlsSimCarrierConfigMapper;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.notify.GuardedHttpClient;
import com.ruoyi.vlstream.pro.iot.service.IotRouteSecretCipher;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import com.ruoyi.vlstream.pro.mall.spi.SimCarrierProvider.SimUsageSnapshot;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.util.*;

@Service
@RequiredArgsConstructor
public class SimCarrierConfigService {
    private final VlsSimCarrierConfigMapper mapper;
    private final IotRouteSecretCipher cipher;
    private final IotSecurityGuard guard;
    private final GuardedHttpClient http;

    VlsSimCarrierConfig find(String tenant) {
        return mapper.selectOne(new QueryWrapper<VlsSimCarrierConfig>().eq("tenant_id", tenant));
    }

    public VlsSimCarrierConfig get() {
        VlsSimCarrierConfig config = find(ProAuthContext.requireTenantId());
        if (config == null) { config = new VlsSimCarrierConfig(); config.setEnabled(0); }
        JSONObject headers = headers(config);
        for (String name : new ArrayList<>(headers.keySet())) headers.set(name, "******");
        config.setExtraHeadersJson(headers.toString());
        return config;
    }

    public String save(VlsSimCarrierConfig input) {
        String tenant = ProAuthContext.requireTenantId();
        VlsSimCarrierConfig row = find(tenant);
        boolean fresh = row == null;
        if (fresh) { row = new VlsSimCarrierConfig(); row.setId(UUID.randomUUID().toString()); row.setTenantId(tenant); }
        configure(row, input);
        row.setRevision(fresh ? 1 : row.getRevision() + 1);
        if (fresh) mapper.insert(row); else mapper.update(row, scoped(row));
        return row.getId();
    }

    private void configure(VlsSimCarrierConfig row, VlsSimCarrierConfig input) {
        String template = input.getEndpointTemplate();
        if (StringUtils.isBlank(template)) throw new ServiceException("Carrier endpoint required", 400);
        URI probe = URI.create(template.replace("{iccid}", "probe").replace("{carrier}", "probe"));
        URI other = URI.create(template.replace("{iccid}", "other").replace("{carrier}", "other"));
        if (probe.getUserInfo() != null || !Objects.equals(probe.getRawAuthority(), other.getRawAuthority())) throw new ServiceException("Invalid carrier endpoint authority", 400);
        guard.validateWebhookUrl(probe.toString());
        String method = StringUtils.defaultIfBlank(input.getHttpMethod(), "GET").toUpperCase(Locale.ROOT);
        if (!method.equals("GET") && !method.equals("POST")) throw new ServiceException("Expected GET or POST", 400);
        boolean sameEndpoint = template.equals(row.getEndpointTemplate());
        if (!sameEndpoint) { row.setApiKeyEncrypted(""); row.setExtraHeadersJson("{}"); }
        row.setHttpMethod(method); row.setEndpointTemplate(template);
        row.setProviderName(StringUtils.defaultIfBlank(input.getProviderName(), "HTTP_CARRIER"));
        row.setAuthHeaderName(StringUtils.defaultIfBlank(input.getAuthHeaderName(), "Authorization"));
        if (StringUtils.isNotBlank(input.getApiKey()) && !"******".equals(input.getApiKey())) row.setApiKeyEncrypted(cipher.encryptSecret(input.getApiKey()));
        JSONObject old = headers(row);
        JSONObject extra = input.getExtraHeadersJson() == null ? JSONUtil.parseObj(old.toString()) : headers(input);
        if (input.getExtraHeadersJson() != null) for (String name : new ArrayList<>(extra.keySet())) {
            String value = extra.getStr(name);
            extra.set(name, "******".equals(value) ? old.getStr(name) : cipher.encryptSecret(value));
        }
        row.setExtraHeadersJson(extra.toString());
        row.setUsedMbJsonPath(StringUtils.defaultIfBlank(input.getUsedMbJsonPath(), "data.usedMb"));
        row.setQuotaMbJsonPath(StringUtils.defaultIfBlank(input.getQuotaMbJsonPath(), "data.monthlyQuotaMb"));
        row.setTimeoutMs(input.getTimeoutMs() == null ? 5000 : Math.max(100, Math.min(30000, input.getTimeoutMs())));
        row.setEnabled(Integer.valueOf(1).equals(input.getEnabled()) ? 1 : 0);
    }

    public Map<String, Object> testConfig(Map<String, Object> sample) {
        VlsSimCarrierConfig config = find(ProAuthContext.requireTenantId());
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            VlsSimCarrierConfig candidate = config;
            if (sample.containsKey("endpointTemplate")) {
                candidate = new VlsSimCarrierConfig();
                if (config != null) org.springframework.beans.BeanUtils.copyProperties(config, candidate);
                VlsSimCarrierConfig input = new VlsSimCarrierConfig();
                JSONObject form = new JSONObject(sample);
                input.setEndpointTemplate(form.getStr("endpointTemplate")); input.setHttpMethod(form.getStr("httpMethod"));
                input.setProviderName(form.getStr("providerName")); input.setAuthHeaderName(form.getStr("authHeaderName"));
                input.setApiKey(form.getStr("apiKey")); input.setExtraHeadersJson(form.getStr("extraHeadersJson"));
                input.setUsedMbJsonPath(form.getStr("usedMbJsonPath")); input.setQuotaMbJsonPath(form.getStr("quotaMbJsonPath"));
                input.setTimeoutMs(form.getInt("timeoutMs")); configure(candidate, input);
            }
            if (candidate == null) throw new ServiceException("Carrier configuration required", 400);
            String iccid = Objects.toString(sample.getOrDefault("iccid", sample.get("sampleIccid")), "");
            SimUsageSnapshot snapshot = fetch(candidate, iccid, Objects.toString(sample.get("carrier"), ""));
            if (config != null && Objects.equals(candidate.getEndpointTemplate(), config.getEndpointTemplate())) status(config, "SUCCESS", null);
            result.put("success", true); result.put("usedMb", snapshot.getUsedMb()); result.put("monthlyQuotaMb", snapshot.getMonthlyQuotaMb());
        } catch (Exception ex) {
            String error = diagnostic(ex);
            if (config != null && (!sample.containsKey("endpointTemplate") || Objects.equals(config.getEndpointTemplate(), sample.get("endpointTemplate")))) status(config, "FAILED", error);
            result.put("success", false); result.put("error", error);
        }
        return result;
    }

    static String diagnostic(Exception ex) { return ex instanceof ServiceException ? ex.getMessage() : "Carrier request failed: " + ex.getClass().getSimpleName(); }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void status(VlsSimCarrierConfig config, String status, String error) {
        mapper.update(null, scoped(config).set("last_status", status).set("last_error", StringUtils.left(error, 512)).set("last_tested_at", new Date()));
    }
    private UpdateWrapper<VlsSimCarrierConfig> scoped(VlsSimCarrierConfig config) {
        return new UpdateWrapper<VlsSimCarrierConfig>().eq("id", config.getId()).eq("tenant_id", config.getTenantId());
    }
    private JSONObject headers(VlsSimCarrierConfig config) { return JSONUtil.parseObj(StringUtils.defaultIfBlank(config.getExtraHeadersJson(), "{}")); }

    SimUsageSnapshot fetch(VlsSimCarrierConfig config, String iccid, String carrier) throws Exception {
        if (StringUtils.isBlank(iccid)) throw new ServiceException("ICCID required", 400);
        String url = config.getEndpointTemplate().replace("{iccid}", URLEncoder.encode(iccid, "UTF-8").replace("+", "%20"))
                .replace("{carrier}", URLEncoder.encode(StringUtils.defaultString(carrier), "UTF-8").replace("+", "%20"));
        Map<String, String> headers = new LinkedHashMap<>();
        JSONObject extra = headers(config);
        for (String name : extra.keySet()) headers.put(name, cipher.decryptSecret(extra.getStr(name)));
        if (StringUtils.isNotBlank(config.getApiKeyEncrypted())) headers.put(config.getAuthHeaderName(), cipher.decryptSecret(config.getApiKeyEncrypted()));
        String body = "POST".equals(config.getHttpMethod()) ? new JSONObject().set("iccid", iccid).set("carrier", carrier).toString() : null;
        GuardedHttpClient.Reply reply = http.request(url, config.getHttpMethod(), headers, body, config.getTimeoutMs());
        if (!reply.ok()) throw new ServiceException("Carrier HTTP " + reply.getStatus(), 502);
        JSONObject json = JSONUtil.parseObj(reply.getBody());
        return new SimUsageSnapshot(metric(json, config.getUsedMbJsonPath()), metric(json, config.getQuotaMbJsonPath()), config.getProviderName());
    }

    private long metric(JSONObject json, String path) {
        Object value = json.getByPath(path);
        try {
            long mb = new BigDecimal(String.valueOf(value)).longValueExact();
            if (mb >= 0) return mb;
        } catch (IllegalArgumentException | ArithmeticException ignored) { }
        throw new ServiceException("Missing or invalid usage metric: " + path, 502);
    }
}
