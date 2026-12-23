package com.ruoyi.vlstream.pro.iot.adapter;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import java.net.URI;
import java.time.Duration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotVideoRestreamTask;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotVideoRestreamTaskMapper;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Bridges video_stream/ptz_control/recording Traits to WVP/ZLM capabilities without coupling MQTT to media frames.
 */
@Service
@RequiredArgsConstructor
public class WvpVideoTraitAdapter {

    private final IotProductService productService;
    private final IotVideoRestreamTaskMapper restreamTaskMapper;

    @Value("${vlstream.zlm.base-url}") private String baseUrl;
    @Value("${vlstream.zlm.secret}") private String secret;
    @Value("${vlstream.zlm.default-vhost:__defaultVhost__}") private String vhost;
    @Value("${vlstream.zlm.default-app:live}") private String app;
    @Value("${vlstream.wvp.base-url:}") private String wvpBaseUrl = "";
    @Autowired(required = false) private IotDeviceMapper deviceMapper;
    @Autowired(required = false) private com.ruoyi.vlstream.pro.mall.service.DeviceEntitlementService entitlementService;
    private RestTemplate http = new RestTemplateBuilder().setConnectTimeout(Duration.ofSeconds(3))
            .setReadTimeout(Duration.ofSeconds(12)).build();

    void setRestTemplate(RestTemplate http) { this.http = http; }
    void setDeviceMapper(IotDeviceMapper deviceMapper) { this.deviceMapper = deviceMapper; }
    void setEntitlementService(com.ruoyi.vlstream.pro.mall.service.DeviceEntitlementService entitlementService) { this.entitlementService = entitlementService; }
    void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
    void setSecret(String secret) { this.secret = secret; }
    void setWvpBaseUrl(String wvpBaseUrl) { this.wvpBaseUrl = wvpBaseUrl; }

    public Map<String, Object> getVideoIntegrationOverview(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct product = productService.requireOwnedProduct(productId, tenantId);
        List<IotVideoRestreamTask> restreams = restreamTaskMapper.selectList(
                new LambdaQueryWrapper<IotVideoRestreamTask>()
                        .eq(IotVideoRestreamTask::getTenantId, tenantId)
                        .eq(IotVideoRestreamTask::getProductId, product.getId())
                        .eq(IotVideoRestreamTask::getDelFlag, "0")
                        .orderByDesc(IotVideoRestreamTask::getCreateTime));

        boolean zlmConfigured = StringUtils.isNotBlank(baseUrl) && StringUtils.isNotBlank(secret);
        boolean zlmReachable = false;
        String zlmStatusMessage = zlmConfigured ? "未探测" : "未配置 ZLMediaKit 地址或密钥";
        if (zlmConfigured) {
            try {
                request("getServerConfig");
                zlmReachable = true;
                zlmStatusMessage = "ZLMediaKit 服务在线";
            } catch (Exception ex) {
                zlmReachable = false;
                zlmStatusMessage = "ZLMediaKit 暂不可达: " + StringUtils.left(ex.getMessage(), 180);
            }
        }

        int boundDeviceCount = 0;
        int onlineDeviceCount = 0;
        int videoDeviceCount = 0;
        if (deviceMapper != null) {
            List<IotDevice> devList = deviceMapper.selectList(new LambdaQueryWrapper<IotDevice>()
                    .eq(IotDevice::getTenantId, tenantId)
                    .eq(IotDevice::getProductId, product.getId())
                    .eq(IotDevice::getDelFlag, "0"));
            if (devList != null) {
                boundDeviceCount = devList.size();
                for (IotDevice d : devList) {
                    if ("ONLINE".equalsIgnoreCase(d.getOnlineStatus())) onlineDeviceCount++;
                    if (StringUtils.isNotBlank(d.getExternalAdapterRefJson())) videoDeviceCount++;
                }
            }
        }

        int pushingCount = 0;
        int errorCount = 0;
        if (restreams != null) {
            for (IotVideoRestreamTask r : restreams) {
                if ("PUSHING".equalsIgnoreCase(r.getStatus())) pushingCount++;
                else if ("ERROR".equalsIgnoreCase(r.getStatus())) errorCount++;
            }
        }

        Map<String, Object> overview = new LinkedHashMap<String, Object>();
        overview.put("productId", product.getId());
        overview.put("protocolType", product.getProtocolType());
        overview.put("cascadeRoute", "/gbmanger/platform");
        overview.put("nvrCloudStorageRoute", "/service-mall/cloud-storage");
        overview.put("zlmConfigured", zlmConfigured);
        overview.put("zlmReachable", zlmReachable);
        overview.put("zlmStatusMessage", zlmStatusMessage);
        overview.put("zlmVhost", vhost);
        overview.put("zlmApp", app);
        overview.put("wvpConfigured", StringUtils.isNotBlank(wvpBaseUrl));
        overview.put("boundDeviceCount", boundDeviceCount);
        overview.put("onlineDeviceCount", onlineDeviceCount);
        overview.put("videoDeviceCount", videoDeviceCount);
        Map<String, Object> recordingSummary = new LinkedHashMap<String, Object>();
        recordingSummary.put("boundVideoDevices", videoDeviceCount);
        if (entitlementService != null) {
            try {
                Map<String, Object> storageSummary = entitlementService.getCloudStorageSummary();
                recordingSummary.put("activatedDeviceCount", storageSummary.get("activatedDeviceCount"));
                recordingSummary.put("activeServiceCount", storageSummary.get("activeServiceCount"));
                recordingSummary.put("totalStorageBytes", storageSummary.get("totalStorageBytes"));
                recordingSummary.put("available", true);
            } catch (Exception ignored) {
                recordingSummary.put("available", false);
            }
        } else {
            recordingSummary.put("available", false);
        }
        overview.put("recordingSummary", recordingSummary);
        Map<String, Object> stats = new LinkedHashMap<String, Object>();
        stats.put("total", restreams == null ? 0 : restreams.size());
        stats.put("pushing", pushingCount);
        stats.put("error", errorCount);
        overview.put("restreamStats", stats);
        overview.put("restreams", restreams);
        return overview;
    }

    @Transactional(rollbackFor = Exception.class)
    public IotVideoRestreamTask updateRestreamTask(String productId, String taskId, IotVideoRestreamTask input) {
        IotVideoRestreamTask task = owned(productId, taskId);
        if ("PUSHING".equalsIgnoreCase(task.getStatus()) || StringUtils.isNotBlank(task.getZlmProxyKey())) {
            throw new ServiceException("请先停止转推任务再编辑", 409);
        }
        if (input == null || StringUtils.isBlank(input.getName()) || StringUtils.isBlank(input.getTargetRtmpUrl())) {
            throw new ServiceException("转推任务名称与目标 RTMP/SRT 地址不能为空", 400);
        }
        String url = input.getTargetRtmpUrl().trim();
        if (!url.startsWith("rtmp://") && !url.startsWith("rtmps://") && !url.startsWith("srt://")) {
            throw new ServiceException("转推目标地址必须以 rtmp://、rtmps:// 或 srt:// 开头", 400);
        }
        String source = StringUtils.trimToNull(input.getSourceStreamUrl());
        if (source == null) {
            throw new ServiceException("源流地址不能为空", 400);
        }
        validateSource(source);
        task.setName(input.getName().trim());
        task.setSourceStreamUrl(source);
        task.setTargetRtmpUrl(url);
        task.setLastError(null);
        task.setStatus("READY");
        task.setUpdateTime(new Date());
        restreamTaskMapper.updateById(task);
        return task;
    }

    @Transactional(rollbackFor = Exception.class)
    public IotVideoRestreamTask createRestreamTask(String productId, IotVideoRestreamTask input) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        if (input == null || StringUtils.isBlank(input.getName()) || StringUtils.isBlank(input.getTargetRtmpUrl())) {
            throw new ServiceException("转推任务名称与目标 RTMP/SRT 地址不能为空", 400);
        }
        String url = input.getTargetRtmpUrl().trim();
        if (!url.startsWith("rtmp://") && !url.startsWith("rtmps://") && !url.startsWith("srt://")) {
            throw new ServiceException("转推目标地址必须以 rtmp://、rtmps:// 或 srt:// 开头", 400);
        }
        Date now = new Date();
        IotVideoRestreamTask task = new IotVideoRestreamTask();
        task.setId(UUID.randomUUID().toString());
        task.setTenantId(tenantId);
        task.setProductId(productId);
        task.setDeviceId(input.getDeviceId());
        task.setName(input.getName().trim());
        String source = StringUtils.trimToNull(input.getSourceStreamUrl());
        if (source != null) validateSource(source);
        task.setSourceStreamUrl(source);
        task.setTargetRtmpUrl(url);
        task.setStreamKeyEnc(input.getStreamKeyEnc());
        task.setStatus("READY");
        task.setEnabled(input.getEnabled() == null ? 1 : input.getEnabled());
        task.setRevision(1);
        task.setDelFlag("0");
        task.setCreateBy(ProAuthContext.currentUsername());
        task.setCreateTime(now);
        task.setUpdateTime(now);
        restreamTaskMapper.insert(task);
        return task;
    }

    private static void validateSource(String source) {
        try {
            URI uri = URI.create(source);
            if (uri.getHost() != null && source.length() <= 512 && java.util.Arrays.asList("http", "https", "rtsp", "rtmp", "flv").contains(uri.getScheme())) return;
        } catch (IllegalArgumentException invalid) {
            throw new ServiceException("视频来源 URL 格式无效", 400);
        }
        throw new ServiceException("视频来源必须是有效的 RTSP/RTMP/HTTP/FLV 地址", 400);
    }

    private IotVideoRestreamTask owned(String productId, String taskId) {
        String tenant = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenant);
        IotVideoRestreamTask task = restreamTaskMapper.selectOne(new QueryWrapper<IotVideoRestreamTask>()
                .eq("id", taskId).eq("product_id", productId).eq("tenant_id", tenant).eq("del_flag", "0").last("FOR UPDATE"));
        if (task == null) throw new ServiceException("转推任务不存在", 404);
        return task;
    }

    private JsonNode request(String api, String... params) {
        UriComponentsBuilder url = UriComponentsBuilder.fromHttpUrl(baseUrl).pathSegment("index", "api", api).queryParam("secret", "{secret}");
        Map<String,String> values = new LinkedHashMap<>();
        values.put("secret", secret);
        for (int index = 0; index < params.length; index += 2) {
            url.queryParam(params[index], "{" + params[index] + "}");
            values.put(params[index], params[index+1]);
        }
        try {
            JsonNode result = http.getForObject(url.encode().buildAndExpand(values).toUri(), JsonNode.class);
            if (result == null || !result.path("code").isIntegralNumber()) throw new ZlmFailure(api + ": invalid response");
            if (result.path("code").asInt() != 0) {
                String message = result.path("msg").asText("").replace(secret, "***").replaceAll("(?i)(rtsp|rtmp|https?|srt)://\\S+", "[url]");
                throw new ZlmFailure(api + " (" + result.get("code") + "): " + message);
            }
            return result.path("data");
        } catch (RestClientException ex) {
            throw new ZlmFailure(api + ": " + ex.getClass().getSimpleName());
        }
    }

    private static class ZlmFailure extends RuntimeException {
        ZlmFailure(String message) { super(message); }
    }

    private JsonNode push(IotVideoRestreamTask task) {
        String schema = StringUtils.startsWithIgnoreCase(task.getTargetRtmpUrl(), "srt://") ? "srt" : "rtmp";
        return request("addStreamPusherProxy", "vhost", vhost, "app", app, "stream", task.getId(), "schema", schema, "dst_url", task.getTargetRtmpUrl());
    }

    private IotVideoRestreamTask save(IotVideoRestreamTask task, String status, String error) {
        task.setStatus(status);
        task.setLastError(StringUtils.left(error, 512));
        task.setLastSyncedAt(new Date());
        task.setUpdateTime(task.getLastSyncedAt());
        restreamTaskMapper.updateById(task);
        return task;
    }

    @Transactional
    public IotVideoRestreamTask startRestreamTask(String productId, String taskId) {
        IotVideoRestreamTask task = owned(productId, taskId);
        if (StringUtils.isBlank(task.getSourceStreamUrl())) throw new ServiceException("请先设置来源流地址", 400);
        validateSource(task.getSourceStreamUrl());
        if (StringUtils.isNotBlank(task.getZlmProxyKey())) return syncMedia(task);
        try {
            JsonNode data;
            try {
                data = push(task);
            } catch (ZlmFailure failure) {
                if (!StringUtils.containsAny(failure.getMessage().toLowerCase(java.util.Locale.ROOT), "not found", "can not find", "cannot find", "不存在", "未找到")) throw failure;
                request("addStreamProxy", "vhost", vhost, "app", app, "stream", task.getId(), "url", task.getSourceStreamUrl());
                data = push(task);
            }
            String key = data.path("key").asText();
            if (StringUtils.isBlank(key)) throw new ZlmFailure("ZLM 未返回转推代理键");
            task.setZlmProxyKey(key);
            return save(task, "PUSHING", null);
        } catch (ZlmFailure failure) { return save(task, "ERROR", failure.getMessage()); }
    }

    @Transactional
    public IotVideoRestreamTask stopRestreamTask(String productId, String taskId) {
        IotVideoRestreamTask task = owned(productId, taskId);
        try {
            if (StringUtils.isNotBlank(task.getZlmProxyKey())) {
                JsonNode data = request("delStreamPusherProxy", "key", task.getZlmProxyKey());
                if (data.has("flag") && !data.path("flag").asBoolean()) throw new ZlmFailure("ZLM 未确认停止转推");
                task.setZlmProxyKey(null);
            }
            if (!"READY".equals(task.getStatus()) && !"STOPPED".equals(task.getStatus()))
                request("delStreamProxy", "key", vhost + "/" + app + "/" + task.getId());
            return save(task, "STOPPED", null);
        } catch (ZlmFailure failure) { return save(task, "ERROR", failure.getMessage()); }
    }

    @Transactional
    public IotVideoRestreamTask syncRestreamStatus(String productId, String taskId) { return syncMedia(owned(productId, taskId)); }

    private IotVideoRestreamTask syncMedia(IotVideoRestreamTask task) {
        try {
            JsonNode rows = request("getMediaList", "schema", "rtmp", "vhost", vhost, "app", app, "stream", task.getId());
            if (StringUtils.isBlank(task.getZlmProxyKey())) return save(task, task.getStatus(), task.getLastError());
            boolean localStreamFound = false;
            for (JsonNode row : rows) {
                if (task.getId().equals(row.path("stream").asText()) && app.equals(row.path("app").asText()) && vhost.equals(row.path("vhost").asText())) {
                    localStreamFound = true;
                    break;
                }
            }
            if (!localStreamFound) {
                return save(task, "ERROR", "未检测到该任务的媒体流");
            }
            try {
                JsonNode pushers = request("listStreamPusherProxy");
                if (pushers != null && pushers.isArray()) {
                    for (JsonNode p : pushers) {
                        if (task.getZlmProxyKey().equals(p.path("key").asText())) {
                            return save(task, "PUSHING", null);
                        }
                    }
                    return save(task, "ERROR", "仅检测到本地流，ZLM 未返回远端推流代理确认");
                }
            } catch (ZlmFailure unsupported) {
                return save(task, "PUSHING", "仅检测到本地流（当前 ZLM 未支持 listStreamPusherProxy 远端状态确认）");
            }
            return save(task, "PUSHING", "仅检测到本地流，ZLM 未返回远端推流代理确认");
        } catch (ZlmFailure failure) { return save(task, "ERROR", failure.getMessage()); }
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteRestreamTask(String productId, String taskId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        IotVideoRestreamTask existing = restreamTaskMapper.selectOne(
                new LambdaQueryWrapper<IotVideoRestreamTask>()
                        .eq(IotVideoRestreamTask::getId, taskId)
                        .eq(IotVideoRestreamTask::getTenantId, tenantId)
                        .eq(IotVideoRestreamTask::getProductId, productId));
        if (existing != null) {
            if (StringUtils.isNotBlank(existing.getZlmProxyKey()) || "PUSHING".equalsIgnoreCase(existing.getStatus())) {
                throw new ServiceException("请先停止转推任务", 409);
            }
            restreamTaskMapper.deleteById(existing.getId());
        }
    }
}
