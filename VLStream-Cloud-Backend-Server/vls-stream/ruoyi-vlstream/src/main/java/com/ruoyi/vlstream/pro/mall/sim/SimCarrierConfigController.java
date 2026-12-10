package com.ruoyi.vlstream.pro.mall.sim;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/vls/mall/traffic/carrier-config")
@SaCheckLogin
@SaCheckPermission("vls:mall:traffic")
@RequiredArgsConstructor
public class SimCarrierConfigController {
    private final SimCarrierConfigService service;

    @GetMapping
    public R<?> get() { return R.data(service.get()); }

    @PutMapping
    public R<?> save(@RequestBody VlsSimCarrierConfig input) { return R.data(service.save(input)); }

    @PostMapping("/test")
    public R<?> test(@RequestBody Map<String, Object> sample) { return R.data(service.testConfig(sample)); }
}
