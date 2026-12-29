package com.ruoyi.vlstream.test.vlstream.finetune;

import cn.dev33.satoken.annotation.SaCheckLogin;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 一键微调工作台 API（参考 VLStream-Cloud-V2 fine_tune.py）。
 */
@RestController
@RequestMapping("/vlsFineTune")
@SaCheckLogin
@RequiredArgsConstructor
public class VlsFineTuneController {

    private final VlsFineTuneService service;

    @GetMapping("/next-version")
    public R<Map<String, Object>> nextVersion(@RequestParam(required = false) Long algorithmId) {
        return R.data(service.nextVersion(algorithmId));
    }

    @GetMapping("/sessions")
    public R<List<FineTuneSession>> listSessions() {
        return R.data(service.listSessions());
    }

    @PostMapping("/sessions")
    public R<FineTuneSession> createSession(@RequestBody FineTuneSession req) {
        return R.data(service.createSession(req));
    }

    @GetMapping("/sessions/{id}")
    public R<Map<String, Object>> sessionDetail(@PathVariable Long id) {
        return R.data(service.getSessionDetail(id));
    }

    @DeleteMapping("/sessions/{id}/samples/{imageId}")
    public R<Boolean> removeSample(@PathVariable Long id, @PathVariable Long imageId) {
        return R.data(service.removeSample(id, imageId));
    }

    @PostMapping("/sessions/{id}/start")
    public R<Map<String, Object>> start(@PathVariable Long id, @RequestBody(required = false) StartReq req) {
        return R.data(service.startFineTune(id,
                req == null ? null : req.getNodeId(),
                req == null ? null : req.getEpochs()));
    }

    @Data
    public static class StartReq {
        private Long nodeId;
        private Integer epochs;
    }
}
