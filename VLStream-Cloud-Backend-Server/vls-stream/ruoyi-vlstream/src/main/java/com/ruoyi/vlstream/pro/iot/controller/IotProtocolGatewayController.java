package com.ruoyi.vlstream.pro.iot.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.gateway.IotModbusCommandService;
import com.ruoyi.vlstream.pro.iot.gateway.IotProtocolGatewayService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@SaCheckLogin
@RequiredArgsConstructor
@RequestMapping("/vls/iot/gateways")
public class IotProtocolGatewayController {
    private final IotProtocolGatewayService gateways;

    // A Jackson diagnostic can include portions of the raw body before write-only fields are bound.
    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public R<Void> invalidBody() {
        return R.fail("网关请求格式无效，请检查字段类型");
    }

    @GetMapping
    @SaCheckPermission("vls:iot:product:list")
    public R<List<IotGatewayEndpoint>> list(@RequestParam String productId) { return R.data(gateways.list(productId)); }

    @PostMapping
    @SaCheckPermission("vls:iot:product:edit")
    public R<IotGatewayEndpoint> save(@RequestBody IotGatewayEndpoint input) { return R.data(gateways.save(input)); }

    @DeleteMapping("/{id}")
    @SaCheckPermission("vls:iot:product:edit")
    public R<Boolean> delete(@PathVariable String id) { gateways.delete(id); return R.data(true); }

    @PostMapping("/{id}/start")
    @SaCheckPermission("vls:iot:product:edit")
    public R<IotGatewayEndpoint> start(@PathVariable String id) { return R.data(gateways.start(id)); }

    @PostMapping("/{id}/stop")
    @SaCheckPermission("vls:iot:product:edit")
    public R<IotGatewayEndpoint> stop(@PathVariable String id) { return R.data(gateways.stop(id)); }

    @PostMapping("/{id}/poll-now")
    @SaCheckPermission("vls:iot:product:edit")
    public R<Map<String, Object>> poll(@PathVariable String id) { return R.data(gateways.pollNow(id)); }

    @PostMapping("/{id}/write")
    @SaCheckPermission(value = {"vls:iot:product:edit", "vls:iot:device:edit"}, mode = SaMode.AND)
    public R<IotDeviceCommandLog> write(@PathVariable String id, @RequestBody IotModbusCommandService.WriteRequest input) {
        return R.data(gateways.write(id, input));
    }

    @PostMapping("/{id}/simulate")
    @SaCheckPermission("vls:iot:product:edit")
    public R<Map<String, Object>> simulate(@PathVariable String id, @RequestBody Simulation input) {
        return R.data(gateways.simulate(id, input.getDeviceId(), input.getPayload(), input.getPayloadFormat()));
    }

    @Data
    public static class Simulation {
        private String deviceId;
        private Object payload;
        private String payloadFormat;
    }
}
