package com.ruoyi.vlstream.pro.iot.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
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
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import java.util.*;
import java.nio.charset.StandardCharsets;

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
        return sync(requestedProtocol, null, buildHeaders(authorization, token));
    }

    private static Map<String, String> buildHeaders(String authorization, String token) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Authorization", authorization);
        headers.put("token", token);
        return headers;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> sync(String requestedProtocol, String targetProductId, Map<String, String> forwardHeaders) {
        return sync(requestedProtocol, targetProductId, null, false, forwardHeaders);
    }

    public Map<String, Object> discoverCandidates(String requestedProtocol, String targetProductId, Map<String, String> forwardHeaders) {
        String tenant = ProAuthContext.requireTenantId();
        String protocol = StringUtils.defaultIfBlank(requestedProtocol, "ALL").trim().toUpperCase(Locale.ROOT);
        if (!protocol.matches("[A-Z0-9_]{1,20}")) throw new ServiceException("无效的摄像机协议", 400);
        String cleanTargetProductId = StringUtils.trimToNull(targetProductId);
        if (cleanTargetProductId != null) {
            IotProduct targetProduct = products.selectById(cleanTargetProductId);
            if (targetProduct == null || Integer.valueOf(1).equals(targetProduct.getIsTemplate())) {
                throw new ServiceException("目标产品不存在或是模板", 404);
            }
            if (!tenant.equals(targetProduct.getTenantId())) throw new ServiceException("无权访问其他租户的产品", 403);
        }
        Catalog catalog = new Catalog(tenant, protocol);
        List<String> upstreamErrors = new ArrayList<>();
        discoverRemote(catalog, wvpHeaders(tenant, forwardHeaders), upstreamErrors);
        enrichLocal(catalog);
        if (catalog.found.isEmpty() && !upstreamErrors.isEmpty()) {
            throw new ServiceException("无法从设备管理(WVP)拉取摄像机列表: " + String.join("; ", upstreamErrors), 502);
        }

        Map<String, IotProduct> tenantProducts = new HashMap<>();
        List<IotProduct> prodRows = products.selectList(new QueryWrapper<IotProduct>()
                .eq("tenant_id", tenant).eq("is_template", 0).eq("del_flag", "0"));
        if (prodRows != null) {
            for (IotProduct p : prodRows) {
                if (p != null && p.getId() != null) tenantProducts.put(p.getId(), p);
            }
        }
        Map<String, IotDevice> tenantDevices = new HashMap<>();
        List<IotDevice> devRows = devices.selectList(new QueryWrapper<IotDevice>()
                .eq("tenant_id", tenant).eq("del_flag", "0"));
        if (devRows != null) {
            for (IotDevice d : devRows) {
                if (d != null && d.getDeviceId() != null) tenantDevices.put(d.getDeviceId(), d);
            }
        }

        Map<String, Integer> byProtocol = new LinkedHashMap<>();
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map.Entry<String, ObjectNode> entry : catalog.found.entrySet()) {
            String id = entry.getKey();
            ObjectNode row = entry.getValue();
            IotDevice existing = tenantDevices.get(id);
            if (existing == null) existing = devices.selectByDeviceIdUnscoped(id);
            if (existing != null && !tenant.equals(existing.getTenantId())) continue;

            String effectiveProtocol = text(row, "protocol");
            String currentProductId = existing == null ? null : StringUtils.trimToNull(existing.getProductId());
            IotProduct boundProd = currentProductId == null ? null : tenantProducts.get(currentProductId);
            if (boundProd == null && currentProductId != null) {
                boundProd = products.selectById(currentProductId);
                if (boundProd != null && (!tenant.equals(boundProd.getTenantId()) || Integer.valueOf(1).equals(boundProd.getIsTemplate()))) {
                    boundProd = null;
                }
            }
            String currentProductName = boundProd != null
                    ? boundProd.getName()
                    : (existing != null ? existing.getProductKey() : null);
            String currentProductKey = existing != null
                    ? existing.getProductKey()
                    : (boundProd != null ? boundProd.getProductKey() : null);
            boolean enrolled = existing != null;
            boolean alreadyInTarget = enrolled && cleanTargetProductId != null && cleanTargetProductId.equals(currentProductId);
            String onlineStatus = normalizeOnlineStatus(
                    text(row, "state"),
                    existing != null ? StringUtils.defaultIfBlank(existing.getOnlineStatus(), "UNKNOWN") : "UNKNOWN");

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("deviceId", id);
            item.put("deviceName", StringUtils.left(StringUtils.defaultIfBlank(text(row, "deviceName"), id), 128));
            item.put("protocol", effectiveProtocol);
            item.put("rowId", text(row, "id"));
            item.put("streamUrl", text(row, "streamUrl"));
            item.put("onlineStatus", onlineStatus);
            item.put("enrolled", enrolled);
            item.put("alreadyInTarget", alreadyInTarget);
            item.put("currentProductId", currentProductId);
            item.put("currentProductName", currentProductName);
            item.put("currentProductKey", currentProductKey);
            items.add(item);
            byProtocol.merge(effectiveProtocol, 1, Integer::sum);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("total", items.size());
        result.put("byProtocol", byProtocol);
        result.put("productId", cleanTargetProductId);
        if (!upstreamErrors.isEmpty()) result.put("warnings", upstreamErrors);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> sync(String requestedProtocol,
                                    String targetProductId,
                                    Collection<String> selectedDeviceIds,
                                    boolean reassignExisting,
                                    Map<String, String> forwardHeaders) {
        String tenant = ProAuthContext.requireTenantId();
        String protocol = StringUtils.defaultIfBlank(requestedProtocol, "ALL").trim().toUpperCase(Locale.ROOT);
        if (!protocol.matches("[A-Z0-9_]{1,20}")) throw new ServiceException("无效的摄像机协议", 400);
        IotProduct product;
        if (StringUtils.isNotBlank(targetProductId)) {
            product = products.selectById(targetProductId.trim());
            if (product == null || Integer.valueOf(1).equals(product.getIsTemplate())) {
                throw new ServiceException("目标产品不存在或是模板", 404);
            }
            if (!tenant.equals(product.getTenantId())) throw new ServiceException("无权导入到其他租户的产品", 403);
            if ("SUB_DEVICE".equalsIgnoreCase(product.getNodeType())) {
                throw new ServiceException("摄像机不能导入到子设备模型，请选择主设备或网关模型", 400);
            }
            String proto = StringUtils.upperCase(StringUtils.trimToEmpty(product.getProtocolType()), Locale.ROOT);
            Set<String> industrial = new HashSet<>(Arrays.asList("SNMP", "MODBUS_TCP", "MODBUS_RTU", "MODBUS", "COAP", "SERIAL", "UDP", "TCP", "TCP_JSON"));
            boolean hasVideoTrait = StringUtils.contains(StringUtils.defaultString(product.getTraitCodesJson()), "video_stream");
            if (industrial.contains(proto) && !hasVideoTrait) {
                throw new ServiceException("目标模型协议 (" + proto + ") 未声明视频流能力，请先选择视频协议模型或开通 video_stream 能力", 400);
            }
        } else {
            product = cameraProduct(tenant);
        }
        Set<String> allowedIds = null;
        if (selectedDeviceIds != null) {
            allowedIds = new LinkedHashSet<>();
            for (String candidateId : selectedDeviceIds) {
                String trimmed = StringUtils.trimToNull(candidateId);
                if (trimmed != null) allowedIds.add(trimmed);
            }
            if (allowedIds.isEmpty()) {
                throw new ServiceException("请至少选择一台要导入的摄像机", 400);
            }
        }
        Catalog catalog = new Catalog(tenant, protocol);
        List<String> upstreamErrors = new ArrayList<>();
        discoverRemote(catalog, wvpHeaders(tenant, forwardHeaders), upstreamErrors);
        enrichLocal(catalog);
        if (catalog.found.isEmpty() && !upstreamErrors.isEmpty()) {
            throw new ServiceException("无法从设备管理(WVP)拉取摄像机列表: " + String.join("; ", upstreamErrors), 502);
        }
        Map<String, Integer> byProtocol = new LinkedHashMap<>();
        int created = 0;
        int reassigned = 0;
        List<Map<String,Object>> receipts = new ArrayList<>();
        for (Map.Entry<String,ObjectNode> item : catalog.found.entrySet()) {
            String id = item.getKey();
            if (allowedIds != null && !allowedIds.contains(id)) continue;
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
                device.setNodeType(StringUtils.defaultIfBlank(product.getNodeType(), "DIRECT"));
                device.setDelFlag("0");
                device.setRevision(1);
                device.setCreateTime(new Date());
                device.setDeviceName(StringUtils.left(StringUtils.defaultIfBlank(text(row,"deviceName"), id),128));
                initializeDeviceCredentials(device, tenant);
            } else if (reassignExisting && StringUtils.isNotBlank(targetProductId)
                    && !product.getId().equals(device.getProductId())) {
                device.setProductId(product.getId());
                device.setProductKey(product.getProductKey());
                device.setModelVersion(Math.max(1, Optional.ofNullable(product.getPublishedVersion()).orElse(1)));
                device.setNodeType(StringUtils.defaultIfBlank(product.getNodeType(), "DIRECT"));
                reassigned++;
            }
            String nextStatus = normalizeOnlineStatus(text(row, "state"), fresh ? "UNKNOWN" : null);
            if (nextStatus != null) device.setOnlineStatus(nextStatus);
            String effectiveProtocol = text(row, "protocol");
            ObjectNode ref = parseRefObject(device.getExternalAdapterRefJson());
            boolean sameSource = effectiveProtocol.equals(text(ref, "wvpProtocol"))
                    && (text(row, "id").isEmpty() || text(row, "id").equals(text(ref, "wvpRowId")));
            if (!sameSource || !text(row, "id").isEmpty()) ref.put("wvpRowId", text(row, "id"));
            if (!sameSource || !text(row, "streamUrl").isEmpty()) ref.put("streamUrl", text(row, "streamUrl"));
            ref.put("wvpProtocol", effectiveProtocol).put("deviceId", row.path("rowOnly").asBoolean() ? null : id);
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
                shadow.setMetadataJson("{}");
                shadow.setUpdatedAt(new Date());
                shadows.insert(shadow);
                created++;
            } else devices.updateById(device);
            Map<String,Object> receipt = new LinkedHashMap<>();
            receipt.put("deviceId",id);
            receipt.put("deviceName",device.getDeviceName());
            receipt.put("onlineStatus",device.getOnlineStatus());
            receipt.put("productId",device.getProductId());
            receipt.put("protocol", effectiveProtocol);
            byProtocol.merge(effectiveProtocol, 1, Integer::sum);
            receipts.add(receipt);
        }
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("syncedCount", receipts.size());
        result.put("createdCount", created);
        result.put("updatedCount", receipts.size()-created);
        result.put("reassignedCount", reassigned);
        result.put("devices",receipts);
        result.put("byProtocol", byProtocol);
        result.put("productId", product.getId());
        if (!upstreamErrors.isEmpty()) result.put("warnings", upstreamErrors);
        return result;
    }

    private static String normalizeOnlineStatus(String rawState, String fallback) {
        String state = StringUtils.trimToEmpty(rawState).toUpperCase(Locale.ROOT);
        if (Arrays.asList("TRUE", "1", "ONLINE", "ON").contains(state)) return "ONLINE";
        if (Arrays.asList("FALSE", "0", "OFFLINE", "OFF").contains(state)) return "OFFLINE";
        if ("UNKNOWN".equals(state)) return "UNKNOWN";
        return fallback;
    }

    private IotProduct cameraProduct(String tenant) {
        IotProduct product = products.selectOne(new QueryWrapper<IotProduct>().eq("tenant_id", tenant)
                .eq("is_template", 0)
                .and(query -> query.likeRight("product_key", "VLS-AI-IPC").or().like("name", "AI 摄像机"))
                .orderByAsc("is_template", "id").last("LIMIT 1"));
        if (product != null) return product;
        for (IotProduct template : products.selectVisibleTemplates(tenant)) {
            if ("000000".equals(template.getTenantId()) && "VLS-AI-IPC".equals(template.getProductKey()))
                return productService.cloneFromTemplate(template.getId(), "AI 摄像机");
        }
        throw new ServiceException("未找到官方 VLS-AI-IPC 模板", 404);
    }

    private static String rawToken(String token) {
        String value = StringUtils.trimToEmpty(token);
        return StringUtils.startsWithIgnoreCase(value, "Bearer ") ? value.substring(7).trim() : value;
    }

    private static HttpHeaders wvpHeaders(String tenant, Map<String, String> input) {
        Map<String, String> values = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if (input != null) values.putAll(input);
        HttpHeaders headers = new HttpHeaders();
        String authorization = StringUtils.trimToEmpty(values.get("Authorization"));
        if (!authorization.isEmpty()) headers.set(HttpHeaders.AUTHORIZATION, authorization);
        String local = StringUtils.firstNonBlank(rawToken(values.get("X-VLStream-Token")), rawToken(values.get("token")),
                StringUtils.startsWithIgnoreCase(authorization, "Bearer ") ? rawToken(authorization) : null);
        String platform = StringUtils.firstNonBlank(rawToken(values.get("X-Wvp-Platform-Token")), rawToken(values.get("accesstoken")), local);
        if (platform != null) headers.set("accesstoken", platform);
        if (local != null) headers.set("X-VLStream-Token", local);
        headers.set("tenantid", tenant);
        headers.set("X-WVP-Auth-Source", "vlstream");
        return headers;
    }

    private enum Directory {
        VLSTREAM("/vlstream/device/list"), RTSP("/rtsp/RtspDevice/list"), ONVIF("/onvif/device/list"),
        GB28181("/api/device/query/devices"), ISUP("/isup/lsupDevice/list"), EHOME("/ehome/devices"), CUSTOM("/custom/device/list");

        private final String path;
        Directory(String path) { this.path = path; }
    }

    private void discoverRemote(Catalog catalog, HttpHeaders headers, List<String> errors) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(wvp.getConnectTimeoutMillis());
        factory.setReadTimeout(wvp.getReadTimeoutMillis());
        RestTemplate http = new RestTemplate(factory);
        HttpEntity<Void> request = new HttpEntity<>(headers);
        readDirectory(http, request, "/video/device/list", null, catalog, errors);
        boolean incomplete = !errors.isEmpty();
        for (Directory directory : Directory.values()) {
            if (catalog.accepts(directory.name()) && (incomplete || !catalog.seen.contains(directory.name()))) {
                readDirectory(http, request, directory.path, directory.name(), catalog, errors);
            }
        }
    }

    private void readDirectory(RestTemplate http, HttpEntity<Void> request, String path, String protocol,
                               Catalog catalog, List<String> errors) {
        String paging = "GB28181".equals(protocol) ? "?page={page}&count=100&pageNum={page}&pageSize=100" : "?pageNum={page}&pageSize=100";
        String url = StringUtils.stripEnd(wvp.getBaseUrl(), "/") + path + paging;
        for (int page = 1; ; page++) {
            String location = path + " (page " + page + ")";
            JsonNode body;
            try {
                body = http.exchange(url, HttpMethod.GET, request, JsonNode.class, Collections.singletonMap("page", page)).getBody();
            } catch (RestClientResponseException ex) {
                errors.add(location + ": HTTP " + ex.getRawStatusCode());
                return;
            } catch (RestClientException ex) {
                errors.add(location + ": 请求失败 (" + ex.getClass().getSimpleName() + ")");
                return;
            }
            if (body != null && body.hasNonNull("code") && body.path("code").asInt(-1) != 200 && body.path("code").asInt(-1) != 0) {
                errors.add(location + ": WVP code " + body.path("code").asInt(-1));
                return;
            }
            JsonNode data = body != null && body.hasNonNull("data") ? body.path("data") : body;
            JsonNode rows = data == null || data.isArray() ? data : data.has("rows") ? data.path("rows") : data.path("list");
            if (rows == null || !rows.isArray()) {
                errors.add(location + ": 缺少设备列表");
                return;
            }
            for (JsonNode row : rows) {
                if (!catalog.owned(row)) continue;
                if (protocol != null) catalog.add(protocol, row, row);
                else catalog.addUnified(row);
            }
            long total = data.path("total").asLong(-1);
            if (rows.size() == 0 || data.isArray() || (total < 0 ? rows.size() < 100 : (long) page * 100 >= total)) return;
        }
    }

    private void enrichLocal(Catalog catalog) {
        if (catalog.accepts("VLSTREAM")) {
            for (Map<String,Object> row : jdbc.queryForList("SELECT d.id,d.device_id AS deviceId,d.device_name AS deviceName,d.online, " +
                    "(SELECT s.source_url FROM vls_mqtt_device_stream s WHERE s.tenant_id=d.tenant_id AND s.device_row_id=d.id " +
                    "AND s.is_deleted=0 AND s.available=1 ORDER BY s.is_default DESC,s.id LIMIT 1) AS streamUrl " +
                    "FROM vls_mqtt_device d WHERE d.tenant_id=? AND d.is_deleted=0 ORDER BY d.id", catalog.tenant)) {
                JsonNode source = json.valueToTree(row);
                catalog.add("VLSTREAM", source, source);
            }
        }
        String query = "SELECT protocol,device_row_id,source_json FROM vls_platform_record_source WHERE tenant_id=?";
        boolean all = "ALL".equals(catalog.protocol);
        Object[] args = all ? new Object[]{catalog.tenant} : new Object[]{catalog.tenant, catalog.protocol};
        for (Map<String,Object> source : jdbc.queryForList(query + (all ? "" : " AND protocol=?") + " ORDER BY protocol,device_row_id,stream_id", args)) {
            try {
                JsonNode row = json.readTree(Objects.toString(source.get("source_json"), ""));
                if (row == null || !row.isObject()) throw new ServiceException("录像来源数据无法解析", 500);
                ((ObjectNode) row).put("rowId", Objects.toString(source.get("device_row_id"), ""));
                catalog.add(Objects.toString(source.get("protocol"), ""), row, row);
            } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
                throw new ServiceException("录像来源数据无法解析", 500);
            }
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public IotDevice ensureCameraDevice(String deviceId, String deviceName, String requestedProtocol, String wvpRowId, String streamUrl) {
        String tenant = ProAuthContext.requireTenantId();
        String cleanId = StringUtils.trimToEmpty(deviceId);
        IotDeviceService.validateDeviceId(cleanId);

        String protocol = StringUtils.defaultIfBlank(requestedProtocol, "VLSTREAM").trim().toUpperCase(Locale.ROOT);
        if (!protocol.matches("[A-Z0-9_]{1,20}")) {
            throw new ServiceException("无效的摄像机协议", 400);
        }

        IotDevice existing = devices.selectByDeviceIdUnscoped(cleanId);
        if (existing != null) {
            if (!tenant.equals(existing.getTenantId())) {
                throw new ServiceException("设备ID已被其他租户占用: " + cleanId, 409);
            }
            ObjectNode ref = parseRefObject(existing.getExternalAdapterRefJson());
            if (!ref.hasNonNull("wvpProtocol") || StringUtils.isNotBlank(requestedProtocol)) {
                ref.put("wvpProtocol", protocol);
            }
            ref.put("deviceId", cleanId);
            if (StringUtils.isNotBlank(wvpRowId)) {
                ref.put("wvpRowId", wvpRowId.trim());
            }
            if (StringUtils.isNotBlank(streamUrl)) {
                ref.put("streamUrl", streamUrl.trim());
            }
            existing.setExternalAdapterRefJson(ref.toString());
            if (StringUtils.isBlank(existing.getDeviceName()) && StringUtils.isNotBlank(deviceName)) {
                existing.setDeviceName(StringUtils.left(deviceName.trim(), 128));
            }
            existing.setUpdateTime(new Date());
            devices.updateById(existing);
            return existing;
        }

        IotProduct product = cameraProduct(tenant);
        Date now = new Date();

        ObjectNode ref = json.createObjectNode();
        ref.put("wvpProtocol", protocol);
        ref.put("deviceId", cleanId);
        if (StringUtils.isNotBlank(wvpRowId)) {
            ref.put("wvpRowId", wvpRowId.trim());
        }
        if (StringUtils.isNotBlank(streamUrl)) {
            ref.put("streamUrl", streamUrl.trim());
        }

        IotDevice device = new IotDevice();
        device.setId(UUID.randomUUID().toString());
        device.setTenantId(tenant);
        device.setDeviceId(cleanId);
        device.setProductId(product.getId());
        device.setProductKey(product.getProductKey());
        device.setModelVersion(Math.max(1, Optional.ofNullable(product.getPublishedVersion()).orElse(1)));
        device.setDeviceName(StringUtils.left(StringUtils.defaultIfBlank(deviceName, cleanId), 128));
        device.setNodeType(StringUtils.defaultIfBlank(product.getNodeType(), "DIRECT"));
        device.setOnlineStatus("UNKNOWN");
        initializeDeviceCredentials(device, tenant);
        device.setExternalAdapterRefJson(ref.toString());
        device.setRevision(1);
        device.setDelFlag("0");
        device.setCreateBy(ProAuthContext.currentUsername());
        device.setCreateTime(now);
        device.setUpdateTime(now);
        devices.insert(device);

        IotDeviceShadow shadow = new IotDeviceShadow();
        shadow.setTenantId(tenant);
        shadow.setDeviceId(cleanId);
        shadow.setReportedJson("{}");
        shadow.setDesiredJson("{}");
        shadow.setMetadataJson("{}");
        shadow.setReportedVersion(0L);
        shadow.setDesiredVersion(0L);
        shadow.setUpdatedAt(now);
        shadows.insert(shadow);
        return device;
    }

    private static void initializeDeviceCredentials(IotDevice device, String tenantId) {
        String secret = UUID.randomUUID().toString().replace("-", "");
        device.setDeviceSecretEnc(secret);
        device.setTenantBindingProof(IotDeviceService.computeBindingProof(device.getDeviceId(), tenantId, secret));
    }

    private ObjectNode parseRefObject(String raw) {
        if (StringUtils.isNotBlank(raw)) {
            try {
                JsonNode node = json.readTree(raw);
                if (node != null && node.isObject()) {
                    return (ObjectNode) node;
                }
            } catch (Exception ignored) {
            }
        }
        return json.createObjectNode();
    }

    private static final class Catalog {
        private final String tenant;
        private final String protocol;
        private final Map<String, ObjectNode> found = new TreeMap<>();
        private final Map<String, String> rowIds = new HashMap<>();
        private final Set<String> seen = new HashSet<>();

        Catalog(String tenant, String protocol) {
            this.tenant = tenant;
            this.protocol = protocol;
        }

        boolean accepts(String candidate) {
            return "ALL".equals(protocol) || protocol.equals(candidate);
        }

        boolean owned(JsonNode row) {
            String owner = first(row, "tenantId", "tenant_id");
            return row.isObject() && (owner.isEmpty() || tenant.equals(owner));
        }

        void addUnified(JsonNode row) {
            JsonNode sources = row.path("sources");
            if (sources.isArray() && sources.size() > 0) {
                for (JsonNode source : sources) {
                    if (owned(source)) add(text(source, "protocol"), row, source);
                }
            } else if (row.path("protocols").isArray()) {
                for (JsonNode advertised : row.path("protocols")) add(advertised.asText(), row, row);
            } else {
                add(text(row, "protocol"), row, row);
            }
        }

        void add(String candidate, JsonNode row, JsonNode source) {
            String type = candidate.trim().toUpperCase(Locale.ROOT);
            if (!accepts(type) || type.isEmpty() || "ALL".equals(type)) return;
            String rowId = StringUtils.defaultIfBlank(first(source, "rowId", "id"), first(row, "rowId", "id"));
            rowId = StringUtils.removeStart(rowId, type + ":");
            String alias = type + ":" + rowId;
            String externalId = StringUtils.defaultIfBlank(text(row, "deviceId"), text(source, "deviceId"));
            String id = rowId.isEmpty() ? externalId : rowIds.getOrDefault(alias, externalId);
            if (id.isEmpty()) {
                String identity = rowId.isEmpty() ? "" : alias;
                String group = text(row, "id");
                if (row != source && group.contains(":")) identity = group;
                id = "wvp-" + (identity.isEmpty() ? UUID.randomUUID() : UUID.nameUUIDFromBytes(
                        (tenant + ":" + identity).getBytes(StandardCharsets.UTF_8)));
            }
            if (id.length() > 64 || StringUtils.containsAny(id, '/', '+', '#')) return;
            if (!rowId.isEmpty()) rowIds.putIfAbsent(alias, id);
            seen.add(type);
            ObjectNode camera = found.computeIfAbsent(id, ignored -> JsonNodeFactory.instance.objectNode());
            fill(camera, "deviceName", StringUtils.defaultIfBlank(first(row, "deviceName", "name"), first(source, "deviceName", "name")));
            if (camera.has("protocol") && !type.equals(text(camera, "protocol"))) return;
            if (camera.has("id") && !rowId.isEmpty() && !rowId.equals(text(camera, "id"))) return;
            camera.put("protocol", type);
            if (!camera.has("rowOnly")) camera.put("rowOnly", externalId.isEmpty());
            fill(camera, "id", rowId);
            fill(camera, "state", StringUtils.defaultIfBlank(first(source, "online", "state", "status"), first(row, "online", "status", "state")));
            fill(camera, "streamUrl", StringUtils.defaultIfBlank(first(source, "streamUrl", "url"), first(row, "streamUrl", "url")));
        }

        private static void fill(ObjectNode target, String key, String value) {
            if (!target.has(key) && !value.isEmpty()) target.put(key, value);
        }
    }

    private static String first(JsonNode node, String... names) {
        for (String name : names) {
            String value = text(node, name);
            if (!value.isEmpty()) return value;
        }
        return "";
    }

    private static String text(JsonNode row, String key) { return row.path(key).asText("").trim(); }
}
