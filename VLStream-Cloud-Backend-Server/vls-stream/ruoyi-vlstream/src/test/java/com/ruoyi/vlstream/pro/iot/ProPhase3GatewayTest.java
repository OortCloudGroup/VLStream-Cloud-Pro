package com.ruoyi.vlstream.pro.iot;

import com.ruoyi.common.helper.TenantContextHolder;

import com.ruoyi.vlstream.pro.iot.codec.IotSandboxCodecRunner;
import com.ruoyi.vlstream.pro.iot.entity.*;
import com.ruoyi.vlstream.pro.iot.gateway.*;
import com.ruoyi.vlstream.pro.iot.mapper.IotGatewayEndpointMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import com.ruoyi.vlstream.pro.iot.service.*;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class ProPhase3GatewayTest {
    private final IotDeviceService devices = mock(IotDeviceService.class);
    private final IotProductService products = mock(IotProductService.class);
    private final IotShadowService shadows = mock(IotShadowService.class);
    private final IotTelemetryStore store = mock(IotTelemetryStore.class);
    private final IotRuleEngineService rules = mock(IotRuleEngineService.class);
    private final IotProtocolCodecMapper codecs = mock(IotProtocolCodecMapper.class);
    private final IotSandboxCodecRunner runner = new IotSandboxCodecRunner(new IotSecurityGuard());
    private final IotGatewayEndpointMapper endpoints = mock(IotGatewayEndpointMapper.class);
    private final IotGatewayIngestionService ingestion = new IotGatewayIngestionService(devices, products,
        new IotTslValidator(), shadows, store, rules, codecs, runner, endpoints);
    private final IotGatewayEndpoint endpoint = new IotGatewayEndpoint();
    private static final String DEVICE = "sensor-1";
    private static final String TENANT = "tenant-1";
    private static final String PRODUCT = "product-1";
    private static final String MAPPINGS = json("[{'identifier':'temperature','address':0,'dataType':'INT16','scale':0.1},"
        + "{'identifier':'humidity','address':1,'scale':0.1}]");

    private static String json(String fixture) { return fixture.replace((char)39, (char)34); }

    @BeforeEach
    void setup() {
        endpoint.setId("gateway");
        endpoint.setTenantId(TENANT);
        endpoint.setProductId(PRODUCT);
        endpoint.setDeviceId(DEVICE);
        endpoint.setPort(0);
        endpoint.setHost("127.0.0.1");
        endpoint.setSlaveId(1);
        endpoint.setRegisterMappingJson(MAPPINGS);
        IotDevice device = new IotDevice();
        device.setProductId(PRODUCT);
        when(devices.requireOwnedDevice(DEVICE, TENANT)).thenAnswer(call -> {
            assertEquals(TENANT, TenantContextHolder.getTenantId());
            return device;
        });
        when(products.resolveEffectiveTslJson(PRODUCT, TENANT)).thenReturn(json("{'properties':["
            + "{'identifier':'temperature','dataType':'DOUBLE'},{'identifier':'humidity','dataType':'DOUBLE'}]}"));
    }

    @AfterEach
    void cleanup() { TenantContextHolder.clear(); }

    private void verifyTelemetry(Map<String, Object> expected) {
        verify(endpoints, timeout(4000)).received(TENANT, "gateway");
        verify(store).writeTelemetry(eq(TENANT), eq(DEVICE), eq(PRODUCT), eq(expected), any(Instant.class));
        verify(shadows).updateReported(TENANT, DEVICE, expected);
        verify(devices).updateOnlineStatus(eq(TENANT), eq(DEVICE), eq("ONLINE"), any(Date.class));
        verify(rules).evaluateTelemetry(TENANT, PRODUCT, DEVICE, expected, 0);
    }

    @Test
    void tcpEnvelopeUsesDelimiterAndFiltersProperties() throws Exception {
        endpoint.setProtocolType("TCP_JSON");
        endpoint.setFrameDelimiter("0D0A");
        endpoint.setDeviceId(null);
        IotTcpTagGatewayServer tcp = new IotTcpTagGatewayServer(ingestion);
        try (Socket socket = new Socket("127.0.0.1", tcp.start(endpoint))) {
            String envelope = json("{'deviceId':'sensor-1','payload':{'temperature':'26.5','ignored':9}}");
            socket.getOutputStream().write((envelope + (char)13 + (char)10).getBytes(StandardCharsets.US_ASCII));
            verifyTelemetry(Collections.singletonMap("temperature", 26.5));
        } finally { tcp.shutdown(); }
    }

    @Test
    void tcpBinaryGapDeliversExactBytesBeforeClientCloses() throws Exception {
        endpoint.setProtocolType("TCP");
        byte[] frame = {1, 3, 0, 0, 0, 2, (byte)0xc4, 0x0b};
        IotProtocolCodec codec = new IotProtocolCodec();
        codec.setCodecType("TAG_RULE");
        codec.setScriptContent("[HE:01030000][DE[2]][CRC16]");
        when(codecs.selectOne(any())).thenReturn(codec);
        when(products.resolveEffectiveTslJson(PRODUCT, TENANT)).thenReturn(json("{'properties':[{'identifier':'field0','dataType':'INT'}]}"));
        IotTcpTagGatewayServer tcp = new IotTcpTagGatewayServer(ingestion);
        try (Socket socket = new Socket("127.0.0.1", tcp.start(endpoint))) {
            socket.getOutputStream().write(frame);
            verifyTelemetry(Collections.singletonMap("field0", 2));
        } finally { tcp.shutdown(); }
    }

    @Test
    void tcpBinaryTagRuleAppliesCodecMappingJsonAndScale() throws Exception {
        endpoint.setProtocolType("TCP");
        byte[] body = {0x55, 0x00, 0x01, 0x1c, 0x02, (byte)0x8a};
        int crc = 0xFFFF;
        for (byte b : body) {
            crc ^= (b & 0xFF);
            for (int bit = 0; bit < 8; bit++) {
                crc = (crc & 1) != 0 ? (crc >> 1) ^ 0xA001 : (crc >> 1);
            }
        }
        byte[] frame = Arrays.copyOf(body, body.length + 2);
        frame[body.length] = (byte)(crc & 0xFF);
        frame[body.length + 1] = (byte)((crc >> 8) & 0xFF);
        IotProtocolCodec codec = new IotProtocolCodec();
        codec.setCodecType("TAG_RULE");
        codec.setScriptContent("[HE:55 00] [DE[2]|AB] [DE[2]|AB] [CRC16]");
        codec.setMappingJson(json("{'field0':{'identifier':'temperature','scale':0.1},'field1':{'identifier':'humidity','scale':0.1}}"));
        when(codecs.selectOne(any())).thenReturn(codec);
        IotTcpTagGatewayServer tcp = new IotTcpTagGatewayServer(ingestion);
        try (Socket socket = new Socket("127.0.0.1", tcp.start(endpoint))) {
            socket.getOutputStream().write(frame);
            Map<String, Object> expected = new LinkedHashMap<>();
            expected.put("temperature", 28.4);
            expected.put("humidity", 65.0);
            verifyTelemetry(expected);
        } finally { tcp.shutdown(); }
    }

    @Test
    void modbusReadsContiguousHoldingRegistersInOneTransaction() throws Exception {
        endpoint.setProtocolType("MODBUS_TCP");
        IotSecurityGuard guard = new IotSecurityGuard();
        ReflectionTestUtils.setField(guard, "configuredWhitelist", "127.0.0.1");
        IotModbusProtocolAdapter modbus = new IotModbusProtocolAdapter(guard, ingestion);
        ExecutorService slave = Executors.newSingleThreadExecutor();
        try (ServerSocket listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            listener.setSoTimeout(3000);
            endpoint.setPort(listener.getLocalPort());
            Future<Void> exchange = slave.submit(() -> {
                try (Socket socket = listener.accept()) {
                    socket.setSoTimeout(3000);
                    DataInputStream input = new DataInputStream(socket.getInputStream());
                    int tx = input.readUnsignedShort();
                    byte[] body = new byte[10];
                    input.readFully(body);
                    assertArrayEquals(new byte[]{0,0,0,6,1,3,0,0,0,2}, body);
                    DataOutputStream output = new DataOutputStream(socket.getOutputStream());
                    output.writeShort(tx);
                    output.write(new byte[]{0,0,0,7,1,3,4,1,9,2,0x58});
                }
                return null;
            });
            TenantContextHolder.setTenantId("outer");
            Map<String, Object> actual = modbus.pollOnce(endpoint);
            exchange.get(4, TimeUnit.SECONDS);
            Map<String, Object> expected = new LinkedHashMap<>();
            expected.put("temperature", 26.5);
            expected.put("humidity", 60.0);
            assertEquals(expected, actual);
            assertEquals("outer", TenantContextHolder.getTenantId());
            verifyTelemetry(expected);
        } finally { slave.shutdownNow(); }
    }

    @Test
    void coapConfirmablePostEchoesTokenAndDoesNotReingestRetransmission() throws Exception {
        endpoint.setProtocolType("COAP");
        endpoint.setDeviceId(null);
        IotCoapGatewayAdapter coap = new IotCoapGatewayAdapter(ingestion);
        try (DatagramSocket client = new DatagramSocket()) {
            client.setSoTimeout(3000);
            int port = coap.start(endpoint);
            ByteArrayOutputStream request = new ByteArrayOutputStream();
            request.write(new byte[]{0x42,2,0x12,0x34,0x56,0x78,(byte)0xb3});
            request.write("iot".getBytes(StandardCharsets.US_ASCII));
            request.write(8);
            request.write(DEVICE.getBytes(StandardCharsets.US_ASCII));
            request.write(9);
            request.write("telemetry".getBytes(StandardCharsets.US_ASCII));
            request.write(255);
            request.write(json("{'humidity':60}").getBytes(StandardCharsets.UTF_8));
            byte[] bytes = request.toByteArray();
            for (int attempt = 0; attempt < 2; attempt++) {
                client.send(new DatagramPacket(bytes, bytes.length, InetAddress.getByName("127.0.0.1"), port));
                DatagramPacket reply = new DatagramPacket(new byte[64], 64);
                client.receive(reply);
                assertArrayEquals(new byte[]{0x62,0x44,0x12,0x34,0x56,0x78}, Arrays.copyOf(reply.getData(), reply.getLength()));
            }
            verifyTelemetry(Collections.singletonMap("humidity", 60.0));
        } finally { coap.shutdown(); }
    }

    @Test
    void wrongProductRecordsFailureAndRestoresTenantWithoutWriting() {
        TenantContextHolder.setTenantId("caller");
        IotDevice other = new IotDevice();
        other.setProductId("another-product");
        doReturn(other).when(devices).requireOwnedDevice(DEVICE, TENANT);
        assertThrows(RuntimeException.class, () -> ingestion.ingest(endpoint, DEVICE, null, Collections.singletonMap("humidity", 60)));
        assertEquals("caller", TenantContextHolder.getTenantId());
        verify(endpoints).error(eq(TENANT), eq("gateway"), anyString());
        verifyNoInteractions(store, shadows, rules);
    }
}
