package com.ruoyi.vlstream.pro.iot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceShadow;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceShadowMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.WvpCameraEnrollmentService;
import com.ruoyi.vlstream.test.vlstream.config.WvpVlStreamDeviceProperties;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class ProWvpCameraEnrollmentTest {
    private static final String PRIMARY = "/video/device/list";
    private final IotDeviceMapper devices = mock(IotDeviceMapper.class);
    private final IotDeviceShadowMapper shadows = mock(IotDeviceShadowMapper.class);
    private final IotProductMapper products = mock(IotProductMapper.class);
    private final ObjectMapper json = new ObjectMapper();
    private HttpServer server;
    private WvpVlStreamDeviceProperties properties;
    private WvpCameraEnrollmentService enrollment;

    @BeforeEach void start() throws IOException {
        TenantContextHolder.setTenantId("tenant-a");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        properties = new WvpVlStreamDeviceProperties();
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        enrollment = new WvpCameraEnrollmentService(devices, shadows, products, mock(IotProductService.class), properties, mock(JdbcTemplate.class));
        IotProduct product = new IotProduct();
        product.setId("active");
        product.setProductKey("key");
        product.setTenantId("tenant-a");
        when(products.selectById("active")).thenReturn(product);
    }

    @AfterEach void stop() {
        if (server != null) server.stop(0);
        TenantContextHolder.clear();
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try { exchange.getResponseBody().write(bytes); } finally { exchange.close(); }
    }

    @Test void importsUnifiedCatalogWithTrustedHeadersAndOneShadowPerDevice() throws Exception {
        AtomicReference<Headers> received = new AtomicReference<>();
        server.createContext(PRIMARY, exchange -> {
            received.set(exchange.getRequestHeaders());
            reply(exchange, 200, "{\"data\":{\"total\":3,\"rows\":["
                    + "{\"id\":1,\"deviceId\":\" cam-a \",\"sources\":[{\"protocol\":\"VLSTREAM\",\"rowId\":12},{\"protocol\":\"RTSP\",\"rowId\":2}]},"
                    + "{\"id\":2,\"deviceId\":\"\",\"sources\":[{\"protocol\":\"RTSP\",\"rowId\":3,\"deviceId\":123,\"deviceName\":\"Door\",\"online\":true,\"url\":\"rtsp://camera/3\"}]},"
                    + "{\"id\":4,\"status\":\"OFFLINE\",\"protocols\":[\"ONVIF\"]}]}}");
        });
        server.createContext("/", exchange -> reply(exchange, 200, "{\"rows\":[],\"total\":0}"));
        Map<String, String> headers = new HashMap<>();
        headers.put("Authorization", "Bearer auth");
        headers.put("X-Wvp-Platform-Token", "Bearer platform");
        headers.put("accesstoken", "ignored");
        headers.put("X-VLStream-Token", "vls");
        headers.put("token", "ignored");
        headers.put("tenantid", "wrong");
        Map<String, Object> result = enrollment.sync("ALL", "active", headers);
        assertEquals("platform", received.get().getFirst("accesstoken"));
        assertEquals("vls", received.get().getFirst("X-VLStream-Token"));
        assertEquals("tenant-a", received.get().getFirst("tenantid"));
        assertEquals("vlstream", received.get().getFirst("X-WVP-Auth-Source"));
        assertEquals("Bearer auth", received.get().getFirst("Authorization"));
        assertNull(received.get().getFirst("token"));
        assertEquals("active", result.get("productId"));
        assertEquals(3, result.get("syncedCount"));
        assertEquals(3, result.get("createdCount"));
        assertEquals(0, result.get("updatedCount"));
        assertFalse(result.containsKey("warnings"));
        Map<String, Integer> counts = new HashMap<>();
        for (String type : Arrays.asList("VLSTREAM", "RTSP", "ONVIF")) counts.put(type, 1);
        assertEquals(counts, result.get("byProtocol"));
        ArgumentCaptor<IotDevice> saved = ArgumentCaptor.forClass(IotDevice.class);
        verify(devices, times(3)).insert(saved.capture());
        Set<String> ids = new HashSet<>();
        for (IotDevice device : saved.getAllValues()) {
            assertEquals("active", device.getProductId());
            assertEquals("tenant-a", device.getTenantId());
            ids.add(device.getDeviceId());
            JsonNode ref = json.readTree(device.getExternalAdapterRefJson());
            if ("RTSP".equals(ref.path("wvpProtocol").asText())) {
                assertEquals("3", ref.path("wvpRowId").asText());
                assertEquals("rtsp://camera/3", ref.path("streamUrl").asText());
                assertEquals("Door", device.getDeviceName());
                assertEquals("ONLINE", device.getOnlineStatus());
            } else if ("ONVIF".equals(ref.path("wvpProtocol").asText())) {
                assertTrue(device.getDeviceId().startsWith("wvp-"));
                assertEquals("OFFLINE", device.getOnlineStatus());
            }
        }
        assertTrue(ids.containsAll(Arrays.asList("cam-a", "123")));
        ArgumentCaptor<IotDeviceShadow> inserted = ArgumentCaptor.forClass(IotDeviceShadow.class);
        verify(shadows, times(3)).insert(inserted.capture());
        for (IotDeviceShadow shadow : inserted.getAllValues()) {
            assertTrue(ids.remove(shadow.getDeviceId()));
            assertEquals("tenant-a", shadow.getTenantId());
            assertEquals("{}", shadow.getDesiredJson());
            assertEquals("{}", shadow.getReportedJson());
        }
        assertTrue(ids.isEmpty());
    }

    @Test void fallsBackToRequestedProtocolAfter404() {
        server.createContext(PRIMARY, exchange -> reply(exchange, 404, "{}"));
        for (String[] directory : new String[][]{{"VLSTREAM", "/vlstream/device/list"}, {"RTSP", "/rtsp/RtspDevice/list"}}) {
            server.createContext(directory[1], exchange -> reply(exchange, 200, "{\"rows\":[{\"deviceId\":\"fallback\"}],\"total\":1}"));
            Map<String, Object> result = enrollment.sync(directory[0], "active", Collections.emptyMap());
            assertEquals(Collections.singletonMap(directory[0], 1), result.get("byProtocol"));
            assertTrue(result.get("warnings").toString().contains(PRIMARY + " (page 1): HTTP 404"));
        }
    }

    @Test void reportsBadGatewayRatherThanZeroAfter401() {
        server.createContext("/", exchange -> reply(exchange, 401, "{\"msg\":\"sensitive upstream detail\"}"));
        ServiceException failure = assertThrows(ServiceException.class, () -> enrollment.sync(null, "active", Collections.emptyMap()));
        assertEquals(Integer.valueOf(502), failure.getCode());
        assertTrue(failure.getMessage().contains("无法从设备管理(WVP)拉取摄像机列表"));
        assertTrue(failure.getMessage().contains(PRIMARY + " (page 1): HTTP 401"));
        assertFalse(failure.getMessage().contains("sensitive upstream detail"));
        verifyNoInteractions(devices, shadows);
    }

    @Test void paginatesAndKeepsExistingProductForSecondarySource() {
        IotDevice existing = new IotDevice();
        existing.setDeviceId("camera");
        existing.setTenantId("tenant-a");
        existing.setProductId("previous");
        when(devices.selectByDeviceIdUnscoped("camera")).thenReturn(existing);
        server.createContext(PRIMARY, exchange -> {
            String rows = "pageNum=1&pageSize=100".equals(exchange.getRequestURI().getQuery()) ? "{\"protocols\":[\"VLSTREAM\"]}" :
                    "{\"deviceId\":\"camera\",\"sources\":[{\"protocol\":\"VLSTREAM\"},{\"protocol\":\"RTSP\",\"rowId\":5}]}";
            reply(exchange, 200, "{\"data\":{\"total\":101,\"rows\":[" + rows + "]}}");
        });
        Map<String, Object> result = enrollment.sync(" rtsp ", "active", Collections.emptyMap());
        assertFalse(result.containsKey("warnings"));
        assertEquals(1, result.get("updatedCount"));
        assertEquals(Collections.singletonMap("RTSP", 1), result.get("byProtocol"));
        assertEquals("previous", existing.getProductId());
        verify(devices).updateById(existing);
        verifyNoInteractions(shadows);
    }

    @Test void rejectsUnknownOrForeignTargetBeforeDiscovery() {
        IotProduct other = new IotProduct();
        other.setTenantId("tenant-b");
        when(products.selectById("foreign")).thenReturn(other);
        assertEquals(Integer.valueOf(403), assertThrows(ServiceException.class,
                () -> enrollment.sync(null, " foreign ", Collections.emptyMap())).getCode());
        assertEquals(Integer.valueOf(404), assertThrows(ServiceException.class,
                () -> enrollment.sync(null, "missing", Collections.emptyMap())).getCode());
        IotProduct template = new IotProduct();
        template.setTenantId("tenant-a");
        template.setIsTemplate(1);
        when(products.selectById("template")).thenReturn(template);
        assertEquals(Integer.valueOf(404), assertThrows(ServiceException.class,
                () -> enrollment.sync(null, "template", Collections.emptyMap())).getCode());
        assertEquals(Integer.valueOf(404), assertThrows(ServiceException.class,
                () -> enrollment.discoverCandidates(null, "template", Collections.emptyMap())).getCode());
        verifyNoInteractions(devices, shadows);
    }

    @Test void enrichesFromTenantLocalTablesEvenWhenWvpIsUnavailable() throws SQLException {
        DriverManagerDataSource db = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        db.setDriverClassName("org.h2.Driver");
        JdbcTemplate jdbc = new JdbcTemplate(db);
        try (Connection keepAlive = db.getConnection()) {
            jdbc.execute("CREATE TABLE vls_mqtt_device(id bigint,tenant_id varchar,device_id varchar,device_name varchar,online int,is_deleted int)");
            jdbc.execute("CREATE TABLE vls_mqtt_device_stream(id bigint,tenant_id varchar,device_row_id bigint,source_url varchar,is_deleted int,available int,is_default int)");
            jdbc.execute("CREATE TABLE vls_platform_record_source(device_row_id varchar,tenant_id varchar,protocol varchar,stream_id varchar,source_json varchar)");
            jdbc.execute("INSERT INTO vls_mqtt_device VALUES(9,'tenant-a','local','Camera',1,0),(10,'tenant-b','foreign','Camera',1,0)");
            jdbc.update("INSERT INTO vls_platform_record_source VALUES('9','tenant-a','VLSTREAM','1',?)", "{\"url\":\"rtsp://cam/local\"}");
            jdbc.update("INSERT INTO vls_platform_record_source VALUES('9','tenant-a','ONVIF','1',?)", "{\"url\":\"rtsp://cam/second\"}");
            server.createContext("/", exchange -> reply(exchange, 503, "{}"));
            enrollment = new WvpCameraEnrollmentService(devices, shadows, products, mock(IotProductService.class), properties, jdbc);
            Map<String, Object> result = enrollment.sync(null, "active", Collections.emptyMap());
            assertEquals(2, result.get("createdCount"));
            assertTrue(result.get("warnings").toString().contains("HTTP 503"));
            ArgumentCaptor<IotDevice> saved = ArgumentCaptor.forClass(IotDevice.class);
            verify(devices, times(2)).insert(saved.capture());
            assertTrue(saved.getAllValues().stream().anyMatch(device -> "local".equals(device.getDeviceId())
                    && device.getExternalAdapterRefJson().contains("rtsp://cam/local")));
            assertTrue(saved.getAllValues().stream().anyMatch(device -> device.getDeviceId().startsWith("wvp-")
                    && device.getExternalAdapterRefJson().contains("rtsp://cam/second")));
        }
    }

    @Test void discoversCandidatesWithBindingStatusAndSkipsForeignTenant() throws Exception {
        server.createContext(PRIMARY, exchange -> reply(exchange, 200, "{\"data\":{\"total\":4,\"rows\":["
                + "{\"deviceId\":\"cam-free\",\"deviceName\":\"Unbound Cam\",\"online\":true,\"protocols\":[\"VLSTREAM\"]},"
                + "{\"deviceId\":\"cam-same\",\"deviceName\":\"Target Cam\",\"online\":false,\"protocols\":[\"RTSP\"]},"
                + "{\"deviceId\":\"cam-other\",\"deviceName\":\"Other Model Cam\",\"online\":true,\"protocols\":[\"ONVIF\"]},"
                + "{\"deviceId\":\"cam-foreign\",\"deviceName\":\"Foreign Cam\",\"online\":true,\"protocols\":[\"VLSTREAM\"]}]}}"));
        server.createContext("/", exchange -> reply(exchange, 200, "{\"rows\":[],\"total\":0}"));

        IotProduct target = new IotProduct();
        target.setId("active");
        target.setProductKey("key");
        target.setName("Active Model");
        target.setTenantId("tenant-a");

        IotProduct otherProd = new IotProduct();
        otherProd.setId("other-model");
        otherProd.setProductKey("OTHER-KEY");
        otherProd.setName("Previous Camera Model");
        otherProd.setTenantId("tenant-a");
        when(products.selectList(any())).thenReturn(Arrays.asList(target, otherProd));

        IotDevice inTarget = new IotDevice();
        inTarget.setDeviceId("cam-same");
        inTarget.setTenantId("tenant-a");
        inTarget.setProductId("active");
        inTarget.setProductKey("key");

        IotDevice inOther = new IotDevice();
        inOther.setDeviceId("cam-other");
        inOther.setTenantId("tenant-a");
        inOther.setProductId("other-model");
        inOther.setProductKey("OTHER-KEY");

        IotDevice foreign = new IotDevice();
        foreign.setDeviceId("cam-foreign");
        foreign.setTenantId("tenant-b");

        when(devices.selectList(any())).thenReturn(Arrays.asList(inTarget, inOther));
        when(devices.selectByDeviceIdUnscoped("cam-foreign")).thenReturn(foreign);

        Map<String, Object> result = enrollment.discoverCandidates("ALL", "active", Collections.emptyMap());
        assertEquals(3, result.get("total"));
        @SuppressWarnings("unchecked")
        java.util.List<Map<String, Object>> items = (java.util.List<Map<String, Object>>) result.get("items");
        Map<String, Map<String, Object>> byId = new HashMap<>();
        for (Map<String, Object> item : items) byId.put(String.valueOf(item.get("deviceId")), item);

        assertFalse(byId.containsKey("cam-foreign"));
        assertEquals(Boolean.FALSE, byId.get("cam-free").get("enrolled"));
        assertEquals(Boolean.FALSE, byId.get("cam-free").get("alreadyInTarget"));

        assertEquals(Boolean.TRUE, byId.get("cam-same").get("enrolled"));
        assertEquals(Boolean.TRUE, byId.get("cam-same").get("alreadyInTarget"));
        assertEquals("Active Model", byId.get("cam-same").get("currentProductName"));

        assertEquals(Boolean.TRUE, byId.get("cam-other").get("enrolled"));
        assertEquals(Boolean.FALSE, byId.get("cam-other").get("alreadyInTarget"));
        assertEquals("Previous Camera Model", byId.get("cam-other").get("currentProductName"));
    }

    @Test void importsOnlySelectedDeviceIdsAndSupportsExplicitReassign() {
        server.createContext(PRIMARY, exchange -> reply(exchange, 200, "{\"data\":{\"total\":3,\"rows\":["
                + "{\"deviceId\":\"cam-1\",\"deviceName\":\"Cam One\",\"online\":true,\"protocols\":[\"VLSTREAM\"]},"
                + "{\"deviceId\":\"cam-2\",\"deviceName\":\"Cam Two\",\"online\":true,\"protocols\":[\"VLSTREAM\"]},"
                + "{\"deviceId\":\"cam-migrate\",\"deviceName\":\"Migrate Cam\",\"online\":true,\"protocols\":[\"RTSP\"]}]}}"));
        server.createContext("/", exchange -> reply(exchange, 200, "{\"rows\":[],\"total\":0}"));

        IotDevice existingOther = new IotDevice();
        existingOther.setId("row-migrate");
        existingOther.setDeviceId("cam-migrate");
        existingOther.setTenantId("tenant-a");
        existingOther.setProductId("old-model");
        existingOther.setProductKey("OLD-KEY");
        when(devices.selectByDeviceIdUnscoped("cam-migrate")).thenReturn(existingOther);

        assertEquals(Integer.valueOf(400), assertThrows(ServiceException.class,
                () -> enrollment.sync("ALL", "active", Collections.singletonList("  "), false, Collections.emptyMap())).getCode());

        Map<String, Object> result = enrollment.sync(
                "ALL",
                "active",
                Arrays.asList("cam-1", "cam-migrate"),
                true,
                Collections.emptyMap());
        assertEquals(2, result.get("syncedCount"));
        assertEquals(1, result.get("createdCount"));
        assertEquals(1, result.get("reassignedCount"));
        assertEquals("active", existingOther.getProductId());
        assertEquals("key", existingOther.getProductKey());

        ArgumentCaptor<IotDevice> inserted = ArgumentCaptor.forClass(IotDevice.class);
        verify(devices, times(1)).insert(inserted.capture());
        assertEquals("cam-1", inserted.getValue().getDeviceId());
        verify(devices, times(1)).updateById(existingOther);
    }
}
