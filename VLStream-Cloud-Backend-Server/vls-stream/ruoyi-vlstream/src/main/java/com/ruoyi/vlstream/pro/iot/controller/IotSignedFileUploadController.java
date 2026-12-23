package com.ruoyi.vlstream.pro.iot.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceFileService;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Public HMAC-signed direct file upload endpoint for IoT devices using issued upload tokens.
 */
@RestController
@RequestMapping("/vls/iot/files")
@RequiredArgsConstructor
public class IotSignedFileUploadController {

    private final IotDeviceFileService fileService;

    @SaIgnore
    @PostMapping("/signed-upload")
    public R<?> signedUpload(@RequestParam("token") String token,
                             @RequestParam("sig") String sig,
                             @RequestPart("file") MultipartFile file,
                             @RequestParam(value = "expectedSha256", required = false) String expectedSha256) {
        return R.data(fileService.handleSignedUpload(token, sig, file, expectedSha256));
    }
}
