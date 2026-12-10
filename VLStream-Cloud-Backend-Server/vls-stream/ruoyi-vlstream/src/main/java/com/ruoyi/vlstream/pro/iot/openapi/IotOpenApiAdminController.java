package com.ruoyi.vlstream.pro.iot.openapi;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/vls/iot/open-apps")
@SaCheckPermission("vls:iot:openapi:list")
@RequiredArgsConstructor
public class IotOpenApiAdminController {
    private final IotOpenApiService service;

    @GetMapping public R<?> list() { return R.data(service.listApps()); }

    @PostMapping public ResponseEntity<?> create(@RequestBody IotOpenApiService.CreateAppRequest request) {
        return privateResponse(service.createApp(request));
    }

    @PutMapping("/{id}") public R<?> update(@PathVariable("id") String id, @RequestBody IotOpenApiService.UpdateAppRequest request) {
        return R.data(service.updateApp(id, request));
    }

    @PostMapping("/{id}/rotate-secret") public ResponseEntity<?> rotate(@PathVariable("id") String id) {
        return privateResponse(service.rotateSecret(id));
    }

    @DeleteMapping("/{id}") public R<?> delete(@PathVariable("id") String id) {
        service.deleteApp(id);
        return R.success();
    }

    @GetMapping("/audit-logs") public R<?> audit(@RequestParam(value = "appKey", required = false) String appKey,
                                                @RequestParam(value = "limit", defaultValue = "100") int limit) {
        return R.data(service.listAuditLogs(appKey, limit));
    }

    @PostMapping("/{id}/live-test") public ResponseEntity<?> test(@PathVariable("id") String id, @RequestBody IotOpenApiService.LiveTestRequest request) {
        return privateResponse(service.executeLiveSelfTest(id, request));
    }

    private ResponseEntity<?> privateResponse(Object result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(R.data(result));
    }
}
