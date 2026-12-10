package com.ruoyi.vlstream.pro.iot.gateway;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.mapper.IotGatewayEndpointMapper;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static com.ruoyi.vlstream.pro.iot.gateway.IotGatewayIngestionService.bad;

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

    public List<IotGatewayEndpoint> list(String productId) {
        String tenant = ProAuthContext.requireTenantId();
        products.requireOwnedProduct(productId, tenant);
        return endpoints.selectList(Wrappers.<IotGatewayEndpoint>lambdaQuery().eq(IotGatewayEndpoint::getTenantId, tenant)
            .eq(IotGatewayEndpoint::getProductId, productId).orderByDesc(IotGatewayEndpoint::getCreateTime));
    }

    private IotGatewayEndpoint owned(String id) {
        IotGatewayEndpoint endpoint = endpoints.selectOne(Wrappers.<IotGatewayEndpoint>lambdaQuery()
            .eq(IotGatewayEndpoint::getTenantId, ProAuthContext.requireTenantId()).eq(IotGatewayEndpoint::getId, id));
        if (endpoint == null) throw new ServiceException("Gateway not found", 404);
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
        if (!Arrays.asList("TCP", "TCP_JSON", "COAP", "MODBUS_TCP", "MODBUS_RTU").contains(protocol)) throw bad("Unsupported gateway protocol");
        String mode = IotModbusProtocolAdapter.supports(protocol) ? "CLIENT_POLL" : "SERVER";
        if (StringUtils.isNotBlank(input.getTransportMode()) && !mode.equals(input.getTransportMode())) throw bad("Invalid transport mode for protocol");
        input.setProtocolType(protocol);
        input.setTransportMode(mode);
        if (input.getPort() == null) input.setPort(0);
        if (input.getSlaveId() == null) input.setSlaveId(1);
        if (input.getPollIntervalSeconds() == null) input.setPollIntervalSeconds(30);
        if (StringUtils.isBlank(input.getName()) || input.getName().length() > 128 || input.getPort() < 0 || input.getPort() > 65535
            || input.getPollIntervalSeconds() < 1) throw bad("Invalid gateway name, port or polling interval");
        if ("CLIENT_POLL".equals(mode)) {
            modbus.validate(input);
            IotModbusProtocolAdapter.mappings(input);
        } else if (protocol.startsWith("TCP")) IotTcpTagGatewayServer.delimiter(input);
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
                .set("slave_id", input.getSlaveId()).set("poll_interval_seconds", input.getPollIntervalSeconds())
                .set("register_mapping_json", input.getRegisterMappingJson()).set("frame_delimiter", input.getFrameDelimiter())
                .set("codec_id", input.getCodecId()).setSql("revision=revision+1");
            if (endpoints.update(null, change) != 1) throw new ServiceException("Gateway was modified concurrently", 409);
        }
        return owned(input.getId());
    }

    public synchronized IotGatewayEndpoint start(String id) {
        IotGatewayEndpoint endpoint = owned(id);
        try {
            Integer port = null;
            switch (endpoint.getProtocolType()) {
                case "COAP": port = coap.start(endpoint); break;
                case "TCP": case "TCP_JSON": port = tcp.start(endpoint); break;
                default: modbus.start(endpoint);
            }
            status(endpoint, "RUNNING", port, null);
        } catch (IOException | RuntimeException ex) {
            close(endpoint);
            status(endpoint, "ERROR", null, StringUtils.left(ex.getMessage(), 512));
            throw bad("Gateway start failed: " + ex.getMessage());
        }
        return owned(id);
    }

    public synchronized IotGatewayEndpoint stop(String id) {
        IotGatewayEndpoint endpoint = owned(id);
        close(endpoint);
        status(endpoint, "STOPPED", null, null);
        return owned(id);
    }

    private void status(IotGatewayEndpoint endpoint, String status, Integer port, String error) {
        endpoints.update(null, row(endpoint).set("status", status).set("active_port", port).set("last_error", error));
    }

    private void close(IotGatewayEndpoint endpoint) {
        tcp.stop(endpoint.getId());
        coap.stop(endpoint.getId());
        modbus.stop(endpoint.getId());
    }

    public synchronized void delete(String id) {
        IotGatewayEndpoint endpoint = owned(id);
        close(endpoint);
        endpoints.update(null, row(endpoint).set("status", "STOPPED").set("active_port", null).set("del_flag", "1"));
    }

    public Map<String, Object> pollNow(String id) {
        return modbus.pollOnce(owned(id));
    }

    public Map<String, Object> simulate(String id, String deviceId, Object payload, String format) {
        IotGatewayEndpoint endpoint = owned(id);
        if (payload == null) throw bad("Missing simulation payload");
        String text = payload instanceof String ? (String)payload : JSONUtil.toJsonStr(payload);
        byte[] bytes;
        Map<String, Object> decoded = null;
        switch (StringUtils.defaultIfBlank(format, "JSON").toUpperCase(Locale.ROOT)) {
            case "JSON": case "ASCII": bytes = text.getBytes(StandardCharsets.UTF_8); break;
            case "HEX": bytes = hex(text); break;
            case "MODBUS_HEX":
                bytes = hex(text);
                List<IotModbusProtocolAdapter.RegisterMapping> mappings = IotModbusProtocolAdapter.mappings(endpoint);
                decoded = modbus.parseModbusResponseBytes(mappings, mappings.get(0).address, bytes);
                break;
            default: throw bad("Unsupported payload format");
        }
        Map<String, Object> accepted = ingestion.ingest(endpoint, deviceId, bytes, decoded);
        IotGatewayEndpoint updated = owned(id);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("decodedProperties", accepted);
        result.put("receivedCount", updated.getReceivedCount());
        result.put("endpoint", updated);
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
