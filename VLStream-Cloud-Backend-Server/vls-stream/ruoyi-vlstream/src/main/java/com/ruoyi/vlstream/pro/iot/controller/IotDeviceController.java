package com.ruoyi.vlstream.pro.iot.controller;

import com.ruoyi.vlstream.pro.iot.service.WvpCameraEnrollmentService;
import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/vls/iot/devices")
@SaCheckLogin
@RequiredArgsConstructor
public class IotDeviceController {

    private final WvpCameraEnrollmentService enrollment;

    @SaCheckPermission(value = {"vls:iot:device:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping("/sync-wvp")
    public R<?> syncWvp(@RequestParam(required = false) String protocol,
                        @RequestBody(required = false) Map<String,String> body,
                        @RequestHeader(value = "Authorization", required = false) String authorization,
                        @RequestHeader(value = "token", required = false) String token) {
        String effectiveProtocol = StringUtils.defaultIfBlank(protocol, body == null ? null : body.get("protocol"));
        return R.data(enrollment.sync(effectiveProtocol, authorization, token));
    }

    private final IotDeviceService deviceService;
    private final IotShadowService shadowService;
    private final IotCommandService commandService;
    private final IotTelemetryStore telemetryStore;

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:product:list"}, mode = SaMode.OR)
    @GetMapping
    public R<?> list(@RequestParam(required = false) String productId,
                     @RequestParam(required = false) String nodeType,
                     @RequestParam(required = false) String onlineStatus,
                     @RequestParam(required = false) String keyword) {
        return R.data(deviceService.listDevices(productId, nodeType, onlineStatus, keyword));
    }

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:product:list"}, mode = SaMode.OR)
    @GetMapping("/{deviceId}")
    public R<?> detail(@PathVariable String deviceId) {
        return R.data(deviceService.getDevice(deviceId));
    }

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:product:list"}, mode = SaMode.OR)
    @GetMapping("/{deviceId}/sub-devices")
    public R<?> subDevices(@PathVariable String deviceId) {
        return R.data(deviceService.listSubDevices(deviceId));
    }

    @SaCheckPermission(value = {"vls:iot:device:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping
    public R<?> register(@RequestBody IotDevice body) {
        return R.data(deviceService.registerDevice(body));
    }

    @SaCheckPermission(value = {"vls:iot:device:edit", "vls:iot:product:delete"}, mode = SaMode.OR)
    @DeleteMapping("/{deviceId}")
    public R<?> delete(@PathVariable String deviceId) {
        deviceService.deleteDevice(deviceId);
        return R.success("设备已删除");
    }

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:product:list"}, mode = SaMode.OR)
    @GetMapping("/{deviceId}/shadow")
    public R<?> getShadow(@PathVariable String deviceId) {
        return R.data(shadowService.getShadow(ProAuthContext.requireTenantId(), deviceId));
    }

    @SaCheckPermission(value = {"vls:iot:device:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PutMapping("/{deviceId}/shadow/desired")
    public R<?> updateDesired(@PathVariable String deviceId, @RequestBody DesiredPropertiesRequest body) {
        return R.data(commandService.setDesiredProperties(
                deviceId,
                body == null ? null : body.getProperties(),
                body == null ? null : body.getMessageId()));
    }

    @SaCheckPermission(value = {"vls:iot:device:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping("/{deviceId}/services/{identifier}")
    public R<?> invokeService(@PathVariable String deviceId,
                              @PathVariable String identifier,
                              @RequestBody(required = false) InvokeServiceRequest body) {
        return R.data(commandService.invokeService(
                deviceId,
                identifier,
                body == null ? null : body.getParams(),
                body == null ? null : body.getMessageId()));
    }

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:product:list"}, mode = SaMode.OR)
    @GetMapping("/{deviceId}/commands")
    public R<?> commands(@PathVariable String deviceId) {
        return R.data(commandService.listRecentCommands(deviceId));
    }

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:product:list"}, mode = SaMode.OR)
    @GetMapping("/{deviceId}/telemetry")
    public R<?> telemetry(@PathVariable String deviceId,
                          @RequestParam(required = false) String identifier,
                          @RequestParam(required = false) String from,
                          @RequestParam(required = false) String to,
                          @RequestParam(defaultValue = "100") int limit) {
        String tenantId = ProAuthContext.requireTenantId();
        deviceService.requireOwnedDevice(deviceId, tenantId);
        if (StringUtils.isBlank(identifier)) {
            return R.data(telemetryStore.queryLatest(tenantId, deviceId, limit));
        }
        Instant fromTs = StringUtils.isNotBlank(from) ? Instant.parse(from) : null;
        Instant toTs = StringUtils.isNotBlank(to) ? Instant.parse(to) : null;
        return R.data(telemetryStore.querySeries(tenantId, deviceId, identifier.trim(), fromTs, toTs, limit));
    }

    @Data
    public static class DesiredPropertiesRequest {
        private Map<String, Object> properties;
        private String messageId;
    }

    @Data
    public static class InvokeServiceRequest {
        private Map<String, Object> params;
        private String messageId;
    }
}
