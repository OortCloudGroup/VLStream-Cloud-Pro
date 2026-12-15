package com.ruoyi.vlstream.pro.iot.gateway;

import cn.hutool.json.JSONObject;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceCommandLogMapper;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static com.ruoyi.vlstream.pro.iot.gateway.IotGatewayIngestionService.bad;

/** Explicit operator action only. MQTT, simulators and automatic rule dispatch never trigger writes. */
@Service
@RequiredArgsConstructor
public class IotModbusCommandService {
    private final IotModbusProtocolAdapter modbus;
    private final IotProductService products;
    private final IotTslValidator validator;
    private final IotDeviceCommandLogMapper logs;
    private final IotShadowService shadows;

    @Data
    public static class WriteRequest {
        private String identifier;
        private Object value;
        private Integer revision;
        private String messageId;
        private boolean confirmed;
    }

    IotDeviceCommandLog write(IotGatewayEndpoint endpoint, WriteRequest request) {
        String tenant = ProAuthContext.requireTenantId();
        if (!tenant.equals(endpoint.getTenantId()) || !"RUNNING".equals(endpoint.getStatus())
            || !request.isConfirmed() || request.getRevision() == null || !request.getRevision().equals(endpoint.getRevision())) {
            throw bad("请核对运行中的网关及最新配置，再确认写入");
        }
        if (request.getMessageId() == null || !request.getMessageId().matches("[A-Za-z0-9_-]{1,64}")) {
            throw bad("请提供有效的唯一消息 ID");
        }
        if (!"PUBLISHED".equals(products.requireOwnedProduct(endpoint.getProductId(), tenant).getStatus())) {
            throw bad("请先发布设备模型");
        }
        IotModbusProtocolAdapter.RegisterMapping point = modbus.validate(endpoint).stream()
            .filter(p -> p.identifier.equals(request.getIdentifier()) && p.canWrite()).findFirst()
            .orElseThrow(() -> bad("未授权该点位写入"));
        if (endpoint.getSlaveId() == 0) throw bad("禁止广播写入");
        String tsl = products.resolveEffectiveTslJson(endpoint.getProductId(), tenant);
        Map<String, Object> desired = Collections.singletonMap(point.identifier, request.getValue());
        validator.validateDesiredProperties(tsl, desired);
        String type = validator.indexProperties(tsl).get(point.identifier).getStr("dataType");
        if (point.bits() ? !"BOOL".equals(type) : !Arrays.asList("INT", "FLOAT", "DOUBLE", "NUMERIC").contains(type)) {
            throw bad("写入点位与属性类型不匹配");
        }
        if ("INT".equals(type) && !(request.getValue() instanceof Integer)) throw bad("该属性仅接受 INT 整数");
        point.writePdu(request.getValue()); // Detect range or conversion errors before reserving the message.
        String payload = new JSONObject().set("gatewayId", endpoint.getId()).set("revision", endpoint.getRevision())
            .set("properties", desired).toString();
        IotDeviceCommandLog previous = logs.selectOne(Wrappers.<IotDeviceCommandLog>lambdaQuery()
            .eq(IotDeviceCommandLog::getTenantId, tenant).eq(IotDeviceCommandLog::getDeviceId, endpoint.getDeviceId())
            .eq(IotDeviceCommandLog::getMessageId, request.getMessageId()));
        if (previous != null) {
            if (!Objects.equals(previous.getRequestPayloadJson(), payload)) throw bad("消息 ID 已用于其他指令");
            return previous;
        }
        IotDeviceCommandLog command = new IotDeviceCommandLog();
        command.setId(UUID.randomUUID().toString());
        command.setTenantId(tenant);
        command.setDeviceId(endpoint.getDeviceId());
        command.setCommandType("MODBUS_WRITE");
        command.setMessageId(request.getMessageId());
        command.setIdentifier(point.identifier);
        command.setRequestPayloadJson(payload);
        command.setCreatedAt(new Date());
        command.setStatus("DISPATCHED");
        // The unique message_id reservation must commit before network I/O. Never retry automatically.
        try {
            if (logs.insert(command) != 1) throw bad("无法记录控制指令");
        } catch (DuplicateKeyException duplicate) {
            throw new ServiceException("消息 ID 已被使用，请查看命令记录", 409);
        }
        try {
            modbus.write(endpoint, point, request.getValue());
        } catch (IOException | RuntimeException ex) {
            command.setStatus("UNKNOWN");
            command.setErrorMessage("未获得有效写入回执，请先回读核实，不要直接重试");
            logs.updateById(command);
            throw bad(command.getErrorMessage());
        }
        command.setStatus("ACKED");
        command.setAckedAt(new Date());
        logs.updateById(command);
        // Reported values only change on the next real read.
        shadows.updateDesired(tenant, endpoint.getDeviceId(), desired);
        return command;
    }
}
