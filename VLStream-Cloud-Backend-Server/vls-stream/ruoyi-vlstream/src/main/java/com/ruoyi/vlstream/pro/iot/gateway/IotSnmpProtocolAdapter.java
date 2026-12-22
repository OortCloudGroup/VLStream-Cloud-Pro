package com.ruoyi.vlstream.pro.iot.gateway;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.service.IotRouteSecretCipher;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.snmp4j.PDU;
import org.snmp4j.asn1.BER;
import org.snmp4j.asn1.BERInputStream;
import org.snmp4j.smi.Counter64;
import org.snmp4j.smi.Integer32;
import org.snmp4j.smi.Null;
import org.snmp4j.smi.OID;
import org.snmp4j.smi.OctetString;
import org.snmp4j.smi.UnsignedInteger32;
import org.snmp4j.smi.Variable;
import org.snmp4j.smi.VariableBinding;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static com.ruoyi.vlstream.pro.iot.gateway.IotGatewayIngestionService.bad;
import static com.ruoyi.vlstream.pro.iot.service.IotRouteSecretCipher.ENC_PREFIX;
import static com.ruoyi.vlstream.pro.iot.service.IotRouteSecretCipher.MASK_PLACEHOLDER;

/** Read-only SNMP v1/v2c GetRequest. Only decoded bindings enter the telemetry pipeline. */
@Component
@RequiredArgsConstructor
public class IotSnmpProtocolAdapter extends IotPollingAdapter {
    private static final Set<String> FIELDS = new HashSet<>(Arrays.asList(
        "identifier", "oid", "dataType", "scale", "offset", "enumMap"));
    private static final int BATCH = 12;
    private final SecureRandom ids = new SecureRandom();
    private final IotSecurityGuard security;
    private final IotGatewayIngestionService ingestion;
    private final IotRouteSecretCipher cipher;

    void prepare(IotGatewayEndpoint endpoint, IotGatewayEndpoint previous) {
        endpoint.setSnmpVersion(StringUtils.defaultIfBlank(endpoint.getSnmpVersion(), "v2c"));
        String value = endpoint.getSnmpCommunity();
        if (StringUtils.isBlank(value) || MASK_PLACEHOLDER.equals(value)) {
            if (previous == null || !"SNMP".equals(previous.getProtocolType())
                || !Objects.equals(previous.getHost(), endpoint.getHost())
                || !Objects.equals(previous.getPort(), endpoint.getPort())) {
                throw bad("新增或更换 SNMP 目标时请填写 Community");
            }
            endpoint.setSnmpCommunity(previous.getSnmpCommunity());
        } else {
            if (value.startsWith(ENC_PREFIX) || value.getBytes(StandardCharsets.UTF_8).length > 255) {
                throw bad("SNMP Community 格式无效");
            }
            endpoint.setSnmpCommunity(cipher.encryptSecret(value));
        }
        validate(endpoint);
    }

    @Override
    protected void onPollFailure(IotGatewayEndpoint endpoint) {
        ingestion.markBoundDeviceOffline(endpoint);
    }

    @Override
    List<OidMapping> validate(IotGatewayEndpoint endpoint) {
        if (!"SNMP".equals(endpoint.getProtocolType()) || !Arrays.asList("v1", "v2c").contains(endpoint.getSnmpVersion())) {
            throw bad("仅支持 SNMP v1 或 v2c");
        }
        if (!StringUtils.startsWith(endpoint.getSnmpCommunity(), ENC_PREFIX)) throw bad("请填写 SNMP Community");
        security.validateInfraEndpoint(endpoint.getHost(), endpoint.getPort(), "SNMP Host");
        return mappings(endpoint);
    }

    @Override
    public Map<String, Object> pollOnce(IotGatewayEndpoint endpoint) {
        Map<String, Object> decoded = new LinkedHashMap<>();
        try {
            List<OidMapping> points = validate(endpoint);
            int version = "v1".equals(endpoint.getSnmpVersion()) ? 0 : 1;
            OctetString community = community(endpoint);
            // A connected UDP socket only accepts datagrams from this vetted IP and port.
            try (DatagramSocket socket = new DatagramSocket()) {
                socket.connect(resolve(security, endpoint));
                socket.setSoTimeout(3000);
                for (int start = 0; start < points.size(); start += BATCH) {
                    List<OidMapping> batch = points.subList(start, Math.min(start + BATCH, points.size()));
                    PDU request = new PDU();
                    request.setType(PDU.GET);
                    request.setRequestID(new Integer32(ids.nextInt(Integer.MAX_VALUE)));
                    for (OidMapping point : batch) request.add(new VariableBinding(new OID(point.oid)));
                    PDU reply = exchange(socket, version, community, request);
                    for (int i = 0; i < batch.size(); i++) {
                        OidMapping point = batch.get(i);
                        VariableBinding binding = reply.get(i);
                        if (!request.get(i).getOid().equals(binding.getOid()) || binding.isException()
                            || binding.getVariable() instanceof Null) throw bad("SNMP OID 无效或不可用 " + point.oid);
                        decoded.put(point.identifier, point.decode(value(binding.getVariable())));
                    }
                }
            }
        } catch (IOException | RuntimeException ex) {
            // BER and cryptography errors must never log packet bytes, secrets or ciphertext.
            RuntimeException failure = ex instanceof ServiceException
                ? (RuntimeException) ex : bad(ex instanceof SocketTimeoutException ? "SNMP 请求超时" : "SNMP 通信或报文解析失败");
            ingestion.recordError(endpoint, failure);
            throw failure;
        }
        return ingestion.ingest(endpoint, null, null, decoded);
    }

    private OctetString community(IotGatewayEndpoint endpoint) {
        try {
            String raw = cipher.decryptSecret(endpoint.getSnmpCommunity());
            if (StringUtils.isNotBlank(raw)) return new OctetString(raw.getBytes(StandardCharsets.UTF_8));
        } catch (RuntimeException ignored) {
            // The encryption provider's original diagnostic may include configuration data.
        }
        throw bad("无法读取 SNMP 凭据，请重新配置");
    }

    // SNMP4J handles the BER payload. Keep v1/v2c version and community checks explicit.
    private PDU exchange(DatagramSocket socket, int version, OctetString community, PDU request) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Integer32 ver = new Integer32(version);
        BER.encodeHeader(output, BER.SEQUENCE, ver.getBERLength() + community.getBERLength() + request.getBERLength());
        ver.encodeBER(output);
        community.encodeBER(output);
        request.encodeBER(output);
        socket.send(new DatagramPacket(output.toByteArray(), output.size()));
        DatagramPacket packet = new DatagramPacket(new byte[65507], 65507);
        socket.receive(packet);
        BERInputStream input = new BERInputStream(ByteBuffer.wrap(packet.getData(), 0, packet.getLength()));
        BER.MutableByte tag = new BER.MutableByte();
        int length = BER.decodeHeader(input, tag);
        if (tag.getValue() != BER.SEQUENCE || length != input.available()) throw bad("SNMP 报文长度错误");
        Integer32 responseVersion = new Integer32();
        responseVersion.decodeBER(input);
        OctetString responseCommunity = new OctetString();
        responseCommunity.decodeBER(input);
        if (!ver.equals(responseVersion) || !community.equals(responseCommunity)) throw bad("SNMP 响应验证失败");
        PDU reply = new PDU();
        reply.decodeBER(input);
        if (input.available() != 0 || reply.getType() != PDU.RESPONSE || !request.getRequestID().equals(reply.getRequestID())) {
            throw bad("SNMP 请求与响应不匹配");
        }
        if (reply.getErrorStatus() != PDU.noError) {
            throw bad("SNMP 设备返回错误 " + reply.getErrorStatus() + "，点位序号 " + reply.getErrorIndex());
        }
        if (reply.getErrorIndex() != 0 || reply.size() != request.size()) throw bad("SNMP 返回点数不匹配");
        return reply;
    }

    private static Object value(Variable var) {
        if (var instanceof OctetString) return new String(((OctetString) var).getValue(), StandardCharsets.UTF_8);
        if (var instanceof Integer32 || var instanceof UnsignedInteger32) return var.toLong();
        if (var instanceof Counter64) return Long.toUnsignedString(var.toLong());
        return var.toString();
    }

    Map<String, Object> simulate(IotGatewayEndpoint endpoint, String text) {
        if (!"SNMP".equals(endpoint.getProtocolType()) || !JSONUtil.isTypeJSONObject(text)) {
            throw bad("请提供 SNMP OID 与原始值组成的 JSON 对象");
        }
        JSONObject payload;
        try {
            payload = JSONUtil.parseObj(text);
        } catch (RuntimeException malformed) {
            throw bad("无效的 SNMP 模拟 JSON 报文");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (OidMapping point : mappings(endpoint)) {
            Object value = payload.get(point.oid);
            if (value == null) value = payload.get("." + point.oid);
            if (!JSONUtil.isNull(value)) result.put(point.identifier, point.decode(value));
        }
        if (result.isEmpty()) throw bad("未匹配任何 SNMP OID");
        return result;
    }

    public static List<OidMapping> mappings(IotGatewayEndpoint endpoint) {
        JSONArray items = IotPointMapping.items(endpoint);
        List<OidMapping> result = new ArrayList<>();
        Set<String> identifiers = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            JSONObject item = IotPointMapping.item(items, i, FIELDS);
            OidMapping point = new OidMapping();
            point.read(item, identifiers, "DOUBLE");
            point.oid = StringUtils.removeStart(item.getStr("oid", ""), ".");
            if (!point.oid.matches("[0-2](?:\\.[0-9]{1,10}){1,127}")
                || !new OID(point.oid).isValid() || !new OID(point.oid).toDottedString().equals(point.oid)
                || !Arrays.asList("INT", "DOUBLE", "FLOAT", "NUMERIC", "BOOL", "STRING", "ENUM").contains(point.dataType)) {
                throw bad("SNMP OID 或类型无效 #" + (i + 1));
            }
            result.add(point);
        }
        return result;
    }

    public static class OidMapping extends IotPointMapping {
        public String oid;

        Object decode(Object raw) {
            Object value = translate(raw);
            switch (dataType) {
                case "ENUM": case "STRING": return value.toString();
                case "BOOL":
                    if ("true".equalsIgnoreCase(value.toString()) || "1".equals(value.toString())) return true;
                    if ("false".equalsIgnoreCase(value.toString()) || "0".equals(value.toString())) return false;
                    throw bad("无效 SNMP 布尔值 " + identifier);
                case "INT":
                    try {
                        return scaled(value).intValueExact();
                    } catch (ArithmeticException ex) {
                        throw bad("SNMP 值不是有效 INT " + identifier);
                    }
                default: return scaled(value).doubleValue();
            }
        }
    }
}
