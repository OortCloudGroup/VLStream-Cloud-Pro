package com.ruoyi.vlstream.pro.iot.notify;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/vls/iot/notification-channels")
@SaCheckLogin
@RequiredArgsConstructor
public class IotNotificationChannelController {
    private final IotAlertNotificationService service;

    @SaCheckPermission(value = {"vls:iot:linkage:list", "vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping
    public R<?> list() { return R.data(service.list()); }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping
    public R<?> save(@RequestBody IotNotificationChannel input) { return R.data(service.save(input)); }

    @SaCheckPermission("vls:iot:product:edit")
    @DeleteMapping("/{id}")
    public R<?> delete(@PathVariable String id) { service.delete(id); return R.success("Deleted"); }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/{id}/test")
    public R<?> test(@PathVariable String id) { return R.data(service.testChannel(id)); }
}
