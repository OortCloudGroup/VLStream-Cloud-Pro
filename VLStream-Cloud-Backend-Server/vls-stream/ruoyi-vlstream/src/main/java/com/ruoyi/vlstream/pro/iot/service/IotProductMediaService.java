package com.ruoyi.vlstream.pro.iot.service;

import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.oss.core.OssClient;
import com.ruoyi.oss.factory.OssFactory;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONUtil;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Stores device model icons/covers and IoT file blobs in MinIO/S3 (with local-dir fallback when OSS is unconfigured)
 * and resolves compact database refs ("iot-media:oss:..." / "iot-media:local:...") to HMAC-signed same-origin URLs.
 */
@Slf4j
@Service
public class IotProductMediaService {

    public static final String REF_PREFIX_OSS = "iot-media:oss:";
    public static final String REF_PREFIX_OSS_CONFIG = "iot-media:oss@";
    public static final String REF_PREFIX_LOCAL = "iot-media:local:";
    public static final String VIEW_PATH = "/vls/iot/products/media/view";
    private static final Pattern SAFE_CONFIG_KEY = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    private static final long MAX_ICON_BYTES = 2L * 1024 * 1024;
    private static final long MAX_COVER_BYTES = 5L * 1024 * 1024;
    private static final long SIGNED_URL_TTL_SECONDS = 3600L;
    private static final Pattern SAFE_OBJECT_KEY = Pattern.compile("^tenant/[a-zA-Z0-9_-]+/iot/(products|files)/[a-zA-Z0-9_./-]+$");
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    @Value("${vlstream.iot.media.local-dir:./data/iot-media}")
    private String localMediaDir = "./data/iot-media";

    @Value("${vlstream.iot.route.encryption-key:vls-pro-iot-route-key-32bytes!!!}")
    private String signingKey = "vls-pro-iot-route-key-32bytes!!!";

    void setLocalMediaDir(String localMediaDir) {
        this.localMediaDir = localMediaDir;
    }

    void setSigningKey(String signingKey) {
        this.signingKey = signingKey;
    }

    public Map<String, Object> uploadProductMedia(String rawType, MultipartFile file) {
        String tenantId = ProAuthContext.requireTenantId();
        String type = StringUtils.lowerCase(StringUtils.trimToEmpty(rawType), Locale.ROOT);
        if (!"icon".equals(type) && !"cover".equals(type)) {
            throw new ServiceException("媒体类型仅支持 icon 或 cover", 400);
        }
        if (file == null || file.isEmpty()) {
            throw new ServiceException("请选择要上传的图片文件", 400);
        }
        long maxBytes = "icon".equals(type) ? MAX_ICON_BYTES : MAX_COVER_BYTES;
        if (file.getSize() > maxBytes) {
            throw new ServiceException("icon".equals(type) ? "图标图片不能超过 2MB" : "介绍图不能超过 5MB", 400);
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new ServiceException("读取上传图片失败", 400);
        }
        if (bytes.length > maxBytes) {
            throw new ServiceException("icon".equals(type) ? "图标图片不能超过 2MB" : "介绍图不能超过 5MB", 400);
        }
        ImageFormat format = detectImageFormat(file.getOriginalFilename(), bytes);
        if (format == null) {
            throw new ServiceException("仅支持有效的 PNG、JPG/JPEG 或 WEBP 图片文件", 400);
        }
        String objectKey = "tenant/" + sanitizeSegment(tenantId) + "/iot/products/" + type + "/"
                + UUID.randomUUID().toString().replace("-", "") + "." + format.ext;
        StoredBlob blob = storeBytes(objectKey, bytes, format.contentType);

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("storageRef", blob.storageRef);
        result.put("previewUrl", resolveDisplayUrl(blob.storageRef));
        result.put("storageBackend", blob.backend);
        result.put("objectKey", blob.objectKey);
        result.put("contentType", format.contentType);
        result.put("sizeBytes", (long) bytes.length);
        return result;
    }

    public StoredBlob storeBytes(String objectKey, byte[] bytes, String contentType) {
        return storeBytesWithConfigKey(null, objectKey, bytes, contentType);
    }

    public StoredBlob storeBytesWithConfigKey(String ossConfigKey, String objectKey, byte[] bytes, String contentType) {
        validateObjectKey(objectKey);
        String cleanKey = StringUtils.trimToNull(ossConfigKey);
        try {
            OssClient oss = cleanKey == null ? resolveOssClient() : resolveOssClient(cleanKey);
            if (oss != null) {
                oss.upload(bytes, objectKey, contentType);
                String ref = (cleanKey != null && !"default".equalsIgnoreCase(cleanKey))
                        ? buildConfigOssRef(cleanKey, objectKey)
                        : (REF_PREFIX_OSS + objectKey);
                return new StoredBlob(ref, "OSS", objectKey);
            }
        } catch (RuntimeException ex) {
            log.warn("OSS unavailable for IoT media upload (configKey={}), falling back to local storage: key={}, err={}",
                    cleanKey, objectKey, ex.getMessage());
        }
        writeLocal(objectKey, bytes);
        return new StoredBlob(REF_PREFIX_LOCAL + objectKey, "LOCAL_FS", objectKey);
    }

    public void deleteStoredRefBestEffort(String storageRef) {
        if (StringUtils.isBlank(storageRef)) {
            return;
        }
        try {
            if (storageRef.startsWith(REF_PREFIX_OSS_CONFIG)) {
                OssRef parsed = parseConfigOssRef(storageRef);
                validateObjectKey(parsed.objectKey);
                OssClient oss = resolveOssClient(parsed.configKey);
                if (oss != null) {
                    oss.delete(parsed.objectKey);
                }
            } else if (storageRef.startsWith(REF_PREFIX_OSS)) {
                String key = storageRef.substring(REF_PREFIX_OSS.length());
                validateObjectKey(key);
                OssClient oss = resolveOssClient();
                if (oss != null) {
                    oss.delete(key);
                }
            } else if (storageRef.startsWith(REF_PREFIX_LOCAL)) {
                String key = storageRef.substring(REF_PREFIX_LOCAL.length());
                Path file = resolveSafeLocalFile(key);
                Files.deleteIfExists(file);
            }
        } catch (Exception ex) {
            log.warn("Best-effort IoT media delete failed: ref={}, err={}", storageRef, ex.getMessage());
        }
    }

    public String resolveDisplayUrl(String rawRef) {
        if (StringUtils.isBlank(rawRef)) {
            return rawRef;
        }
        String trimmed = rawRef.trim();
        if (trimmed.startsWith(REF_PREFIX_OSS) || trimmed.startsWith(REF_PREFIX_OSS_CONFIG) || trimmed.startsWith(REF_PREFIX_LOCAL)) {
            return buildSignedUrl(trimmed);
        }
        return trimmed;
    }

    public String normalizeIncomingMediaRef(String rawUrlOrRef) {
        if (StringUtils.isBlank(rawUrlOrRef)) {
            return rawUrlOrRef;
        }
        String trimmed = rawUrlOrRef.trim();
        if (trimmed.startsWith(REF_PREFIX_OSS) || trimmed.startsWith(REF_PREFIX_OSS_CONFIG) || trimmed.startsWith(REF_PREFIX_LOCAL)) {
            return trimmed;
        }
        int idx = trimmed.indexOf(VIEW_PATH + "?");
        if (idx >= 0) {
            String query = trimmed.substring(idx + VIEW_PATH.length() + 1);
            for (String pair : query.split("&")) {
                int eq = pair.indexOf('=');
                if (eq > 0 && "ref".equals(pair.substring(0, eq))) {
                    try {
                        String decoded = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8.name());
                        if (decoded.startsWith(REF_PREFIX_OSS) || decoded.startsWith(REF_PREFIX_LOCAL)) {
                            return decoded;
                        }
                    } catch (Exception ignored) {
                        return trimmed;
                    }
                }
            }
        }
        return trimmed;
    }

    public String normalizeIncomingCoverImagesJson(String rawJson) {
        if (StringUtils.isBlank(rawJson)) {
            return rawJson;
        }
        try {
            JSONArray arr = JSONUtil.parseArray(rawJson);
            JSONArray out = new JSONArray();
            for (int i = 0; i < arr.size(); i++) {
                String item = arr.getStr(i);
                if (StringUtils.isNotBlank(item)) {
                    out.add(normalizeIncomingMediaRef(item));
                }
            }
            return out.toString();
        } catch (Exception ignored) {
            return rawJson;
        }
    }

    public IotProduct resolveProductViewUrls(IotProduct source) {
        if (source == null) {
            return null;
        }
        source.setIconUrl(resolveDisplayUrl(source.getIconUrl()));
        if (StringUtils.isNotBlank(source.getCoverImagesJson())) {
            try {
                JSONArray arr = JSONUtil.parseArray(source.getCoverImagesJson());
                JSONArray out = new JSONArray();
                for (int i = 0; i < arr.size(); i++) {
                    String item = arr.getStr(i);
                    if (StringUtils.isNotBlank(item)) {
                        out.add(resolveDisplayUrl(item));
                    }
                }
                source.setCoverImagesJson(out.toString());
            } catch (Exception ignored) {
                // leave malformed legacy content untouched
            }
        }
        return source;
    }

    public MediaPayload loadSignedMedia(String ref, long exp, String sig) {
        if (StringUtils.isAnyBlank(ref, sig)) {
            throw new ServiceException("缺少媒体签名参数", 400);
        }
        long now = Instant.now().getEpochSecond();
        if (exp < now) {
            throw new ServiceException("媒体访问链接已过期", 403);
        }
        String expected = sign(ref, exp);
        if (!MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII),
                sig.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII))) {
            throw new ServiceException("媒体签名无效", 403);
        }
        byte[] bytes;
        String key;
        if (ref.startsWith(REF_PREFIX_OSS_CONFIG)) {
            OssRef parsed = parseConfigOssRef(ref);
            key = parsed.objectKey;
            validateObjectKey(key);
            OssClient oss = resolveOssClient(parsed.configKey);
            if (oss == null) {
                throw new ServiceException("对象存储服务未配置: " + parsed.configKey, 503);
            }
            try (InputStream is = oss.getObjectContent(key)) {
                bytes = readAllBytes(is);
            } catch (Exception ex) {
                throw new ServiceException("读取对象存储文件失败", 404);
            }
        } else if (ref.startsWith(REF_PREFIX_OSS)) {
            key = ref.substring(REF_PREFIX_OSS.length());
            validateObjectKey(key);
            OssClient oss = resolveOssClient();
            if (oss == null) {
                throw new ServiceException("对象存储服务未配置", 503);
            }
            try (InputStream is = oss.getObjectContent(key)) {
                bytes = readAllBytes(is);
            } catch (Exception ex) {
                throw new ServiceException("读取对象存储文件失败", 404);
            }
        } else if (ref.startsWith(REF_PREFIX_LOCAL)) {
            key = ref.substring(REF_PREFIX_LOCAL.length());
            Path file = resolveSafeLocalFile(key);
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || !Files.isReadable(file)) {
                throw new ServiceException("媒体文件不存在", 404);
            }
            try {
                bytes = Files.readAllBytes(file);
            } catch (IOException ex) {
                throw new ServiceException("读取媒体文件失败", 500);
            }
        } else {
            throw new ServiceException("非法媒体引用", 400);
        }
        String fileName = key.contains("/") ? key.substring(key.lastIndexOf('/') + 1) : key;
        return new MediaPayload(bytes, guessContentType(fileName), fileName);
    }

    protected OssClient resolveOssClient() {
        return OssFactory.instance();
    }

    protected OssClient resolveOssClient(String configKey) {
        if (StringUtils.isBlank(configKey) || "default".equalsIgnoreCase(configKey.trim())) {
            return resolveOssClient();
        }
        return OssFactory.instance(configKey.trim());
    }

    public static String buildConfigOssRef(String configKey, String objectKey) {
        String key = StringUtils.trimToEmpty(configKey);
        if (key.isEmpty() || "default".equalsIgnoreCase(key)) {
            return REF_PREFIX_OSS + objectKey;
        }
        if (!SAFE_CONFIG_KEY.matcher(key).matches()) {
            throw new ServiceException("非法对象存储配置标识", 400);
        }
        return REF_PREFIX_OSS_CONFIG + key + ":" + objectKey;
    }

    public static boolean isManagedStorageRef(String ref) {
        return StringUtils.isNotBlank(ref)
                && (ref.startsWith(REF_PREFIX_OSS) || ref.startsWith(REF_PREFIX_OSS_CONFIG) || ref.startsWith(REF_PREFIX_LOCAL));
    }

    private static OssRef parseConfigOssRef(String ref) {
        String body = ref.substring(REF_PREFIX_OSS_CONFIG.length());
        int colon = body.indexOf(':');
        if (colon <= 0 || colon >= body.length() - 1) {
            throw new ServiceException("非法对象存储引用", 400);
        }
        String cfgKey = body.substring(0, colon);
        String objKey = body.substring(colon + 1);
        if (!SAFE_CONFIG_KEY.matcher(cfgKey).matches()) {
            throw new ServiceException("非法对象存储配置标识", 400);
        }
        return new OssRef(cfgKey, objKey);
    }

    public String signPayload(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            char[] out = new char[digest.length * 2];
            for (int i = 0; i < digest.length; i++) {
                int v = digest[i] & 0xFF;
                out[i * 2] = HEX[v >>> 4];
                out[i * 2 + 1] = HEX[v & 0x0F];
            }
            return new String(out);
        } catch (Exception ex) {
            throw new IllegalStateException("HMAC signing failed", ex);
        }
    }

    public boolean verifySignature(String data, String sig) {
        if (StringUtils.isAnyBlank(data, sig)) {
            return false;
        }
        String expected = signPayload(data);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII),
                sig.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
    }

    private String buildSignedUrl(String ref) {
        long exp = Instant.now().getEpochSecond() + SIGNED_URL_TTL_SECONDS;
        String sig = sign(ref, exp);
        try {
            return VIEW_PATH + "?ref=" + URLEncoder.encode(ref, StandardCharsets.UTF_8.name())
                    + "&exp=" + exp + "&sig=" + sig;
        } catch (Exception ex) {
            throw new ServiceException("生成媒体访问地址失败", 500);
        }
    }

    private String sign(String ref, long exp) {
        return signPayload(ref + "\n" + exp);
    }

    private static final class OssRef {
        final String configKey;
        final String objectKey;
        OssRef(String configKey, String objectKey) {
            this.configKey = configKey;
            this.objectKey = objectKey;
        }
    }

    private void writeLocal(String objectKey, byte[] bytes) {
        Path file = resolveSafeLocalFile(objectKey);
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, bytes);
        } catch (IOException ex) {
            throw new ServiceException("本地媒体文件写入失败", 500);
        }
    }

    private Path resolveSafeLocalFile(String objectKey) {
        validateObjectKey(objectKey);
        Path root = Paths.get(localMediaDir).toAbsolutePath().normalize();
        Path target = root.resolve(objectKey).normalize();
        if (!target.startsWith(root)) {
            throw new ServiceException("非法媒体路径", 400);
        }
        return target;
    }

    public static void validateObjectKey(String key) {
        if (StringUtils.isBlank(key) || key.contains("..") || key.contains("\\") || !SAFE_OBJECT_KEY.matcher(key).matches()) {
            throw new ServiceException("非法对象存储路径", 400);
        }
    }

    private static String sanitizeSegment(String value) {
        String cleaned = StringUtils.defaultIfBlank(value, "default").replaceAll("[^a-zA-Z0-9_-]", "_");
        return cleaned.length() > 48 ? cleaned.substring(0, 48) : cleaned;
    }

    private static ImageFormat detectImageFormat(String originalName, byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            return null;
        }
        String ext = "";
        if (originalName != null && originalName.contains(".")) {
            ext = originalName.substring(originalName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        }
        if ("png".equals(ext) && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return new ImageFormat("png", "image/png");
        }
        if (("jpg".equals(ext) || "jpeg".equals(ext)) && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return new ImageFormat("jpg", "image/jpeg");
        }
        if ("webp".equals(ext) && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return new ImageFormat("webp", "image/webp");
        }
        return null;
    }

    private static String guessContentType(String fileName) {
        String lower = StringUtils.lowerCase(fileName, Locale.ROOT);
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".json")) return "application/json; charset=UTF-8";
        if (lower.endsWith(".csv")) return "text/csv; charset=UTF-8";
        if (lower.endsWith(".txt") || lower.endsWith(".log")) return "text/plain; charset=UTF-8";
        if (lower.endsWith(".pdf")) return "application/pdf";
        return "application/octet-stream";
    }

    private static byte[] readAllBytes(InputStream is) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int read;
        while ((read = is.read(buf)) != -1) {
            out.write(buf, 0, read);
        }
        return out.toByteArray();
    }

    private static final class ImageFormat {
        final String ext;
        final String contentType;
        ImageFormat(String ext, String contentType) {
            this.ext = ext;
            this.contentType = contentType;
        }
    }

    @Data
    public static class StoredBlob {
        private final String storageRef;
        private final String backend;
        private final String objectKey;
    }

    @Data
    public static class MediaPayload {
        private final byte[] bytes;
        private final String contentType;
        private final String fileName;
    }
}
