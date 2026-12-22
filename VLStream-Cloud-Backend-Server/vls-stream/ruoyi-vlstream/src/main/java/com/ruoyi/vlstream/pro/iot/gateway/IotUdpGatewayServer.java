package com.ruoyi.vlstream.pro.iot.gateway;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Real UDP datagram listener routing JSON or codec-encoded packets through IotGatewayIngestionService.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class IotUdpGatewayServer {

    private final IotGatewayIngestionService ingestion;
    private final Map<String, DatagramSocket> listeners = new ConcurrentHashMap<String, DatagramSocket>();
    private final ExecutorService executor = Executors.newCachedThreadPool(
            task -> IotTcpTagGatewayServer.daemon(task, "iot-udp-listen"));

    public synchronized int start(IotGatewayEndpoint endpoint) throws IOException {
        DatagramSocket existing = listeners.get(endpoint.getId());
        if (existing != null && !existing.isClosed()) {
            return existing.getLocalPort();
        }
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
        try {
            while (!socket.isClosed()) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                byte[] payload = Arrays.copyOf(packet.getData(), packet.getLength());
                if (payload.length == 0) {
                    continue;
                }
                try {
                    handleDatagram(endpoint, payload);
                } catch (RuntimeException ex) {
                    log.debug("UDP packet rejected on {}: {}", endpoint.getId(), ex.getMessage());
                }
            }
        } catch (IOException ex) {
            if (!socket.isClosed()) {
                ingestion.recordError(endpoint, ex);
            }
        } finally {
            socket.close();
            listeners.remove(endpoint.getId(), socket);
        }
    }

    private void handleDatagram(IotGatewayEndpoint endpoint, byte[] payload) {
        String text = new String(payload, StandardCharsets.UTF_8).trim();
        String explicitDevice = null;
        Map<String, Object> preDecoded = null;
        byte[] rawForCodec = payload;
        if (JSONUtil.isTypeJSONObject(text)) {
            JSONObject obj = JSONUtil.parseObj(text);
            if (obj.containsKey("deviceId")) {
                explicitDevice = StringUtils.trimToNull(obj.getStr("deviceId"));
            }
            if (obj.containsKey("payload")) {
                String inner = obj.getStr("payload", "");
                rawForCodec = inner.getBytes(StandardCharsets.UTF_8);
            } else if (obj.get("properties") instanceof JSONObject) {
                preDecoded = new LinkedHashMap<String, Object>(obj.getJSONObject("properties"));
            }
        }
        ingestion.ingest(endpoint, explicitDevice, rawForCodec, preDecoded);
    }

    public synchronized void stop(String id) {
        DatagramSocket socket = listeners.remove(id);
        if (socket != null) {
            socket.close();
        }
    }

    @PreDestroy
    public synchronized void shutdown() {
        listeners.keySet().forEach(this::stop);
        executor.shutdownNow();
    }
}
