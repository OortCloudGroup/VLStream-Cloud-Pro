package com.ruoyi.vlstream.pro.iot.observation;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import cn.dev33.satoken.stp.StpUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.ruoyi.vlstream.pro.iot.observation.CameraReport.*;

@RestController
@RequestMapping("/vls/iot/observations")
@SaCheckLogin
@RequiredArgsConstructor
public class ObservationController {
    private final ObservationBindings bindings;
    private final ObservationRepository repository;
    private final IotDeviceService devices;
    private final ObservationService service;

    /** Only echo matching IDs submitted by the signed-in catalog client. No registration details. */
    @PostMapping("/media-policy")
    public R<?> policy(@RequestBody List<String> ids) {
        String tenant = ProAuthContext.requireTenantId();
        if (ids.size() > 2000) throw new ServiceException("设备数量过多", 400);
        List<String> result = new ArrayList<>();
        for (ObservationBindings.Camera c : bindings.getCameras()) {
            if (!c.isDataOnly() || !tenant.equals(c.getTenantId())) continue;
            if (ids.contains(c.getDeviceId())) result.add(c.getDeviceId());
            // The row key has a reserved prefix outside the business device ID alphabet.
            String rowKey = "row#" + c.getWvpRowId();
            if (ids.contains(rowKey)) result.add(rowKey);
        }
        return R.data(result);
    }

    @GetMapping("/{device}/latest")
    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list",
        "vls:menu:vlstream:device"}, mode = SaMode.OR)
    public R<?> latest(@PathVariable String device) {
        ObservationScope s = readScope(device);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("online", s.online());
        result.put("serverMs", System.currentTimeMillis());
        result.put("settings", repository.settings(s));
        result.put("editable", StpUtil.hasPermission("vls:iot:product:edit") && StpUtil.hasPermission("vls:iot:device:edit"));
        result.put("flowTimeoutSeconds", s.binding.getFlowTimeoutSeconds());
        result.put("snapshotOnly", s.binding.isSnapshotOnly());
        Map<String, Object> flows = new LinkedHashMap<>();
        if (s.parent().equals(s.instance())) {
            for (String rule : s.binding.getFlowRules()) flows.put(rule, repository.latest(s, FLOW, rule));
        }
        result.put("flowRules", flows.keySet());
        result.put("flows", flows);
        result.put("level", repository.latest(s, LEVEL, ""));
        result.put("doa", repository.latest(s, DOA, ""));
        result.put("sound", repository.latest(s, SOUND, ""));
        return R.data(result);
    }

    @GetMapping("/{device}/history")
    @SaCheckPermission(value = {"vls:iot:device:view", "vls:iot:device:list", "vls:iot:product:list",
        "vls:menu:vlstream:device"}, mode = SaMode.OR)
    public R<?> history(@PathVariable String device, @RequestParam String kind,
                        @RequestParam(defaultValue = "0") long from, @RequestParam(defaultValue = "9223372036854775807") long to,
                        @RequestParam(required = false) String category, @RequestParam(required = false) String rule,
                        @RequestParam(defaultValue = "100") int limit, @RequestParam(defaultValue = "0") int offset) {
        if (!Arrays.asList(FLOW, LEVEL, DOA, SOUND).contains(kind) || from < 0 || to <= from || limit < 1
                || limit > 500 || offset < 0 || StringUtils.length(category) > 64 || StringUtils.length(rule) > 128) {
            throw new ServiceException("观测查询参数无效", 400);
        }
        return R.data(repository.history(readScope(device), kind, category, rule, from, to, limit, offset));
    }

    @PutMapping("/{device}/settings")
    @SaCheckPermission({"vls:iot:product:edit", "vls:iot:device:edit"})
    public R<?> save(@PathVariable String device, @RequestBody ObjectNode settings) {
        return R.data(service.saveSettings(ProAuthContext.requireTenantId(), device, settings));
    }

    private ObservationScope readScope(String device) {
        if (!StpUtil.hasPermission("vls:iot:device:view") && !StpUtil.hasPermission("vls:iot:device:list")
                && !StpUtil.hasPermission("vls:iot:product:list") && !devices.isOwnedVlstreamCameraOrSubDevice(device)) {
            throw ObservationRepository.denied();
        }
        return repository.forUser(ProAuthContext.requireTenantId(), device, false);
    }
}
