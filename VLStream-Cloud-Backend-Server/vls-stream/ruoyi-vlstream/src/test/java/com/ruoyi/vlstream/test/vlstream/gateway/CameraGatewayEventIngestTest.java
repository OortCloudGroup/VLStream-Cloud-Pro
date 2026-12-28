package com.ruoyi.vlstream.test.vlstream.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsEventManagementMapper;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.EventManagement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springblade.core.tool.api.R;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("dev")
class CameraGatewayEventIngestTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private CameraGatewayProperties props;
    private VlsGatewayCameraService cameraService;
    private VlsEventManagementMapper eventMapper;
    private CameraGatewayEventIngestController controller;

    @BeforeEach
    void setUp() {
        props = new CameraGatewayProperties();
        props.setToken("test-gateway-secret-token");
        cameraService = mock(VlsGatewayCameraService.class);
        eventMapper = mock(VlsEventManagementMapper.class);
        controller = new CameraGatewayEventIngestController(props, cameraService, eventMapper, mapper);
        ReflectionTestUtils.setField(controller, "tenantType", "multi");
    }

    @Test
    void rejectsInvalidTokenWith401() throws Exception {
        JsonNode body = mapper.readTree("{\"eventId\":\"e1\",\"deviceCode\":\"CAM-1\"}");
        ServiceException ex = assertThrows(ServiceException.class,
                () -> controller.receive("wrong-token", "000000", body));
        assertEquals(401, ex.getCode());
        verifyNoInteractions(eventMapper);
    }

    @Test
    void acceptsValidEventAndDeduplicatesRepeatedEventId() throws Exception {
        JsonNode body = mapper.readTree("{\"eventId\":\"e-100\",\"deviceCode\":\"DH-01\",\"eventType\":\"INTRUSION\",\"severity\":\"P1\",\"accessProtocol\":\"DAHUA\"}");

        when(eventMapper.selectCount(any())).thenReturn(0L);
        when(eventMapper.insert(any(EventManagement.class))).thenAnswer(inv -> {
            EventManagement row = inv.getArgument(0);
            row.setId(9001L);
            return 1;
        });
        R<Map<String, Object>> first = controller.receive("test-gateway-secret-token", "000000", body);
        assertEquals(200, first.getCode());
        assertEquals("ACCEPTED", first.getData().get("processStatus"));
        assertEquals("9001", first.getData().get("id"));
        verify(eventMapper, times(1)).insert(any(EventManagement.class));

        when(eventMapper.selectCount(any())).thenReturn(1L);
        R<Map<String, Object>> dup = controller.receive("test-gateway-secret-token", "000000", body);
        assertEquals(200, dup.getCode());
        assertEquals("DUPLICATE", dup.getData().get("processStatus"));
        verify(eventMapper, times(1)).insert(any(EventManagement.class));
    }

    @Test
    void compactsLongEventIdsDeterministicallyTo64Chars() {
        String longId = "HIK-PERSON_DETECT-34020000001320000001-202612281000001234567890-EXTRA";
        String first = CameraGatewayEventIngestController.compactEventId(longId);
        String second = CameraGatewayEventIngestController.compactEventId(longId);
        assertEquals(first, second);
        assertEquals(64, first.length());
        assertEquals("short-id", CameraGatewayEventIngestController.compactEventId("short-id"));
    }
}
