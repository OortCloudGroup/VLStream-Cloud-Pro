package com.ruoyi.vlstream.pro.iot.openapi;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

final class OpenApiSignature {
    static final String KEY = "X-Vls-App-Key", TIME = "X-Vls-Timestamp", NONCE = "X-Vls-Nonce", SIGN = "X-Vls-Signature";
    static final byte[] EMPTY = new byte[0];
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    static String randomHex(int size) {
        byte[] bytes = new byte[size];
        RANDOM.nextBytes(bytes);
        return hex(bytes);
    }

    static String sign(String secret, String method, String path, String timestamp, String nonce, byte[] body) {
        try {
            String digest = hex(MessageDigest.getInstance("SHA-256").digest(body));
            String canonical = String.join("\n", method, path, timestamp, nonce, digest);
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return hex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC unavailable", ex);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(HEX[(value & 255) >>> 4]).append(HEX[value & 15]);
        return result.toString();
    }
}
