package com.ruoyi.vlstream.pro.iot.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceFileService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.common.exception.ServiceException;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/vls/iot/products/{productId}/files")
@SaCheckLogin
@RequiredArgsConstructor
public class IotDeviceFileController {

    private final IotDeviceFileService fileService;
    private final IotProductService productService;
    private final IotDeviceService deviceService;

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping
    public R<?> list(@PathVariable String productId,
                     @RequestParam(required = false) String deviceId) {
        return R.data(fileService.listFiles(productId, deviceId));
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/page")
    public R<?> listPage(@PathVariable String productId,
                         @RequestParam(required = false) String deviceId,
                         @RequestParam(defaultValue = "1") int pageNum,
                         @RequestParam(defaultValue = "20") int pageSize) {
        return R.data(fileService.listFilesPage(productId, deviceId, pageNum, pageSize));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/upload")
    public R<?> upload(@PathVariable String productId,
                       @RequestPart("file") MultipartFile file,
                       @RequestParam(required = false) String deviceId,
                       @RequestParam(defaultValue = "false") boolean validateOnly,
                       @RequestParam(required = false) Integer maxSizeMb,
                       @RequestParam(required = false) String allowedExtensions,
                       @RequestParam(required = false) String expectedSha256) {
        return R.data(fileService.uploadOrValidate(productId, file, deviceId, validateOnly, maxSizeMb, allowedExtensions, expectedSha256));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/signed-upload-token")
    public R<?> issueSignedUploadToken(@PathVariable String productId,
                                       @RequestBody(required = false) SignedUploadTokenRequest body) {
        SignedUploadTokenRequest req = body == null ? new SignedUploadTokenRequest() : body;
        return R.data(fileService.issueSignedUploadToken(
                productId, req.getDeviceId(), req.getMaxSizeMb(), req.getAllowedExtensions(), req.getTtlSeconds()));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/simulate-mqtt-attachment")
    public R<?> simulateMqttAttachment(@PathVariable String productId,
                                       @RequestBody MqttAttachmentRequest body) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        if (body == null || StringUtils.isBlank(body.getBase64())) {
            throw new ServiceException("请提供附件 base64 内容", 400);
        }
        String devId = StringUtils.trimToNull(body.getDeviceId());
        if (devId != null) {
            if (!productId.equals(deviceService.requireOwnedDevice(devId, tenantId).getProductId())) {
                throw new ServiceException("所选设备不属于当前设备模型", 400);
            }
        }
        return R.data(fileService.ingestMqttAttachmentScoped(
                tenantId,
                productId,
                devId == null ? "product-test" : devId,
                StringUtils.defaultIfBlank(body.getEventIdentifier(), "event.attachment.test"),
                StringUtils.defaultIfBlank(body.getFileName(), "snapshot.png"),
                body.getContentType(),
                body.getBase64(),
                body.getExpectedSha256()));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @DeleteMapping("/{fileId}")
    public R<?> delete(@PathVariable String productId, @PathVariable String fileId) {
        fileService.deleteFile(productId, fileId);
        return R.success("文件记录已删除");
    }

    @Data
    public static class SignedUploadTokenRequest {
        private String deviceId;
        private Integer maxSizeMb;
        private String allowedExtensions;
        private Integer ttlSeconds;
    }

    @Data
    public static class MqttAttachmentRequest {
        private String deviceId;
        private String eventIdentifier;
        private String fileName;
        private String contentType;
        private String base64;
        private String expectedSha256;
    }
}
