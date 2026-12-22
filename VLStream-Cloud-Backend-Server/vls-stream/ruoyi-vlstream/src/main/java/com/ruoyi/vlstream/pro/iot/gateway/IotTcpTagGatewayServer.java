package com.ruoyi.vlstream.pro.iot.gateway;

import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import javax.annotation.PreDestroy;
import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.*;

@Slf4j
@Component
@RequiredArgsConstructor
public class IotTcpTagGatewayServer {
    private final IotGatewayIngestionService ingestion;
    private final ConcurrentHashMap<String, RunningTcpListener> listeners = new ConcurrentHashMap<>();
    private final ExecutorService acceptors = Executors.newCachedThreadPool(task -> daemon(task, "iot-tcp-listen"));
    private final ExecutorService clients = new ThreadPoolExecutor(0, 64, 60, TimeUnit.SECONDS,
        new SynchronousQueue<>(), task -> daemon(task, "iot-tcp-client"));

    public synchronized int start(IotGatewayEndpoint endpoint) throws IOException {
        RunningTcpListener current = listeners.get(endpoint.getId());
        if (current != null) return current.server.getLocalPort();
        byte[] delimiter = delimiter(endpoint);
        RunningTcpListener listener = new RunningTcpListener();
        try {
            listener.server.bind(bindAddress(endpoint));
            listeners.put(endpoint.getId(), listener);
            acceptors.execute(() -> accept(endpoint, listener, delimiter));
            return listener.server.getLocalPort();
        } catch (IOException | RuntimeException ex) {
            listeners.remove(endpoint.getId(), listener);
            close(listener.server);
            throw ex;
        }
    }

    private void accept(IotGatewayEndpoint endpoint, RunningTcpListener listener, byte[] delimiter) {
        try {
            while (!listener.server.isClosed()) {
                Socket client = listener.server.accept();
                listener.clients.add(client);
                if (listener.server.isClosed()) { close(client); break; }
                try {
                    clients.execute(() -> read(endpoint, listener, client, delimiter));
                } catch (RejectedExecutionException full) {
                    listener.clients.remove(client);
                    close(client);
                }
            }
        } catch (IOException ex) {
            if (!listener.server.isClosed()) ingestion.recordError(endpoint, ex);
        } finally {
            synchronized (this) {
                if (listeners.get(endpoint.getId()) == listener) stop(endpoint.getId());
            }
        }
    }

    private void read(IotGatewayEndpoint endpoint, RunningTcpListener listener, Socket client, byte[] delimiter) {
        try (Socket connection = client; BufferedInputStream input = new BufferedInputStream(connection.getInputStream())) {
            byte[] frame = new byte[65536];
            int size = 0;
            while (!connection.isClosed()) {
                if (size == 0) connection.setSoTimeout(30000);
                int next;
                try {
                    next = input.read();
                } catch (SocketTimeoutException gap) {
                    if (size > 0 && delimiter.length == 0) {
                        ingestion.ingest(endpoint, null, Arrays.copyOf(frame, size), null);
                        size = 0;
                        continue;
                    }
                    break;
                }
                if (next < 0) {
                    if (size > 0) ingestion.ingest(endpoint, null, Arrays.copyOf(frame, size), null);
                    break;
                }
                if (size == frame.length) throw new IOException("TCP frame exceeds 64 KiB");
                if (size == 0 && delimiter.length == 0) connection.setSoTimeout(500);
                frame[size++] = (byte) next;
                if (endsWith(frame, size, delimiter)) {
                    int length = size - delimiter.length;
                    if (length > 0) {
                        byte[] candidate = Arrays.copyOf(frame, size);
                        byte[] stripped = Arrays.copyOf(frame, length);
                        try {
                            ingestion.ingest(endpoint, null, stripped, null);
                        } catch (RuntimeException firstFailure) {
                            // If the bound TAG_RULE ends with [T:...]/[TE:...], retry with frame delimiter intact.
                            ingestion.ingest(endpoint, null, candidate, null);
                        }
                    }
                    size = 0;
                }
            }
        } catch (IOException ex) {
            if (!listener.server.isClosed()) ingestion.recordError(endpoint, ex);
        } catch (RuntimeException ex) {
            log.debug("Rejected TCP frame on endpoint {}", endpoint.getId());
        } finally {
            listener.clients.remove(client);
        }
    }

    private static boolean endsWith(byte[] frame, int size, byte[] suffix) {
        if (suffix.length == 0 || suffix.length > size) return false;
        for (int index = 0; index < suffix.length; index++) {
            if (frame[size - suffix.length + index] != suffix[index]) return false;
        }
        return true;
    }

    static byte[] delimiter(IotGatewayEndpoint endpoint) {
        String value = endpoint.getFrameDelimiter();
        if (value == null || value.isEmpty()) return "TCP_JSON".equals(endpoint.getProtocolType()) ? new byte[]{10} : new byte[0];
        if (value.length() > 64) throw IotGatewayIngestionService.bad("Delimiter exceeds 64 characters");
        if (value.matches("(?i)([0-9a-f]{2})+")) {
            byte[] bytes = new byte[value.length() / 2];
            for (int pos = 0; pos < bytes.length; pos++) bytes[pos] = (byte) Integer.parseInt(value.substring(2*pos, 2*pos+2), 16);
            return bytes;
        }
        return value.replace("\\r", "\r").replace("\\n", "\n").replace("\\t", "\t").getBytes(StandardCharsets.UTF_8);
    }

    static InetSocketAddress bindAddress(IotGatewayEndpoint endpoint) {
        String host = endpoint.getHost();
        return host == null || host.trim().isEmpty() ? new InetSocketAddress(endpoint.getPort()) : new InetSocketAddress(host, endpoint.getPort());
    }

    static Thread daemon(Runnable task, String name) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        return thread;
    }

    public synchronized void stop(String id) {
        RunningTcpListener listener = listeners.remove(id);
        if (listener != null) {
            close(listener.server);
            listener.clients.forEach(IotTcpTagGatewayServer::close);
        }
    }

    @PreDestroy
    public synchronized void shutdown() {
        listeners.keySet().forEach(this::stop);
        clients.shutdownNow();
        acceptors.shutdownNow();
    }

    private static void close(Closeable socket) {
        try { socket.close(); } catch (IOException ex) { log.debug("Error closing TCP socket", ex); }
    }

    private static class RunningTcpListener {
        final ServerSocket server = new ServerSocket();
        final Set<Socket> clients = ConcurrentHashMap.newKeySet();
        RunningTcpListener() throws IOException { }
    }
}
