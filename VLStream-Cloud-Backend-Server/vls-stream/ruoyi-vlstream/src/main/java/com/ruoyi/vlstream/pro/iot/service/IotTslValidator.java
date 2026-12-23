package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.common.exception.ServiceException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Validates Thing Specification Language (TSL) schemas and runtime property/event/service payloads.
 */
@Component
public class IotTslValidator {

    private static final Set<String> VALID_DATA_TYPES = new HashSet<String>(Arrays.asList(
            "INT", "INT32", "INT64", "LONG", "FLOAT", "FLOAT32", "DOUBLE", "FLOAT64", "NUMERIC",
            "STRING", "BOOL", "BOOLEAN", "ENUM", "JSON", "OBJECT", "STRUCT", "ARRAY", "DATE", "TIMESTAMP", "BYTES"
    ));
    private static final Set<String> INT_TYPES = new HashSet<>(Arrays.asList("INT", "INT32", "INT64", "LONG"));
    private static final Set<String> NUMERIC_TYPES = new HashSet<>(Arrays.asList(
            "INT", "INT32", "INT64", "LONG", "FLOAT", "FLOAT32", "DOUBLE", "FLOAT64", "NUMERIC"
    ));
    private static final Set<String> VIEW_KEYS = new HashSet<>(Arrays.asList(
            "detail", "telemetry", "shadow", "control", "alarms", "av"
    ));
    private static final Set<String> DETAIL_BASE_FIELDS = new HashSet<>(Arrays.asList(
            "deviceName", "deviceId", "deviceModel", "online", "ipAddr", "firmwareVersion",
            "bootTime", "onlineDuration", "lastHeartbeatTime", "capabilities", "location"
    ));

    JSONObject parseTsl(String rawTslJson) {
        JSONObject root;
        try {
            root = StringUtils.isBlank(rawTslJson) ? new JSONObject() : JSONUtil.parseObj(rawTslJson);
        } catch (Exception ex) {
            throw new ServiceException("TSL JSON 格式不合法", 400);
        }
        for (String section : Arrays.asList("properties", "events", "services")) {
            if (!root.containsKey(section)) {
                root.set(section, new JSONArray());
            }
            if (!(root.get(section) instanceof JSONArray)) {
                throw new ServiceException("物模型 " + section + " 必须是数组", 400);
            }
            for (Object definition : root.getJSONArray(section)) {
                if (!(definition instanceof JSONObject)) {
                    throw new ServiceException("物模型 " + section + " 中的定义必须是对象", 400);
                }
            }
        }
        return root;
    }

    public JSONObject normalizeAndValidateTsl(String rawTslJson) {
        return validateSchema(parseTsl(rawTslJson));
    }

    JSONObject validateSchema(JSONObject root) {
        JSONArray properties = root.getJSONArray("properties");
        JSONArray events = root.getJSONArray("events");
        JSONArray services = root.getJSONArray("services");

        Set<String> propIds = new HashSet<String>();
        for (int i = 0; i < properties.size(); i++) {
            JSONObject prop = properties.getJSONObject(i);
            String id = requireIdentifier(prop, "属性");
            if (!propIds.add(id)) {
                throw new ServiceException("存在重复的属性标识: " + id, 400);
            }
            String dataType = StringUtils.upperCase(StringUtils.trimToEmpty(prop.getStr("dataType")));
            if ("NUMUIC".equals(dataType)) {
                throw new ServiceException("字段类型 NUMUIC 为非法拼写，请使用 NUMERIC / DOUBLE / INT", 400);
            }
            if (!VALID_DATA_TYPES.contains(dataType)) {
                throw new ServiceException("不支持的属性类型 " + dataType + " (" + id + ")", 400);
            }
            prop.set("dataType", dataType);
            String accessMode = StringUtils.lowerCase(StringUtils.defaultIfBlank(prop.getStr("accessMode"), "r"));
            if (!"r".equals(accessMode) && !"rw".equals(accessMode)) {
                throw new ServiceException("属性 accessMode 仅允许 r 或 rw (" + id + ")", 400);
            }
            prop.set("accessMode", accessMode);
            if (!(prop.get("specs") instanceof JSONObject)) {
                prop.set("specs", new JSONObject());
            }
            if (NUMERIC_TYPES.contains(dataType)) {
                JSONObject specs = prop.getJSONObject("specs");
                Double min = numericBound(specs, "min", id);
                Double max = numericBound(specs, "max", id);
                if (min != null && max != null && min > max) {
                    throw new ServiceException("属性 " + id + " 的最小值不能大于最大值", 400);
                }
            }
        }

        Set<String> eventIds = new HashSet<String>();
        for (int i = 0; i < events.size(); i++) {
            JSONObject evt = events.getJSONObject(i);
            String id = requireIdentifier(evt, "事件");
            if (!eventIds.add(id)) {
                throw new ServiceException("存在重复的事件标识: " + id, 400);
            }
            if (StringUtils.isBlank(evt.getStr("level"))) {
                evt.set("level", "info");
            }
            ensureArray(evt, "outputParams");
        }

        Set<String> serviceIds = new HashSet<String>();
        for (int i = 0; i < services.size(); i++) {
            JSONObject svc = services.getJSONObject(i);
            String id = requireIdentifier(svc, "服务");
            if (!serviceIds.add(id)) {
                throw new ServiceException("存在重复的服务标识: " + id, 400);
            }
            String callType = StringUtils.lowerCase(StringUtils.defaultIfBlank(svc.getStr("callType"), "sync"));
            if (!"sync".equals(callType) && !"async".equals(callType)) {
                throw new ServiceException("服务 callType 仅允许 sync 或 async (" + id + ")", 400);
            }
            svc.set("callType", callType);
            ensureArray(svc, "inputParams");
            ensureArray(svc, "outputParams");
        }

        JSONObject normalized = new JSONObject();
        normalized.set("properties", properties);
        normalized.set("events", events);
        normalized.set("services", services);
        if (root.containsKey("viewConfig")) {
            normalized.set("viewConfig", validateViewConfig(root.get("viewConfig"), propIds));
        }
        return normalized;
    }

    private static Double numericBound(JSONObject specs, String key, String identifier) {
        String raw = specs.getStr(key);
        if (StringUtils.isBlank(raw)) return null;
        Double bound = specs.getDouble(key);
        if (bound == null || !Double.isFinite(bound)) {
            throw new ServiceException("属性 " + identifier + " 的 " + key + " 必须是有效数值", 400);
        }
        return bound;
    }

    private static JSONObject validateViewConfig(Object value, Set<String> propertyIds) {
        if (!(value instanceof JSONObject)) {
            throw new ServiceException("界面配置必须是对象", 400);
        }
        JSONObject input = (JSONObject) value;
        JSONObject config = new JSONObject();
        if (input.containsKey("defaultViewKeys")) {
            config.set("defaultViewKeys", checkedSelection(input.get("defaultViewKeys"), VIEW_KEYS, "默认界面"));
        }
        // Missing detail keeps the legacy layout. An explicit empty selection must survive publication.
        if (input.containsKey("detail")) {
            if (!(input.get("detail") instanceof JSONObject)) {
                throw new ServiceException("设备详情配置必须是对象", 400);
            }
            JSONObject detail = input.getJSONObject("detail");
            JSONObject selection = new JSONObject();
            selection.set("baseFields", checkedSelection(detail.get("baseFields"), DETAIL_BASE_FIELDS, "基本信息"));
            selection.set("properties", checkedSelection(detail.get("properties"), propertyIds, "物模型属性"));
            config.set("detail", selection);
        }
        return config;
    }

    private static JSONArray checkedSelection(Object value, Set<String> allowed, String label) {
        if (!(value instanceof JSONArray)) {
            throw new ServiceException(label + "选择必须是数组", 400);
        }
        JSONArray keys = (JSONArray) value;
        Set<String> seen = new HashSet<>();
        for (Object key : keys) {
            if (!(key instanceof String) || !allowed.contains(key) || !seen.add((String) key)) {
                throw new ServiceException(label + "存在无效或重复的选项", 400);
            }
        }
        return keys;
    }

    public Map<String, JSONObject> indexProperties(String tslJson) {
        Map<String, JSONObject> map = new HashMap<String, JSONObject>();
        if (StringUtils.isBlank(tslJson)) {
            return map;
        }
        JSONObject root = JSONUtil.parseObj(tslJson);
        JSONArray props = root.getJSONArray("properties");
        if (props != null) {
            for (int i = 0; i < props.size(); i++) {
                JSONObject p = props.getJSONObject(i);
                if (p != null && StringUtils.isNotBlank(p.getStr("identifier"))) {
                    map.put(p.getStr("identifier"), p);
                }
            }
        }
        return map;
    }

    public Map<String, JSONObject> indexEvents(String tslJson) {
        Map<String, JSONObject> map = new HashMap<String, JSONObject>();
        if (StringUtils.isBlank(tslJson)) {
            return map;
        }
        JSONObject root = JSONUtil.parseObj(tslJson);
        JSONArray events = root.getJSONArray("events");
        if (events != null) {
            for (int i = 0; i < events.size(); i++) {
                JSONObject e = events.getJSONObject(i);
                if (e != null && StringUtils.isNotBlank(e.getStr("identifier"))) {
                    map.put(e.getStr("identifier"), e);
                }
            }
        }
        return map;
    }

    public Map<String, JSONObject> indexServices(String tslJson) {
        Map<String, JSONObject> map = new HashMap<String, JSONObject>();
        if (StringUtils.isBlank(tslJson)) {
            return map;
        }
        JSONObject root = JSONUtil.parseObj(tslJson);
        JSONArray services = root.getJSONArray("services");
        if (services != null) {
            for (int i = 0; i < services.size(); i++) {
                JSONObject s = services.getJSONObject(i);
                if (s != null && StringUtils.isNotBlank(s.getStr("identifier"))) {
                    map.put(s.getStr("identifier"), s);
                }
            }
        }
        return map;
    }

    public void validateReportedProperties(String tslJson, Map<String, Object> values) {
        if (values == null || values.isEmpty()) {
            throw new ServiceException("上报属性不能为空", 400);
        }
        Map<String, JSONObject> index = indexProperties(tslJson);
        if (index.isEmpty()) {
            return;
        }
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            JSONObject specDef = index.get(entry.getKey());
            if (specDef == null) {
                throw new ServiceException("未在物模型中定义的属性: " + entry.getKey(), 400);
            }
            validatePropertyValue(entry.getKey(), specDef, entry.getValue());
        }
    }

    public void validateDesiredProperties(String tslJson, Map<String, Object> desired) {
        if (desired == null || desired.isEmpty()) {
            throw new ServiceException("期望属性不能为空", 400);
        }
        Map<String, JSONObject> index = indexProperties(tslJson);
        for (Map.Entry<String, Object> entry : desired.entrySet()) {
            JSONObject specDef = index.get(entry.getKey());
            if (specDef == null) {
                throw new ServiceException("未在物模型中定义的属性: " + entry.getKey(), 400);
            }
            if (!"rw".equalsIgnoreCase(specDef.getStr("accessMode"))) {
                throw new ServiceException("只读属性不允许写入期望值: " + entry.getKey(), 400);
            }
            validatePropertyValue(entry.getKey(), specDef, entry.getValue());
        }
    }

    public void validateServiceParams(String tslJson, String serviceIdentifier, Map<String, Object> params) {
        Map<String, JSONObject> services = indexServices(tslJson);
        JSONObject svc = services.get(serviceIdentifier);
        if (svc == null) {
            return;
        }
        JSONArray inputs = svc.getJSONArray("inputParams");
        if (inputs == null || inputs.isEmpty()) {
            return;
        }
        Map<String, Object> actual = params == null ? java.util.Collections.<String, Object>emptyMap() : params;
        for (int i = 0; i < inputs.size(); i++) {
            JSONObject def = inputs.getJSONObject(i);
            if (def == null) {
                continue;
            }
            String id = def.getStr("identifier");
            if (StringUtils.isBlank(id)) {
                continue;
            }
            boolean required = Boolean.TRUE.equals(def.getBool("required"));
            Object value = actual.get(id);
            if (value == null) {
                if (required) {
                    throw new ServiceException("服务 " + serviceIdentifier + " 缺少必填参数: " + id, 400);
                }
                continue;
            }
            if (StringUtils.isNotBlank(def.getStr("dataType"))) {
                validatePropertyValue(serviceIdentifier + "." + id, def, value);
            }
        }
    }

    public void validateEventPayload(String tslJson, String eventIdentifier, Map<String, Object> params) {
        if (StringUtils.isBlank(eventIdentifier)) {
            throw new ServiceException("事件标识不能为空", 400);
        }
        Map<String, JSONObject> events = indexEvents(tslJson);
        if (events.isEmpty()) {
            return;
        }
        String cleanId = eventIdentifier.trim();
        JSONObject def = events.get(cleanId);
        if (def == null) {
            throw new ServiceException("物模型未定义该事件: " + cleanId, 400);
        }
        JSONArray outputs = def.getJSONArray("outputParams");
        if (outputs == null || outputs.isEmpty()) {
            return;
        }
        Map<String, Object> actual = params == null ? java.util.Collections.<String, Object>emptyMap() : params;
        for (int i = 0; i < outputs.size(); i++) {
            JSONObject paramDef = outputs.getJSONObject(i);
            if (paramDef == null) {
                continue;
            }
            String pId = paramDef.getStr("identifier");
            if (StringUtils.isBlank(pId)) {
                continue;
            }
            boolean required = Boolean.TRUE.equals(paramDef.getBool("required"));
            Object value = actual.get(pId);
            if (value == null) {
                if (required) {
                    throw new ServiceException("事件 " + cleanId + " 缺少必填输出参数: " + pId, 400);
                }
                continue;
            }
            if (StringUtils.isNotBlank(paramDef.getStr("dataType"))) {
                validatePropertyValue(cleanId + "." + pId, paramDef, value);
            }
        }
    }

    public void validatePropertyValue(String identifier, JSONObject propDef, Object rawValue) {
        if (rawValue == null) {
            return;
        }
        String dataType = StringUtils.upperCase(StringUtils.trimToEmpty(propDef.getStr("dataType")));
        JSONObject specs = propDef.getJSONObject("specs");
        if (NUMERIC_TYPES.contains(dataType)) {
            double num;
            if (rawValue instanceof Number) {
                num = ((Number) rawValue).doubleValue();
            } else {
                try {
                    num = Double.parseDouble(String.valueOf(rawValue));
                } catch (NumberFormatException ex) {
                    throw new ServiceException("属性 " + identifier + " 需要数值类型", 400);
                }
            }
            if (!Double.isFinite(num) || (INT_TYPES.contains(dataType) && num != Math.rint(num))) {
                throw new ServiceException("属性 " + identifier + " 不是有效的 " + dataType + " 数值", 400);
            }
            if ("INT32".equals(dataType) && (num < Integer.MIN_VALUE || num > Integer.MAX_VALUE)) {
                throw new ServiceException("属性 " + identifier + " 超出 INT32 范围", 400);
            }
            if (specs != null) {
                Double min = specs.getDouble("min");
                Double max = specs.getDouble("max");
                if (min != null && num < min) {
                    throw new ServiceException("属性 " + identifier + " 超出最小值限制 (" + min + ")", 400);
                }
                if (max != null && num > max) {
                    throw new ServiceException("属性 " + identifier + " 超出最大值限制 (" + max + ")", 400);
                }
            }
        } else if ("BOOL".equals(dataType) || "BOOLEAN".equals(dataType)) {
            String s = String.valueOf(rawValue).trim().toLowerCase();
            if (!(rawValue instanceof Boolean) && !"true".equals(s) && !"false".equals(s) && !"0".equals(s) && !"1".equals(s)) {
                throw new ServiceException("属性 " + identifier + " 需要布尔值 (true/false/0/1)", 400);
            }
        } else if ("ENUM".equals(dataType) && specs != null) {
            JSONObject enumMap = specs.getJSONObject("enumMap");
            if (enumMap != null && !enumMap.isEmpty() && !enumMap.containsKey(String.valueOf(rawValue))) {
                throw new ServiceException("属性 " + identifier + " 不在允许的枚举范围内", 400);
            }
        } else if ("STRING".equals(dataType) && specs != null) {
            Integer maxLength = specs.getInt("maxLength");
            if (maxLength != null && String.valueOf(rawValue).length() > maxLength) {
                throw new ServiceException("属性 " + identifier + " 长度超过限制 (" + maxLength + ")", 400);
            }
        } else if ("OBJECT".equals(dataType) || "STRUCT".equals(dataType) || "JSON".equals(dataType)) {
            if (!(rawValue instanceof Map) && !(rawValue instanceof JSONObject)) {
                String text = String.valueOf(rawValue).trim();
                if (!JSONUtil.isTypeJSONObject(text)) {
                    throw new ServiceException("属性 " + identifier + " 需要合法的 JSON 对象", 400);
                }
            }
        } else if ("ARRAY".equals(dataType)) {
            if (!(rawValue instanceof java.util.Collection) && !(rawValue instanceof JSONArray)) {
                String text = String.valueOf(rawValue).trim();
                if (!JSONUtil.isTypeJSONArray(text)) {
                    throw new ServiceException("属性 " + identifier + " 需要合法的数组", 400);
                }
            }
        } else if ("DATE".equals(dataType) || "TIMESTAMP".equals(dataType)) {
            if (!(rawValue instanceof Number) && !(rawValue instanceof java.util.Date)) {
                String text = String.valueOf(rawValue).trim();
                boolean numericEpoch = text.matches("^\\d{10,13}$");
                boolean isoDate = text.matches("^\\d{4}-\\d{2}-\\d{2}([T ]\\d{2}:\\d{2}(:\\d{2}(\\.\\d+)?)?(Z|[+-]\\d{2}:?\\d{2})?)?$");
                if (!numericEpoch && !isoDate) {
                    throw new ServiceException("属性 " + identifier + " 需要合法的日期或时间戳", 400);
                }
            }
        } else if ("BYTES".equals(dataType)) {
            String text = String.valueOf(rawValue).replaceAll("\\s+", "");
            boolean validHex = text.length() % 2 == 0 && text.matches("^[0-9A-Fa-f]*$");
            boolean validBase64 = text.matches("^[A-Za-z0-9+/]*={0,2}$") && (text.length() % 4 == 0);
            if (!validHex && !validBase64) {
                throw new ServiceException("属性 " + identifier + " 需要合法的 HEX 或 Base64 字节串", 400);
            }
        }
    }

    private static JSONArray ensureArray(JSONObject obj, String key) {
        Object val = obj.get(key);
        if (val instanceof JSONArray) {
            return (JSONArray) val;
        }
        JSONArray arr = new JSONArray();
        obj.set(key, arr);
        return arr;
    }

    private static String requireIdentifier(JSONObject item, String label) {
        if (item == null) {
            throw new ServiceException(label + "定义不能为空", 400);
        }
        String id = StringUtils.trimToEmpty(item.getStr("identifier"));
        if (!id.matches("^[A-Za-z][A-Za-z0-9_]{0,63}$")) {
            throw new ServiceException(label + "标识格式不合法（需字母开头，仅含字母数字下划线）: " + id, 400);
        }
        item.set("identifier", id);
        return id;
    }
}
