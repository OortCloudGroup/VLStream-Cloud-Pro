package com.ruoyi.vlstream.pro.iot.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotRouteDeliveryLog;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteDeliveryLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Persists and queries per-route outbound delivery logs for Webhook, MQ, External DB, and OSS file routes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IotRouteDeliveryLogService {

    private static final int MAX_PAYLOAD_LEN = 65536;

    private final IotRouteDeliveryLogMapper deliveryLogMapper;
    private final IotProductService productService;

    public void record(String tenantId,
                       String productId,
                       String routeId,
                       String routeType,
                       String deviceId,
                       String eventType,
                       String targetSummary,
                       String payloadJson,
                       boolean success,
                       Integer httpStatus,
                       String errorMessage) {
        if (StringUtils.isAnyBlank(tenantId, productId, routeId, routeType)) {
            return;
        }
        try {
            IotRouteDeliveryLog entry = new IotRouteDeliveryLog();
            entry.setId(UUID.randomUUID().toString());
            entry.setTenantId(tenantId);
            entry.setProductId(productId);
            entry.setRouteId(routeId);
            entry.setRouteType(routeType.trim().toUpperCase(Locale.ROOT));
            entry.setDeviceId(StringUtils.left(StringUtils.trimToNull(deviceId), 64));
            entry.setEventType(StringUtils.left(StringUtils.defaultIfBlank(eventType, "TELEMETRY").toUpperCase(Locale.ROOT), 64));
            entry.setTargetSummary(StringUtils.left(StringUtils.trimToNull(targetSummary), 255));
            entry.setPayloadJson(StringUtils.left(payloadJson, MAX_PAYLOAD_LEN));
            entry.setStatus(success ? "SUCCESS" : "FAILED");
            entry.setHttpStatus(httpStatus);
            entry.setErrorMessage(StringUtils.left(StringUtils.trimToNull(errorMessage), 512));
            entry.setDeliveredAt(new Date());
            deliveryLogMapper.insert(entry);
        } catch (Exception ex) {
            log.warn("Failed to persist route delivery log: routeId={}, err={}", routeId, ex.getMessage());
        }
    }

    public Map<String, Object> listPage(String productId,
                                        String routeType,
                                        String status,
                                        int pageNum,
                                        int pageSize) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        int safePage = Math.max(1, pageNum);
        int safeSize = Math.max(1, Math.min(pageSize, 100));
        int offset = (safePage - 1) * safeSize;

        LambdaQueryWrapper<IotRouteDeliveryLog> countQuery = buildFilter(tenantId, productId, routeType, status);
        Long totalCount = deliveryLogMapper.selectCount(countQuery);
        long total = totalCount == null ? 0L : totalCount;

        List<IotRouteDeliveryLog> rows;
        if (total == 0L || offset >= total) {
            rows = Collections.emptyList();
        } else {
            LambdaQueryWrapper<IotRouteDeliveryLog> pageQuery = buildFilter(tenantId, productId, routeType, status)
                    .orderByDesc(IotRouteDeliveryLog::getDeliveredAt)
                    .last("LIMIT " + offset + ", " + safeSize);
            rows = deliveryLogMapper.selectList(pageQuery);
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("rows", rows == null ? Collections.emptyList() : rows);
        result.put("total", total);
        result.put("pageNum", safePage);
        result.put("pageSize", safeSize);
        return result;
    }

    public IotRouteDeliveryLog requireOwnedLog(String productId, String logId, String tenantId) {
        productService.requireOwnedProduct(productId, tenantId);
        IotRouteDeliveryLog entry = deliveryLogMapper.selectOne(new LambdaQueryWrapper<IotRouteDeliveryLog>()
                .eq(IotRouteDeliveryLog::getId, logId)
                .eq(IotRouteDeliveryLog::getTenantId, tenantId)
                .eq(IotRouteDeliveryLog::getProductId, productId));
        if (entry == null) {
            throw new ServiceException("投递日志不存在", 404);
        }
        return entry;
    }

    private static LambdaQueryWrapper<IotRouteDeliveryLog> buildFilter(String tenantId,
                                                                       String productId,
                                                                       String routeType,
                                                                       String status) {
        LambdaQueryWrapper<IotRouteDeliveryLog> query = new LambdaQueryWrapper<IotRouteDeliveryLog>()
                .eq(IotRouteDeliveryLog::getTenantId, tenantId)
                .eq(IotRouteDeliveryLog::getProductId, productId);
        if (StringUtils.isNotBlank(routeType)) {
            query.eq(IotRouteDeliveryLog::getRouteType, routeType.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.isNotBlank(status)) {
            query.eq(IotRouteDeliveryLog::getStatus, status.trim().toUpperCase(Locale.ROOT));
        }
        return query;
    }
}
