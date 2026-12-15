package com.ruoyi.vlstream.pro.iot.gateway;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Set;

import static com.ruoyi.vlstream.pro.iot.gateway.IotGatewayIngestionService.bad;

/** Shared validation for numeric conversions and raw-device-value to TSL enum translations. */
public abstract class IotPointMapping {
    public String identifier;
    public String dataType;
    public double scale = 1;
    public double offset;
    public JSONObject enumMap;

    static JSONArray items(IotGatewayEndpoint endpoint) {
        JSONArray json;
        try {
            json = JSONUtil.parseArray(endpoint.getRegisterMappingJson());
        } catch (RuntimeException malformed) {
            throw bad("点位映射必须是 JSON 数组");
        }
        if (json.isEmpty() || json.size() > 256) throw bad("请配置 1 到 256 个点位");
        return json;
    }

    static JSONObject item(JSONArray items, int index, Set<String> fields) {
        if (!(items.get(index) instanceof JSONObject)) throw bad("无效点位 #" + (index + 1));
        JSONObject point = items.getJSONObject(index);
        if (!fields.containsAll(point.keySet())) throw bad("点位含不支持的字段 #" + (index + 1));
        return point;
    }

    void read(JSONObject point, Set<String> identifiers, String defaultType) {
        identifier = point.getStr("identifier", "");
        if (!identifier.matches("[A-Za-z][A-Za-z0-9_]{0,63}") || !identifiers.add(identifier)) {
            throw bad("属性标识无效或重复");
        }
        dataType = point.getStr("dataType", defaultType).toUpperCase(Locale.ROOT);
        scale = number(point, "scale", 1);
        offset = number(point, "offset", 0);
        if (point.containsKey("enumMap")) {
            if (!(point.get("enumMap") instanceof JSONObject)) throw bad("enumMap 必须是对象");
            enumMap = point.getJSONObject("enumMap");
            for (Object value : enumMap.values()) {
                if (!(value instanceof Number || value instanceof String || value instanceof Boolean)) {
                    throw bad("枚举值必须是数字、字符串或布尔值");
                }
            }
        }
    }

    static int integer(JSONObject point, String field, int fallback) {
        if (!point.containsKey(field)) return fallback;
        try {
            return Integer.parseInt(point.getStr(field));
        } catch (NumberFormatException ex) {
            throw bad("点位整数格式无效 " + field);
        }
    }

    private static double number(JSONObject point, String field, double fallback) {
        if (!point.containsKey(field)) return fallback;
        try {
            double value = Double.parseDouble(point.getStr(field, ""));
            if (Double.isFinite(value)) return value;
        } catch (NumberFormatException ignored) {
            // Never echo incoming mappings in errors.
        }
        throw bad("点位数值格式无效 " + field);
    }

    Object translate(Object raw) {
        if (enumMap == null || enumMap.isEmpty()) return raw;
        String key = String.valueOf(raw);
        if (!enumMap.containsKey(key)) throw bad("未映射的枚举值 " + identifier);
        return enumMap.get(key);
    }

    BigDecimal scaled(Object raw) {
        try {
            // Bound the cost of expanding device-supplied text such as "1e99999999" on addition.
            String text = raw.toString();
            if (text.length() > 128) throw bad("无效点位数值 " + identifier);
            BigDecimal input = new BigDecimal(text);
            if (input.scale() < -512 || input.scale() > 512) throw bad("点位数值超出范围 " + identifier);
            BigDecimal result = input.multiply(BigDecimal.valueOf(scale))
                .add(BigDecimal.valueOf(offset));
            if (Double.isFinite(result.doubleValue())) return result;
        } catch (ArithmeticException | NumberFormatException ignored) {
            // Includes out-of-range exponents and non-finite values.
        }
        throw bad("无法转换点位数值 " + identifier);
    }
}
