package com.ruoyi.vlstream.pro.mall.service;

import com.ruoyi.common.helper.TenantContextHolder;
import org.springframework.scheduling.annotation.Scheduled;
import lombok.extern.slf4j.Slf4j;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ruoyi.oss.core.OssClient;
import com.ruoyi.oss.factory.OssFactory;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.mall.entity.VlsRecordingOssArchive;
import com.ruoyi.vlstream.pro.mall.mapper.VlsRecordingOssArchiveMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CloudStorageOssArchiveService {
    private final JdbcTemplate jdbc;
    private final VlsRecordingOssArchiveMapper logs;
    @Value("${platform.recording.directory:./data/platform-recordings}") private String directory;

    public List<VlsRecordingOssArchive> listArchiveLogs() {
        return logs.selectList(new QueryWrapper<VlsRecordingOssArchive>().eq("tenant_id", ProAuthContext.requireTenantId())
                .orderByDesc("create_time", "id").last("LIMIT 200"));
    }

    public List<VlsRecordingOssArchive> runArchiveScan() {
        return scan(ProAuthContext.requireTenantId());
    }

    @Scheduled(fixedDelayString = "${vlstream.mall.archive-interval-ms:300000}")
    public void archiveEnabledTenants() {
        String previous = TenantContextHolder.getTenantId();
        for (String tenant : jdbc.queryForList("SELECT tenant_id FROM vls_mall_policy_config WHERE auto_oss_archive=1", String.class)) {
            try {
                TenantContextHolder.setTenantId(tenant);
                scan(tenant);
            } catch (RuntimeException failure) {
                log.warn("Recording archive scan failed for tenant {}: {}", tenant, failure.getClass().getSimpleName());
            } finally {
                if (previous == null) TenantContextHolder.clear(); else TenantContextHolder.setTenantId(previous);
            }
        }
    }

    protected OssClient storage() { return OssFactory.instance(); }

    private List<VlsRecordingOssArchive> scan(String tenant) {
        List<Map<String,Object>> rows = jdbc.queryForList("SELECT s.id,s.source_id,r.device_row_id FROM vls_platform_record_segment s " +
                "JOIN vls_platform_record_source r ON r.id=s.source_id WHERE r.tenant_id=? " +
                "AND NOT EXISTS (SELECT 1 FROM vls_recording_oss_archive a WHERE a.tenant_id=r.tenant_id AND a.segment_id=s.id AND a.status='ARCHIVED') " +
                "ORDER BY (SELECT MAX(a.create_time) FROM vls_recording_oss_archive a WHERE a.tenant_id=r.tenant_id AND a.segment_id=s.id), s.end_ms DESC,s.id LIMIT 100", tenant);
        List<VlsRecordingOssArchive> result = new ArrayList<>();
        for (Map<String,Object> row : rows) {
            VlsRecordingOssArchive entry = new VlsRecordingOssArchive();
            entry.setId(UUID.randomUUID().toString());
            entry.setTenantId(tenant);
            entry.setSourceId(String.valueOf(row.get("source_id")));
            entry.setSegmentId(String.valueOf(row.get("id")));
            entry.setDeviceId(String.valueOf(row.get("device_row_id")));
            entry.setCreateTime(new Date());
            entry.setSizeBytes(0L);
            try {
                Path file = localFile(entry);
                if (file == null) {
                    entry.setStatus("SKIPPED_NO_LOCAL_FILE");
                    entry.setErrorMessage("录像文件不存在或不可读");
                } else {
                    String key = "tenant/" + tenant + "/recordings/" + entry.getSourceId() + "/" + file.getFileName();
                    entry.setSizeBytes(Files.size(file));
                    OssClient client = storage();
                    client.uploadFile(file.toFile(), key, "video/mp4");
                    entry.setOssObjectKey(key);
                    entry.setOssConfigKey(client.getConfigKey());
                    entry.setArchivedAt(new Date());
                    entry.setStatus("ARCHIVED");
                }
            } catch (IOException failure) {
                entry.setStatus("SKIPPED_NO_LOCAL_FILE");
                entry.setErrorMessage("录像文件不可读");
            } catch (RuntimeException failure) {
                entry.setStatus("ERROR");
                entry.setErrorMessage("OSS 上传失败: " + failure.getClass().getSimpleName());
            }
            logs.insert(entry);
            result.add(entry);
        }
        return result;
    }

    private Path localFile(VlsRecordingOssArchive entry) throws IOException {
        if (!entry.getSourceId().matches("[a-zA-Z0-9_-]+") || !entry.getSegmentId().matches("[a-zA-Z0-9_-]+")) return null;
        Path root = Paths.get(directory).toAbsolutePath().normalize();
        Path file = root.resolve(entry.getSourceId()).resolve(entry.getSegmentId() + ".mp4");
        return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.isReadable(file)
                && file.toRealPath().equals(root.toRealPath().resolve(entry.getSourceId()).resolve(file.getFileName())) ? file : null;
    }
}
