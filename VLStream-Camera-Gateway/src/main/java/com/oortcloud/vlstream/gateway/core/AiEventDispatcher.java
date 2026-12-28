package com.oortcloud.vlstream.gateway.core;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.model.AiEvent;
import com.oortcloud.vlstream.gateway.sink.AiEventSink;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 事件分发：SDK 回调线程只做"解析 + 入队"，本类后台线程负责推送。
 *
 * <ul>
 *   <li>有界队列：满时丢弃最旧事件并告警，保护 SDK 回调线程</li>
 *   <li>重试：单条事件按 max-retries 重试（指数退避）</li>
 *   <li>熔断：连续失败达到阈值 → OPEN（暂停推送，事件写本地 spool），冷却后 HALF_OPEN 探测，成功即 CLOSED 并补发 spool</li>
 * </ul>
 */
@Slf4j
@Component
public class AiEventDispatcher {

    public enum CircuitState { CLOSED, OPEN, HALF_OPEN }

    private final CameraGatewayProperties properties;
    private final AiEventSink sink;
    private final ObjectMapper objectMapper;

    private BlockingQueue<AiEvent> queue;
    private Thread worker;
    private volatile boolean running;

    private volatile CircuitState circuitState = CircuitState.CLOSED;
    private volatile long circuitOpenUntil;
    private int consecutiveFailures;

    private final AtomicLong received = new AtomicLong();
    private final AtomicLong sent = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong spooled = new AtomicLong();
    private final AtomicLong deadLettered = new AtomicLong();
    private volatile String lastError;
    private volatile OffsetDateTime lastSentTime;

    public AiEventDispatcher(CameraGatewayProperties properties, AiEventSink sink, ObjectMapper objectMapper) {
        this.properties = properties;
        this.sink = sink;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void init() {
        queue = new ArrayBlockingQueue<>(Math.max(100, properties.getSink().getQueueCapacity()));
        running = true;
        worker = new Thread(this::loop, "ai-event-dispatcher");
        worker.setDaemon(true);
        worker.start();
        if (properties.getSink().getToken() == null || properties.getSink().getToken().isBlank()) {
            log.warn("[AI网关] 未配置 ai-camera.sink.token（AI_GATEWAY_TOKEN），业务系统会拒绝推送");
        }
    }

    @PreDestroy
    public void shutdown() {
        running = false;
        if (worker != null) {
            worker.interrupt();
        }
        // 未发出的事件落盘，下次启动补发
        List<AiEvent> rest = new ArrayList<>();
        queue.drainTo(rest);
        rest.forEach(this::spool);
    }

    /**
     * 提交事件（SDK 回调线程调用，非阻塞）
     */
    public void submit(AiEvent event) {
        if (event == null) {
            return;
        }
        received.incrementAndGet();
        if (!queue.offer(event)) {
            AiEvent oldest = queue.poll();
            dropped.incrementAndGet();
            log.warn("[AI网关] 事件队列已满，丢弃最旧事件 {}", oldest == null ? "-" : oldest.brief());
            if (!queue.offer(event)) {
                dropped.incrementAndGet();
                log.warn("[AI网关] 事件队列已满，丢弃事件 {}", event.brief());
            }
        }
    }

    private void loop() {
        replaySpool();
        while (running) {
            try {
                AiEvent event = queue.poll(1, TimeUnit.SECONDS);
                if (event == null) {
                    tryCloseAndReplay();
                    continue;
                }
                if (circuitState == CircuitState.OPEN && System.currentTimeMillis() < circuitOpenUntil) {
                    spool(event);
                    continue;
                }
                if (circuitState == CircuitState.OPEN) {
                    circuitState = CircuitState.HALF_OPEN;
                    log.info("[AI网关] 熔断冷却结束，半开探测");
                }
                deliver(event);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.error("[AI网关] 分发线程异常", e);
            }
        }
    }

    private boolean deliver(AiEvent event) throws InterruptedException {
        int maxRetries = Math.max(0, properties.getSink().getMaxRetries());
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                sendOrQuarantine(event);
                onSuccess();
                return true;
            } catch (Exception e) {
                lastError = e.getMessage();
                log.warn("[AI网关] 推送失败({}/{}) {}: {}", attempt + 1, maxRetries + 1, event.brief(), e.getMessage());
                if (circuitState == CircuitState.HALF_OPEN) {
                    break;
                }
                if (attempt < maxRetries) {
                    Thread.sleep(Math.min(8000L, 500L << attempt));
                }
            }
        }
        failed.incrementAndGet();
        onFailure();
        spool(event);
        return false;
    }

    private synchronized void onSuccess() {
        consecutiveFailures = 0;
        if (circuitState != CircuitState.CLOSED) {
            circuitState = CircuitState.CLOSED;
            log.info("[AI网关] 熔断恢复（CLOSED），补发本地缓存事件");
            replaySpool();
        }
    }

    private void sendOrQuarantine(AiEvent event) throws Exception {
        try {
            AiEventSink.SendResult result = sink.send(event);
            sent.incrementAndGet();
            lastSentTime = OffsetDateTime.now();
            log.info("[AI网关] 推送成功 {} → {}", event.brief(), result.processStatus());
        } catch (AiEventSink.InvalidEventException invalid) {
            quarantine(objectMapper.writeValueAsString(event), invalid.getMessage());
        }
    }

    private void quarantine(String payload, String reason) throws IOException {
        Files.createDirectories(spoolDir());
        Path file = spoolDir().resolve("dead-letter-" + LocalDate.now() + ".jsonl");
        String record = objectMapper.writeValueAsString(Map.of("reason", reason, "payload", payload));
        Files.writeString(file, record + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        deadLettered.incrementAndGet();
        log.warn("[AI网关] 无法处理的事件已写入 {}：{}", file, reason);
    }

    private synchronized void onFailure() {
        consecutiveFailures++;
        int threshold = Math.max(1, properties.getSink().getCircuitFailureThreshold());
        if (circuitState == CircuitState.HALF_OPEN || consecutiveFailures >= threshold) {
            circuitState = CircuitState.OPEN;
            circuitOpenUntil = System.currentTimeMillis() + properties.getSink().getCircuitOpenSeconds() * 1000L;
            log.error("[AI网关] 推送连续失败 {} 次，熔断 {} 秒，期间事件写入本地 spool：{}", consecutiveFailures,
                    properties.getSink().getCircuitOpenSeconds(), lastError);
        }
    }

    /**
     * 空闲时：熔断冷却结束且有积压，则半开探测补发
     */
    private void tryCloseAndReplay() {
        if (circuitState == CircuitState.OPEN && System.currentTimeMillis() >= circuitOpenUntil && spoolFileCount() > 0) {
            circuitState = CircuitState.HALF_OPEN;
            replaySpool();
        }
    }

    // ======================== spool ========================

    private Path spoolDir() {
        return Paths.get(properties.getSink().getSpoolDir());
    }

    private synchronized void spool(AiEvent event) {
        try {
            Files.createDirectories(spoolDir());
            Path file = spoolDir().resolve("spool-" + LocalDate.now() + ".jsonl");
            try (BufferedWriter w = Files.newBufferedWriter(file, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                w.write(objectMapper.writeValueAsString(event));
                w.newLine();
            }
            spooled.incrementAndGet();
        } catch (IOException e) {
            log.error("[AI网关] 事件写入 spool 失败，事件丢失 {}", event.brief(), e);
        }
    }

    private long spoolFileCount() {
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(spoolDir(), "spool-*.jsonl")) {
            long n = 0;
            for (Path ignored : ds) {
                n++;
            }
            return n;
        } catch (IOException e) {
            return 0;
        }
    }

    /**
     * 补发 spool：逐文件读取，全部成功才删除文件；遇到失败停止（保留剩余部分）
     */
    private synchronized void replaySpool() {
        if (!Files.isDirectory(spoolDir())) {
            return;
        }
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(spoolDir(), "spool-*.jsonl")) {
            ds.forEach(files::add);
        } catch (IOException e) {
            return;
        }
        files.sort(Comparator.naturalOrder());
        for (Path file : files) {
            Path processing = file.resolveSibling(file.getFileName() + ".replaying");
            try {
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                int i = 0;
                for (; i < lines.size(); i++) {
                    String line = lines.get(i);
                    if (line.isBlank()) {
                        continue;
                    }
                    try {
                        AiEvent event;
                        try {
                            event = objectMapper.readValue(line, AiEvent.class);
                        } catch (com.fasterxml.jackson.core.JsonProcessingException invalid) {
                            quarantine(line, "事件 JSON 解析失败");
                            continue;
                        }
                        if (event == null) {
                            quarantine(line, "事件为空");
                            continue;
                        }
                        sendOrQuarantine(event);
                        consecutiveFailures = 0;
                        circuitState = CircuitState.CLOSED;
                    } catch (Exception e) {
                        lastError = e.getMessage();
                        circuitState = CircuitState.OPEN;
                        circuitOpenUntil = System.currentTimeMillis() + properties.getSink().getCircuitOpenSeconds() * 1000L;
                        break;
                    }
                }
                if (i < lines.size()) {
                    // 剩余部分写回
                    Files.write(processing, lines.subList(i, lines.size()), StandardCharsets.UTF_8);
                    Files.move(processing, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    log.warn("[AI网关] spool 补发中断，剩余 {} 条待下次补发", lines.size() - i);
                    return;
                }
                Files.deleteIfExists(file);
                log.info("[AI网关] spool 文件 {} 补发完成 {} 条", file.getFileName(), lines.size());
            } catch (Exception e) {
                log.error("[AI网关] spool 补发异常 {}", file, e);
                return;
            }
        }
    }

    public Map<String, Object> status() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("circuitState", circuitState);
        m.put("circuitOpenUntil", circuitState == CircuitState.OPEN ? new Date(circuitOpenUntil) : null);
        m.put("queueSize", queue.size());
        m.put("received", received.get());
        m.put("sent", sent.get());
        m.put("failed", failed.get());
        m.put("dropped", dropped.get());
        m.put("spooled", spooled.get());
        m.put("deadLettered", deadLettered.get());
        m.put("spoolFiles", spoolFileCount());
        m.put("lastError", lastError);
        m.put("lastSentTime", lastSentTime);
        m.put("sinkUrl", properties.getSink().getUrl());
        return m;
    }

    public CircuitState circuitState() {
        return circuitState;
    }
}
