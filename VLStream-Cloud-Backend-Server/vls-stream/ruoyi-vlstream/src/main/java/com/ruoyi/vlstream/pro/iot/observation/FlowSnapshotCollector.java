package com.ruoyi.vlstream.pro.iot.observation;

import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.test.vlstream.service.SmartRuleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Poll only explicitly listed snapshot cameras. Never request frames or modify rules. */
@Component
@ConditionalOnProperty(prefix = "vlstream.observations", name = "collect-snapshots", havingValue = "true")
@Slf4j
@RequiredArgsConstructor
public class FlowSnapshotCollector {
    private final SmartRuleService smart;
    private final ObservationBindings bindings;
    private final RedissonClient redis;
    private final Set<String> active = ConcurrentHashMap.newKeySet();
    private final ExecutorService workers = Executors.newFixedThreadPool(2, task -> {
        Thread thread = new Thread(task, "vls-flow-snapshot");
        thread.setDaemon(true);
        return thread;
    });

    @Scheduled(fixedDelay = 5000, initialDelay = 5000)
    public void schedule() {
        for (ObservationBindings.Camera camera : bindings.getCameras()) {
            if (camera.isSnapshotOnly() && active.add(camera.getDeviceId())) workers.execute(() -> collect(camera));
        }
    }

    void collect(ObservationBindings.Camera camera) {
        String previous = TenantContextHolder.getTenantId();
        try {
            TenantContextHolder.setTenantId(camera.getTenantId());
            String key = "vls:observations:poll:" + camera.getTenantId() + ":" + camera.getDeviceId();
            if (redis.getBucket(key).trySet("1", camera.getPollSeconds(), TimeUnit.SECONDS)) {
                smart.collectFlowSnapshot(camera);
            }
        } catch (RuntimeException e) {
            log.warn("Flow snapshot unavailable for {} ({})", camera.getDeviceId(), e.getClass().getSimpleName());
        } finally {
            active.remove(camera.getDeviceId());
            if (previous == null) TenantContextHolder.clear();
            else TenantContextHolder.setTenantId(previous);
        }
    }

    @PreDestroy
    public void stop() {
        workers.shutdownNow();
    }
}
