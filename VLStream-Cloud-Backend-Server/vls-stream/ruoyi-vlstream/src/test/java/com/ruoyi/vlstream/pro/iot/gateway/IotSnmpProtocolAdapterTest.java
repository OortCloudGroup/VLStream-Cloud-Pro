package com.ruoyi.vlstream.pro.iot.gateway;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.controller.IotProtocolGatewayController;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.mapper.IotGatewayEndpointMapper;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotRouteSecretCipher;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.snmp4j.PDU;
import org.snmp4j.asn1.BER;
import org.snmp4j.asn1.BERInputStream;
import org.snmp4j.smi.Integer32;
import org.snmp4j.smi.OctetString;
import org.snmp4j.smi.TimeTicks;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("dev")
class IotSnmpProtocolAdapterTest {
    private static final String UPTIME = "1.3.6.1.2.1.1.3.0";
    private static final String STATE = "1.3.6.1.2.1.33.1.2.1.0";
    private static final String SECRET = "test-only-read";
    private final IotGatewayEndpoint endpoint = new IotGatewayEndpoint();
    private final IotSecurityGuard security = new IotSecurityGuard();
    private final IotRouteSecretCipher cipher = new IotRouteSecretCipher();
    private final IotDeviceService devices = mock(IotDeviceService.class);
    private final IotProductService products = mock(IotProductService.class);
    private final IotShadowService shadows = mock(IotShadowService.class);
    private final IotRuleEngineService rules = mock(IotRuleEngineService.class);
    private final IotTelemetryStore store = mock(IotTelemetryStore.class);
    private final IotGatewayEndpointMapper endpoints = mock(IotGatewayEndpointMapper.class);
    private final IotGatewayIngestionService ingestion = new IotGatewayIngestionService(devices, products,
        new IotTslValidator(), shadows, store, rules, null, null, endpoints);
    private final IotSnmpProtocolAdapter snmp = new IotSnmpProtocolAdapter(security, ingestion, cipher);
    private final IotProtocolGatewayService service = new IotProtocolGatewayService(endpoints, products, devices,
        ingestion, mock(IotTcpTagGatewayServer.class), mock(IotCoapGatewayAdapter.class),
        mock(IotModbusProtocolAdapter.class), snmp, null);

    @BeforeEach
    void setup() {
        TenantContextHolder.setTenantId("tenant");
        ProAuthContext.setTestActor("user", "user", false);
        endpoint.setId("gateway");
        endpoint.setName("UPS");
        endpoint.setProductId("product");
        endpoint.setTenantId("tenant");
        endpoint.setDeviceId("device");
        endpoint.setHost("127.0.0.1");
        endpoint.setPort(161);
        endpoint.setPollIntervalSeconds(30);
        endpoint.setProtocolType("SNMP");
        endpoint.setSnmpCommunity(SECRET);
        endpoint.setRegisterMappingJson("[{identifier:'seconds',oid:'" + UPTIME + "',dataType:'DOUBLE',scale:0.01,offset:1},"
            + "{identifier:'state',oid:'." + STATE + "',dataType:'ENUM',enumMap:{'2':'normal'}}]");
        IotDevice device = new IotDevice();
        device.setProductId("product");
        when(devices.requireOwnedDevice("device", "tenant")).thenReturn(device);
        when(endpoints.selectOne(any())).thenReturn(endpoint);
        when(endpoints.selectList(any())).thenReturn(Collections.singletonList(endpoint));
        when(products.resolveEffectiveTslJson("product", "tenant")).thenReturn("{properties:["
            + "{identifier:'seconds',dataType:'DOUBLE'},"
            + "{identifier:'state',dataType:'ENUM',specs:{enumMap:{normal:'正常'}}}]}");
    }

    @AfterEach
    void teardown() {
        snmp.shutdown();
        TenantContextHolder.clear();
        ProAuthContext.clearTestActor();
    }

    @Test
    void v1UdpGetFeedsTelemetryShadowAndRules() throws Exception {
        pollAgainstAgent(0, false, false);
    }

    @Test
    void v2cScheduledGetFeedsTelemetryShadowAndRules() throws Exception {
        pollAgainstAgent(1, true, false);
    }

    @Test
    void refusesUnauthenticatedResponseWithoutLeakingCommunity() throws Exception {
        pollAgainstAgent(1, false, true);
    }

    private void pollAgainstAgent(int version, boolean scheduled, boolean wrongCommunity) throws Exception {
        ReflectionTestUtils.setField(security, "configuredWhitelist", "127.0.0.1");
        ExecutorService agent = Executors.newSingleThreadExecutor();
        try (DatagramSocket socket = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"))) {
            socket.setSoTimeout(3500);
            endpoint.setPort(socket.getLocalPort());
            endpoint.setSnmpVersion(version == 0 ? "v1" : "v2c");
            snmp.prepare(endpoint, null);
            Future<Void> exchange = agent.submit(() -> {
                DatagramPacket request = new DatagramPacket(new byte[1024], 1024);
                socket.receive(request);
                BERInputStream input = new BERInputStream(ByteBuffer.wrap(request.getData(), 0, request.getLength()));
                BER.MutableByte tag = new BER.MutableByte();
                int length = BER.decodeHeader(input, tag);
                assertEquals(0x30, tag.getValue());
                assertEquals(length, input.available());
                Integer32 wireVersion = new Integer32();
                wireVersion.decodeBER(input);
                assertEquals(version, wireVersion.getValue());
                OctetString community = new OctetString();
                community.decodeBER(input);
                assertEquals(SECRET, community.toString());
                PDU response = new PDU();
                response.decodeBER(input);
                assertEquals(PDU.GET, response.getType());
                assertEquals(2, response.size());
                assertEquals(UPTIME, response.get(0).getOid().toDottedString());
                assertEquals(STATE, response.get(1).getOid().toDottedString());
                response.setType(PDU.RESPONSE);
                response.get(0).setVariable(new TimeTicks(12345));
                response.get(1).setVariable(new Integer32(2));
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (wrongCommunity) community = new OctetString("other-secret");
                BER.encodeHeader(out, 0x30, wireVersion.getBERLength() + community.getBERLength() + response.getBERLength());
                wireVersion.encodeBER(out);
                community.encodeBER(out);
                response.encodeBER(out);
                socket.send(new DatagramPacket(out.toByteArray(), out.size(), request.getSocketAddress()));
                return null;
            });
            Map<String, Object> expected = new LinkedHashMap<>();
            expected.put("seconds", 124.45);
            expected.put("state", "normal");
            if (wrongCommunity) {
                ServiceException failure = assertThrows(ServiceException.class, () -> service.pollNow("gateway"));
                assertFalse(failure.getMessage().contains(SECRET));
                verify(endpoints).error("tenant", "gateway", "SNMP 响应验证失败");
                verifyNoInteractions(store, rules, shadows);
            } else {
                if (scheduled) {
                    assertNull(service.start("gateway").getSnmpCommunity());
                    verify(endpoints, timeout(4000)).received("tenant", "gateway");
                    service.stop("gateway");
                } else {
                    assertEquals(expected, service.pollNow("gateway"));
                }
                verify(store).writeTelemetry(eq("tenant"), eq("device"), eq("product"), eq(expected), any(Instant.class));
                verify(shadows).updateReported("tenant", "device", expected);
                verify(rules).evaluateTelemetry("tenant", "product", "device", expected, 0);
            }
            exchange.get(4, TimeUnit.SECONDS);
        } finally {
            agent.shutdownNow();
        }
    }

    @Test
    void createEncryptsMasksAndNeverCopiesTheSecretToANewTarget() throws Exception {
        endpoint.setId(null);
        endpoint.setTenantId("untrusted");
        endpoint.setPort(null);
        endpoint.setHost("192.168.4.7");
        IotGatewayEndpoint view = service.save(endpoint);
        verify(endpoints).insert(endpoint);
        assertEquals("tenant", endpoint.getTenantId());
        assertEquals("STOPPED", view.getStatus());
        assertEquals("v2c", view.getSnmpVersion());
        assertEquals(Integer.valueOf(161), view.getPort());
        assertTrue(endpoint.getSnmpCommunity().startsWith("ENC:"));
        assertEquals(SECRET, cipher.decryptSecret(endpoint.getSnmpCommunity()));
        assertTrue(view.isHasSnmpCommunity());
        assertNull(view.getSnmpCommunity());
        assertNull(service.list("product").get(0).getSnmpCommunity());
        ObjectMapper mapper = new ObjectMapper();
        assertFalse(mapper.writeValueAsString(endpoint).contains("ENC:"));
        assertFalse(endpoint.toString().contains("ENC:"));
        assertTrue(mapper.writeValueAsString(view).contains("\"hasSnmpCommunity\":true"));
        IotGatewayEndpoint edit = service.list("product").get(0);
        snmp.prepare(edit, endpoint);
        assertEquals(endpoint.getSnmpCommunity(), edit.getSnmpCommunity());
        edit.setSnmpCommunity("");
        edit.setPort(162);
        assertThrows(ServiceException.class, () -> snmp.prepare(edit, endpoint));
        edit.setSnmpCommunity("ENC:injected");
        assertThrows(ServiceException.class, () -> snmp.prepare(edit, endpoint));
    }

    @Test
    void offlineSimulationNeedsNeitherCredentialsNorNetwork() {
        endpoint.setHost(null);
        endpoint.setSnmpCommunity(null);
        Map<String, Object> result = service.simulate("gateway", "device", Collections.singletonMap(UPTIME, 100), "SNMP_JSON");
        assertEquals(Collections.singletonMap("seconds", 2.0), result.get("decodedProperties"));
        assertNull(((IotGatewayEndpoint)result.get("endpoint")).getSnmpCommunity());
        assertThrows(ServiceException.class, () -> service.simulate("gateway", "device", "{}", "SNMP_JSON"));
    }

    @Test
    void invalidRequestBodyNeverReturnsRawInput() throws Exception {
        String reply = MockMvcBuilders.standaloneSetup(new IotProtocolGatewayController(service)).build()
            .perform(post("/vls/iot/gateways").contentType(MediaType.APPLICATION_JSON)
                .content("{\"snmpCommunity\":\"" + SECRET + "\",\"port\":\"wrong-port\"}"))
            .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertFalse(reply.contains(SECRET));
        assertFalse(reply.contains("wrong-port"));
        verifyNoInteractions(endpoints);
    }

    @Test
    void checksResolvedAddressBeforeOpeningSocket() {
        endpoint.setHost("localhost");
        ReflectionTestUtils.setField(security, "configuredWhitelist", "localhost");
        snmp.prepare(endpoint, null);
        assertThrows(ServiceException.class, () -> IotPollingAdapter.resolve(security, endpoint));
        endpoint.setSnmpVersion("v3");
        assertThrows(ServiceException.class, () -> snmp.validate(endpoint));
        verifyNoInteractions(store, shadows, rules);
    }

    @Test
    void blocksForbiddenTargetsUnboundDevicesAndInjectedCredentials() {
        endpoint.setSnmpVersion("v2c");
        endpoint.setSnmpCommunity(cipher.encryptSecret(SECRET));
        assertThrows(ServiceException.class, () -> snmp.validate(endpoint));
        endpoint.setHost("169.254.169.254");
        assertThrows(ServiceException.class, () -> service.pollNow("gateway"));
        endpoint.setDeviceId(null);
        assertThrows(ServiceException.class, () -> service.pollNow("gateway"));
        endpoint.setRegisterMappingJson("[{oid:'1.3.6',identifier:'n',community:'denied'}]");
        assertThrows(ServiceException.class, () -> IotSnmpProtocolAdapter.mappings(endpoint));
        endpoint.setRegisterMappingJson("[{oid:'1.3.x.1',identifier:'n'}]");
        assertThrows(ServiceException.class, () -> IotSnmpProtocolAdapter.mappings(endpoint));
        verifyNoInteractions(store, shadows, rules);
    }
}
