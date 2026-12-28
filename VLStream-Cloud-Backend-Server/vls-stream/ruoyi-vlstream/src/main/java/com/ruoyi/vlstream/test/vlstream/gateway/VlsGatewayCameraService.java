package com.ruoyi.vlstream.test.vlstream.gateway;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.LoginHelper;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.test.vlstream.compute.ComputeCredentialCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * ISUP / 大华独立网关设备档案与运行状态同步服务。
 * 提供租户隔离的设备 CRUD、密码加密/脱敏、在线同步、视频广场目录聚合及实时流/PTZ/抓图代理。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VlsGatewayCameraService {

    private final GatewayCameraMapper cameraMapper;
    private final CameraGatewayClient gatewayClient;
    private final CameraGatewayProperties properties;
    private final ComputeCredentialCipher cipher;
    private final ObjectMapper objectMapper;

    public static String currentTenant() {
        try {
            String tenant = TenantContextHolder.getTenantId();
            return StringUtils.defaultIfBlank(tenant, "000000");
        } catch (Exception ex) {
            return "000000";
        }
    }

    public static Long currentUserId() {
        try {
            String raw = LoginHelper.getUserId();
            return StringUtils.isNumeric(raw) ? Long.valueOf(raw) : null;
        } catch (Exception ex) {
            return null;
        }
    }

    public Map<String, Object> gatewayStatus() {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("enabled", properties.isEnabled());
        result.put("baseUrl", properties.getBaseUrl());
        if (!properties.isEnabled()) {
            result.put("reachable", false);
            result.put("message", "独立协议网关尚未启用（vlstream.camera-gateway.enabled=false）");
            return result;
        }
        try {
            JsonNode status = gatewayClient.status();
            result.put("reachable", true);
            result.put("status", status);
        } catch (Exception ex) {
            result.put("reachable", false);
            result.put("message", ex.getMessage());
        }
        return result;
    }

    public JsonNode restartAdapter(String name) {
        if (!properties.isEnabled()) {
            throw new ServiceException("协议网关未启用", 503);
        }
        return gatewayClient.restartAdapter(name);
    }

    public List<GatewayCamera> list(String protocol, String keyword, String status) {
        String tenant = currentTenant();
        LambdaQueryWrapper<GatewayCamera> q = new LambdaQueryWrapper<GatewayCamera>()
                .eq(GatewayCamera::getTenantId, tenant)
                .eq(StringUtils.isNotBlank(protocol), GatewayCamera::getProtocol, normalizeProtocol(protocol))
                .eq(StringUtils.isNotBlank(status), GatewayCamera::getStatus, StringUtils.upperCase(StringUtils.trim(status), Locale.ROOT))
                .and(StringUtils.isNotBlank(keyword), w -> w
                        .like(GatewayCamera::getDeviceName, keyword)
                        .or().like(GatewayCamera::getDeviceId, keyword)
                        .or().like(GatewayCamera::getIpAddress, keyword)
                        .or().like(GatewayCamera::getSerialNo, keyword))
                .orderByDesc(GatewayCamera::getStatus)
                .orderByDesc(GatewayCamera::getUpdateTime);
        List<GatewayCamera> rows = cameraMapper.selectList(q);
        for (GatewayCamera row : rows) {
            sanitize(row);
        }
        return rows;
    }

    public GatewayCamera requireOwned(Long id) {
        GatewayCamera cam = cameraMapper.selectById(id);
        if (cam == null || !Objects.equals(currentTenant(), cam.getTenantId())) {
            throw new ServiceException("设备不存在或无权访问", 404);
        }
        return cam;
    }

    public GatewayCamera getMasked(Long id) {
        GatewayCamera cam = requireOwned(id);
        sanitize(cam);
        return cam;
    }

    @Transactional(rollbackFor = Exception.class)
    public GatewayCamera create(GatewayCamera req) {
        String protocol = normalizeProtocol(req.getProtocol());
        if (!Arrays.asList("ISUP", "DAHUA").contains(protocol)) {
            throw new ServiceException("协议类型仅支持 ISUP 或 DAHUA", 400);
        }
        if (StringUtils.isBlank(req.getDeviceId())) {
            throw new ServiceException("设备 ID 不能为空", 400);
        }
        String tenant = currentTenant();
        String trimmedDeviceId = req.getDeviceId().trim();
        GatewayCamera existing = cameraMapper.selectIncludingDeleted(tenant, protocol, trimmedDeviceId);
        if (existing != null && !Integer.valueOf(1).equals(existing.getIsDeleted())) {
            throw new ServiceException("同协议设备 ID 已存在：" + trimmedDeviceId, 409);
        }
        boolean restoring = existing != null;
        GatewayCamera cam = restoring ? existing : new GatewayCamera();
        if (!restoring) {
            cam.setId(IdWorker.getId());
            cam.setCreateTime(new Date());
        }
        cam.setTenantId(tenant);
        cam.setProtocol(protocol);
        cam.setDeviceId(trimmedDeviceId);
        cam.setDeviceName(StringUtils.defaultIfBlank(StringUtils.trim(req.getDeviceName()), trimmedDeviceId));
        cam.setSerialNo(StringUtils.trimToNull(req.getSerialNo()));
        cam.setIpAddress(StringUtils.trimToNull(req.getIpAddress()));
        cam.setPort(req.getPort() != null ? req.getPort() : ("DAHUA".equals(protocol) ? 37777 : 7660));
        cam.setUsername(StringUtils.defaultIfBlank(StringUtils.trim(req.getUsername()), "admin"));
        cam.setPasswordEnc(StringUtils.isNotEmpty(req.getPassword()) ? cipher.encrypt(req.getPassword()) : null);
        cam.setChannelNo(req.getChannelNo() != null && req.getChannelNo() > 0 ? req.getChannelNo() : 1);
        cam.setStatus("OFFLINE");
        cam.setLastHeartbeatAt(null);
        cam.setLatitude(req.getLatitude());
        cam.setLongitude(req.getLongitude());
        cam.setAddress(StringUtils.trimToNull(req.getAddress()));
        cam.setRemark(StringUtils.trimToNull(req.getRemark()));
        cam.setExtraJson(req.getExtraJson());
        cam.setIsDeleted(0);
        cam.setCreateUser(currentUserId());
        cam.setUpdateTime(new Date());

        if ("DAHUA".equals(protocol) && properties.isEnabled() && StringUtils.isNotBlank(cam.getIpAddress())) {
            try {
                JsonNode res = gatewayClient.connectDahua(cam.getDeviceId(), cam.getIpAddress(), cam.getPort(),
                        cam.getUsername(), StringUtils.defaultString(req.getPassword()));
                if (res != null && res.path("online").asBoolean(false)) {
                    cam.setStatus("ONLINE");
                    cam.setLastHeartbeatAt(new Date());
                    if (res.hasNonNull("serial")) {
                        cam.setSerialNo(res.path("serial").asText());
                    }
                }
            } catch (Exception ex) {
                log.warn("大华设备 {} 初次直连失败，先保留档案待重试：{}", cam.getDeviceId(), ex.getMessage());
            }
        }
        if (restoring) {
            cameraMapper.restoreCamera(cam);
        } else {
            cameraMapper.insert(cam);
        }
        sanitize(cam);
        return cam;
    }

    @Transactional(rollbackFor = Exception.class)
    public GatewayCamera update(Long id, GatewayCamera req) {
        GatewayCamera cam = requireOwned(id);
        if (StringUtils.isNotBlank(req.getDeviceName())) {
            cam.setDeviceName(req.getDeviceName().trim());
        }
        if (req.getSerialNo() != null) {
            cam.setSerialNo(StringUtils.trimToNull(req.getSerialNo()));
        }
        boolean connChanged = false;
        if (req.getIpAddress() != null && !Objects.equals(StringUtils.trimToNull(req.getIpAddress()), cam.getIpAddress())) {
            cam.setIpAddress(StringUtils.trimToNull(req.getIpAddress()));
            connChanged = true;
        }
        if (req.getPort() != null && !Objects.equals(req.getPort(), cam.getPort())) {
            cam.setPort(req.getPort());
            connChanged = true;
        }
        if (req.getUsername() != null && !Objects.equals(StringUtils.trimToNull(req.getUsername()), cam.getUsername())) {
            cam.setUsername(StringUtils.trimToNull(req.getUsername()));
            connChanged = true;
        }
        if (StringUtils.isNotEmpty(req.getPassword())) {
            cam.setPasswordEnc(cipher.encrypt(req.getPassword()));
            connChanged = true;
        }
        if (req.getChannelNo() != null && req.getChannelNo() > 0) {
            cam.setChannelNo(req.getChannelNo());
        }
        if (req.getLatitude() != null || req.getLongitude() != null) {
            cam.setLatitude(req.getLatitude());
            cam.setLongitude(req.getLongitude());
        }
        if (req.getAddress() != null) {
            cam.setAddress(StringUtils.trimToNull(req.getAddress()));
        }
        if (req.getRemark() != null) {
            cam.setRemark(StringUtils.trimToNull(req.getRemark()));
        }
        if (connChanged && "DAHUA".equalsIgnoreCase(cam.getProtocol()) && properties.isEnabled() && StringUtils.isNotBlank(cam.getIpAddress())) {
            try {
                String plainPwd = StringUtils.isNotEmpty(req.getPassword())
                        ? req.getPassword()
                        : (StringUtils.isNotBlank(cam.getPasswordEnc()) ? cipher.decrypt(cam.getPasswordEnc()) : "");
                JsonNode res = gatewayClient.connectDahua(cam.getDeviceId(), cam.getIpAddress(), cam.getPort(),
                        cam.getUsername(), StringUtils.defaultString(plainPwd));
                if (res != null && res.path("online").asBoolean(false)) {
                    cam.setStatus("ONLINE");
                    cam.setLastHeartbeatAt(new Date());
                } else {
                    cam.setStatus("OFFLINE");
                }
            } catch (Exception ex) {
                cam.setStatus("OFFLINE");
                log.warn("大华设备 {} 连接参数变更后重连失败：{}", cam.getDeviceId(), ex.getMessage());
            }
        }
        cam.setUpdateTime(new Date());
        cameraMapper.updateById(cam);
        sanitize(cam);
        return cam;
    }

    @Transactional(rollbackFor = Exception.class)
    public GatewayCamera updateLocation(Long id, BigDecimal longitude, BigDecimal latitude, String address) {
        GatewayCamera cam = requireOwned(id);
        cam.setLongitude(longitude);
        cam.setLatitude(latitude);
        cam.setAddress(StringUtils.trimToNull(address));
        cam.setUpdateTime(new Date());
        cameraMapper.updateById(cam);
        sanitize(cam);
        return cam;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        GatewayCamera cam = requireOwned(id);
        if ("DAHUA".equalsIgnoreCase(cam.getProtocol()) && properties.isEnabled()) {
            gatewayClient.disconnectDahua(cam.getDeviceId());
        }
        cameraMapper.deleteById(id);
    }

    public Map<String, Object> openLive(Long id) {
        GatewayCamera cam = requireOwned(id);
        if (!properties.isEnabled()) {
            throw new ServiceException("协议网关尚未启用，请先配置并启动 VLStream-Camera-Gateway", 503);
        }
        JsonNode res = gatewayClient.openLive(cam.getDeviceId());
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("id", String.valueOf(cam.getId()));
        map.put("deviceId", cam.getDeviceId());
        map.put("protocol", cam.getProtocol());
        map.put("channel", cam.getChannelNo() == null ? 1 : cam.getChannelNo());
        map.put("app", res.path("app").asText("rtp"));
        map.put("stream", res.path("stream").asText(""));
        map.put("rtspUrl", res.path("rtspUrl").asText(""));
        String publicBase = StringUtils.trimToEmpty(properties.getZlmPublicBaseUrl());
        if (StringUtils.isNotBlank(publicBase)) {
            while (publicBase.endsWith("/")) {
                publicBase = publicBase.substring(0, publicBase.length() - 1);
            }
            String app = String.valueOf(map.get("app"));
            String stream = String.valueOf(map.get("stream"));
            map.put("flvUrl", publicBase + "/" + app + "/" + stream + ".live.flv");
            map.put("hlsUrl", publicBase + "/" + app + "/" + stream + "/hls.m3u8");
            map.put("webrtcUrl", publicBase + "/index/api/webrtc?app=" + app + "&stream=" + stream + "&type=play");
            map.put("wsFlvUrl", publicBase.replaceFirst("^http", "ws") + "/" + app + "/" + stream + ".live.flv");
        } else {
            map.put("flvUrl", res.path("flvUrl").asText(""));
            map.put("hlsUrl", res.path("hlsUrl").asText(""));
            map.put("webrtcUrl", res.path("webrtcUrl").asText(""));
            map.put("wsFlvUrl", res.path("wsFlvUrl").asText(""));
        }
        return map;
    }

    public void stopLive(Long id) {
        GatewayCamera cam = requireOwned(id);
        if (properties.isEnabled()) {
            gatewayClient.stopLive(cam.getDeviceId());
        }
    }

    public JsonNode ptz(Long id, Integer channel, String action, Integer speed, Boolean stop) {
        GatewayCamera cam = requireOwned(id);
        if (!properties.isEnabled()) {
            throw new ServiceException("协议网关尚未启用", 503);
        }
        int ch = (channel != null && channel > 0) ? channel : (cam.getChannelNo() != null ? cam.getChannelNo() : 1);
        return gatewayClient.ptzControl(cam.getDeviceId(), ch, action, speed == null ? 40 : speed, Boolean.TRUE.equals(stop));
    }

    public byte[] snapshot(Long id, Integer channel) {
        GatewayCamera cam = requireOwned(id);
        if (!properties.isEnabled()) {
            throw new ServiceException("协议网关尚未启用", 503);
        }
        int ch = (channel != null && channel > 0) ? channel : (cam.getChannelNo() != null ? cam.getChannelNo() : 1);
        return gatewayClient.snapshot(cam.getDeviceId(), ch);
    }

    /**
     * 为平台录像和云端推理提供统一流解析（内部调用，不向前端泄露凭据）。
     */
    public Map<String, Object> resolveStreamForInternal(String protocol, String rowId, String tenantId) {
        Long id = Long.valueOf(rowId);
        GatewayCamera cam = cameraMapper.selectById(id);
        if (cam == null || !Objects.equals(tenantId, cam.getTenantId())
                || (StringUtils.isNotBlank(protocol) && !protocol.equalsIgnoreCase(cam.getProtocol()))) {
            throw new ServiceException("网关摄像头不存在或无权访问", 403);
        }
        if (!properties.isEnabled()) {
            throw new ServiceException("协议网关未启用，无法解析流地址", 503);
        }
        JsonNode live = gatewayClient.openLive(cam.getDeviceId());
        String rtspUrl = StringUtils.trimToEmpty(live.path("rtspUrl").asText(""));
        String flvUrl = StringUtils.trimToEmpty(live.path("flvUrl").asText(""));
        String resolvedUrl = StringUtils.isNotBlank(rtspUrl) ? rtspUrl : flvUrl;
        Map<String, Object> info = new LinkedHashMap<String, Object>();
        info.put("grantId", "gw-" + cam.getProtocol().toLowerCase(Locale.ROOT) + "-" + cam.getId());
        info.put("protocol", cam.getProtocol());
        info.put("deviceRowId", String.valueOf(cam.getId()));
        info.put("deviceId", cam.getDeviceId());
        info.put("name", cam.getDeviceName());
        info.put("streamId", String.valueOf(cam.getChannelNo() == null ? 1 : cam.getChannelNo()));
        info.put("type", StringUtils.isNotBlank(rtspUrl) ? "RTSP" : "FLV");
        info.put("url", resolvedUrl);
        info.put("flvUrl", flvUrl);
        info.put("online", "ONLINE".equalsIgnoreCase(cam.getStatus()));
        info.put("tenantId", cam.getTenantId());
        return info;
    }

    /**
     * 输出与视频广场 `normalizeVideoDevice` 完全兼容的标准化设备目录。
     */
    public Map<String, Object> catalog() {
        List<GatewayCamera> rows = cameraMapper.selectList(new LambdaQueryWrapper<GatewayCamera>()
                .eq(GatewayCamera::getTenantId, currentTenant())
                .orderByDesc(GatewayCamera::getStatus)
                .orderByAsc(GatewayCamera::getDeviceName));
        List<Map<String, Object>> devices = new ArrayList<Map<String, Object>>();
        int online = 0;
        int offline = 0;
        for (GatewayCamera cam : rows) {
            String st = StringUtils.defaultIfBlank(cam.getStatus(), "OFFLINE").toUpperCase(Locale.ROOT);
            if ("ONLINE".equals(st)) {
                online++;
            } else {
                offline++;
            }
            Map<String, Object> source = new LinkedHashMap<String, Object>();
            source.put("protocol", cam.getProtocol());
            source.put("rowId", String.valueOf(cam.getId()));
            source.put("deviceId", cam.getDeviceId());
            source.put("deviceName", cam.getDeviceName());
            source.put("serial", cam.getSerialNo());
            source.put("channel", cam.getChannelNo() == null ? 1 : cam.getChannelNo());
            source.put("state", st);
            source.put("playType", "GW");
            source.put("sourceType", "GATEWAY");

            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("id", "GW:" + cam.getProtocol() + ":" + cam.getId());
            item.put("deviceId", cam.getDeviceId());
            item.put("deviceName", cam.getDeviceName());
            item.put("ipAddress", cam.getIpAddress());
            item.put("status", st);
            item.put("protocols", Arrays.asList(cam.getProtocol()));
            item.put("latitude", cam.getLatitude());
            item.put("longitude", cam.getLongitude());
            item.put("address", cam.getAddress());
            item.put("sources", Arrays.asList(source));
            devices.add(item);
        }
        Map<String, Object> stats = new LinkedHashMap<String, Object>();
        stats.put("total", rows.size());
        stats.put("online", online);
        stats.put("offline", offline);
        stats.put("unknown", 0);

        Map<String, Object> page = new LinkedHashMap<String, Object>();
        page.put("rows", devices);
        page.put("total", devices.size());
        page.put("protocols", Arrays.asList("ISUP", "DAHUA"));
        page.put("stats", stats);
        return page;
    }

    /**
     * 定期从独立协议网关同步在线设备状态，并自动登记新接入的 ISUP / 大华设备。
     */
    @Scheduled(fixedDelayString = "${vlstream.camera-gateway.sync-interval-ms:30000}")
    public void syncOnlineDevices() {
        if (!properties.isEnabled()) {
            return;
        }
        try {
            JsonNode online = gatewayClient.listOnlineDevices();
            if (online == null || !online.isArray()) {
                return;
            }
            Date now = new Date();
            Set<String> seenKeys = new HashSet<String>();
            for (JsonNode dev : online) {
                String adapter = dev.path("adapter").asText("");
                String protocol = adapter.toUpperCase(Locale.ROOT).contains("DAHUA") ? "DAHUA" : "ISUP";
                String deviceId = dev.path("deviceId").asText("");
                if (StringUtils.isBlank(deviceId)) {
                    continue;
                }
                seenKeys.add(protocol + ":" + deviceId);
                List<GatewayCamera> matches = cameraMapper.selectByProtocolAndDeviceIdAllTenants(protocol, deviceId);
                boolean hasAnyRecord = matches != null && !matches.isEmpty();
                if (!hasAnyRecord) {
                    GatewayCamera cam = new GatewayCamera();
                    cam.setId(IdWorker.getId());
                    cam.setTenantId("000000");
                    cam.setProtocol(protocol);
                    cam.setDeviceId(deviceId);
                    cam.setDeviceName(protocol + "-" + deviceId);
                    cam.setSerialNo(StringUtils.trimToNull(dev.path("serial").asText(null)));
                    cam.setIpAddress(StringUtils.trimToNull(dev.path("ip").asText(null)));
                    cam.setPort(dev.hasNonNull("port") ? dev.path("port").asInt() : null);
                    cam.setChannelNo(1);
                    cam.setStatus("ONLINE");
                    cam.setLastHeartbeatAt(now);
                    cam.setCreateTime(now);
                    cam.setUpdateTime(now);
                    cameraMapper.insert(cam);
                } else {
                    for (GatewayCamera existing : matches) {
                        if (Integer.valueOf(1).equals(existing.getIsDeleted())) {
                            continue;
                        }
                        existing.setStatus("ONLINE");
                        existing.setLastHeartbeatAt(now);
                        if (dev.hasNonNull("ip")) {
                            existing.setIpAddress(dev.path("ip").asText());
                        }
                        if (dev.hasNonNull("serial")) {
                            existing.setSerialNo(dev.path("serial").asText());
                        }
                        existing.setUpdateTime(now);
                        cameraMapper.updateById(existing);
                    }
                }
            }
            // 将本次未在线的已登记设备更新为 OFFLINE（覆盖所有租户）
            List<GatewayCamera> allOnline = cameraMapper.selectAllOnlineAllTenants();
            if (allOnline != null) {
                for (GatewayCamera cam : allOnline) {
                    String k = cam.getProtocol() + ":" + cam.getDeviceId();
                    if (!seenKeys.contains(k)) {
                        cam.setStatus("OFFLINE");
                        cam.setUpdateTime(now);
                        cameraMapper.updateById(cam);
                    }
                }
            }
        } catch (Exception ex) {
            log.debug("同步摄像头网关在线设备失败：{}", ex.getMessage());
        }
    }

    public GatewayCamera findByDeviceId(String tenantId, String deviceId) {
        if (StringUtils.isBlank(deviceId)) {
            return null;
        }
        return cameraMapper.selectOne(new LambdaQueryWrapper<GatewayCamera>()
                .eq(GatewayCamera::getTenantId, StringUtils.defaultIfBlank(tenantId, "000000"))
                .eq(GatewayCamera::getDeviceId, deviceId)
                .last("LIMIT 1"));
    }

    private static String normalizeProtocol(String protocol) {
        return StringUtils.upperCase(StringUtils.trimToEmpty(protocol), Locale.ROOT);
    }

    private static void sanitize(GatewayCamera cam) {
        cam.setHasPassword(StringUtils.isNotBlank(cam.getPasswordEnc()));
        cam.setPasswordEnc(null);
        cam.setPassword(null);
    }
}
