package com.ruoyi.vlstream.test.vlstream.gateway;

import cn.dev33.satoken.annotation.SaCheckLogin;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * ISUP / 大华独立协议网关管理与预览代理接口。
 */
@RestController
@RequestMapping("/vlsCameraGateway")
@SaCheckLogin
@RequiredArgsConstructor
public class VlsCameraGatewayController {

    private final VlsGatewayCameraService service;

    @GetMapping("/status")
    public R<Map<String, Object>> status() {
        return R.data(service.gatewayStatus());
    }

    @PostMapping("/adapters/{name}/restart")
    public R<?> restartAdapter(@PathVariable String name) {
        return R.data(service.restartAdapter(name));
    }

    @GetMapping("/catalog")
    public R<Map<String, Object>> catalog() {
        return R.data(service.catalog());
    }

    @GetMapping("/devices")
    public R<List<GatewayCamera>> list(
            @RequestParam(required = false) String protocol,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status) {
        return R.data(service.list(protocol, keyword, status));
    }

    @GetMapping("/devices/{id}")
    public R<GatewayCamera> detail(@PathVariable Long id) {
        return R.data(service.getMasked(id));
    }

    @PostMapping("/devices")
    public R<GatewayCamera> create(@RequestBody GatewayCamera req) {
        return R.data(service.create(req));
    }

    @PutMapping("/devices/{id}")
    public R<GatewayCamera> update(@PathVariable Long id, @RequestBody GatewayCamera req) {
        return R.data(service.update(id, req));
    }

    @PutMapping("/devices/{id}/location")
    public R<GatewayCamera> updateLocation(@PathVariable Long id, @RequestBody LocationReq req) {
        return R.data(service.updateLocation(id, req.getLongitude(), req.getLatitude(), req.getAddress()));
    }

    @DeleteMapping("/devices/{id}")
    public R<Boolean> delete(@PathVariable Long id) {
        service.delete(id);
        return R.data(true);
    }

    @PostMapping("/devices/{id}/live")
    public R<Map<String, Object>> live(@PathVariable Long id) {
        return R.data(service.openLive(id));
    }

    @PostMapping("/devices/{id}/stop")
    public R<Boolean> stop(@PathVariable Long id) {
        service.stopLive(id);
        return R.data(true);
    }

    @PostMapping("/devices/{id}/ptz")
    public R<?> ptz(@PathVariable Long id, @RequestBody PtzReq req) {
        return R.data(service.ptz(id, req.getChannel(), req.getAction(), req.getSpeed(), req.getStop()));
    }

    @PostMapping("/devices/{id}/snapshot")
    public ResponseEntity<byte[]> snapshot(@PathVariable Long id, @RequestBody(required = false) SnapshotReq req) {
        Integer ch = req == null ? null : req.getChannel();
        byte[] jpeg = service.snapshot(id, ch);
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .contentType(MediaType.IMAGE_JPEG)
                .body(jpeg);
    }

    @Data
    public static class LocationReq {
        private BigDecimal longitude;
        private BigDecimal latitude;
        private String address;
    }

    @Data
    public static class PtzReq {
        private Integer channel;
        private String action;
        private Integer speed;
        private Boolean stop;
    }

    @Data
    public static class SnapshotReq {
        private Integer channel;
    }
}
