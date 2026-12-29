package com.oortcloud.vlstream.gateway.web;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.core.AdapterManager;
import com.oortcloud.vlstream.gateway.core.AiEventDispatcher;
import com.oortcloud.vlstream.gateway.core.CameraVendorAdapter;
import com.oortcloud.vlstream.gateway.core.LiveStreamCapable;
import com.oortcloud.vlstream.gateway.vendor.dahua.DahuaNetSdkAdapter;
import com.oortcloud.vlstream.gateway.vendor.hik.isup.HikIsupAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CameraGatewayControllerTest {

    private CameraGatewayProperties props(String token) {
        CameraGatewayProperties p = new CameraGatewayProperties();
        p.getSink().setToken(token);
        p.getDahua().setMode("real");
        p.getDahua().setRegisterPort(9500);
        p.getDahua().setHttpPushEnabled(true);
        p.getDahua().setLibDir("/opt/dahua-lib");
        p.getDahua().setDefaultPassword("secret-should-not-leak");
        p.getDahua().setHttpPushToken("secret-push-token");
        return p;
    }

    @Test
    void live_rejectsMissingOrWrongTokenWith401() {
        CameraGatewayController ctrl = new CameraGatewayController(
                mock(AdapterManager.class), mock(AiEventDispatcher.class), props("gw-secret"), List.of());

        assertEquals(401, ctrl.live("DEV-1", null).getStatusCode().value());
        assertEquals(401, ctrl.live("DEV-1", "wrong").getStatusCode().value());
    }

    @Test
    void live_routesByOwnsDeviceToHikOrDahua() {
        HikIsupAdapter hik = mock(HikIsupAdapter.class);
        DahuaNetSdkAdapter dahua = mock(DahuaNetSdkAdapter.class);
        when(hik.ownsDevice("HIK-1")).thenReturn(true);
        when(hik.openLive("HIK-1")).thenReturn(Map.of("deviceId", "HIK-1", "stream", "10000001", "app", "rtp"));
        when(dahua.ownsDevice("DH-1")).thenReturn(true);
        when(dahua.openLive("DH-1")).thenReturn(Map.of("deviceId", "DH-1", "stream", "20000001", "app", "rtp"));

        CameraGatewayController ctrl = new CameraGatewayController(
                mock(AdapterManager.class), mock(AiEventDispatcher.class), props("gw-secret"), List.of(hik, dahua));

        ResponseEntity<?> r1 = ctrl.live("HIK-1", "gw-secret");
        assertEquals(200, r1.getStatusCode().value());
        assertEquals("10000001", ((Map<?, ?>) r1.getBody()).get("stream"));

        ResponseEntity<?> r2 = ctrl.live("DH-1", "gw-secret");
        assertEquals(200, r2.getStatusCode().value());
        assertEquals("20000001", ((Map<?, ?>) r2.getBody()).get("stream"));

        ResponseEntity<?> r404 = ctrl.live("UNKNOWN", "gw-secret");
        assertEquals(404, r404.getStatusCode().value());
    }

    @Test
    void live_mapsIllegalArgumentTo404AndOtherErrorsTo502() {
        interface FakeLiveAdapter extends CameraVendorAdapter, LiveStreamCapable {}
        FakeLiveAdapter a1 = mock(FakeLiveAdapter.class);
        when(a1.ownsDevice("OFFLINE")).thenReturn(true);
        when(a1.openLive("OFFLINE")).thenThrow(new IllegalArgumentException("设备不在线"));
        when(a1.ownsDevice("BROKEN")).thenReturn(true);
        when(a1.openLive("BROKEN")).thenThrow(new IllegalStateException("取流失败"));

        CameraGatewayController ctrl = new CameraGatewayController(
                mock(AdapterManager.class), mock(AiEventDispatcher.class), props("gw-secret"), List.of(a1));

        assertEquals(404, ctrl.live("OFFLINE", "gw-secret").getStatusCode().value());
        assertEquals(502, ctrl.live("BROKEN", "gw-secret").getStatusCode().value());
    }

    @Test
    void status_includesNonSecretDahuaSummary() {
        AdapterManager am = mock(AdapterManager.class);
        AiEventDispatcher disp = mock(AiEventDispatcher.class);
        when(am.status()).thenReturn(Map.of("HIK_ISUP", Map.of("state", "UP"), "DAHUA_NETSDK", Map.of("state", "UP")));
        when(disp.status()).thenReturn(Map.of("queueSize", 0));

        CameraGatewayController ctrl = new CameraGatewayController(am, disp, props("gw-secret"), List.of());
        Map<String, Object> status = ctrl.status();

        assertTrue(status.containsKey("adapters"));
        assertTrue(status.containsKey("isup"));
        assertTrue(status.containsKey("dahua"));
        assertFalse(status.containsKey("mockEnabled"));
        @SuppressWarnings("unchecked")
        Map<String, Object> dahua = (Map<String, Object>) status.get("dahua");
        assertEquals("real", dahua.get("mode"));
        assertEquals(9500, dahua.get("listenPort"));
        assertEquals(true, dahua.get("httpPushEnabled"));
        assertEquals("/opt/dahua-lib", dahua.get("libDir"));
        assertFalse(dahua.toString().contains("secret-should-not-leak"));
        assertFalse(dahua.toString().contains("secret-push-token"));
    }

    @Test
    void ptz_stop_snapshot_and_dahuaConnect_requireTokenAndRoute() {
        HikIsupAdapter hik = mock(HikIsupAdapter.class);
        DahuaNetSdkAdapter dahua = mock(DahuaNetSdkAdapter.class);
        when(hik.ownsDevice("HIK-1")).thenReturn(true);
        when(hik.captureSnapshot("HIK-1", 1)).thenReturn(new byte[]{(byte) 0xFF, (byte) 0xD8, 0x01, 0x02});
        when(dahua.connectDevice("DH-2", "192.168.1.10", 37777, "admin", "pass"))
                .thenReturn(Map.of("deviceId", "DH-2", "online", true));
        when(dahua.disconnectDevice("DH-2")).thenReturn(true);

        CameraGatewayController ctrl = new CameraGatewayController(
                mock(AdapterManager.class), mock(AiEventDispatcher.class), props("gw-secret"), List.of(hik, dahua));

        assertEquals(401, ctrl.ptz("HIK-1", "bad", Map.of("action", "up")).getStatusCode().value());
        assertEquals(200, ctrl.ptz("HIK-1", "gw-secret", Map.of("action", "up", "speed", 50, "channel", 1)).getStatusCode().value());
        verify(hik).ptzControl("HIK-1", 1, "up", 50, false);

        assertEquals(200, ctrl.stop("HIK-1", "gw-secret").getStatusCode().value());
        verify(hik).stopLive("HIK-1");

        ResponseEntity<?> snap = ctrl.snapshot("HIK-1", "gw-secret", Map.of("channel", 1));
        assertEquals(200, snap.getStatusCode().value());
        assertEquals("image/jpeg", String.valueOf(snap.getHeaders().getContentType()));

        assertEquals(200, ctrl.connectDahua("gw-secret", Map.of(
                "deviceId", "DH-2", "ip", "192.168.1.10", "port", 37777, "username", "admin", "password", "pass"
        )).getStatusCode().value());
        assertEquals(200, ctrl.disconnectDahua("DH-2", "gw-secret").getStatusCode().value());
        assertEquals(401, ctrl.devices("bad").getStatusCode().value());
    }
}
