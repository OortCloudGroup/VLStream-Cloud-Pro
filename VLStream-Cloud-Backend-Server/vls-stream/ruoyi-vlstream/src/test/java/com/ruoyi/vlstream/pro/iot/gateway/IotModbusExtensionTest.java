package com.ruoyi.vlstream.pro.iot.gateway;

import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceCommandLogMapper;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class IotModbusExtensionTest {
    private final IotGatewayEndpoint endpoint = new IotGatewayEndpoint();
    private final IotGatewayIngestionService ingestion = mock(IotGatewayIngestionService.class);
    private final IotSecurityGuard security = new IotSecurityGuard();
    private final IotModbusProtocolAdapter modbus = new IotModbusProtocolAdapter(security, ingestion);
    private final IotProductService products = mock(IotProductService.class);
    private final IotDeviceCommandLogMapper logs = mock(IotDeviceCommandLogMapper.class);
    private final IotShadowService shadows = mock(IotShadowService.class);
    private final IotModbusCommandService commands = new IotModbusCommandService(modbus, products, new IotTslValidator(), logs, shadows);
    private final ExecutorService slave = Executors.newSingleThreadExecutor();
    private final IotModbusCommandService.WriteRequest request = new IotModbusCommandService.WriteRequest();

    @BeforeEach
    void setup() {
        TenantContextHolder.setTenantId("tenant");
        endpoint.setTenantId("tenant");
        endpoint.setId("gateway");
        endpoint.setProductId("model");
        endpoint.setDeviceId("device");
        endpoint.setProtocolType("MODBUS_TCP");
        endpoint.setRevision(3);
        endpoint.setHost("127.0.0.1");
        endpoint.setPort(502);
        endpoint.setSlaveId(1);
        endpoint.setStatus("RUNNING");
        endpoint.setRegisterMappingJson("[{identifier:'relay',address:8,functionCode:1,writeFunctionCode:5}]");
        request.setConfirmed(true);
        request.setRevision(3);
        request.setMessageId("operator-id");
        request.setIdentifier("relay");
        request.setValue(true);
        IotProduct model = new IotProduct();
        model.setStatus("PUBLISHED");
        when(products.requireOwnedProduct("model", "tenant")).thenReturn(model);
        when(products.resolveEffectiveTslJson("model", "tenant")).thenReturn("{properties:["
            + "{identifier:'relay',accessMode:'rw',dataType:'BOOL'}]}");
        when(logs.insert(any())).thenReturn(1);
        when(ingestion.ingest(eq(endpoint), isNull(), isNull(), anyMap())).thenAnswer(call -> call.getArgument(3));
    }

    @AfterEach
    void shutdown() {
        TenantContextHolder.clear();
        slave.shutdownNow();
    }

    private ServerSocket listener() throws Exception {
        ReflectionTestUtils.setField(security, "configuredWhitelist", "127.0.0.1");
        ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        server.setSoTimeout(3000);
        endpoint.setPort(server.getLocalPort());
        return server;
    }

    private void reply(Socket socket, byte[] expectedRequest, byte[] response) throws Exception {
        socket.setSoTimeout(3000);
        DataInputStream in = new DataInputStream(socket.getInputStream());
        int tx = in.readUnsignedShort();
        assertEquals(0, in.readUnsignedShort());
        assertEquals(expectedRequest.length + 1, in.readUnsignedShort());
        assertEquals(1, in.readUnsignedByte());
        byte[] request = new byte[expectedRequest.length];
        in.readFully(request);
        assertArrayEquals(expectedRequest, request);
        DataOutputStream out = new DataOutputStream(socket.getOutputStream());
        out.writeShort(tx);
        out.writeShort(0);
        out.writeShort(response.length + 1);
        out.writeByte(1);
        out.write(response);
    }

    @Test
    void manualIoWaitsForScheduledReadAndRejectsStaleRunningRows() throws Exception {
        CountDownLatch reading = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        IotModbusProtocolAdapter adapter = new IotModbusProtocolAdapter(security, ingestion) {
            @Override
            public Map<String, Object> pollOnce(IotGatewayEndpoint gateway) {
                reading.countDown();
                try {
                    finish.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                return Collections.emptyMap();
            }
        };
        endpoint.setHost("192.168.1.2");
        endpoint.setPollIntervalSeconds(30);
        try {
            assertThrows(ServiceException.class, () -> adapter.withRunningGateway(endpoint, () -> true));
            adapter.start(endpoint);
            assertTrue(reading.await(2, TimeUnit.SECONDS));
            Future<Boolean> result = slave.submit(() -> adapter.withRunningGateway(endpoint, () -> finish.getCount() == 0));
            assertThrows(java.util.concurrent.TimeoutException.class, () -> result.get(100, TimeUnit.MILLISECONDS));
            finish.countDown();
            assertTrue(result.get(2, TimeUnit.SECONDS));
            adapter.stop(endpoint.getId());
            assertThrows(ServiceException.class, () -> adapter.withRunningGateway(endpoint, () -> true));
        } finally {
            finish.countDown();
            adapter.shutdown();
        }
    }

    @Test
    void pollsCoilsAndDiscreteInputsPackedLsbFirstAcrossByteBoundary() throws Exception {
        StringBuilder points = new StringBuilder("[{identifier:'input',address:9,functionCode:2}");
        for (int n = 0; n < 9; n++) points.append(",{identifier:'coil").append(n).append("',functionCode:1,address:").append(n).append("}");
        endpoint.setRegisterMappingJson(points.append("]").toString());
        try (ServerSocket server = listener()) {
            Future<Void> exchange = slave.submit(() -> {
                try (Socket socket = server.accept()) {
                    reply(socket, new byte[]{1,0,0,0,9}, new byte[]{1,2,(byte)0x81,1});
                    reply(socket, new byte[]{2,0,9,0,1}, new byte[]{2,1,1});
                }
                return null;
            });
            Map<String, Object> accepted = modbus.pollOnce(endpoint);
            exchange.get(4, TimeUnit.SECONDS);
            assertEquals(10, accepted.size());
            assertEquals(true, accepted.get("input"));
            assertEquals(true, accepted.get("coil0"));
            assertEquals(false, accepted.get("coil1"));
            assertEquals(true, accepted.get("coil7"));
            assertEquals(true, accepted.get("coil8"));
        }
    }

    @Test
    void readsUnsignedWordsAllByteOrdersAndAlarmBits() {
        byte[][] values = {{(byte)0xff,2,3,4},{2,(byte)0xff,4,3},{3,4,(byte)0xff,2},{4,3,2,(byte)0xff}};
        int index = 0;
        for (String order : Arrays.asList("ABCD", "BADC", "CDAB", "DCBA")) {
            endpoint.setRegisterMappingJson("[{identifier:'n',address:1,dataType:'UINT32',byteOrder:'" + order
                + "'},{identifier:'alarm',address:1,dataType:'UINT32',bit:31,byteOrder:'" + order + "'}]");
            byte[] data = values[index++];
            Map<String, Object> map = modbus.parseModbusResponseBytes(IotModbusProtocolAdapter.mappings(endpoint), 1,
                new byte[]{3,4,data[0],data[1],data[2],data[3]});
            assertEquals((double)0xff020304L, map.get("n"));
            assertEquals(true, map.get("alarm"));
        }
        endpoint.setRegisterMappingJson("[{identifier:'alarm',address:2,bit:7,functionCode:4},"
            + "{identifier:'mode',address:2,enumMap:{'128':'on'},functionCode:4}]");
        Map<String, Object> map = modbus.parseModbusResponseBytes(IotModbusProtocolAdapter.mappings(endpoint), 2,
            new byte[]{4,2,0,(byte)128});
        assertEquals(true, map.get("alarm"));
        assertEquals("on", map.get("mode"));
    }

    @Test
    void rejectsMalformedMappingsAndFrames() {
        for (String invalid : Arrays.asList("bit:16", "functionCode:5", "functionCode:2,writeFunctionCode:5",
            "functionCode:4,writeFunctionCode:6", "byteOrder:'ACBD'", "dataType:'FLOAT32',writeFunctionCode:6",
            "bit:2,writeFunctionCode:6", "scale:0,writeFunctionCode:16", "scale:'NaN'", "functionCode:3.5")) {
            endpoint.setRegisterMappingJson("[{identifier:'n',address:1," + invalid + "}]");
            assertThrows(ServiceException.class, () -> IotModbusProtocolAdapter.mappings(endpoint), invalid);
        }
        endpoint.setRegisterMappingJson("[{identifier:'n',address:1}]");
        assertThrows(ServiceException.class, () -> modbus.parseModbusResponseBytes(IotModbusProtocolAdapter.mappings(endpoint),
            1, new byte[]{3,1,0}));
        assertThrows(ServiceException.class, () -> modbus.parseModbusResponseBytes(IotModbusProtocolAdapter.mappings(endpoint),
            1, new byte[]{4,2,0,1}));
    }

    @Test
    void writesAllFourFunctionsWithScalingAndStrictEcho() throws Exception {
        for (int code : new int[]{5,6,15,16}) {
            boolean coil = code == 5 || code == 15;
            String read = coil ? "functionCode:1" : "functionCode:3,scale:0.1,offset:1,dataType:'"
                + (code == 6 ? "UINT16" : "UINT32") + "',byteOrder:'CDAB'";
            endpoint.setRegisterMappingJson("[{identifier:'v',address:8," + read + ",writeFunctionCode:" + code + "}]");
            byte[] expected = code == 5 ? new byte[]{5,0,8,(byte)255,0}
                : code == 15 ? new byte[]{15,0,8,0,1,1,1}
                : code == 6 ? new byte[]{6,0,8,1,2}
                : new byte[]{16,0,8,0,2,4,1,2,0,0};
            try (ServerSocket server = listener()) {
                Future<Void> exchange = slave.submit(() -> {
                    try (Socket socket = server.accept()) {
                        reply(socket, expected, Arrays.copyOf(expected, 5));
                    }
                    return null;
                });
                modbus.write(endpoint, IotModbusProtocolAdapter.mappings(endpoint).get(0), coil ? Boolean.TRUE : 26.8);
                exchange.get(4, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    void recordsAcknowledgementUpdatesDesiredOnlyAndDeduplicates() throws Exception {
        try (ServerSocket server = listener()) {
            Future<Void> exchange = slave.submit(() -> {
                byte[] pdu = {5,0,8,(byte)255,0};
                try (Socket socket = server.accept()) {
                    reply(socket, pdu, pdu);
                }
                return null;
            });
            IotDeviceCommandLog ack = commands.write(endpoint, request);
            exchange.get(4, TimeUnit.SECONDS);
            assertEquals("ACKED", ack.getStatus());
            when(logs.selectOne(any())).thenReturn(ack);
            assertSame(ack, commands.write(endpoint, request));
            IotCommandService mqtt = new IotCommandService(logs, null, products, new IotTslValidator(), shadows);
            assertFalse(mqtt.acknowledgeCommand("tenant", "device", request.getMessageId(), false, null, "mqtt"));
            assertEquals("ACKED", ack.getStatus());
            verify(logs, times(1)).insert(ack);
            verify(shadows).updateDesired("tenant", "device", Collections.singletonMap("relay", true));
            verify(shadows, never()).updateReported(anyString(), anyString(), anyMap());
        }
    }

    @Test
    void invalidEchoIsNeverAcknowledgedOrRetried() throws Exception {
        try (ServerSocket server = listener()) {
            Future<Void> exchange = slave.submit(() -> {
                try (Socket socket = server.accept()) {
                    reply(socket, new byte[]{5,0,8,(byte)255,0}, new byte[]{5,0,9,(byte)255,0});
                }
                return null;
            });
            assertThrows(ServiceException.class, () -> commands.write(endpoint, request));
            exchange.get(4, TimeUnit.SECONDS);
            verify(logs).updateById(argThat(log -> "UNKNOWN".equals(log.getStatus())));
            verifyNoInteractions(shadows);
        }
    }

    @Test
    void rejectsOutOfRangeAndInexactRegisterValues() {
        endpoint.setRegisterMappingJson("[{identifier:'v',address:1,scale:0.1,writeFunctionCode:6}]");
        IotModbusProtocolAdapter.RegisterMapping point = IotModbusProtocolAdapter.mappings(endpoint).get(0);
        assertThrows(ServiceException.class, () -> point.writePdu(-1));
        assertThrows(ServiceException.class, () -> point.writePdu(6553.6));
        assertThrows(ServiceException.class, () -> point.writePdu(0.11));
        assertThrows(ServiceException.class, () -> point.writePdu(Double.NaN));
        assertThrows(ServiceException.class, () -> point.writePdu("25.1"));
    }

    @Test
    void rejectsForbiddenTargetsReadonlyUnconfirmedAndBroadcastBeforeDispatch() {
        assertThrows(ServiceException.class, () -> commands.write(endpoint, request));
        endpoint.setHost("192.168.1.2");
        request.setConfirmed(false);
        assertThrows(ServiceException.class, () -> commands.write(endpoint, request));
        request.setConfirmed(true);
        endpoint.setSlaveId(0);
        assertThrows(ServiceException.class, () -> commands.write(endpoint, request));
        endpoint.setSlaveId(1);
        when(products.resolveEffectiveTslJson("model", "tenant")).thenReturn("{properties:["
            + "{identifier:'relay',accessMode:'r',dataType:'BOOL'}]}");
        assertThrows(ServiceException.class, () -> commands.write(endpoint, request));
        endpoint.setTenantId("other");
        assertThrows(ServiceException.class, () -> commands.write(endpoint, request));
        verify(logs, never()).insert(any());
        verifyNoInteractions(shadows);
    }
}
