package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceCommandLogMapper;
import com.ruoyi.vlstream.pro.iot.mqtt.VlsMqttV3Protocol;
import com.ruoyi.vlstream.test.vlstream.service.VlsMqttBusService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dispatches idempotent property.set and service.invoke commands to devices (direct or gateway-proxied).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IotCommandService {

    private final IotDeviceCommandLogMapper commandLogMapper;
    private final IotDeviceService deviceService;
    private final IotProductService productService;
    private final IotTslValidator tslValidator;
    private final IotShadowService shadowService;

    @Lazy
    @Autowired(required = false)
    private VlsMqttBusService mqttBusService;

    @Transactional(rollbackFor = Exception.class)
    public IotDeviceCommandLog setDesiredProperties(String deviceId, Map<String, Object> props, String clientMessageId) {
        String tenantId = ProAuthContext.requireTenantId();
        return setDesiredPropertiesScoped(tenantId, deviceId, props, clientMessageId);
    }

    @Transactional(rollbackFor = Exception.class)
    public IotDeviceCommandLog setDesiredPropertiesScoped(String tenantId, String deviceId,
                                                          Map<String, Object> props, String clientMessageId) {
        IotDevice device = deviceService.requireOwnedDevice(deviceId, tenantId);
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
        cmd.setRequestPayloadJson(JSONUtil.toJsonStr(props));
        cmd.setCreatedAt(new Date());

        if ("ONLINE".equalsIgnoreCase(device.getOnlineStatus()) && dispatchV3Envelope(device, "property.set", msgId, new JSONObject(props))) {
            cmd.setStatus("DISPATCHED");
        } else {
            cmd.setStatus("PENDING");
        }
        commandLogMapper.insert(cmd);
        return cmd;
    }

    @Transactional(rollbackFor = Exception.class)
    public IotDeviceCommandLog invokeService(String deviceId, String serviceIdentifier,
                                             Map<String, Object> params, String clientMessageId) {
        String tenantId = ProAuthContext.requireTenantId();
        return invokeServiceScoped(tenantId, deviceId, serviceIdentifier, params, clientMessageId);
    }

    @Transactional(rollbackFor = Exception.class)
    public IotDeviceCommandLog invokeServiceScoped(String tenantId, String deviceId, String serviceIdentifier,
                                                   Map<String, Object> params, String clientMessageId) {
        if (StringUtils.isBlank(serviceIdentifier)) {
            throw new ServiceException("服务标识不能为空", 400);
        }
        IotDevice device = deviceService.requireOwnedDevice(deviceId, tenantId);
        String tslJson = productService.resolveEffectiveTslJson(device.getProductId(), tenantId);
        Map<String, JSONObject> services = tslValidator.indexServices(tslJson);
        if (!services.containsKey(serviceIdentifier.trim())) {
            throw new ServiceException("产品物模型中未定义服务: " + serviceIdentifier, 400);
        }

        String msgId = StringUtils.isBlank(clientMessageId) ? UUID.randomUUID().toString() : clientMessageId.trim();
        IotDeviceCommandLog existing = findByMessageId(tenantId, deviceId, msgId);
        if (existing != null) {
            return existing;
        }

        JSONObject payload = new JSONObject();
        payload.set("serviceIdentifier", serviceIdentifier.trim());
        payload.set("params", params == null ? new JSONObject() : new JSONObject(params));

        IotDeviceCommandLog cmd = new IotDeviceCommandLog();
        cmd.setId(UUID.randomUUID().toString());
        cmd.setTenantId(tenantId);
        cmd.setDeviceId(deviceId);
        cmd.setMessageId(msgId);
        cmd.setCommandType("SERVICE_INVOKE");
        cmd.setIdentifier(serviceIdentifier.trim());
        cmd.setRequestPayloadJson(payload.toString());
        cmd.setCreatedAt(new Date());

        if (dispatchV3Envelope(device, "service.invoke", msgId, payload)) {
            cmd.setStatus("DISPATCHED");
        } else {
            cmd.setStatus("PENDING");
        }
        commandLogMapper.insert(cmd);
        return cmd;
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
