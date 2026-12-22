package com.ruoyi.vlstream.pro.iot.gateway;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.mapper.IotGatewayEndpointMapper;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;
import static com.ruoyi.vlstream.pro.iot.gateway.IotGatewayIngestionService.bad;

@Slf4j
@Service
@RequiredArgsConstructor
public class IotProtocolGatewayService {
    private final IotGatewayEndpointMapper endpoints;
    private final IotProductService products;
    private final IotDeviceService devices;
    private final IotGatewayIngestionService ingestion;
    private final IotTcpTagGatewayServer tcp;
    private final IotCoapGatewayAdapter coap;
    private final IotModbusProtocolAdapter modbus;
    private final IotSnmpProtocolAdapter snmp;
    private final IotModbusCommandService commands;

    @Autowired(required = false)
    private IotUdpGatewayServer udp;

    void setUdp(IotUdpGatewayServer udp) {
        this.udp = udp;
    }

    /**
     * Reconcile phantom RUNNING gateway rows left behind after JVM restart so UI never displays stale active listeners.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void reconcileStaleRunningGateways() {
        try {
            int updated = endpoints.resetStaleRunningGateways("服务重启后已自动重置，请重新启动");
            if (updated > 0) {
                log.info("Reset {} stale RUNNING IoT gateway endpoint(s) to STOPPED on startup", updated);
            }
        } catch (Exception ex) {
            log.warn("Failed to reconcile stale RUNNING IoT gateway endpoints on startup: {}", ex.getMessage());
        }
    }

    public List<IotGatewayEndpoint> list(String productId) {
        String tenant = ProAuthContext.requireTenantId();
        products.requireOwnedProduct(productId, tenant);
        return endpoints.selectList(Wrappers.<IotGatewayEndpoint>lambdaQuery().eq(IotGatewayEndpoint::getTenantId, tenant)
            .eq(IotGatewayEndpoint::getProductId, productId).orderByDesc(IotGatewayEndpoint::getCreateTime))
            .stream().map(this::view).collect(Collectors.toList());
    }

    private IotGatewayEndpoint view(IotGatewayEndpoint endpoint) {
        IotGatewayEndpoint result = new IotGatewayEndpoint();
        BeanUtils.copyProperties(endpoint, result, "snmpCommunity");
        result.setHasSnmpCommunity(StringUtils.isNotBlank(endpoint.getSnmpCommunity()));
        return result;
    }

    private IotGatewayEndpoint owned(String id) {
        IotGatewayEndpoint endpoint = endpoints.selectOne(Wrappers.<IotGatewayEndpoint>lambdaQuery()
            .eq(IotGatewayEndpoint::getTenantId, ProAuthContext.requireTenantId()).eq(IotGatewayEndpoint::getId, id));
        if (endpoint == null) throw new ServiceException("Gateway not found", 404);
        products.requireOwnedProduct(endpoint.getProductId(), ProAuthContext.requireTenantId());
        return endpoint;
    }

    private UpdateWrapper<IotGatewayEndpoint> row(IotGatewayEndpoint endpoint) {
        return Wrappers.<IotGatewayEndpoint>update().eq("tenant_id", endpoint.getTenantId()).eq("id", endpoint.getId());
    }

    public synchronized IotGatewayEndpoint save(IotGatewayEndpoint input) {
        String tenant = ProAuthContext.requireTenantId();
        boolean create = StringUtils.isBlank(input.getId());
        IotGatewayEndpoint old = create ? null : owned(input.getId());
        products.requireOwnedProduct(input.getProductId(), tenant);
        if (old != null && (!old.getProductId().equals(input.getProductId()) || "RUNNING".equals(old.getStatus()))) {
            throw bad("Stop the gateway before editing; product cannot be changed");
        }
        if (StringUtils.isNotBlank(input.getDeviceId()) && !input.getProductId().equals(devices.requireOwnedDevice(input.getDeviceId(), tenant).getProductId())) {
            throw bad("Device does not belong to the product");
        }
        String protocol = StringUtils.upperCase(input.getProtocolType(), Locale.ROOT);
        if (!Arrays.asList("TCP", "TCP_JSON", "UDP", "COAP", "MODBUS_TCP", "MODBUS_RTU", "SNMP").contains(protocol)) throw bad("Unsupported gateway protocol");
        boolean isSnmp = "SNMP".equals(protocol);
        String mode = isSnmp || IotModbusProtocolAdapter.supports(protocol) ? "CLIENT_POLL" : "SERVER";
        if (StringUtils.isNotBlank(input.getTransportMode()) && !mode.equals(input.getTransportMode())) throw bad("Invalid transport mode for protocol");
        input.setProtocolType(protocol);
        input.setTransportMode(mode);
        if (input.getPort() == null) input.setPort(isSnmp ? 161 : 0);
        if (input.getSlaveId() == null) input.setSlaveId(1);
        if (input.getPollIntervalSeconds() == null) input.setPollIntervalSeconds(30);
        if (StringUtils.isBlank(input.getName()) || input.getName().length() > 128 || input.getPort() < 0 || input.getPort() > 65535
            || input.getPollIntervalSeconds() < 1) throw bad("Invalid gateway name, port or polling interval");
        if ("CLIENT_POLL".equals(mode) && StringUtils.isBlank(input.getDeviceId())) throw bad("请先绑定轮询设备");
        if (isSnmp) {
            snmp.prepare(input, old);
        } else {
            input.setSnmpVersion(null);
            input.setSnmpCommunity(null);
            if ("CLIENT_POLL".equals(mode)) modbus.validate(input);
            else if (protocol.startsWith("TCP")) IotTcpTagGatewayServer.delimiter(input);
        }
        if (create) {
            input.setId(UUID.randomUUID().toString());
            input.setTenantId(tenant);
            input.setCreateBy(ProAuthContext.currentUsername());
            input.setCreateTime(null);
            input.setUpdateTime(null);
            input.setDelFlag("0");
            input.setRevision(1);
            input.setReceivedCount(0L);
            input.setLastMessageAt(null);
            input.setLastError(null);
            input.setActivePort(null);
            input.setStatus("STOPPED");
            endpoints.insert(input);
        } else {
            UpdateWrapper<IotGatewayEndpoint> change = row(old).ne("status", "RUNNING")
                .eq("revision", input.getRevision() == null ? old.getRevision() : input.getRevision())
                .set("name", input.getName()).set("device_id", input.getDeviceId()).set("protocol_type", protocol)
                .set("transport_mode", mode).set("host", input.getHost()).set("port", input.getPort())
                .set("snmp_version", input.getSnmpVersion()).set("snmp_community", input.getSnmpCommunity())
                .set("slave_id", input.getSlaveId()).set("poll_interval_seconds", input.getPollIntervalSeconds())
                .set("register_mapping_json", input.getRegisterMappingJson()).set("frame_delimiter", input.getFrameDelimiter())
                .set("codec_id", input.getCodecId()).setSql("revision=revision+1");
            if (endpoints.update(null, change) != 1) throw new ServiceException("Gateway was modified concurrently", 409);
        }
        return view(owned(input.getId()));
    }

    public synchronized IotGatewayEndpoint start(String id) {
        IotGatewayEndpoint endpoint = owned(id);
        try {
            Integer port = null;
            switch (endpoint.getProtocolType()) {
                case "COAP": port = coap.start(endpoint); break;
                case "UDP":
                    if (udp == null) throw bad("UDP gateway adapter unavailable");
                    port = udp.start(endpoint);
                    break;
                case "TCP": case "TCP_JSON": port = tcp.start(endpoint); break;
                default: poller(endpoint).start(endpoint);
            }
            status(endpoint, "RUNNING", port, null);
        } catch (IOException | RuntimeException ex) {
            close(endpoint);
            status(endpoint, "ERROR", null, StringUtils.left(ex.getMessage(), 512));
            throw bad("Gateway start failed: " + ex.getMessage());
        }
        return view(owned(id));
    }

    public synchronized IotGatewayEndpoint stop(String id) {
        IotGatewayEndpoint endpoint = owned(id);
        close(endpoint);
        status(endpoint, "STOPPED", null, null);
        return view(owned(id));
    }

    private void status(IotGatewayEndpoint endpoint, String status, Integer port, String error) {
        endpoints.update(null, row(endpoint).set("status", status).set("active_port", port).set("last_error", error));
    }

    private void close(IotGatewayEndpoint endpoint) {
        tcp.stop(endpoint.getId());
        if (udp != null) udp.stop(endpoint.getId());
        coap.stop(endpoint.getId());
        modbus.stop(endpoint.getId());
        snmp.stop(endpoint.getId());
    }

    public synchronized void delete(String id) {
        IotGatewayEndpoint endpoint = owned(id);
        close(endpoint);
        endpoints.update(null, row(endpoint).set("status", "STOPPED").set("active_port", null)
            .set("snmp_community", null).set("del_flag", "1"));
    }

    private IotPollingAdapter poller(IotGatewayEndpoint endpoint) {
        if (StringUtils.isBlank(endpoint.getDeviceId()) || !endpoint.getProductId().equals(
            devices.requireOwnedDevice(endpoint.getDeviceId(), ProAuthContext.requireTenantId()).getProductId())) {
            throw bad("请先绑定当前模型下的设备");
        }
        if ("SNMP".equals(endpoint.getProtocolType())) return snmp;
        if (IotModbusProtocolAdapter.supports(endpoint.getProtocolType())) return modbus;
        throw bad("当前协议不支持轮询");
    }

    public Map<String, Object> pollNow(String id) {
        IotGatewayEndpoint endpoint = owned(id);
        return poller(endpoint).pollNow(endpoint);
    }

    public IotDeviceCommandLog write(String id, IotModbusCommandService.WriteRequest request) {
        IotGatewayEndpoint endpoint = owned(id);
        if (poller(endpoint) != modbus) throw bad("仅支持 Modbus 写入");
        return modbus.withRunningGateway(endpoint, () -> commands.write(endpoint, request));
    }

    public Map<String, Object> simulate(String id, String deviceId, Object payload, String format) {
        IotGatewayEndpoint endpoint = owned(id);
        if (payload == null) throw bad("Missing simulation payload");
        String text = payload instanceof String ? (String)payload : JSONUtil.toJsonStr(payload);
        byte[] bytes;
        Map<String, Object> decoded = null;
        String type = StringUtils.defaultIfBlank(format, "JSON").toUpperCase(Locale.ROOT);
        if ("SNMP".equals(endpoint.getProtocolType())) {
            if ("JSON".equals(type)) type = "SNMP_JSON";
            if (!"SNMP_JSON".equals(type)) throw bad("SNMP 模拟仅支持 OID 原始值 JSON");
        }
        switch (type) {
            case "SNMP_JSON":
                bytes = null;
                decoded = snmp.simulate(endpoint, text);
                break;
            case "JSON": case "ASCII": bytes = text.getBytes(StandardCharsets.UTF_8); break;
            case "HEX": bytes = hex(text); break;
            case "MODBUS_HEX":
                bytes = hex(text);
                if (!IotModbusProtocolAdapter.supports(endpoint.getProtocolType())) throw bad("非 Modbus 网关");
                List<IotModbusProtocolAdapter.RegisterMapping> mappings = IotModbusProtocolAdapter.mappings(endpoint)
                    .stream().filter(point -> point.functionCode == bytes[0]).collect(Collectors.toList());
                if (mappings.isEmpty()) throw bad("没有匹配功能码的点位");
                decoded = modbus.parseModbusResponseBytes(mappings, mappings.get(0).address, bytes);
                break;
            default: throw bad("Unsupported payload format");
        }
        Map<String, Object> accepted = ingestion.ingest(endpoint, deviceId, bytes, decoded);
        IotGatewayEndpoint updated = owned(id);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("decodedProperties", accepted);
        result.put("receivedCount", updated.getReceivedCount());
        result.put("endpoint", view(updated));
        return result;
    }

    private byte[] hex(String text) {
        String value = text.replaceAll("\\s+", "");
        if (value.isEmpty() || value.length() > 131072 || (value.length() & 1) != 0 || !value.matches("[0-9A-Fa-f]+")) throw bad("Invalid HEX payload");
        byte[] bytes = new byte[value.length()/2];
        for (int index = 0; index < bytes.length; index++) bytes[index] = (byte)Integer.parseInt(value.substring(index*2, index*2+2), 16);
        return bytes;
    }
}
