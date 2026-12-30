package com.ruoyi.vlstream.pro.iot.store;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.vlstream.pro.iot.entity.IotTelemetryRecord;
import com.ruoyi.vlstream.pro.iot.mapper.IotTelemetryRecordMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * V1 MySQL implementation of {@link IotTelemetryStore}.
 */
@Service("mysqlIotTelemetryStore")
@RequiredArgsConstructor
public class MysqlIotTelemetryStoreImpl implements IotTelemetryStore {

    private static final int MAX_QUERY_LIMIT = 1000;

    private final IotTelemetryRecordMapper recordMapper;

    @Override
    public void writeTelemetry(String tenantId, String deviceId, String productId,
                               Map<String, Object> values, Instant reportedAt) {
        if (values == null || values.isEmpty() || StringUtils.isBlank(tenantId) || StringUtils.isBlank(deviceId)) {
            return;
        }
        Date timestamp = reportedAt == null ? new Date() : Date.from(reportedAt);
        // Serialize one measurement frame with one round trip. Keep tiny messages and
        // arbitrary large product payloads on the existing single-row path.
        List<IotTelemetryRecord> readings = values.size() >= 4 && values.size() <= 32 ? new ArrayList<>() : null;
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            if (StringUtils.isBlank(entry.getKey())) {
                continue;
            }
            IotTelemetryRecord record = new IotTelemetryRecord();
            record.setTenantId(tenantId);
            record.setDeviceId(deviceId);
            record.setProductId(StringUtils.defaultString(productId, ""));
            record.setIdentifier(entry.getKey());
            Object raw = entry.getValue();
            if (raw instanceof Number) {
                record.setValueNum(((Number) raw).doubleValue());
            } else if (raw instanceof Boolean) {
                record.setValueNum(((Boolean) raw) ? 1.0d : 0.0d);
                record.setValueStr(String.valueOf(raw));
            } else if (raw != null) {
                String text = raw instanceof String ? (String) raw : JSONUtil.toJsonStr(raw);
                record.setValueStr(StringUtils.abbreviate(text, 512));
            }
            record.setPayloadJson(JSONUtil.toJsonStr(Collections.singletonMap(entry.getKey(), raw)));
            record.setReportedAt(timestamp);
            if (readings == null) recordMapper.insert(record);
            else readings.add(record);
        }
        if (readings != null && !readings.isEmpty()) {
            if (recordMapper.insertReadings(readings) != readings.size()) {
                throw new IllegalStateException("Incomplete measurement write");
            }
        }
    }

    @Override
    public void writeEvent(String tenantId, String deviceId, String productId,
                           String eventIdentifier, Map<String, Object> payload, Instant reportedAt) {
        if (StringUtils.isAnyBlank(tenantId, deviceId, eventIdentifier)) {
            return;
        }
        IotTelemetryRecord record = new IotTelemetryRecord();
        record.setTenantId(tenantId);
        record.setDeviceId(deviceId);
        record.setProductId(StringUtils.defaultString(productId, ""));
        record.setIdentifier("event:" + eventIdentifier);
        record.setValueStr(StringUtils.abbreviate(eventIdentifier, 512));
        record.setPayloadJson(payload == null ? "{}" : JSONUtil.toJsonStr(payload));
        record.setReportedAt(reportedAt == null ? new Date() : Date.from(reportedAt));
        recordMapper.insert(record);
    }

    @Override
    public List<TelemetryPoint> querySeries(String tenantId, String deviceId, String identifier,
                                            Instant from, Instant to, int limit) {
        if (StringUtils.isAnyBlank(tenantId, deviceId, identifier)) {
            return Collections.emptyList();
        }
        int safeLimit = Math.max(1, Math.min(limit <= 0 ? 200 : limit, MAX_QUERY_LIMIT));
        LambdaQueryWrapper<IotTelemetryRecord> query = new LambdaQueryWrapper<IotTelemetryRecord>()
                .eq(IotTelemetryRecord::getTenantId, tenantId)
                .eq(IotTelemetryRecord::getDeviceId, deviceId)
                .eq(IotTelemetryRecord::getIdentifier, identifier);
        if (from != null) {
            query.ge(IotTelemetryRecord::getReportedAt, Date.from(from));
        }
        if (to != null) {
            query.le(IotTelemetryRecord::getReportedAt, Date.from(to));
        }
        query.orderByDesc(IotTelemetryRecord::getReportedAt)
                .last("LIMIT " + safeLimit);
        List<IotTelemetryRecord> rows = recordMapper.selectList(query);
        List<TelemetryPoint> points = toPoints(rows);
        Collections.reverse(points);
        return points;
    }

    @Override
    public List<TelemetryPoint> queryLatest(String tenantId, String deviceId, int limit) {
        if (StringUtils.isAnyBlank(tenantId, deviceId)) {
            return Collections.emptyList();
        }
        int safeLimit = Math.max(1, Math.min(limit <= 0 ? 50 : limit, MAX_QUERY_LIMIT));
        List<IotTelemetryRecord> rows = recordMapper.selectList(new LambdaQueryWrapper<IotTelemetryRecord>()
                .eq(IotTelemetryRecord::getTenantId, tenantId)
                .eq(IotTelemetryRecord::getDeviceId, deviceId)
                .orderByDesc(IotTelemetryRecord::getReportedAt)
                .last("LIMIT " + safeLimit));
        return toPoints(rows);
    }

    @Override
    public void deleteDeviceHistory(String tenantId, String deviceId) {
        if (StringUtils.isAnyBlank(tenantId, deviceId)) {
            return;
        }
        recordMapper.delete(new LambdaQueryWrapper<IotTelemetryRecord>()
                .eq(IotTelemetryRecord::getTenantId, tenantId)
                .eq(IotTelemetryRecord::getDeviceId, deviceId));
    }

    private static List<TelemetryPoint> toPoints(List<IotTelemetryRecord> rows) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        List<TelemetryPoint> result = new ArrayList<TelemetryPoint>(rows.size());
        for (IotTelemetryRecord r : rows) {
            result.add(new TelemetryPoint(
                    r.getDeviceId(),
                    r.getIdentifier(),
                    r.getValueNum(),
                    r.getValueStr(),
                    r.getPayloadJson(),
                    r.getReportedAt()
            ));
        }
        return result;
    }
}
