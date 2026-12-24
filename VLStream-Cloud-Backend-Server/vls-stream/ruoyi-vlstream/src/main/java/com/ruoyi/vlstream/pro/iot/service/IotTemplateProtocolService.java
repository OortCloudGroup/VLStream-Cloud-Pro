package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotProtocolCodec;
import com.ruoyi.vlstream.pro.iot.gateway.IotModbusProtocolAdapter;
import com.ruoyi.vlstream.pro.iot.gateway.IotSnmpProtocolAdapter;
import com.ruoyi.vlstream.pro.iot.mapper.IotGatewayEndpointMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** Copies only reusable protocol definitions, within the product/TSL transaction. */
@Service
@RequiredArgsConstructor
public class IotTemplateProtocolService {
    private static final List<String> READ_FIELDS = Arrays.asList(
        "identifier", "oid", "address", "functionCode", "dataType", "byteOrder", "bit", "scale", "offset", "enumMap");
    private static final Pattern EMBEDDED_SECRET = Pattern.compile(
        "(?i)(?:password|passwd|passphrase|secret|token|community|api[_-]?key|auth[_-]?key|priv(?:acy)?[_-]?key)" +
        "[\"']?\\s*[:=]|://[^\\s/@]+:[^\\s/@]+@|\\bENC:|\\bBearer\\s+[\\w.-]+");

    private final IotProtocolCodecMapper codecs;
    private final IotGatewayEndpointMapper endpoints;
    private final IotSecurityGuard security;

    void copy(IotProduct source, IotProduct target) {
        // The caller has established visibility. Scope every child lookup to that exact source owner,
        // including when the current tenant is cloning an official system-owned template.
        copyDefinitions(target, codecs.selectTemplateRules(source.getTenantId(), source.getId()),
            endpoints.selectTemplateMappings(source.getTenantId(), source.getId()));
    }

    void importPlaza(JSONObject detail, IotProduct target, IotDeploymentCatalogService catalog) {
        List<IotProtocolCodec> rules = new ArrayList<>();
        List<IotGatewayEndpoint> mappings = new ArrayList<>();
        JSONArray parsers = detail.getJSONArray("parsers");
        if (parsers != null) {
            for (JSONObject parser : parsers.toList(JSONObject.class)) {
                if (IotDeploymentCatalogService.isScriptCodec(parser.getStr("codec_type")) && parser.getInt("status", 1) == 1) {
                    rules.add(catalog.parser(parser));
                }
            }
        }
        JSONArray entries = detail.getJSONArray("protocol_mappings");
        if (entries != null) {
            for (JSONObject item : entries.toList(JSONObject.class)) {
                IotGatewayEndpoint endpoint = new IotGatewayEndpoint();
                endpoint.setName(item.getStr("name"));
                endpoint.setProtocolType(item.getStr("protocol_type", ""));
                endpoint.setTransportMode(item.getStr("transport_mode"));
                endpoint.setPort(item.getInt("port"));
                endpoint.setSlaveId(item.getInt("slave_id"));
                endpoint.setSnmpVersion(item.getStr("snmp_version"));
                endpoint.setPollIntervalSeconds(item.getInt("poll_interval_seconds"));
                endpoint.setFrameDelimiter(item.getStr("frame_delimiter"));
                endpoint.setRegisterMappingJson(item.getStr("register_mappings"));
                checkPortable(endpoint.getTransportMode(), endpoint.getSnmpVersion());
                mappings.add(endpoint);
            }
        }
        copyDefinitions(target, rules, mappings);
    }

    private void copyDefinitions(IotProduct target, List<IotProtocolCodec> rules, List<IotGatewayEndpoint> mappings) {
        Map<String, String> ids = new LinkedHashMap<>();
        for (IotProtocolCodec rule : rules) {
            security.validateCodecDefinition(rule.getCodecType(), rule.getName(), rule.getScriptContent());
            security.validateCodecDefinition(rule.getCodecType(), rule.getName(), rule.getMappingJson());
            checkPortable(rule.getName(), rule.getScriptContent(), rule.getMappingJson(), rule.getDirection(), rule.getCodecType());
            IotProtocolCodec copy = new IotProtocolCodec();
            copy.setId(UUID.randomUUID().toString());
            copy.setProductId(target.getId());
            copy.setTenantId(target.getTenantId());
            copy.setName(rule.getName());
            copy.setCodecType(rule.getCodecType());
            copy.setDirection(rule.getDirection());
            copy.setSourceParserUid(rule.getSourceParserUid());
            copy.setSourceParserVersion(rule.getSourceParserVersion());
            copy.setScriptContent(rule.getScriptContent());
            copy.setMappingJson(rule.getMappingJson());
            copy.setEnabled(1);
            copy.setDelFlag("0");
            copy.setRevision(1);
            copy.setCreateBy(target.getCreateBy());
            codecs.insert(copy);
            ids.put(rule.getId(), copy.getId());
        }
        for (IotGatewayEndpoint endpoint : mappings) {
            checkPortable(endpoint.getName(), endpoint.getFrameDelimiter());
            IotGatewayEndpoint copy = new IotGatewayEndpoint();
            copy.setId(UUID.randomUUID().toString());
            copy.setProductId(target.getId());
            copy.setTenantId(target.getTenantId());
            copy.setName(endpoint.getName());
            copy.setProtocolType(endpoint.getProtocolType());
            copy.setTransportMode(endpoint.getTransportMode());
            copy.setPort(endpoint.getPort());
            copy.setSlaveId(endpoint.getSlaveId());
            copy.setPollIntervalSeconds(endpoint.getPollIntervalSeconds());
            switch (endpoint.getProtocolType()) {
                case "SNMP":
                    copy.setSnmpVersion(endpoint.getSnmpVersion());
                    copy.setRegisterMappingJson(readMappings(endpoint.getRegisterMappingJson()));
                    IotSnmpProtocolAdapter.mappings(copy);
                    break;
                case "MODBUS_TCP":
                case "MODBUS_RTU":
                    copy.setRegisterMappingJson(readMappings(endpoint.getRegisterMappingJson()));
                    IotModbusProtocolAdapter.mappings(copy);
                    break;
                case "TCP":
                case "TCP_JSON":
                    copy.setFrameDelimiter(endpoint.getFrameDelimiter());
                    break;
                case "UDP":
                case "COAP":
                    break;
                default:
                    throw new ServiceException("网关协议类型无效，请检查后再复制", 400);
            }
            copy.setCodecId(rebind(endpoint, ids));
            copy.setStatus("STOPPED");
            copy.setReceivedCount(0L);
            copy.setRevision(1);
            copy.setDelFlag("0");
            copy.setCreateBy(target.getCreateBy());
            endpoints.insert(copy);
        }
    }

    private static String rebind(IotGatewayEndpoint endpoint, Map<String, String> ids) {
        if (StringUtils.isNotBlank(endpoint.getCodecId())) {
            String newId = ids.get(endpoint.getCodecId());
            if (newId == null) {
                throw new ServiceException("网关关联的编解码器已停用或不可用，请先重新绑定", 409);
            }
            return newId;
        }
        // A server without a pin uses the last modified rule. Equal copy timestamps and random
        // new IDs would otherwise select a different parser when several rules were enabled.
        return "SERVER".equals(endpoint.getTransportMode()) && ids.size() > 1 ? ids.values().iterator().next() : null;
    }

    private static String readMappings(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        JSONArray safe = new JSONArray();
        try {
            JSONArray entries = JSONUtil.parseArray(raw);
            for (int index = 0; index < entries.size(); index++) {
                JSONObject entry = entries.getJSONObject(index);
                JSONObject item = new JSONObject();
                for (String key : READ_FIELDS) {
                    Object value = entry.get(key);
                    if (JSONUtil.isNull(value)) {
                        continue;
                    }
                    if ("enumMap".equals(key)) {
                        JSONObject values = entry.getJSONObject(key);
                        values.values().forEach(IotTemplateProtocolService::requireScalar);
                        item.set(key, values);
                    } else {
                        requireScalar(value);
                        item.set(key, value);
                    }
                }
                safe.add(item);
            }
        } catch (RuntimeException invalid) {
            throw new ServiceException("网关点表格式无效，请检查后再复制", 400);
        }
        String result = safe.toString();
        checkPortable(result);
        return result;
    }

    private static void requireScalar(Object value) {
        if (!(value instanceof String || value instanceof Number || value instanceof Boolean)) {
            throw new IllegalArgumentException();
        }
    }

    static void checkPortable(String... values) {
        for (String value : values) {
            if (value != null && EMBEDDED_SECRET.matcher(value).find()) {
                throw new ServiceException("模板内容疑似含有私有凭据，请移除后再复制", 400);
            }
        }
    }
}
