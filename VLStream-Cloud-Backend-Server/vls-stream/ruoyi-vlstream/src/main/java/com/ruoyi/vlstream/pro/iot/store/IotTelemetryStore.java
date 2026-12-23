package com.ruoyi.vlstream.pro.iot.store;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Time-series storage abstraction (V1 backed by MySQL index table, future V2/V3 TDengine).
 * Business services MUST depend on this interface instead of writing raw telemetry SQL.
 */
public interface IotTelemetryStore {

    void writeTelemetry(String tenantId, String deviceId, String productId,
                        Map<String, Object> values, Instant reportedAt);

    void writeEvent(String tenantId, String deviceId, String productId,
                    String eventIdentifier, Map<String, Object> payload, Instant reportedAt);

    List<TelemetryPoint> querySeries(String tenantId, String deviceId, String identifier,
                                     Instant from, Instant to, int limit);

    List<TelemetryPoint> queryLatest(String tenantId, String deviceId, int limit);

    default void deleteDeviceHistory(String tenantId, String deviceId) {
    }
}
