package com.ruoyi.vlstream.pro.iot.service;

import com.ruoyi.vlstream.pro.iot.observation.ObservationBindings;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.codec.IotPayloadCodecDecoder;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.gateway.IotModbusCommandService;
import com.ruoyi.vlstream.pro.iot.gateway.IotProtocolGatewayService;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceCommandLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotGatewayEndpointMapper;
import com.ruoyi.vlstream.pro.iot.mqtt.VlsMqttV3Protocol;
import com.ruoyi.vlstream.test.vlstream.service.VlsMqttBusService;
import com.ruoyi.vlstream.test.vlstream.service.VlsMqttProtocol;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Dispatches idempotent property.set and service.invoke commands using protocol-aware routing:
 * - MQTT v3/v2: real MQTT publish when online, honest PENDING staging when offline.
 * - Modbus TCP/RTU: bridges explicit operator property writes to IotProtocolGatewayService / IotModbusCommandService.
 * - Read-only / non-downlink protocols: explicitly rejects with HTTP 400.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IotCommandService {
    @org.springframework.beans.factory.annotation.Autowired
    private ObservationBindings observations;


    private static final DateTimeFormatter V2_TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.of("Asia/Shanghai"));
    private static final Set<String> MODBUS_PROTOCOLS = new HashSet<String>(
            Arrays.asList("MODBUS", "MODBUS_TCP", "MODBUS_RTU"));
    private static final Set<String> MQTT_PROTOCOLS = new HashSet<String>(
            Arrays.asList("VLS_MQTT_V3", "VLS_MQTT_V2", "MQTT", ""));

    private final IotDeviceCommandLogMapper commandLogMapper;
    private final IotDeviceService deviceService;
    private final IotProductService productService;
    private final IotTslValidator tslValidator;
    private final IotShadowService shadowService;

    @Lazy
    @Autowired(required = false)
    private VlsMqttBusService mqttBusService;

    @Lazy
    @Autowired(required = false)
    private IotProtocolGatewayService protocolGatewayService;

    @Lazy
    @Autowired(required = false)
    private IotGatewayEndpointMapper gatewayEndpointMapper;

    @Autowired(required = false)
    private IotPayloadCodecDecoder payloadCodecDecoder;

    @Value("${vlstream.iot.command.sync-timeout-ms:4000}")
    private long syncTimeoutMs = 4000L;

    private final ConcurrentHashMap<String, CompletableFuture<IotDeviceCommandLog>> pendingSyncReplies =
            new ConcurrentHashMap<String, CompletableFuture<IotDeviceCommandLog>>();

    void setSyncTimeoutMs(long syncTimeoutMs) {
        this.syncTimeoutMs = Math.max(50L, syncTimeoutMs);
    }

    void setPayloadCodecDecoder(IotPayloadCodecDecoder payloadCodecDecoder) {
        this.payloadCodecDecoder = payloadCodecDecoder;
    }

    void setProtocolGatewayService(IotProtocolGatewayService protocolGatewayService) {
        this.protocolGatewayService = protocolGatewayService;
    }

    void setGatewayEndpointMapper(IotGatewayEndpointMapper gatewayEndpointMapper) {
        this.gatewayEndpointMapper = gatewayEndpointMapper;
    }

    void setMqttBusService(VlsMqttBusService mqttBusService) {
        this.mqttBusService = mqttBusService;
    }

    @Transactional(rollbackFor = Exception.class)
    public IotDeviceCommandLog setDesiredProperties(String deviceId, Map<String, Object> props, String clientMessageId) {
        String tenantId = ProAuthContext.requireTenantId();
        return setDesiredPropertiesInternal(tenantId, deviceId, props, clientMessageId, true);
    }

    @Transactional(rollbackFor = Exception.class)
    public IotDeviceCommandLog setDesiredPropertiesScoped(String tenantId, String deviceId,
                                                          Map<String, Object> props, String clientMessageId) {
        return setDesiredPropertiesInternal(tenantId, deviceId, props, clientMessageId, false);
    }

    private IotDeviceCommandLog setDesiredPropertiesInternal(String tenantId, String deviceId,
                                                             Map<String, Object> props, String clientMessageId,
                                                             boolean operatorInitiated) {
        IotDevice device = deviceService.requireOwnedDevice(deviceId, tenantId);
        if (observations != null) observations.requireMedia(deviceId, device.getParentGatewayDeviceId());
        String protocol = resolveProtocolType(device.getProductId(), tenantId);
        if (MODBUS_PROTOCOLS.contains(protocol)) {
            if (!operatorInitiated) {
                throw new ServiceException("安全策略禁止自动规则或外部接口直接写入 Modbus 寄存器，请在设备详情页由运维人员手动确认", 400);
            }
            return dispatchModbusWrites(tenantId, device, props, clientMessageId);
        }
        if (!MQTT_PROTOCOLS.contains(protocol)) {
            throw new ServiceException("当前接入协议 (" + protocol + ") 不支持平台主动下行控制", 400);
        }

        String msgId = StringUtils.isBlank(clientMessageId) ? UUID.randomUUID().toString() : clientMessageId.trim();
        IotDeviceCommandLog existing = findByMessageId(tenantId, deviceId, msgId);
        if (existing != null) {
            return existing;
        }

        shadowService.updateDesired(tenantId, deviceId, props);

        IotDeviceCommandLog cmd = new IotDeviceCommandLog();
        cmd.setId(UUID.randomUUID().toString());
        cmd.setTenantId(tenantId);
        cmd.setDeviceId(deviceId);
        cmd.setMessageId(msgId);
        cmd.setCommandType("PROPERTY_SET");
        cmd.setIdentifier(StringUtils.join(props.keySet(), ","));
        JSONObject effectivePayload = new JSONObject(props);
        if (payloadCodecDecoder != null) {
            java.util.Map<String, Object> encodeInput = new java.util.LinkedHashMap<String, Object>();
            encodeInput.put("action", "property.set");
            encodeInput.put("deviceId", deviceId);
            encodeInput.put("messageId", msgId);
            encodeInput.putAll(props);
            java.util.Optional<java.util.Map<String, Object>> encoded =
                    payloadCodecDecoder.encodeWithActiveCodec(tenantId, device.getProductId(), encodeInput);
            if (encoded.isPresent()) {
                effectivePayload.putAll(encoded.get());
            }
        }
        cmd.setRequestPayloadJson(effectivePayload.toString());
        cmd.setCreatedAt(new Date());

        if (!"ONLINE".equalsIgnoreCase(device.getOnlineStatus())) {
            cmd.setStatus("PENDING");
            cmd.setErrorMessage("设备当前离线，期望值已暂存待上线同步");
        } else if (dispatchV3Envelope(device, "property.set", msgId, effectivePayload)) {
            cmd.setStatus("DISPATCHED");
        } else {
            cmd.setStatus("PENDING");
            cmd.setErrorMessage("MQTT 总线暂不可用，指令已暂存待重试");
        }
        commandLogMapper.insert(cmd);
        return cmd;
    }

    private IotDeviceCommandLog dispatchModbusWrites(String tenantId, IotDevice device,
                                                     Map<String, Object> props, String clientMessageId) {
        if (props == null || props.isEmpty()) {
            throw new ServiceException("下发属性不能为空", 400);
        }
        if (protocolGatewayService == null || gatewayEndpointMapper == null) {
            throw new ServiceException("Modbus 网关服务不可用", 503);
        }
        IotGatewayEndpoint endpoint = gatewayEndpointMapper.selectOne(new LambdaQueryWrapper<IotGatewayEndpoint>()
                .eq(IotGatewayEndpoint::getTenantId, tenantId)
                .eq(IotGatewayEndpoint::getProductId, device.getProductId())
                .eq(IotGatewayEndpoint::getDeviceId, device.getDeviceId())
                .eq(IotGatewayEndpoint::getStatus, "RUNNING")
                .in(IotGatewayEndpoint::getProtocolType, MODBUS_PROTOCOLS)
                .orderByDesc(IotGatewayEndpoint::getUpdateTime)
                .last("LIMIT 1"));
        if (endpoint == null) {
            throw new ServiceException("该 Modbus 设备未关联运行中的采集网关，请先在设备模型中启动 Modbus 网关", 400);
        }
        String baseMsgId = StringUtils.isBlank(clientMessageId)
                ? "mb_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20)
                : clientMessageId.trim().replaceAll("[^A-Za-z0-9_-]", "_");
        if (baseMsgId.length() > 54) {
            baseMsgId = baseMsgId.substring(0, 54);
        }
        IotDeviceCommandLog last = null;
        int idx = 0;
        for (Map.Entry<String, Object> entry : props.entrySet()) {
            IotModbusCommandService.WriteRequest req = new IotModbusCommandService.WriteRequest();
            req.setIdentifier(entry.getKey());
            req.setValue(entry.getValue());
            req.setRevision(endpoint.getRevision());
            req.setConfirmed(true);
            req.setMessageId(props.size() == 1 ? baseMsgId : baseMsgId + "_" + (idx++));
            last = protocolGatewayService.write(endpoint.getId(), req);
        }
        return last;
    }

    public IotDeviceCommandLog invokeService(String deviceId, String serviceIdentifier,
                                             Map<String, Object> params, String clientMessageId) {
        String tenantId = ProAuthContext.requireTenantId();
        return invokeServiceScoped(tenantId, deviceId, serviceIdentifier, params, clientMessageId);
    }

    public IotDeviceCommandLog invokeServiceScoped(String tenantId, String deviceId, String serviceIdentifier,
                                                   Map<String, Object> params, String clientMessageId) {
        if (StringUtils.isBlank(serviceIdentifier)) {
            throw new ServiceException("服务标识不能为空", 400);
        }
        IotDevice device = deviceService.requireOwnedDevice(deviceId, tenantId);
        if (observations != null && !safeService(serviceIdentifier)) {
            observations.requireMedia(device.getDeviceId(), device.getParentGatewayDeviceId());
        }
        IotProduct product = resolveOwnedProductQuietly(device.getProductId(), tenantId);
        String protocol = product == null ? "" : StringUtils.upperCase(StringUtils.trimToEmpty(product.getProtocolType()), Locale.ROOT);
        if (MODBUS_PROTOCOLS.contains(protocol)) {
            throw new ServiceException("Modbus 协议设备仅支持已授权可写寄存器的属性下发，不支持服务调用", 400);
        }
        if (!MQTT_PROTOCOLS.contains(protocol)) {
            throw new ServiceException("当前接入协议 (" + protocol + ") 不支持平台主动下行控制", 400);
        }

        String tslJson = productService.resolveEffectiveTslJson(device.getProductId(), tenantId);
        Map<String, JSONObject> services = tslValidator.indexServices(tslJson);
        String cleanServiceId = serviceIdentifier.trim();
        JSONObject serviceDef = services.get(cleanServiceId);
        if (serviceDef == null) {
            throw new ServiceException("产品物模型中未定义服务: " + serviceIdentifier, 400);
        }
        tslValidator.validateServiceParams(tslJson, cleanServiceId, params);

        String msgId = StringUtils.isBlank(clientMessageId) ? UUID.randomUUID().toString() : clientMessageId.trim();
        IotDeviceCommandLog existing = findByMessageId(tenantId, deviceId, msgId);
        if (existing != null) {
            return existing;
        }

        V2CameraCommand v2Cmd = resolveV2CameraCommand(product, device, cleanServiceId, params);
        JSONObject payload = new JSONObject();
        payload.set("serviceIdentifier", cleanServiceId);
        payload.set("params", params == null ? new JSONObject() : new JSONObject(params));
        if (v2Cmd == null && payloadCodecDecoder != null) {
            java.util.Map<String, Object> encodeInput = new java.util.LinkedHashMap<String, Object>();
            encodeInput.put("action", "service.invoke");
            encodeInput.put("deviceId", deviceId);
            encodeInput.put("messageId", msgId);
            encodeInput.put("serviceIdentifier", cleanServiceId);
            encodeInput.put("params", params == null ? new JSONObject() : new JSONObject(params));
            java.util.Optional<java.util.Map<String, Object>> encoded =
                    payloadCodecDecoder.encodeWithActiveCodec(tenantId, device.getProductId(), encodeInput);
            if (encoded.isPresent()) {
                payload.putAll(encoded.get());
            }
        }

        boolean isSyncCall = "sync".equalsIgnoreCase(StringUtils.defaultIfBlank(serviceDef.getStr("callType"), "async"));
        String waitKey = tenantId + ":" + deviceId + ":" + msgId;
        CompletableFuture<IotDeviceCommandLog> syncFuture = null;

        IotDeviceCommandLog cmd = new IotDeviceCommandLog();
        cmd.setId(UUID.randomUUID().toString());
        cmd.setTenantId(tenantId);
        cmd.setDeviceId(deviceId);
        cmd.setMessageId(msgId);
        cmd.setCommandType("SERVICE_INVOKE");
        cmd.setIdentifier(cleanServiceId);
        cmd.setRequestPayloadJson(payload.toString());
        cmd.setCreatedAt(new Date());

        if (!"ONLINE".equalsIgnoreCase(device.getOnlineStatus())) {
            cmd.setStatus("PENDING");
            cmd.setErrorMessage("设备当前离线，服务指令已暂存待上线同步");
            commandLogMapper.insert(cmd);
            return cmd;
        }
        if (isSyncCall) {
            syncFuture = new CompletableFuture<IotDeviceCommandLog>();
            pendingSyncReplies.put(waitKey, syncFuture);
        }
        boolean dispatched = v2Cmd != null
                ? dispatchV2BusEnvelope(device, msgId, v2Cmd.mainBizType, v2Cmd.subBizType, v2Cmd.payload)
                : dispatchV3Envelope(device, "service.invoke", msgId, payload);
        if (dispatched) {
            cmd.setStatus("DISPATCHED");
            commandLogMapper.insert(cmd);
            if (isSyncCall && syncFuture != null) {
                try {
                    return syncFuture.get(syncTimeoutMs, TimeUnit.MILLISECONDS);
                } catch (TimeoutException te) {
                    cmd.setErrorMessage("等待设备同步回执超时，指令已下发");
                    commandLogMapper.updateById(cmd);
                    return cmd;
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return cmd;
                } catch (Exception ignored) {
                    return cmd;
                } finally {
                    pendingSyncReplies.remove(waitKey);
                }
            }
            return cmd;
        }
        if (syncFuture != null) {
            pendingSyncReplies.remove(waitKey);
        }
        cmd.setStatus("PENDING");
        cmd.setErrorMessage("MQTT 总线暂不可用，服务指令已暂存待重试");
        commandLogMapper.insert(cmd);
        return cmd;
    }

    public int replayPendingCommands(String tenantId, String deviceId) {
        if (StringUtils.isAnyBlank(tenantId, deviceId) || mqttBusService == null) {
            return 0;
        }
        List<IotDeviceCommandLog> pending = commandLogMapper.selectList(new LambdaQueryWrapper<IotDeviceCommandLog>()
                .eq(IotDeviceCommandLog::getTenantId, tenantId)
                .eq(IotDeviceCommandLog::getDeviceId, deviceId)
                .eq(IotDeviceCommandLog::getStatus, "PENDING")
                .in(IotDeviceCommandLog::getCommandType, Arrays.asList("PROPERTY_SET", "SERVICE_INVOKE"))
                .orderByAsc(IotDeviceCommandLog::getCreatedAt)
                .last("LIMIT 20"));
        if (pending == null || pending.isEmpty()) {
            return 0;
        }
        IotDevice device;
        try {
            device = deviceService.requireOwnedDevice(deviceId, tenantId);
        } catch (Exception ignored) {
            return 0;
        }
        IotProduct product = resolveOwnedProductQuietly(device.getProductId(), tenantId);
        long expireCutoff = System.currentTimeMillis() - 24L * 3600L * 1000L;
        int replayed = 0;
        for (IotDeviceCommandLog cmd : pending) {
            if (cmd.getCreatedAt() != null && cmd.getCreatedAt().getTime() < expireCutoff) {
                cmd.setStatus("TIMEOUT");
                cmd.setErrorMessage("离线指令已超过 24 小时有效期");
                commandLogMapper.updateById(cmd);
                continue;
            }
            boolean isService = "SERVICE_INVOKE".equalsIgnoreCase(cmd.getCommandType());
            if (observations != null && (observations.dataOnly(device.getDeviceId())
                    || observations.dataOnly(device.getParentGatewayDeviceId())) && (!isService || !safeService(cmd.getIdentifier()))) {
                cmd.setStatus("FAILED");
                cmd.setErrorMessage("纯统计设备禁止此操作");
                commandLogMapper.updateById(cmd);
                continue;
            }
            String action = isService ? "service.invoke" : "property.set";
            JSONObject payload = StringUtils.isBlank(cmd.getRequestPayloadJson())
                    ? new JSONObject()
                    : JSONUtil.parseObj(cmd.getRequestPayloadJson());
            V2CameraCommand v2Cmd = isService
                    ? resolveV2CameraCommand(product, device, cmd.getIdentifier(),
                        payload.getJSONObject("params"))
                    : null;
            boolean sent = v2Cmd != null
                    ? dispatchV2BusEnvelope(device, cmd.getMessageId(), v2Cmd.mainBizType, v2Cmd.subBizType, v2Cmd.payload)
                    : dispatchV3Envelope(device, action, cmd.getMessageId(), payload);
            if (sent) {
                cmd.setStatus("DISPATCHED");
                cmd.setErrorMessage(null);
                commandLogMapper.updateById(cmd);
                replayed++;
            }
        }
        return replayed;
    }

    private IotProduct resolveOwnedProductQuietly(String productId, String tenantId) {
        try {
            return productService.requireOwnedProduct(productId, tenantId);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String resolveProtocolType(String productId, String tenantId) {
        IotProduct product = resolveOwnedProductQuietly(productId, tenantId);
        return product == null ? "" : StringUtils.upperCase(StringUtils.trimToEmpty(product.getProtocolType()), Locale.ROOT);
    }

    private static final class V2CameraCommand {
        final String mainBizType;
        final String subBizType;
        final JSONObject payload;

        V2CameraCommand(String mainBizType, String subBizType, JSONObject payload) {
            this.mainBizType = mainBizType;
            this.subBizType = subBizType;
            this.payload = payload;
        }
    }

    private V2CameraCommand resolveV2CameraCommand(IotProduct product, IotDevice device,
                                                   String serviceIdentifier, Map<String, Object> params) {
        if (product == null || device == null || StringUtils.isNotBlank(device.getParentGatewayDeviceId())) {
            return null;
        }
        String protocol = StringUtils.upperCase(StringUtils.trimToEmpty(product.getProtocolType()), Locale.ROOT);
        String traits = StringUtils.defaultString(product.getTraitCodesJson());
        boolean isVlsCamera = "VLS_MQTT_V2".equals(protocol)
                || ("VLS_MQTT_V3".equals(protocol) && traits.contains("\"video_stream\""));
        if (!isVlsCamera) {
            return null;
        }
        String svc = StringUtils.trimToEmpty(serviceIdentifier);
        Map<String, Object> safeParams = params == null ? java.util.Collections.<String, Object>emptyMap() : params;
        if ("reboot".equals(svc)) {
            return new V2CameraCommand(VlsMqttProtocol.DEVICE_BIZ, "ctrl",
                    new JSONObject().set("ctrlAction", "reboot").set("param", new JSONObject()));
        }
        if ("record_start".equals(svc) || "start_record".equals(svc)) {
            return new V2CameraCommand(VlsMqttProtocol.DEVICE_BIZ, "ctrl",
                    new JSONObject().set("ctrlAction", "recordStart").set("param", new JSONObject()));
        }
        if ("record_stop".equals(svc) || "stop_record".equals(svc)) {
            return new V2CameraCommand(VlsMqttProtocol.DEVICE_BIZ, "ctrl",
                    new JSONObject().set("ctrlAction", "recordStop").set("param", new JSONObject()));
        }
        if ("snapshot".equals(svc) || "capture_snapshot".equals(svc)) {
            int snapChannel = 1;
            Object rawCh = safeParams.get("snapChannel") != null ? safeParams.get("snapChannel") : safeParams.get("channel_id");
            if (rawCh instanceof Number) {
                snapChannel = ((Number) rawCh).intValue();
            } else if (rawCh != null) {
                try { snapChannel = Integer.parseInt(String.valueOf(rawCh).trim()); } catch (NumberFormatException ignored) {}
            }
            return new V2CameraCommand(VlsMqttProtocol.DEVICE_BIZ, "snapshot",
                    new JSONObject().set("ctrlAction", "SnapShot").set("type", "Directly").set("snapChannel", snapChannel));
        }
        if ("time_sync".equals(svc)) {
            Object rawTime = safeParams.get("time");
            String timeStr = rawTime == null || StringUtils.isBlank(String.valueOf(rawTime))
                    ? V2_TIME_FMT.format(Instant.now())
                    : String.valueOf(rawTime).trim();
            return new V2CameraCommand(VlsMqttProtocol.DEVICE_BIZ, "time",
                    new JSONObject().set("time", timeStr));
        }
        if ("query_models".equals(svc)) {
            return new V2CameraCommand(VlsMqttProtocol.AI_BIZ, "modelQuery", new JSONObject());
        }
        return null;
    }

    private static boolean safeService(String id) {
        return Arrays.asList("reboot", "time_sync", "query_models", "record_stop", "stop_record").contains(id);
    }

    private boolean dispatchV2BusEnvelope(IotDevice device, String messageId,
                                          String mainBizType, String subBizType, JSONObject payload) {
        if (mqttBusService == null) {
            return false;
        }
        try {
            JSONObject envelope = new JSONObject();
            envelope.set("protocolVersion", VlsMqttProtocol.VERSION);
            envelope.set("messageId", messageId);
            envelope.set("deviceId", device.getDeviceId());
            envelope.set("sentAt", Instant.now().toString());
            envelope.set("msgDir", VlsMqttProtocol.PLATFORM_TO_DEVICE);
            envelope.set("mainBizType", mainBizType);
            envelope.set("subBizType", subBizType);
            envelope.set("payload", payload == null ? new JSONObject() : payload);
            envelope.set("extend", new JSONObject());
            mqttBusService.publish(VlsMqttProtocol.deviceBusTopic(device.getDeviceId()), envelope);
            return true;
        } catch (Exception ex) {
            log.warn("MQTT v2.2 camera bus dispatch deferred to PENDING: deviceId={}, subBiz={}, reason={}",
                    device.getDeviceId(), subBizType, ex.getMessage());
            return false;
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean acknowledgeCommand(String tenantId, String deviceId, String sourceMsgId,
                                      boolean success, String responseJson, String errorMessage) {
        if (StringUtils.isBlank(sourceMsgId)) {
            return false;
        }
        IotDeviceCommandLog cmd = findByMessageId(tenantId, deviceId, sourceMsgId.trim());
        // A generic MQTT acknowledgement cannot prove a Modbus register write succeeded.
        if (cmd == null || "MODBUS_WRITE".equals(cmd.getCommandType())) {
            return false;
        }
        cmd.setStatus(success ? "ACKED" : "FAILED");
        cmd.setResponsePayloadJson(responseJson);
        cmd.setErrorMessage(StringUtils.abbreviate(errorMessage, 512));
        cmd.setAckedAt(new Date());
        commandLogMapper.updateById(cmd);
        CompletableFuture<IotDeviceCommandLog> waiter = pendingSyncReplies.remove(tenantId + ":" + deviceId + ":" + sourceMsgId.trim());
        if (waiter != null) {
            waiter.complete(cmd);
        }
        return true;
    }

    public List<IotDeviceCommandLog> listRecentCommands(String deviceId) {
        String tenantId = ProAuthContext.requireTenantId();
        deviceService.requireOwnedDevice(deviceId, tenantId);
        return commandLogMapper.selectList(new LambdaQueryWrapper<IotDeviceCommandLog>()
                .eq(IotDeviceCommandLog::getTenantId, tenantId)
                .eq(IotDeviceCommandLog::getDeviceId, deviceId)
                .orderByDesc(IotDeviceCommandLog::getCreatedAt)
                .last("LIMIT 50"));
    }

    private IotDeviceCommandLog findByMessageId(String tenantId, String deviceId, String messageId) {
        return commandLogMapper.selectOne(new LambdaQueryWrapper<IotDeviceCommandLog>()
                .eq(IotDeviceCommandLog::getTenantId, tenantId)
                .eq(IotDeviceCommandLog::getDeviceId, deviceId)
                .eq(IotDeviceCommandLog::getMessageId, messageId));
    }

    private boolean dispatchV3Envelope(IotDevice device, String action, String messageId, JSONObject data) {
        if (mqttBusService == null) {
            return false;
        }
        try {
            String targetDeviceId = device.getDeviceId();
            String outboundAction = action;
            JSONObject outboundData = data;
            if (StringUtils.isNotBlank(device.getParentGatewayDeviceId())) {
                targetDeviceId = resolveRootParentDeviceId(device);
                outboundAction = "gateway.subdev.proxy";
                JSONObject proxy = new JSONObject();
                proxy.set("subDeviceId", device.getDeviceId());
                proxy.set("action", action);
                proxy.set("payload", data);
                outboundData = proxy;
            }
            JSONObject envelope = new JSONObject();
            envelope.set("protocolVersion", VlsMqttV3Protocol.VERSION);
            envelope.set("messageId", messageId);
            envelope.set("deviceId", targetDeviceId);
            envelope.set("tenantId", device.getTenantId());
            envelope.set("action", outboundAction);
            envelope.set("sentAt", Instant.now().toString());
            envelope.set("data", outboundData);
            mqttBusService.publish(VlsMqttV3Protocol.deviceDownTopic(targetDeviceId), envelope);
            return true;
        } catch (Exception ex) {
            log.warn("MQTT v3.0 downlink dispatch deferred to PENDING: deviceId={}, action={}, reason={}",
                    device.getDeviceId(), action, ex.getMessage());
            return false;
        }
    }

    private String resolveRootParentDeviceId(IotDevice child) {
        String currentParentId = StringUtils.trimToEmpty(child.getParentGatewayDeviceId());
        Set<String> visited = new HashSet<String>();
        visited.add(child.getDeviceId());
        String rootId = currentParentId;
        while (StringUtils.isNotBlank(currentParentId) && visited.add(currentParentId)) {
            rootId = currentParentId;
            try {
                IotDevice parent = deviceService.requireOwnedDevice(currentParentId, child.getTenantId());
                currentParentId = StringUtils.trimToEmpty(parent.getParentGatewayDeviceId());
            } catch (Exception ignored) {
                break;
            }
        }
        return rootId;
    }
}
