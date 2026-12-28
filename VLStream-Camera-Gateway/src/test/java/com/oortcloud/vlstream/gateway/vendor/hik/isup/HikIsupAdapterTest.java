package com.oortcloud.vlstream.gateway.vendor.hik.isup;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.core.DeviceSession;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HikIsupAdapterTest {

    @Test
    void ownsDeviceAndOpenLiveMatchDeviceIdDeviceCodeAndSerial() {
        CameraGatewayProperties props = new CameraGatewayProperties();
        props.getIsup().setDeviceCodeMapping(Map.of("ISUP-1001", "XXSB-CAM-01"));
        HikIsupAdapter adapter = new HikIsupAdapter(props);

        DeviceSession session = new DeviceSession();
        session.setAdapter(HikIsupAdapter.NAME);
        session.setDeviceId("ISUP-1001");
        session.setDeviceCode(props.getIsup().getDeviceCodeMapping().get("ISUP-1001"));
        session.setSerial("DS-2CD2T47-GL7186749");
        session.setLoginId(7);
        adapter.registry().online(session);

        assertTrue(adapter.ownsDevice("ISUP-1001"));
        assertTrue(adapter.ownsDevice("XXSB-CAM-01"));
        assertTrue(adapter.ownsDevice("DS-2CD2T47-GL7186749"));
        assertFalse(adapter.ownsDevice("UNKNOWN-CAM"));
        assertFalse(adapter.ownsDevice(" "));
        assertFalse(adapter.ownsDevice(null));

        HikIsupLive live = mock(HikIsupLive.class);
        when(live.open("ISUP-1001")).thenReturn(Map.of("deviceId", "ISUP-1001", "stream", "10000001", "app", "rtp"));
        adapter.setLiveForTest(live);

        Map<String, Object> byCode = adapter.openLive("XXSB-CAM-01");
        assertEquals("ISUP-1001", byCode.get("deviceId"));
        Map<String, Object> bySerial = adapter.openLive("DS-2CD2T47-GL7186749");
        assertEquals("ISUP-1001", bySerial.get("deviceId"));
        verify(live, times(2)).open("ISUP-1001");
    }

    @Test
    void ownsDeviceResolvesDeviceCodeMappingWhenSessionDeviceCodeDiffers() {
        CameraGatewayProperties props = new CameraGatewayProperties();
        props.getIsup().setDeviceCodeMapping(Map.of("ISUP-2002", "BIZ-ALIAS-02"));
        HikIsupAdapter adapter = new HikIsupAdapter(props);

        DeviceSession session = new DeviceSession();
        session.setAdapter(HikIsupAdapter.NAME);
        session.setDeviceId("ISUP-2002");
        session.setDeviceCode("ISUP-2002");
        adapter.registry().online(session);

        assertTrue(adapter.ownsDevice("BIZ-ALIAS-02"));
        assertEquals("ISUP-2002", adapter.resolveSession("BIZ-ALIAS-02").orElseThrow().getDeviceId());
    }
}
