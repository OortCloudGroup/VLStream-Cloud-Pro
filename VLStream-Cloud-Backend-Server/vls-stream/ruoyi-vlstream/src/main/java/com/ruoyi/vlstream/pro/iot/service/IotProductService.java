package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotThingModel;
import com.ruoyi.vlstream.pro.iot.entity.IotTraitTemplate;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotTraitTemplateMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class IotProductService {

    private final IotProductMapper productMapper;
    private final IotThingModelMapper thingModelMapper;
    private final IotTraitTemplateMapper traitTemplateMapper;
    private final IotDeviceMapper deviceMapper;
    private final IotTslValidator tslValidator;

    public List<IotTraitTemplate> listTraits() {
        return traitTemplateMapper.selectList(new LambdaQueryWrapper<IotTraitTemplate>()
                .orderByAsc(IotTraitTemplate::getTraitCode));
    }

    public List<Map<String, Object>> listProducts(String keyword, String nodeType) {
        String tenantId = ProAuthContext.requireTenantId();
        LambdaQueryWrapper<IotProduct> query = new LambdaQueryWrapper<IotProduct>()
                .eq(IotProduct::getTenantId, tenantId)
                .eq(IotProduct::getDelFlag, "0")
                .eq(IotProduct::getIsTemplate, 0);
        if (StringUtils.isNotBlank(keyword)) {
            query.and(w -> w.like(IotProduct::getName, keyword.trim())
                    .or().like(IotProduct::getProductKey, keyword.trim()));
        }
        if (StringUtils.isNotBlank(nodeType)) {
            query.eq(IotProduct::getNodeType, nodeType.trim());
        }
        query.orderByDesc(IotProduct::getCreateTime);
        List<IotProduct> products = productMapper.selectList(query);

        Map<String, Long> deviceCounts = countDevicesByProduct(tenantId);
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>(products.size());
        for (IotProduct p : products) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("product", p);
            item.put("deviceCount", deviceCounts.getOrDefault(p.getId(), 0L));
            result.add(item);
        }
        return result;
    }

    public List<IotProduct> listTemplates() {
        String tenantId = ProAuthContext.requireTenantId();
        return productMapper.selectVisibleTemplates(tenantId);
    }

    public IotProduct getProduct(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        return requireOwnedProduct(productId, tenantId);
    }

    @Transactional(rollbackFor = Exception.class)
    public IotProduct createProduct(IotProduct input, String initialTslJson) {
        String tenantId = ProAuthContext.requireTenantId();
        if (input == null || StringUtils.isBlank(input.getName())) {
            throw new ServiceException("设备模型名称不能为空", 400);
        }
        IotProduct product = new IotProduct();
        product.setId(UUID.randomUUID().toString());
        product.setTenantId(tenantId);
        product.setProductKey(generateUniqueProductKey(input.getProductKey()));
        product.setName(input.getName().trim());
        product.setVendor(StringUtils.defaultIfBlank(input.getVendor(), "VLStream"));
        product.setNodeType(StringUtils.defaultIfBlank(input.getNodeType(), "DIRECT"));
        product.setProtocolType(StringUtils.defaultIfBlank(input.getProtocolType(), "VLS_MQTT_V3"));
        product.setDataFormat(StringUtils.defaultIfBlank(input.getDataFormat(), "TSL_JSON"));
        List<String> traitCodes = parseTraitCodes(input.getTraitCodesJson());
        product.setTraitCodesJson(JSONUtil.toJsonStr(traitCodes));
        product.setIconUrl(StringUtils.defaultIfBlank(input.getIconUrl(), "cpu"));
        product.setCoverImagesJson(StringUtils.defaultIfBlank(input.getCoverImagesJson(), "[]"));
        product.setDescription(input.getDescription());
        product.setDetailHtml(input.getDetailHtml());
        product.setIsTemplate(0);
        product.setPublishedVersion(0);
        product.setStatus("DRAFT");
        product.setRevision(1);
        product.setDelFlag("0");
        product.setCreateBy(ProAuthContext.currentUsername());
        Date now = new Date();
        product.setCreateTime(now);
        product.setUpdateTime(now);
        productMapper.insert(product);

        JSONObject mergedTsl = mergeTraitsIntoTsl(initialTslJson, traitCodes);
        IotThingModel draft = new IotThingModel();
        draft.setId(UUID.randomUUID().toString());
        draft.setTenantId(tenantId);
        draft.setProductId(product.getId());
        draft.setVersion(1);
        draft.setState("DRAFT");
        draft.setTslJson(tslValidator.normalizeAndValidateTsl(mergedTsl.toString()).toString());
        draft.setCreateTime(now);
        draft.setUpdateTime(now);
        thingModelMapper.insert(draft);
        return product;
    }

    @Transactional(rollbackFor = Exception.class)
    public IotProduct updateProduct(String productId, IotProduct patch) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct existing = requireOwnedProduct(productId, tenantId);
        if (patch == null) {
            return existing;
        }
        if (StringUtils.isNotBlank(patch.getName())) {
            existing.setName(patch.getName().trim());
        }
        if (patch.getVendor() != null) {
            existing.setVendor(patch.getVendor());
        }
        if (StringUtils.isNotBlank(patch.getNodeType())) {
            existing.setNodeType(patch.getNodeType().trim());
        }
        if (StringUtils.isNotBlank(patch.getProtocolType())) {
            existing.setProtocolType(patch.getProtocolType().trim());
        }
        if (StringUtils.isNotBlank(patch.getDataFormat())) {
            existing.setDataFormat(patch.getDataFormat().trim());
        }
        if (patch.getIconUrl() != null) {
            existing.setIconUrl(patch.getIconUrl());
        }
        if (patch.getCoverImagesJson() != null) {
            existing.setCoverImagesJson(patch.getCoverImagesJson());
        }
        if (patch.getDescription() != null) {
            existing.setDescription(patch.getDescription());
        }
        if (patch.getDetailHtml() != null) {
            existing.setDetailHtml(patch.getDetailHtml());
        }
        if (patch.getTraitCodesJson() != null) {
            existing.setTraitCodesJson(JSONUtil.toJsonStr(parseTraitCodes(patch.getTraitCodesJson())));
        }
        existing.setUpdateTime(new Date());
        productMapper.updateById(existing);
        return existing;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteProduct(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct existing = requireOwnedProduct(productId, tenantId);
        Long activeDevices = deviceMapper.selectCount(new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getTenantId, tenantId)
                .eq(IotDevice::getProductId, existing.getId())
                .eq(IotDevice::getDelFlag, "0"));
        if (activeDevices != null && activeDevices > 0) {
            throw new ServiceException("该设备模型下仍有 " + activeDevices + " 台设备，请先清理设备后再删除", 400);
        }
        productMapper.deleteById(existing.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public IotProduct cloneFromTemplate(String templateId, String customName) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct template = productMapper.selectVisibleTemplateById(templateId, tenantId);
        if (template == null) {
            throw new ServiceException("模板不存在或无权访问", 404);
        }
        IotThingModel templateModel = thingModelMapper.selectLatestForProductUnscoped(template.getId());
        String tslJson = templateModel != null ? templateModel.getTslJson() : "{\"properties\":[],\"events\":[],\"services\":[]}";

        IotProduct cloned = new IotProduct();
        cloned.setId(UUID.randomUUID().toString());
        cloned.setTenantId(tenantId);
        cloned.setProductKey(generateUniqueProductKey(template.getProductKey()));
        cloned.setName(StringUtils.isNotBlank(customName) ? customName.trim() : template.getName().replace("（官方样板）", "") + "-副本");
        cloned.setVendor(template.getVendor());
        cloned.setNodeType(template.getNodeType());
        cloned.setProtocolType(template.getProtocolType());
        cloned.setDataFormat(template.getDataFormat());
        cloned.setTraitCodesJson(template.getTraitCodesJson());
        cloned.setIconUrl(template.getIconUrl());
        cloned.setCoverImagesJson(template.getCoverImagesJson());
        cloned.setDescription(template.getDescription());
        cloned.setDetailHtml(template.getDetailHtml());
        cloned.setIsTemplate(0);
        cloned.setSourceTemplateId(template.getId());
        cloned.setPublishedVersion(0);
        cloned.setStatus("DRAFT");
        cloned.setRevision(1);
        cloned.setDelFlag("0");
        cloned.setCreateBy(ProAuthContext.currentUsername());
        Date now = new Date();
        cloned.setCreateTime(now);
        cloned.setUpdateTime(now);
        productMapper.insert(cloned);

        IotThingModel draft = new IotThingModel();
        draft.setId(UUID.randomUUID().toString());
        draft.setTenantId(tenantId);
        draft.setProductId(cloned.getId());
        draft.setVersion(1);
        draft.setState("DRAFT");
        draft.setTslJson(tslValidator.normalizeAndValidateTsl(tslJson).toString());
        draft.setCreateTime(now);
        draft.setUpdateTime(now);
        thingModelMapper.insert(draft);
        return cloned;
    }

    @Transactional(rollbackFor = Exception.class)
    public IotProduct saveAsTemplate(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct source = requireOwnedProduct(productId, tenantId);
        String sourceTsl = resolveEffectiveTslJson(source.getId(), tenantId);

        IotProduct tpl = new IotProduct();
        tpl.setId(UUID.randomUUID().toString());
        tpl.setTenantId(tenantId);
        tpl.setProductKey(generateUniqueProductKey("TPL-" + source.getProductKey()));
        tpl.setName(source.getName() + "（物模型模板）");
        tpl.setVendor(source.getVendor());
        tpl.setNodeType(source.getNodeType());
        tpl.setProtocolType(source.getProtocolType());
        tpl.setDataFormat(source.getDataFormat());
        tpl.setTraitCodesJson(source.getTraitCodesJson());
        tpl.setIconUrl(source.getIconUrl());
        tpl.setCoverImagesJson(source.getCoverImagesJson());
        tpl.setDescription(source.getDescription());
        tpl.setDetailHtml(source.getDetailHtml());
        tpl.setIsTemplate(1);
        tpl.setSourceTemplateId(source.getId());
        tpl.setPublishedVersion(1);
        tpl.setStatus("PUBLISHED");
        tpl.setRevision(1);
        tpl.setDelFlag("0");
        tpl.setCreateBy(ProAuthContext.currentUsername());
        Date now = new Date();
        tpl.setCreateTime(now);
        tpl.setUpdateTime(now);
        productMapper.insert(tpl);

        IotThingModel tm = new IotThingModel();
        tm.setId(UUID.randomUUID().toString());
        tm.setTenantId(tenantId);
        tm.setProductId(tpl.getId());
        tm.setVersion(1);
        tm.setState("PUBLISHED");
        tm.setTslJson(tslValidator.normalizeAndValidateTsl(sourceTsl).toString());
        tm.setPublishedAt(now);
        tm.setCreateTime(now);
        tm.setUpdateTime(now);
        thingModelMapper.insert(tm);
        return tpl;
    }

    public Map<String, Object> getTslOverview(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct product = requireOwnedProduct(productId, tenantId);
        List<IotThingModel> versions = listModelVersions(product.getId(), tenantId);
        IotThingModel current = versions.isEmpty() ? null : versions.get(0);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("product", product);
        result.put("currentModel", current);
        result.put("tsl", current != null ? JSONUtil.parseObj(current.getTslJson()) : tslValidator.normalizeAndValidateTsl("{}"));
        result.put("traitCodes", parseTraitCodes(product.getTraitCodesJson()));
        result.put("versions", versions);
        return result;
    }

    public List<IotThingModel> listModelVersions(String productId, String tenantId) {
        return thingModelMapper.selectList(new LambdaQueryWrapper<IotThingModel>()
                .eq(IotThingModel::getTenantId, tenantId)
                .eq(IotThingModel::getProductId, productId)
                .orderByDesc(IotThingModel::getVersion));
    }

    @Transactional(rollbackFor = Exception.class)
    public IotThingModel saveDraftTsl(String productId, String rawTslJson, List<String> traitCodes) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct product = requireOwnedProduct(productId, tenantId);

        List<String> effectiveTraits = traitCodes != null ? traitCodes : parseTraitCodes(product.getTraitCodesJson());
        JSONObject merged = mergeTraitsIntoTsl(rawTslJson, effectiveTraits);
        JSONObject validated = tslValidator.normalizeAndValidateTsl(merged.toString());

        product.setTraitCodesJson(JSONUtil.toJsonStr(effectiveTraits));
        product.setUpdateTime(new Date());
        productMapper.updateById(product);

        List<IotThingModel> versions = listModelVersions(product.getId(), tenantId);
        IotThingModel latest = versions.isEmpty() ? null : versions.get(0);
        Date now = new Date();
        if (latest != null && "DRAFT".equalsIgnoreCase(latest.getState())) {
            latest.setTslJson(validated.toString());
            latest.setUpdateTime(now);
            thingModelMapper.updateById(latest);
            return latest;
        }
        int nextVersion = latest == null ? 1 : (latest.getVersion() + 1);
        IotThingModel draft = new IotThingModel();
        draft.setId(UUID.randomUUID().toString());
        draft.setTenantId(tenantId);
        draft.setProductId(product.getId());
        draft.setVersion(nextVersion);
        draft.setState("DRAFT");
        draft.setTslJson(validated.toString());
        draft.setCreateTime(now);
        draft.setUpdateTime(now);
        thingModelMapper.insert(draft);
        return draft;
    }

    @Transactional(rollbackFor = Exception.class)
    public IotThingModel publishTsl(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct product = requireOwnedProduct(productId, tenantId);
        List<IotThingModel> versions = listModelVersions(product.getId(), tenantId);
        if (versions.isEmpty()) {
            throw new ServiceException("当前产品尚未定义物模型", 400);
        }
        IotThingModel latest = versions.get(0);
        if ("PUBLISHED".equalsIgnoreCase(latest.getState())) {
            return latest;
        }
        tslValidator.normalizeAndValidateTsl(latest.getTslJson());
        Date now = new Date();
        latest.setState("PUBLISHED");
        latest.setPublishedAt(now);
        latest.setUpdateTime(now);
        thingModelMapper.updateById(latest);

        product.setPublishedVersion(latest.getVersion());
        product.setStatus("PUBLISHED");
        product.setUpdateTime(now);
        productMapper.updateById(product);
        return latest;
    }

    public String resolveEffectiveTslJson(String productId, String tenantId) {
        List<IotThingModel> versions = thingModelMapper.selectList(new LambdaQueryWrapper<IotThingModel>()
                .eq(IotThingModel::getTenantId, tenantId)
                .eq(IotThingModel::getProductId, productId)
                .orderByDesc(IotThingModel::getVersion));
        if (versions == null || versions.isEmpty()) {
            return "{\"properties\":[],\"events\":[],\"services\":[]}";
        }
        for (IotThingModel m : versions) {
            if ("PUBLISHED".equalsIgnoreCase(m.getState())) {
                return m.getTslJson();
            }
        }
        return versions.get(0).getTslJson();
    }

    /**
     * Returns the latest TSL schema (draft if newer than published) for interactive design-time Feed simulation.
     */
    public String resolveLatestTslJson(String productId, String tenantId) {
        List<IotThingModel> versions = thingModelMapper.selectList(new LambdaQueryWrapper<IotThingModel>()
                .eq(IotThingModel::getTenantId, tenantId)
                .eq(IotThingModel::getProductId, productId)
                .orderByDesc(IotThingModel::getVersion));
        if (versions == null || versions.isEmpty()) {
            return "{\"properties\":[],\"events\":[],\"services\":[]}";
        }
        return versions.get(0).getTslJson();
    }

    public Map<String, Object> generateIntegrationDoc(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct product = requireOwnedProduct(productId, tenantId);
        String tslJson = resolveEffectiveTslJson(product.getId(), tenantId);
        JSONObject tsl = tslValidator.normalizeAndValidateTsl(tslJson);

        JSONObject sampleProps = new JSONObject();
        JSONArray props = tsl.getJSONArray("properties");
        for (int i = 0; i < props.size(); i++) {
            JSONObject p = props.getJSONObject(i);
            String dt = p.getStr("dataType");
            if ("BOOL".equals(dt)) sampleProps.set(p.getStr("identifier"), true);
            else if ("INT".equals(dt)) sampleProps.set(p.getStr("identifier"), 1);
            else if ("DOUBLE".equals(dt) || "FLOAT".equals(dt) || "NUMERIC".equals(dt)) sampleProps.set(p.getStr("identifier"), 25.5);
            else sampleProps.set(p.getStr("identifier"), "sample");
        }
        JSONObject sampleEnvelope = new JSONObject();
        sampleEnvelope.set("protocolVersion", "3.0");
        sampleEnvelope.set("messageId", "msg-uuid-001");
        sampleEnvelope.set("deviceId", "<your-device-id>");
        sampleEnvelope.set("tenantId", tenantId);
        sampleEnvelope.set("tenantBindingProof", "<hmac-sha256-signature>");
        sampleEnvelope.set("action", "property.report");
        sampleEnvelope.set("sentAt", "2026-12-09T02:00:00Z");
        sampleEnvelope.set("data", sampleProps);

        StringBuilder md = new StringBuilder();
        md.append("# ").append(product.getName()).append("（").append(product.getProductKey()).append("）接入对接文档\n\n");
        md.append("- 节点类型：`").append(product.getNodeType()).append("`\n");
        md.append("- 接入协议：`").append(product.getProtocolType()).append("`\n");
        md.append("- 上行 Topic：`vlstream/v3.0/dev/{deviceId}/up`\n");
        md.append("- 下行 Topic：`vlstream/v3.0/dev/{deviceId}/down`\n\n");
        md.append("## 上报报文示例（property.report）\n\n```json\n")
                .append(JSONUtil.toJsonPrettyStr(sampleEnvelope)).append("\n```\n");

        Map<String, Object> doc = new LinkedHashMap<String, Object>();
        doc.put("productKey", product.getProductKey());
        doc.put("productName", product.getName());
        doc.put("upTopic", "vlstream/v3.0/dev/{deviceId}/up");
        doc.put("downTopic", "vlstream/v3.0/dev/{deviceId}/down");
        doc.put("samplePayload", sampleEnvelope);
        doc.put("tsl", tsl);
        doc.put("markdown", md.toString());
        return doc;
    }

    public IotProduct requireOwnedProduct(String productId, String tenantId) {
        if (StringUtils.isBlank(productId)) {
            throw new ServiceException("产品 ID 不能为空", 400);
        }
        IotProduct product = productMapper.selectOne(new LambdaQueryWrapper<IotProduct>()
                .eq(IotProduct::getId, productId)
                .eq(IotProduct::getTenantId, tenantId)
                .eq(IotProduct::getDelFlag, "0"));
        if (product == null) {
            throw new ServiceException("设备模型不存在或无权访问", 404);
        }
        return product;
    }

    private JSONObject mergeTraitsIntoTsl(String rawTslJson, List<String> traitCodes) {
        JSONObject base = StringUtils.isBlank(rawTslJson) ? new JSONObject() : JSONUtil.parseObj(rawTslJson);
        JSONArray props = base.getJSONArray("properties") != null ? base.getJSONArray("properties") : new JSONArray();
        JSONArray events = base.getJSONArray("events") != null ? base.getJSONArray("events") : new JSONArray();
        JSONArray services = base.getJSONArray("services") != null ? base.getJSONArray("services") : new JSONArray();

        if (traitCodes != null && !traitCodes.isEmpty()) {
            List<IotTraitTemplate> traits = traitTemplateMapper.selectList(
                    new LambdaQueryWrapper<IotTraitTemplate>().in(IotTraitTemplate::getTraitCode, traitCodes));
            Set<String> propIds = collectIds(props);
            Set<String> eventIds = collectIds(events);
            Set<String> svcIds = collectIds(services);
            for (IotTraitTemplate trait : traits) {
                appendMissing(props, propIds, trait.getPropertiesJson());
                appendMissing(events, eventIds, trait.getEventsJson());
                appendMissing(services, svcIds, trait.getServicesJson());
            }
        }
        JSONObject merged = new JSONObject();
        merged.set("properties", props);
        merged.set("events", events);
        merged.set("services", services);
        return merged;
    }

    private static Set<String> collectIds(JSONArray arr) {
        Set<String> ids = new HashSet<String>();
        for (int i = 0; i < arr.size(); i++) {
            JSONObject obj = arr.getJSONObject(i);
            if (obj != null && StringUtils.isNotBlank(obj.getStr("identifier"))) {
                ids.add(obj.getStr("identifier"));
            }
        }
        return ids;
    }

    private static void appendMissing(JSONArray target, Set<String> existingIds, String jsonArrStr) {
        if (StringUtils.isBlank(jsonArrStr)) {
            return;
        }
        JSONArray src = JSONUtil.parseArray(jsonArrStr);
        for (int i = 0; i < src.size(); i++) {
            JSONObject obj = src.getJSONObject(i);
            if (obj == null) {
                continue;
            }
            String id = obj.getStr("identifier");
            if (StringUtils.isNotBlank(id) && existingIds.add(id)) {
                target.add(obj);
            }
        }
    }

    private static List<String> parseTraitCodes(String traitCodesJson) {
        if (StringUtils.isBlank(traitCodesJson)) {
            return Collections.emptyList();
        }
        try {
            JSONArray arr = JSONUtil.parseArray(traitCodesJson);
            List<String> list = new ArrayList<String>();
            for (int i = 0; i < arr.size(); i++) {
                String code = StringUtils.trimToEmpty(arr.getStr(i));
                if (StringUtils.isNotBlank(code) && !list.contains(code)) {
                    list.add(code);
                }
            }
            return list;
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    private Map<String, Long> countDevicesByProduct(String tenantId) {
        List<IotDevice> devices = deviceMapper.selectList(new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getTenantId, tenantId)
                .eq(IotDevice::getDelFlag, "0"));
        Map<String, Long> counts = new HashMap<String, Long>();
        if (devices != null) {
            for (IotDevice d : devices) {
                counts.put(d.getProductId(), counts.getOrDefault(d.getProductId(), 0L) + 1L);
            }
        }
        return counts;
    }

    public String resolveProductKeyBestEffort(String productId, String tenantId) {
        if (StringUtils.isAnyBlank(productId, tenantId)) {
            return "";
        }
        try {
            IotProduct product = productMapper.selectByIdScoped(productId, tenantId);
            if (product != null && StringUtils.isNotBlank(product.getProductKey())) {
                return product.getProductKey().trim();
            }
            IotProduct fallback = productMapper.selectOne(new LambdaQueryWrapper<IotProduct>()
                    .eq(IotProduct::getId, productId)
                    .eq(IotProduct::getTenantId, tenantId)
                    .last("LIMIT 1"));
            return fallback != null && StringUtils.isNotBlank(fallback.getProductKey())
                    ? fallback.getProductKey().trim() : "";
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String generateUniqueProductKey(String hint) {
        String prefix = StringUtils.isBlank(hint) ? "VLS"
                : hint.replaceAll("[^A-Za-z0-9_-]", "").toUpperCase();
        if (prefix.length() > 20) {
            prefix = prefix.substring(0, 20);
        }
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }
}
