package com.ruoyi.vlstream.pro.iot.controller;

import com.ruoyi.common.exception.ServiceException;
import org.springframework.http.ResponseEntity;
import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaIgnore;
import cn.dev33.satoken.annotation.SaMode;
import com.ruoyi.vlstream.pro.iot.adapter.WvpVideoTraitAdapter;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotVideoRestreamTask;
import com.ruoyi.vlstream.pro.iot.service.IotAiCopywritingService;
import com.ruoyi.vlstream.pro.iot.service.IotAiTslGeneratorService;
import com.ruoyi.vlstream.pro.iot.service.IotProductMediaService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springblade.core.tool.api.R;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/vls/iot/products")
@SaCheckLogin
@RequiredArgsConstructor
public class IotProductController {

    private final IotProductService productService;
    private final WvpVideoTraitAdapter videoTraitAdapter;
    private final IotAiCopywritingService aiCopywritingService;
    private final IotAiTslGeneratorService aiTslGeneratorService;
    private final IotProductMediaService productMediaService;

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit", "vls:iot:device:list", "vls:iot:device:edit"}, mode = SaMode.OR)
    @GetMapping
    public R<?> list(@RequestParam(required = false) String keyword,
                     @RequestParam(required = false) String nodeType,
                     @RequestParam(required = false) String nodeScope) {
        return R.data(productService.listProducts(keyword, nodeType, nodeScope));
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:add"}, mode = SaMode.OR)
    @GetMapping("/templates")
    public R<?> templates(@RequestParam(required = false) String nodeScope) {
        return R.data(productService.listTemplates(nodeScope));
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:add"}, mode = SaMode.OR)
    @GetMapping("/templates/page")
    public ResponseEntity<?> templatePage(@RequestParam(required = false) String keyword,
                             @RequestParam(required = false) String category,
                             @RequestParam(required = false) String protocolType,
                             @RequestParam(defaultValue = "false") boolean mappedOnly,
                             @RequestParam(defaultValue = "PLAZA") String source,
                             @RequestParam(required = false) String nodeScope,
                             @RequestParam(defaultValue = "1") int pageNum,
                             @RequestParam(defaultValue = "12") int pageSize) {
        return IotPlazaCatalogController.respond(() -> productService.pageTemplates(keyword, category, protocolType,
            pageNum, pageSize, mappedOnly, nodeScope, source));
    }

    @SaCheckPermission(value = {"vls:iot:product:edit", "vls:iot:product:add"}, mode = SaMode.OR)
    @PostMapping("/media/upload")
    public R<?> uploadMedia(@RequestParam("type") String type,
                            @RequestPart("file") MultipartFile file) {
        return R.data(productMediaService.uploadProductMedia(type, file));
    }

    @SaIgnore
    @GetMapping("/media/view")
    public ResponseEntity<byte[]> viewMedia(@RequestParam("ref") String ref,
                                            @RequestParam("exp") long exp,
                                            @RequestParam("sig") String sig) {
        IotProductMediaService.MediaPayload payload = productMediaService.loadSignedMedia(ref, exp, sig);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(payload.getContentType()))
                .cacheControl(CacheControl.maxAge(1800, TimeUnit.SECONDS).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .body(payload.getBytes());
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit", "vls:iot:device:list", "vls:iot:device:edit"}, mode = SaMode.OR)
    @GetMapping("/{id}")
    public R<?> detail(@PathVariable String id) {
        return R.data(productService.getProduct(id));
    }

    @SaCheckPermission("vls:iot:product:add")
    @PostMapping
    public R<?> create(@RequestBody CreateProductRequest body) {
        if (body != null && "SUB_DEVICE".equalsIgnoreCase(StringUtils.trimToEmpty(body.getNodeType()))) {
            throw new ServiceException("子设备不能单独创建为顶级设备模型，请在主设备编辑页通过「添加子设备」创建", 400);
        }
        IotProduct p = new IotProduct();
        if (body != null) {
            p.setName(body.getName());
            p.setProductKey(body.getProductKey());
            p.setVendor(body.getVendor());
            p.setCategory(body.getCategory());
            p.setSerialParams(body.getSerialParams());
            p.setNodeType(body.getNodeType());
            p.setProtocolType(body.getProtocolType());
            p.setDataFormat(body.getDataFormat());
            p.setTraitCodesJson(body.getTraitCodesJson());
            p.setIconUrl(body.getIconUrl());
            p.setCoverImagesJson(body.getCoverImagesJson());
            p.setDescription(body.getDescription());
            p.setDetailHtml(body.getDetailHtml());
        }
        return R.data(productService.createProduct(p, body == null ? null : body.getTslJson()));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PutMapping("/{id}")
    public R<?> update(@PathVariable String id, @RequestBody IotProduct body) {
        return R.data(productService.updateProduct(id, body));
    }

    @SaCheckPermission("vls:iot:product:delete")
    @DeleteMapping("/{id}")
    public R<?> delete(@PathVariable String id) {
        productService.deleteProduct(id);
        return R.success("设备模型已删除");
    }

    @SaCheckPermission(value = {"vls:iot:product:add", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping("/ai/generate-description")
    public R<?> generateDescription(@RequestBody IotAiCopywritingService.GenerateDescriptionRequest body) {
        return R.data(aiCopywritingService.generateModelDescription(body));
    }

    @SaCheckPermission(value = {"vls:iot:product:add", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping("/ai/recommend-icon")
    public R<?> recommendIcon(@RequestBody IotAiCopywritingService.RecommendIconRequest body) {
        return R.data(aiCopywritingService.recommendModelIcon(body));
    }

    @SaCheckPermission(value = {"vls:iot:product:add", "vls:iot:product:edit"}, mode = SaMode.OR)
    @PostMapping("/ai/generate-tsl")
    public R<?> generateTsl(@RequestBody IotAiTslGeneratorService.GenerateTslRequest body) {
        return R.data(aiTslGeneratorService.generateTsl(body));
    }

    @SaCheckPermission("vls:iot:product:add")
    @PostMapping("/from-template/{templateId}")
    public ResponseEntity<?> cloneFromTemplate(@PathVariable String templateId,
                                  @RequestBody(required = false) CloneTemplateRequest body) {
        String name = body == null ? null : body.getName();
        if (templateId.startsWith("plaza:")) {
            return IotPlazaCatalogController.respond(() -> productService.cloneFromTemplate(templateId, name));
        }
        return ResponseEntity.ok(R.data(productService.cloneFromTemplate(templateId, name)));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/{id}/save-as-template")
    public R<?> saveAsTemplate(@PathVariable String id,
                               @RequestParam(required = false) String versionSource) {
        return R.data(productService.saveAsTemplate(id, versionSource));
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit", "vls:iot:device:view", "vls:iot:device:list", "vls:iot:device:edit"}, mode = SaMode.OR)
    @GetMapping("/{id}/tsl")
    public R<?> getTsl(@PathVariable String id) {
        return R.data(productService.getTslOverview(id));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PutMapping("/{id}/tsl")
    public R<?> saveTsl(@PathVariable String id, @RequestBody SaveTslRequest body) {
        return R.data(productService.saveTsl(id, body.getTslJson(), body.getTraitCodes(), body.getProduct(), false));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/{id}/tsl/publish")
    public R<?> publishTsl(@PathVariable String id, @RequestBody(required = false) SaveTslRequest body) {
        return R.data(body == null ? productService.publishTsl(id)
            : productService.saveTsl(id, body.getTslJson(), body.getTraitCodes(), body.getProduct(), true));
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/{id}/doc")
    public R<?> integrationDoc(@PathVariable String id,
                               @RequestParam(required = false) String protocolType) {
        return R.data(productService.generateIntegrationDoc(id, protocolType));
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/{id}/video-integration")
    public R<?> videoIntegration(@PathVariable String id) {
        return R.data(videoTraitAdapter.getVideoIntegrationOverview(id));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/{id}/restreams")
    public R<?> createRestream(@PathVariable String id, @RequestBody IotVideoRestreamTask body) {
        return R.data(videoTraitAdapter.createRestreamTask(id, body));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PutMapping("/{id}/restreams/{taskId}")
    public R<?> updateRestream(@PathVariable String id, @PathVariable String taskId, @RequestBody IotVideoRestreamTask body) {
        return R.data(videoTraitAdapter.updateRestreamTask(id, taskId, body));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/{id}/restreams/{taskId}/start")
    public ResponseEntity<?> startRestream(@PathVariable String id, @PathVariable String taskId) {
        try {
            return ResponseEntity.ok(R.data(videoTraitAdapter.startRestreamTask(id, taskId)));
        } catch (ServiceException error) {
            if (!Integer.valueOf(400).equals(error.getCode())) throw error;
            return ResponseEntity.badRequest().body(com.ruoyi.common.core.domain.R.fail(400, error.getMessage()));
        }
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/{id}/restreams/{taskId}/stop")
    public R<?> stopRestream(@PathVariable String id, @PathVariable String taskId) {
        return R.data(videoTraitAdapter.stopRestreamTask(id, taskId));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/{id}/restreams/{taskId}/sync")
    public R<?> syncRestream(@PathVariable String id, @PathVariable String taskId) {
        return R.data(videoTraitAdapter.syncRestreamStatus(id, taskId));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @DeleteMapping("/{id}/restreams/{taskId}")
    public R<?> deleteRestream(@PathVariable String id, @PathVariable String taskId) {
        videoTraitAdapter.deleteRestreamTask(id, taskId);
        return R.success("转推任务已删除");
    }

    @Data
    public static class CreateProductRequest {
        private String name;
        private String productKey;
        private String vendor;
        private String category;
        private String serialParams;
        private String nodeType;
        private String protocolType;
        private String dataFormat;
        private String traitCodesJson;
        private String iconUrl;
        private String coverImagesJson;
        private String description;
        private String detailHtml;
        private String tslJson;
    }

    @Data
    public static class CloneTemplateRequest {
        private String name;
    }

    @Data
    public static class SaveTslRequest {
        private IotProduct product;
        private String tslJson;
        private List<String> traitCodes;
    }
}
