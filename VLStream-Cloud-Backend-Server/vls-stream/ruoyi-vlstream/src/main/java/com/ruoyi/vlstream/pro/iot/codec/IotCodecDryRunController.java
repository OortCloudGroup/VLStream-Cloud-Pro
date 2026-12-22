package com.ruoyi.vlstream.pro.iot.codec;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ruoyi.common.core.domain.R;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/vls/iot/products/{productId}/codecs")
@RequiredArgsConstructor
public class IotCodecDryRunController {
    private final IotProductService productService;
    private final IotSandboxCodecRunner runner;

    @Autowired(required = false)
    private IotSecurityGuard securityGuard;

    @PostMapping("/compile-lua")
    @SaCheckPermission("vls:iot:product:edit")
    public R<Map<String, Object>> compileLua(@PathVariable String productId, @RequestBody CompileLuaRequest request) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        String type = request.getCodecType() == null ? "TAG_RULE" : request.getCodecType().trim().toUpperCase(Locale.ROOT);
        String script = request.getScriptContent() == null ? "" : request.getScriptContent().trim();
        String mapping = request.getMappingJson();
        if (script.length() > IotSandboxCodecRunner.MAX_INPUT || (mapping != null && mapping.length() > IotSandboxCodecRunner.MAX_INPUT)) {
            throw new ServiceException("Codec definition too large", 400);
        }
        IotSecurityGuard guard = securityGuard != null ? securityGuard : new IotSecurityGuard();
        guard.validateCodecDefinition(type, "inline", script);
        if (mapping != null) {
            guard.validateCodecDefinition(type, "inline", mapping);
        }
        try {
            IotCodecLuaCompiler.CompiledCodec compiled;
            if ("TAG_RULE".equals(type) || "PROTO_TAG".equals(type)) {
                compiled = IotCodecLuaCompiler.compileTagRule(script, mapping);
            } else if ("JSONPATH".equals(type)) {
                compiled = IotCodecLuaCompiler.compileJsonPath(script, mapping);
            } else {
                throw new ServiceException("仅支持将 TAG_RULE 或 JSONPATH 编译为 Lua 脚本", 400);
            }
            Map<String, Object> payload = new LinkedHashMap<String, Object>();
            payload.put("luaScript", compiled.getLuaScript());
            payload.put("matchedTokens", compiled.getMatchedTokens());
            payload.put("sourceCodecType", type);
            return R.ok(payload);
        } catch (IllegalArgumentException ex) {
            throw new ServiceException(ex.getMessage(), 400);
        }
    }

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
    public static class CompileLuaRequest {
        private String codecType;
        private String scriptContent;
        private String mappingJson;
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
