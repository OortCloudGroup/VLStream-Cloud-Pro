package com.ruoyi.vlstream.pro.iot.mqtt;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.linkage.IotSceneLinkageService;
import com.ruoyi.vlstream.pro.iot.linkage.SceneIngressContext;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import com.ruoyi.vlstream.test.vlstream.service.VlsMqttProtocol;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Non-intrusive bidirectional bridge synchronizing VLS-Protocol v2.2 inbound traffic
 * (heartbeat telemetry, Smart rules, OTA progress, AI events, and command ACKs)
 * into Pro iot_device, iot_device_shadow, IotTelemetryStore, and iot_device_command_log.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VlsMqttV2CompatBridge {

    private static final String MODEL_REPORT = "modelReport";
    private static final String CTRL = "ctrl";
    private static final String SNAPSHOT = "snapshot";
    private static final String TIME = "time";
    private static final String CONFIG = "config";
    private static final String MODEL_QUERY = "modelQuery";
    private static final String MODEL_DELETE = "modelDelete";

    @Autowired(required = false)
    private IotSceneLinkageService sceneLinkageService;

    @Autowired(required = false)
    private IotRuleEngineService ruleEngineService;

    @Autowired(required = false)
    private IotCommandService commandService;

    private final IotDeviceMapper deviceMapper;
    private final IotDeviceService deviceService;
    private final IotShadowService shadowService;
    private final IotTelemetryStore telemetryStore;

    public void setCommandService(IotCommandService commandService) {
        this.commandService = commandService;
    }

    public void bridgeInbound(JSONObject v2Envelope, String rawPayload) {
        if (v2Envelope == null) {
            return;
        }
        String deviceId = StringUtils.trimToEmpty(v2Envelope.getStr("deviceId"));
        if (StringUtils.isBlank(deviceId)) {
            return;
        }
        IotDevice device = deviceMapper.selectByDeviceIdUnscoped(deviceId);
        if (device == null) {
            return;
        }

        String previousTenant = TenantContextHolder.getTenantId();
        TenantContextHolder.setTenantId(device.getTenantId());
        try {
            String mainBiz = v2Envelope.getStr("mainBizType");
            String subBiz = v2Envelope.getStr("subBizType");
            JSONObject payload = v2Envelope.getJSONObject("payload");

            if (VlsMqttProtocol.isDeviceBiz(mainBiz) && VlsMqttProtocol.STATE.equals(subBiz)) {
                handleState(device, v2Envelope, payload);
            } else if (VlsMqttProtocol.AI_BIZ.equals(mainBiz) && MODEL_REPORT.equals(subBiz)) {
                handleSmartRulesReport(device, payload);
            } else if (VlsMqttProtocol.isDeviceBiz(mainBiz) && VlsMqttProtocol.FIRMWARE_DEPLOY.equals(subBiz)) {
                handleFirmwareDeploy(device, payload);
            } else if (isCommandReply(mainBiz, subBiz)) {
                handleCommandReply(device, mainBiz, subBiz, payload);
            } else if (VlsMqttProtocol.AI_BIZ.equals(mainBiz)
                    && (VlsMqttProtocol.FACE_EVENT.equals(subBiz) || VlsMqttProtocol.STRUCT_EVENT.equals(subBiz))) {
                String eventId = VlsMqttProtocol.FACE_EVENT.equals(subBiz)
                        ? "face_recognition_event"
                        : "ai_detection_alert";
                Map<String, Object> eventMap = new LinkedHashMap<String, Object>();
                if (payload != null) {
                    for (String key : payload.keySet()) {
                        eventMap.put(key, payload.get(key));
                    }
                }
                telemetryStore.writeEvent(device.getTenantId(), deviceId, device.getProductId(), eventId, eventMap, Instant.now());
                if (ruleEngineService != null) ruleEngineService.evaluateEvent(device.getTenantId(), device.getProductId(), deviceId, eventId, eventMap);
                if (sceneLinkageService != null) sceneLinkageService.evaluateAiEvent(device.getTenantId(), device.getProductId(), deviceId, eventId, eventMap, SceneIngressContext.from(v2Envelope));
            } else if (VlsMqttProtocol.AI_BIZ.equals(mainBiz) && VlsMqttProtocol.MODEL_DEPLOY.equals(subBiz)) {
                acknowledgeIfPresent(device, payload);
                if (payload != null) {
                    Map<String, Object> deployState = new LinkedHashMap<String, Object>();
                    deployState.put("deployed_models", payload.getJSONObject("bizData") != null
                            ? payload.getJSONObject("bizData") : payload);
                    shadowService.updateReported(device.getTenantId(), deviceId, deployState);
                }
            }
        } catch (Exception ex) {
            log.warn("v2.2 -> v3.0 compat bridge skipped error for deviceId={}: {}", deviceId, ex.getMessage());
        } finally {
            if (StringUtils.isBlank(previousTenant)) {
                TenantContextHolder.clear();
            } else {
                TenantContextHolder.setTenantId(previousTenant);
            }
        }
    }

    private void handleState(IotDevice device, JSONObject v2Envelope, JSONObject payload) {
        String tenantId = device.getTenantId();
        String deviceId = device.getDeviceId();
        if (payload != null && Boolean.FALSE.equals(payload.getBool("online"))) {
            deviceService.updateOnlineStatus(tenantId, deviceId, "OFFLINE", new Date());
            Map<String, Object> offlineProps = new LinkedHashMap<String, Object>();
            offlineProps.put("online", false);
            shadowService.updateReported(tenantId, deviceId, offlineProps);
            telemetryStore.writeTelemetry(tenantId, deviceId, device.getProductId(), offlineProps, Instant.now());
            return;
        }

        deviceService.updateOnlineStatus(tenantId, deviceId, "ONLINE", new Date());
        if (commandService != null) {
            try { commandService.replayPendingCommands(tenantId, deviceId); }
            catch (Exception ex) { log.debug("Pending command replay skipped on v2 state: {}", ex.getMessage()); }
        }

        Map<String, Object> props = new LinkedHashMap<String, Object>();
        props.put("online", true);
        if (payload != null) {
            putIfNotBlank(props, "firmware_version", payload.getStr("version"));
            putIfNotBlank(props, "firmware_version", payload.getStr("firmwareVersion"));
            putIfNotBlank(props, "device_serial", payload.getStr("deviceSerial"));
            putIfNotBlank(props, "ip_addr", payload.getStr("ipAddr"));
            putIfNotBlank(props, "mac_addr", payload.getStr("mac"));
            putIfPresent(props, "heartbeat_index", payload.get("heartbeatIndex"));

            // Backward compatibility with legacy flat keys
            putIfPresent(props, "cpu_usage", payload.get("cpuUsage"));
            putIfPresent(props, "mem_usage", payload.get("memUsage"));
            putIfPresent(props, "inference_fps", payload.get("inferenceFps"));

            // VLS-Protocol §3.6 nested telemetry
            JSONObject telemetry = payload.getJSONObject("telemetry");
            if (telemetry != null) {
                putIfPresent(props, "cpu_usage", telemetry.get("cpu"));
                putIfPresent(props, "mem_usage", telemetry.get("mem"));
                putIfPresent(props, "disk_used", telemetry.get("diskUsed"));
                putIfPresent(props, "disk_total_mb", telemetry.get("diskTotalMB"));
                putIfPresent(props, "device_temp", telemetry.get("temp"));
                putIfPresent(props, "net_up_mbps", telemetry.get("netUpMbps"));
                putIfPresent(props, "net_down_mbps", telemetry.get("netDownMbps"));
                putIfPresent(props, "inference_fps", telemetry.get("inferenceFps"));
            }

            // VLS-Protocol §3.6 serviceStatus
            JSONObject serviceStatus = payload.getJSONObject("serviceStatus");
            if (serviceStatus != null) {
                if (serviceStatus.containsKey("rtsp") && serviceStatus.get("rtsp") != null) {
                    props.put("stream_online", Boolean.TRUE.equals(serviceStatus.getBool("rtsp")));
                }
                if (serviceStatus.containsKey("gb28181") && serviceStatus.get("gb28181") != null) {
                    props.put("gb28181_enabled", Boolean.TRUE.equals(serviceStatus.getBool("gb28181")));
                }
                if (serviceStatus.containsKey("aiInfer") && serviceStatus.get("aiInfer") != null) {
                    props.put("ai_enabled", Boolean.TRUE.equals(serviceStatus.getBool("aiInfer")));
                }
            }

            // Safe stream counts only — NEVER store streams[].url (may contain RTSP credentials)
            JSONArray streams = payload.getJSONArray("streams");
            if (streams != null) {
                int availableCount = 0;
                for (int i = 0; i < streams.size(); i++) {
                    JSONObject stream = streams.getJSONObject(i);
                    if (stream != null && !Boolean.FALSE.equals(stream.getBool("available", true))) {
                        availableCount++;
                    }
                }
                props.put("stream_count", availableCount);
                if (!props.containsKey("stream_online")) {
                    props.put("stream_online", availableCount > 0);
                }
            }

            // VLS-Protocol §3.6 WGS84 coordinates (numeric bounds check)
            JSONObject location = payload.getJSONObject("location");
            if (location != null && location.get("longitude") instanceof Number && location.get("latitude") instanceof Number) {
                double lon = ((Number) location.get("longitude")).doubleValue();
                double lat = ((Number) location.get("latitude")).doubleValue();
                if (Double.isFinite(lon) && Double.isFinite(lat) && lon >= -180.0 && lon <= 180.0 && lat >= -90.0 && lat <= 90.0) {
                    props.put("longitude", lon);
                    props.put("latitude", lat);
                }
            }

            if (payload.get("capabilities") instanceof JSONArray) {
                props.put("capabilities", payload.getJSONArray("capabilities"));
            }
            if (payload.get("models") instanceof JSONArray) {
                props.put("deployed_models", payload.getJSONArray("models"));
            }
        }
        if (!props.containsKey("stream_online") && props.size() <= 1) {
            props.put("stream_online", true);
        }
        shadowService.updateReported(tenantId, deviceId, props);
        telemetryStore.writeTelemetry(tenantId, deviceId, device.getProductId(), props, Instant.now());
        if (ruleEngineService != null) ruleEngineService.evaluateTelemetry(tenantId, device.getProductId(), deviceId, props, 0);
        if (sceneLinkageService != null) sceneLinkageService.evaluateTelemetry(tenantId, device.getProductId(), deviceId, props, SceneIngressContext.from(v2Envelope));
    }

    private void handleSmartRulesReport(IotDevice device, JSONObject payload) {
        if (payload == null || !"smartRules".equals(payload.getStr("contentType"))) {
            return;
        }
        String tenantId = device.getTenantId();
        String deviceId = device.getDeviceId();
        JSONArray models = payload.getJSONArray("models");
        int modelCount = models == null ? 0 : models.size();
        int runningCount = 0;
        if (models != null) {
            for (int i = 0; i < models.size(); i++) {
                JSONObject item = models.getJSONObject(i);
                if (item != null && item.getInt("runningCount") != null) {
                    runningCount += Math.max(0, item.getInt("runningCount"));
                }
            }
        }
        String revision = StringUtils.defaultString(payload.getStr("revision"));
        Map<String, Object> props = new LinkedHashMap<String, Object>();
        props.put("smart_rules_running", runningCount);
        if (StringUtils.isNotBlank(revision)) {
            props.put("smart_rules_revision", revision);
        }
        shadowService.updateReported(tenantId, deviceId, props);
        telemetryStore.writeTelemetry(tenantId, deviceId, device.getProductId(), props, Instant.now());
        Map<String, Object> eventMap = new LinkedHashMap<String, Object>();
        eventMap.put("revision", revision);
        if (payload.get("configRevision") != null) eventMap.put("configRevision", payload.get("configRevision"));
        eventMap.put("modelCount", modelCount);
        eventMap.put("runningCount", runningCount);
        telemetryStore.writeEvent(tenantId, deviceId, device.getProductId(), "smart_rules_reported", eventMap, Instant.now());
        if (ruleEngineService != null) {
            ruleEngineService.evaluateTelemetry(tenantId, device.getProductId(), deviceId, props, 0);
            ruleEngineService.evaluateEvent(tenantId, device.getProductId(), deviceId, "smart_rules_reported", eventMap);
        }
    }

    private void handleFirmwareDeploy(IotDevice device, JSONObject payload) {
        if (payload == null) return;
        acknowledgeIfPresent(device, payload);
        String tenantId = device.getTenantId();
        String deviceId = device.getDeviceId();
        JSONObject bizData = payload.getJSONObject("bizData") != null ? payload.getJSONObject("bizData") : payload;
        String status = StringUtils.defaultIfBlank(bizData.getStr("status"), payload.getStr("status"));
        Object progress = bizData.get("progress") != null ? bizData.get("progress") : payload.get("progress");
        String version = StringUtils.defaultIfBlank(bizData.getStr("version"), payload.getStr("version"));
        String message = StringUtils.defaultIfBlank(payload.getStr("msg"), bizData.getStr("msg"));

        Map<String, Object> props = new LinkedHashMap<String, Object>();
        putIfNotBlank(props, "ota_status", status);
        putIfPresent(props, "ota_progress", progress);
        if (!props.isEmpty()) {
            shadowService.updateReported(tenantId, deviceId, props);
            telemetryStore.writeTelemetry(tenantId, deviceId, device.getProductId(), props, Instant.now());
        }
        Map<String, Object> eventMap = new LinkedHashMap<String, Object>();
        putIfNotBlank(eventMap, "status", status);
        putIfPresent(eventMap, "progress", progress);
        putIfNotBlank(eventMap, "version", version);
        putIfNotBlank(eventMap, "message", message);
        if (!eventMap.isEmpty()) {
            telemetryStore.writeEvent(tenantId, deviceId, device.getProductId(), "ota_status_changed", eventMap, Instant.now());
            if (ruleEngineService != null) {
                ruleEngineService.evaluateEvent(tenantId, device.getProductId(), deviceId, "ota_status_changed", eventMap);
            }
        }
    }

    private void handleCommandReply(IotDevice device, String mainBiz, String subBiz, JSONObject payload) {
        if (payload == null || StringUtils.isBlank(payload.getStr("sourceMsgId"))) {
            return;
        }
        boolean ok = acknowledgeIfPresent(device, payload);
        if (ok && VlsMqttProtocol.AI_BIZ.equals(mainBiz) && MODEL_QUERY.equals(subBiz)) {
            JSONObject bizData = payload.getJSONObject("bizData");
            if (bizData != null && bizData.get("models") instanceof JSONArray) {
                Map<String, Object> modelState = new LinkedHashMap<String, Object>();
                modelState.put("deployed_models", bizData.getJSONArray("models"));
                shadowService.updateReported(device.getTenantId(), device.getDeviceId(), modelState);
            }
        }
    }

    private boolean isCommandReply(String mainBiz, String subBiz) {
        if (VlsMqttProtocol.isDeviceBiz(mainBiz)) {
            return CTRL.equals(subBiz) || SNAPSHOT.equals(subBiz) || TIME.equals(subBiz) || CONFIG.equals(subBiz);
        }
        return VlsMqttProtocol.AI_BIZ.equals(mainBiz) && (MODEL_QUERY.equals(subBiz) || MODEL_DELETE.equals(subBiz));
    }

    private boolean acknowledgeIfPresent(IotDevice device, JSONObject payload) {
        if (payload == null || StringUtils.isBlank(payload.getStr("sourceMsgId"))) {
            return false;
        }
        int code = payload.getInt("code", 200);
        int errCode = payload.getInt("errCode", 0);
        boolean ok = code >= 200 && code < 300 && errCode == 0;
        if (commandService != null) {
            commandService.acknowledgeCommand(
                    device.getTenantId(),
                    device.getDeviceId(),
                    payload.getStr("sourceMsgId"),
                    ok,
                    payload.toString(),
                    ok ? null : StringUtils.defaultIfBlank(payload.getStr("msg"), payload.getStr("errDetail")));
        }
        return ok;
    }

    private static void putIfPresent(Map<String, Object> target, String key, Object value) {
        if (value != null) target.put(key, value);
    }

    private static void putIfNotBlank(Map<String, Object> target, String key, String value) {
        if (StringUtils.isNotBlank(value)) target.put(key, value.trim());
    }
}
