package com.ruoyi.vlstream.pro.iot.mqtt;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.codec.IotPayloadCodecDecoder;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceFileService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Handles VLS-Protocol v3.0 uplink MQTT envelopes across 7 standard IoT actions.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VlsMqttV3Dispatcher {

    private final IotDeviceMapper deviceMapper;
    private final IotDeviceService deviceService;
    private final IotProductService productService;
    private final IotTslValidator tslValidator;
    private final IotShadowService shadowService;
    private final IotTelemetryStore telemetryStore;
    private final IotCommandService commandService;
    private final IotRuleEngineService ruleEngineService;

    @Autowired(required = false)
    private IotPayloadCodecDecoder payloadCodecDecoder;

    @Autowired(required = false)
    private IotDeviceFileService deviceFileService;

    void setDeviceFileService(IotDeviceFileService deviceFileService) {
        this.deviceFileService = deviceFileService;
    }

    public JSONObject dispatch(String topic, String rawPayload) {
        if (!VlsMqttV3Protocol.isUpTopic(topic) || StringUtils.isBlank(rawPayload)) {
            return null;
        }
        JSONObject envelope;
        try {
            envelope = JSONUtil.parseObj(rawPayload);
        } catch (Exception ex) {
            log.warn("Invalid JSON on MQTT v3.0 topic={}", topic);
            return null;
        }
        if (!VlsMqttV3Protocol.VERSION.equals(envelope.getStr("protocolVersion"))) {
            return null;
        }
        String deviceId = StringUtils.trimToEmpty(envelope.getStr("deviceId"));
        if (StringUtils.isBlank(deviceId)) {
            return null;
        }
        try {
            if (!StringUtils.equals(topic, VlsMqttV3Protocol.deviceUpTopic(deviceId))) {
                log.warn("MQTT v3.0 topic/deviceId spoofing rejected: topic={}, deviceId={}", topic, deviceId);
                return null;
            }
        } catch (IllegalArgumentException ex) {
            return null;
        }

        IotDevice device = deviceMapper.selectByDeviceIdUnscoped(deviceId);
        if (device == null) {
            log.warn("MQTT v3.0 message ignored for unregistered deviceId={}", deviceId);
            return errorReply(envelope, deviceId, 404, "设备未在统一物模型平台注册");
        }
        if (StringUtils.isNotBlank(envelope.getStr("tenantId"))
                && !StringUtils.equals(device.getTenantId(), envelope.getStr("tenantId"))) {
            log.warn("MQTT v3.0 tenantId mismatch rejected: deviceId={}", deviceId);
            return errorReply(envelope, deviceId, 403, "租户身份校验失败");
        }
        if (StringUtils.isNotBlank(device.getTenantBindingProof())) {
            String proof = envelope.getStr("tenantBindingProof");
            if (!VlsMqttV3Protocol.constantTimeEquals(device.getTenantBindingProof(), proof)) {
                log.warn("MQTT v3.0 tenantBindingProof verification failed: deviceId={}", deviceId);
                return errorReply(envelope, deviceId, 403, "设备归属签名校验失败");
            }
        }

        String previousTenant = TenantContextHolder.getTenantId();
        TenantContextHolder.setTenantId(device.getTenantId());
        try {
            String action = StringUtils.trimToEmpty(envelope.getStr("action"));
            return routeDeviceAction(device, envelope, action, envelope.getJSONObject("data"));
        } catch (Exception ex) {
            log.warn("MQTT v3.0 dispatch error: deviceId={}, action={}, err={}",
                    deviceId, envelope.getStr("action"), ex.getMessage());
            return errorReply(envelope, deviceId, 400, ex.getMessage());
        } finally {
            if (StringUtils.isBlank(previousTenant)) {
                TenantContextHolder.clear();
            } else {
                TenantContextHolder.setTenantId(previousTenant);
            }
        }
    }

    private JSONObject routeDeviceAction(IotDevice device, JSONObject envelope, String action, JSONObject data) {
        String tenantId = device.getTenantId();
        String deviceId = device.getDeviceId();
        Date now = new Date();
        deviceService.updateOnlineStatus(tenantId, deviceId, "ONLINE", now);
        try {
            commandService.replayPendingCommands(tenantId, deviceId);
        } catch (Exception ex) {
            log.warn("Failed to replay pending commands for deviceId={}: {}", deviceId, ex.getMessage());
        }

        if (VlsMqttV3Protocol.ACTION_PROPERTY_REPORT.equals(action)) {
            Map<String, Object> props = decodePropertyReport(tenantId, device.getProductId(), data);
            String tslJson = productService.resolveEffectiveTslJson(device.getProductId(), tenantId);
            tslValidator.validateReportedProperties(tslJson, props);
            Map<String, Object> shadow = shadowService.updateReported(tenantId, deviceId, props);
            telemetryStore.writeTelemetry(tenantId, deviceId, device.getProductId(), props, Instant.now());
            ruleEngineService.evaluateTelemetry(tenantId, device.getProductId(), deviceId, props, 0);
            JSONObject replyData = new JSONObject();
            replyData.set("reportedVersion", shadow.get("reportedVersion"));
            return ackReply(envelope, deviceId, action, replyData);
        }

        if ("raw.report".equals(action)) {
            if (payloadCodecDecoder == null) {
                return errorReply(envelope, deviceId, 400, "当前环境未启用 Lua 编解码器服务");
            }
            if (data == null || StringUtils.isBlank(data.getStr("payload"))) {
                return errorReply(envelope, deviceId, 400, "raw.report 缺少 payload 字段");
            }
            String fmt = StringUtils.defaultIfBlank(data.getStr("payloadFormat"), "HEX").trim();
            String rawPayload = data.getStr("payload");
            boolean isHex = "HEX".equalsIgnoreCase(fmt);
            byte[] rawBytes = isHex ? payloadCodecDecoder.parseHexPayload(rawPayload) : rawPayload.getBytes(StandardCharsets.UTF_8);
            String rawText = isHex ? null : rawPayload;
            Optional<Map<String, Object>> decoded = payloadCodecDecoder.decodeWithActiveCodec(tenantId, device.getProductId(), rawBytes, rawText);
            if (!decoded.isPresent()) {
                return errorReply(envelope, deviceId, 400, "当前设备模型未启用可用的上行 Lua 解释器");
            }
            Map<String, Object> props = decoded.get();
            String tslJson = productService.resolveEffectiveTslJson(device.getProductId(), tenantId);
            tslValidator.validateReportedProperties(tslJson, props);
            Map<String, Object> shadow = shadowService.updateReported(tenantId, deviceId, props);
            telemetryStore.writeTelemetry(tenantId, deviceId, device.getProductId(), props, Instant.now());
            ruleEngineService.evaluateTelemetry(tenantId, device.getProductId(), deviceId, props, 0);
            JSONObject replyData = new JSONObject();
            replyData.set("reportedVersion", shadow.get("reportedVersion"));
            replyData.set("decodedCount", props.size());
            return ackReply(envelope, deviceId, action, replyData);
        }

        if (VlsMqttV3Protocol.ACTION_PROPERTY_SET.equals(action)) {
            String sourceMsgId = envelope.getStr("sourceMsgId");
            boolean ok = data == null || data.getBool("success", true);
            commandService.acknowledgeCommand(tenantId, deviceId, sourceMsgId, ok,
                    data == null ? "{}" : data.toString(), ok ? null : data.getStr("error"));
            if (ok && data != null && data.getJSONObject("reported") != null) {
                shadowService.updateReported(tenantId, deviceId, toMap(data.getJSONObject("reported")));
            }
            return null;
        }

        if (VlsMqttV3Protocol.ACTION_EVENT_POST.equals(action)) {
            if (data == null || StringUtils.isBlank(data.getStr("identifier"))) {
                return errorReply(envelope, deviceId, 400, "事件上报缺少 identifier");
            }
            String identifier = data.getStr("identifier").trim();
            JSONObject params = data.getJSONObject("params") != null ? data.getJSONObject("params") : new JSONObject();
            String tslJson = productService.resolveEffectiveTslJson(device.getProductId(), tenantId);
            tslValidator.validateEventPayload(tslJson, identifier, toMap(params));
            java.util.List<String> storedFileIds = new java.util.ArrayList<String>();
            if (deviceFileService != null) {
                JSONArray attachments = data.getJSONArray("attachments");
                if (attachments != null) {
                    for (int i = 0; i < attachments.size(); i++) {
                        JSONObject att = attachments.getJSONObject(i);
                        if (att != null && StringUtils.isNotBlank(att.getStr("base64"))) {
                            Map<String, Object> stored = deviceFileService.ingestMqttAttachmentScoped(
                                    tenantId, device.getProductId(), deviceId, identifier,
                                    att.getStr("fileName"), att.getStr("contentType"),
                                    att.getStr("base64"), att.getStr("sha256"));
                            if (stored.get("id") != null) storedFileIds.add(String.valueOf(stored.get("id")));
                        }
                    }
                }
                if (StringUtils.isNotBlank(data.getStr("imageBase64"))) {
                    Map<String, Object> stored = deviceFileService.ingestMqttAttachmentScoped(
                            tenantId, device.getProductId(), deviceId, identifier,
                            StringUtils.defaultIfBlank(data.getStr("fileName"), identifier + ".png"),
                            data.getStr("contentType"), data.getStr("imageBase64"), data.getStr("sha256"));
                    if (stored.get("id") != null) storedFileIds.add(String.valueOf(stored.get("id")));
                }
            }
            telemetryStore.writeEvent(tenantId, deviceId, device.getProductId(), identifier, toMap(params), Instant.now());
            JSONObject eventMarker = new JSONObject();
            eventMarker.set("lastEvent", identifier);
            eventMarker.set("lastEventParams", params);
            shadowService.updateReported(tenantId, deviceId, toMap(eventMarker));
            ruleEngineService.evaluateEvent(tenantId, device.getProductId(), deviceId, identifier, toMap(params));
            JSONObject replyData = new JSONObject().set("identifier", identifier);
            if (!storedFileIds.isEmpty()) {
                replyData.set("storedFileIds", storedFileIds);
            }
            return ackReply(envelope, deviceId, action, replyData);
        }

        if ("file.report".equals(action)) {
            if (deviceFileService == null) {
                return errorReply(envelope, deviceId, 503, "文件回传服务未启用");
            }
            if (data == null || StringUtils.isBlank(data.getStr("base64"))) {
                return errorReply(envelope, deviceId, 400, "file.report 缺少 base64 字段");
            }
            try {
                Map<String, Object> stored = deviceFileService.ingestMqttAttachmentScoped(
                        tenantId, device.getProductId(), deviceId,
                        StringUtils.defaultIfBlank(data.getStr("eventIdentifier"), "file.report"),
                        data.getStr("fileName"), data.getStr("contentType"),
                        data.getStr("base64"), data.getStr("sha256"));
                JSONObject replyData = new JSONObject();
                replyData.set("fileId", stored.get("id"));
                replyData.set("sha256", stored.get("sha256"));
                replyData.set("sizeBytes", stored.get("sizeBytes"));
                replyData.set("status", stored.get("status"));
                return ackReply(envelope, deviceId, action, replyData);
            } catch (Exception ex) {
                return errorReply(envelope, deviceId, 400, ex.getMessage());
            }
        }

        if (VlsMqttV3Protocol.ACTION_SERVICE_INVOKE.equals(action)) {
            String sourceMsgId = envelope.getStr("sourceMsgId");
            boolean ok = data == null || data.getBool("success", true);
            commandService.acknowledgeCommand(tenantId, deviceId, sourceMsgId, ok,
                    data == null ? "{}" : data.toString(), ok ? null : data.getStr("error"));
            return null;
        }

        if (VlsMqttV3Protocol.ACTION_SHADOW_SYNC.equals(action)) {
            Map<String, Object> shadow = shadowService.getShadow(tenantId, deviceId);
            JSONObject replyData = new JSONObject();
            replyData.set("desired", shadow.get("desired"));
            replyData.set("delta", shadow.get("delta"));
            replyData.set("desiredVersion", shadow.get("desiredVersion"));
            replyData.set("reportedVersion", shadow.get("reportedVersion"));
            return ackReply(envelope, deviceId, action, replyData);
        }

        if (VlsMqttV3Protocol.ACTION_GATEWAY_SUBDEV_STATUS.equals(action)) {
            if ("SUB_DEVICE".equalsIgnoreCase(device.getNodeType())) {
                return errorReply(envelope, deviceId, 403, "子设备不能代理上报下级子设备状态");
            }
            if (data == null) {
                return errorReply(envelope, deviceId, 400, "缺少子设备状态列表");
            }
            String gatewayStatus = data.getStr("gatewayStatus");
            if ("OFFLINE".equalsIgnoreCase(gatewayStatus)) {
                deviceService.updateOnlineStatus(tenantId, deviceId, "OFFLINE", now);
                return ackReply(envelope, deviceId, action, new JSONObject().set("cascadedOffline", true));
            }
            JSONArray subDevs = data.getJSONArray("subDevices");
            int updated = 0;
            if (subDevs != null) {
                for (int i = 0; i < subDevs.size(); i++) {
                    JSONObject item = subDevs.getJSONObject(i);
                    if (item == null || StringUtils.isBlank(item.getStr("subDeviceId"))) {
                        continue;
                    }
                    String subId = item.getStr("subDeviceId").trim();
                    IotDevice sub = requireOwnedGatewayChild(device, subId);
                    String status = StringUtils.defaultIfBlank(item.getStr("onlineStatus"), "ONLINE");
                    deviceService.updateOnlineStatus(tenantId, sub.getDeviceId(), status, now);
                    updated++;
                }
            }
            return ackReply(envelope, deviceId, action, new JSONObject().set("updatedCount", updated));
        }

        if (VlsMqttV3Protocol.ACTION_GATEWAY_SUBDEV_PROXY.equals(action)) {
            if ("SUB_DEVICE".equalsIgnoreCase(device.getNodeType())) {
                return errorReply(envelope, deviceId, 403, "子设备不能代理其他子设备消息");
            }
            if (data == null || StringUtils.isBlank(data.getStr("subDeviceId")) || StringUtils.isBlank(data.getStr("action"))) {
                return errorReply(envelope, deviceId, 400, "网关代理消息缺少 subDeviceId 或 action");
            }
            String subDeviceId = data.getStr("subDeviceId").trim();
            IotDevice subDevice = requireOwnedGatewayChild(device, subDeviceId);
            String innerAction = data.getStr("action").trim();
            if (VlsMqttV3Protocol.ACTION_GATEWAY_SUBDEV_PROXY.equals(innerAction)
                    || VlsMqttV3Protocol.ACTION_GATEWAY_SUBDEV_STATUS.equals(innerAction)) {
                return errorReply(envelope, deviceId, 400, "不允许嵌套网关代理指令");
            }
            JSONObject innerReply = routeDeviceAction(subDevice, envelope, innerAction, data.getJSONObject("payload"));
            if (innerReply == null) {
                return null;
            }
            JSONObject proxyReplyData = new JSONObject();
            proxyReplyData.set("subDeviceId", subDeviceId);
            proxyReplyData.set("action", innerAction);
            proxyReplyData.set("payload", innerReply.getJSONObject("data"));
            return ackReply(envelope, deviceId, VlsMqttV3Protocol.ACTION_GATEWAY_SUBDEV_PROXY, proxyReplyData);
        }

        return errorReply(envelope, deviceId, 400, "不支持的协议 action: " + action);
    }

    private Map<String, Object> decodePropertyReport(String tenantId, String productId, JSONObject data) {
        if (payloadCodecDecoder != null && data != null) {
            byte[] rawBytes;
            String rawText;
            if (StringUtils.isNotBlank(data.getStr("rawHex"))) {
                rawBytes = payloadCodecDecoder.parseHexPayload(data.getStr("rawHex"));
                rawText = null;
            } else if (StringUtils.isNotBlank(data.getStr("rawPayload"))) {
                rawText = data.getStr("rawPayload");
                rawBytes = rawText.getBytes(StandardCharsets.UTF_8);
            } else {
                rawText = data.toString();
                rawBytes = rawText.getBytes(StandardCharsets.UTF_8);
            }
            Optional<Map<String, Object>> decoded = payloadCodecDecoder.decodeWithActiveCodec(tenantId, productId, rawBytes, rawText);
            if (decoded.isPresent()) {
                return decoded.get();
            }
        }
        return toMap(data);
    }

    private IotDevice requireOwnedGatewayChild(IotDevice gateway, String subDeviceId) {
        IotDevice sub = deviceMapper.selectByDeviceIdUnscoped(subDeviceId);
        if (sub == null || !StringUtils.equals(gateway.getTenantId(), sub.getTenantId())) {
            throw new IllegalArgumentException("子设备不属于当前主设备或跨租户越权: " + subDeviceId);
        }
        if (isAncestorGateway(gateway.getTenantId(), gateway.getDeviceId(), sub, 3)) {
            return sub;
        }
        throw new IllegalArgumentException("子设备不属于当前主设备或跨租户越权: " + subDeviceId);
    }

    private boolean isAncestorGateway(String tenantId, String gatewayDeviceId, IotDevice candidate, int maxDepth) {
        String parentId = StringUtils.trimToEmpty(candidate.getParentGatewayDeviceId());
        java.util.Set<String> visited = new java.util.HashSet<String>();
        visited.add(candidate.getDeviceId());
        for (int depth = 0; depth < maxDepth && !parentId.isEmpty(); depth++) {
            if (StringUtils.equals(gatewayDeviceId, parentId)) {
                return true;
            }
            if (!visited.add(parentId)) {
                break;
            }
            IotDevice parent = deviceMapper.selectByDeviceIdUnscoped(parentId);
            if (parent == null || !StringUtils.equals(tenantId, parent.getTenantId())) {
                break;
            }
            parentId = StringUtils.trimToEmpty(parent.getParentGatewayDeviceId());
        }
        return false;
    }

    private static Map<String, Object> toMap(JSONObject obj) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        if (obj != null) {
            for (String key : obj.keySet()) {
                map.put(key, obj.get(key));
            }
        }
        return map;
    }

    private static JSONObject ackReply(JSONObject req, String deviceId, String action, JSONObject data) {
        JSONObject reply = new JSONObject();
        reply.set("protocolVersion", VlsMqttV3Protocol.VERSION);
        reply.set("messageId", UUID.randomUUID().toString());
        reply.set("sourceMsgId", req.getStr("messageId"));
        reply.set("deviceId", deviceId);
        reply.set("action", action + ".ack");
        reply.set("code", 200);
        reply.set("msg", "ok");
        reply.set("sentAt", Instant.now().toString());
        reply.set("data", data == null ? new JSONObject() : data);
        return reply;
    }

    private static JSONObject errorReply(JSONObject req, String deviceId, int code, String message) {
        JSONObject reply = new JSONObject();
        reply.set("protocolVersion", VlsMqttV3Protocol.VERSION);
        reply.set("messageId", UUID.randomUUID().toString());
        reply.set("sourceMsgId", req == null ? null : req.getStr("messageId"));
        reply.set("deviceId", deviceId);
        reply.set("action", "error");
        reply.set("code", code);
        reply.set("msg", message);
        reply.set("sentAt", Instant.now().toString());
        return reply;
    }
}
