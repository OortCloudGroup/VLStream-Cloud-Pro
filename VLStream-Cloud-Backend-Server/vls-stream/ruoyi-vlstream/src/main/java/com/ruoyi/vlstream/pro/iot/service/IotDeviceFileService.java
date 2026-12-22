package com.ruoyi.vlstream.pro.iot.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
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
import java.security.MessageDigest;
import java.util.ArrayList;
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

    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final int DEFAULT_MAX_MB = 50;
    private static final int HARD_MAX_MB = 100;

    private final IotDeviceFileRecordMapper fileRecordMapper;
    private final IotProductService productService;
    private final IotDeviceService deviceService;
    private final IotProductMediaService mediaService;

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadOrValidate(String productId,
                                                MultipartFile file,
                                                String deviceId,
                                                boolean validateOnly,
                                                Integer maxSizeMb,
                                                String allowedExtensions) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        String cleanDeviceId = StringUtils.trimToNull(deviceId);
        if (cleanDeviceId != null) {
            IotDevice device = deviceService.requireOwnedDevice(cleanDeviceId, tenantId);
            if (!productId.equals(device.getProductId())) {
                throw new ServiceException("所选设备不属于当前设备模型", 400);
            }
        }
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
        String contentType = StringUtils.defaultIfBlank(file.getContentType(), "application/octet-stream");
        Date now = new Date();

        IotDeviceFileRecord record = new IotDeviceFileRecord();
        record.setId(UUID.randomUUID().toString());
        record.setTenantId(tenantId);
        record.setProductId(productId);
        record.setDeviceId(cleanDeviceId);
        record.setFileName(safeName);
        record.setContentType(StringUtils.left(contentType, 128));
        record.setSizeBytes((long) bytes.length);
        record.setSha256(sha256);
        record.setValidateOnly(validateOnly ? 1 : 0);
        record.setCreateBy(ProAuthContext.currentUsername());
        record.setCreateTime(now);
        record.setDelFlag("0");

        if (validateOnly) {
            record.setStorageBackend("VALIDATE_ONLY");
            record.setObjectKey(null);
            record.setStatus("VALIDATED");
        } else {
            String objectKey = "tenant/" + sanitizeSegment(tenantId) + "/iot/files/"
                    + sanitizeSegment(productId) + "/" + UUID.randomUUID().toString().replace("-", "")
                    + (ext.isEmpty() ? ".bin" : "." + ext);
            IotProductMediaService.StoredBlob blob = mediaService.storeBytes(objectKey, bytes, record.getContentType());
            record.setStorageBackend(blob.getBackend());
            record.setObjectKey(blob.getStorageRef());
            record.setStatus("STORED");
        }
        fileRecordMapper.insert(record);
        return toView(record);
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
        if (StringUtils.isNotBlank(existing.getObjectKey())
                && (existing.getObjectKey().startsWith(IotProductMediaService.REF_PREFIX_OSS)
                || existing.getObjectKey().startsWith(IotProductMediaService.REF_PREFIX_LOCAL))) {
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
        if (StringUtils.isNotBlank(key) && (key.startsWith(IotProductMediaService.REF_PREFIX_OSS)
                || key.startsWith(IotProductMediaService.REF_PREFIX_LOCAL))) {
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
