package com.oortcloud.vlstream.gateway.vendor.hik.isup;

import com.oortcloud.vlstream.gateway.model.AiEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * ISAPI 事件报文解析（EventNotificationAlert，XML 或 JSON）
 *
 * 只抽取建单需要的通用字段：eventType / eventState / channelID / dateTime / ipAddress / 描述 / 图片 URL / 目标 / 置信度。
 * 不同算法报文结构差异大，图片与置信度采用"按字段名递归查找"的宽松策略，保证未知报文也能拿到主图。
 */
public final class HikIsapiPayloadParser {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final Set<String> URL_KEYS = Set.of("url", "bkgurl", "picurl", "pictureurl", "imageurl", "targetpicurl",
            "backgroundimageurl", "facepicurl", "bgpicurl", "vehiclepicurl", "plateurl", "snapshoturl", "resourcesurl");
    private static final Set<String> CONF_KEYS = Set.of("confidence", "confidencelevel", "similarity", "score", "detectionscore");

    private HikIsapiPayloadParser() {
    }

    @Data
    public static class IsapiEvent {
        private String eventType;
        private String subEventType;
        private String illegalTrafficEvent;
        private String eventState;
        private Integer channelId;
        private String dateTime;
        private String ipAddress;
        private String macAddress;
        private String deviceId;
        private String channelName;
        private String description;
        private String targetType;
        private Double confidence;
        private Integer activePostCount;
        private boolean retransmission;
        private List<String> pictureUrls = new ArrayList<>();
        private List<AiEvent.Target> targets = new ArrayList<>();
    }

    public static IsapiEvent parse(String data) {
        if (data == null) {
            return null;
        }
        String s = data.trim();
        if (s.isEmpty()) {
            return null;
        }
        // 多段报文（multipart）时只取第一段 JSON / XML
        int jsonStart = s.indexOf('{');
        int xmlStart = s.indexOf('<');
        if (jsonStart >= 0 && (xmlStart < 0 || jsonStart < xmlStart)) {
            return parseJson(s.substring(jsonStart));
        }
        if (xmlStart >= 0) {
            return parseXml(s.substring(xmlStart));
        }
        return null;
    }

    // ======================== JSON ========================

    static IsapiEvent parseJson(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            if (root.has("EventNotificationAlert")) {
                root = root.get("EventNotificationAlert");
            }
            IsapiEvent e = new IsapiEvent();
            e.setEventType(text(root, "eventType"));
            e.setEventState(text(root, "eventState"));
            e.setChannelId(intOrNull(firstNonNull(text(root, "channelID"), text(root, "channelId"), text(root, "dynChannelID"))));
            e.setDateTime(text(root, "dateTime"));
            e.setRetransmission(root.path("isDataRetransmission").asBoolean(false));
            e.setIpAddress(firstNonNull(text(root, "ipAddress"), text(root, "ipv6Address")));
            e.setMacAddress(text(root, "macAddress"));
            e.setDeviceId(firstNonNull(text(root, "deviceID"), text(root, "deviceId")));
            e.setChannelName(text(root, "channelName"));
            e.setDescription(text(root, "eventDescription"));
            e.setActivePostCount(intOrNull(text(root, "activePostCount")));
            String topTarget = firstNonNull(text(root, "targetType"), text(root, "objectType"));
            e.setTargetType(topTarget != null ? topTarget : findTextByKeys(root, Set.of("targettype", "objecttype", "type"), 0));
            e.setSubEventType(findTextByKeys(root, Set.of("subeventtype"), 0));
            if ("TFS".equalsIgnoreCase(e.getEventType()) || "AID".equalsIgnoreCase(e.getEventType())) {
                e.setIllegalTrafficEvent(text(root.path(e.getEventType().toUpperCase(Locale.ROOT)), "illegalTrafficEvent"));
            }
            collectJson(root, e, 0);
            collectCityTargets(root, e);
            return e;
        } catch (Exception ex) {
            return null;
        }
    }

    /** Only target Rect is evidence; detectRect/polygon describes the configured rule area. */
    private static void collectCityTargets(JsonNode root, IsapiEvent event) {
        if (!"cityManagement".equalsIgnoreCase(event.getEventType())) return;
        // The recursive generic scan may have found a score belonging to another rule.
        event.setConfidence(null);
        JsonNode results = root.path("Result");
        if (!results.isArray()) return;
        for (JsonNode rule : results) {
            if (!Objects.equals(event.getSubEventType(), text(rule, "subEventType"))) continue;
            Double ruleConfidence = number(rule, "confidence");
            if (event.getConfidence() == null && ruleConfidence != null && ruleConfidence >= 0 && ruleConfidence <= 100) {
                event.setConfidence(ruleConfidence);
            }
            JsonNode targets = rule.path("Target");
            if (!targets.isArray()) continue;
            for (JsonNode target : targets) {
                JsonNode rect = target.path("Rect");
                Double x = number(rect, "x"), y = number(rect, "y");
                Double w = number(rect, "width"), h = number(rect, "height");
                if (x == null || y == null || w == null || h == null
                        || x < 0 || y < 0 || x >= 1 || y >= 1 || w <= 0 || h <= 0
                        || x + w > 1.0001 || y + h > 1.0001) continue;
                AiEvent.Target item = new AiEvent.Target();
                item.setTargetId(text(target, "targetID"));
                item.setTargetType(Optional.ofNullable(text(target, "targetType")).orElse("OBJECT").toUpperCase(Locale.ROOT));
                item.setBbox(Map.of("x", x, "y", y, "w", Math.min(w, 1 - x), "h", Math.min(h, 1 - y)));
                item.setAttributes(Map.of("bboxCoordinateSystem", "NORMALIZED", "bboxSource", "Result.Target.Rect"));
                Double score = number(target, "confidence");
                if (score == null) score = number(rule, "confidence");
                if (score != null && score >= 0 && score <= 100) item.setScore(score > 1 ? score / 100d : score);
                event.getTargets().add(item);
            }
        }
    }

    private static Double number(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isNumber() || !Double.isFinite(value.asDouble())) return null;
        return value.asDouble();
    }

    private static void collectJson(JsonNode node, IsapiEvent e, int depth) {
        if (node == null || depth > 12) {
            return;
        }
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = node.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> f = it.next();
                String key = f.getKey().toLowerCase(Locale.ROOT);
                JsonNode v = f.getValue();
                if (v.isTextual() && URL_KEYS.contains(key)) {
                    addUrl(e, v.asText());
                } else if (v.isNumber() && CONF_KEYS.contains(key) && e.getConfidence() == null) {
                    e.setConfidence(v.asDouble());
                } else if (v.isTextual() && CONF_KEYS.contains(key) && e.getConfidence() == null) {
                    e.setConfidence(doubleOrNull(v.asText()));
                } else {
                    collectJson(v, e, depth + 1);
                }
            }
        } else if (node.isArray()) {
            node.forEach(child -> collectJson(child, e, depth + 1));
        }
    }

    private static String findTextByKeys(JsonNode node, Set<String> keys, int depth) {
        if (node == null || depth > 8) {
            return null;
        }
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = node.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> f = it.next();
                if (keys.contains(f.getKey().toLowerCase(Locale.ROOT)) && f.getValue().isTextual() && depth > 0) {
                    return f.getValue().asText();
                }
                String r = findTextByKeys(f.getValue(), keys, depth + 1);
                if (r != null) {
                    return r;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                String r = findTextByKeys(child, keys, depth + 1);
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? null : v.asText();
    }

    // ======================== XML ========================

    static IsapiEvent parseXml(String xml) {
        try {
            Element root = xmlRoot(xml);
            IsapiEvent e = new IsapiEvent();
            e.setEventType(childText(root, "eventType"));
            e.setEventState(childText(root, "eventState"));
            e.setChannelId(intOrNull(firstNonNull(childText(root, "channelID"), childText(root, "dynChannelID"))));
            e.setDateTime(childText(root, "dateTime"));
            e.setRetransmission(Boolean.parseBoolean(childText(root, "isDataRetransmission")));
            e.setIpAddress(childText(root, "ipAddress"));
            e.setMacAddress(childText(root, "macAddress"));
            e.setDeviceId(firstNonNull(childText(root, "deviceID"), childText(root, "deviceId")));
            e.setChannelName(childText(root, "channelName"));
            e.setDescription(childText(root, "eventDescription"));
            e.setActivePostCount(intOrNull(childText(root, "activePostCount")));
            collectXml(root, e, 0);
            return e;
        } catch (Exception ex) {
            return null;
        }
    }

    private static Element xmlRoot(String xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(false);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setExpandEntityReferences(false);
        DocumentBuilder b = f.newDocumentBuilder();
        Document doc = b.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        return doc.getDocumentElement();
    }

    record PtzPosition(int azimuth, int elevation, int zoom) {}

    static PtzPosition ptzPosition(String xml) throws Exception {
        Element root = xmlRoot(xml);
        if (!"PTZStatus".equals(localName(root))) return null;
        NodeList positions = root.getElementsByTagName("AbsoluteHigh");
        if (positions.getLength() != 1) return null;
        Element pos = (Element) positions.item(0);
        return new PtzPosition(Integer.parseInt(childText(pos, "azimuth")),
                Integer.parseInt(childText(pos, "elevation")), Integer.parseInt(childText(pos, "absoluteZoom")));
    }

    private static void collectXml(Node node, IsapiEvent e, int depth) {
        if (depth > 16) {
            return;
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node c = children.item(i);
            if (c.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            String name = localName(c).toLowerCase(Locale.ROOT);
            boolean leaf = !hasElementChild(c);
            if (leaf) {
                String v = c.getTextContent() == null ? null : c.getTextContent().trim();
                if (URL_KEYS.contains(name)) {
                    addUrl(e, v);
                } else if (CONF_KEYS.contains(name) && e.getConfidence() == null) {
                    e.setConfidence(doubleOrNull(v));
                } else if ("subeventtype".equals(name) && e.getSubEventType() == null) {
                    e.setSubEventType(v);
                } else if ("illegaltrafficevent".equals(name) && localName(node).equalsIgnoreCase(e.getEventType())
                        && ("TFS".equalsIgnoreCase(e.getEventType()) || "AID".equalsIgnoreCase(e.getEventType()))) {
                    e.setIllegalTrafficEvent(v);
                } else if (("targettype".equals(name) || "objecttype".equals(name)) && e.getTargetType() == null) {
                    e.setTargetType(v);
                }
            } else {
                collectXml(c, e, depth + 1);
            }
        }
    }

    private static boolean hasElementChild(Node n) {
        NodeList l = n.getChildNodes();
        for (int i = 0; i < l.getLength(); i++) {
            if (l.item(i).getNodeType() == Node.ELEMENT_NODE) {
                return true;
            }
        }
        return false;
    }

    private static String childText(Element parent, String name) {
        NodeList l = parent.getChildNodes();
        for (int i = 0; i < l.getLength(); i++) {
            Node c = l.item(i);
            if (c.getNodeType() == Node.ELEMENT_NODE && localName(c).equalsIgnoreCase(name)) {
                String t = c.getTextContent();
                return t == null ? null : t.trim();
            }
        }
        return null;
    }

    private static String localName(Node n) {
        String name = n.getNodeName();
        int idx = name.indexOf(':');
        return idx >= 0 ? name.substring(idx + 1) : name;
    }

    // ======================== util ========================

    private static void addUrl(IsapiEvent e, String url) {
        if (url == null) {
            return;
        }
        String u = url.trim();
        if (u.isEmpty() || "null".equalsIgnoreCase(u)) {
            return;
        }
        if ((u.startsWith("http") || u.startsWith("/")) && !e.getPictureUrls().contains(u)) {
            e.getPictureUrls().add(u);
        }
    }

    @SafeVarargs
    private static <T> T firstNonNull(T... values) {
        for (T v : values) {
            if (v != null && !(v instanceof String s && s.isBlank())) {
                return v;
            }
        }
        return null;
    }

    private static Integer intOrNull(String s) {
        try {
            return s == null ? null : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Double doubleOrNull(String s) {
        try {
            return s == null ? null : Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
