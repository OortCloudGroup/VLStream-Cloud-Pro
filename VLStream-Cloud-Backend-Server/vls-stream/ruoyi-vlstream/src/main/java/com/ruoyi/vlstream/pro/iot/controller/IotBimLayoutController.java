package com.ruoyi.vlstream.pro.iot.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ruoyi.vlstream.pro.iot.service.IotBimLayoutService;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/vls/iot/bim-layouts")
@SaCheckLogin
@RequiredArgsConstructor
public class IotBimLayoutController {

    private final IotBimLayoutService layoutService;

    @GetMapping("/{templateId}")
    @SaCheckPermission(value = {"vls:menu:video-square", "vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list"}, mode = SaMode.OR)
    public R<?> getLayout(@PathVariable String templateId) {
        return R.data(layoutService.getLayout(templateId));
    }

    @PutMapping("/{templateId}")
    @SaCheckPermission(value = {"vls:menu:video-square", "vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list"}, mode = SaMode.OR)
    public R<?> saveLayout(@PathVariable String templateId, @RequestBody IotBimLayoutService.BimLayoutSaveRequest body) {
        return R.data(layoutService.saveLayout(templateId, body));
    }

    @DeleteMapping("/{templateId}")
    @SaCheckPermission(value = {"vls:menu:video-square", "vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list"}, mode = SaMode.OR)
    public R<?> resetLayout(@PathVariable String templateId) {
        return R.data(layoutService.resetLayout(templateId));
    }
}
