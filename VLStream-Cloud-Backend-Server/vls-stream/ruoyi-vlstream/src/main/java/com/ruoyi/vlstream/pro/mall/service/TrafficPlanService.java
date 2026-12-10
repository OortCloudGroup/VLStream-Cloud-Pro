package com.ruoyi.vlstream.pro.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.mall.entity.VlsSimCard;
import com.ruoyi.vlstream.pro.mall.entity.VlsSimUsageLog;
import com.ruoyi.vlstream.pro.mall.mapper.VlsSimCardMapper;
import com.ruoyi.vlstream.pro.mall.mapper.VlsSimUsageLogMapper;
import com.ruoyi.vlstream.pro.mall.spi.SimCarrierProvider;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Manages 4G IoT SIM card ledger, exact quota percentage calculation, CSV import, and carrier SPI sync.
 */
@Service

public class TrafficPlanService {

    private final VlsSimCardMapper simCardMapper;
    private final VlsSimUsageLogMapper usageLogMapper;
    private final SimCarrierProvider simCarrierProvider;

    public TrafficPlanService(VlsSimCardMapper simCardMapper, VlsSimUsageLogMapper usageLogMapper,
                              @org.springframework.beans.factory.annotation.Qualifier("httpSimCarrierProvider") SimCarrierProvider simCarrierProvider) {
        this.simCardMapper = simCardMapper;
        this.usageLogMapper = usageLogMapper;
        this.simCarrierProvider = simCarrierProvider;
    }

    public Map<String, Object> getSummary() {
        String tenantId = ProAuthContext.requireTenantId();
        List<VlsSimCard> cards = simCardMapper.selectList(new LambdaQueryWrapper<VlsSimCard>()
                .eq(VlsSimCard::getTenantId, tenantId)
                .eq(VlsSimCard::getDelFlag, "0"));

        long activeCount = 0L;
        long remainingMb = 0L;
        long alertCount = 0L;
        Date sevenDaysLater = Date.from(Instant.now().plus(7, ChronoUnit.DAYS));

        if (cards != null) {
            for (VlsSimCard c : cards) {
                if (!"SUSPENDED".equalsIgnoreCase(c.getStatus()) && !"EXPIRED".equalsIgnoreCase(c.getStatus())) {
                    activeCount++;
                    long quota = c.getMonthlyQuotaMb() == null ? 0L : Math.max(0L, c.getMonthlyQuotaMb());
                    long used = c.getUsedMb() == null ? 0L : Math.max(0L, c.getUsedMb());
                    remainingMb += Math.max(0L, quota - used);
                }
                boolean expiringSoon = c.getExpiresAt() != null && !c.getExpiresAt().after(sevenDaysLater);
                if ("NEAR_LIMIT".equalsIgnoreCase(c.getStatus())
                        || "EXHAUSTED".equalsIgnoreCase(c.getStatus())
                        || expiringSoon) {
                    alertCount++;
                }
            }
        }

        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        summary.put("activeSimCount", activeCount);
        summary.put("remainingTotalMb", remainingMb);
        summary.put("expiringOrNearLimitCount", alertCount);
        return summary;
    }

    public List<Map<String, Object>> listCards(String keyword, String region, String status) {
        String tenantId = ProAuthContext.requireTenantId();
        LambdaQueryWrapper<VlsSimCard> query = new LambdaQueryWrapper<VlsSimCard>()
                .eq(VlsSimCard::getTenantId, tenantId)
                .eq(VlsSimCard::getDelFlag, "0");
        if (StringUtils.isNotBlank(status)) {
            query.eq(VlsSimCard::getStatus, status.trim().toUpperCase());
        }
        if (StringUtils.isNotBlank(region)) {
            query.like(VlsSimCard::getRegionName, region.trim());
        }
        if (StringUtils.isNotBlank(keyword)) {
            String kw = keyword.trim();
            query.and(w -> w.like(VlsSimCard::getIccid, kw)
                    .or().like(VlsSimCard::getDeviceName, kw)
                    .or().like(VlsSimCard::getLicenseCode, kw));
        }
        query.orderByDesc(VlsSimCard::getCreateTime);
        List<VlsSimCard> cards = simCardMapper.selectList(query);
        if (cards == null || cards.isEmpty()) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> views = new ArrayList<Map<String, Object>>(cards.size());
        for (VlsSimCard card : cards) {
            views.add(toCardView(card));
        }
        return views;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createCard(VlsSimCard input) {
        String tenantId = ProAuthContext.requireTenantId();
        if (input == null || StringUtils.isBlank(input.getIccid())) {
            throw new ServiceException("SIM 卡 ICCID 不能为空", 400);
        }
        String iccid = input.getIccid().trim();
        if (!iccid.matches("^[A-Za-z0-9]{10,24}$")) {
            throw new ServiceException("ICCID 格式不合法（需 10-24 位字母或数字）", 400);
        }
        VlsSimCard dup = simCardMapper.selectOne(new LambdaQueryWrapper<VlsSimCard>()
                .eq(VlsSimCard::getIccid, iccid)
                .eq(VlsSimCard::getDelFlag, "0"));
        if (dup != null) {
            throw new ServiceException("该 ICCID 已录入台账: " + iccid, 409);
        }

        long quotaMb = input.getMonthlyQuotaMb() == null || input.getMonthlyQuotaMb() <= 0
                ? 51200L : input.getMonthlyQuotaMb();
        long usedMb = input.getUsedMb() == null || input.getUsedMb() < 0 ? 0L : input.getUsedMb();
        Date now = new Date();

        VlsSimCard card = new VlsSimCard();
        card.setId(UUID.randomUUID().toString());
        card.setTenantId(tenantId);
        card.setIccid(iccid);
        card.setCarrier(StringUtils.defaultIfBlank(input.getCarrier(), "中国移动"));
        card.setDeviceId(StringUtils.trimToNull(input.getDeviceId()));
        card.setDeviceName(input.getDeviceName());
        card.setRegionName(input.getRegionName());
        card.setLicenseCode(StringUtils.defaultIfBlank(input.getLicenseCode(),
                "SIM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase()));
        card.setPlanLabel(StringUtils.defaultIfBlank(input.getPlanLabel(), (quotaMb / 1024L) + "GB 月包"));
        card.setMonthlyQuotaMb(quotaMb);
        card.setUsedMb(usedMb);
        card.setStatus(resolveQuotaStatus(usedMb, quotaMb));
        card.setExpiresAt(input.getExpiresAt() != null ? input.getExpiresAt() : Date.from(Instant.now().plus(365, ChronoUnit.DAYS)));
        card.setRevision(1);
        card.setDelFlag("0");
        card.setCreateBy(ProAuthContext.currentUsername());
        card.setCreateTime(now);
        card.setUpdateTime(now);
        simCardMapper.insert(card);
        return toCardView(card);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importCardsCsv(String csvContent) {
        if (StringUtils.isBlank(csvContent)) {
            throw new ServiceException("导入内容不能为空", 400);
        }
        String[] lines = csvContent.split("\\r?\\n");
        int imported = 0;
        int skipped = 0;
        for (String line : lines) {
            String trimmed = StringUtils.trimToEmpty(line);
            if (StringUtils.isBlank(trimmed) || trimmed.toLowerCase().startsWith("iccid")) {
                continue;
            }
            String[] cols = trimmed.split(",");
            try {
                VlsSimCard card = new VlsSimCard();
                card.setIccid(cols[0].trim());
                if (cols.length > 1) card.setCarrier(cols[1].trim());
                if (cols.length > 2 && StringUtils.isNotBlank(cols[2])) card.setMonthlyQuotaMb(Long.parseLong(cols[2].trim()));
                if (cols.length > 3 && StringUtils.isNotBlank(cols[3])) card.setUsedMb(Long.parseLong(cols[3].trim()));
                if (cols.length > 4) card.setDeviceId(cols[4].trim());
                if (cols.length > 5) card.setDeviceName(cols[5].trim());
                createCard(card);
                imported++;
            } catch (Exception ex) {
                skipped++;
            }
        }
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("importedCount", imported);
        result.put("skippedCount", skipped);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> syncCardUsage(String cardId) {
        String tenantId = ProAuthContext.requireTenantId();
        VlsSimCard card = requireOwnedCard(cardId, tenantId);
        SimCarrierProvider.SimUsageSnapshot snapshot = simCarrierProvider.queryUsage(card);
        Date now = new Date();
        card.setUsedMb(snapshot.getUsedMb());
        if (snapshot.getMonthlyQuotaMb() > 0) {
            card.setMonthlyQuotaMb(snapshot.getMonthlyQuotaMb());
        }
        card.setStatus(resolveQuotaStatus(card.getUsedMb(), card.getMonthlyQuotaMb()));
        card.setLastSyncedAt(now);
        card.setUpdateTime(now);
        simCardMapper.updateById(card);

        VlsSimUsageLog logEntry = new VlsSimUsageLog();
        logEntry.setId(UUID.randomUUID().toString());
        logEntry.setTenantId(tenantId);
        logEntry.setSimCardId(card.getId());
        logEntry.setIccid(card.getIccid());
        logEntry.setUsedMb(card.getUsedMb());
        logEntry.setQuotaMb(card.getMonthlyQuotaMb());
        logEntry.setProviderCode(snapshot.getProviderCode());
        logEntry.setRecordedAt(now);
        usageLogMapper.insert(logEntry);

        return toCardView(card);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateStatus(String cardId, String status) {
        String tenantId = ProAuthContext.requireTenantId();
        VlsSimCard card = requireOwnedCard(cardId, tenantId);
        String next = StringUtils.upperCase(StringUtils.trimToEmpty(status));
        if ("SUSPENDED".equals(next)) {
            card.setStatus("SUSPENDED");
        } else if ("ACTIVE".equals(next)) {
            card.setStatus(resolveQuotaStatus(card.getUsedMb(), card.getMonthlyQuotaMb()));
        } else {
            throw new ServiceException("不支持的 SIM 卡状态: " + status, 400);
        }
        card.setUpdateTime(new Date());
        simCardMapper.updateById(card);
        return toCardView(card);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> renewCard(String cardId, int extraDays) {
        String tenantId = ProAuthContext.requireTenantId();
        VlsSimCard card = requireOwnedCard(cardId, tenantId);
        int safeDays = extraDays <= 0 ? 30 : Math.min(extraDays, 3650);
        Instant nowInstant = Instant.now();
        Instant currentExpiry = card.getExpiresAt() == null ? nowInstant : card.getExpiresAt().toInstant();
        Instant base = currentExpiry.isAfter(nowInstant) ? currentExpiry : nowInstant;
        card.setExpiresAt(Date.from(base.plus(safeDays, ChronoUnit.DAYS)));
        if (!"SUSPENDED".equalsIgnoreCase(card.getStatus())) {
            card.setStatus(resolveQuotaStatus(card.getUsedMb(), card.getMonthlyQuotaMb()));
        }
        card.setUpdateTime(new Date());
        simCardMapper.updateById(card);
        return toCardView(card);
    }

    public static int calculateUsagePercent(Long usedMb, Long monthlyQuotaMb) {
        if (monthlyQuotaMb == null || monthlyQuotaMb <= 0L || usedMb == null || usedMb <= 0L) {
            return 0;
        }
        long pct = Math.round((usedMb * 100.0d) / monthlyQuotaMb);
        return (int) Math.max(0L, Math.min(100L, pct));
    }

    public static String resolveQuotaStatus(Long usedMb, Long monthlyQuotaMb) {
        int pct = calculateUsagePercent(usedMb, monthlyQuotaMb);
        if (pct >= 100) {
            return "EXHAUSTED";
        }
        if (pct >= 85) {
            return "NEAR_LIMIT";
        }
        return "ACTIVE";
    }

    private VlsSimCard requireOwnedCard(String cardId, String tenantId) {
        if (StringUtils.isBlank(cardId)) {
            throw new ServiceException("SIM 卡 ID 不能为空", 400);
        }
        VlsSimCard card = simCardMapper.selectOne(new LambdaQueryWrapper<VlsSimCard>()
                .eq(VlsSimCard::getId, cardId.trim())
                .eq(VlsSimCard::getTenantId, tenantId)
                .eq(VlsSimCard::getDelFlag, "0"));
        if (card == null) {
            throw new ServiceException("SIM 卡记录不存在或无权操作", 404);
        }
        return card;
    }

    private static Map<String, Object> toCardView(VlsSimCard card) {
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("card", card);
        view.put("usagePercent", calculateUsagePercent(card.getUsedMb(), card.getMonthlyQuotaMb()));
        return view;
    }
}
