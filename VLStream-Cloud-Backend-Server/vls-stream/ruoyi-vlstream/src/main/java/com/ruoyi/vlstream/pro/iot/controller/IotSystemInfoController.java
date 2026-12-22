package com.ruoyi.vlstream.pro.iot.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ruoyi.common.core.domain.R;
import com.ruoyi.vlstream.pro.iot.store.DelegatingIotTelemetryStore;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/vls/iot/system")
@RequiredArgsConstructor
public class IotSystemInfoController {
    private final DelegatingIotTelemetryStore delegatingStore;

    @GetMapping("/telemetry-store")
    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit", "vls:iot:device:list", "vls:iot:device:edit", "vls:menu:vlstream:device"}, mode = SaMode.OR)
    public R<Map<String,Object>> telemetryStore() {
        return R.ok(delegatingStore.getStoreStatus());
    }
}
