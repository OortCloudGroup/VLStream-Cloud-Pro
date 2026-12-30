package com.ruoyi.vlstream.pro.iot.service;

import com.ruoyi.vlstream.pro.iot.observation.ObservationBindings;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceFileRecord;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceFileRecordMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Real file channel upload, SHA-256 integrity validation, and ledger management for device models.
 */
@Service
@RequiredArgsConstructor
public class IotDeviceFileService {
    @org.springframework.beans.factory.annotation.Autowired
    private ObservationBindings observations;


    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final int DEFAULT_MAX_MB = 50;
    private static final int HARD_MAX_MB = 100;

    private final IotDeviceFileRecordMapper fileRecordMapper;
    private final IotProductService productService;
    private final IotDeviceService deviceService;
    private final IotProductMediaService mediaService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper routeRuleMapper;

    void setRouteRuleMapper(com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper routeRuleMapper) {
        this.routeRuleMapper = routeRuleMapper;
    }

    private String resolvePreferredOssConfigKey(String tenantId, String productId) {
        if (routeRuleMapper == null) return null;
        try {
            com.ruoyi.vlstream.pro.iot.entity.IotRouteRule route = routeRuleMapper.selectOne(
                    new LambdaQueryWrapper<com.ruoyi.vlstream.pro.iot.entity.IotRouteRule>()
                            .eq(com.ruoyi.vlstream.pro.iot.entity.IotRouteRule::getTenantId, tenantId)
                            .eq(com.ruoyi.vlstream.pro.iot.entity.IotRouteRule::getProductId, productId)
                            .eq(com.ruoyi.vlstream.pro.iot.entity.IotRouteRule::getRouteType, "OSS_FILE")
                            .eq(com.ruoyi.vlstream.pro.iot.entity.IotRouteRule::getEnabled, 1)
                            .eq(com.ruoyi.vlstream.pro.iot.entity.IotRouteRule::getDelFlag, "0")
                            .orderByDesc(com.ruoyi.vlstream.pro.iot.entity.IotRouteRule::getUpdateTime)
                            .last("LIMIT 1"));
            if (route == null || StringUtils.isBlank(route.getConfigJson())) return null;
            return StringUtils.trimToNull(JSONUtil.parseObj(route.getConfigJson()).getStr("ossConfigKey"));
        } catch (Exception ignored) {
            return null;
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadOrValidate(String productId,
                                                MultipartFile file,
                                                String deviceId,
                                                boolean validateOnly,
                                                Integer maxSizeMb,
                                                String allowedExtensions) {
        return uploadOrValidate(productId, file, deviceId, validateOnly, maxSizeMb, allowedExtensions, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadOrValidate(String productId,
                                                MultipartFile file,
                                                String deviceId,
                                                boolean validateOnly,
                                                Integer maxSizeMb,
                                                String allowedExtensions,
                                                String expectedSha256) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        String cleanDeviceId = StringUtils.trimToNull(deviceId);
        if (cleanDeviceId != null) {
            IotDevice device = deviceService.requireOwnedDevice(cleanDeviceId, tenantId);
            if (observations != null) observations.requireMedia(cleanDeviceId, device.getParentGatewayDeviceId());
            if (!productId.equals(device.getProductId())) {
                throw new ServiceException("所选设备不属于当前设备模型", 400);
            }
        }
        return processFileBytes(tenantId, productId, cleanDeviceId, file, validateOnly, maxSizeMb, allowedExtensions,
                expectedSha256, ProAuthContext.currentUsername());
    }

    public Map<String, Object> issueSignedUploadToken(String productId,
                                                      String deviceId,
                                                      Integer maxSizeMb,
                                                      String allowedExtensions,
                                                      Integer ttlSeconds) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        String cleanDeviceId = StringUtils.trimToNull(deviceId);
        if (cleanDeviceId != null) {
            IotDevice device = deviceService.requireOwnedDevice(cleanDeviceId, tenantId);
            if (observations != null) observations.requireMedia(cleanDeviceId, device.getParentGatewayDeviceId());
            if (!productId.equals(device.getProductId())) {
                throw new ServiceException("所选设备不属于当前设备模型", 400);
            }
        }
        int effectiveMaxMb = maxSizeMb == null ? DEFAULT_MAX_MB : Math.max(1, Math.min(maxSizeMb, HARD_MAX_MB));
        int effectiveTtl = ttlSeconds == null ? 900 : Math.max(60, Math.min(ttlSeconds, 86400));
        long exp = Instant.now().getEpochSecond() + effectiveTtl;
        String cleanExts = StringUtils.trimToEmpty(allowedExtensions);

        JSONObject payload = new JSONObject();
        payload.set("t", tenantId);
        payload.set("p", productId);
        payload.set("d", cleanDeviceId == null ? "" : cleanDeviceId);
        payload.set("m", effectiveMaxMb);
        payload.set("e", cleanExts);
        payload.set("x", exp);
        String token = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.toString().getBytes(StandardCharsets.UTF_8));
        String sig = mediaService.signPayload("signed-upload\n" + token);
        String uploadPath;
        try {
            uploadPath = "/vls/iot/files/signed-upload?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8.name())
                    + "&sig=" + URLEncoder.encode(sig, StandardCharsets.UTF_8.name());
        } catch (Exception ex) {
            throw new ServiceException("生成签名上传链接失败", 500);
        }
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("uploadPath", uploadPath);
        result.put("token", token);
        result.put("sig", sig);
        result.put("expiresAt", Instant.ofEpochSecond(exp).toString());
        result.put("ttlSeconds", effectiveTtl);
        result.put("maxSizeMb", effectiveMaxMb);
        result.put("allowedExtensions", cleanExts);
        result.put("deviceId", cleanDeviceId);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> handleSignedUpload(String token,
                                                  String sig,
                                                  MultipartFile file,
                                                  String expectedSha256) {
        if (StringUtils.isAnyBlank(token, sig)) {
            throw new ServiceException("缺少签名上传令牌", 400);
        }
        if (!mediaService.verifySignature("signed-upload\n" + token, sig)) {
            throw new ServiceException("签名上传令牌无效", 403);
        }
        JSONObject payload;
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8);
            payload = JSONUtil.parseObj(decoded);
        } catch (Exception ex) {
            throw new ServiceException("签名上传令牌解析失败", 400);
        }
        long exp = payload.getLong("x", 0L);
        if (exp < Instant.now().getEpochSecond()) {
            throw new ServiceException("签名上传链接已过期，请重新签发", 403);
        }
        String tenantId = payload.getStr("t");
        String productId = payload.getStr("p");
        String deviceId = StringUtils.trimToNull(payload.getStr("d"));
        int maxSizeMb = payload.getInt("m", DEFAULT_MAX_MB);
        String allowedExts = payload.getStr("e");
        if (StringUtils.isAnyBlank(tenantId, productId)) {
            throw new ServiceException("签名上传令牌缺少租户或模型信息", 400);
        }
        String prevTenant = TenantContextHolder.getTenantId();
        TenantContextHolder.setTenantId(tenantId);
        try {
            productService.requireOwnedProduct(productId, tenantId);
            if (deviceId != null) {
                IotDevice dev = deviceService.requireOwnedDevice(deviceId, tenantId);
                if (observations != null) observations.requireMedia(deviceId, dev.getParentGatewayDeviceId());
                if (!productId.equals(dev.getProductId())) {
                    throw new ServiceException("令牌关联设备与模型不匹配", 403);
                }
            }
            return processFileBytes(tenantId, productId, deviceId, file, false, maxSizeMb, allowedExts,
                    expectedSha256, "signed-upload");
        } finally {
            if (StringUtils.isBlank(prevTenant)) {
                TenantContextHolder.clear();
            } else {
                TenantContextHolder.setTenantId(prevTenant);
            }
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> ingestMqttAttachmentScoped(String tenantId,
                                                          String productId,
                                                          String deviceId,
                                                          String eventIdentifier,
                                                          String fileName,
                                                          String contentType,
                                                          String base64Data,
                                                          String expectedSha256) {
        if (StringUtils.isAnyBlank(tenantId, productId, deviceId, base64Data)) {
            throw new ServiceException("MQTT 附件上报缺少租户、模型、设备或 base64 内容", 400);
        }
        if (observations != null && !observations.getCameras().isEmpty()) {
            observations.requireMedia(deviceId, deviceService.requireOwnedDevice(deviceId, tenantId).getParentGatewayDeviceId());
        }
        String cleanBase64 = base64Data.trim();
        int commaIdx = cleanBase64.indexOf(',');
        if (cleanBase64.startsWith("data:") && commaIdx > 0) {
            cleanBase64 = cleanBase64.substring(commaIdx + 1).trim();
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(cleanBase64);
        } catch (IllegalArgumentException ex) {
            throw new ServiceException("MQTT 附件内容不是合法的 Base64 编码", 400);
        }
        if (bytes.length == 0) {
            throw new ServiceException("MQTT 附件内容不能为空", 400);
        }
        if (bytes.length > 10 * 1024 * 1024) {
            throw new ServiceException("MQTT 事件附件单文件不能超过 10MB", 400);
        }
        String sha256 = sha256Hex(bytes);
        String cleanExpected = StringUtils.trimToNull(expectedSha256);
        if (cleanExpected != null && !sha256.equalsIgnoreCase(cleanExpected)) {
            throw new ServiceException("MQTT 附件 SHA-256 校验不匹配（期望: " + cleanExpected + "，实际: " + sha256 + "）", 400);
        }
        String safeName = sanitizeFileName(fileName);
        String ext = extractExtension(safeName);
        String effectiveContentType = StringUtils.left(
                StringUtils.defaultIfBlank(contentType, ext.equals("png") ? "image/png" : (ext.equals("jpg") || ext.equals("jpeg") ? "image/jpeg" : "application/octet-stream")),
                128);
        String objectKey = "tenant/" + sanitizeSegment(tenantId) + "/iot/files/"
                + sanitizeSegment(productId) + "/" + UUID.randomUUID().toString().replace("-", "")
                + (ext.isEmpty() ? ".bin" : "." + ext);
        String preferredConfigKey = resolvePreferredOssConfigKey(tenantId, productId);
        IotProductMediaService.StoredBlob blob = preferredConfigKey == null
                ? mediaService.storeBytes(objectKey, bytes, effectiveContentType)
                : mediaService.storeBytesWithConfigKey(preferredConfigKey, objectKey, bytes, effectiveContentType);
        IotDeviceFileRecord record = new IotDeviceFileRecord();
        record.setId(UUID.randomUUID().toString());
        record.setTenantId(tenantId);
        record.setProductId(productId);
        record.setDeviceId(deviceId);
        record.setFileName(safeName);
        record.setContentType(effectiveContentType);
        record.setSizeBytes((long) bytes.length);
        record.setSha256(sha256);
        record.setValidateOnly(0);
        record.setStorageBackend(blob.getBackend());
        record.setObjectKey(blob.getStorageRef());
        record.setStatus("STORED");
        record.setCreateBy("mqtt-event:" + StringUtils.left(StringUtils.defaultIfBlank(eventIdentifier, "file.report"), 48));
        record.setCreateTime(new Date());
        record.setDelFlag("0");
        fileRecordMapper.insert(record);
        return toView(record);
    }

    private Map<String, Object> processFileBytes(String tenantId,
                                                 String productId,
                                                 String cleanDeviceId,
                                                 MultipartFile file,
                                                 boolean validateOnly,
                                                 Integer maxSizeMb,
                                                 String allowedExtensions,
                                                 String expectedSha256,
                                                 String actor) {
        if (file == null || file.isEmpty()) {
            throw new ServiceException("请选择要上传或校验的文件", 400);
        }
        int effectiveMaxMb = maxSizeMb == null ? DEFAULT_MAX_MB : Math.max(1, Math.min(maxSizeMb, HARD_MAX_MB));
        long maxBytes = effectiveMaxMb * 1024L * 1024L;
        if (file.getSize() > maxBytes) {
            throw new ServiceException("文件超过大小上限（" + effectiveMaxMb + "MB）", 400);
        }

        String safeName = sanitizeFileName(file.getOriginalFilename());
        Set<String> allowedExts = parseExtensions(allowedExtensions);
        String ext = extractExtension(safeName);
        if (!allowedExts.isEmpty() && !allowedExts.contains(ext)) {
            throw new ServiceException("文件扩展名不允许（当前仅允许：" + String.join(", ", allowedExts) + "）", 400);
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new ServiceException("读取文件内容失败", 400);
        }
        if (bytes.length > maxBytes) {
            throw new ServiceException("文件超过大小上限（" + effectiveMaxMb + "MB）", 400);
        }

        String sha256 = sha256Hex(bytes);
        String cleanExpected = StringUtils.trimToNull(expectedSha256);
        Boolean checksumMatched = cleanExpected == null ? null : Boolean.valueOf(sha256.equalsIgnoreCase(cleanExpected));
        String contentType = StringUtils.defaultIfBlank(file.getContentType(), "application/octet-stream");
        Date now = new Date();

        if (validateOnly) {
            // Pure checksum verification: zero storage write and zero ledger pollution.
            Map<String, Object> result = new LinkedHashMap<String, Object>();
            result.put("productId", productId);
            result.put("deviceId", cleanDeviceId);
            result.put("fileName", safeName);
            result.put("contentType", StringUtils.left(contentType, 128));
            result.put("sizeBytes", (long) bytes.length);
            result.put("sha256", sha256);
            if (cleanExpected != null) {
                result.put("expectedSha256", cleanExpected.toLowerCase(Locale.ROOT));
                result.put("checksumMatched", checksumMatched);
            }
            result.put("validateOnly", true);
            result.put("persisted", false);
            result.put("status", Boolean.FALSE.equals(checksumMatched) ? "MISMATCH" : "VALIDATED");
            result.put("checkedAt", now);
            return result;
        }
        if (Boolean.FALSE.equals(checksumMatched)) {
            throw new ServiceException("文件 SHA-256 校验不匹配，已拒绝入库", 400);
        }

        IotDeviceFileRecord record = new IotDeviceFileRecord();
        record.setId(UUID.randomUUID().toString());
        record.setTenantId(tenantId);
        record.setProductId(productId);
        record.setDeviceId(cleanDeviceId);
        record.setFileName(safeName);
        record.setContentType(StringUtils.left(contentType, 128));
        record.setSizeBytes((long) bytes.length);
        record.setSha256(sha256);
        record.setValidateOnly(0);
        record.setCreateBy(actor);
        record.setCreateTime(now);
        record.setDelFlag("0");

        String objectKey = "tenant/" + sanitizeSegment(tenantId) + "/iot/files/"
                + sanitizeSegment(productId) + "/" + UUID.randomUUID().toString().replace("-", "")
                + (ext.isEmpty() ? ".bin" : "." + ext);
        String preferredConfigKey = resolvePreferredOssConfigKey(tenantId, productId);
        IotProductMediaService.StoredBlob blob = preferredConfigKey == null
                ? mediaService.storeBytes(objectKey, bytes, record.getContentType())
                : mediaService.storeBytesWithConfigKey(preferredConfigKey, objectKey, bytes, record.getContentType());
        record.setStorageBackend(blob.getBackend());
        record.setObjectKey(blob.getStorageRef());
        record.setStatus("STORED");
        fileRecordMapper.insert(record);
        Map<String, Object> view = toView(record);
        if (checksumMatched != null) {
            view.put("checksumMatched", checksumMatched);
        }
        return view;
    }

    public List<Map<String, Object>> listFiles(String productId, String deviceId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        LambdaQueryWrapper<IotDeviceFileRecord> query = new LambdaQueryWrapper<IotDeviceFileRecord>()
                .eq(IotDeviceFileRecord::getTenantId, tenantId)
                .eq(IotDeviceFileRecord::getProductId, productId)
                .eq(IotDeviceFileRecord::getDelFlag, "0");
        if (StringUtils.isNotBlank(deviceId)) {
            query.eq(IotDeviceFileRecord::getDeviceId, deviceId.trim());
        }
        query.orderByDesc(IotDeviceFileRecord::getCreateTime).last("LIMIT 100");
        List<IotDeviceFileRecord> rows = fileRecordMapper.selectList(query);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> views = new ArrayList<Map<String, Object>>(rows.size());
        for (IotDeviceFileRecord row : rows) {
            views.add(toView(row));
        }
        return views;
    }

    public Map<String, Object> listFilesPage(String productId, String deviceId, int pageNum, int pageSize) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        int safePage = Math.max(1, pageNum);
        int safeSize = Math.max(1, Math.min(pageSize, 100));
        int offset = (safePage - 1) * safeSize;

        LambdaQueryWrapper<IotDeviceFileRecord> countQuery = new LambdaQueryWrapper<IotDeviceFileRecord>()
                .eq(IotDeviceFileRecord::getTenantId, tenantId)
                .eq(IotDeviceFileRecord::getProductId, productId)
                .eq(IotDeviceFileRecord::getValidateOnly, 0)
                .eq(IotDeviceFileRecord::getDelFlag, "0");
        if (StringUtils.isNotBlank(deviceId)) {
            countQuery.eq(IotDeviceFileRecord::getDeviceId, deviceId.trim());
        }
        Long totalCount = fileRecordMapper.selectCount(countQuery);
        long total = totalCount == null ? 0L : totalCount;

        List<Map<String, Object>> views;
        if (total == 0L || offset >= total) {
            views = Collections.emptyList();
        } else {
            LambdaQueryWrapper<IotDeviceFileRecord> pageQuery = new LambdaQueryWrapper<IotDeviceFileRecord>()
                    .eq(IotDeviceFileRecord::getTenantId, tenantId)
                    .eq(IotDeviceFileRecord::getProductId, productId)
                    .eq(IotDeviceFileRecord::getValidateOnly, 0)
                    .eq(IotDeviceFileRecord::getDelFlag, "0");
            if (StringUtils.isNotBlank(deviceId)) {
                pageQuery.eq(IotDeviceFileRecord::getDeviceId, deviceId.trim());
            }
            pageQuery.orderByDesc(IotDeviceFileRecord::getCreateTime).last("LIMIT " + offset + ", " + safeSize);
            List<IotDeviceFileRecord> rows = fileRecordMapper.selectList(pageQuery);
            views = new ArrayList<Map<String, Object>>(rows == null ? 0 : rows.size());
            if (rows != null) {
                for (IotDeviceFileRecord row : rows) {
                    views.add(toView(row));
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("rows", views);
        result.put("total", total);
        result.put("pageNum", safePage);
        result.put("pageSize", safeSize);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteFile(String productId, String fileId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        IotDeviceFileRecord existing = fileRecordMapper.selectOne(new LambdaQueryWrapper<IotDeviceFileRecord>()
                .eq(IotDeviceFileRecord::getId, fileId)
                .eq(IotDeviceFileRecord::getTenantId, tenantId)
                .eq(IotDeviceFileRecord::getProductId, productId)
                .eq(IotDeviceFileRecord::getDelFlag, "0"));
        if (existing == null) {
            throw new ServiceException("文件记录不存在", 404);
        }
        if (IotProductMediaService.isManagedStorageRef(existing.getObjectKey())) {
            mediaService.deleteStoredRefBestEffort(existing.getObjectKey());
        }
        fileRecordMapper.deleteById(existing.getId());
    }

    private Map<String, Object> toView(IotDeviceFileRecord row) {
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("id", row.getId());
        view.put("productId", row.getProductId());
        view.put("deviceId", row.getDeviceId());
        view.put("fileName", row.getFileName());
        view.put("contentType", row.getContentType());
        view.put("sizeBytes", row.getSizeBytes());
        view.put("sha256", row.getSha256());
        view.put("storageBackend", row.getStorageBackend());
        view.put("objectKey", row.getObjectKey());
        view.put("validateOnly", Integer.valueOf(1).equals(row.getValidateOnly()));
        view.put("status", row.getStatus());
        view.put("errorMessage", row.getErrorMessage());
        view.put("createBy", row.getCreateBy());
        view.put("createTime", row.getCreateTime());
        String key = row.getObjectKey();
        if (IotProductMediaService.isManagedStorageRef(key)) {
            view.put("downloadUrl", mediaService.resolveDisplayUrl(key));
        } else {
            view.put("downloadUrl", null);
        }
        return view;
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(bytes);
            char[] out = new char[digest.length * 2];
            for (int i = 0; i < digest.length; i++) {
                int v = digest[i] & 0xFF;
                out[i * 2] = HEX[v >>> 4];
                out[i * 2 + 1] = HEX[v & 0x0F];
            }
            return new String(out);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static String sanitizeFileName(String raw) {
        String name = StringUtils.defaultIfBlank(raw, "upload.bin");
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replaceAll("[\\r\\n\\t\\x00]", "_").trim();
        if (name.isEmpty()) {
            name = "upload.bin";
        }
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }

    private static String extractExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static Set<String> parseExtensions(String raw) {
        if (StringUtils.isBlank(raw)) {
            return Collections.emptySet();
        }
        Set<String> set = new LinkedHashSet<String>();
        for (String item : raw.split("[,;\\s]+")) {
            String ext = item.trim().toLowerCase(Locale.ROOT);
            if (ext.startsWith(".")) {
                ext = ext.substring(1);
            }
            if (!ext.isEmpty()) {
                set.add(ext);
            }
        }
        return set;
    }

    private static String sanitizeSegment(String value) {
        String cleaned = StringUtils.defaultIfBlank(value, "default").replaceAll("[^a-zA-Z0-9_-]", "_");
        return cleaned.length() > 48 ? cleaned.substring(0, 48) : cleaned;
    }
}
