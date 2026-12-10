package com.ruoyi.vlstream.pro.iot.linkage;

import cn.hutool.json.*;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.util.*;

@Component
@RequiredArgsConstructor
public class SceneConditions {
    private final IotShadowService shadows;
    private final IotDeviceMapper devices;

    static class Event {
        final String tenant, product, device, identifier;
        final Map<String, Object> payload;
        final Map<String, Map<String, Object>> shadowCache = new HashMap<>();
        Event(String tenant, String product, String device, String identifier, Map<String, Object> payload) {
            this.tenant = tenant; this.product = product; this.device = device; this.identifier = identifier;
            this.payload = payload == null ? Collections.emptyMap() : payload;
        }
    }

    JSONObject match(JSONObject condition, Event event) {
        String type = condition.getStr("sourceType");
        String id = condition.getStr("deviceId", "*");
        String product = condition.getStr("productId");
        String key = condition.getStr("identifier");
        boolean source = ("*".equals(id) || id.equals(event.device)) && (StringUtils.isBlank(product) || product.equals(event.product));
        boolean matched = false, incoming = false;
        String matchedDevice = null;
        if ("AI_EVENT".equals(type)) {
            if (source && event.identifier != null) {
                Object actual = event.identifier.equals(key) ? event.identifier : event.payload.get(key);
                if (actual == null && "eventType".equals(key)) actual = event.identifier;
                matched = incoming = compare(actual, condition);
            }
        } else if ("PROPERTY".equals(type) || "DEVICE_ONLINE".equals(type)) {
            boolean property = "PROPERTY".equals(type);
            if (source && property && event.identifier == null && event.payload.containsKey(key)) {
                matched = incoming = compare(event.payload.get(key), condition);
                if (!matched && !"*".equals(id)) return result(condition, false, false, null);
            }
            if (!matched) {
                QueryWrapper<IotDevice> query = new QueryWrapper<IotDevice>().select("device_id", "online_status").eq("tenant_id", event.tenant)
                        .eq(StringUtils.isNotBlank(product), "product_id", product).eq(!"*".equals(id), "device_id", id);
                for (IotDevice candidate : devices.selectList(query)) {
                    String device = candidate.getDeviceId();
                    Object actual = candidate.getOnlineStatus();
                    if (property) {
                        if (device.equals(event.device) && event.identifier == null && event.payload.containsKey(key)) continue;
                        Map<String, Object> snapshot = event.shadowCache.computeIfAbsent(device, target -> shadows.getShadow(event.tenant, target));
                        Object reported = snapshot.get("reported");
                        actual = reported instanceof Map ? ((Map<?, ?>) reported).get(key) : null;
                    } else if ("EXISTS".equals(condition.getStr("op", "EXISTS")) && !"ONLINE".equals(actual)) actual = null;
                    if (compare(actual, condition)) {
                        matched = true; matchedDevice = device;
                        incoming = !property && source && device.equals(event.device);
                        if (property || incoming || !source) break;
                    }
                }
            }
        }
        return result(condition, matched, incoming, matchedDevice == null && matched ? event.device : matchedDevice);
    }

    private JSONObject result(JSONObject condition, boolean matched, boolean incoming, String device) {
        return new JSONObject().set("condition", condition).set("matched", matched).set("incoming", incoming).set("matchedDeviceId", device);
    }

    static boolean compare(Object actual, JSONObject condition) {
        if (JSONUtil.isNull(actual)) return false;
        Object expected = condition.get("value");
        if (JSONUtil.isNull(expected)) expected = condition.get("thresholdX");
        String op = condition.getStr("op", "EXISTS");
        if ("EXISTS".equals(op)) return true;
        if (JSONUtil.isNull(expected)) return false;
        if ("CONTAINS".equals(op)) return actual instanceof Collection ? ((Collection<?>) actual).contains(expected) : actual.toString().contains(expected.toString());
        if ("EQ".equals(op) || "NEQ".equals(op)) {
            boolean equal = actual.toString().equals(expected.toString());
            if (actual instanceof Number || expected instanceof Number) {
                try { equal = number(actual).compareTo(number(expected)) == 0; } catch (NumberFormatException ignored) { }
            }
            return "EQ".equals(op) == equal;
        }
        try {
            BigDecimal value = number(actual);
            int comparison = value.compareTo(number(expected));
            switch (op) {
                case "GT": return comparison > 0;
                case "GTE": return comparison >= 0;
                case "LT": return comparison < 0;
                case "LTE": return comparison <= 0;
                case "BETWEEN": return comparison >= 0 && value.compareTo(number(condition.get("thresholdY"))) <= 0;
                default: return false;
            }
        } catch (NumberFormatException ex) { return false; }
    }
    private static BigDecimal number(Object value) { return new BigDecimal(String.valueOf(value)); }
}
