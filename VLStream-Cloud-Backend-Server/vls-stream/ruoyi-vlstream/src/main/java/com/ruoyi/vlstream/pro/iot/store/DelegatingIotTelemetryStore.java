package com.ruoyi.vlstream.pro.iot.store;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;

@Slf4j
@Primary
@Service("delegatingIotTelemetryStore")
public class DelegatingIotTelemetryStore implements IotTelemetryStore {
    private final MysqlIotTelemetryStoreImpl mysql;
    private final TDengineIotTelemetryStoreImpl tdengine;
    private final Mode mode;
    private enum Mode { MYSQL, TDENGINE, DUAL }
    private volatile String fallbackReason;

    public DelegatingIotTelemetryStore(MysqlIotTelemetryStoreImpl mysql, TDengineIotTelemetryStoreImpl tdengine,
            @Value("${vlstream.iot.telemetry.store:mysql}") String storeMode) {
        this.mysql = mysql;
        this.tdengine = tdengine;
        this.mode = Mode.valueOf(storeMode.trim().toUpperCase(Locale.ROOT));
    }

    private void failed(RuntimeException failure) {
        fallbackReason = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
        log.warn("TDengine unavailable; using MySQL: {}", fallbackReason);
    }

    private void write(Consumer<IotTelemetryStore> operation) {
        if (mode != Mode.TDENGINE) operation.accept(mysql);
        if (mode == Mode.MYSQL) return;
        try {
            operation.accept(tdengine);
            fallbackReason = null;
        } catch (RuntimeException failure) {
            failed(failure);
            if (mode == Mode.TDENGINE) operation.accept(mysql);
        }
    }

    private List<TelemetryPoint> read(Function<IotTelemetryStore,List<TelemetryPoint>> operation) {
        if (mode == Mode.MYSQL || (mode == Mode.DUAL && !tdengine.isConfigured())) return operation.apply(mysql);
        List<TelemetryPoint> points;
        try {
            points = operation.apply(tdengine);
            fallbackReason = null;
        } catch (RuntimeException failure) {
            failed(failure);
            return operation.apply(mysql);
        }
        if (mode == Mode.DUAL && points.isEmpty()) {
            points = operation.apply(mysql);
            if (!points.isEmpty()) fallbackReason = "No TDengine rows; served MySQL history";
        }
        return points;
    }

    @Override
    public void writeTelemetry(String tenant, String device, String product, Map<String,Object> values, Instant time) {
        write(store -> store.writeTelemetry(tenant, device, product, values, time));
    }
    @Override
    public void writeEvent(String tenant, String device, String product, String identifier, Map<String,Object> payload, Instant time) {
        write(store -> store.writeEvent(tenant, device, product, identifier, payload, time));
    }
    @Override
    public List<TelemetryPoint> querySeries(String tenant, String device, String identifier, Instant from, Instant to, int limit) {
        return read(store -> store.querySeries(tenant, device, identifier, from, to, limit));
    }
    @Override
    public List<TelemetryPoint> queryLatest(String tenant, String device, int limit) {
        return read(store -> store.queryLatest(tenant, device, limit));
    }
    @Override
    public void deleteDeviceHistory(String tenant, String device) {
        if (mode != Mode.TDENGINE) mysql.deleteDeviceHistory(tenant, device);
        if (mode != Mode.MYSQL && tdengine.isConfigured()) {
            try { tdengine.deleteDeviceHistory(tenant, device); }
            catch (RuntimeException failure) { failed(failure); }
        }
    }

    public Map<String,Object> getStoreStatus() {
        Map<String,Object> status = new LinkedHashMap<>();
        boolean configured = tdengine.isConfigured();
        String reason = fallbackReason, version = null;
        if (configured) {
            try { version = tdengine.pingVersion(); }
            catch (RuntimeException failure) { reason = failure.getMessage(); }
        } else if (mode != Mode.MYSQL) reason = "TDengine URL not configured";
        status.put("activeMode", mode.name().toLowerCase(Locale.ROOT));
        status.put("tdengineConfigured", configured);
        status.put("tdengineHealthy", version != null);
        status.put("tdengineVersion", version);
        status.put("database", mode == Mode.MYSQL ? "MySQL" : tdengine.getDatabase());
        status.put("fallbackActive", mode != Mode.MYSQL && (version == null || reason != null));
        status.put("lastError", reason);
        return status;
    }
}
