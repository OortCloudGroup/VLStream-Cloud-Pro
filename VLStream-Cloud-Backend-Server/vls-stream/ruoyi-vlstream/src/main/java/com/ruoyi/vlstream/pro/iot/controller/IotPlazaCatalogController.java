package com.ruoyi.vlstream.pro.iot.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ruoyi.vlstream.pro.iot.service.IotDeploymentCatalogService;
import com.ruoyi.common.exception.ServiceException;
import org.springframework.http.ResponseEntity;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/vls/iot/plaza/parsers")
@SaCheckLogin
@SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit", "vls:iot:product:add"}, mode = SaMode.OR)
@RequiredArgsConstructor
public class IotPlazaCatalogController {
    private final IotDeploymentCatalogService catalog;

    @GetMapping
    public ResponseEntity<?> list(@RequestParam(required = false) String keyword, @RequestParam(required = false) String protocol,
                     @RequestParam(required = false) String codecType, @RequestParam(required = false) String language,
                     @RequestParam(required = false) String direction, @RequestParam(required = false) String preferThingModelUid,
                     @RequestParam(required = false) String parserKind, @RequestParam(required = false) String verifyStatus,
                     @RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "10") int pageSize) {
        return respond(() -> catalog.listPublicParsers(keyword, protocol, codecType, language, direction,
            preferThingModelUid, parserKind, verifyStatus, pageNum, pageSize));
    }

    @GetMapping("/{uid}")
    public ResponseEntity<?> detail(@PathVariable String uid) {
        return respond(() -> catalog.getPublicParserDetail(uid));
    }

    static ResponseEntity<?> respond(Supplier<?> operation) {
        try {
            return ResponseEntity.ok(R.data(operation.get()));
        } catch (ServiceException error) {
            Integer code = error.getCode();
            if (code == null || (code != 400 && code != 404 && code != 502)) throw error;
            return ResponseEntity.status(code).body(com.ruoyi.common.core.domain.R.fail(code, error.getMessage()));
        }
    }
}
