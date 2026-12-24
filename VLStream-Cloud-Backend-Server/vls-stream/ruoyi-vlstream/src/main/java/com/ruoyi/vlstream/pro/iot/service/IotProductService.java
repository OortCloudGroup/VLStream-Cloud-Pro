package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotProductSubModel;
import com.ruoyi.vlstream.pro.iot.entity.IotProtocolCodec;
import com.ruoyi.vlstream.pro.iot.entity.IotRouteRule;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleTrigger;
import com.ruoyi.vlstream.pro.iot.entity.IotScheduleTask;
import com.ruoyi.vlstream.pro.iot.entity.IotTemplateSummary;
import com.ruoyi.vlstream.pro.iot.entity.IotThingModel;
import com.ruoyi.vlstream.pro.iot.entity.IotTraitTemplate;
import com.ruoyi.vlstream.pro.iot.entity.IotVideoRestreamTask;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotGatewayEndpointMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductSubModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleTriggerMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleTaskMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotTraitTemplateMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotVideoRestreamTaskMapper;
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

    @Autowired(required = false)
    private IotGatewayEndpointMapper gatewayEndpointMapper;

    @Autowired(required = false)
    private IotVideoRestreamTaskMapper videoRestreamTaskMapper;

    @Autowired(required = false)
    private IotProductSubModelMapper productSubModelMapper;

    @Autowired(required = false)
    private IotRuleTriggerMapper ruleTriggerMapper;

    @Autowired(required = false)
    private IotScheduleTaskMapper scheduleTaskMapper;

    @Autowired(required = false)
    private IotRouteRuleMapper routeRuleMapper;

    @Autowired(required = false)
    private IotProtocolCodecMapper protocolCodecMapper;

    void setMediaService(IotProductMediaService mediaService) {
        this.mediaService = mediaService;
    }

    void setCleanupMappers(IotGatewayEndpointMapper gatewayEndpointMapper,
                           IotVideoRestreamTaskMapper videoRestreamTaskMapper,
                           IotProductSubModelMapper productSubModelMapper,
                           IotRuleTriggerMapper ruleTriggerMapper,
                           IotScheduleTaskMapper scheduleTaskMapper,
                           IotRouteRuleMapper routeRuleMapper,
                           IotProtocolCodecMapper protocolCodecMapper) {
        this.gatewayEndpointMapper = gatewayEndpointMapper;
        this.videoRestreamTaskMapper = videoRestreamTaskMapper;
        this.productSubModelMapper = productSubModelMapper;
        this.ruleTriggerMapper = ruleTriggerMapper;
        this.scheduleTaskMapper = scheduleTaskMapper;
        this.routeRuleMapper = routeRuleMapper;
        this.protocolCodecMapper = protocolCodecMapper;
    }

    private static void validateNodeTypeAndProtocol(String nodeType, String protocolType, boolean isCreate) {
        String normNode = StringUtils.upperCase(StringUtils.defaultIfBlank(nodeType, "DIRECT").trim());
        String normProto = StringUtils.upperCase(StringUtils.defaultIfBlank(protocolType, "VLS_MQTT_V3").trim());
        if (isCreate && "SERIAL".equals(normProto)) {
            throw new ServiceException("不再支持新建 SERIAL 协议模型，串口传感器请使用 MODBUS_RTU（经串口服务器透传）", 400);
        }
        if ("GATEWAY".equals(normNode) && ("GB28181".equals(normProto) || "RTSP".equals(normProto))) {
            throw new ServiceException("网关主设备不支持直接选择 " + normProto + " 协议，请改用联网主设备或通过子设备接入", 400);
        }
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
        String nodeType = StringUtils.defaultIfBlank(input.getNodeType(), "DIRECT");
        String protocolType = StringUtils.defaultIfBlank(input.getProtocolType(), "VLS_MQTT_V3");
        validateNodeTypeAndProtocol(nodeType, protocolType, true);
        product.setNodeType(nodeType);
        product.setProtocolType(protocolType);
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
        if (StringUtils.isNotBlank(patch.getNodeType()) || StringUtils.isNotBlank(patch.getProtocolType())) {
            validateNodeTypeAndProtocol(existing.getNodeType(), existing.getProtocolType(), false);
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
        String pid = existing.getId();
        if (gatewayEndpointMapper != null) {
            Long runningGateways = gatewayEndpointMapper.selectCount(new LambdaQueryWrapper<IotGatewayEndpoint>()
                    .eq(IotGatewayEndpoint::getTenantId, tenantId)
                    .eq(IotGatewayEndpoint::getProductId, pid)
                    .eq(IotGatewayEndpoint::getStatus, "RUNNING")
                    .eq(IotGatewayEndpoint::getDelFlag, "0"));
            if (runningGateways != null && runningGateways > 0) {
                throw new ServiceException("请先停止运行中的协议采集/监听配置再删除模型", 409);
            }
        }
        if (videoRestreamTaskMapper != null) {
            Long pushingRestreams = videoRestreamTaskMapper.selectCount(new LambdaQueryWrapper<IotVideoRestreamTask>()
                    .eq(IotVideoRestreamTask::getTenantId, tenantId)
                    .eq(IotVideoRestreamTask::getProductId, pid)
                    .eq(IotVideoRestreamTask::getStatus, "PUSHING")
                    .eq(IotVideoRestreamTask::getDelFlag, "0"));
            if (pushingRestreams != null && pushingRestreams > 0) {
                throw new ServiceException("请先停止推流中的转推任务再删除模型", 409);
            }
        }
        if (gatewayEndpointMapper != null) {
            gatewayEndpointMapper.delete(new LambdaQueryWrapper<IotGatewayEndpoint>()
                    .eq(IotGatewayEndpoint::getTenantId, tenantId)
                    .eq(IotGatewayEndpoint::getProductId, pid));
        }
        if (videoRestreamTaskMapper != null) {
            videoRestreamTaskMapper.delete(new LambdaQueryWrapper<IotVideoRestreamTask>()
                    .eq(IotVideoRestreamTask::getTenantId, tenantId)
                    .eq(IotVideoRestreamTask::getProductId, pid));
        }
        if (ruleTriggerMapper != null) {
            ruleTriggerMapper.delete(new LambdaQueryWrapper<IotRuleTrigger>()
                    .eq(IotRuleTrigger::getTenantId, tenantId)
                    .eq(IotRuleTrigger::getProductId, pid));
        }
        if (scheduleTaskMapper != null) {
            scheduleTaskMapper.delete(new LambdaQueryWrapper<IotScheduleTask>()
                    .eq(IotScheduleTask::getTenantId, tenantId)
                    .eq(IotScheduleTask::getProductId, pid));
        }
        if (routeRuleMapper != null) {
            routeRuleMapper.delete(new LambdaQueryWrapper<IotRouteRule>()
                    .eq(IotRouteRule::getTenantId, tenantId)
                    .eq(IotRouteRule::getProductId, pid));
        }
        if (protocolCodecMapper != null) {
            protocolCodecMapper.delete(new LambdaQueryWrapper<IotProtocolCodec>()
                    .eq(IotProtocolCodec::getTenantId, tenantId)
                    .eq(IotProtocolCodec::getProductId, pid));
        }
        if (productSubModelMapper != null) {
            productSubModelMapper.delete(new LambdaQueryWrapper<IotProductSubModel>()
                    .eq(IotProductSubModel::getTenantId, tenantId)
                    .and(w -> w.eq(IotProductSubModel::getParentProductId, pid)
                            .or().eq(IotProductSubModel::getSubProductId, pid)));
        }
        productMapper.deleteById(pid);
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
        return saveAsTemplate(productId, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public IotProduct saveAsTemplate(String productId, String versionSource) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct source = requireOwnedProduct(productId, tenantId);
        String name = StringUtils.left(source.getName(), 121) + "（物模型模板）";
        boolean useDraft = "DRAFT".equalsIgnoreCase(StringUtils.trimToEmpty(versionSource));
        String tslJson = useDraft
                ? resolveLatestTslJson(source.getId(), tenantId)
                : resolveEffectiveTslJson(source.getId(), tenantId);
        return copyModel(source, tenantId, name, tslJson, true);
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
        if (detail.get("viewConfig") instanceof JSONObject) {
            tsl.set("viewConfig", detail.getJSONObject("viewConfig"));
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
        List<String> previousTraitsBeforePatch = parseTraitCodes(product.getTraitCodesJson());
        if (patch != null) {
            if (traitCodes != null) {
                patch.setTraitCodesJson(null);
            }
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
            List<String> traits = traitCodes != null ? traitCodes : parseTraitCodes(product.getTraitCodesJson());
            // Only merge newly added traits so user-deleted properties/events/services are never resurrected on save/publish.
            List<String> addedTraits = new ArrayList<String>();
            Set<String> prevSet = new HashSet<String>(previousTraitsBeforePatch);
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
        return generateIntegrationDoc(productId, null);
    }

    public Map<String, Object> generateIntegrationDoc(String productId, String requestedProtocol) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct product = requireOwnedProduct(productId, tenantId);
        String tslJson = resolveEffectiveTslJson(product.getId(), tenantId);
        JSONObject tsl = tslValidator.normalizeAndValidateTsl(tslJson);

        JSONObject sampleProps = buildCompliantSampleProperties(tsl.getJSONArray("properties"));
        String modelProtocol = normalizeDocProtocol(product.getProtocolType());
        String protocol = StringUtils.isNotBlank(requestedProtocol)
                ? normalizeDocProtocol(requestedProtocol)
                : modelProtocol;
        boolean isModelProtocol = protocol.equals(modelProtocol);
        String nowIso = java.time.Instant.now().toString();

        List<Map<String, Object>> details = new ArrayList<Map<String, Object>>();
        JSONObject sampleEnvelope = new JSONObject();
        JSONObject rawSampleEnvelope = null;
        String samplePayloadTitle = "上报报文示例";
        String transportMode;
        String directionSupport;
        String luaCodecNote;

        StringBuilder md = new StringBuilder();
        md.append("# ").append(product.getName()).append("（").append(product.getProductKey()).append("）接入对接文档\n\n");
        md.append("- 节点类型：`").append(product.getNodeType()).append("`\n");
        md.append("- 当前预览协议：`").append(protocol).append("`\n");
        if (!isModelProtocol) {
            md.append("- 本模型当前配置协议：`").append(modelProtocol).append("`\n");
        }

        Map<String, Object> doc = new LinkedHashMap<String, Object>();
        doc.put("productKey", product.getProductKey());
        doc.put("productName", product.getName());
        doc.put("nodeType", product.getNodeType());
        doc.put("modelProtocolType", modelProtocol);
        doc.put("protocolType", protocol);
        doc.put("isModelProtocol", isModelProtocol);

        if ("HTTP_JSON".equals(protocol)) {
            transportMode = "HTTP POST 上报";
            directionSupport = "仅上行上报（不支持平台主动下行）";
            luaCodecNote = "启用上行解释器时，请求头传 X-Payload-Format: HEX 或文本，后端自动经 Lua 沙箱解码。";
            sampleEnvelope.set("properties", sampleProps);
            rawSampleEnvelope = new JSONObject();
            rawSampleEnvelope.set("headers", new JSONObject()
                    .set("X-Device-Secret", "<注册设备时一次性返回的设备密钥>")
                    .set("X-Payload-Format", "HEX"));
            rawSampleEnvelope.set("body", "55 00 01 09 02 58 DD 7A");
            details.add(docRow("接入协议", "HTTP (HTTP_JSON)", true));
            details.add(docRow("HTTP 上报接口", "POST {origin}/vls/iot/ingest/http/{deviceId}", true));
            details.add(docRow("认证请求头", "X-Device-Secret: <设备密钥> 或 X-Device-Proof: <绑定证明>", true));
            details.add(docRow("原始报文头", "X-Payload-Format: HEX（仅在启用 Lua 上行解释器时使用）", true));
            details.add(docRow("下行控制能力", directionSupport, false));
            doc.put("httpEndpoint", "/vls/iot/ingest/http/{deviceId}");
            md.append("- HTTP 上报接口：`POST {origin}/vls/iot/ingest/http/{deviceId}`\n");
            md.append("- 认证请求头：`X-Device-Secret: <设备密钥>` 或 `X-Device-Proof: <绑定证明>`\n");
            md.append("- 原始报文解析：传 `X-Payload-Format: HEX` 后经 Lua 沙箱解码\n\n");
            md.append("## JSON 请求体示例\n\n```json\n").append(JSONUtil.toJsonPrettyStr(sampleEnvelope)).append("\n```\n");
        } else if ("UDP".equals(protocol)) {
            transportMode = "UDP 数据报监听";
            directionSupport = "仅上行接收（无主动下行通道）";
            luaCodecNote = "请在「业务 → 记录 → From → 协议接入配置」启动 UDP 监听端口并绑定上行 Lua 解释器。";
            sampleEnvelope.set("deviceId", "<your-device-id>");
            sampleEnvelope.set("properties", sampleProps);
            samplePayloadTitle = "UDP JSON 报文示例（二进制/标签帧请绑定 Lua 解释器）";
            details.add(docRow("接入协议", "UDP 数据报", true));
            details.add(docRow("接入方式", "在「协议接入配置」创建并启动 UDP 监听实例", false));
            details.add(docRow("数据格式", "支持 JSON（含 deviceId/properties）或自定义 HEX/ASCII 帧（经 Lua 沙箱解码）", false));
            details.add(docRow("下行控制能力", directionSupport, false));
            md.append("- 接入方式：在「业务 → 记录 → From → 协议接入配置」启动 UDP 监听实例\n");
            md.append("## JSON 报文示例\n\n```json\n").append(JSONUtil.toJsonPrettyStr(sampleEnvelope)).append("\n```\n");
        } else if ("TCP".equals(protocol) || "TCP_JSON".equals(protocol)) {
            transportMode = "TCP 长连接监听";
            directionSupport = "上行接收（平台主动下行暂未接入 TCP 长连接）";
            luaCodecNote = "支持按分帧符切包；启用上行 Lua 解释器时先解码 payload 再入库。";
            if ("TCP_JSON".equals(protocol)) {
                sampleEnvelope.set("deviceId", "<your-device-id>");
                sampleEnvelope.putAll(sampleProps);
                samplePayloadTitle = "TCP JSON 单行报文示例（默认换行符分帧）";
            } else {
                sampleEnvelope.set("deviceId", "<your-device-id>");
                sampleEnvelope.set("payload", "55 00 01 09 02 58 DD 7A");
                samplePayloadTitle = "TCP 包裹示例（或直接发送裸 HEX/ASCII 帧给绑定的 Lua 解释器）";
            }
            details.add(docRow("接入协议", protocol, true));
            details.add(docRow("接入方式", "在「协议接入配置」创建并启动 TCP 监听实例（可配置端口与分帧符）", false));
            details.add(docRow("设备识别", "绑定默认设备，或在 JSON 帧内携带 deviceId 字段", false));
            details.add(docRow("下行控制能力", directionSupport, false));
            md.append("- 接入方式：在「协议接入配置」创建并启动 TCP 监听实例\n");
            md.append("## 报文示例\n\n```json\n").append(JSONUtil.toJsonPrettyStr(sampleEnvelope)).append("\n```\n");
        } else if ("COAP".equals(protocol)) {
            transportMode = "CoAP 服务监听";
            directionSupport = "仅上行接收（不支持平台主动下行）";
            luaCodecNote = "在「协议接入配置」启动 CoAP 监听实例，可绑定 Lua 上行解释器。";
            sampleEnvelope.putAll(sampleProps);
            samplePayloadTitle = "CoAP 请求体示例（顶层属性 JSON 或交由 Lua 解码）";
            details.add(docRow("接入协议", "CoAP", true));
            details.add(docRow("资源路径", "coap://{host}:{port}/iot/{deviceId}/telemetry", true));
            details.add(docRow("接入方式", "在「协议接入配置」创建并启动 CoAP 监听实例", false));
            details.add(docRow("下行控制能力", directionSupport, false));
            md.append("- 资源路径：`coap://{host}:{port}/iot/{deviceId}/telemetry`\n");
            md.append("## JSON 报文示例\n\n```json\n").append(JSONUtil.toJsonPrettyStr(sampleEnvelope)).append("\n```\n");
        } else if ("MODBUS_TCP".equals(protocol) || "MODBUS_RTU".equals(protocol) || "MODBUS".equals(protocol)) {
            transportMode = "主动轮询采集（TCP/IP Socket）";
            directionSupport = "支持已授权可写寄存器的手动属性下发（FC05/06/15/16）";
            luaCodecNote = "Modbus 采用寄存器点位表直解，不使用 Lua 报文解释器。";
            sampleEnvelope.set("properties", sampleProps);
            samplePayloadTitle = "点表解析后的物模型属性示例";
            details.add(docRow("接入协议", protocol, true));
            details.add(docRow("接入方式", "MODBUS_RTU".equals(protocol)
                    ? "网络透传 RTU（通过串口服务器/DTU 将 RS485 转为 TCP 地址后轮询）"
                    : "在「协议接入配置」配置主机、端口、单元 ID 与寄存器点表并启动轮询", false));
            details.add(docRow("读功能码", "FC01 / FC02 / FC03 / FC04（支持 16/32 位整数、FLOAT32 与 ABCD/BADC/CDAB/DCBA）", false));
            details.add(docRow("写控制能力", directionSupport, false));
            md.append("- 接入方式：`").append("MODBUS_RTU".equals(protocol) ? "串口服务器 TCP 透传 Modbus RTU" : "Modbus TCP 主动轮询").append("`\n");
            md.append("- 写控制说明：").append(directionSupport).append("\n\n");
            md.append("## 解析后属性示例\n\n```json\n").append(JSONUtil.toJsonPrettyStr(sampleEnvelope)).append("\n```\n");
        } else if ("SNMP".equals(protocol)) {
            transportMode = "SNMP v1/v2c UDP 主动轮询";
            directionSupport = "仅只读采集（不支持 SNMP SET 下行写入）";
            luaCodecNote = "SNMP 采用 OID 点表直解，不使用 Lua 报文解释器。";
            sampleEnvelope.set("properties", sampleProps);
            samplePayloadTitle = "OID 映射解析后的物模型属性示例";
            details.add(docRow("接入协议", "SNMP (v1 / v2c GET)", true));
            details.add(docRow("接入方式", "在「协议接入配置」填写目标地址、端口（默认 161）、Community 与 OID 点表并启动轮询", false));
            details.add(docRow("安全说明", "团体名加密存储，编辑时仅返回配置状态", false));
            details.add(docRow("下行控制能力", directionSupport, false));
            md.append("- 接入方式：SNMP v1/v2c UDP GET 主动轮询（默认 161）\n");
            md.append("- 控制说明：").append(directionSupport).append("\n\n");
            md.append("## 解析后属性示例\n\n```json\n").append(JSONUtil.toJsonPrettyStr(sampleEnvelope)).append("\n```\n");
        } else if ("SERIAL".equals(protocol)) {
            transportMode = "需串口服务器 / 边缘采集盒透传";
            directionSupport = "视下游透传协议而定（云端无法直接打开现场 COM 口）";
            luaCodecNote = "推荐使用串口服务器将 RS485/RS232 转为 Modbus RTU 或 TCP 监听，再结合 Lua 解释器解析。";
            sampleEnvelope.set("note", "请通过串口服务器或边缘采集盒转为 TCP / Modbus RTU 网络接入");
            sampleEnvelope.set("properties", sampleProps);
            samplePayloadTitle = "透传解析后属性示例";
            details.add(docRow("接入协议", "SERIAL（历史串口参考标识）", true));
            details.add(docRow("真实接入方式", "云端无法直连本机 COM 串口；请使用串口服务器转为 Modbus RTU 或 TCP 透传后在「协议接入配置」启动", false));
            if (StringUtils.isNotBlank(product.getSerialParams())) {
                details.add(docRow("模型串口参考参数", product.getSerialParams(), true));
            }
            details.add(docRow("下行控制能力", directionSupport, false));
            md.append("- 接入说明：云端无法直连现场 COM 串口，请通过串口服务器转为 Modbus RTU 或 TCP 透传接入。\n");
        } else if ("GB28181".equals(protocol) || "RTSP".equals(protocol) || "ONVIF".equals(protocol) || "RTMP".equals(protocol)) {
            transportMode = "音视频媒体平面（WVP / ZLMediaKit）";
            directionSupport = "GB28181/ONVIF 视 WVP 注册能力支持云台与点播；控制与媒体流分离";
            luaCodecNote = "音视频媒体流不经过消息通道和 Lua 报文解释器。";
            sampleEnvelope.set("protocol", protocol);
            sampleEnvelope.set("mediaNote", "请前往「业务 → 音视频」查看真实 ZLMediaKit 状态、绑定通道与转推任务，或在「设备管理 → 视频源」接入");
            samplePayloadTitle = "媒体接入说明";
            details.add(docRow("接入协议", protocol, true));
            details.add(docRow("媒体平面", "WVP 国标信令 / ZLMediaKit 流媒体服务（实时状态见「业务 → 音视频」）", false));
            details.add(docRow("级联与录像", "国标级联配置入口：/gbmanger/platform；连续录像与云存储入口：/service-mall/cloud-storage", false));
            details.add(docRow("消息通道说明", "实时视频帧不走 MQTT/HTTP 上报，控制与状态分离", false));
            md.append("- 媒体协议：`").append(protocol).append("`，实时状态请在「业务 → 音视频」查看。\n");
            md.append("- 国标级联：`/gbmanger/platform`；云存储录像：`/service-mall/cloud-storage`\n");
        } else {
            transportMode = "VLStream MQTT v3.0 统一总线";
            directionSupport = "支持双向（property.set / service.invoke / 影子同步 / 下行 Lua 编码）";
            luaCodecNote = "支持 raw.report 或 property.report(rawHex) 走 Lua 上行解码；启用下行 Lua 编码器时自动附带 encodedHex/encodedText。";
            sampleEnvelope.set("protocolVersion", "3.0");
            sampleEnvelope.set("messageId", "msg-uuid-001");
            sampleEnvelope.set("deviceId", "<your-device-id>");
            sampleEnvelope.set("tenantId", tenantId);
            sampleEnvelope.set("tenantBindingProof", "<注册设备时一次性返回的绑定证明>");
            sampleEnvelope.set("action", "property.report");
            sampleEnvelope.set("sentAt", nowIso);
            sampleEnvelope.set("data", sampleProps);
            rawSampleEnvelope = new JSONObject()
                    .set("protocolVersion", "3.0")
                    .set("messageId", "msg-raw-001")
                    .set("deviceId", "<your-device-id>")
                    .set("tenantId", tenantId)
                    .set("tenantBindingProof", "<注册设备时一次性返回的绑定证明>")
                    .set("action", "raw.report")
                    .set("sentAt", nowIso)
                    .set("data", new JSONObject().set("payloadFormat", "HEX").set("payload", "55 00 01 09 02 58 DD 7A"));
            samplePayloadTitle = "MQTT v3.0 属性上报示例（property.report）";
            details.add(docRow("接入协议", "VLS_MQTT_V2".equals(protocol) ? "VLStream MQTT (v2.2 兼容)" : "VLStream MQTT (v3.0)", true));
            details.add(docRow("上行 Topic (v3.0)", "vlstream/v3.0/dev/{deviceId}/up", true));
            details.add(docRow("下行 Topic (v3.0)", "vlstream/v3.0/dev/{deviceId}/down", true));
            details.add(docRow("向下兼容 Topic (v2.2)", "vlstream/v2.2/dev/{deviceId}/bus", true));
            details.add(docRow("设备认证方式", "注册设备时一次性发放的 deviceSecret / tenantBindingProof（非 ProductKey）", false));
            details.add(docRow("原始报文与文件上报", "action 支持 raw.report（Lua 解码）及 file.report / event.post(attachments) 图片附件入库", false));
            boolean hasVideoTrait = StringUtils.defaultString(product.getTraitCodesJson()).contains("\"video_stream\"")
                    || "VLS_MQTT_V2".equals(protocol);
            if (hasVideoTrait) {
                details.add(docRow("VLStream 摄像机原生总线", "vlstream/v2.2/dev/{deviceId}/bus（双向：心跳/AI/Smart 上报，及重启/抓拍/校时/录像/查询模型指令下发）", true));
            }
            doc.put("upTopic", "vlstream/v3.0/dev/{deviceId}/up");
            doc.put("downTopic", "vlstream/v3.0/dev/{deviceId}/down");
            md.append("- 上行 Topic：`vlstream/v3.0/dev/{deviceId}/up`\n");
            md.append("- 下行 Topic：`vlstream/v3.0/dev/{deviceId}/down`\n");
            if (hasVideoTrait) {
                md.append("- VLStream 摄像机原生总线：`vlstream/v2.2/dev/{deviceId}/bus`（板端直接走 VLS-Protocol v2.2/v1.14 双向协议，平台自动桥接心跳遥测、Smart 规则摘要、OTA 进度与控制指令回执）\n");
            }
            md.append("- 认证说明：请使用注册设备时一次性发放的 `tenantBindingProof` / `deviceSecret`（`ProductKey` 仅作模型标识）\n\n");
            md.append("## 上报报文示例（property.report）\n\n```json\n")
                    .append(JSONUtil.toJsonPrettyStr(sampleEnvelope)).append("\n```\n");
            if (hasVideoTrait) {
                JSONObject v2StateSample = new JSONObject()
                        .set("protocolVersion", "2.2")
                        .set("messageId", "up-heartbeat-001")
                        .set("deviceId", "<your-device-id>")
                        .set("sentAt", nowIso)
                        .set("msgDir", "dev2platform")
                        .set("mainBizType", "device")
                        .set("subBizType", "state")
                        .set("payload", new JSONObject()
                                .set("online", true)
                                .set("heartbeatIndex", 1)
                                .set("version", "1.0.2.86")
                                .set("telemetry", new JSONObject().set("cpu", 32).set("mem", 45).set("diskUsed", 60).set("temp", 48))
                                .set("serviceStatus", new JSONObject().set("rtsp", true).set("gb28181", false).set("aiInfer", true))
                                .set("streams", new JSONArray()));
                doc.put("v2BusSamplePayload", v2StateSample);
                md.append("\n## VLStream 摄像机原生心跳示例（VLS-Protocol v2.2 §3.6）\n\n```json\n")
                        .append(JSONUtil.toJsonPrettyStr(v2StateSample)).append("\n```\n");
            }
            md.append("\n## 原始报文示例（raw.report · Lua 解码）\n\n```json\n")
                    .append(JSONUtil.toJsonPrettyStr(rawSampleEnvelope)).append("\n```\n");
        }

        details.add(docRow("模型标识（ProductKey）", product.getProductKey() + "（仅标识模型，非单设备密钥）", true));
        doc.put("transportMode", transportMode);
        doc.put("directionSupport", directionSupport);
        doc.put("luaCodecNote", luaCodecNote);
        doc.put("details", details);
        doc.put("samplePayloadTitle", samplePayloadTitle);
        doc.put("samplePayload", sampleEnvelope);
        if (rawSampleEnvelope != null) {
            doc.put("rawSamplePayload", rawSampleEnvelope);
        }
        doc.put("tsl", tsl);
        doc.put("markdown", md.toString());
        return doc;
    }

    private static Map<String, Object> docRow(String label, String value, boolean code) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("label", label);
        row.put("value", value);
        row.put("code", code);
        return row;
    }

    private static String normalizeDocProtocol(String raw) {
        String code = StringUtils.upperCase(StringUtils.trimToEmpty(raw), java.util.Locale.ROOT);
        if (code.isEmpty() || "MQTT".equals(code)) return "VLS_MQTT_V3";
        if ("VLS_MQTT_V2".equals(code)) return "VLS_MQTT_V2";
        if ("HTTP".equals(code)) return "HTTP_JSON";
        if ("MB_TCP".equals(code)) return "MODBUS_TCP";
        if ("MB_RTU".equals(code)) return "MODBUS_RTU";
        if ("TCP_RAW".equals(code)) return "TCP";
        return code;
    }

    private static JSONObject buildCompliantSampleProperties(JSONArray props) {
        JSONObject sampleProps = new JSONObject();
        if (props == null) {
            return sampleProps;
        }
        for (int i = 0; i < props.size(); i++) {
            JSONObject p = props.getJSONObject(i);
            String id = p.getStr("identifier");
            if (StringUtils.isBlank(id)) continue;
            String dt = StringUtils.upperCase(StringUtils.defaultString(p.getStr("dataType")), java.util.Locale.ROOT);
            JSONObject specs = p.getJSONObject("specs");
            if ("BOOL".equals(dt)) {
                sampleProps.set(id, true);
            } else if ("ENUM".equals(dt)) {
                JSONObject enumMap = specs == null ? null : specs.getJSONObject("enumMap");
                if (enumMap != null && !enumMap.isEmpty()) {
                    sampleProps.set(id, enumMap.keySet().iterator().next());
                } else {
                    sampleProps.set(id, "0");
                }
            } else if ("INT".equals(dt)) {
                double val = 1D;
                if (specs != null) {
                    Double min = specs.getDouble("min");
                    Double max = specs.getDouble("max");
                    if (min != null && max != null) val = Math.round((min + max) / 2.0D);
                    else if (min != null && val < min) val = Math.ceil(min);
                    else if (max != null && val > max) val = Math.floor(max);
                }
                sampleProps.set(id, (long) val);
            } else if ("DOUBLE".equals(dt) || "FLOAT".equals(dt) || "NUMERIC".equals(dt)) {
                double val = 25.5D;
                if (specs != null) {
                    Double min = specs.getDouble("min");
                    Double max = specs.getDouble("max");
                    if (min != null && max != null) val = Math.round(((min + max) / 2.0D) * 10.0D) / 10.0D;
                    else if (min != null && val < min) val = min;
                    else if (max != null && val > max) val = max;
                }
                sampleProps.set(id, val);
            } else if ("JSON".equals(dt)) {
                sampleProps.set(id, new JSONObject());
            } else {
                sampleProps.set(id, "sample");
            }
        }
        return sampleProps;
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
