package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.crypto.digest.HMac;
import cn.hutool.crypto.digest.HmacAlgorithm;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceShadow;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceShadowMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class IotDeviceService {

    public static final int MAX_CASCADE_DEPTH = 3;

    private final IotDeviceMapper deviceMapper;
    private final IotDeviceShadowMapper shadowMapper;
    private final IotProductService productService;

    @Autowired(required = false)
    private IotProductMapper productMapper;

    void setProductMapper(IotProductMapper productMapper) {
        this.productMapper = productMapper;
    }

    public List<IotDevice> listDevices(String productId, String nodeType, String onlineStatus, String keyword) {
        String tenantId = ProAuthContext.requireTenantId();
        LambdaQueryWrapper<IotDevice> query = new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getTenantId, tenantId)
                .eq(IotDevice::getDelFlag, "0");
        if (StringUtils.isNotBlank(productId)) {
            query.eq(IotDevice::getProductId, productId.trim());
        }
        if (StringUtils.isNotBlank(nodeType)) {
            query.eq(IotDevice::getNodeType, nodeType.trim());
        }
        if (StringUtils.isNotBlank(onlineStatus)) {
            query.eq(IotDevice::getOnlineStatus, onlineStatus.trim());
        }
        if (StringUtils.isNotBlank(keyword)) {
            query.and(w -> w.like(IotDevice::getDeviceName, keyword.trim())
                    .or().like(IotDevice::getDeviceId, keyword.trim()));
        }
        query.orderByDesc(IotDevice::getCreateTime);
        return deviceMapper.selectList(query);
    }

    public IotDevice getDevice(String deviceId) {
        String tenantId = ProAuthContext.requireTenantId();
        return requireOwnedDevice(deviceId, tenantId);
    }

    /** Unbound cameras and legacy models keep the existing WVP detail layout. Never enroll on a read. */
    public Map<String, Object> getPublishedDetailView(String deviceId, boolean canReadIot) {
        validateDeviceId(deviceId);
        IotDeviceMapper.DetailSource source = deviceMapper.selectPublishedDetail(
            ProAuthContext.requireTenantId(), deviceId.trim());
        if (source == null) return Collections.emptyMap();
        if (!canReadIot) {
            JSONObject ref = parseJsonObjectSafe(source.getExternalAdapterRefJson());
            if (ref == null || !"VLSTREAM".equalsIgnoreCase(ref.getStr("wvpProtocol"))) {
                return Collections.emptyMap();
            }
        }

        JSONObject tsl = parseJsonObjectSafe(source.getTslJson());
        JSONObject config = tsl != null ? tsl.getJSONObject("viewConfig") : null;
        JSONObject detail = config != null ? config.getJSONObject("detail") : null;
        if (detail == null || !(detail.get("baseFields") instanceof JSONArray)
                || !(detail.get("properties") instanceof JSONArray)) {
            return Collections.emptyMap();
        }

        Map<String, JSONObject> definitions = new HashMap<>();
        JSONArray properties = tsl.getJSONArray("properties");
        for (int i = 0; properties != null && i < properties.size(); i++) {
            JSONObject prop = properties.getJSONObject(i);
            definitions.put(prop.getStr("identifier"), prop);
        }
        JSONObject shadow = parseJsonObjectSafe(source.getReportedJson());
        Map<String, Object> reported = new LinkedHashMap<>();
        List<Map<String, Object>> selected = new ArrayList<>();
        for (Object key : detail.getJSONArray("properties")) {
            JSONObject prop = definitions.get(key);
            if (prop == null) continue;
            String id = prop.getStr("identifier");
            Map<String, Object> field = new LinkedHashMap<>();
            field.put("identifier", id);
            field.put("name", prop.getStr("name", id));
            field.put("dataType", prop.getStr("dataType"));
            JSONObject specs = prop.getJSONObject("specs");
            Map<String, Object> displaySpecs = new LinkedHashMap<>();
            displaySpecs.put("unit", specs != null ? specs.getStr("unit", "") : "");
            if (specs != null && specs.get("enumMap") instanceof JSONObject) {
                displaySpecs.put("enumMap", specs.getJSONObject("enumMap"));
            }
            field.put("specs", displaySpecs);
            selected.add(field);
            if (shadow != null && shadow.containsKey(id)) reported.put(id, shadow.get(id));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("productId", source.getProductId());
        result.put("version", source.getVersion());
        result.put("view", detail);
        result.put("properties", selected);
        result.put("reported", reported);
        return result;
    }

    public List<IotDevice> listSubDevices(String gatewayDeviceId) {
        String tenantId = ProAuthContext.requireTenantId();
        requireOwnedDevice(gatewayDeviceId, tenantId);
        return deviceMapper.selectList(new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getTenantId, tenantId)
                .eq(IotDevice::getParentGatewayDeviceId, gatewayDeviceId)
                .eq(IotDevice::getDelFlag, "0")
                .orderByDesc(IotDevice::getCreateTime));
    }

    @Transactional(rollbackFor = Exception.class)
    public IotDevice registerDevice(IotDevice input) {
        String tenantId = ProAuthContext.requireTenantId();
        if (input == null || StringUtils.isBlank(input.getProductId()) || StringUtils.isBlank(input.getDeviceName())) {
            throw new ServiceException("所属产品和设备名称不能为空", 400);
        }
        IotProduct product = productService.requireOwnedProduct(input.getProductId(), tenantId);
        String deviceId = StringUtils.isBlank(input.getDeviceId())
                ? "dev-" + UUID.randomUUID().toString().substring(0, 12)
                : input.getDeviceId().trim();
        validateDeviceId(deviceId);

        IotDevice existing = deviceMapper.selectByDeviceIdUnscoped(deviceId);
        if (existing != null) {
            throw new ServiceException("设备ID已存在: " + deviceId, 409);
        }

        String nodeType = StringUtils.defaultIfBlank(input.getNodeType(), product.getNodeType());
        String parentId = StringUtils.trimToNull(input.getParentGatewayDeviceId());
        if ("SUB_DEVICE".equalsIgnoreCase(nodeType) && parentId == null) {
            throw new ServiceException("子设备必须绑定所属主设备ID", 400);
        }
        if (parentId != null) {
            validateParentBinding(tenantId, deviceId, parentId, 1);
        }

        String secret = UUID.randomUUID().toString().replace("-", "");
        String bindingProof = computeBindingProof(deviceId, tenantId, secret);
        Date now = new Date();

        IotDevice device = new IotDevice();
        device.setId(UUID.randomUUID().toString());
        device.setTenantId(tenantId);
        device.setDeviceId(deviceId);
        device.setProductId(product.getId());
        device.setProductKey(product.getProductKey());
        device.setModelVersion(product.getPublishedVersion() != null && product.getPublishedVersion() > 0 ? product.getPublishedVersion() : 1);
        device.setDeviceName(input.getDeviceName().trim());
        device.setNodeType(nodeType);
        device.setParentGatewayDeviceId(parentId);
        device.setOnlineStatus("UNKNOWN");
        device.setTenantBindingProof(bindingProof);
        device.setDeviceSecretEnc(secret);
        device.setExternalAdapterRefJson(input.getExternalAdapterRefJson());
        device.setLongitude(input.getLongitude());
        device.setLatitude(input.getLatitude());
        device.setAddress(input.getAddress());
        device.setRevision(1);
        device.setDelFlag("0");
        device.setCreateBy(ProAuthContext.currentUsername());
        device.setCreateTime(now);
        device.setUpdateTime(now);
        deviceMapper.insert(device);

        IotDeviceShadow shadow = new IotDeviceShadow();
        shadow.setDeviceId(deviceId);
        shadow.setTenantId(tenantId);
        shadow.setReportedJson("{}");
        shadow.setDesiredJson("{}");
        shadow.setMetadataJson("{}");
        shadow.setReportedVersion(0L);
        shadow.setDesiredVersion(0L);
        shadow.setUpdatedAt(now);
        shadowMapper.insert(shadow);

        return device;
    }

    @Transactional(rollbackFor = Exception.class)
    public IotDevice attachSubDevice(String parentDeviceId, String subDeviceId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotDevice parent = requireOwnedDevice(parentDeviceId, tenantId);
        IotDevice sub = requireOwnedDevice(subDeviceId, tenantId);
        int subtreeHeight = computeSubtreeHeight(tenantId, sub.getDeviceId());
        validateParentBinding(tenantId, sub.getDeviceId(), parent.getDeviceId(), subtreeHeight);

        Date now = new Date();
        sub.setParentGatewayDeviceId(parent.getDeviceId());
        sub.setUpdateTime(now);
        deviceMapper.updateById(sub);
        return sub;
    }

    @Transactional(rollbackFor = Exception.class)
    public IotDevice detachSubDevice(String subDeviceId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotDevice sub = requireOwnedDevice(subDeviceId, tenantId);
        Date now = new Date();
        deviceMapper.update(null, new LambdaUpdateWrapper<IotDevice>()
                .eq(IotDevice::getId, sub.getId())
                .eq(IotDevice::getTenantId, tenantId)
                .set(IotDevice::getParentGatewayDeviceId, null)
                .set(IotDevice::getUpdateTime, now));
        sub.setParentGatewayDeviceId(null);
        sub.setUpdateTime(now);
        return sub;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteDevice(String deviceId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotDevice existing = requireOwnedDevice(deviceId, tenantId);
        Long childCount = deviceMapper.selectCount(new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getTenantId, tenantId)
                .eq(IotDevice::getParentGatewayDeviceId, existing.getDeviceId())
                .eq(IotDevice::getDelFlag, "0"));
        if (childCount != null && childCount > 0) {
            throw new ServiceException("该主设备下仍有 " + childCount + " 台子设备，请先解绑、迁移或删除子设备", 400);
        }
        deviceMapper.deleteById(existing.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateOnlineStatus(String tenantId, String deviceId, String status, Date heartbeatAt) {
        IotDevice device = requireOwnedDevice(deviceId, tenantId);
        Date now = heartbeatAt == null ? new Date() : heartbeatAt;
        device.setOnlineStatus(status);
        if ("ONLINE".equalsIgnoreCase(status)) {
            device.setLastHeartbeatAt(now);
        }
        device.setUpdateTime(now);
        deviceMapper.updateById(device);

        if ("OFFLINE".equalsIgnoreCase(status)) {
            Set<String> visited = new HashSet<String>();
            Queue<String> queue = new ArrayDeque<String>();
            visited.add(device.getDeviceId());
            queue.add(device.getDeviceId());
            while (!queue.isEmpty()) {
                String parentId = queue.poll();
                List<IotDevice> children = deviceMapper.selectList(new LambdaQueryWrapper<IotDevice>()
                        .eq(IotDevice::getTenantId, tenantId)
                        .eq(IotDevice::getParentGatewayDeviceId, parentId)
                        .eq(IotDevice::getDelFlag, "0"));
                if (children == null || children.isEmpty()) {
                    continue;
                }
                for (IotDevice child : children) {
                    if (child == null || StringUtils.isBlank(child.getDeviceId()) || !visited.add(child.getDeviceId())) {
                        continue;
                    }
                    child.setOnlineStatus("OFFLINE");
                    child.setUpdateTime(now);
                    deviceMapper.updateById(child);
                    queue.add(child.getDeviceId());
                }
            }
        }
    }

    public Map<String, Object> listDeviceTree(String productId, String nodeType, String onlineStatus,
                                              String keyword, Boolean excludeVideo) {
        String tenantId = ProAuthContext.requireTenantId();
        TreeBuildContext ctx = buildTreeContext(tenantId);

        List<Map<String, Object>> flatMatched = new ArrayList<Map<String, Object>>();
        Set<String> matchedIds = new HashSet<String>();
        for (Map<String, Object> node : ctx.orderedNodes) {
            boolean matches = matchesFilter(node, productId, nodeType, onlineStatus, keyword, null, excludeVideo);
            node.put("_matches", matches);
            if (matches) {
                matchedIds.add(String.valueOf(node.get("deviceId")));
                flatMatched.add(copyFlatNode(node));
            }
        }

        List<Map<String, Object>> filteredRoots = new ArrayList<Map<String, Object>>();
        if (Boolean.TRUE.equals(excludeVideo)) {
            for (Map<String, Object> root : ctx.roots) {
                filteredRoots.addAll(pruneBranchExcludingVideo(root, matchedIds, new HashSet<String>()));
            }
        } else {
            for (Map<String, Object> root : ctx.roots) {
                Map<String, Object> pruned = pruneBranch(root, matchedIds, new HashSet<String>());
                if (pruned != null) {
                    filteredRoots.add(pruned);
                }
            }
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("summary", Boolean.TRUE.equals(excludeVideo) ? buildNonVideoSummary(ctx.orderedNodes) : ctx.summary);
        result.put("items", filteredRoots);
        result.put("flat", flatMatched);
        return result;
    }

    public Map<String, Object> getUnifiedDeviceGraph(String category, String onlineStatus, String keyword) {
        String tenantId = ProAuthContext.requireTenantId();
        TreeBuildContext ctx = buildTreeContext(tenantId);

        List<Map<String, Object>> nodes = new ArrayList<Map<String, Object>>();
        Map<String, Map<String, Object>> keptById = new LinkedHashMap<String, Map<String, Object>>();
        for (Map<String, Object> node : ctx.orderedNodes) {
            if (matchesFilter(node, null, null, onlineStatus, keyword, category, null)) {
                Map<String, Object> graphNode = copyFlatNode(node);
                graphNode.put("id", graphNode.get("deviceId"));
                nodes.add(graphNode);
                keptById.put(String.valueOf(graphNode.get("deviceId")), graphNode);
            }
        }

        List<Map<String, Object>> edges = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> node : nodes) {
            String devId = String.valueOf(node.get("deviceId"));
            String parentId = node.get("parentDeviceId") == null ? null : String.valueOf(node.get("parentDeviceId"));
            if (StringUtils.isNotBlank(parentId) && keptById.containsKey(parentId)) {
                Map<String, Object> parent = keptById.get(parentId);
                Map<String, Object> edge = new LinkedHashMap<String, Object>();
                edge.put("id", parentId + "->" + devId);
                edge.put("from", parentId);
                edge.put("to", devId);
                edge.put("relation", "PARENT_CHILD");
                edge.put("online", "ONLINE".equalsIgnoreCase(String.valueOf(parent.get("onlineStatus")))
                        && "ONLINE".equalsIgnoreCase(String.valueOf(node.get("onlineStatus"))));
                edges.add(edge);
            }
        }

        Map<String, Object> summary = new LinkedHashMap<String, Object>(ctx.summary);
        int iotMainCount = 0;
        for (Map<String, Object> node : ctx.orderedNodes) {
            boolean isVideo = Boolean.TRUE.equals(node.get("isVideoDevice"));
            boolean hasParent = StringUtils.isNotBlank((String) node.get("parentDeviceId"));
            if (!isVideo && !hasParent) {
                iotMainCount++;
            }
        }
        summary.put("iotMainCount", iotMainCount);
        summary.put("subDeviceCount", ctx.summary.get("subCount"));

        Map<String, Object> graph = new LinkedHashMap<String, Object>();
        graph.put("summary", summary);
        graph.put("nodes", nodes);
        graph.put("edges", edges);
        return graph;
    }

    private void validateParentBinding(String tenantId, String childDeviceId, String parentDeviceId, int childSubtreeHeight) {
        if (StringUtils.equals(childDeviceId, parentDeviceId)) {
            throw new ServiceException("不能将设备挂载到自身", 400);
        }
        Set<String> visited = new HashSet<String>();
        String curId = parentDeviceId;
        int parentDepth = 0;
        while (StringUtils.isNotBlank(curId)) {
            if (!visited.add(curId) || StringUtils.equals(curId, childDeviceId)) {
                throw new ServiceException("检测到主从拓扑成环，禁止挂载", 400);
            }
            IotDevice cur = requireOwnedDevice(curId, tenantId);
            parentDepth++;
            curId = StringUtils.trimToNull(cur.getParentGatewayDeviceId());
        }
        if (parentDepth + childSubtreeHeight > MAX_CASCADE_DEPTH) {
            throw new ServiceException("设备级联深度超过最大限制（最多 " + MAX_CASCADE_DEPTH + " 级）", 400);
        }
    }

    private int computeSubtreeHeight(String tenantId, String rootDeviceId) {
        List<IotDevice> all = deviceMapper.selectList(new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getTenantId, tenantId)
                .eq(IotDevice::getDelFlag, "0"));
        if (all == null || all.isEmpty()) {
            return 1;
        }
        Map<String, List<String>> childrenByParent = new HashMap<String, List<String>>();
        for (IotDevice d : all) {
            String p = StringUtils.trimToNull(d.getParentGatewayDeviceId());
            if (p != null && StringUtils.isNotBlank(d.getDeviceId())) {
                childrenByParent.computeIfAbsent(p, k -> new ArrayList<String>()).add(d.getDeviceId());
            }
        }
        return measureSubtreeDepth(rootDeviceId, childrenByParent, new HashSet<String>());
    }

    private static int measureSubtreeDepth(String nodeId, Map<String, List<String>> childrenByParent, Set<String> visited) {
        if (!visited.add(nodeId)) {
            return 0;
        }
        List<String> children = childrenByParent.get(nodeId);
        if (children == null || children.isEmpty()) {
            return 1;
        }
        int maxChild = 0;
        for (String childId : children) {
            int d = measureSubtreeDepth(childId, childrenByParent, visited);
            if (d > maxChild) {
                maxChild = d;
            }
        }
        return 1 + maxChild;
    }

    private TreeBuildContext buildTreeContext(String tenantId) {
        List<IotDevice> devices = deviceMapper.selectList(new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getTenantId, tenantId)
                .eq(IotDevice::getDelFlag, "0")
                .orderByDesc(IotDevice::getCreateTime));
        if (devices == null) {
            devices = Collections.emptyList();
        }
        Map<String, IotProduct> productMap = loadTenantProductMap(tenantId);
        Map<String, Map<String, Object>> shadowMap = loadTenantShadowReportedMap(tenantId);

        Map<String, Map<String, Object>> byDeviceId = new LinkedHashMap<String, Map<String, Object>>();
        List<Map<String, Object>> ordered = new ArrayList<Map<String, Object>>(devices.size());

        int online = 0;
        int offline = 0;
        int videoCount = 0;
        int mainCount = 0;
        int subCount = 0;

        for (IotDevice d : devices) {
            IotProduct prod = productMap.get(d.getProductId());
            List<String> traitCodes = prod == null ? Collections.<String>emptyList() : parseJsonStringArray(prod.getTraitCodesJson());
            JSONObject ref = parseJsonObjectSafe(d.getExternalAdapterRefJson());
            boolean isVideo = isVideoDevice(d, prod, traitCodes, ref);
            String category = resolveCategory(d, prod, traitCodes, isVideo);
            String parentId = StringUtils.trimToNull(d.getParentGatewayDeviceId());

            Map<String, Object> node = new LinkedHashMap<String, Object>();
            node.put("id", d.getId());
            node.put("tenantId", d.getTenantId());
            node.put("deviceId", d.getDeviceId());
            node.put("productId", d.getProductId());
            node.put("productKey", d.getProductKey());
            node.put("productName", prod != null ? prod.getName() : d.getProductKey());
            node.put("protocolType", prod != null ? prod.getProtocolType() : "");
            node.put("modelVersion", d.getModelVersion());
            node.put("deviceName", d.getDeviceName());
            node.put("nodeType", d.getNodeType());
            node.put("parentGatewayDeviceId", parentId);
            node.put("parentDeviceId", parentId);
            node.put("parentDeviceName", null);
            node.put("parentIsVideoDevice", false);
            node.put("onlineStatus", d.getOnlineStatus());
            node.put("lastHeartbeatAt", d.getLastHeartbeatAt());
            node.put("externalAdapterRefJson", d.getExternalAdapterRefJson());
            node.put("externalAdapterRef", ref == null ? Collections.emptyMap() : ref);
            node.put("traitCodes", traitCodes);
            node.put("isVideoDevice", isVideo);
            node.put("category", category);
            node.put("shadowReported", shadowMap.getOrDefault(d.getDeviceId(), Collections.<String, Object>emptyMap()));
            node.put("longitude", d.getLongitude());
            node.put("latitude", d.getLatitude());
            node.put("address", d.getAddress());
            node.put("createTime", d.getCreateTime());
            node.put("updateTime", d.getUpdateTime());
            node.put("subDeviceCount", 0);
            node.put("descendantCount", 0);
            node.put("depth", 1);
            node.put("children", new ArrayList<Map<String, Object>>());

            byDeviceId.put(d.getDeviceId(), node);
            ordered.add(node);

            if ("ONLINE".equalsIgnoreCase(d.getOnlineStatus())) online++;
            else offline++;
            if (isVideo) videoCount++;
            if (parentId == null) mainCount++;
            else subCount++;
        }

        List<Map<String, Object>> roots = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> node : ordered) {
            String parentId = (String) node.get("parentDeviceId");
            Map<String, Object> parent = parentId == null ? null : byDeviceId.get(parentId);
            if (parent != null && !StringUtils.equals(parentId, String.valueOf(node.get("deviceId")))) {
                node.put("parentDeviceName", parent.get("deviceName"));
                node.put("parentIsVideoDevice", Boolean.TRUE.equals(parent.get("isVideoDevice")));
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> children = (List<Map<String, Object>>) parent.get("children");
                children.add(node);
            } else {
                roots.add(node);
            }
        }

        Set<String> depthVisited = new HashSet<String>();
        for (Map<String, Object> root : roots) {
            populateDepthAndCounts(root, 1, depthVisited);
        }

        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        summary.put("total", devices.size());
        summary.put("online", online);
        summary.put("offline", offline);
        summary.put("mainCount", mainCount);
        summary.put("subCount", subCount);
        summary.put("videoCount", videoCount);
        summary.put("otherCount", devices.size() - videoCount);

        TreeBuildContext ctx = new TreeBuildContext();
        ctx.orderedNodes = ordered;
        ctx.roots = roots;
        ctx.summary = summary;
        return ctx;
    }

    @SuppressWarnings("unchecked")
    private static int populateDepthAndCounts(Map<String, Object> node, int depth, Set<String> visited) {
        String devId = String.valueOf(node.get("deviceId"));
        if (!visited.add(devId)) {
            return 0;
        }
        node.put("depth", depth);
        List<Map<String, Object>> children = (List<Map<String, Object>>) node.get("children");
        node.put("subDeviceCount", children.size());
        int descendants = children.size();
        for (Map<String, Object> child : children) {
            descendants += populateDepthAndCounts(child, depth + 1, visited);
        }
        node.put("descendantCount", descendants);
        return descendants;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> pruneBranch(Map<String, Object> node, Set<String> matchedIds, Set<String> visited) {
        String devId = String.valueOf(node.get("deviceId"));
        if (!visited.add(devId)) {
            return null;
        }
        List<Map<String, Object>> keptChildren = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> children = (List<Map<String, Object>>) node.get("children");
        for (Map<String, Object> child : children) {
            Map<String, Object> prunedChild = pruneBranch(child, matchedIds, visited);
            if (prunedChild != null) {
                keptChildren.add(prunedChild);
            }
        }
        boolean selfMatched = matchedIds.contains(devId);
        if (!selfMatched && keptChildren.isEmpty()) {
            return null;
        }
        Map<String, Object> copy = new LinkedHashMap<String, Object>(node);
        copy.remove("_matches");
        copy.put("children", keptChildren);
        copy.put("subDeviceCount", keptChildren.size());
        return copy;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> pruneBranchExcludingVideo(Map<String, Object> node,
                                                                       Set<String> matchedIds,
                                                                       Set<String> visited) {
        String devId = String.valueOf(node.get("deviceId"));
        if (!visited.add(devId)) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> keptChildren = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> children = (List<Map<String, Object>>) node.get("children");
        for (Map<String, Object> child : children) {
            keptChildren.addAll(pruneBranchExcludingVideo(child, matchedIds, visited));
        }
        if (Boolean.TRUE.equals(node.get("isVideoDevice"))) {
            return keptChildren;
        }
        boolean selfMatched = matchedIds.contains(devId);
        if (!selfMatched && keptChildren.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, Object> copy = new LinkedHashMap<String, Object>(node);
        copy.remove("_matches");
        copy.put("children", keptChildren);
        copy.put("subDeviceCount", keptChildren.size());
        return Collections.singletonList(copy);
    }

    private static Map<String, Object> buildNonVideoSummary(List<Map<String, Object>> orderedNodes) {
        int total = 0;
        int online = 0;
        int mainCount = 0;
        int subCount = 0;
        for (Map<String, Object> node : orderedNodes) {
            if (Boolean.TRUE.equals(node.get("isVideoDevice"))) {
                continue;
            }
            total++;
            if ("ONLINE".equalsIgnoreCase(String.valueOf(node.get("onlineStatus")))) {
                online++;
            }
            if (node.get("parentDeviceId") == null) {
                mainCount++;
            } else {
                subCount++;
            }
        }
        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        summary.put("total", total);
        summary.put("online", online);
        summary.put("offline", total - online);
        summary.put("mainCount", mainCount);
        summary.put("subCount", subCount);
        summary.put("videoCount", 0);
        summary.put("otherCount", total);
        return summary;
    }

    private static Map<String, Object> copyFlatNode(Map<String, Object> node) {
        Map<String, Object> copy = new LinkedHashMap<String, Object>(node);
        copy.remove("_matches");
        copy.remove("children");
        return copy;
    }

    private static boolean matchesFilter(Map<String, Object> node, String productId, String nodeType,
                                         String onlineStatus, String keyword, String category, Boolean excludeVideo) {
        if (Boolean.TRUE.equals(excludeVideo) && Boolean.TRUE.equals(node.get("isVideoDevice"))) {
            return false;
        }
        if (StringUtils.isNotBlank(productId) && !StringUtils.equals(productId.trim(), String.valueOf(node.get("productId")))) {
            return false;
        }
        if (StringUtils.isNotBlank(nodeType) && !StringUtils.equalsIgnoreCase(nodeType.trim(), String.valueOf(node.get("nodeType")))) {
            return false;
        }
        if (StringUtils.isNotBlank(onlineStatus) && !StringUtils.equalsIgnoreCase(onlineStatus.trim(), String.valueOf(node.get("onlineStatus")))) {
            return false;
        }
        if (StringUtils.isNotBlank(category) && !StringUtils.equalsIgnoreCase(category.trim(), String.valueOf(node.get("category")))) {
            return false;
        }
        if (StringUtils.isNotBlank(keyword)) {
            String kw = keyword.trim().toLowerCase(Locale.ROOT);
            String haystack = (String.valueOf(node.get("deviceName")) + " "
                    + String.valueOf(node.get("deviceId")) + " "
                    + String.valueOf(node.get("productKey")) + " "
                    + String.valueOf(node.get("productName")) + " "
                    + String.valueOf(node.get("address"))).toLowerCase(Locale.ROOT);
            if (!haystack.contains(kw)) {
                return false;
            }
        }
        return true;
    }

    private Map<String, IotProduct> loadTenantProductMap(String tenantId) {
        Map<String, IotProduct> map = new LinkedHashMap<String, IotProduct>();
        if (productMapper != null) {
            List<IotProduct> rows = productMapper.selectList(new LambdaQueryWrapper<IotProduct>()
                    .eq(IotProduct::getTenantId, tenantId)
                    .eq(IotProduct::getDelFlag, "0"));
            if (rows != null) {
                for (IotProduct p : rows) {
                    map.put(p.getId(), p);
                }
            }
            return map;
        }
        List<Map<String, Object>> wrapped = productService.listProducts(null, null);
        if (wrapped != null) {
            for (Map<String, Object> item : wrapped) {
                Object obj = item.get("product");
                if (obj instanceof IotProduct) {
                    IotProduct p = (IotProduct) obj;
                    map.put(p.getId(), p);
                }
            }
        }
        return map;
    }

    private Map<String, Map<String, Object>> loadTenantShadowReportedMap(String tenantId) {
        Map<String, Map<String, Object>> map = new LinkedHashMap<String, Map<String, Object>>();
        List<IotDeviceShadow> shadows = shadowMapper.selectList(new LambdaQueryWrapper<IotDeviceShadow>()
                .eq(IotDeviceShadow::getTenantId, tenantId));
        if (shadows != null) {
            for (IotDeviceShadow s : shadows) {
                if (s != null && StringUtils.isNotBlank(s.getDeviceId())) {
                    JSONObject obj = parseJsonObjectSafe(s.getReportedJson());
                    map.put(s.getDeviceId(), obj == null ? Collections.<String, Object>emptyMap() : obj);
                }
            }
        }
        return map;
    }

    private static boolean isVideoDevice(IotDevice d, IotProduct prod, List<String> traitCodes, JSONObject ref) {
        if (traitCodes != null && traitCodes.contains("video_stream")) {
            return true;
        }
        if (ref != null && StringUtils.isNotBlank(ref.getStr("wvpProtocol"))) {
            return true;
        }
        String proto = prod == null ? "" : StringUtils.upperCase(StringUtils.trimToEmpty(prod.getProtocolType()), Locale.ROOT);
        return "GB28181".equals(proto) || "RTSP".equals(proto) || "ONVIF".equals(proto) || "ISUP".equals(proto) || "EHOME".equals(proto);
    }

    private static String resolveCategory(IotDevice d, IotProduct prod, List<String> traitCodes, boolean isVideo) {
        if (isVideo) {
            return "VIDEO";
        }
        if ("GATEWAY".equalsIgnoreCase(d.getNodeType())) {
            return "GATEWAY";
        }
        String hay = (StringUtils.defaultString(d.getDeviceName()) + " "
                + StringUtils.defaultString(d.getProductKey()) + " "
                + (prod != null ? StringUtils.defaultString(prod.getName()) : "")).toLowerCase(Locale.ROOT);
        if (hay.contains("梯控") || hay.contains("电梯") || hay.contains("elevator") || hay.contains("lift")) {
            return "ELEVATOR";
        }
        if (hay.contains("开关") || hay.contains("继电器") || hay.contains("插座") || hay.contains("switch") || hay.contains("relay")) {
            return "SWITCH";
        }
        if (hay.contains("传感器") || hay.contains("温湿度") || hay.contains("温度") || hay.contains("湿度") || hay.contains("sensor")) {
            return "SENSOR";
        }
        if (hay.contains("网关") || hay.contains("gateway")) {
            return "GATEWAY";
        }
        return "OTHER";
    }

    private static JSONObject parseJsonObjectSafe(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        try {
            return JSONUtil.parseObj(raw);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static List<String> parseJsonStringArray(String raw) {
        if (StringUtils.isBlank(raw)) {
            return Collections.emptyList();
        }
        try {
            JSONArray arr = JSONUtil.parseArray(raw);
            List<String> list = new ArrayList<String>(arr.size());
            for (int i = 0; i < arr.size(); i++) {
                String v = StringUtils.trimToEmpty(arr.getStr(i));
                if (StringUtils.isNotBlank(v)) {
                    list.add(v);
                }
            }
            return list;
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    private static final class TreeBuildContext {
        List<Map<String, Object>> orderedNodes;
        List<Map<String, Object>> roots;
        Map<String, Object> summary;
    }

    public IotDevice requireOwnedDevice(String deviceId, String tenantId) {
        if (StringUtils.isBlank(deviceId)) {
            throw new ServiceException("设备ID不能为空", 400);
        }
        IotDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getTenantId, tenantId)
                .eq(IotDevice::getDeviceId, deviceId.trim())
                .eq(IotDevice::getDelFlag, "0"));
        if (device == null) {
            throw new ServiceException("设备不存在或无权访问", 404);
        }
        return device;
    }

    public static String computeBindingProof(String deviceId, String tenantId, String secret) {
        HMac hmac = new HMac(HmacAlgorithm.HmacSHA256, secret.getBytes(StandardCharsets.UTF_8));
        return hmac.digestHex(deviceId + ":" + tenantId);
    }

    public static void validateDeviceId(String deviceId) {
        if (StringUtils.isBlank(deviceId)
                || deviceId.contains("/")
                || deviceId.contains("+")
                || deviceId.contains("#")
                || deviceId.length() > 64) {
            throw new ServiceException("非法 deviceId（不可为空、超长或包含 / + #）", 400);
        }
    }
}
