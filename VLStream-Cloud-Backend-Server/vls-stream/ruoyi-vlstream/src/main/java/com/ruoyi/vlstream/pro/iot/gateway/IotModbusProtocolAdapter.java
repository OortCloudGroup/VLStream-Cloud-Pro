package com.ruoyi.vlstream.pro.iot.gateway;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import static com.ruoyi.vlstream.pro.iot.gateway.IotGatewayIngestionService.bad;

@Component
@Slf4j
@RequiredArgsConstructor
public class IotModbusProtocolAdapter {
    private final IotSecurityGuard security;
    private final IotGatewayIngestionService ingestion;
    private final AtomicInteger transactions = new AtomicInteger();
    private final Map<String, Poll> active = new ConcurrentHashMap<>();

    static boolean supports(String protocol) {
        return "MODBUS_TCP".equals(protocol) || "MODBUS_RTU".equals(protocol);
    }

    void validate(IotGatewayEndpoint endpoint) {
        if (!supports(endpoint.getProtocolType())) throw bad("Not a Modbus endpoint");
        security.validateInfraEndpoint(endpoint.getHost(), endpoint.getPort(), "Modbus Host");
        if (endpoint.getSlaveId() == null || endpoint.getSlaveId() < 0 || endpoint.getSlaveId() > 255) throw bad("Invalid Modbus unit id");
    }

    void start(IotGatewayEndpoint endpoint) {
        validate(endpoint);
        mappings(endpoint);
        active.putIfAbsent(endpoint.getId(), new Poll(endpoint));
    }

    void stop(String id) {
        Poll poll = active.remove(id);
        if (poll != null) synchronized (poll) { poll.stopped = true; }
    }

    @Scheduled(fixedDelay = 5000)
    public void pollDue() {
        for (Poll poll : active.values()) {
            synchronized (poll) {
                if (poll.stopped || System.currentTimeMillis() < poll.next) continue;
                try { pollOnce(poll.endpoint); }
                catch (RuntimeException ex) { log.debug("Modbus poll failed on {}", poll.endpoint.getId()); }
                finally { poll.next = System.currentTimeMillis() + 1000L * poll.endpoint.getPollIntervalSeconds(); }
            }
        }
    }

    public Map<String, Object> pollOnce(IotGatewayEndpoint endpoint) {
        Map<String, Object> decoded = new LinkedHashMap<>();
        try {
            validate(endpoint);
            List<RegisterMapping> mappings = mappings(endpoint);
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(endpoint.getHost(), endpoint.getPort()), 3000);
                socket.setSoTimeout(3000);
                DataInputStream input = new DataInputStream(socket.getInputStream());
                DataOutputStream output = new DataOutputStream(socket.getOutputStream());
                for (int index = 0; index < mappings.size();) {
                    RegisterMapping first = mappings.get(index);
                    int end = first.address + first.width();
                    int next = index + 1;
                    while (next < mappings.size()) {
                        RegisterMapping candidate = mappings.get(next);
                        int candidateEnd = candidate.address + candidate.width();
                        if (candidate.functionCode != first.functionCode || candidate.address > end || candidateEnd - first.address > 125) break;
                        end = Math.max(end, candidateEnd);
                        next++;
                    }
                    byte[] pdu = readRegisters(endpoint, input, output, first, end - first.address);
                    decoded.putAll(parseModbusResponseBytes(mappings.subList(index, next), first.address, pdu));
                    index = next;
                }
            }
        } catch (IOException | RuntimeException ex) {
            ingestion.recordError(endpoint, ex);
            throw bad("Modbus poll: " + ex.getMessage());
        }
        return ingestion.ingest(endpoint, null, null, decoded);
    }

    private byte[] readRegisters(IotGatewayEndpoint endpoint, DataInputStream input, DataOutputStream output,
                                 RegisterMapping first, int quantity) throws IOException {
        boolean rtu = "MODBUS_RTU".equals(endpoint.getProtocolType());
        int tx = transactions.incrementAndGet() & 65535;
        int unit = endpoint.getSlaveId();
        byte[] request = ByteBuffer.allocate(6).put((byte)unit).put((byte)first.functionCode)
            .putShort((short)first.address).putShort((short)quantity).array();
        if (!rtu) {
            output.writeShort(tx);
            output.writeShort(0);
            output.writeShort(request.length);
        }
        output.write(request);
        if (rtu) output.writeShort(Short.reverseBytes((short)crc16(request)));
        output.flush();
        int length = -1;
        if (!rtu) {
            if (input.readUnsignedShort() != tx || input.readUnsignedShort() != 0) throw new IOException("Invalid MBAP transaction/protocol");
            length = input.readUnsignedShort();
            if (length != 3 && length != 3 + 2 * quantity) throw new IOException("Invalid MBAP length");
        }
        if (input.readUnsignedByte() != unit) throw new IOException("Unexpected Modbus unit");
        int function = input.readUnsignedByte();
        int count = input.readUnsignedByte();
        if (function == (first.functionCode | 128)) throw new IOException("Modbus exception " + count);
        if (function != first.functionCode || count != quantity * 2 || (!rtu && length != 3 + count)) throw new IOException("Unexpected Modbus function/byte count");
        byte[] pdu = new byte[2 + count];
        pdu[0] = (byte)function;
        pdu[1] = (byte)count;
        input.readFully(pdu, 2, count);
        if (rtu) {
            byte[] adu = ByteBuffer.allocate(1 + pdu.length).put((byte)unit).put(pdu).array();
            if (crc16(adu) != (Short.reverseBytes(input.readShort()) & 65535)) throw new IOException("Invalid Modbus CRC");
        }
        return pdu;
    }

    public Map<String, Object> parseModbusResponseBytes(List<RegisterMapping> mappings, int baseAddress, byte[] pduBytes) {
        if (pduBytes == null || pduBytes.length < 4 || (pduBytes[1] & 255) != pduBytes.length - 2
            || pduBytes.length > 252 || (pduBytes.length & 1) != 0) throw bad("Invalid Modbus response PDU length");
        ByteBuffer data = ByteBuffer.wrap(pduBytes);
        Map<String, Object> decoded = new LinkedHashMap<>();
        for (RegisterMapping mapping : mappings) {
            int offset = 2 + 2 * (mapping.address - baseAddress);
            if (mapping.functionCode != pduBytes[0] || offset < 2 || offset + mapping.width()*2 > pduBytes.length) throw bad("Modbus PDU does not cover mapping");
            double value;
            switch (mapping.dataType) {
                case "INT16": value = data.getShort(offset); break;
                case "UINT16": value = data.getShort(offset) & 65535; break;
                case "INT32": value = data.getInt(offset); break;
                case "FLOAT32": value = data.getFloat(offset); break;
                default: throw bad("Unsupported Modbus data type");
            }
            decoded.put(mapping.identifier, value * mapping.scale + mapping.offset);
        }
        return decoded;
    }

    static List<RegisterMapping> mappings(IotGatewayEndpoint endpoint) {
        JSONArray json = JSONUtil.parseArray(endpoint.getRegisterMappingJson());
        if (json.isEmpty() || json.size() > 256) throw bad("Expected 1 to 256 register mappings");
        List<RegisterMapping> result = new ArrayList<>();
        Set<String> identifiers = new HashSet<>();
        for (int index = 0; index < json.size(); index++) {
            JSONObject item = json.getJSONObject(index);
            RegisterMapping mapping = new RegisterMapping();
            mapping.identifier = item.getStr("identifier", "");
            mapping.address = item.getInt("address", -1);
            mapping.functionCode = item.getInt("functionCode", 3);
            mapping.dataType = item.getStr("dataType", "UINT16").toUpperCase(Locale.ROOT);
            mapping.scale = item.getDouble("scale", 1.0);
            mapping.offset = item.getDouble("offset", 0.0);
            if (!mapping.identifier.matches("[A-Za-z][A-Za-z0-9_]{0,63}") || !identifiers.add(mapping.identifier)
                || (mapping.functionCode != 3 && mapping.functionCode != 4)
                || !Arrays.asList("INT16", "UINT16", "INT32", "FLOAT32").contains(mapping.dataType)
                || !Double.isFinite(mapping.scale) || !Double.isFinite(mapping.offset)
                || mapping.address < 0 || mapping.address > 65536 - mapping.width()) throw bad("Invalid Modbus register mapping at index " + index);
            result.add(mapping);
        }
        result.sort(Comparator.comparingInt((RegisterMapping mapping) -> mapping.functionCode).thenComparingInt(mapping -> mapping.address));
        return result;
    }

    static int crc16(byte[] bytes) {
        int crc = 65535;
        for (byte value : bytes) {
            crc ^= value & 255;
            for (int bit = 0; bit < 8; bit++) crc = (crc & 1) == 0 ? crc >>> 1 : (crc >>> 1) ^ 0xa001;
        }
        return crc;
    }

    public static class RegisterMapping {
        public String identifier;
        public int address;
        public int functionCode = 3;
        public String dataType = "UINT16";
        public double scale = 1;
        public double offset;
        int width() { return "INT32".equals(dataType) || "FLOAT32".equals(dataType) ? 2 : 1; }
    }

    private static class Poll {
        final IotGatewayEndpoint endpoint;
        boolean stopped;
        long next;
        Poll(IotGatewayEndpoint endpoint) { this.endpoint = endpoint; }
    }
}
