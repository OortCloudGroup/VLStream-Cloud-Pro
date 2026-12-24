package com.ruoyi.vlstream.test.vlstream.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONNull;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.vlstream.test.vlstream.service.SmartRuleProtocolException;
import com.ruoyi.vlstream.test.vlstream.service.SmartRuleService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST facade exposing VLS-Protocol 1.14 (§4.11 aiBiz/smartRule) controls to the console.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/vls/smart-rules")
@SaCheckPermission("vls:menu:vlstream:device")
public class VlsSmartRuleController {
    private final SmartRuleService service;

    @GetMapping("/capabilities")
    public R<JSONObject> capabilities(@RequestParam String deviceId) {
        return R.data(service.getCapabilities(deviceId));
    }

    @GetMapping("/config")
    public R<JSONObject> config(@RequestParam String deviceId) {
        return R.data(service.getConfig(deviceId));
    }

    @PostMapping("/config")
    public R<JSONObject> saveConfig(@RequestBody String body) {
        JSONObject req = parseObject(body);
        String deviceId = req.getStr("deviceId");
        Integer revision = exactInteger(req, "revision");
        Object rawRules = req.get("rules");
        JSONArray rules = rawRules instanceof JSONArray ? (JSONArray) rawRules : null;
        return R.data(service.setConfig(deviceId, revision, rules));
    }

    @PostMapping("/reference")
    public R<JSONObject> captureReference(@RequestBody String body) {
        JSONObject req = parseObject(body);
        String deviceId = req.getStr("deviceId");
        String ruleId = req.containsKey("rule_id") ? req.getStr("rule_id") : req.getStr("ruleId");
        Integer revision = exactInteger(req, "revision");
        return R.data(service.captureReference(deviceId, ruleId, revision));
    }

    @GetMapping("/faces")
    public R<JSONObject> listFaces(@RequestParam String deviceId,
                                   @RequestParam(required = false) String ruleId,
                                   @RequestParam(value = "rule_id", required = false) String snakeRuleId) {
        String resolvedRuleId = StringUtils.isNotBlank(ruleId) ? ruleId : snakeRuleId;
        return R.data(service.listFaces(deviceId, resolvedRuleId));
    }

    @PostMapping("/faces/label")
    public R<JSONObject> labelFace(@RequestBody String body) {
        JSONObject req = parseObject(body);
        String deviceId = req.getStr("deviceId");
        String ruleId = req.containsKey("rule_id") ? req.getStr("rule_id") : req.getStr("ruleId");
        String id = req.getStr("id");
        String previous = req.containsKey("previous") && !(req.get("previous") instanceof JSONNull)
            ? asStringOrNull(req.get("previous")) : null;
        String name = req.containsKey("name") && !(req.get("name") instanceof JSONNull)
            ? asStringOrNull(req.get("name")) : null;
        Boolean enroll = optionalBoolean(req, "enroll");
        Boolean previousEnrolled = req.containsKey("previous_enrolled")
            ? optionalBoolean(req, "previous_enrolled")
            : optionalBoolean(req, "previousEnrolled");
        return R.data(service.labelFace(deviceId, ruleId, id, previous, name, enroll, previousEnrolled));
    }

    @ExceptionHandler(SmartRuleProtocolException.class)
    public R<JSONObject> handleProtocolError(SmartRuleProtocolException ex) {
        R<JSONObject> result = new R<>();
        result.setCode(ex.getProtocolCode());
        result.setSuccess(false);
        result.setMsg(ex.getMessage());
        result.setData(new JSONObject()
            .set("deviceCode", ex.getProtocolCode())
            .set("errCode", ex.getErrCode())
            .set("errDetail", ex.getErrDetail())
            .set("deviceMsg", ex.getDeviceMsg())
            .set("operate", ex.getOperate()));
        return result;
    }

    private static JSONObject parseObject(String body) {
        if (StringUtils.isBlank(body)) {
            throw SmartRuleProtocolException.validation(400, 4001, "请求体不能为空");
        }
        try {
            return JSONUtil.parseObj(body);
        } catch (RuntimeException ex) {
            throw SmartRuleProtocolException.validation(400, 4001, "请求体不是有效 JSON 对象");
        }
    }

    private static Integer exactInteger(JSONObject req, String key) {
        if (!req.containsKey(key) || req.get(key) == null || req.get(key) instanceof JSONNull) {
            return null;
        }
        Object raw = req.get(key);
        if (!(raw instanceof Number) || raw instanceof Boolean) {
            throw SmartRuleProtocolException.validation(400, 4001, key + " 必须为整数");
        }
        double d = ((Number) raw).doubleValue();
        if (!Double.isFinite(d) || Math.floor(d) != d || d < Integer.MIN_VALUE || d > Integer.MAX_VALUE) {
            throw SmartRuleProtocolException.validation(400, 4001, key + " 必须为整数");
        }
        return (int) d;
    }

    private static String asStringOrNull(Object raw) {
        if (raw == null || raw instanceof JSONNull) {
            return null;
        }
        if (!(raw instanceof String)) {
            throw SmartRuleProtocolException.validation(400, 4008, "姓名字段必须为字符串");
        }
        return (String) raw;
    }

    private static Boolean optionalBoolean(JSONObject req, String key) {
        if (!req.containsKey(key) || req.get(key) == null || req.get(key) instanceof JSONNull) {
            return null;
        }
        Object raw = req.get(key);
        if (!(raw instanceof Boolean)) {
            throw SmartRuleProtocolException.validation(400, 4008, key + " 必须为布尔值");
        }
        return (Boolean) raw;
    }
}
