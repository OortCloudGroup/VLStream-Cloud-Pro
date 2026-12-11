package com.ruoyi.vlstream.pro.mall.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.mall.entity.VlsDeviceEntitlement;
import com.ruoyi.vlstream.pro.mall.entity.VlsServiceCatalog;
import com.ruoyi.vlstream.pro.mall.entity.VlsSubscriptionOrder;
import com.ruoyi.vlstream.pro.mall.mapper.VlsDeviceEntitlementMapper;
import com.ruoyi.vlstream.pro.mall.mapper.VlsServiceCatalogMapper;
import com.ruoyi.vlstream.pro.mall.mapper.VlsSubscriptionOrderMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Handles service mall catalog browsing and idempotent subscription/trial/admin-grant order issuance.
 */
@Service
@RequiredArgsConstructor
public class SubscriptionOrderService {

    private final VlsServiceCatalogMapper catalogMapper;
    private final VlsSubscriptionOrderMapper orderMapper;
    private final VlsDeviceEntitlementMapper entitlementMapper;
    @Autowired(required = false) private MallOortCloudBillingService mallBillingService;

    public List<VlsServiceCatalog> listCatalog(String category) {
        LambdaQueryWrapper<VlsServiceCatalog> query = new LambdaQueryWrapper<VlsServiceCatalog>();
        if (StringUtils.isNotBlank(category)) {
            query.eq(VlsServiceCatalog::getCategory, category.trim().toUpperCase());
        }
        query.orderByAsc(VlsServiceCatalog::getSortOrder);
        return catalogMapper.selectList(query);
    }

    public List<VlsSubscriptionOrder> listOrders(String category) {
        String tenantId = ProAuthContext.requireTenantId();
        LambdaQueryWrapper<VlsSubscriptionOrder> query = new LambdaQueryWrapper<VlsSubscriptionOrder>()
                .eq(VlsSubscriptionOrder::getTenantId, tenantId);
        if (StringUtils.isNotBlank(category)) {
            query.eq(VlsSubscriptionOrder::getCategory, category.trim().toUpperCase());
        }
        query.orderByDesc(VlsSubscriptionOrder::getCreateTime);
        return orderMapper.selectList(query);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createOrder(CreateOrderRequest request) {
        String tenantId = ProAuthContext.requireTenantId();
        String userId = ProAuthContext.requireUserId();
        String username = ProAuthContext.currentUsername();

        if (request == null || StringUtils.isBlank(request.getSkuCode())) {
            throw new ServiceException("请选择要开通的服务套餐 SKU", 400);
        }
        String skuCode = request.getSkuCode().trim();
        VlsServiceCatalog sku = catalogMapper.selectOne(new LambdaQueryWrapper<VlsServiceCatalog>()
                .eq(VlsServiceCatalog::getSkuCode, skuCode));
        if (sku == null) {
            throw new ServiceException("服务商品不存在: " + skuCode, 404);
        }
        if (!"ACTIVE".equalsIgnoreCase(sku.getStatus())) {
            throw new ServiceException("该服务即将上线，暂不支持开通: " + sku.getName(), 400);
        }

        String billingBizId = StringUtils.isBlank(request.getBillingBusinessId())
                ? "biz-" + UUID.randomUUID()
                : request.getBillingBusinessId().trim();

        VlsSubscriptionOrder existing = orderMapper.selectOne(new LambdaQueryWrapper<VlsSubscriptionOrder>()
                .eq(VlsSubscriptionOrder::getBillingBusinessId, billingBizId));
        if (existing != null) {
            if (!tenantId.equals(existing.getTenantId()) || StringUtils.startsWith(existing.getOrderNo(), "REN-"))
                throw new ServiceException("计费业务编号已被其他订单使用", 409);
            List<VlsDeviceEntitlement> existingEnts = entitlementMapper.selectList(
                    new LambdaQueryWrapper<VlsDeviceEntitlement>()
                            .eq(VlsDeviceEntitlement::getTenantId, tenantId)
                            .eq(VlsDeviceEntitlement::getOrderId, existing.getId()));
            Map<String, Object> replay = new LinkedHashMap<String, Object>();
            replay.put("idempotentReplay", true);
            replay.put("order", existing);
            replay.put("entitlements", existingEnts);
            return replay;
        }

        String grantMode = StringUtils.upperCase(StringUtils.defaultIfBlank(request.getGrantMode(), "FREE_TRIAL"));
        if ("FREE_TRIAL".equals(grantMode)) {
            if (sku.getTrialDays() == null || sku.getTrialDays() <= 0) {
                throw new ServiceException("该套餐不支持免费试用，请使用正式订购或管理员授信", 400);
            }
        } else if ("ADMIN_GRANT".equals(grantMode)) {
            // Normal members cannot self-grant paid SKUs as ADMIN_GRANT without admin privilege when price > 0
            if (sku.getPriceCents() != null && sku.getPriceCents() > 0 && !ProAuthContext.isAdmin()) {
                throw new ServiceException("仅租户管理员可执行免费授信开通", 403);
            }
        } else if (!"PAID_OORTCLOUD".equals(grantMode)) {
            throw new ServiceException("不支持的开通模式: " + grantMode, 400);
        }

        int quantity = request.getQuantity() == null ? 1 : Math.max(1, Math.min(request.getQuantity(), 100));
        int durationDays = "FREE_TRIAL".equals(grantMode)
                ? sku.getTrialDays()
                : (request.getDurationDays() == null || request.getDurationDays() <= 0 ? 30 : Math.min(request.getDurationDays(), 3650));

        long unitPrice = "PAID_OORTCLOUD".equals(grantMode) && sku.getPriceCents() != null ? sku.getPriceCents() : 0L;
        long totalAmountCents = Math.multiplyExact(Math.multiplyExact(unitPrice, quantity), Math.max(1, durationDays / 30));
        MallOortCloudBillingService.ChargeReceipt receipt = null;
        if ("PAID_OORTCLOUD".equals(grantMode) && totalAmountCents > 0) {
            if (mallBillingService == null) throw new ServiceException("尚未配置 OortCloud 计费服务，无法执行标准订购扣费", 503);
            receipt = mallBillingService.charge(billingBizId, totalAmountCents, "VLStream服务商城订购:" + sku.getName());
        }

        Date now = new Date();
        VlsSubscriptionOrder order = new VlsSubscriptionOrder();
        order.setId(UUID.randomUUID().toString());
        order.setTenantId(tenantId);
        order.setOrderNo("ORD-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase());
        order.setBillingBusinessId(billingBizId);
        order.setSkuCode(sku.getSkuCode());
        order.setCategory(sku.getCategory());
        order.setGrantMode(grantMode);
        order.setQuantity(quantity);
        order.setDurationDays(durationDays);
        order.setAmountCents(totalAmountCents);
        order.setPayerPlatformUserId(receipt == null ? userId : StringUtils.defaultIfBlank(receipt.getPayerPlatformUserId(), userId));
        order.setStatus("COMPLETED");
        order.setRemark(receipt == null ? request.getRemark() : receipt.remark(request.getRemark()));
        order.setCreateTime(now);
        order.setUpdateTime(now);
        orderMapper.insert(order);

        Integer retentionDays = extractRetentionDays(sku.getSpecJson());
        Date expiresAt = Date.from(Instant.now().plus(durationDays, ChronoUnit.DAYS));
        String entitlementStatus = "FREE_TRIAL".equals(grantMode) ? "TRIAL" : "ACTIVE";

        List<VlsDeviceEntitlement> issued = new ArrayList<VlsDeviceEntitlement>(quantity);
        for (int i = 0; i < quantity; i++) {
            VlsDeviceEntitlement ent = new VlsDeviceEntitlement();
            ent.setId(UUID.randomUUID().toString());
            ent.setTenantId(tenantId);
            ent.setLicenseCode(generateLicenseCode(sku.getCategory()));
            ent.setOrderId(order.getId());
            ent.setSkuCode(sku.getSkuCode());
            ent.setCategory(sku.getCategory());
            if (i == 0 && StringUtils.isNotBlank(request.getDeviceId())) {
                ent.setDeviceId(request.getDeviceId().trim());
                ent.setDeviceName(request.getDeviceName());
                ent.setRegionName(request.getRegionName());
            }
            ent.setPlanLabel(sku.getName());
            ent.setRetentionDays(retentionDays);
            ent.setStatus(entitlementStatus);
            ent.setEffectiveAt(now);
            ent.setExpiresAt(expiresAt);
            ent.setRevision(1);
            ent.setCreateBy(username);
            ent.setCreateTime(now);
            ent.setUpdateTime(now);
            entitlementMapper.insert(ent);
            issued.add(ent);
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("idempotentReplay", false);
        if (receipt != null) {
            result.put("chargeId", receipt.getChargeId());
            result.put("chargedQuota", receipt.getChargedQuota());
        }
        result.put("order", order);
        result.put("entitlements", issued);
        return result;
    }

    private static Integer extractRetentionDays(String specJson) {
        if (StringUtils.isBlank(specJson)) {
            return null;
        }
        try {
            JSONObject obj = JSONUtil.parseObj(specJson);
            return obj.getInt("retentionDays");
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String generateLicenseCode(String category) {
        String prefix = "CS";
        if ("TRAFFIC_PLAN".equalsIgnoreCase(category)) prefix = "TP";
        else if ("SMART_SERVICE".equalsIgnoreCase(category)) prefix = "SS";
        return "VLS-" + prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    @Data
    public static class CreateOrderRequest {
        private String skuCode;
        private String grantMode;
        private Integer quantity;
        private Integer durationDays;
        private String billingBusinessId;
        private String deviceId;
        private String deviceName;
        private String regionName;
        private String remark;
    }
}
