package com.ruoyi.vlstream.pro.iot.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceShadow;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceShadowMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.test.vlstream.config.WvpVlStreamDeviceProperties;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.*;

@Service
@RequiredArgsConstructor
public class WvpCameraEnrollmentService {
    private final IotDeviceMapper devices;
    private final IotDeviceShadowMapper shadows;
    private final IotProductMapper products;
    private final IotProductService productService;
    private final WvpVlStreamDeviceProperties wvp;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json = new ObjectMapper();

    @Transactional(rollbackFor = Exception.class)
    public Map<String,Object> sync(String requestedProtocol, String authorization, String token) {
        String tenant = ProAuthContext.requireTenantId();
        String protocol = StringUtils.defaultIfBlank(requestedProtocol, "VLSTREAM").trim().toUpperCase(Locale.ROOT);
        if (!protocol.matches("[A-Z0-9_]{1,20}")) throw new ServiceException("无效的摄像机协议", 400);
        IotProduct product = cameraProduct(tenant);
        Map<String,ObjectNode> found = new TreeMap<>();
        if ("VLSTREAM".equals(protocol)) {
            for (Map<String,Object> row : jdbc.queryForList("SELECT d.id,d.device_id AS deviceId,d.device_name AS deviceName,d.online, " +
                    "(SELECT s.source_url FROM vls_mqtt_device_stream s WHERE s.tenant_id=d.tenant_id AND s.device_row_id=d.id " +
                    "AND s.is_deleted=0 AND s.available=1 ORDER BY s.is_default DESC,s.id LIMIT 1) AS streamUrl " +
                    "FROM vls_mqtt_device d WHERE d.tenant_id=? AND d.is_deleted=0 ORDER BY d.id", tenant)) {
                merge(found, json.valueToTree(row));
            }
        }
        List<Map<String,Object>> sources = jdbc.queryForList("SELECT device_row_id,source_json FROM vls_platform_record_source WHERE tenant_id=? AND protocol=? ORDER BY device_row_id,stream_id", tenant, protocol);
        discoverRemote(tenant, protocol, authorization, token, found);
        for (Map<String,Object> source : sources) {
            try {
                ObjectNode row = (ObjectNode) json.readTree(String.valueOf(source.get("source_json")));
                String rowId = String.valueOf(source.get("device_row_id"));
                row.put("id", rowId);
                if (text(row, "deviceId").isEmpty()) {
                    String known = found.entrySet().stream().filter(item -> rowId.equals(text(item.getValue(), "id")))
                            .map(Map.Entry::getKey).findFirst().orElseGet(() -> "wvp-" + UUID.nameUUIDFromBytes(
                                    (tenant + ":" + protocol + ":" + rowId).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                    if (!found.containsKey(known)) row.put("rowOnly", true);
                    row.put("deviceId", known);
                }
                if (!row.hasNonNull("streamUrl")) row.put("streamUrl", text(row,"url"));
                ObjectNode existing = found.get(text(row, "deviceId"));
                if (existing != null) row.setAll(existing);
                merge(found, row);
            } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
                throw new ServiceException("录像来源数据无法解析", 500);
            }
        }
        int created = 0;
        List<Map<String,Object>> receipts = new ArrayList<>();
        for (Map.Entry<String,ObjectNode> item : found.entrySet()) {
            String id = item.getKey();
            ObjectNode row = item.getValue();
            IotDevice device = devices.selectByDeviceIdUnscoped(id);
            if (device != null && !tenant.equals(device.getTenantId())) continue;
            boolean fresh = device == null;
            if (fresh) {
                device = new IotDevice();
                device.setId(UUID.randomUUID().toString());
                device.setDeviceId(id);
                device.setTenantId(tenant);
                device.setProductId(product.getId());
                device.setProductKey(product.getProductKey());
                device.setModelVersion(Math.max(1, Optional.ofNullable(product.getPublishedVersion()).orElse(1)));
                device.setNodeType("DIRECT");
                device.setDelFlag("0");
                device.setRevision(1);
                device.setCreateTime(new Date());
                device.setDeviceName(StringUtils.left(StringUtils.defaultIfBlank(text(row,"deviceName"), id),128));
            }
            String state = StringUtils.defaultIfBlank(text(row,"online"), text(row,"state"));
            if (!state.isEmpty()) device.setOnlineStatus(Arrays.asList("true","1","ONLINE","ON").contains(state.toUpperCase(Locale.ROOT)) ? "ONLINE" : "OFFLINE");
            else if (fresh) device.setOnlineStatus("UNKNOWN");
            ObjectNode ref = json.createObjectNode();
            ref.put("wvpProtocol", protocol).put("wvpRowId", text(row,"id")).put("deviceId", row.path("rowOnly").asBoolean() ? null : id).put("streamUrl", text(row,"streamUrl"));
            device.setExternalAdapterRefJson(ref.toString());
            device.setUpdateTime(new Date());
            if (fresh) {
                devices.insert(device);
                IotDeviceShadow shadow = new IotDeviceShadow();
                shadow.setTenantId(tenant);
                shadow.setDeviceId(id);
                shadow.setReportedVersion(0L);
                shadow.setDesiredVersion(0L);
                shadow.setDesiredJson("{}");
                shadow.setReportedJson("{}");
                shadow.setUpdatedAt(new Date());
                shadows.insert(shadow);
                created++;
            } else devices.updateById(device);
            Map<String,Object> receipt = new LinkedHashMap<>();
            receipt.put("deviceId",id);
            receipt.put("deviceName",device.getDeviceName());
            receipt.put("onlineStatus",device.getOnlineStatus());
            receipt.put("productId",device.getProductId());
            receipts.add(receipt);
        }
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("syncedCount", receipts.size());
        result.put("createdCount", created);
        result.put("updatedCount", receipts.size()-created);
        result.put("devices",receipts);
        return result;
    }

    private IotProduct cameraProduct(String tenant) {
        IotProduct product = products.selectOne(new QueryWrapper<IotProduct>().eq("tenant_id", tenant)
                .and(query -> query.likeRight("product_key", "VLS-AI-IPC").or().like("name", "AI 摄像机"))
                .orderByAsc("is_template", "id").last("LIMIT 1"));
        if (product != null) return product;
        for (IotProduct template : products.selectVisibleTemplates(tenant)) {
            if ("000000".equals(template.getTenantId()) && "VLS-AI-IPC".equals(template.getProductKey()))
                return productService.cloneFromTemplate(template.getId(), "AI 摄像机");
        }
        throw new ServiceException("未找到官方 VLS-AI-IPC 模板", 404);
    }

    private void discoverRemote(String tenant, String protocol, String authorization, String token, Map<String,ObjectNode> found) {
        HttpHeaders headers = new HttpHeaders();
        if (StringUtils.isNotBlank(authorization)) headers.set("Authorization", authorization);
        if (StringUtils.isNotBlank(token)) headers.set("token", token);
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(wvp.getConnectTimeoutMillis());
        factory.setReadTimeout(wvp.getReadTimeoutMillis());
        RestTemplate http = new RestTemplate(factory);
        String url = StringUtils.removeEnd(wvp.getBaseUrl(), "/") + "/video/cloud-ai/devices/" + protocol;
        try {
            for (int page = 1; ; page++) {
                JsonNode body = http.exchange(url + "?pageNum={page}&pageSize=100", HttpMethod.GET, new HttpEntity<Void>(headers), JsonNode.class, page).getBody();
                if (body == null) return;
                JsonNode data = body.has("data") ? body.path("data") : body;
                JsonNode rows = data.isArray() ? data : data.path("rows");
                if (!rows.isArray()) return;
                for (JsonNode row : rows) {
                    String owner = text(row,"tenantId");
                    if (owner.isEmpty()) owner = text(row,"tenant_id");
                    if (tenant.equals(owner) || (owner.isEmpty() && !headers.isEmpty())) merge(found, row);
                }
                if (rows.size() == 0 || (long)page * 100 >= data.path("total").asLong(rows.size())) break;
            }
        } catch (RestClientException unavailable) {
            // Local tenant-owned catalogs remain available when WVP is offline.
        }
    }

    private void merge(Map<String,ObjectNode> found, JsonNode row) {
        String id = text(row,"deviceId");
        if (id.isEmpty() || id.length() > 64 || !row.isObject()) return;
        ObjectNode camera = found.computeIfAbsent(id, ignored -> json.createObjectNode());
        row.fields().forEachRemaining(field -> {
            if (!field.getValue().isNull() && !field.getValue().asText().isEmpty()) camera.set(field.getKey(), field.getValue());
        });
    }

    private static String text(JsonNode row, String key) { return row.path(key).asText("").trim(); }
}
