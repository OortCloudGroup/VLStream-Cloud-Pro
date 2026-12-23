package com.ruoyi.vlstream.pro.iot.mqtt;

import cn.hutool.json.JSONObject;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import com.ruoyi.vlstream.test.vlstream.service.VlsMqttProtocol;
import com.ruoyi.vlstream.pro.iot.linkage.IotSceneLinkageService;
import com.ruoyi.vlstream.pro.iot.linkage.SceneIngressContext;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Non-intrusive bridge synchronizing legacy VLS-Protocol v2.2 inbound traffic
 * into Pro iot_device, iot_device_shadow, and IotTelemetryStore when registered.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VlsMqttV2CompatBridge {

    @Autowired(required = false)
    private IotSceneLinkageService sceneLinkageService;

    @Autowired(required = false)
    private IotRuleEngineService ruleEngineService;

    @Autowired(required = false)
    private com.ruoyi.vlstream.pro.iot.service.IotCommandService commandService;

    private final IotDeviceMapper deviceMapper;
    private final IotDeviceService deviceService;
    private final IotShadowService shadowService;
    private final IotTelemetryStore telemetryStore;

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
                deviceService.updateOnlineStatus(device.getTenantId(), deviceId, "ONLINE", new Date());
                if (commandService != null) {
                    try { commandService.replayPendingCommands(device.getTenantId(), deviceId); }
                    catch (Exception ex) { log.debug("Pending command replay skipped on v2 state: {}", ex.getMessage()); }
                }
                Map<String, Object> props = new LinkedHashMap<String, Object>();
                if (payload != null) {
                    if (payload.containsKey("cpuUsage")) props.put("cpu_usage", payload.get("cpuUsage"));
                    if (payload.containsKey("memUsage")) props.put("mem_usage", payload.get("memUsage"));
                    if (payload.containsKey("firmwareVersion")) props.put("firmware_version", payload.get("firmwareVersion"));
                    if (payload.containsKey("inferenceFps")) props.put("inference_fps", payload.get("inferenceFps"));
                }
                if (props.isEmpty()) {
                    props.put("stream_online", true);
                }
                shadowService.updateReported(device.getTenantId(), deviceId, props);
                telemetryStore.writeTelemetry(device.getTenantId(), deviceId, device.getProductId(), props, Instant.now());
                if (ruleEngineService != null) ruleEngineService.evaluateTelemetry(device.getTenantId(), device.getProductId(), deviceId, props, 0);
                if (sceneLinkageService != null) sceneLinkageService.evaluateTelemetry(device.getTenantId(), device.getProductId(), deviceId, props, SceneIngressContext.from(v2Envelope));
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
}
