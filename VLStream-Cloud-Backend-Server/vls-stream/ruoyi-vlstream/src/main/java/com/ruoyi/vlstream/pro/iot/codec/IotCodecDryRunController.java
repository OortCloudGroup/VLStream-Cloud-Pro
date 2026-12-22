package com.ruoyi.vlstream.pro.iot.codec;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ruoyi.common.core.domain.R;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

@RestController
@RequestMapping("/vls/iot/products/{productId}/codecs")
@RequiredArgsConstructor
public class IotCodecDryRunController {
    private final IotProductService productService;
    private final IotSandboxCodecRunner runner;

    @PostMapping("/dry-run")
    @SaCheckPermission("vls:iot:product:edit")
    public R<CodecExecutionResult> dryRun(@PathVariable String productId, @RequestBody DryRunRequest request) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        String input = request.getInput();
        if (input == null || input.length() > IotSandboxCodecRunner.MAX_INPUT * 3) throw new ServiceException("Invalid codec input size",400);
        String dir = request.getDirection() == null ? "DECODE" : request.getDirection().trim().toUpperCase(Locale.ROOT);
        boolean isEncode = "ENCODE".equals(dir) || "DOWNLINK".equals(dir);
        String defaultFormat = isEncode ? "JSON" : "HEX";
        String format = request.getInputFormat() == null ? defaultFormat : request.getInputFormat().trim().toUpperCase(Locale.ROOT);
        byte[] bytes; String text = null;
        switch (format) {
            case "HEX":
                try { bytes = IotSandboxCodecRunner.unhex(input); }
                catch (IllegalArgumentException invalid) { throw new ServiceException("Invalid HEX payload",400); }
                break;
            case "ASCII":
                if (!StandardCharsets.US_ASCII.newEncoder().canEncode(input)) throw new ServiceException("Invalid ASCII payload",400);
                bytes = input.getBytes(StandardCharsets.US_ASCII); text = input; break;
            case "JSON": bytes = input.getBytes(StandardCharsets.UTF_8); text = input; break;
            default: throw new ServiceException("Expected HEX, ASCII or JSON",400);
        }
        return R.ok(runner.execute(request.getCodecType(), request.getScriptContent(), request.getMappingJson(), bytes, text, dir));
    }

    @Data
    public static class DryRunRequest {
        private String codecType;
        private String scriptContent;
        private String mappingJson;
        private String direction;
        @com.fasterxml.jackson.annotation.JsonAlias("payloadFormat")
        private String inputFormat;
        @com.fasterxml.jackson.annotation.JsonAlias("payload")
        private String input;
    }
}
