package com.ruoyi.vlstream.pro.iot.service;

import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceCommandLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;

/**
 * Periodic housekeeping for IoT runtime state:
 * 1. Marks stale PENDING commands as TIMEOUT with an honest error message.
 * 2. Detects non-VLStream devices whose heartbeat exceeded threshold and marks them OFFLINE (cascading to sub-devices).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IotRuntimeHousekeepingJob {

    private final IotDeviceCommandLogMapper commandLogMapper;
    private final IotDeviceMapper deviceMapper;
    private final IotDeviceService deviceService;

    @Value("${vlstream.iot.housekeeping-enabled:true}")
    private boolean enabled = true;

    @Value("${vlstream.iot.command.pending-timeout-minutes:1440}")
    private int pendingTimeoutMinutes = 1440;

    @Value("${vlstream.iot.device.heartbeat-timeout-seconds:300}")
    private int heartbeatTimeoutSeconds = 300;

    @Scheduled(fixedDelayString = "${vlstream.iot.housekeeping-interval-ms:60000}")
    public void runScheduled() {
        if (!enabled) {
            return;
        }
        runHousekeeping(new Date());
    }

    public int[] runHousekeeping(Date now) {
        Date effectiveNow = now == null ? new Date() : now;
        int timedOut = expirePendingCommands(effectiveNow);
        int offlined = markHeartbeatExpiredDevicesOffline(effectiveNow);
        return new int[]{timedOut, offlined};
    }

    int expirePendingCommands(Date now) {
        long ttlMs = Math.max(1L, pendingTimeoutMinutes) * 60_000L;
        Date cutoff = new Date(now.getTime() - ttlMs);
        try {
            int updated = commandLogMapper.markPendingCommandsTimedOut(cutoff, "等待设备上线超时，指令未送达");
            if (updated > 0) {
                log.info("Marked {} stale PENDING IoT command(s) as TIMEOUT", updated);
            }
            return updated;
        } catch (Exception ex) {
            log.warn("Failed to expire stale PENDING IoT commands: {}", ex.getMessage());
            return 0;
        }
    }

    int markHeartbeatExpiredDevicesOffline(Date now) {
        long timeoutMs = Math.max(30L, heartbeatTimeoutSeconds) * 1000L;
        Date cutoff = new Date(now.getTime() - timeoutMs);
        List<IotDevice> candidates;
        try {
            candidates = deviceMapper.selectOnlineHeartbeatExpiredUnscoped(cutoff);
        } catch (Exception ex) {
            log.warn("Failed to scan heartbeat-expired IoT devices: {}", ex.getMessage());
            return 0;
        }
        if (candidates == null || candidates.isEmpty()) {
            return 0;
        }
        int offlined = 0;
        for (IotDevice device : candidates) {
            if (device == null || StringUtils.isAnyBlank(device.getTenantId(), device.getDeviceId())) {
                continue;
            }
            // VLStream camera online state is owned by WVP sync rather than IoT heartbeat.
            if (StringUtils.containsIgnoreCase(device.getExternalAdapterRefJson(), "\"VLSTREAM\"")) {
                continue;
            }
            String prevTenant = TenantContextHolder.getTenantId();
            TenantContextHolder.setTenantId(device.getTenantId());
            try {
                deviceService.updateOnlineStatus(device.getTenantId(), device.getDeviceId(), "OFFLINE", now);
                offlined++;
            } catch (Exception ex) {
                log.warn("Failed to mark expired device OFFLINE: deviceId={}, err={}",
                        device.getDeviceId(), ex.getMessage());
            } finally {
                if (StringUtils.isBlank(prevTenant)) {
                    TenantContextHolder.clear();
                } else {
                    TenantContextHolder.setTenantId(prevTenant);
                }
            }
        }
        if (offlined > 0) {
            log.info("Marked {} heartbeat-expired IoT device(s) as OFFLINE", offlined);
        }
        return offlined;
    }
}
