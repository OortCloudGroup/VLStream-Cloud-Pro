package com.ruoyi.vlstream.pro.iot.gateway;

import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import javax.annotation.PreDestroy;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

@Component
@Slf4j
@RequiredArgsConstructor
public class IotCoapGatewayAdapter {
    private final IotGatewayIngestionService ingestion;
    private final Map<String, DatagramSocket> listeners = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newCachedThreadPool(task -> IotTcpTagGatewayServer.daemon(task, "iot-coap-listen"));

    public synchronized int start(IotGatewayEndpoint endpoint) throws IOException {
        DatagramSocket existing = listeners.get(endpoint.getId());
        if (existing != null) return existing.getLocalPort();
        DatagramSocket socket = new DatagramSocket(null);
        try {
            socket.bind(IotTcpTagGatewayServer.bindAddress(endpoint));
            listeners.put(endpoint.getId(), socket);
            executor.execute(() -> listen(endpoint, socket));
            return socket.getLocalPort();
        } catch (IOException | RuntimeException ex) {
            listeners.remove(endpoint.getId(), socket);
            socket.close();
            throw ex;
        }
    }

    private void listen(IotGatewayEndpoint endpoint, DatagramSocket socket) {
        byte[] buffer = new byte[65535];
        Map<String, Reply> recent = new LinkedHashMap<>();
        try {
            while (!socket.isClosed()) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                try { handle(endpoint, socket, packet, recent); }
                catch (IOException | RuntimeException ex) { log.debug("CoAP packet rejected on {}", endpoint.getId()); }
            }
        } catch (IOException ex) {
            if (!socket.isClosed()) ingestion.recordError(endpoint, ex);
        } finally {
            socket.close();
            listeners.remove(endpoint.getId(), socket);
        }
    }

    private void handle(IotGatewayEndpoint endpoint, DatagramSocket socket, DatagramPacket packet,
                        Map<String, Reply> recent) throws IOException {
        ByteBuffer input = ByteBuffer.wrap(packet.getData(), 0, packet.getLength());
        if (input.remaining() < 4) return;
        int header = input.get() & 255;
        int type = (header >>> 4) & 3;
        int tokenLength = header & 15;
        int method = input.get() & 255;
        short messageId = input.getShort();
        if ((header >>> 6) != 1 || type > 1 || tokenLength > 8 || input.remaining() < tokenLength) return;
        byte[] token = new byte[tokenLength];
        input.get(token);
        String key = packet.getSocketAddress() + "/" + messageId;
        Reply cached = recent.get(key);
        if (type == 0 && cached != null && System.nanoTime() - cached.time < TimeUnit.SECONDS.toNanos(247)) {
            socket.send(new DatagramPacket(cached.bytes, cached.bytes.length, packet.getSocketAddress()));
            return;
        }
        int response = 0x85;
        if (method == 2 || method == 3) {
            try {
                String device = readOptions(input);
                byte[] payload = new byte[input.remaining()];
                input.get(payload);
                ingestion.ingest(endpoint, device, payload, null);
                response = 0x44;
            } catch (RuntimeException rejected) {
                response = 0x80;
            }
        }
        if (type == 0) {
            byte[] ack = ByteBuffer.allocate(4 + tokenLength).put((byte)(0x60 | tokenLength))
                .put((byte)response).putShort(messageId).put(token).array();
            if (recent.size() >= 1024) recent.remove(recent.keySet().iterator().next());
            recent.put(key, new Reply(ack));
            socket.send(new DatagramPacket(ack, ack.length, packet.getSocketAddress()));
        }
    }

    private static String readOptions(ByteBuffer input) {
        int number = 0;
        List<String> path = new ArrayList<>();
        String queryDevice = null;
        while (input.hasRemaining()) {
            int descriptor = input.get() & 255;
            if (descriptor == 255) {
                if (!input.hasRemaining()) throw new IllegalArgumentException("Empty CoAP payload marker");
                break;
            }
            number = Math.addExact(number, extended(input, descriptor >>> 4));
            int size = extended(input, descriptor & 15);
            if (size > input.remaining()) throw new IllegalArgumentException("Truncated CoAP option");
            if (number == 11 || number == 15) {
                String value = new String(input.array(), input.position(), size, StandardCharsets.UTF_8);
                if (number == 11) path.add(value);
                else if (value.startsWith("deviceId=")) queryDevice = value.substring(9);
            } else if ((number & 1) != 0 && number != 3 && number != 7) {
                throw new IllegalArgumentException("Unsupported critical CoAP option");
            }
            input.position(input.position() + size);
        }
        if (path.size() == 3 && "iot".equals(path.get(0)) && "telemetry".equals(path.get(2))) {
            if (queryDevice != null && !queryDevice.equals(path.get(1))) throw new IllegalArgumentException("Conflicting CoAP device identifiers");
            return path.get(1);
        }
        return queryDevice;
    }

    private static int extended(ByteBuffer input, int nibble) {
        if (nibble < 13) return nibble;
        if (nibble == 13) return 13 + (input.get() & 255);
        if (nibble == 14) return 269 + (input.getShort() & 65535);
        throw new IllegalArgumentException("Reserved CoAP option nibble");
    }

    public synchronized void stop(String id) {
        DatagramSocket socket = listeners.remove(id);
        if (socket != null) socket.close();
    }

    @PreDestroy
    public synchronized void shutdown() {
        listeners.keySet().forEach(this::stop);
        executor.shutdownNow();
    }

    private static class Reply {
        final byte[] bytes;
        final long time = System.nanoTime();
        Reply(byte[] bytes) { this.bytes = bytes; }
    }
}
