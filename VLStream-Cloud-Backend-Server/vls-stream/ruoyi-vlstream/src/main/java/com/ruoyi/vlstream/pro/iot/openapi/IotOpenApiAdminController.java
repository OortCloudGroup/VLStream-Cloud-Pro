package com.ruoyi.vlstream.pro.iot.openapi;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/vls/iot/open-apps")
@SaCheckLogin
@RequiredArgsConstructor
public class IotOpenApiAdminController {
    private final IotOpenApiService service;

    @SaCheckPermission(value = {"vls:iot:openapi:list", "vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping public R<?> list() { return R.data(service.listApps()); }

    @SaCheckPermission(value = {"vls:iot:openapi:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping public ResponseEntity<?> create(@RequestBody IotOpenApiService.CreateAppRequest request) {
        return privateResponse(service.createApp(request));
    }

    @SaCheckPermission(value = {"vls:iot:openapi:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PutMapping("/{id}") public R<?> update(@PathVariable("id") String id, @RequestBody IotOpenApiService.UpdateAppRequest request) {
        return R.data(service.updateApp(id, request));
    }

    @SaCheckPermission(value = {"vls:iot:openapi:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping("/{id}/subscriptions")
    public R<?> toggleSubscription(@PathVariable("id") String id, @RequestBody SubscriptionRequest body) {
        if (body == null || body.productId == null) {
            return R.fail("productId 不能为空");
        }
        return R.data(service.toggleProductSubscription(id, body.productId, body.subscribed == null || body.subscribed));
    }

    public static class SubscriptionRequest {
        public String productId;
        public Boolean subscribed;
    }

    @SaCheckPermission(value = {"vls:iot:openapi:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping("/{id}/rotate-secret") public ResponseEntity<?> rotate(@PathVariable("id") String id) {
        return privateResponse(service.rotateSecret(id));
    }

    @SaCheckPermission(value = {"vls:iot:openapi:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @DeleteMapping("/{id}") public R<?> delete(@PathVariable("id") String id) {
        service.deleteApp(id);
        return R.success();
    }

    @SaCheckPermission(value = {"vls:iot:openapi:list", "vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/audit-logs") public R<?> audit(@RequestParam(value = "appKey", required = false) String appKey,
                                                @RequestParam(value = "limit", defaultValue = "100") int limit) {
        return R.data(service.listAuditLogs(appKey, limit));
    }

    @SaCheckPermission(value = {"vls:iot:openapi:edit", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping("/{id}/live-test") public ResponseEntity<?> test(@PathVariable("id") String id, @RequestBody IotOpenApiService.LiveTestRequest request) {
        return privateResponse(service.executeLiveSelfTest(id, request));
    }

    private ResponseEntity<?> privateResponse(Object result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(R.data(result));
    }
}
