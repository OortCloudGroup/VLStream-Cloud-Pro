package com.ruoyi.vlstream.pro.iot.linkage;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/vls/iot/scene-linkages")
@SaCheckLogin
@RequiredArgsConstructor
public class IotSceneLinkageController {
    private final IotSceneLinkageService service;

    @SaCheckPermission("vls:iot:linkage:list")
    @GetMapping
    public R<?> list() { return R.data(service.list()); }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping
    public R<?> save(@RequestBody IotSceneLinkage input) { return R.data(service.save(input)); }

    @SaCheckPermission("vls:iot:product:edit")
    @DeleteMapping("/{id}")
    public R<?> delete(@PathVariable String id) { service.delete(id); return R.success("Deleted"); }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/{id}/test")
    public R<?> test(@PathVariable String id, @RequestBody Map<String, Object> sample) { return R.data(service.simulateTrigger(id, sample)); }

    @SaCheckPermission("vls:iot:linkage:list")
    @GetMapping("/logs")
    public R<?> logs(@RequestParam(required = false) String ruleId) { return R.data(service.logs(ruleId)); }
}
