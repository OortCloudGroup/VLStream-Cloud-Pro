package com.ruoyi.vlstream.pro.iot.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotProductSubModel;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductSubModelMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class IotProductSubModelService {

    private static final int MAX_GRAPH_DEPTH = 20;

    private final IotProductSubModelMapper subModelMapper;
    private final IotProductMapper productMapper;
    private final IotProductService productService;

    public List<Map<String, Object>> listSubModels(String parentProductId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(parentProductId, tenantId);
        List<IotProductSubModel> links = subModelMapper.selectList(
            new LambdaQueryWrapper<IotProductSubModel>()
                .eq(IotProductSubModel::getTenantId, tenantId)
                .eq(IotProductSubModel::getParentProductId, parentProductId)
                .orderByAsc(IotProductSubModel::getSortOrder)
                .orderByAsc(IotProductSubModel::getCreateTime)
        );
        if (links == null || links.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> subIds = new HashSet<String>();
        for (IotProductSubModel link : links) {
            if (link != null && StringUtils.isNotBlank(link.getSubProductId())) {
                subIds.add(link.getSubProductId());
            }
        }
        if (subIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<IotProduct> products = productMapper.selectList(
            new LambdaQueryWrapper<IotProduct>()
                .eq(IotProduct::getTenantId, tenantId)
                .eq(IotProduct::getIsTemplate, 0)
                .eq(IotProduct::getDelFlag, "0")
                .in(IotProduct::getId, subIds)
        );
        Map<String, IotProduct> productMap = new HashMap<String, IotProduct>();
        if (products != null) {
            for (IotProduct p : products) {
                if (p != null && StringUtils.isNotBlank(p.getId())) {
                    productMap.put(p.getId(), p);
                }
            }
        }
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>();
        for (IotProductSubModel link : links) {
            IotProduct subProduct = link == null ? null : productMap.get(link.getSubProductId());
            if (subProduct == null) {
                continue;
            }
            result.add(toResponseMap(link, subProduct));
        }
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> attachSubModel(String parentProductId, String subProductId, String displayAlias) {
        String tenantId = ProAuthContext.requireTenantId();
        String cleanParentId = StringUtils.trimToEmpty(parentProductId);
        String cleanSubId = StringUtils.trimToEmpty(subProductId);
        IotProduct parent = productService.requireOwnedProduct(cleanParentId, tenantId);
        IotProduct sub = productService.requireOwnedProduct(cleanSubId, tenantId);

        if (parent.getId().equals(sub.getId())) {
            throw new ServiceException("不能将当前模型自身添加为子设备", 400);
        }
        String alias = normalizeAlias(displayAlias);

        Long existing = subModelMapper.selectCount(
            new LambdaQueryWrapper<IotProductSubModel>()
                .eq(IotProductSubModel::getTenantId, tenantId)
                .eq(IotProductSubModel::getParentProductId, parent.getId())
                .eq(IotProductSubModel::getSubProductId, sub.getId())
        );
        if (existing != null && existing > 0) {
            throw new ServiceException("该子设备模型已关联，请勿重复添加", 400);
        }

        ensureNoCycle(tenantId, parent.getId(), sub.getId());

        int nextSort = computeNextSortOrder(tenantId, parent.getId());
        Date now = new Date();
        IotProductSubModel link = new IotProductSubModel();
        link.setId(UUID.randomUUID().toString());
        link.setTenantId(tenantId);
        link.setParentProductId(parent.getId());
        link.setSubProductId(sub.getId());
        link.setDisplayAlias(alias);
        link.setSortOrder(nextSort);
        link.setCreateBy(ProAuthContext.currentUsername());
        link.setCreateTime(now);
        link.setUpdateTime(now);
        subModelMapper.insert(link);
        return toResponseMap(link, sub);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createAndAttachSubModel(String parentProductId, CreateSubModelRequest req) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct parent = productService.requireOwnedProduct(parentProductId, tenantId);
        if (req == null || StringUtils.isBlank(req.getName())) {
            throw new ServiceException("子设备模型名称不能为空", 400);
        }
        IotProduct input = new IotProduct();
        input.setName(req.getName().trim());
        input.setNodeType("SUB_DEVICE");
        input.setProtocolType(StringUtils.defaultIfBlank(req.getProtocolType(), parent.getProtocolType()));
        input.setDataFormat(StringUtils.defaultIfBlank(req.getDataFormat(), "TSL_JSON"));
        input.setVendor(StringUtils.defaultIfBlank(req.getVendor(), parent.getVendor()));
        input.setDescription(req.getDescription());
        input.setIconUrl(StringUtils.defaultIfBlank(req.getIconUrl(), "cpu"));
        IotProduct created = productService.createProduct(input, null);
        return attachSubModel(parent.getId(), created.getId(), req.getDisplayAlias());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> cloneTemplateAndAttachSubModel(String parentProductId, String templateId,
                                                              String customName, String displayAlias) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct parent = productService.requireOwnedProduct(parentProductId, tenantId);
        IotProduct cloned = productService.cloneSubDeviceFromTemplate(templateId, customName);
        return attachSubModel(parent.getId(), cloned.getId(), displayAlias);
    }

    @Transactional(rollbackFor = Exception.class)
    public void detachSubModel(String parentProductId, String subProductId) {
        String tenantId = ProAuthContext.requireTenantId();
        IotProduct parent = productService.requireOwnedProduct(parentProductId, tenantId);
        String cleanSubId = StringUtils.trimToEmpty(subProductId);
        if (StringUtils.isBlank(cleanSubId)) {
            return;
        }
        subModelMapper.delete(
            new LambdaQueryWrapper<IotProductSubModel>()
                .eq(IotProductSubModel::getTenantId, tenantId)
                .eq(IotProductSubModel::getParentProductId, parent.getId())
                .eq(IotProductSubModel::getSubProductId, cleanSubId)
        );
    }

    private void ensureNoCycle(String tenantId, String parentProductId, String subProductId) {
        List<IotProductSubModel> allLinks = subModelMapper.selectList(
            new LambdaQueryWrapper<IotProductSubModel>()
                .eq(IotProductSubModel::getTenantId, tenantId)
        );
        if (allLinks == null || allLinks.isEmpty()) {
            return;
        }
        Map<String, List<String>> adjacency = new HashMap<String, List<String>>();
        for (IotProductSubModel row : allLinks) {
            if (row == null || StringUtils.isAnyBlank(row.getParentProductId(), row.getSubProductId())) {
                continue;
            }
            adjacency.computeIfAbsent(row.getParentProductId(), k -> new ArrayList<String>())
                .add(row.getSubProductId());
        }
        Deque<NodeDepth> queue = new ArrayDeque<NodeDepth>();
        Set<String> visited = new HashSet<String>();
        queue.add(new NodeDepth(subProductId, 0));
        visited.add(subProductId);
        while (!queue.isEmpty()) {
            NodeDepth current = queue.poll();
            if (current.depth >= MAX_GRAPH_DEPTH) {
                throw new ServiceException("子设备模型关联层级过深或存在循环依赖，无法添加", 400);
            }
            List<String> children = adjacency.get(current.productId);
            if (children == null) {
                continue;
            }
            for (String childId : children) {
                if (parentProductId.equals(childId)) {
                    throw new ServiceException("子设备模型关联存在循环依赖，无法添加", 400);
                }
                if (visited.add(childId)) {
                    queue.add(new NodeDepth(childId, current.depth + 1));
                }
            }
        }
    }

    private int computeNextSortOrder(String tenantId, String parentProductId) {
        List<IotProductSubModel> siblings = subModelMapper.selectList(
            new LambdaQueryWrapper<IotProductSubModel>()
                .eq(IotProductSubModel::getTenantId, tenantId)
                .eq(IotProductSubModel::getParentProductId, parentProductId)
        );
        if (siblings == null || siblings.isEmpty()) {
            return 1;
        }
        int maxOrder = 0;
        for (IotProductSubModel row : siblings) {
            if (row != null && row.getSortOrder() != null && row.getSortOrder() > maxOrder) {
                maxOrder = row.getSortOrder();
            }
        }
        return Math.max(maxOrder, siblings.size()) + 1;
    }

    private static String normalizeAlias(String displayAlias) {
        String trimmed = StringUtils.trimToNull(displayAlias);
        if (trimmed != null && trimmed.length() > 128) {
            throw new ServiceException("子设备显示名称最长 128 个字符", 400);
        }
        return trimmed;
    }

    private static Map<String, Object> toResponseMap(IotProductSubModel link, IotProduct subProduct) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("id", link.getId());
        map.put("parentProductId", link.getParentProductId());
        map.put("subProductId", link.getSubProductId());
        map.put("displayAlias", link.getDisplayAlias());
        map.put("sortOrder", link.getSortOrder());
        map.put("createTime", link.getCreateTime());
        map.put("subProduct", subProduct);
        return map;
    }

    private static final class NodeDepth {
        final String productId;
        final int depth;

        NodeDepth(String productId, int depth) {
            this.productId = productId;
            this.depth = depth;
        }
    }

    @Data
    public static class CreateSubModelRequest {
        private String name;
        private String protocolType;
        private String dataFormat;
        private String description;
        private String displayAlias;
        private String vendor;
        private String iconUrl;
    }
}
