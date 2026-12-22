package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotTemplateSummary;
import com.ruoyi.vlstream.pro.iot.entity.IotThingModel;
import com.ruoyi.vlstream.pro.iot.entity.IotTraitTemplate;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotTraitTemplateMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final IotTemplateProtocolService templateProtocols;

    @Autowired
    private IotDeploymentCatalogService catalog;

    @Autowired(required = false)
    private IotProductMediaService mediaService;

    void setMediaService(IotProductMediaService mediaService) {
        this.mediaService = mediaService;
    }

    private IotProduct resolveView(IotProduct product) {
        return mediaService == null || product == null ? product : mediaService.resolveProductViewUrls(product);
    }

    public List<IotTraitTemplate> listTraits() {
        return traitTemplateMapper.selectList(new LambdaQueryWrapper<IotTraitTemplate>()
                .orderByAsc(IotTraitTemplate::getTraitCode));
    }

    public List<Map<String, Object>> listProducts(String keyword, String nodeType) {
        return listProducts(keyword, nodeType, null);
    }

    public List<Map<String, Object>> listProducts(String keyword, String nodeType, String nodeScope) {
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
        } else if ("MAIN".equalsIgnoreCase(StringUtils.trimToEmpty(nodeScope))) {
            query.ne(IotProduct::getNodeType, "SUB_DEVICE");
        }
        query.orderByDesc(IotProduct::getCreateTime);
        List<IotProduct> products = productMapper.selectList(query);

        Map<String, Long> deviceCounts = countDevicesByProduct(tenantId);
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>(products.size());
        for (IotProduct p : products) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("product", resolveView(p));
            item.put("deviceCount", deviceCounts.getOrDefault(p.getId(), 0L));
            result.add(item);
        }
        return result;
    }

    public List<IotProduct> listTemplates() {
        return listTemplates("MAIN");
    }

    public List<IotProduct> listTemplates(String nodeScope) {
        String tenantId = ProAuthContext.requireTenantId();
        return productMapper.selectVisibleTemplatesScoped(tenantId, normalizeTemplateScope(nodeScope));
    }

    public Map<String, Object> pageTemplates(String keyword, String category, String protocolType, int pageNum, int pageSize) {
        return pageTemplates(keyword, category, protocolType, pageNum, pageSize, false, "MAIN");
    }

    public Map<String, Object> pageTemplates(String keyword, String category, String protocolType,
                                             int pageNum, int pageSize, boolean mappedOnly) {
        return pageTemplates(keyword, category, protocolType, pageNum, pageSize, mappedOnly, "MAIN");
    }

    public Map<String, Object> pageTemplates(String keyword, String category, String protocolType,
                                             int pageNum, int pageSize, boolean mappedOnly, String nodeScope) {
        return localPage(keyword, category, protocolType, pageNum, pageSize, mappedOnly, nodeScope, false);
    }

    public Map<String, Object> pageTemplates(String keyword, String category, String protocolType,
            int pageNum, int pageSize, boolean mappedOnly, String nodeScope, String source) {
        if ("TENANT".equalsIgnoreCase(source)) {
            return localPage(keyword, category, protocolType, pageNum, pageSize, mappedOnly, nodeScope, true);
        }
        if (!"PLAZA".equalsIgnoreCase(StringUtils.defaultIfBlank(source, "PLAZA"))) {
            throw new ServiceException("模板来源无效", 400);
        }
        ProAuthContext.requireTenantId();
        return catalog.listPublicThingModels(keyword, category, protocolType, mappedOnly,
            normalizeTemplateScope(nodeScope), pageNum, pageSize);
    }

    private Map<String, Object> localPage(String keyword, String category, String protocolType,
            int pageNum, int pageSize, boolean mappedOnly, String nodeScope, boolean tenantOnly) {
        String tenantId = ProAuthContext.requireTenantId();
        String scope = normalizeTemplateScope(nodeScope);
        Page<IotTemplateSummary> page = productMapper.selectTemplatePage(
            new Page<>(Math.max(1, pageNum), Math.min(100, Math.max(1, pageSize))), tenantId,
            StringUtils.trimToNull(keyword), StringUtils.trimToNull(category), StringUtils.trimToNull(protocolType),
            mappedOnly, scope, tenantOnly);
        Map<String, Object> result = new LinkedHashMap<>();
        if (tenantOnly) {
            page.getRecords().forEach(row -> row.setTemplateSource("TENANT"));
            result.put("source", "TENANT");
        }
        result.put("rows", page.getRecords());
        result.put("total", page.getTotal());
        result.put("categories", productMapper.selectTemplateCategories(tenantId, scope, tenantOnly));
        result.put("protocols", productMapper.selectTemplateProtocols(tenantId, scope, tenantOnly));
        return result;
    }

    private static String normalizeTemplateScope(String nodeScope) {
        String normalized = StringUtils.trimToEmpty(nodeScope).toUpperCase();
        if (normalized.isEmpty() || "MAIN".equals(normalized)) {
            return "MAIN";
        }
        if ("SUB_DEVICE".equals(normalized) || "SUB".equals(normalized)) {
            return "SUB_DEVICE";
        }
        throw new ServiceException("不支持的模板范围参数: " + nodeScope, 400);
    }

    public IotProduct getProduct(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        return resolveView(requireOwnedProduct(productId, tenantId));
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
        product.setName(checkedName(input.getName()));
        product.setVendor(StringUtils.defaultIfBlank(input.getVendor(), "VLStream"));
        applyCatalogueFields(product, input);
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
        draft.setTslJson(tslValidator.validateSchema(mergedTsl).toString());
        draft.setCreateTime(now);
        draft.setUpdateTime(now);
        thingModelMapper.insert(draft);
        return product;
    }

    private static void applyCatalogueFields(IotProduct target, IotProduct input) {
        if (StringUtils.length(input.getCategory()) > 64 || StringUtils.length(input.getSerialParams()) > 128) {
            throw new ServiceException("分类最长 64 字符，串口参数最长 128 字符", 400);
        }
        if (input.getCategory() != null) {
            target.setCategory(input.getCategory().trim());
        }
        if (input.getSerialParams() != null) {
            target.setSerialParams(input.getSerialParams().trim());
        }
    }

    private static String checkedName(String name) {
        if (StringUtils.isBlank(name) || name.trim().length() > 128) {
            throw new ServiceException("设备模型名称需为 1 至 128 个字符", 400);
        }
        return name.trim();
    }

    @Transactional(rollbackFor = Exception.class)
    public IotProduct updateProduct(String productId, IotProduct patch) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct existing = requireOwnedProduct(productId, tenantId, true);
        if (patch == null) {
            return existing;
        }
        applyProductPatch(existing, patch);
        existing.setUpdateTime(new Date());
        normalizeMediaFields(existing);
        productMapper.updateById(existing);
        return resolveView(existing);
    }

    private void normalizeMediaFields(IotProduct product) {
        if (mediaService == null || product == null) {
            return;
        }
        if (product.getIconUrl() != null) {
            product.setIconUrl(mediaService.normalizeIncomingMediaRef(product.getIconUrl()));
        }
        if (product.getCoverImagesJson() != null) {
            product.setCoverImagesJson(mediaService.normalizeIncomingCoverImagesJson(product.getCoverImagesJson()));
        }
    }

    private static void applyProductPatch(IotProduct existing, IotProduct patch) {
        if (patch.getName() != null) {
            existing.setName(checkedName(patch.getName()));
        }
        if (patch.getVendor() != null) {
            existing.setVendor(patch.getVendor());
        }
        applyCatalogueFields(existing, patch);
        if (StringUtils.isNotBlank(patch.getNodeType())) {
            String nextNodeType = patch.getNodeType().trim();
            if ("SUB_DEVICE".equalsIgnoreCase(nextNodeType) && !"SUB_DEVICE".equalsIgnoreCase(existing.getNodeType())) {
                throw new ServiceException("顶级设备模型不能变更为子设备类型，请在主设备编辑页通过「添加子设备」管理子设备", 400);
            }
            existing.setNodeType(nextNodeType);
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
        if (StringUtils.startsWith(templateId, "plaza:")) return clonePlaza(templateId.substring(6), customName, false);
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct template = productMapper.selectVisibleTemplateById(templateId, tenantId);
        if (template == null) {
            throw new ServiceException("模板不存在或无权访问", 404);
        }
        if ("SUB_DEVICE".equalsIgnoreCase(template.getNodeType())) {
            throw new ServiceException("子设备模板不能单独创建顶级设备模型，请在主设备编辑页通过「添加子设备」选用", 400);
        }
        IotThingModel published = thingModelMapper.selectPublishedTemplateVersion(
            template.getId(), template.getTenantId(), template.getPublishedVersion());
        if (published == null || StringUtils.isBlank(published.getTslJson())) {
            throw new ServiceException("模板缺少已发布的物模型版本", 409);
        }
        String name = StringUtils.isNotBlank(customName) ? customName.trim()
            : StringUtils.left(template.getName().replace("（官方样板）", ""), 125) + "-副本";
        return copyModel(template, tenantId, name, published.getTslJson(), false);
    }

    @Transactional(rollbackFor = Exception.class)
    public IotProduct cloneSubDeviceFromTemplate(String templateId, String customName) {
        if (StringUtils.startsWith(templateId, "plaza:")) return clonePlaza(templateId.substring(6), customName, true);
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct template = productMapper.selectVisibleTemplateById(templateId, tenantId);
        if (template == null) {
            throw new ServiceException("子设备模板不存在或无权访问", 404);
        }
        if (!"SUB_DEVICE".equalsIgnoreCase(template.getNodeType())) {
            throw new ServiceException("所选模板不是子设备模板，请从子设备模板库中选择", 400);
        }
        IotThingModel published = thingModelMapper.selectPublishedTemplateVersion(
            template.getId(), template.getTenantId(), template.getPublishedVersion());
        if (published == null || StringUtils.isBlank(published.getTslJson())) {
            throw new ServiceException("子设备模板缺少已发布的物模型版本", 409);
        }
        String cleanBase = template.getName()
            .replace("（网关配套样板）", "")
            .replace("（官方样板）", "")
            .replace("（物模型模板）", "")
            .trim();
        String name = StringUtils.isNotBlank(customName) ? customName.trim()
            : StringUtils.left(StringUtils.defaultIfBlank(cleanBase, template.getName()), 128);
        return copyModel(template, tenantId, name, published.getTslJson(), false);
    }

    @Transactional(rollbackFor = Exception.class)
    public IotProduct saveAsTemplate(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct source = requireOwnedProduct(productId, tenantId);
        String name = StringUtils.left(source.getName(), 121) + "（物模型模板）";
        return copyModel(source, tenantId, name, resolveEffectiveTslJson(source.getId(), tenantId), true);
    }

    private IotProduct clonePlaza(String uid, String customName, boolean subDevice) {
        String tenantId = ProAuthContext.requireTenantId();
        JSONObject detail = catalog.getPublicThingModelDetail(uid);
        IotTemplateSummary source = IotDeploymentCatalogService.summary(detail);
        String node = source.getNodeType();
        if (subDevice ? !"SUB_DEVICE".equals(node) : !"DIRECT".equals(node) && !"GATEWAY".equals(node)) {
            throw new ServiceException(subDevice ? "只能挂接子设备模板" : "顶层只能创建主设备或网关", 400);
        }
        JSONObject tsl = new JSONObject();
        for (String key : new String[]{"properties", "events", "services"}) {
            if (!(detail.get(key) instanceof JSONArray)) throw new ServiceException("物模型定义不完整", 400);
            tsl.set(key, detail.getJSONArray(key));
        }
        IotTemplateProtocolService.checkPortable(source.getName(), source.getProductKey(), uid, source.getTemplateVersion());
        source.setSourceDeploymentUid(uid);
        source.setSourceDeploymentVersion(source.getTemplateVersion());
        String name = StringUtils.defaultIfBlank(customName, subDevice ? StringUtils.left(source.getName(), 128)
            : StringUtils.left(source.getName(), 125) + "-副本");
        return copyModel(source, tenantId, name, tsl.toString(), false, detail);
    }

    private IotProduct copyModel(IotProduct source, String tenantId, String name, String tslJson, boolean asTemplate) {
        return copyModel(source, tenantId, name, tslJson, asTemplate, null);
    }

    private IotProduct copyModel(IotProduct source, String tenantId, String name, String tslJson, boolean asTemplate, JSONObject detail) {
        name = checkedName(name);
        String validated = tslValidator.normalizeAndValidateTsl(tslJson).toString();
        IotTemplateProtocolService.checkPortable(name, source.getVendor(), source.getCategory(), source.getSerialParams(),
            source.getDescription(), source.getDetailHtml(), source.getCoverImagesJson(), source.getIconUrl(),
            source.getTraitCodesJson(), source.getProtocolType(), source.getNodeType(), source.getDataFormat(), validated);
        Date now = new Date();
        IotProduct target = new IotProduct();
        target.setId(UUID.randomUUID().toString());
        target.setTenantId(tenantId);
        target.setProductKey(generateUniqueProductKey((asTemplate ? "TPL-" : "") + source.getProductKey()));
        target.setName(name);
        target.setVendor(source.getVendor());
        applyCatalogueFields(target, source);
        target.setNodeType(source.getNodeType());
        target.setProtocolType(source.getProtocolType());
        target.setDataFormat(source.getDataFormat());
        target.setTraitCodesJson(source.getTraitCodesJson());
        target.setIconUrl(source.getIconUrl());
        target.setCoverImagesJson(source.getCoverImagesJson());
        target.setDescription(source.getDescription());
        target.setDetailHtml(source.getDetailHtml());
        target.setIsTemplate(asTemplate ? 1 : 0);
        target.setSourceTemplateId(source.getId());
        target.setSourceDeploymentUid(source.getSourceDeploymentUid());
        target.setSourceDeploymentVersion(source.getSourceDeploymentVersion());
        target.setPublishedVersion(asTemplate ? 1 : 0);
        target.setStatus(asTemplate ? "PUBLISHED" : "DRAFT");
        target.setRevision(1);
        target.setDelFlag("0");
        target.setCreateBy(ProAuthContext.currentUsername());
        target.setCreateTime(now);
        target.setUpdateTime(now);
        productMapper.insert(target);

        IotThingModel model = new IotThingModel();
        model.setId(UUID.randomUUID().toString());
        model.setTenantId(tenantId);
        model.setProductId(target.getId());
        model.setVersion(1);
        model.setState(target.getStatus());
        model.setTslJson(validated);
        if (asTemplate) {
            model.setPublishedAt(now);
        }
        model.setCreateTime(now);
        model.setUpdateTime(now);
        thingModelMapper.insert(model);
        if (detail == null) templateProtocols.copy(source, target);
        else templateProtocols.importPlaza(detail, target, catalog);
        return target;
    }

    public Map<String, Object> getTslOverview(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct product = requireOwnedProduct(productId, tenantId);
        List<IotThingModel> versions = listModelVersions(product.getId(), tenantId);
        IotThingModel current = versions.isEmpty() ? null : versions.get(0);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("product", resolveView(product));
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
        return saveTsl(productId, rawTslJson, traitCodes, null, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public IotThingModel publishTsl(String productId) {
        return writeTsl(productId, null, null, null, true);
    }

    @Transactional(rollbackFor = Exception.class)
    public IotThingModel saveTsl(String productId, String rawTslJson, List<String> traitCodes,
                                 IotProduct patch, boolean publish) {
        if (StringUtils.isBlank(rawTslJson)) {
            throw new ServiceException("缺少物模型配置", 400);
        }
        return writeTsl(productId, rawTslJson, traitCodes, patch, publish);
    }

    private IotThingModel writeTsl(String productId, String rawTslJson, List<String> traitCodes,
                                   IotProduct patch, boolean publish) {
        String tenantId = ProAuthContext.requireTenantId();
        // Serialize draft edits and publication before reading the latest version.
        IotProduct product = requireOwnedProduct(productId, tenantId, true);
        if (patch != null) {
            applyProductPatch(product, patch);
            normalizeMediaFields(product);
        }
        List<IotThingModel> versions = listModelVersions(product.getId(), tenantId);
        IotThingModel latest = versions.isEmpty() ? null : versions.get(0);
        boolean needsVersion = latest == null || !"DRAFT".equalsIgnoreCase(latest.getState());
        Date now = new Date();
        if (rawTslJson == null) {
            // Legacy publish without a body promotes the existing draft.
            if (latest == null) {
                throw new ServiceException("当前产品尚未定义物模型", 400);
            }
            if (needsVersion) {
                return latest;
            }
            tslValidator.normalizeAndValidateTsl(latest.getTslJson());
        } else {
            List<String> previousTraits = parseTraitCodes(product.getTraitCodesJson());
            List<String> traits = traitCodes != null ? traitCodes : previousTraits;
            // Only merge newly added traits so user-deleted properties/events/services are never resurrected on save/publish.
            List<String> addedTraits = new ArrayList<String>();
            Set<String> prevSet = new HashSet<String>(previousTraits);
            for (String code : traits) {
                if (!prevSet.contains(code)) {
                    addedTraits.add(code);
                }
            }
            JSONObject validated = tslValidator.validateSchema(
                    addedTraits.isEmpty() ? tslValidator.parseTsl(rawTslJson) : mergeTraitsIntoTsl(rawTslJson, addedTraits));
            product.setTraitCodesJson(JSONUtil.toJsonStr(traits));
            if (needsVersion) {
                int nextVersion = latest == null ? 1 : latest.getVersion() + 1;
                latest = new IotThingModel();
                latest.setId(UUID.randomUUID().toString());
                latest.setTenantId(tenantId);
                latest.setProductId(product.getId());
                latest.setVersion(nextVersion);
                latest.setState("DRAFT");
                latest.setCreateTime(now);
            }
            latest.setTslJson(validated.toString());
        }
        if (publish) {
            latest.setState("PUBLISHED");
            latest.setPublishedAt(now);
            product.setPublishedVersion(latest.getVersion());
            product.setStatus("PUBLISHED");
        }
        latest.setUpdateTime(now);
        if (needsVersion) {
            thingModelMapper.insert(latest);
        } else {
            thingModelMapper.updateById(latest);
        }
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
        String protocol = StringUtils.upperCase(StringUtils.defaultIfBlank(product.getProtocolType(), "VLS_MQTT_V3"));
        String nowIso = java.time.Instant.now().toString();
        JSONObject sampleEnvelope = new JSONObject();
        StringBuilder md = new StringBuilder();
        md.append("# ").append(product.getName()).append("（").append(product.getProductKey()).append("）接入对接文档\n\n");
        md.append("- 节点类型：`").append(product.getNodeType()).append("`\n");
        md.append("- 接入协议：`").append(protocol).append("`\n");

        Map<String, Object> doc = new LinkedHashMap<String, Object>();
        doc.put("productKey", product.getProductKey());
        doc.put("productName", product.getName());
        doc.put("protocolType", protocol);

        if ("HTTP_JSON".equals(protocol)) {
            sampleEnvelope.set("properties", sampleProps);
            md.append("- HTTP 上报接口：`POST {origin}/vls/iot/ingest/http/{deviceId}`\n");
            md.append("- 认证请求头：`X-Device-Secret: <device-secret>` 或 `X-Device-Proof: <tenant-binding-proof>`\n\n");
            md.append("## 请求体示例\n\n```json\n").append(JSONUtil.toJsonPrettyStr(sampleEnvelope)).append("\n```\n");
            doc.put("httpEndpoint", "/vls/iot/ingest/http/{deviceId}");
        } else if ("UDP".equals(protocol) || "TCP".equals(protocol) || "TCP_JSON".equals(protocol) || "COAP".equals(protocol)) {
            sampleEnvelope.set("deviceId", "<your-device-id>");
            sampleEnvelope.set("properties", sampleProps);
            String transport = "COAP".equals(protocol) ? "CoAP POST /iot/{deviceId}/telemetry"
                    : ("UDP".equals(protocol) ? "UDP 数据报监听端口（在网关配置中启动）" : "TCP 长连接监听端口（在网关配置中启动）");
            md.append("- 接入方式：`").append(transport).append("`\n\n");
            md.append("## JSON 报文示例（或使用协议编解码器解析二进制/TAG帧）\n\n```json\n")
                    .append(JSONUtil.toJsonPrettyStr(sampleEnvelope)).append("\n```\n");
        } else if ("MODBUS_TCP".equals(protocol) || "MODBUS_RTU".equals(protocol) || "SNMP".equals(protocol)) {
            sampleEnvelope.set("properties", sampleProps);
            md.append("- 接入方式：`平台主动轮询（请在网关配置中填写点位/OID映射并启动）`\n");
            md.append("- 控制说明：`").append("SNMP".equals(protocol) ? "SNMP v1/v2c 当前为只读采集，不支持下行写入" : "Modbus 仅支持已授权可写寄存器的手动属性下发").append("`\n\n");
            md.append("## 解析后属性示例\n\n```json\n").append(JSONUtil.toJsonPrettyStr(sampleEnvelope)).append("\n```\n");
        } else {
            sampleEnvelope.set("protocolVersion", "3.0");
            sampleEnvelope.set("messageId", "msg-uuid-001");
            sampleEnvelope.set("deviceId", "<your-device-id>");
            sampleEnvelope.set("tenantId", tenantId);
            sampleEnvelope.set("tenantBindingProof", "<hmac-sha256-signature>");
            sampleEnvelope.set("action", "property.report");
            sampleEnvelope.set("sentAt", nowIso);
            sampleEnvelope.set("data", sampleProps);
            md.append("- 上行 Topic：`vlstream/v3.0/dev/{deviceId}/up`\n");
            md.append("- 下行 Topic：`vlstream/v3.0/dev/{deviceId}/down`\n\n");
            md.append("## 上报报文示例（property.report）\n\n```json\n")
                    .append(JSONUtil.toJsonPrettyStr(sampleEnvelope)).append("\n```\n");
            doc.put("upTopic", "vlstream/v3.0/dev/{deviceId}/up");
            doc.put("downTopic", "vlstream/v3.0/dev/{deviceId}/down");
        }
        doc.put("samplePayload", sampleEnvelope);
        doc.put("tsl", tsl);
        doc.put("markdown", md.toString());
        return doc;
    }

    public IotProduct requireOwnedProduct(String productId, String tenantId) {
        return requireOwnedProduct(productId, tenantId, false);
    }

    private IotProduct requireOwnedProduct(String productId, String tenantId, boolean lock) {
        if (StringUtils.isBlank(productId)) {
            throw new ServiceException("产品 ID 不能为空", 400);
        }
        IotProduct product = productMapper.selectOne(new LambdaQueryWrapper<IotProduct>()
                .eq(IotProduct::getId, productId)
                .eq(IotProduct::getTenantId, tenantId)
                .eq(IotProduct::getIsTemplate, 0)
                .eq(IotProduct::getDelFlag, "0")
                .last(lock, "FOR UPDATE"));
        if (product == null) {
            throw new ServiceException("设备模型不存在或无权访问", 404);
        }
        return product;
    }

    private JSONObject mergeTraitsIntoTsl(String rawTslJson, List<String> traitCodes) {
        JSONObject base = tslValidator.parseTsl(rawTslJson);
        JSONArray props = base.getJSONArray("properties");
        JSONArray events = base.getJSONArray("events");
        JSONArray services = base.getJSONArray("services");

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
        return base;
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
