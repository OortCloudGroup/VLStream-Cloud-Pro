package com.ruoyi.vlstream.pro.iot.openapi;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequiredArgsConstructor
@RequestMapping(OpenApiGuard.ROOT)
public class IotOpenApiV1Controller {
    private final IotProductMapper products;
    private final IotDeviceMapper devices;
    private final IotDeviceService deviceService;
    private final IotShadowService shadows;
    private final IotTelemetryStore telemetry;
    private final IotCommandService commands;

    @Autowired(required = false)
    private IotProductService productService;
    @Autowired(required = false)
    private IotTslValidator tslValidator;
    @Autowired(required = false)
    private IotRuleEngineService ruleEngineService;

    @GetMapping("/products")
    public Object products(javax.servlet.http.HttpServletRequest request) {
        QueryWrapper<IotProduct> filter = new QueryWrapper<IotProduct>().eq("tenant_id", ProAuthContext.requireTenantId());
        List<String> subscribed = subscribedProductIds(request);
        if (!subscribed.isEmpty()) {
            filter.in("id", subscribed);
        }
        return products.selectList(filter.orderByAsc("id"));
    }

    @GetMapping("/devices")
    public Object devices(@RequestParam Map<String, String> query, javax.servlet.http.HttpServletRequest request) {
        QueryWrapper<IotDevice> filter = new QueryWrapper<IotDevice>().eq("tenant_id", ProAuthContext.requireTenantId());
        List<String> subscribed = subscribedProductIds(request);
        if (!subscribed.isEmpty()) {
            filter.in("product_id", subscribed);
        }
        filter.eq(query.containsKey("productId"), "product_id", query.get("productId"))
            .eq(query.containsKey("nodeType"), "node_type", query.get("nodeType"))
            .eq(query.containsKey("status"), "online_status", query.get("status")).orderByAsc("id");
        return devices.selectList(filter).stream().map(IotOpenApiV1Controller::deviceView).collect(Collectors.toList());
    }

    private static List<String> subscribedProductIds(javax.servlet.http.HttpServletRequest request) {
        IotOpenApiApp app = IotOpenApiAuthInterceptor.currentApp(request);
        return app == null ? Collections.emptyList() : IotOpenApiService.parseSubscribedIds(app.getSubscribedProductIdsJson());
    }

    private static void requireProductSubscribed(javax.servlet.http.HttpServletRequest request, String productId) {
        List<String> subscribed = subscribedProductIds(request);
        if (!subscribed.isEmpty() && !subscribed.contains(productId)) {
            throw new ServiceException("当前北向应用未订阅该设备模型", 403);
        }
    }

    private static Map<String, Object> deviceView(IotDevice device) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("deviceId", device.getDeviceId());
        view.put("deviceName", device.getDeviceName());
        view.put("productId", device.getProductId());
        view.put("productKey", device.getProductKey());
        view.put("nodeType", device.getNodeType());
        view.put("onlineStatus", device.getOnlineStatus());
        view.put("lastHeartbeatAt", device.getLastHeartbeatAt());
        return view;
    }

    @GetMapping("/devices/{deviceId}/shadow")
    public Object shadow(@PathVariable("deviceId") String deviceId, javax.servlet.http.HttpServletRequest request) {
        String tenant = ProAuthContext.requireTenantId();
        IotDevice device = deviceService.requireOwnedDevice(deviceId, tenant);
        requireProductSubscribed(request, device.getProductId());
        Map<String, Object> view = new LinkedHashMap<>(shadows.getShadow(tenant, deviceId));
        view.put("device", deviceView(device));
        return view;
    }

    @GetMapping("/devices/{deviceId}/telemetry")
    public Object telemetry(@PathVariable("deviceId") String deviceId, @RequestParam Map<String, String> query, javax.servlet.http.HttpServletRequest request) {
        String tenant = ProAuthContext.requireTenantId();
        IotDevice device = deviceService.requireOwnedDevice(deviceId, tenant);
        requireProductSubscribed(request, device.getProductId());
        int limit;
        Instant from, to;
        try {
            limit = Math.max(1, Math.min(1000, Integer.parseInt(query.getOrDefault("limit", "100"))));
            from = query.containsKey("from") ? Instant.parse(query.get("from")) : null;
            to = query.containsKey("to") ? Instant.parse(query.get("to")) : null;
        } catch (RuntimeException ex) { throw new ServiceException("Invalid telemetry range or limit", 400); }
        if (from != null && to != null && from.isAfter(to)) throw new ServiceException("Invalid telemetry range", 400);
        String identifier = query.get("identifier");
        return identifier == null || identifier.isEmpty() ? telemetry.queryLatest(tenant, deviceId, limit)
            : telemetry.querySeries(tenant, deviceId, identifier, from, to, limit);
    }

    public static class CommandRequest {
        public String serviceIdentifier;
        public Map<String, Object> params;
        public String clientMessageId;
    }

    @PostMapping(value = "/devices/{deviceId}/telemetry", consumes = "application/json")
    public Object ingestTelemetry(@PathVariable("deviceId") String deviceId,
                                  @RequestBody Map<String, Object> body,
                                  javax.servlet.http.HttpServletRequest request) {
        if (body == null || body.isEmpty()) {
            throw new ServiceException("Telemetry payload required", 400);
        }
        String tenant = ProAuthContext.requireTenantId();
        IotDevice device = deviceService.requireOwnedDevice(deviceId, tenant);
        requireProductSubscribed(request, device.getProductId());
        if (productService == null || tslValidator == null) {
            throw new ServiceException("Telemetry ingestion unavailable", 503);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> candidate = body.get("properties") instanceof Map
                ? (Map<String, Object>) body.get("properties") : body;
        String tslJson = productService.resolveEffectiveTslJson(device.getProductId(), tenant);
        Map<String, JSONObject> defs = tslValidator.indexProperties(tslJson);
        Map<String, Object> accepted = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, Object> entry : candidate.entrySet()) {
            JSONObject def = defs.get(entry.getKey());
            Object val = entry.getValue();
            if (def != null && val != null && !JSONUtil.isNull(val)) {
                tslValidator.validatePropertyValue(entry.getKey(), def, val);
                accepted.put(entry.getKey(), coerceTelemetryValue(def.getStr("dataType"), val));
            }
        }
        if (accepted.isEmpty()) {
            throw new ServiceException("No valid TSL properties found in payload", 400);
        }
        Instant now = Instant.now();
        deviceService.updateOnlineStatus(tenant, device.getDeviceId(), "ONLINE", Date.from(now));
        shadows.updateReported(tenant, device.getDeviceId(), accepted);
        telemetry.writeTelemetry(tenant, device.getDeviceId(), device.getProductId(), accepted, now);
        if (ruleEngineService != null) {
            ruleEngineService.evaluateTelemetry(tenant, device.getProductId(), device.getDeviceId(), accepted, 0);
        }
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("accepted", true);
        result.put("deviceId", device.getDeviceId());
        result.put("reportedCount", accepted.size());
        return result;
    }

    private static Object coerceTelemetryValue(String dataType, Object value) {
        String text = String.valueOf(value).trim();
        if ("INT".equals(dataType)) return new BigDecimal(text).intValueExact();
        if ("FLOAT".equals(dataType) || "DOUBLE".equals(dataType) || "NUMERIC".equals(dataType)) {
            double num = Double.parseDouble(text);
            if (!Double.isFinite(num)) throw new ServiceException("Non-finite number: " + text, 400);
            return num;
        }
        if ("BOOL".equals(dataType)) return "1".equals(text) || Boolean.parseBoolean(text);
        if ("STRING".equals(dataType)) return String.valueOf(value);
        return value;
    }

    @PostMapping(value = "/devices/{deviceId}/commands", consumes = "application/json")
    public Object command(@PathVariable("deviceId") String deviceId, @RequestBody CommandRequest body, javax.servlet.http.HttpServletRequest request) {
        String tenant = ProAuthContext.requireTenantId();
        IotDevice device = deviceService.requireOwnedDevice(deviceId, tenant);
        requireProductSubscribed(request, device.getProductId());
        return commands.invokeServiceScoped(tenant, deviceId, body.serviceIdentifier, body.params, body.clientMessageId);
    }

    @ExceptionHandler(ServiceException.class)
    public ResponseEntity<?> businessError(ServiceException ex) {
        Integer code = ex.getCode();
        int status = code != null && code >= 400 && code <= 599 ? code : 400;
        return ResponseEntity.status(status).body(Collections.singletonMap("error", ex.getMessage()));
    }
}
