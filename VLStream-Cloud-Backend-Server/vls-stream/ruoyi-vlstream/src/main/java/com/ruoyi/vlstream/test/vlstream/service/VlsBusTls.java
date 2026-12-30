package com.ruoyi.vlstream.test.vlstream.service;

import com.ruoyi.vlstream.test.vlstream.config.VlsMqttProperties;
import org.apache.commons.lang3.StringUtils;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;

import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Arrays;

/** Device bus only. Never change process-wide JSSE defaults or fall back to plaintext. */
final class VlsBusTls {
    private VlsBusTls() {}

    static String uri(VlsMqttProperties properties) {
        return (properties.isBusTls() ? "ssl://" : "tcp://") + properties.getHost() + ":" + properties.getPort();
    }

    static void configure(VlsMqttProperties properties, MqttConnectOptions options) {
        if (!properties.isBusTls()) {
            if (StringUtils.isNotBlank(properties.getBusKeyStore()) || StringUtils.isNotBlank(properties.getBusCa())) {
                throw new IllegalStateException("MQTT bus TLS is required for certificate settings");
            }
            return;
        }
        try {
            TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            KeyStore roots = null;
            if (StringUtils.isNotBlank(properties.getBusCa())) {
                roots = KeyStore.getInstance(KeyStore.getDefaultType());
                roots.load(null, null);
                try (InputStream in = Files.newInputStream(Paths.get(properties.getBusCa()))) {
                    for (Certificate ca : CertificateFactory.getInstance("X.509").generateCertificates(in)) {
                        roots.setCertificateEntry("ca-" + roots.size(), ca);
                    }
                }
                if (roots.size() == 0) throw new IllegalArgumentException("No trust anchors");
            }
            trust.init(roots);
            KeyManager[] keys = null;
            if (StringUtils.isNotBlank(properties.getBusKeyStore())) {
                KeyManagerFactory factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
                KeyStore store = KeyStore.getInstance("PKCS12");
                char[] pass = properties.getBusKeyStorePassword().toCharArray();
                try (InputStream in = Files.newInputStream(Paths.get(properties.getBusKeyStore()))) {
                    store.load(in, pass);
                    factory.init(store, pass);
                    keys = factory.getKeyManagers();
                } finally {
                    Arrays.fill(pass, '\0');
                }
            }
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(keys, trust.getTrustManagers(), null);
            options.setSocketFactory(context.getSocketFactory());
            options.setHttpsHostnameVerificationEnabled(true);
            options.setMqttVersion(MqttConnectOptions.MQTT_VERSION_3_1_1);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to configure MQTT bus TLS", ex);
        }
    }
}
