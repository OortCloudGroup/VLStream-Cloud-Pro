package com.ruoyi.vlstream.pro.iot.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleAlarmLog;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Interactive Feed JSON simulator for validating TSL payloads, writing shadow/telemetry, and testing triggers.
 */
@RestController
@RequestMapping("/vls/iot")
@SaCheckLogin
@RequiredArgsConstructor
public class IotSimulationController {

    private final IotProductService productService;
    private final IotTslValidator tslValidator;
    private final IotDeviceService deviceService;
    private final IotShadowService shadowService;
    private final IotTelemetryStore telemetryStore;
    private final IotRuleEngineService ruleEngineService;

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/products/{productId}/feed-test")
    public R<?> simulateFeed(@PathVariable String productId, @RequestBody FeedTestRequest body) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct product = productService.requireOwnedProduct(productId, tenantId);
        String tslJson = productService.resolveLatestTslJson(product.getId(), tenantId);
        Map<String, Object> props = body == null ? null : body.getData();
        tslValidator.validateReportedProperties(tslJson, props);

        Map<String, Object> receipt = new LinkedHashMap<String, Object>();
        receipt.put("validated", true);
        receipt.put("productKey", product.getProductKey());
        receipt.put("reportedProperties", props);

        if (body != null && StringUtils.isNotBlank(body.getDeviceId()) && !Boolean.TRUE.equals(body.getDryRun())) {
            String deviceId = body.getDeviceId().trim();
            com.ruoyi.vlstream.pro.iot.entity.IotDevice target = deviceService.requireOwnedDevice(deviceId, tenantId);
            if (!product.getId().equals(target.getProductId())) {
                throw new com.ruoyi.common.exception.ServiceException("所选设备不属于当前设备模型", 400);
            }
            deviceService.updateOnlineStatus(tenantId, deviceId, "ONLINE", new Date());
            Map<String, Object> shadow = shadowService.updateReported(tenantId, deviceId, props);
            telemetryStore.writeTelemetry(tenantId, deviceId, product.getId(), props, Instant.now());
            List<IotRuleAlarmLog> alarms = ruleEngineService.evaluateTelemetry(tenantId, product.getId(), deviceId, props, 0);
            receipt.put("persisted", true);
            receipt.put("shadow", shadow);
            receipt.put("triggeredAlarms", alarms);
        } else {
            receipt.put("persisted", false);
            receipt.put("matchedTriggers", ruleEngineService.previewMatchingTriggers(tenantId, product.getId(), props));
        }
        return R.data(receipt);
    }

    @Data
    public static class FeedTestRequest {
        private String deviceId;
        private Boolean dryRun;
        private Map<String, Object> data;
    }
}
