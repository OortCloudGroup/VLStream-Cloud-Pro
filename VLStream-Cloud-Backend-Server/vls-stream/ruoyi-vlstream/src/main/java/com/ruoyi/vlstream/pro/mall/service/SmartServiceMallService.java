package com.ruoyi.vlstream.pro.mall.service;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.mall.entity.VlsDeviceEntitlement;
import com.ruoyi.vlstream.pro.mall.entity.VlsServiceCatalog;
import com.ruoyi.vlstream.pro.mall.entity.VlsSmartServiceBinding;
import com.ruoyi.vlstream.pro.mall.mapper.VlsDeviceEntitlementMapper;
import com.ruoyi.vlstream.pro.mall.mapper.VlsServiceCatalogMapper;
import com.ruoyi.vlstream.pro.mall.mapper.VlsSmartServiceBindingMapper;
import com.ruoyi.vlstream.pro.mall.spi.SmartServiceProvisioner;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Smart service catalog view (accurate active vs coming-soon counts) and device ROI binding orchestrator.
 */
@Service
@RequiredArgsConstructor
public class SmartServiceMallService {

    private final VlsServiceCatalogMapper catalogMapper;
    private final VlsDeviceEntitlementMapper entitlementMapper;
    private final VlsSmartServiceBindingMapper bindingMapper;
    private final SmartServiceProvisioner provisioner;

    public Map<String, Object> listServicesWithStatus(String keyword) {
        String tenantId = ProAuthContext.requireTenantId();
        LambdaQueryWrapper<VlsServiceCatalog> query = new LambdaQueryWrapper<VlsServiceCatalog>()
                .eq(VlsServiceCatalog::getCategory, "SMART_SERVICE");
        if (StringUtils.isNotBlank(keyword)) {
            String kw = keyword.trim();
            query.and(w -> w.like(VlsServiceCatalog::getName, kw).or().like(VlsServiceCatalog::getDescription, kw));
        }
        query.orderByAsc(VlsServiceCatalog::getSortOrder);
        List<VlsServiceCatalog> skus = catalogMapper.selectList(query);

        List<VlsDeviceEntitlement> entitlements = entitlementMapper.selectList(
                new LambdaQueryWrapper<VlsDeviceEntitlement>()
                        .eq(VlsDeviceEntitlement::getTenantId, tenantId)
                        .eq(VlsDeviceEntitlement::getCategory, "SMART_SERVICE")
                        .orderByDesc(VlsDeviceEntitlement::getExpiresAt));
        Map<String, VlsDeviceEntitlement> entBySku = new HashMap<String, VlsDeviceEntitlement>();
        if (entitlements != null) {
            for (VlsDeviceEntitlement ent : entitlements) {
                if (!entBySku.containsKey(ent.getSkuCode())) {
                    entBySku.put(ent.getSkuCode(), ent);
                }
            }
        }

        List<VlsSmartServiceBinding> bindings = bindingMapper.selectList(
                new LambdaQueryWrapper<VlsSmartServiceBinding>()
                        .eq(VlsSmartServiceBinding::getTenantId, tenantId)
                        .eq(VlsSmartServiceBinding::getEnabled, 1));
        Map<String, Long> bindCounts = new HashMap<String, Long>();
        if (bindings != null) {
            for (VlsSmartServiceBinding b : bindings) {
                bindCounts.put(b.getSkuCode(), bindCounts.getOrDefault(b.getSkuCode(), 0L) + 1L);
            }
        }

        List<Map<String, Object>> activeServices = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> comingSoonServices = new ArrayList<Map<String, Object>>();
        for (VlsServiceCatalog sku : skus) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("sku", sku);
            VlsDeviceEntitlement ent = entBySku.get(sku.getSkuCode());
            item.put("entitlement", ent);
            boolean subscribed = ent != null
                    && ("ACTIVE".equalsIgnoreCase(ent.getStatus())
                    || "TRIAL".equalsIgnoreCase(ent.getStatus())
                    || "EXPIRING_SOON".equalsIgnoreCase(ent.getStatus()));
            item.put("subscribed", subscribed);
            item.put("boundDeviceCount", bindCounts.getOrDefault(sku.getSkuCode(), 0L));
            if ("COMING_SOON".equalsIgnoreCase(sku.getStatus())) {
                comingSoonServices.add(item);
            } else {
                activeServices.add(item);
            }
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("activeServices", activeServices);
        result.put("comingSoonServices", comingSoonServices);
        result.put("activeCount", activeServices.size());
        result.put("comingSoonCount", comingSoonServices.size());
        return result;
    }

    public List<VlsSmartServiceBinding> listBindings(String skuCode) {
        String tenantId = ProAuthContext.requireTenantId();
        return bindingMapper.selectList(new LambdaQueryWrapper<VlsSmartServiceBinding>()
                .eq(VlsSmartServiceBinding::getTenantId, tenantId)
                .eq(VlsSmartServiceBinding::getSkuCode, skuCode)
                .orderByDesc(VlsSmartServiceBinding::getCreateTime));
    }

    @Transactional(rollbackFor = Exception.class)
    public List<VlsSmartServiceBinding> bindDevices(String skuCode, List<DeviceBindingInput> devices) {
        String tenantId = ProAuthContext.requireTenantId();
        String username = ProAuthContext.currentUsername();
        if (devices == null || devices.isEmpty()) {
            throw new ServiceException("请至少选择一台要绑定的设备", 400);
        }
        VlsServiceCatalog sku = catalogMapper.selectOne(new LambdaQueryWrapper<VlsServiceCatalog>()
                .eq(VlsServiceCatalog::getSkuCode, skuCode));
        if (sku == null || !"ACTIVE".equalsIgnoreCase(sku.getStatus())) {
            throw new ServiceException("智能服务不存在或尚未开放绑定: " + skuCode, 400);
        }

        VlsDeviceEntitlement activeEnt = entitlementMapper.selectOne(new LambdaQueryWrapper<VlsDeviceEntitlement>()
                .eq(VlsDeviceEntitlement::getTenantId, tenantId)
                .eq(VlsDeviceEntitlement::getSkuCode, skuCode)
                .in(VlsDeviceEntitlement::getStatus, java.util.Arrays.asList("TRIAL", "ACTIVE", "EXPIRING_SOON"))
                .orderByDesc(VlsDeviceEntitlement::getExpiresAt)
                .last("LIMIT 1"));
        if (activeEnt == null) {
            throw new ServiceException("尚未开通该智能服务，请先免费试用或订购开通", 403);
        }

        List<VlsSmartServiceBinding> saved = new ArrayList<VlsSmartServiceBinding>(devices.size());
        Date now = new Date();
        for (DeviceBindingInput item : devices) {
            if (item == null || StringUtils.isBlank(item.getDeviceId())) {
                continue;
            }
            String deviceId = item.getDeviceId().trim();
            VlsSmartServiceBinding binding = bindingMapper.selectOne(new LambdaQueryWrapper<VlsSmartServiceBinding>()
                    .eq(VlsSmartServiceBinding::getTenantId, tenantId)
                    .eq(VlsSmartServiceBinding::getSkuCode, skuCode)
                    .eq(VlsSmartServiceBinding::getDeviceId, deviceId));
            boolean isNew = binding == null;
            if (isNew) {
                binding = new VlsSmartServiceBinding();
                binding.setId(UUID.randomUUID().toString());
                binding.setTenantId(tenantId);
                binding.setSkuCode(skuCode);
                binding.setDeviceId(deviceId);
                binding.setRevision(1);
                binding.setCreateBy(username);
                binding.setCreateTime(now);
            }
            binding.setEntitlementId(activeEnt.getId());
            binding.setDeviceName(StringUtils.defaultIfBlank(item.getDeviceName(), deviceId));
            binding.setRouteMode(StringUtils.defaultIfBlank(sku.getRouteMode(), "CLOUD_AI"));
            binding.setRoiPolygonsJson(item.getRoiPolygons() == null ? "[]" : JSONUtil.toJsonStr(item.getRoiPolygons()));
            binding.setEnabled(1);
            SmartServiceProvisioner.ProvisionResult res = provisioner.provision(binding, sku);
            binding.setDispatchStatus(res.getDispatchStatus());
            binding.setExternalProvisionRef(res.getExternalProvisionRef());
            binding.setProvisionDetail(res.getDetail());
            binding.setDispatchDetail(res.getDetail());
            binding.setUpdateTime(now);

            if (isNew) {
                bindingMapper.insert(binding);
            } else {
                bindingMapper.updateById(binding);
            }
            saved.add(binding);
        }
        return saved;
    }

    @Transactional(rollbackFor = Exception.class)
    public void unbindDevice(String bindingId) {
        String tenantId = ProAuthContext.requireTenantId();
        VlsSmartServiceBinding existing = bindingMapper.selectOne(new LambdaQueryWrapper<VlsSmartServiceBinding>()
                .eq(VlsSmartServiceBinding::getId, bindingId)
                .eq(VlsSmartServiceBinding::getTenantId, tenantId));
        if (existing != null) {
            bindingMapper.deleteById(existing.getId());
        }
    }

    @Data
    public static class DeviceBindingInput {
        private String deviceId;
        private String deviceName;
        private Object roiPolygons;
    }
}
