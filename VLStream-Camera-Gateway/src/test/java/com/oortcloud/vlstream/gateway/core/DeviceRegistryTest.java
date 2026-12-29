package com.oortcloud.vlstream.gateway.core;

import org.junit.jupiter.api.Test;
import java.util.concurrent.Executors;
import java.util.concurrent.CountDownLatch;
import static org.junit.jupiter.api.Assertions.*;

class DeviceRegistryTest {
    @Test
    void staleOfflineDoesNotRemoveReconnectedDevice() {
        DeviceRegistry registry = new DeviceRegistry();
        DeviceSession first = session(1, "old-ip");
        DeviceSession second = session(2, "new-ip");
        registry.online(first);
        registry.online(second);
        assertTrue(registry.offlineByLogin(1).isEmpty());
        assertSame(second, registry.byLogin(2).orElseThrow());
        assertTrue(registry.byIp("old-ip").isEmpty());
        assertTrue(registry.bySerial("serial-1").isEmpty());
        assertSame(second, registry.bySerial("serial-2").orElseThrow());
        assertSame(second, registry.byIp("new-ip").orElseThrow());
        assertSame(second, registry.offlineByLogin(2).orElseThrow());
        assertTrue(registry.all().isEmpty());
        assertTrue(registry.byIp("new-ip").isEmpty());
        assertTrue(registry.bySerial("serial-2").isEmpty());
    }

    @Test
    void reconnectAndOldOfflineCanRunConcurrently() throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        try {
            for (int attempt = 0; attempt < 100; attempt++) {
                DeviceRegistry registry = new DeviceRegistry();
                registry.online(session(1, "old-ip"));
                DeviceSession current = session(2, "new-ip");
                CountDownLatch start = new CountDownLatch(1);
                var reconnect = executor.submit(() -> {
                    start.await();
                    registry.online(current);
                    return null;
                });
                var offline = executor.submit(() -> {
                    start.await();
                    registry.offlineByLogin(1);
                    return null;
                });
                start.countDown();
                reconnect.get();
                offline.get();
                assertSame(current, registry.byLogin(2).orElseThrow());
                assertTrue(registry.byLogin(1).isEmpty());
                assertTrue(registry.byIp("old-ip").isEmpty());
                assertEquals(1, registry.all().size());
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private DeviceSession session(int loginId, String ip) {
        DeviceSession session = new DeviceSession();
        session.setDeviceId("test-camera");
        session.setLoginId(loginId);
        session.setIp(ip);
        session.setSerial("serial-" + loginId);
        return session;
    }
}
