package com.ruoyi.vlstream.pro.iot.gateway;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static com.ruoyi.vlstream.pro.iot.gateway.IotGatewayIngestionService.bad;

@Component
@RequiredArgsConstructor
public class IotModbusProtocolAdapter extends IotPollingAdapter {
    private static final Set<String> FIELDS = new HashSet<>(Arrays.asList("identifier", "address", "functionCode",
        "dataType", "scale", "offset", "byteOrder", "bit", "writeFunctionCode", "enumMap"));
    private final IotSecurityGuard security;
    private final IotGatewayIngestionService ingestion;
    private final AtomicInteger transactions = new AtomicInteger();

    static boolean supports(String protocol) {
        return "MODBUS_TCP".equals(protocol) || "MODBUS_RTU".equals(protocol);
    }

    @Override
    protected void onPollFailure(IotGatewayEndpoint endpoint) {
        ingestion.markBoundDeviceOffline(endpoint);
    }

    @Override
    List<RegisterMapping> validate(IotGatewayEndpoint endpoint) {
        if (!supports(endpoint.getProtocolType())) throw bad("Not a Modbus endpoint");
        security.validateInfraEndpoint(endpoint.getHost(), endpoint.getPort(), "Modbus Host");
        if (endpoint.getSlaveId() == null || endpoint.getSlaveId() < 0 || endpoint.getSlaveId() > 255) throw bad("Invalid Modbus unit id");
        return mappings(endpoint);
    }

    @Override
    public Map<String, Object> pollOnce(IotGatewayEndpoint endpoint) {
        Map<String, Object> decoded = new LinkedHashMap<>();
        try {
            List<RegisterMapping> mappings = validate(endpoint);
            try (Socket socket = new Socket()) {
                socket.connect(resolve(security, endpoint), 3000);
                socket.setSoTimeout(3000);
                for (int index = 0; index < mappings.size();) {
                    RegisterMapping first = mappings.get(index);
                    int end = first.address + first.width();
                    int next = index + 1;
                    while (next < mappings.size()) {
                        RegisterMapping candidate = mappings.get(next);
                        int candidateEnd = candidate.address + candidate.width();
                        if (candidate.functionCode != first.functionCode || candidate.address > end
                            || candidateEnd - first.address > (first.bits() ? 2000 : 125)) break;
                        end = Math.max(end, candidateEnd);
                        next++;
                    }
                    int quantity = end - first.address;
                    byte[] request = ByteBuffer.allocate(5).put((byte)first.functionCode)
                        .putShort((short)first.address).putShort((short)quantity).array();
                    int count = first.bits() ? (quantity + 7) / 8 : 2 * quantity;
                    byte[] pdu = exchange(socket, endpoint, request, count + 2);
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

    /** A single property per command, even for a multi-register value. No broadcast or retry. */
    void write(IotGatewayEndpoint endpoint, RegisterMapping point, Object value) throws IOException {
        validate(endpoint);
        if (endpoint.getSlaveId() == 0) throw bad("禁止广播写入");
        byte[] request = point.writePdu(value);
        try (Socket socket = new Socket()) {
            socket.connect(resolve(security, endpoint), 3000);
            socket.setSoTimeout(3000);
            byte[] echo = exchange(socket, endpoint, request, 5);
            if (!Arrays.equals(Arrays.copyOf(request, 5), echo)) throw new IOException("Invalid Modbus write acknowledgement");
        }
    }

    private byte[] exchange(Socket socket, IotGatewayEndpoint endpoint, byte[] request, int expected) throws IOException {
        DataInputStream input = new DataInputStream(socket.getInputStream());
        DataOutputStream output = new DataOutputStream(socket.getOutputStream());
        boolean rtu = "MODBUS_RTU".equals(endpoint.getProtocolType());
        int tx = transactions.incrementAndGet() & 65535;
        int unit = endpoint.getSlaveId();
        byte[] frame = ByteBuffer.allocate(1 + request.length).put((byte)unit).put(request).array();
        if (!rtu) {
            output.writeShort(tx);
            output.writeShort(0);
            output.writeShort(frame.length);
        }
        output.write(frame);
        if (rtu) output.writeShort(Short.reverseBytes((short)crc16(frame)));
        output.flush();
        int length = -1;
        if (!rtu) {
            if (input.readUnsignedShort() != tx || input.readUnsignedShort() != 0) throw new IOException("Invalid MBAP transaction/protocol");
            length = input.readUnsignedShort();
            if (length != 3 && length != 1 + expected) throw new IOException("Invalid MBAP length");
        }
        if (input.readUnsignedByte() != unit) throw new IOException("Unexpected Modbus unit");
        int function = input.readUnsignedByte();
        if (function == (request[0] | 128)) throw new IOException("Modbus exception " + input.readUnsignedByte());
        if (function != request[0] || (!rtu && length != 1 + expected)) throw new IOException("Unexpected Modbus response");
        byte[] pdu = new byte[expected];
        pdu[0] = (byte)function;
        input.readFully(pdu, 1, expected - 1);
        if (rtu) {
            byte[] adu = ByteBuffer.allocate(1 + expected).put((byte)unit).put(pdu).array();
            if (crc16(adu) != (Short.reverseBytes(input.readShort()) & 65535)) throw new IOException("Invalid Modbus CRC");
        }
        return pdu;
    }

    public Map<String, Object> parseModbusResponseBytes(List<RegisterMapping> mappings, int baseAddress, byte[] pduBytes) {
        if (pduBytes == null || pduBytes.length < 3 || (pduBytes[1] & 255) != pduBytes.length - 2
            || pduBytes.length > 252 || (pduBytes[0] > 2 && (pduBytes.length & 1) != 0)) {
            throw bad("Invalid Modbus response PDU length");
        }
        Map<String, Object> decoded = new LinkedHashMap<>();
        for (RegisterMapping mapping : mappings) {
            int index = mapping.address - baseAddress;
            int offset = 2 + (mapping.bits() ? index / 8 : 2 * index);
            int width = mapping.bits() ? 1 : mapping.width() * 2;
            if (mapping.functionCode != pduBytes[0] || index < 0 || offset + width > pduBytes.length) {
                throw bad("Modbus PDU does not cover mapping");
            }
            if (mapping.bits()) {
                // FC01/02: least significant bit is the lowest addressed coil/input.
                decoded.put(mapping.identifier, mapping.flag((pduBytes[offset] >>> (index % 8)) & 1));
            } else {
                decoded.put(mapping.identifier, mapping.decode(Arrays.copyOfRange(pduBytes, offset, offset + width)));
            }
        }
        return decoded;
    }

    public static List<RegisterMapping> mappings(IotGatewayEndpoint endpoint) {
        JSONArray json = IotPointMapping.items(endpoint);
        List<RegisterMapping> result = new ArrayList<>();
        Set<String> identifiers = new HashSet<>();
        for (int index = 0; index < json.size(); index++) {
            JSONObject item = IotPointMapping.item(json, index, FIELDS);
            RegisterMapping mapping = new RegisterMapping();
            mapping.functionCode = IotPointMapping.integer(item, "functionCode", 3);
            mapping.read(item, identifiers, mapping.bits() ? "BOOL" : "UINT16");
            mapping.address = IotPointMapping.integer(item, "address", -1);
            mapping.byteOrder = item.getStr("byteOrder", "ABCD").toUpperCase(Locale.ROOT);
            mapping.bit = IotPointMapping.integer(item, "bit", -1);
            mapping.writeFunctionCode = IotPointMapping.integer(item, "writeFunctionCode", 0);
            if (mapping.functionCode < 1 || mapping.functionCode > 4
                || !Arrays.asList("INT16", "UINT16", "INT32", "UINT32", "FLOAT32", "BOOL").contains(mapping.dataType)
                || !Arrays.asList("ABCD", "BADC", "CDAB", "DCBA").contains(mapping.byteOrder)
                || (mapping.bits() && !"BOOL".equals(mapping.dataType))
                || (item.containsKey("bit") && (mapping.bits() || mapping.bit < 0 || mapping.bit >= 16 * mapping.width()
                    || "FLOAT32".equals(mapping.dataType)))
                || mapping.address < 0 || mapping.address > 65536 - mapping.width()
                || (mapping.writeFunctionCode != 0 && !mapping.canWrite())) {
                throw bad("Invalid Modbus register mapping at index " + index);
            }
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

    public static class RegisterMapping extends IotPointMapping {
        public int address;
        public int functionCode = 3;
        public String byteOrder = "ABCD";
        public int bit = -1;
        public int writeFunctionCode;

        public RegisterMapping() { dataType = "UINT16"; }

        int width() { return dataType.endsWith("32") ? 2 : 1; }
        boolean bits() { return functionCode == 1 || functionCode == 2; }

        Object flag(int value) {
            return enumMap == null || enumMap.isEmpty() ? value != 0 : translate(value);
        }

        Object decode(byte[] bytes) {
            ByteBuffer data = ByteBuffer.wrap(reorder(bytes));
            Number value;
            switch (dataType) {
                case "INT16": value = data.getShort(); break;
                case "BOOL": case "UINT16": value = data.getShort() & 65535; break;
                case "INT32": value = data.getInt(); break;
                case "UINT32": value = Integer.toUnsignedLong(data.getInt()); break;
                case "FLOAT32": value = data.getFloat(); break;
                default: throw bad("Unsupported Modbus data type");
            }
            if (bit >= 0) return flag((value.intValue() >>> bit) & 1);
            if ("BOOL".equals(dataType)) return flag(value.intValue());
            if (enumMap != null && !enumMap.isEmpty()) return translate(value);
            return scaled(value).doubleValue();
        }

        private byte[] reorder(byte[] bytes) {
            // All four permutations are self-inverse, so writes and reads use identical byte order.
            int swap = 0;
            if ("BADC".equals(byteOrder) || "DCBA".equals(byteOrder)) swap |= 1;
            if (bytes.length == 4 && ("CDAB".equals(byteOrder) || "DCBA".equals(byteOrder))) swap |= 2;
            byte[] result = new byte[bytes.length];
            for (int i = 0; i < bytes.length; i++) result[i] = bytes[i ^ swap];
            return result;
        }

        boolean canWrite() {
            if (bit != -1 || enumMap != null || scale == 0) return false;
            if (functionCode == 1) return scale == 1 && offset == 0 && (writeFunctionCode == 5 || writeFunctionCode == 15);
            return functionCode == 3 && !"BOOL".equals(dataType)
                && ((writeFunctionCode == 6 && width() == 1) || writeFunctionCode == 16);
        }

        byte[] writePdu(Object value) {
            if (!canWrite()) throw bad("该点位未启用安全写入");
            ByteBuffer pdu = ByteBuffer.allocate(10).put((byte)writeFunctionCode).putShort((short)address);
            if (bits()) {
                if (!(value instanceof Boolean)) throw bad("线圈写入仅接受布尔值");
                boolean on = (Boolean)value;
                if (writeFunctionCode == 5) pdu.putShort((short)(on ? 0xff00 : 0));
                else pdu.putShort((short)1).put((byte)1).put((byte)(on ? 1 : 0));
            } else {
                if (!(value instanceof Number)) throw bad("寄存器写入仅接受数字");
                byte[] encoded = encode((Number)value);
                if (writeFunctionCode == 16) pdu.putShort((short)width()).put((byte)encoded.length);
                pdu.put(encoded);
            }
            return Arrays.copyOf(pdu.array(), pdu.position());
        }

        private byte[] encode(Number value) {
            try {
                BigDecimal target = new BigDecimal(value.toString()).subtract(BigDecimal.valueOf(offset));
                BigDecimal divisor = BigDecimal.valueOf(scale);
                if ("FLOAT32".equals(dataType)) {
                    float raw = target.divide(divisor, MathContext.DECIMAL64).floatValue();
                    if (!Float.isFinite(raw) || (raw == 0 && target.signum() != 0)) throw bad("写入超出浮点范围");
                    return reorder(ByteBuffer.allocate(4).putFloat(raw).array());
                }
                long raw = target.divide(divisor).longValueExact();
                int bits = 16 * width();
                boolean signed = dataType.startsWith("INT");
                long limit = 1L << (signed ? bits - 1 : bits);
                if (raw < (signed ? -limit : 0) || raw >= limit) throw bad("写入超出寄存器范围");
                return reorder(width() == 1 ? ByteBuffer.allocate(2).putShort((short)raw).array()
                    : ByteBuffer.allocate(4).putInt((int)raw).array());
            } catch (ArithmeticException | NumberFormatException ex) {
                throw bad("值无法按点位倍率精确编码");
            }
        }
    }
}
