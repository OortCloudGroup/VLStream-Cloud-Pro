package com.ruoyi.vlstream.test.vlstream.scene;

import cn.dev33.satoken.annotation.SaCheckLogin;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 端云协同场景治理排班接口。
 */
@RestController
@SaCheckLogin
@RequestMapping("/vlsSceneSchedule")
@RequiredArgsConstructor
public class VlsSceneScheduleController {

    private final SceneScheduleService service;

    @GetMapping("/rules")
    public R<List<SceneScheduleRule>> listRules(
            @RequestParam(required = false) String cameraKey,
            @RequestParam(required = false) String sceneId,
            @RequestParam(required = false) Boolean enabled) {
        return R.data(service.listRules(cameraKey, sceneId, enabled));
    }

    @PostMapping("/rules")
    public R<SceneScheduleRule> createRule(@RequestBody SceneScheduleRule req) {
        return R.data(service.createRule(req));
    }

    @PutMapping("/rules/{id}")
    public R<SceneScheduleRule> updateRule(@PathVariable Long id, @RequestBody SceneScheduleRule req) {
        return R.data(service.updateRule(id, req));
    }

    @PutMapping("/rules/{id}/enabled")
    public R<SceneScheduleRule> toggleEnabled(@PathVariable Long id, @RequestParam boolean enabled) {
        return R.data(service.toggleEnabled(id, enabled));
    }

    @DeleteMapping("/rules/{id}")
    public R<Boolean> deleteRule(@PathVariable Long id) {
        return R.data(service.deleteRule(id));
    }

    @PostMapping("/rules/check-conflict")
    public R<List<Map<String, Object>>> checkConflict(@RequestBody(required = false) List<SceneScheduleRule> rules) {
        return R.data(service.checkConflicts(rules));
    }

    @GetMapping("/cameras")
    public R<List<Map<String, Object>>> cameras() {
        return R.data(service.listCameras());
    }

    @PostMapping("/cameras/{cameraKey}/apply-now")
    public R<CameraScheduleState> applyNow(@PathVariable String cameraKey) {
        return R.data(service.applyNow(cameraKey));
    }

    @PostMapping("/templates/apply")
    public R<Map<String, Object>> applyTemplate(@RequestBody ApplyTemplateRequest req) {
        return R.data(service.applyTemplate(req.getSceneId(), req.getTargets(), req.getRules()));
    }

    @GetMapping("/active-map")
    public R<Map<String, Object>> activeMap() {
        return R.data(service.activeMap());
    }

    @Data
    public static class ApplyTemplateRequest {
        private String sceneId;
        private List<Map<String, Object>> targets;
        private List<SceneScheduleRule> rules;
    }
}
