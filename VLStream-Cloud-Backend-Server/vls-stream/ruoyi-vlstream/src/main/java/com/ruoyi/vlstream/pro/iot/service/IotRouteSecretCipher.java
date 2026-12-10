package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.common.utils.EncryptUtils;
import com.ruoyi.vlstream.test.vlstream.service.LlmApiKeyCipher;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

/**
 * Encrypts sensitive route credentials (passwords, secrets) at rest and masks them in API responses.
 */
@Service
public class IotRouteSecretCipher {

    public static final String ENC_PREFIX = "ENC:";
    public static final String MASK_PLACEHOLDER = "******";
    private static final List<String> SECRET_FIELDS = Arrays.asList("password", "saslPassword", "secret");

    @Autowired(required = false)
    private LlmApiKeyCipher llmApiKeyCipher;

    @Value("${vlstream.iot.route.encryption-key:vls-pro-iot-route-key-32bytes!!!}")
    private String fallbackEncryptionKey = "vls-pro-iot-route-key-32bytes!!!";

    public String encryptSecret(String plain) {
        if (StringUtils.isBlank(plain)) {
            return "";
        }
        if (plain.startsWith(ENC_PREFIX)) {
            return plain;
        }
        if (llmApiKeyCipher != null) {
            return ENC_PREFIX + llmApiKeyCipher.encrypt(plain);
        }
        return ENC_PREFIX + EncryptUtils.encryptByAes(plain, resolveKey());
    }

    public String decryptSecret(String stored) {
        if (StringUtils.isBlank(stored)) {
            return "";
        }
        if (!stored.startsWith(ENC_PREFIX)) {
            return stored;
        }
        String cipherText = stored.substring(ENC_PREFIX.length());
        if (llmApiKeyCipher != null) {
            return llmApiKeyCipher.decrypt(cipherText);
        }
        return EncryptUtils.decryptByAes(cipherText, resolveKey());
    }

    public JSONObject prepareConfigForSave(JSONObject incoming, JSONObject existing) {
        JSONObject merged = incoming == null ? new JSONObject() : JSONUtil.parseObj(incoming.toString());
        for (String field : SECRET_FIELDS) {
            String raw = merged.getStr(field);
            if (StringUtils.isBlank(raw) || MASK_PLACEHOLDER.equals(raw.trim())) {
                String existingVal = existing == null ? null : existing.getStr(field);
                if (StringUtils.isNotBlank(existingVal)) {
                    merged.set(field, existingVal.startsWith(ENC_PREFIX) ? existingVal : encryptSecret(existingVal));
                } else {
                    merged.set(field, "");
                }
            } else {
                merged.set(field, encryptSecret(raw));
            }
            merged.remove(hasFlagKey(field));
        }
        return merged;
    }

    public String maskConfigForView(String rawConfigJson) {
        if (StringUtils.isBlank(rawConfigJson)) {
            return rawConfigJson;
        }
        try {
            JSONObject cfg = JSONUtil.parseObj(rawConfigJson);
            for (String field : SECRET_FIELDS) {
                String val = cfg.getStr(field);
                if (StringUtils.isNotBlank(val)) {
                    cfg.set(field, "");
                    cfg.set(hasFlagKey(field), true);
                }
            }
            return cfg.toString();
        } catch (Exception ignored) {
            return rawConfigJson;
        }
    }

    private String resolveKey() {
        String key = StringUtils.trimToEmpty(fallbackEncryptionKey);
        int len = key.length();
        if (len == 16 || len == 24 || len == 32) {
            return key;
        }
        return "vls-pro-iot-route-key-32bytes!!!";
    }

    private static String hasFlagKey(String field) {
        return "has" + Character.toUpperCase(field.charAt(0)) + field.substring(1);
    }
}
