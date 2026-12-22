package com.ruoyi.vlstream.pro.iot.gateway;

import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import javax.annotation.PreDestroy;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static com.ruoyi.vlstream.pro.iot.gateway.IotGatewayIngestionService.bad;

/** One periodic task per running gateway. Blocking I/O never occupies Spring's shared scheduler. */
@Slf4j
abstract class IotPollingAdapter {
    private static final int OFFLINE_FAILURE_THRESHOLD = 3;
    private final Map<String, java.util.concurrent.atomic.AtomicInteger> failureCounts = new ConcurrentHashMap<>();
    private final Map<String, Poll> active = new ConcurrentHashMap<>();
    private final ScheduledThreadPoolExecutor pool = new ScheduledThreadPoolExecutor(4,
        task -> IotTcpTagGatewayServer.daemon(task, "iot-gateway-poll"));

    IotPollingAdapter() {
        pool.setRemoveOnCancelPolicy(true);
    }

    abstract List<? extends IotPointMapping> validate(IotGatewayEndpoint endpoint);

    public abstract Map<String, Object> pollOnce(IotGatewayEndpoint endpoint);

    void start(IotGatewayEndpoint endpoint) {
        validate(endpoint);
        if (StringUtils.isBlank(endpoint.getDeviceId())) throw bad("请先绑定轮询设备");
        active.computeIfAbsent(endpoint.getId(), id -> {
            Poll poll = new Poll(endpoint);
            poll.task = pool.scheduleWithFixedDelay(poll, 0, endpoint.getPollIntervalSeconds(), TimeUnit.SECONDS);
            return poll;
        });
    }

    void stop(String id) {
        failureCounts.remove(id);
        Poll poll = active.remove(id);
        if (poll != null) poll.stop();
    }

    protected void onPollFailure(IotGatewayEndpoint endpoint) {
        // Subclasses with ingestion access may mark bound device OFFLINE after threshold.
    }

    void recordPollOutcome(IotGatewayEndpoint endpoint, boolean success) {
        if (endpoint == null || endpoint.getId() == null) return;
        if (success) {
            failureCounts.remove(endpoint.getId());
            return;
        }
        int count = failureCounts.computeIfAbsent(endpoint.getId(), k -> new java.util.concurrent.atomic.AtomicInteger())
            .incrementAndGet();
        if (count == OFFLINE_FAILURE_THRESHOLD) {
            onPollFailure(endpoint);
        }
    }

    Map<String, Object> pollNow(IotGatewayEndpoint endpoint) {
        if (!active.containsKey(endpoint.getId())) return pollOnce(endpoint);
        return withRunningGateway(endpoint, () -> pollOnce(endpoint));
    }

    /** Serialize manual I/O with this gateway's periodic task, including on a shared RTU line. */
    <T> T withRunningGateway(IotGatewayEndpoint endpoint, Supplier<T> action) {
        Poll poll = active.get(endpoint.getId());
        if (poll == null) throw bad("本机无活动轮询任务，请重新启动网关后操作");
        synchronized (poll) {
            if (poll.stopped || poll != active.get(endpoint.getId())
                || !Objects.equals(poll.endpoint.getTenantId(), endpoint.getTenantId())
                || !Objects.equals(poll.endpoint.getRevision(), endpoint.getRevision())) {
                throw bad("网关已停止或配置已变更，请重新确认");
            }
            return action.get();
        }
    }

    @PreDestroy
    public void shutdown() {
        active.keySet().forEach(this::stop);
        pool.shutdownNow();
    }

    // Pin the vetted numeric address. A later DNS change must not redirect the socket.
    static InetSocketAddress resolve(IotSecurityGuard security, IotGatewayEndpoint endpoint) throws UnknownHostException {
        InetAddress address = InetAddress.getByName(endpoint.getHost());
        security.validateInfraEndpoint(address.getHostAddress(), endpoint.getPort(), endpoint.getProtocolType());
        return new InetSocketAddress(address, endpoint.getPort());
    }

    private final class Poll implements Runnable {
        private final IotGatewayEndpoint endpoint;
        private ScheduledFuture<?> task;
        private boolean stopped;

        Poll(IotGatewayEndpoint endpoint) {
            this.endpoint = endpoint;
        }

        @Override
        public synchronized void run() {
            if (stopped) return;
            try {
                pollOnce(endpoint);
                recordPollOutcome(endpoint, true);
            } catch (RuntimeException ex) {
                // pollOnce records a sanitized error against this tenant's endpoint.
                log.debug("Gateway poll failed on {}", endpoint.getId());
                recordPollOutcome(endpoint, false);
            }
        }

        synchronized void stop() {
            stopped = true;
            task.cancel(false);
        }
    }
}
