package com.ruoyi.vlstream.pro.iot.service;

import com.ruoyi.vlstream.pro.iot.observation.ObservationBindings;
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
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceShadow;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotProductSubModel;
import com.ruoyi.vlstream.pro.iot.entity.IotThingModel;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceCommandLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceShadowMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductSubModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import lombok.Data;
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
    @org.springframework.beans.factory.annotation.Autowired
    private ObservationBindings observations;


    public static final int MAX_CASCADE_DEPTH = 3;

    private final IotDeviceMapper deviceMapper;
    private final IotDeviceShadowMapper shadowMapper;
    private final IotProductService productService;

    @Autowired(required = false)
    private IotProductMapper productMapper;

    @Autowired(required = false)
    private IotThingModelMapper thingModelMapper;

    @Autowired(required = false)
    private IotDeviceCommandLogMapper commandLogMapper;

    @Autowired(required = false)
    private IotProductSubModelService productSubModelService;

    @Autowired(required = false)
    private IotProductSubModelMapper productSubModelMapper;

    @Autowired(required = false)
    private IotTelemetryStore telemetryStore;

    void setProductSubModelMapper(IotProductSubModelMapper productSubModelMapper) {
        this.productSubModelMapper = productSubModelMapper;
    }

    void setTelemetryStore(IotTelemetryStore telemetryStore) {
        this.telemetryStore = telemetryStore;
    }

    void setProductMapper(IotProductMapper productMapper) {
        this.productMapper = productMapper;
    }

    void setThingModelMapper(IotThingModelMapper thingModelMapper) {
        this.thingModelMapper = thingModelMapper;
    }

    void setCommandLogMapper(IotDeviceCommandLogMapper commandLogMapper) {
        this.commandLogMapper = commandLogMapper;
    }

    void setProductSubModelService(IotProductSubModelService productSubModelService) {
        this.productSubModelService = productSubModelService;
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

    /**
     * Read-only runtime blueprint profile for a real device.
     * Returns { bound: false } for unbound devices or when a camera-only reader requests a non-VLSTREAM device.
     * Never auto-enrolls on read.
     */
    public Map<String, Object> getDeviceRuntimeProfile(String deviceId, boolean canReadIot) {
        validateDeviceId(deviceId);
        String cleanId = deviceId.trim();
        String tenantId = ProAuthContext.requireTenantId();

        IotDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getTenantId, tenantId)
                .eq(IotDevice::getDeviceId, cleanId)
                .eq(IotDevice::getDelFlag, "0"));
        if (device == null) {
            Map<String, Object> unbound = new LinkedHashMap<String, Object>();
            unbound.put("bound", false);
            unbound.put("deviceId", cleanId);
            return unbound;
        }
        if (!canReadIot && !isVlstreamRef(device.getExternalAdapterRefJson())) {
            Map<String, Object> unbound = new LinkedHashMap<String, Object>();
            unbound.put("bound", false);
            unbound.put("deviceId", cleanId);
            return unbound;
        }

        IotProduct product = loadOwnedProductSafe(device.getProductId(), tenantId);
        Map<String, IotProduct> tenantProducts = loadProductMapSafe(tenantId);
        if (product != null && StringUtils.isNotBlank(product.getId())) {
            tenantProducts.put(product.getId(), product);
        }

        IotThingModel thingModel = resolveRuntimeThingModel(product, tenantId);
        JSONObject rawTsl = thingModel != null ? parseJsonObjectSafe(thingModel.getTslJson()) : null;
        Map<String, Object> tsl = normalizeRuntimeTsl(rawTsl);

        String modelState;
        if (thingModel != null && StringUtils.isNotBlank(thingModel.getState())) {
            modelState = thingModel.getState().trim().toUpperCase(Locale.ROOT);
        } else if (product != null && product.getPublishedVersion() != null && product.getPublishedVersion() > 0) {
            modelState = "PUBLISHED";
        } else {
            modelState = "DRAFT";
        }
        int modelVersion = 1;
        if (thingModel != null && thingModel.getVersion() != null && thingModel.getVersion() > 0) {
            modelVersion = thingModel.getVersion();
        } else if (product != null && product.getPublishedVersion() != null && product.getPublishedVersion() > 0) {
            modelVersion = product.getPublishedVersion();
        } else if (device.getModelVersion() != null && device.getModelVersion() > 0) {
            modelVersion = device.getModelVersion();
        }

        List<String> traitCodes = product != null
                ? parseJsonStringArray(product.getTraitCodesJson())
                : Collections.<String>emptyList();

        Map<String, Object> shadow = loadShadowReadOnly(tenantId, cleanId);
        List<Map<String, Object>> subDevices = listDeviceSummariesByParent(tenantId, cleanId, tenantProducts);

        Map<String, Object> parentDevice = null;
        List<Map<String, Object>> siblingSubDevices = Collections.emptyList();
        String parentId = StringUtils.trimToNull(device.getParentGatewayDeviceId());
        if (parentId != null) {
            IotDevice parentRow = deviceMapper.selectOne(new LambdaQueryWrapper<IotDevice>()
                    .eq(IotDevice::getTenantId, tenantId)
                    .eq(IotDevice::getDeviceId, parentId)
                    .eq(IotDevice::getDelFlag, "0"));
            if (parentRow != null) {
                parentDevice = toDeviceSummary(parentRow, tenantProducts.get(parentRow.getProductId()));
            } else {
                parentDevice = new LinkedHashMap<String, Object>();
                parentDevice.put("deviceId", parentId);
                parentDevice.put("deviceName", parentId);
                parentDevice.put("onlineStatus", "UNKNOWN");
                parentDevice.put("nodeType", "GATEWAY");
            }
            siblingSubDevices = listDeviceSummariesByParent(tenantId, parentId, tenantProducts);
        }

        List<Map<String, Object>> blueprintSubModels = Collections.emptyList();
        if (product != null && productSubModelService != null && StringUtils.isNotBlank(product.getId())) {
            blueprintSubModels = productSubModelService.listSubModels(product.getId());
        }

        List<IotDeviceCommandLog> commands = Collections.emptyList();
        if (commandLogMapper != null) {
            List<IotDeviceCommandLog> rows = commandLogMapper.selectList(
                    new LambdaQueryWrapper<IotDeviceCommandLog>()
                            .eq(IotDeviceCommandLog::getTenantId, tenantId)
                            .eq(IotDeviceCommandLog::getDeviceId, cleanId)
                            .orderByDesc(IotDeviceCommandLog::getCreatedAt)
                            .last("LIMIT 15"));
            if (rows != null) {
                commands = rows;
            }
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("bound", true);
        if (observations != null) {
            ObservationBindings.Camera binding = observations.find(StringUtils.defaultIfBlank(parentId, cleanId));
            if (binding != null && tenantId.equals(binding.getTenantId())) {
                result.put("dataOnly", binding.isDataOnly());
                boolean flow = parentId == null && !binding.getFlowRules().isEmpty();
                if ("PUBLISHED".equals(modelState) && (flow || ObservationBindings.hasAudioModel(rawTsl))) {
                    result.put("observations", true);
                    result.put("observationCamera", binding.getDeviceId());
                }
            }
        }
        result.put("deviceId", cleanId);
        result.put("device", toSafeDeviceView(device, product));
        result.put("product", toSafeProductView(product));
        result.put("traitCodes", traitCodes);
        result.put("modelState", modelState);
        result.put("modelVersion", modelVersion);
        result.put("tsl", tsl);
        result.put("shadow", shadow);
        result.put("subDevices", subDevices);
        result.put("parentDevice", parentDevice);
        result.put("siblingSubDevices", siblingSubDevices);
        result.put("blueprintSubModels", blueprintSubModels);
        result.put("commands", commands);
        return result;
    }

    public boolean isOwnedVlstreamCamera(String deviceId) {
        if (StringUtils.isBlank(deviceId)) {
            return false;
        }
        String tenantId = ProAuthContext.requireTenantId();
        IotDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getTenantId, tenantId)
                .eq(IotDevice::getDeviceId, deviceId.trim())
                .eq(IotDevice::getDelFlag, "0"));
        return device != null && isVlstreamRef(device.getExternalAdapterRefJson());
    }

    public boolean isOwnedVlstreamCameraOrSubDevice(String deviceId) {
        if (StringUtils.isBlank(deviceId)) {
            return false;
        }
        String tenantId = ProAuthContext.requireTenantId();
        String currentId = deviceId.trim();
        Set<String> visited = new HashSet<String>();
        for (int depth = 0; depth < 4 && StringUtils.isNotBlank(currentId) && visited.add(currentId); depth++) {
            IotDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<IotDevice>()
                    .eq(IotDevice::getTenantId, tenantId)
                    .eq(IotDevice::getDeviceId, currentId)
                    .eq(IotDevice::getDelFlag, "0"));
            if (device == null) {
                return false;
            }
            if (isVlstreamRef(device.getExternalAdapterRefJson())) {
                return true;
            }
            currentId = StringUtils.trimToEmpty(device.getParentGatewayDeviceId());
        }
        return false;
    }

    /**
     * Explicitly bind an unbound device (such as a WVP VLStream camera) to an owned product blueprint,
     * or reassign an existing device to a different owned product without losing topology or shadow state.
     */
    @Transactional(rollbackFor = Exception.class)
    public IotDevice bindDeviceModel(String deviceId, BindDeviceModelRequest req) {
        validateDeviceId(deviceId);
        if (req == null || StringUtils.isBlank(req.getProductId())) {
            throw new ServiceException("请选择要关联的设备模型", 400);
        }
        String cleanId = deviceId.trim();
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct product = productService.requireOwnedProduct(req.getProductId().trim(), tenantId);
        int targetVersion = (product.getPublishedVersion() != null && product.getPublishedVersion() > 0)
                ? product.getPublishedVersion()
                : 1;
        Date now = new Date();

        IotDevice existing = deviceMapper.selectByDeviceIdUnscoped(cleanId);
        if (existing != null) {
            if (!tenantId.equals(existing.getTenantId())) {
                throw new ServiceException("设备ID已被其他租户占用: " + cleanId, 409);
            }
            existing.setProductId(product.getId());
            existing.setProductKey(product.getProductKey());
            existing.setModelVersion(targetVersion);
            String mergedRef = mergeAdapterRef(existing.getExternalAdapterRefJson(), cleanId, req);
            if (mergedRef != null) {
                existing.setExternalAdapterRefJson(mergedRef);
            }
            if (StringUtils.isBlank(existing.getDeviceName()) && StringUtils.isNotBlank(req.getDeviceName())) {
                existing.setDeviceName(StringUtils.left(req.getDeviceName().trim(), 128));
            }
            if (existing.getLongitude() == null && req.getLongitude() != null) {
                existing.setLongitude(req.getLongitude());
            }
            if (existing.getLatitude() == null && req.getLatitude() != null) {
                existing.setLatitude(req.getLatitude());
            }
            if (StringUtils.isBlank(existing.getAddress()) && StringUtils.isNotBlank(req.getAddress())) {
                existing.setAddress(req.getAddress().trim());
            }
            existing.setUpdateTime(now);
            deviceMapper.updateById(existing);
            ensureShadowExists(tenantId, cleanId, now);
            return existing;
        }

        String secret = UUID.randomUUID().toString().replace("-", "");
        String bindingProof = computeBindingProof(cleanId, tenantId, secret);
        IotDevice device = new IotDevice();
        device.setId(UUID.randomUUID().toString());
        device.setTenantId(tenantId);
        device.setDeviceId(cleanId);
        device.setProductId(product.getId());
        device.setProductKey(product.getProductKey());
        device.setModelVersion(targetVersion);
        device.setDeviceName(StringUtils.left(StringUtils.defaultIfBlank(req.getDeviceName(), cleanId), 128));
        device.setNodeType(StringUtils.defaultIfBlank(product.getNodeType(), "DIRECT"));
        device.setOnlineStatus(normalizeBindOnlineStatus(req.getOnlineStatus(), "UNKNOWN"));
        device.setTenantBindingProof(bindingProof);
        device.setDeviceSecretEnc(secret);
        device.setExternalAdapterRefJson(mergeAdapterRef(null, cleanId, req));
        device.setLongitude(req.getLongitude());
        device.setLatitude(req.getLatitude());
        device.setAddress(StringUtils.trimToNull(req.getAddress()));
        device.setRevision(1);
        device.setDelFlag("0");
        device.setCreateBy(ProAuthContext.currentUsername());
        device.setCreateTime(now);
        device.setUpdateTime(now);
        deviceMapper.insert(device);
        ensureShadowExists(tenantId, cleanId, now);
        return device;
    }

    private void ensureShadowExists(String tenantId, String deviceId, Date now) {
        if (shadowMapper == null) {
            return;
        }
        IotDeviceShadow existing = shadowMapper.selectOne(new LambdaQueryWrapper<IotDeviceShadow>()
                .eq(IotDeviceShadow::getTenantId, tenantId)
                .eq(IotDeviceShadow::getDeviceId, deviceId));
        if (existing != null) {
            return;
        }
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
    }

    private IotProduct loadOwnedProductSafe(String productId, String tenantId) {
        if (StringUtils.isBlank(productId)) {
            return null;
        }
        if (productMapper != null) {
            return productMapper.selectOne(new LambdaQueryWrapper<IotProduct>()
                    .eq(IotProduct::getId, productId.trim())
                    .eq(IotProduct::getTenantId, tenantId)
                    .eq(IotProduct::getIsTemplate, 0)
                    .eq(IotProduct::getDelFlag, "0"));
        }
        if (productService != null) {
            try {
                return productService.requireOwnedProduct(productId.trim(), tenantId);
            } catch (ServiceException ignored) {
                return null;
            }
        }
        return null;
    }

    private Map<String, IotProduct> loadProductMapSafe(String tenantId) {
        Map<String, IotProduct> map = new LinkedHashMap<String, IotProduct>();
        if (productMapper == null) {
            return map;
        }
        List<IotProduct> rows = productMapper.selectList(new LambdaQueryWrapper<IotProduct>()
                .eq(IotProduct::getTenantId, tenantId)
                .eq(IotProduct::getIsTemplate, 0)
                .eq(IotProduct::getDelFlag, "0"));
        if (rows != null) {
            for (IotProduct p : rows) {
                if (p != null && StringUtils.isNotBlank(p.getId())) {
                    map.put(p.getId(), p);
                }
            }
        }
        return map;
    }

    private IotThingModel resolveRuntimeThingModel(IotProduct product, String tenantId) {
        if (product == null || thingModelMapper == null || StringUtils.isBlank(product.getId())) {
            return null;
        }
        if (product.getPublishedVersion() != null && product.getPublishedVersion() > 0) {
            IotThingModel published = thingModelMapper.selectOne(new LambdaQueryWrapper<IotThingModel>()
                    .eq(IotThingModel::getTenantId, tenantId)
                    .eq(IotThingModel::getProductId, product.getId())
                    .eq(IotThingModel::getVersion, product.getPublishedVersion())
                    .eq(IotThingModel::getState, "PUBLISHED")
                    .last("LIMIT 1"));
            if (published != null) {
                return published;
            }
        }
        return thingModelMapper.selectOne(new LambdaQueryWrapper<IotThingModel>()
                .eq(IotThingModel::getTenantId, tenantId)
                .eq(IotThingModel::getProductId, product.getId())
                .orderByDesc(IotThingModel::getVersion)
                .last("LIMIT 1"));
    }

    private Map<String, Object> loadShadowReadOnly(String tenantId, String deviceId) {
        Map<String, Object> empty = new LinkedHashMap<String, Object>();
        empty.put("deviceId", deviceId);
        empty.put("reported", Collections.emptyMap());
        empty.put("desired", Collections.emptyMap());
        empty.put("delta", Collections.emptyMap());
        empty.put("metadata", Collections.emptyMap());
        empty.put("reportedVersion", 0L);
        empty.put("desiredVersion", 0L);
        empty.put("updatedAt", null);
        if (shadowMapper == null) {
            return empty;
        }
        IotDeviceShadow shadow = shadowMapper.selectOne(new LambdaQueryWrapper<IotDeviceShadow>()
                .eq(IotDeviceShadow::getTenantId, tenantId)
                .eq(IotDeviceShadow::getDeviceId, deviceId));
        if (shadow == null) {
            return empty;
        }
        JSONObject reported = parseJsonObjectSafe(shadow.getReportedJson());
        if (reported == null) reported = new JSONObject();
        JSONObject desired = parseJsonObjectSafe(shadow.getDesiredJson());
        if (desired == null) desired = new JSONObject();
        JSONObject metadata = parseJsonObjectSafe(shadow.getMetadataJson());
        if (metadata == null) metadata = new JSONObject();
        JSONObject delta = IotShadowService.computeDelta(desired, reported);

        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("deviceId", shadow.getDeviceId());
        view.put("reported", reported);
        view.put("desired", desired);
        view.put("delta", delta);
        view.put("metadata", metadata);
        view.put("reportedVersion", shadow.getReportedVersion() == null ? 0L : shadow.getReportedVersion());
        view.put("desiredVersion", shadow.getDesiredVersion() == null ? 0L : shadow.getDesiredVersion());
        view.put("updatedAt", shadow.getUpdatedAt());
        return view;
    }

    private List<Map<String, Object>> listDeviceSummariesByParent(String tenantId,
                                                                  String parentId,
                                                                  Map<String, IotProduct> tenantProducts) {
        List<IotDevice> rows = deviceMapper.selectList(new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getTenantId, tenantId)
                .eq(IotDevice::getParentGatewayDeviceId, parentId)
                .eq(IotDevice::getDelFlag, "0")
                .orderByDesc(IotDevice::getCreateTime));
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>(rows.size());
        for (IotDevice row : rows) {
            if (row == null || StringUtils.isBlank(row.getDeviceId())) {
                continue;
            }
            result.add(toDeviceSummary(row, tenantProducts.get(row.getProductId())));
        }
        return result;
    }

    private static Map<String, Object> toDeviceSummary(IotDevice row, IotProduct product) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("deviceId", row.getDeviceId());
        map.put("deviceName", StringUtils.defaultIfBlank(row.getDeviceName(), row.getDeviceId()));
        map.put("productId", row.getProductId());
        map.put("productKey", row.getProductKey());
        map.put("productName", product != null ? product.getName() : null);
        map.put("protocolType", product != null ? product.getProtocolType() : null);
        map.put("nodeType", row.getNodeType());
        map.put("onlineStatus", StringUtils.defaultIfBlank(row.getOnlineStatus(), "UNKNOWN"));
        map.put("lastHeartbeatAt", row.getLastHeartbeatAt());
        map.put("address", row.getAddress());
        map.put("parentGatewayDeviceId", row.getParentGatewayDeviceId());
        return map;
    }

    private static Map<String, Object> toSafeDeviceView(IotDevice device, IotProduct product) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("id", device.getId());
        map.put("deviceId", device.getDeviceId());
        map.put("productId", device.getProductId());
        map.put("productKey", device.getProductKey());
        map.put("productName", product != null ? product.getName() : null);
        map.put("protocolType", product != null ? product.getProtocolType() : null);
        map.put("modelVersion", device.getModelVersion());
        map.put("deviceName", device.getDeviceName());
        map.put("nodeType", device.getNodeType());
        map.put("parentGatewayDeviceId", device.getParentGatewayDeviceId());
        map.put("onlineStatus", StringUtils.defaultIfBlank(device.getOnlineStatus(), "UNKNOWN"));
        map.put("lastHeartbeatAt", device.getLastHeartbeatAt());
        map.put("externalAdapterRefJson", device.getExternalAdapterRefJson());
        map.put("longitude", device.getLongitude());
        map.put("latitude", device.getLatitude());
        map.put("address", device.getAddress());
        map.put("createTime", device.getCreateTime());
        map.put("updateTime", device.getUpdateTime());
        return map;
    }

    private static Map<String, Object> toSafeProductView(IotProduct product) {
        if (product == null) {
            return null;
        }
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("id", product.getId());
        map.put("productKey", product.getProductKey());
        map.put("name", product.getName());
        map.put("vendor", product.getVendor());
        map.put("category", product.getCategory());
        map.put("nodeType", product.getNodeType());
        map.put("protocolType", product.getProtocolType());
        map.put("dataFormat", product.getDataFormat());
        map.put("iconUrl", product.getIconUrl());
        map.put("publishedVersion", product.getPublishedVersion());
        map.put("status", product.getStatus());
        return map;
    }

    private static Map<String, Object> normalizeRuntimeTsl(JSONObject raw) {
        Map<String, Object> tsl = new LinkedHashMap<String, Object>();
        JSONArray properties = raw != null && raw.get("properties") instanceof JSONArray
                ? raw.getJSONArray("properties") : new JSONArray();
        JSONArray events = raw != null && raw.get("events") instanceof JSONArray
                ? raw.getJSONArray("events") : new JSONArray();
        JSONArray services = raw != null && raw.get("services") instanceof JSONArray
                ? raw.getJSONArray("services") : new JSONArray();
        tsl.put("properties", properties);
        tsl.put("events", events);
        tsl.put("services", services);
        if (raw != null && raw.get("viewConfig") instanceof JSONObject) {
            tsl.put("viewConfig", raw.getJSONObject("viewConfig"));
        }
        return tsl;
    }

    private static boolean isVlstreamRef(String externalAdapterRefJson) {
        JSONObject ref = parseJsonObjectSafe(externalAdapterRefJson);
        return ref != null && "VLSTREAM".equalsIgnoreCase(ref.getStr("wvpProtocol"));
    }

    private static String mergeAdapterRef(String existingJson, String deviceId, BindDeviceModelRequest req) {
        boolean hasUpdate = StringUtils.isNotBlank(req.getWvpProtocol())
                || StringUtils.isNotBlank(req.getWvpRowId())
                || StringUtils.isNotBlank(req.getStreamUrl());
        if (existingJson == null && !hasUpdate) {
            return null;
        }
        JSONObject ref = parseJsonObjectSafe(existingJson);
        if (ref == null) {
            ref = new JSONObject();
        }
        if (hasUpdate) {
            ref.set("deviceId", deviceId);
        }
        if (StringUtils.isNotBlank(req.getWvpProtocol())) {
            String proto = req.getWvpProtocol().trim().toUpperCase(Locale.ROOT);
            if (!proto.matches("[A-Z0-9_]{1,20}")) {
                throw new ServiceException("无效的摄像机协议", 400);
            }
            ref.set("wvpProtocol", proto);
        }
        if (StringUtils.isNotBlank(req.getWvpRowId())) {
            ref.set("wvpRowId", req.getWvpRowId().trim());
        }
        if (StringUtils.isNotBlank(req.getStreamUrl())) {
            ref.set("streamUrl", req.getStreamUrl().trim());
        }
        return ref.isEmpty() ? null : ref.toString();
    }

    private static String normalizeBindOnlineStatus(String raw, String fallback) {
        String s = StringUtils.trimToEmpty(raw).toUpperCase(Locale.ROOT);
        if ("ONLINE".equals(s) || "TRUE".equals(s) || "1".equals(s)) {
            return "ONLINE";
        }
        if ("OFFLINE".equals(s) || "FALSE".equals(s) || "0".equals(s)) {
            return "OFFLINE";
        }
        return fallback;
    }

    @Data
    public static class BindDeviceModelRequest {
        private String productId;
        private String deviceName;
        private String wvpProtocol;
        private String wvpRowId;
        private String streamUrl;
        private String onlineStatus;
        private Double longitude;
        private Double latitude;
        private String address;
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

        String nodeType = StringUtils.defaultIfBlank(product.getNodeType(),
                StringUtils.defaultIfBlank(input.getNodeType(), "DIRECT"));
        String parentId = StringUtils.trimToNull(input.getParentGatewayDeviceId());
        if ("SUB_DEVICE".equalsIgnoreCase(nodeType) && parentId == null) {
            throw new ServiceException("子设备必须绑定所属主设备ID", 400);
        }
        if (parentId != null) {
            validateSubModelBlueprint(tenantId, parentId, product);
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

        // One-time plaintext credentials returned strictly on creation / rotation.
        device.setIssuedDeviceSecret(secret);
        device.setIssuedBindingProof(bindingProof);
        return device;
    }

    @Transactional(rollbackFor = Exception.class)
    public IotDevice rotateCredentials(String deviceId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotDevice device = requireOwnedDevice(deviceId, tenantId);
        String secret = UUID.randomUUID().toString().replace("-", "");
        String bindingProof = computeBindingProof(device.getDeviceId(), tenantId, secret);
        device.setDeviceSecretEnc(secret);
        device.setTenantBindingProof(bindingProof);
        device.setUpdateTime(new Date());
        deviceMapper.updateById(device);
        device.setIssuedDeviceSecret(secret);
        device.setIssuedBindingProof(bindingProof);
        return device;
    }

    @Transactional(rollbackFor = Exception.class)
    public IotDevice attachSubDevice(String parentDeviceId, String subDeviceId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotDevice parent = requireOwnedDevice(parentDeviceId, tenantId);
        IotDevice sub = requireOwnedDevice(subDeviceId, tenantId);
        int subtreeHeight = computeSubtreeHeight(tenantId, sub.getDeviceId());
        validateParentBinding(tenantId, sub.getDeviceId(), parent.getDeviceId(), subtreeHeight);
        IotProduct subProduct = productService.requireOwnedProduct(sub.getProductId(), tenantId);
        validateSubModelBlueprint(tenantId, parent.getDeviceId(), subProduct);

        Date now = new Date();
        sub.setParentGatewayDeviceId(parent.getDeviceId());
        sub.setUpdateTime(now);
        deviceMapper.updateById(sub);
        return sub;
    }

    private void validateSubModelBlueprint(String tenantId, String parentDeviceId, IotProduct childProduct) {
        if (childProduct == null || !"SUB_DEVICE".equalsIgnoreCase(childProduct.getNodeType())) {
            throw new ServiceException("只有子设备模型（SUB_DEVICE）的设备才能挂载到主设备下", 400);
        }
        if (productSubModelMapper == null) {
            return;
        }
        IotDevice parent = requireOwnedDevice(parentDeviceId, tenantId);
        Long linked = productSubModelMapper.selectCount(new LambdaQueryWrapper<IotProductSubModel>()
                .eq(IotProductSubModel::getTenantId, tenantId)
                .eq(IotProductSubModel::getParentProductId, parent.getProductId())
                .eq(IotProductSubModel::getSubProductId, childProduct.getId()));
        if (linked == null || linked == 0L) {
            throw new ServiceException("子设备所属模型未在主设备模型的「挂载子设备」蓝图中配置，请先在设备模型编辑页添加该子设备模型", 400);
        }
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
        // Release uk_iot_device_id before logical delete so re-registering/re-syncing the same deviceId succeeds.
        String tombstone = "del_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8) + "_" + existing.getDeviceId();
        if (tombstone.length() > 64) {
            tombstone = tombstone.substring(0, 64);
        }
        existing.setDeviceId(tombstone);
        existing.setUpdateTime(new Date());
        deviceMapper.updateById(existing);
        shadowMapper.delete(new LambdaQueryWrapper<IotDeviceShadow>()
                .eq(IotDeviceShadow::getTenantId, tenantId)
                .eq(IotDeviceShadow::getDeviceId, deviceId.trim()));
        if (telemetryStore != null) {
            telemetryStore.deleteDeviceHistory(tenantId, deviceId.trim());
        }
        if (commandLogMapper != null) {
            commandLogMapper.delete(new LambdaQueryWrapper<IotDeviceCommandLog>()
                    .eq(IotDeviceCommandLog::getTenantId, tenantId)
                    .eq(IotDeviceCommandLog::getDeviceId, deviceId.trim()));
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
