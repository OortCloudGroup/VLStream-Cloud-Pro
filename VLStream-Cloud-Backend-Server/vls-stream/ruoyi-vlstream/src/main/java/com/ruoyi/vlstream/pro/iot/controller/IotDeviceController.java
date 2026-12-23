package com.ruoyi.vlstream.pro.iot.controller;

import com.ruoyi.vlstream.pro.iot.service.WvpCameraEnrollmentService;
import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import cn.dev33.satoken.stp.StpUtil;
import com.ruoyi.common.exception.ServiceException;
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
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@RestController
@RequestMapping("/vls/iot/devices")
@SaCheckLogin
@RequiredArgsConstructor
public class IotDeviceController {

    private final WvpCameraEnrollmentService enrollment;

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:device:list", "vls:iot:device:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/wvp-candidates")
    public R<?> listWvpCandidates(@RequestParam(required = false) String protocol,
                                  @RequestParam(required = false) String productId,
                                  @RequestHeader(value = "Authorization", required = false) String authorization,
                                  @RequestHeader(value = "accesstoken", required = false) String accessToken,
                                  @RequestHeader(value = "X-Wvp-Platform-Token", required = false) String wvpPlatformToken,
                                  @RequestHeader(value = "X-VLStream-Token", required = false) String vlsToken,
                                  @RequestHeader(value = "token", required = false) String token) {
        return R.data(enrollment.discoverCandidates(
                StringUtils.defaultIfBlank(protocol, "ALL"),
                productId,
                wvpForwardHeaders(authorization, accessToken, wvpPlatformToken, vlsToken, token)));
    }

    @SaCheckPermission(value = {"vls:iot:device:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping("/sync-wvp")
    public R<?> syncWvp(@RequestParam(required = false) String protocol,
                        @RequestParam(required = false) String productId,
                        @RequestBody(required = false) Map<String, Object> body,
                        @RequestHeader(value = "Authorization", required = false) String authorization,
                        @RequestHeader(value = "accesstoken", required = false) String accessToken,
                        @RequestHeader(value = "X-Wvp-Platform-Token", required = false) String wvpPlatformToken,
                        @RequestHeader(value = "X-VLStream-Token", required = false) String vlsToken,
                        @RequestHeader(value = "token", required = false) String token) {
        String effectiveProtocol = StringUtils.defaultIfBlank(
                protocol, body == null ? null : Objects.toString(body.get("protocol"), null));
        String effectiveProductId = StringUtils.defaultIfBlank(
                productId, body == null ? null : Objects.toString(body.get("productId"), null));
        List<String> deviceIds = null;
        if (body != null && body.get("deviceIds") instanceof Collection) {
            deviceIds = new ArrayList<>();
            for (Object item : (Collection<?>) body.get("deviceIds")) {
                if (item != null) deviceIds.add(String.valueOf(item));
            }
        }
        boolean reassignExisting = body != null && Boolean.parseBoolean(String.valueOf(body.get("reassignExisting")));
        return R.data(enrollment.sync(
                StringUtils.defaultIfBlank(effectiveProtocol, "ALL"),
                effectiveProductId,
                deviceIds,
                reassignExisting,
                wvpForwardHeaders(authorization, accessToken, wvpPlatformToken, vlsToken, token)));
    }

    private static Map<String, String> wvpForwardHeaders(String authorization,
                                                         String accessToken,
                                                         String wvpPlatformToken,
                                                         String vlsToken,
                                                         String token) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Authorization", authorization);
        headers.put("accesstoken", accessToken);
        headers.put("X-Wvp-Platform-Token", wvpPlatformToken);
        headers.put("X-VLStream-Token", vlsToken);
        headers.put("token", token);
        return headers;
    }

    private final IotDeviceService deviceService;
    private final IotShadowService shadowService;
    private final IotCommandService commandService;
    private final IotTelemetryStore telemetryStore;

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list"}, mode = SaMode.OR)
    @GetMapping
    public R<?> list(@RequestParam(required = false) String productId,
                     @RequestParam(required = false) String nodeType,
                     @RequestParam(required = false) String onlineStatus,
                     @RequestParam(required = false) String keyword) {
        return R.data(deviceService.listDevices(productId, nodeType, onlineStatus, keyword));
    }

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list"}, mode = SaMode.OR)
    @GetMapping("/tree")
    public R<?> tree(@RequestParam(required = false) String productId,
                     @RequestParam(required = false) String nodeType,
                     @RequestParam(required = false) String onlineStatus,
                     @RequestParam(required = false) String keyword,
                     @RequestParam(required = false) Boolean excludeVideo) {
        return R.data(deviceService.listDeviceTree(productId, nodeType, onlineStatus, keyword, excludeVideo));
    }

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list", "vls:menu:video-square"}, mode = SaMode.OR)
    @GetMapping("/graph")
    public R<?> graph(@RequestParam(required = false) String category,
                      @RequestParam(required = false) String onlineStatus,
                      @RequestParam(required = false) String keyword) {
        return R.data(deviceService.getUnifiedDeviceGraph(category, onlineStatus, keyword));
    }

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list"}, mode = SaMode.OR)
    @GetMapping("/{deviceId}")
    public R<?> detail(@PathVariable String deviceId) {
        return R.data(deviceService.getDevice(deviceId));
    }

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list",
        "vls:menu:vlstream:device"}, mode = SaMode.OR)
    @GetMapping("/{deviceId}/detail-view")
    public R<?> detailView(@PathVariable String deviceId) {
        boolean canReadIot = StpUtil.hasPermission("vls:iot:device:view")
            || StpUtil.hasPermission("vls:iot:device:list") || StpUtil.hasPermission("vls:iot:product:list");
        return R.data(deviceService.getPublishedDetailView(deviceId, canReadIot));
    }

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list",
        "vls:menu:vlstream:device"}, mode = SaMode.OR)
    @GetMapping("/{deviceId}/runtime-profile")
    public R<?> runtimeProfile(@PathVariable String deviceId) {
        boolean canReadIot = StpUtil.hasPermission("vls:iot:device:view")
            || StpUtil.hasPermission("vls:iot:device:list") || StpUtil.hasPermission("vls:iot:product:list");
        if (!canReadIot && !deviceService.isOwnedVlstreamCameraOrSubDevice(deviceId)) {
            throw new ServiceException("无权访问该设备运行档案", 403);
        }
        return R.data(deviceService.getDeviceRuntimeProfile(deviceId, true));
    }

    @SaCheckPermission(value = {"vls:iot:device:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PutMapping("/{deviceId}/bind-model")
    public R<?> bindModel(@PathVariable String deviceId, @RequestBody IotDeviceService.BindDeviceModelRequest body) {
        deviceService.bindDeviceModel(deviceId, body);
        return R.data(deviceService.getDeviceRuntimeProfile(deviceId, true));
    }

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list"}, mode = SaMode.OR)
    @GetMapping("/{deviceId}/sub-devices")
    public R<?> subDevices(@PathVariable String deviceId) {
        return R.data(deviceService.listSubDevices(deviceId));
    }

    @SaCheckPermission(value = {"vls:iot:device:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping
    public R<?> register(@RequestBody IotDevice body) {
        return R.data(deviceService.registerDevice(body));
    }

    @SaCheckPermission(value = {"vls:iot:device:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping("/{deviceId}/rotate-credentials")
    public R<?> rotateCredentials(@PathVariable String deviceId) {
        return R.data(deviceService.rotateCredentials(deviceId));
    }

    @SaCheckPermission(value = {"vls:iot:device:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping("/ensure-camera")
    public R<?> ensureCamera(@RequestBody EnsureCameraRequest body) {
        if (body == null) {
            return R.fail("参数不能为空");
        }
        return R.data(enrollment.ensureCameraDevice(
                body.getDeviceId(),
                body.getDeviceName(),
                body.getProtocol(),
                body.getWvpRowId(),
                body.getStreamUrl()));
    }

    @SaCheckPermission(value = {"vls:iot:device:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping("/{parentDeviceId}/sub-devices/{subDeviceId}/attach")
    public R<?> attachSubDevice(@PathVariable String parentDeviceId, @PathVariable String subDeviceId) {
        return R.data(deviceService.attachSubDevice(parentDeviceId, subDeviceId));
    }

    @SaCheckPermission(value = {"vls:iot:device:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping("/{subDeviceId}/detach")
    public R<?> detachSubDevice(@PathVariable String subDeviceId) {
        return R.data(deviceService.detachSubDevice(subDeviceId));
    }

    @SaCheckPermission(value = {"vls:iot:device:edit", "vls:iot:product:delete"}, mode = SaMode.OR)
    @DeleteMapping("/{deviceId}")
    public R<?> delete(@PathVariable String deviceId) {
        deviceService.deleteDevice(deviceId);
        return R.success("设备已删除");
    }

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list"}, mode = SaMode.OR)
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

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list"}, mode = SaMode.OR)
    @GetMapping("/{deviceId}/commands")
    public R<?> commands(@PathVariable String deviceId) {
        return R.data(commandService.listRecentCommands(deviceId));
    }

    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list",
        "vls:menu:vlstream:device"}, mode = SaMode.OR)
    @GetMapping("/{deviceId}/telemetry")
    public R<?> telemetry(@PathVariable String deviceId,
                          @RequestParam(required = false) String identifier,
                          @RequestParam(required = false) String from,
                          @RequestParam(required = false) String to,
                          @RequestParam(defaultValue = "100") int limit) {
        String tenantId = ProAuthContext.requireTenantId();
        boolean canReadIot = StpUtil.hasPermission("vls:iot:device:view")
            || StpUtil.hasPermission("vls:iot:device:list") || StpUtil.hasPermission("vls:iot:product:list");
        if (!canReadIot && !deviceService.isOwnedVlstreamCameraOrSubDevice(deviceId)) {
            throw new ServiceException("无权访问该设备历史遥测", 403);
        }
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

    @Data
    public static class EnsureCameraRequest {
        private String deviceId;
        private String deviceName;
        private String protocol;
        private String wvpRowId;
        private String streamUrl;
    }
}
