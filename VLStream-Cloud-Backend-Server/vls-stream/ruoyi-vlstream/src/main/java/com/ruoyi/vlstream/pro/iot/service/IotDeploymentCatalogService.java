package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.gateway.IotModbusProtocolAdapter;
import com.ruoyi.vlstream.pro.iot.gateway.IotSnmpProtocolAdapter;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.iot.entity.IotProtocolCodec;
import com.ruoyi.vlstream.pro.iot.entity.IotTemplateSummary;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
public class IotDeploymentCatalogService {
    private final IotDeploymentCatalogClient client;
    private final IotSecurityGuard security;

    public Map<String, Object> listPublicThingModels(String keyword, String category, String protocolType,
            boolean mappedOnly, String nodeScope, int pageNum, int pageSize) {
        JSONObject data = client.listPublicThingModels(keyword, category, protocolType, mappedOnly, nodeScope, pageNum, pageSize);
        List<IotTemplateSummary> rows = new ArrayList<>();
        for (JSONObject item : data.getJSONArray("list").toList(JSONObject.class)) rows.add(summary(item));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows);
        result.put("total", data.getLong("count"));
        result.put("categories", data.getJSONArray("categories"));
        result.put("protocols", data.getJSONArray("protocols"));
        result.put("source", "PLAZA");
        return result;
    }

    public JSONObject getPublicThingModelDetail(String uid) {
        return client.getPublicThingModelDetail(uid);
    }

    static IotTemplateSummary summary(JSONObject item) {
        IotTemplateSummary row = new IotTemplateSummary();
        row.setTemplateSource("PLAZA");
        row.setDeploymentUid(item.getStr("uid"));
        row.setId("plaza:" + row.getDeploymentUid());
        row.setTemplateVersion(item.getStr("version"));
        row.setProductKey(item.getStr("code"));
        row.setName(item.getStr("name"));
        row.setVendor(item.getStr("vendor"));
        row.setCategory(item.getStr("category"));
        row.setNodeType(item.getStr("node_type"));
        row.setProtocolType(item.getStr("protocol_type"));
        row.setDataFormat(item.getStr("data_format"));
        row.setSerialParams(item.getStr("serial_params"));
        row.setIconUrl(item.getStr("icon_url"));
        row.setDescription(item.getStr("description"));
        row.setTenantId(item.getStr("tenant_id"));
        row.setTraitCodesJson(item.getStr("trait_codes", "[]"));
        row.setHasModbus(item.getBool("has_modbus", false));
        row.setHasSnmp(item.getBool("has_snmp", false));
        row.setEndpointCount(item.getInt("endpoint_count", 0));
        row.setCodecCount(item.getInt("codec_count", 0));
        row.setVerifiedCodecCount(item.getInt("verified_codec_count", 0));
        row.setTemplateCodecCount(item.getInt("template_codec_count", 0));
        row.setParserVerifyStatus(item.getStr("parser_verify_status", ""));
        row.setPropertyCount(item.getInt("property_count", 0));
        row.setEventCount(item.getInt("event_count", 0));
        row.setServiceCount(item.getInt("service_count", 0));
        return row;
    }

    public Map<String, Object> listPublicParsers(String keyword, String protocol, String codecType, String language,
            String direction, String preferThingModelUid, String parserKind, String verifyStatus, int pageNum, int pageSize) {
        JSONObject data = client.listPublicParsers(keyword, protocol, codecType, language, direction,
            preferThingModelUid, parserKind, verifyStatus, pageNum, pageSize);
        List<Map<String, String>> rows = new ArrayList<>();
        for (JSONObject item : data.getJSONArray("list").toList(JSONObject.class)) rows.add(parserInfo(item));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows);
        result.put("total", data.getLong("count"));
        result.put("pageNum", data.getInt("page", pageNum));
        result.put("pageSize", data.getInt("pagesize", pageSize));
        result.put("protocols", data.getJSONArray("protocols"));
        result.put("languages", data.getJSONArray("languages"));
        result.put("codecTypes", data.getJSONArray("codec_types"));
        result.put("verifyStatuses", data.getJSONArray("verify_statuses"));
        return result;
    }

    private Map<String, String> parserInfo(JSONObject item) {
        Map<String, String> info = new LinkedHashMap<>();
        for (String key : Arrays.asList("uid", "code", "name", "version", "description", "protocol", "language", "category", "vendor")) {
            info.put(key, item.getStr(key));
        }
        info.put("direction", StringUtils.defaultIfBlank(item.getStr("direction"), "BOTH"));
        info.put("codecType", item.getStr("codec_type"));
        info.put("verifyStatus", item.getStr("verify_status"));
        info.put("sourceReference", item.getStr("source_reference"));
        info.put("thingModelUid", item.getStr("thing_model_uid"));
        info.put("thingModelName", item.getStr("thing_model_name"));
        return info;
    }

    public Map<String, Object> getPublicParserDetail(String uid) {
        JSONObject item = client.getPublicParserDetail(uid);
        Map<String, Object> info = new LinkedHashMap<>(parserInfo(item));
        String type = item.getStr("codec_type");
        if (isPointMapCodec(type)) {
            addPointMap(info, type, item.getStr("script"));
            return info;
        }
        IotProtocolCodec codec = parser(item);
        info.put("scriptContent", codec.getScriptContent());
        info.put("mappingJson", codec.getMappingJson());
        return info;
    }

    static boolean isScriptCodec(String type) {
        return "TAG_RULE".equals(type) || "JSONPATH".equals(type) || "SANDBOX_SCRIPT".equals(type);
    }

    static boolean isPointMapCodec(String type) {
        return "SNMP_OID".equals(type) || "MODBUS_MAP".equals(type);
    }

    private static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
        DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);
    private static final List<String> ENDPOINT_FIELDS = Arrays.asList("name", "protocol_type", "transport_mode", "port",
        "slave_id", "snmp_version", "poll_interval_seconds", "frame_delimiter", "register_mappings");

    private static void addPointMap(Map<String, Object> info, String type, String script) {
        try {
            JsonNode map = JSON.readTree(script);
            JsonNode points = map.path("register_mappings");
            boolean snmp = "SNMP_OID".equals(type);
            String protocol = map.path("protocol_type").asText();
            if (!points.isArray() || !(snmp ? "SNMP".equals(protocol) : Arrays.asList("MODBUS_TCP", "MODBUS_RTU").contains(protocol))) {
                throw new IllegalArgumentException();
            }
            map.fields().forEachRemaining(field -> {
                if (!ENDPOINT_FIELDS.contains(field.getKey()) || (field.getValue().isContainerNode()
                        && !"register_mappings".equals(field.getKey()))) throw new IllegalArgumentException();
            });
            for (JsonNode point : points) {
                if (!point.isObject() || point.has("writeFunctionCode") || point.path("oid").asText().startsWith(".")) {
                    throw new IllegalArgumentException();
                }
            }
            IotTemplateProtocolService.checkPortable(map.toString());
            IotGatewayEndpoint endpoint = new IotGatewayEndpoint();
            endpoint.setProtocolType(protocol);
            endpoint.setRegisterMappingJson(points.toString());
            int count = snmp ? IotSnmpProtocolAdapter.mappings(endpoint).size() : IotModbusProtocolAdapter.mappings(endpoint).size();
            info.put("pointMap", JSON.treeToValue(map, Map.class));
            info.put("pointCount", count);
            info.put("registerMappingJson", points.toString());
            info.put("scriptContent", map.toPrettyString());
        } catch (java.io.IOException | RuntimeException invalid) {
            throw new ServiceException("开发广场点表无效，请检查只读端点和点位定义", 400);
        }
    }

    IotProtocolCodec parser(JSONObject item) {
        String type = item.getStr("codec_type");
        String script = item.getStr("script");
        String name = item.getStr("name");
        String mapping = StringUtils.defaultIfBlank(item.getStr("mapping_json"), "");
        if ("TAG_RULE".equals(type) && JSONUtil.isTypeJSONObject(script)) {
            try {
                Object rule = JSONUtil.parseObj(script).get("rule");
                if (rule instanceof String) script = (String) rule;
            } catch (RuntimeException invalid) {
                throw new ServiceException("开发广场标签规则格式无效", 400);
            }
        }
        security.validateCodecDefinition(type, name, script);
        security.validateCodecDefinition(type, name, mapping);
        String direction = StringUtils.defaultIfBlank(item.getStr("direction"), "BOTH");
        IotTemplateProtocolService.checkPortable(name, script, mapping, direction, type, item.getStr("description"));
        if (StringUtils.isAnyBlank(name, script) || !direction.matches("UP|DOWN|BOTH")
                || !isScriptCodec(type)) {
            throw new ServiceException("开发广场解析器定义无效", 400);
        }
        IotProtocolCodec codec = new IotProtocolCodec();
        codec.setName(name);
        codec.setDirection(direction);
        codec.setCodecType(type);
        codec.setScriptContent(script);
        codec.setMappingJson(mapping);
        codec.setSourceParserUid(item.getStr("uid"));
        codec.setSourceParserVersion(item.getStr("version"));
        return codec;
    }
}
