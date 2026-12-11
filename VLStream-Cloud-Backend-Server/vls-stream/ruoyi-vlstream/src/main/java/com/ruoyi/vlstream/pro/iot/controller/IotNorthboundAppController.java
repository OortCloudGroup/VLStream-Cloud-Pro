package com.ruoyi.vlstream.pro.iot.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ruoyi.vlstream.pro.iot.service.IotNorthboundAppService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/vls/iot/northbound-apps")
@SaCheckLogin
@RequiredArgsConstructor
public class IotNorthboundAppController {

    private final IotNorthboundAppService appService;

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping
    public R<?> list(@RequestParam(required = false) String productId) {
        return R.data(appService.listApps(productId));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping
    public R<?> create(@RequestBody IotNorthboundAppService.AppUpsertRequest body) {
        return R.data(appService.createApp(body));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PutMapping("/{id}")
    public R<?> update(@PathVariable String id, @RequestBody IotNorthboundAppService.AppUpsertRequest body) {
        return R.data(appService.updateApp(id, body));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/{id}/subscriptions")
    public R<?> toggleSubscription(@PathVariable String id, @RequestBody SubscriptionRequest body) {
        if (body == null || body.getProductId() == null) {
            return R.fail("productId 不能为空");
        }
        boolean subscribed = body.getSubscribed() == null || body.getSubscribed();
        return R.data(appService.toggleProductSubscription(id, body.getProductId(), subscribed));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/{id}/rotate-secret")
    public R<?> rotateSecret(@PathVariable String id) {
        return R.data(appService.rotateSecret(id));
    }

    @SaCheckPermission(value = {"vls:iot:product:edit", "vls:iot:product:delete"}, mode = SaMode.OR)
    @DeleteMapping("/{id}")
    public R<?> delete(@PathVariable String id) {
        appService.deleteApp(id);
        return R.success("北向应用已删除");
    }

    @Data
    public static class SubscriptionRequest {
        private String productId;
        private Boolean subscribed;
    }
}
