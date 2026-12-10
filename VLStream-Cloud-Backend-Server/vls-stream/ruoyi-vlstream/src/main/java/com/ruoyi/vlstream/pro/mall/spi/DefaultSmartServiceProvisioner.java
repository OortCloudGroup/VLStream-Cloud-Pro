package com.ruoyi.vlstream.pro.mall.spi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.mall.entity.VlsServiceCatalog;
import com.ruoyi.vlstream.pro.mall.entity.VlsSmartServiceBinding;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class DefaultSmartServiceProvisioner implements SmartServiceProvisioner {
    @Autowired(required = false) private IotDeviceMapper devices;
    @Autowired(required = false) private IotCommandService commands;
    @Autowired(required = false) private JdbcTemplate jdbc;
    private final ObjectMapper json = new ObjectMapper();

    @Override
    public ProvisionResult provision(VlsSmartServiceBinding binding, VlsServiceCatalog sku) {
        String tenant = binding.getTenantId(), id = binding.getDeviceId();
        String mode = StringUtils.defaultIfBlank(sku.getRouteMode(), "CLOUD_AI");
        JsonNode roi = parse(binding.getRoiPolygonsJson(), "[]");
        boolean required = parse(sku.getSpecJson(), "{}").path("requiresRoi").asBoolean();
        if (!roi.isArray() || (required && roi.size() == 0)) throw new ServiceException("请配置 ROI 区域", 400);
        for (JsonNode polygon : roi) validateCoordinates(polygon);
        if ("CLOUD_AI".equalsIgnoreCase(mode) || "SS-CROWD-COUNT".equals(sku.getSkuCode())) {
            boolean configured = cloudBindingExists(tenant, id);
            return new ProvisionResult(configured ? "PROVISIONED" : "PENDING_GPU_BINDING", "cloud:" + sku.getSkuCode() + ":" + id,
                    configured ? "已写入智能服务绑定与 ROI 策略；已找到云设备配置，未确认推理运行" : "已写入智能服务绑定与 ROI 策略；等待 GPU 通道绑定");
        }
        boolean model = "EDGE_OM".equalsIgnoreCase(mode);
        if (!model && !"EDGE_EVENT".equalsIgnoreCase(mode)) throw new ServiceException("未知智能服务路由", 400);
        IotDevice device = devices == null ? null : devices.selectByDeviceIdUnscoped(id);
        if (device == null || !tenant.equals(device.getTenantId())) {
            Integer matches = jdbc == null ? 0 : jdbc.queryForObject("SELECT COUNT(*) FROM vls_mqtt_device WHERE tenant_id=? AND device_id=? AND is_deleted=0", Integer.class, tenant, id);
            return new ProvisionResult("QUEUED", (matches != null && matches > 0 ? "mqtt:" : "wvp:") + id, "等待设备接入；未发送端侧命令");
        }
        JsonNode adapter = parse(device.getExternalAdapterRefJson(), "{}");
        if (adapter.hasNonNull("wvpRowId") && adapter.path("deviceId").asText("").isEmpty())
            return new ProvisionResult("QUEUED", "wvp:" + adapter.path("wvpRowId").asText(), "仅有 WVP 行标识，等待硬件设备标识");
        if (commands == null) return new ProvisionResult("QUEUED", "iot:" + id, "设备命令服务不可用，尚未发送");
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("smart_service_sku", sku.getSkuCode());
        payload.put("smart_service_roi", json.convertValue(roi, Object.class));
        String message = UUID.randomUUID().toString();
        IotDeviceCommandLog log;
        try {
            log = model ? commands.invokeService(id, "deploy_smart_service", payload, message)
                    : commands.setDesiredProperties(id, payload, message);
        } catch (ServiceException tslMissing) {
            if (Integer.valueOf(400).equals(tslMissing.getCode())) {
                return new ProvisionResult("PENDING_TSL_CAPABILITY", "tsl-missing:" + id,
                        "已保存智能服务绑定与 ROI 策略；设备模型尚未发布 deploy_smart_service/smart_service_sku 能力 (" + tslMissing.getMessage() + ")");
            }
            throw tslMissing;
        }
        boolean offline = !"ONLINE".equalsIgnoreCase(device.getOnlineStatus());
        String status = offline ? "QUEUED_OFFLINE" : model ? ("DISPATCHED".equals(log.getStatus()) ? "DISPATCHED" : "QUEUED") : "PROVISIONED";
        return new ProvisionResult(status, log.getId(), (model ? "模型部署命令" : "已写入期望影子属性") + "；命令状态: " + log.getStatus());
    }

    private boolean cloudBindingExists(String tenant, String device) {
        if (jdbc == null) return false;
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM vls_cloud_device_binding WHERE tenant_id=? AND enabled=1 AND " +
                "(camera_key=? OR JSON_UNQUOTE(JSON_EXTRACT(camera_json,'$.deviceId'))=? OR JSON_UNQUOTE(JSON_EXTRACT(camera_json,'$.deviceRowId'))=?)", Integer.class, tenant, device, device, device);
        if (count != null && count > 0) return true;
        for (String table : new String[]{"vls_cloud_ai_config", "vls_cloud_device"}) {
            Integer columns = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() " +
                    "AND table_name=? AND column_name IN ('tenant_id','device_id')", Integer.class, table);
            if (columns == null || columns != 2) continue;
            Integer configured = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE tenant_id=? AND device_id=?", Integer.class, tenant, device);
            if (configured != null && configured > 0) return true;
        }
        return false;
    }

    private JsonNode parse(String value, String fallback) {
        try { return json.readTree(StringUtils.defaultIfBlank(value, fallback)); }
        catch (com.fasterxml.jackson.core.JsonProcessingException ex) { throw new ServiceException("智能服务配置不是有效 JSON", 400); }
    }

    private void validateCoordinates(JsonNode node) {
        if (node.isObject() && node.has("points")) { validateCoordinates(node.get("points")); return; }
        if (node.isObject() && node.has("x") && node.has("y")) { coordinate(node.get("x")); coordinate(node.get("y")); return; }
        if (!node.isArray() || node.size() == 0) throw new ServiceException("ROI 坐标格式无效", 400);
        if (node.get(0).isNumber()) {
            if (node.size() % 2 != 0) throw new ServiceException("ROI 坐标必须成对", 400);
            for (JsonNode value : node) coordinate(value);
        } else for (JsonNode point : node) validateCoordinates(point);
    }

    private void coordinate(JsonNode value) {
        if (!value.isNumber() || !(value.asDouble() >= 0 && value.asDouble() <= 1)) throw new ServiceException("ROI 坐标必须位于 [0,1]", 400);
    }
}
