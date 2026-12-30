package com.ruoyi.vlstream.test.vlstream.service;

import com.ruoyi.vlstream.test.vlstream.config.VlsMqttProperties;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLSocketFactory;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
class VlsBusTlsTest {
    private final VlsMqttProperties properties = new VlsMqttProperties();
    private final MqttConnectOptions options = new MqttConnectOptions();

    @Test void existingPlainBusesWorkButCannotSilentlyIgnoreCertificates() {
        properties.setHost("local");
        properties.setPort(1883);
        assertEquals("tcp://local:1883", VlsBusTls.uri(properties));
        VlsBusTls.configure(properties, options);
        assertNull(options.getSocketFactory());
        properties.setBusCa("none");
        assertThrows(IllegalStateException.class, () -> VlsBusTls.configure(properties, options));
    }

    @Test void verifiesHostnameUsingIsolatedSslContext() {
        properties.setHost("localhost");
        properties.setPort(8883);
        properties.setBusTls(true);
        VlsBusTls.configure(properties, options);
        assertEquals("ssl://localhost:8883", VlsBusTls.uri(properties));
        assertTrue(options.getSocketFactory() instanceof SSLSocketFactory);
        assertTrue(options.isHttpsHostnameVerificationEnabled());
        assertEquals(MqttConnectOptions.MQTT_VERSION_3_1_1, options.getMqttVersion());
    }

    @Test void invalidTrustMaterialFailsClosed() {
        properties.setBusTls(true);
        properties.setBusCa("nonexistent-lab-trust.pem");
        assertThrows(IllegalStateException.class, () -> VlsBusTls.configure(properties, options));
        assertNull(options.getSocketFactory());
    }
}
