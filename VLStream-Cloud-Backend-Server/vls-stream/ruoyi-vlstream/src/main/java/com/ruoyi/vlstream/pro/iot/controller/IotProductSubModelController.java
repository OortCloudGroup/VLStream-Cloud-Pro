package com.ruoyi.vlstream.pro.iot.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ruoyi.vlstream.pro.iot.service.IotProductSubModelService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/vls/iot/products/{productId}/sub-models")
@SaCheckLogin
@RequiredArgsConstructor
public class IotProductSubModelController {

    private final IotProductSubModelService subModelService;

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping
    public R<?> list(@PathVariable String productId) {
        return R.data(subModelService.listSubModels(productId));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping
    public R<?> attach(@PathVariable String productId, @RequestBody AttachSubModelRequest body) {
        return R.data(subModelService.attachSubModel(
            productId,
            body == null ? null : body.getSubProductId(),
            body == null ? null : body.getDisplayAlias()
        ));
    }

    @SaCheckPermission(value = {"vls:iot:product:add", "vls:iot:product:edit"}, mode = SaMode.AND)
    @PostMapping("/create")
    public R<?> createAndAttach(@PathVariable String productId,
                                @RequestBody IotProductSubModelService.CreateSubModelRequest body) {
        return R.data(subModelService.createAndAttachSubModel(productId, body));
    }

    @SaCheckPermission(value = {"vls:iot:product:add", "vls:iot:product:edit"}, mode = SaMode.AND)
    @PostMapping("/from-template/{templateId}")
    public ResponseEntity<?> cloneTemplateAndAttach(@PathVariable String productId,
                                       @PathVariable String templateId,
                                       @RequestBody(required = false) CloneSubTemplateRequest body) {
        String name = body == null ? null : body.getName();
        String alias = body == null ? null : body.getDisplayAlias();
        if (templateId.startsWith("plaza:")) {
            return IotPlazaCatalogController.respond(() -> subModelService.cloneTemplateAndAttachSubModel(productId, templateId, name, alias));
        }
        return ResponseEntity.ok(R.data(subModelService.cloneTemplateAndAttachSubModel(productId, templateId, name, alias)));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @DeleteMapping("/{subProductId}")
    public R<?> detach(@PathVariable String productId, @PathVariable String subProductId) {
        subModelService.detachSubModel(productId, subProductId);
        return R.success("已移除子设备模型关联");
    }

    @Data
    public static class AttachSubModelRequest {
        private String subProductId;
        private String displayAlias;
    }

    @Data
    public static class CloneSubTemplateRequest {
        private String name;
        private String displayAlias;
    }
}
