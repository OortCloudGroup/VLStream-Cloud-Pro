package com.ruoyi.vlstream.pro.iot.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceFileService;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/vls/iot/products/{productId}/files")
@SaCheckLogin
@RequiredArgsConstructor
public class IotDeviceFileController {

    private final IotDeviceFileService fileService;

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping
    public R<?> list(@PathVariable String productId,
                     @RequestParam(required = false) String deviceId) {
        return R.data(fileService.listFiles(productId, deviceId));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/upload")
    public R<?> upload(@PathVariable String productId,
                       @RequestPart("file") MultipartFile file,
                       @RequestParam(required = false) String deviceId,
                       @RequestParam(defaultValue = "false") boolean validateOnly,
                       @RequestParam(required = false) Integer maxSizeMb,
                       @RequestParam(required = false) String allowedExtensions) {
        return R.data(fileService.uploadOrValidate(productId, file, deviceId, validateOnly, maxSizeMb, allowedExtensions));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @DeleteMapping("/{fileId}")
    public R<?> delete(@PathVariable String productId, @PathVariable String fileId) {
        fileService.deleteFile(productId, fileId);
        return R.success("文件记录已删除");
    }
}
