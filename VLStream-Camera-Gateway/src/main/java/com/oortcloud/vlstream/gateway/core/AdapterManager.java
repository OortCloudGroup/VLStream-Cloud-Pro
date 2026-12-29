package com.oortcloud.vlstream.gateway.core;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 适配器生命周期管理。
 *
 * 按确认的策略：ISUP 等接入通道不可用（SDK 加载失败、端口监听失败）时直接熔断——标记 DOWN 并记录原因，
 * 不自动切换到其他事件通道；修复后通过 POST /ai-camera/adapters/{name}/restart 手动恢复。
 */
@Slf4j
@Component
public class AdapterManager implements SmartLifecycle {

    public enum AdapterState { DISABLED, STARTING, UP, DOWN, STOPPED }

    private final List<CameraVendorAdapter> adapters;
    private final AiEventDispatcher dispatcher;
    private final Map<String, AdapterState> states = new ConcurrentHashMap<>();
    private final Map<String, String> reasons = new ConcurrentHashMap<>();
    private final Map<String, OffsetDateTime> since = new ConcurrentHashMap<>();
    private volatile boolean running;

    public AdapterManager(List<CameraVendorAdapter> adapters, AiEventDispatcher dispatcher) {
        this.adapters = adapters;
        this.dispatcher = dispatcher;
    }

    @Override
    public void start() {
        running = true;
        adapters.forEach(this::startAdapter);
    }

    private void startAdapter(CameraVendorAdapter adapter) {
        if (!adapter.enabled()) {
            setState(adapter, AdapterState.DISABLED, "配置未启用");
            log.info("[AI网关] 适配器 {} 未启用", adapter.name());
            return;
        }
        setState(adapter, AdapterState.STARTING, null);
        try {
            adapter.start(dispatcher);
            setState(adapter, AdapterState.UP, null);
            log.info("[AI网关] 适配器 {} 已启动", adapter.name());
        } catch (Throwable e) {
            // 熔断：不重试、不降级
            setState(adapter, AdapterState.DOWN, e.getClass().getSimpleName() + ": " + e.getMessage());
            log.error("[AI网关] 适配器 {} 启动失败，已熔断（DOWN）：{}", adapter.name(), e.getMessage(), e);
            try {
                adapter.stop();
            } catch (Throwable ignore) {
                // ignore
            }
        }
    }

    @SuppressWarnings("unchecked")
    public synchronized Map<String, Object> restart(String name) {
        CameraVendorAdapter adapter = adapters.stream().filter(a -> a.name().equalsIgnoreCase(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("适配器不存在：" + name));
        try {
            adapter.stop();
        } catch (Throwable e) {
            log.warn("[AI网关] 停止适配器 {} 异常：{}", name, e.getMessage());
        }
        startAdapter(adapter);
        Object s = status().get(adapter.name());
        return s == null ? new LinkedHashMap<>() : (Map<String, Object>) s;
    }

    private void setState(CameraVendorAdapter adapter, AdapterState state, String reason) {
        states.put(adapter.name(), state);
        if (reason == null) {
            reasons.remove(adapter.name());
        } else {
            reasons.put(adapter.name(), reason);
        }
        since.put(adapter.name(), OffsetDateTime.now());
    }

    public Map<String, Object> status() {
        Map<String, Object> result = new LinkedHashMap<>();
        for (CameraVendorAdapter a : adapters) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("state", states.getOrDefault(a.name(), AdapterState.STOPPED));
            m.put("reason", reasons.get(a.name()));
            m.put("since", since.get(a.name()));
            m.put("onlineDevices", a.onlineDevices().size());
            result.put(a.name(), m);
        }
        return result;
    }

    public List<DeviceSession> onlineDevices() {
        List<DeviceSession> list = new ArrayList<>();
        adapters.forEach(a -> list.addAll(a.onlineDevices()));
        return list;
    }

    public boolean anyUp() {
        return states.values().stream().anyMatch(s -> s == AdapterState.UP);
    }

    @Override
    public void stop() {
        adapters.forEach(a -> {
            try {
                a.stop();
            } catch (Throwable e) {
                log.warn("[AI网关] 停止适配器 {} 异常：{}", a.name(), e.getMessage());
            }
            states.put(a.name(), AdapterState.STOPPED);
        });
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        // 晚于 Web 容器启动，早于其停止
        return Integer.MAX_VALUE - 100;
    }
}
