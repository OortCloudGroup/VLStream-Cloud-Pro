package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.crypto.SecureUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.entity.IotScheduleLog;
import com.ruoyi.vlstream.pro.iot.entity.IotScheduleTask;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleTaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Periodically evaluates enabled iot_schedule_task definitions and dispatches commands via IotCommandService.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IotScheduleDispatcherJob {

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Shanghai");

    private final IotScheduleTaskMapper scheduleTaskMapper;
    private final IotScheduleLogMapper scheduleLogMapper;
    private final IotDeviceMapper deviceMapper;
    private final IotProductService productService;
    private final IotCommandService commandService;

    @Value("${vlstream.iot.schedule-enabled:true}")
    private boolean scheduleEnabled = true;

    @Scheduled(fixedDelayString = "${vlstream.iot.schedule-poll-ms:30000}")
    public void pollScheduledTasks() {
        if (!scheduleEnabled) {
            return;
        }
        dispatchDueTasks(ZonedDateTime.now(DEFAULT_ZONE));
    }

    public int dispatchDueTasks(ZonedDateTime now) {
        List<IotScheduleTask> tasks = scheduleTaskMapper.selectEnabledTasksUnscoped();
        if (tasks == null || tasks.isEmpty()) {
            return 0;
        }
        ZonedDateTime effectiveNow = now == null ? ZonedDateTime.now(DEFAULT_ZONE) : now;
        int executedTasks = 0;
        for (IotScheduleTask task : tasks) {
            if (!isTaskDue(task, effectiveNow)) {
                continue;
            }
            String previousTenant = TenantContextHolder.getTenantId();
            TenantContextHolder.setTenantId(task.getTenantId());
            try {
                executeTaskScoped(task, Date.from(effectiveNow.toInstant()), effectiveNow.toEpochSecond() / 60L);
                executedTasks++;
            } catch (Exception ex) {
                log.warn("Scheduled IoT task execution failed: taskId={}, err={}", task.getId(), ex.getMessage());
            } finally {
                restoreTenant(previousTenant);
            }
        }
        return executedTasks;
    }

    public List<IotScheduleLog> runTaskNow(String productId, String taskId) {
        return runTaskNow(productId, taskId, false);
    }

    public List<IotScheduleLog> runTaskNow(String productId, String taskId, boolean force) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        IotScheduleTask task = scheduleTaskMapper.selectOne(new LambdaQueryWrapper<IotScheduleTask>()
                .eq(IotScheduleTask::getId, taskId)
                .eq(IotScheduleTask::getTenantId, tenantId)
                .eq(IotScheduleTask::getProductId, productId)
                .eq(IotScheduleTask::getDelFlag, "0"));
        if (task == null) {
            throw new ServiceException("定时控制任务不存在", 404);
        }
        if (!force) {
            if (!Integer.valueOf(1).equals(task.getEnabled())) {
                throw new ServiceException("该定时任务当前处于停用状态，请先启用或确认强制执行", 409);
            }
            Instant nowInstant = Instant.now();
            if ((task.getStartTime() != null && nowInstant.isBefore(task.getStartTime().toInstant()))
                    || (task.getEndTime() != null && nowInstant.isAfter(task.getEndTime().toInstant()))) {
                throw new ServiceException("当前时间不在任务有效期内，如需强制执行请二次确认", 409);
            }
        }
        return executeTaskScoped(task, new Date(), System.currentTimeMillis());
    }

    public List<IotScheduleLog> listScheduleLogs(String productId) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        List<IotScheduleTask> tasks = scheduleTaskMapper.selectList(new LambdaQueryWrapper<IotScheduleTask>()
                .eq(IotScheduleTask::getTenantId, tenantId)
                .eq(IotScheduleTask::getProductId, productId));
        if (tasks == null || tasks.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> taskIds = new ArrayList<String>(tasks.size());
        for (IotScheduleTask task : tasks) {
            taskIds.add(task.getId());
        }
        return scheduleLogMapper.selectList(new LambdaQueryWrapper<IotScheduleLog>()
                .eq(IotScheduleLog::getTenantId, tenantId)
                .in(IotScheduleLog::getTaskId, taskIds)
                .orderByDesc(IotScheduleLog::getExecutedAt)
                .last("LIMIT 100"));
    }

    public Map<String, Object> listScheduleLogsPage(String productId, int pageNum, int pageSize) {
        String tenantId = ProAuthContext.requireTenantId();
        productService.requireOwnedProduct(productId, tenantId);
        int safePage = Math.max(1, pageNum);
        int safeSize = Math.max(1, Math.min(pageSize, 100));
        int offset = (safePage - 1) * safeSize;
        List<IotScheduleTask> tasks = scheduleTaskMapper.selectList(new LambdaQueryWrapper<IotScheduleTask>()
                .eq(IotScheduleTask::getTenantId, tenantId)
                .eq(IotScheduleTask::getProductId, productId));
        Map<String, Object> result = new java.util.LinkedHashMap<String, Object>();
        result.put("pageNum", safePage);
        result.put("pageSize", safeSize);
        if (tasks == null || tasks.isEmpty()) {
            result.put("rows", Collections.emptyList());
            result.put("total", 0L);
            return result;
        }
        List<String> taskIds = new ArrayList<String>(tasks.size());
        for (IotScheduleTask task : tasks) {
            taskIds.add(task.getId());
        }
        Long totalCount = scheduleLogMapper.selectCount(new LambdaQueryWrapper<IotScheduleLog>()
                .eq(IotScheduleLog::getTenantId, tenantId)
                .in(IotScheduleLog::getTaskId, taskIds));
        long total = totalCount == null ? 0L : totalCount;
        List<IotScheduleLog> rows = (total == 0L || offset >= total)
                ? Collections.<IotScheduleLog>emptyList()
                : scheduleLogMapper.selectList(new LambdaQueryWrapper<IotScheduleLog>()
                        .eq(IotScheduleLog::getTenantId, tenantId)
                        .in(IotScheduleLog::getTaskId, taskIds)
                        .orderByDesc(IotScheduleLog::getExecutedAt)
                        .last("LIMIT " + offset + ", " + safeSize));
        result.put("rows", rows == null ? Collections.emptyList() : rows);
        result.put("total", total);
        return result;
    }

    private List<IotScheduleLog> executeTaskScoped(IotScheduleTask task, Date nowDate, long runKey) {
        String tenantId = task.getTenantId();
        List<IotDevice> targets = resolveTargetDevices(task, tenantId);
        Map<String, Object> params = parseCommandParams(task.getCommandPayloadJson());

        List<IotScheduleLog> logs = new ArrayList<IotScheduleLog>();
        boolean anyNonFailed = false;
        for (IotDevice device : targets) {
            IotScheduleLog entry = new IotScheduleLog();
            entry.setId(UUID.randomUUID().toString());
            entry.setTenantId(tenantId);
            entry.setTaskId(task.getId());
            entry.setDeviceId(device.getDeviceId());
            entry.setExecutedAt(nowDate);
            try {
                IotDeviceCommandLog cmd = commandService.invokeServiceScoped(
                        tenantId,
                        device.getDeviceId(),
                        task.getServiceIdentifier(),
                        params,
                        buildScheduleMessageId(task.getId(), runKey, device.getDeviceId()));
                entry.setCommandMessageId(cmd.getMessageId());
                String realStatus = StringUtils.defaultIfBlank(cmd.getStatus(), "PENDING");
                entry.setStatus(realStatus);
                if (!"FAILED".equalsIgnoreCase(realStatus)) {
                    anyNonFailed = true;
                }
                if ("PENDING".equalsIgnoreCase(realStatus) && StringUtils.isNotBlank(cmd.getErrorMessage())) {
                    entry.setErrorMessage(StringUtils.left(cmd.getErrorMessage(), 500));
                }
            } catch (Exception ex) {
                entry.setStatus("FAILED");
                entry.setErrorMessage(StringUtils.left(ex.getMessage(), 500));
            }
            scheduleLogMapper.insert(entry);
            logs.add(entry);
        }

        task.setLastRunAt(nowDate);
        if (("ONCE".equalsIgnoreCase(task.getExecMode()) || "IMMEDIATE".equalsIgnoreCase(task.getExecMode()))
                && !targets.isEmpty() && anyNonFailed) {
            task.setEnabled(0);
        }
        task.setUpdateTime(nowDate);
        scheduleTaskMapper.updateById(task);
        return logs;
    }

    private List<IotDevice> resolveTargetDevices(IotScheduleTask task, String tenantId) {
        LambdaQueryWrapper<IotDevice> query = new LambdaQueryWrapper<IotDevice>()
                .eq(IotDevice::getTenantId, tenantId)
                .eq(IotDevice::getProductId, task.getProductId())
                .eq(IotDevice::getDelFlag, "0");

        if (("SPECIFIC_DEVICES".equalsIgnoreCase(task.getTargetDeviceScope())
                || "SELECTED_DEVICES".equalsIgnoreCase(task.getTargetDeviceScope()))
                && StringUtils.isNotBlank(task.getTargetDeviceIdsJson())) {
            JSONArray arr = JSONUtil.parseArray(task.getTargetDeviceIdsJson());
            List<String> ids = new ArrayList<String>();
            for (Object item : arr) {
                if (item != null && StringUtils.isNotBlank(String.valueOf(item))) {
                    ids.add(String.valueOf(item).trim());
                }
            }
            if (ids.isEmpty()) {
                return Collections.emptyList();
            }
            query.in(IotDevice::getDeviceId, ids);
        }
        List<IotDevice> result = deviceMapper.selectList(query);
        return result == null ? Collections.<IotDevice>emptyList() : result;
    }

    private static boolean isTaskDue(IotScheduleTask task, ZonedDateTime referenceNow) {
        if (task == null || !Integer.valueOf(1).equals(task.getEnabled())) {
            return false;
        }
        Instant nowInstant = referenceNow.toInstant();
        if (task.getStartTime() != null && nowInstant.isBefore(task.getStartTime().toInstant())) {
            return false;
        }
        if (task.getEndTime() != null && nowInstant.isAfter(task.getEndTime().toInstant())) {
            return false;
        }
        ZoneId zone = resolveZone(task.getTimezone());
        ZonedDateTime zonedNow = referenceNow.withZoneSameInstant(zone);
        LocalDateTime localNow = zonedNow.toLocalDateTime();
        LocalTime triggerTime = parseTriggerTime(task.getTriggerTime());

        if ("IMMEDIATE".equalsIgnoreCase(task.getExecMode())) {
            return task.getLastRunAt() == null;
        }
        if ("ONCE".equalsIgnoreCase(task.getExecMode())) {
            if (task.getLastRunAt() != null) {
                return false;
            }
            if (task.getStartTime() != null) {
                return true;
            }
            return !localNow.toLocalTime().isBefore(triggerTime);
        }

        if (localNow.toLocalTime().isBefore(triggerTime)) {
            return false;
        }
        if (task.getLastRunAt() == null) {
            return true;
        }
        LocalDateTime lastRunLocal = LocalDateTime.ofInstant(task.getLastRunAt().toInstant(), zone);
        if ("MONTHLY".equalsIgnoreCase(task.getCycleType())) {
            LocalDateTime nextDue = lastRunLocal.toLocalDate().plusMonths(1).atTime(triggerTime);
            return !localNow.isBefore(nextDue);
        }
        int stepDays = "WEEKLY".equalsIgnoreCase(task.getCycleType())
                ? 7
                : Math.max(1, task.getIntervalDays() == null ? 1 : task.getIntervalDays());
        LocalDateTime cutoff = localNow.toLocalDate().minusDays(stepDays - 1L).atTime(triggerTime);
        return lastRunLocal.isBefore(cutoff);
    }

    private static ZoneId resolveZone(String tz) {
        if (StringUtils.isBlank(tz)) {
            return DEFAULT_ZONE;
        }
        try {
            return ZoneId.of(tz.trim());
        } catch (Exception ignored) {
            return DEFAULT_ZONE;
        }
    }

    private static LocalTime parseTriggerTime(String raw) {
        if (StringUtils.isBlank(raw)) {
            return LocalTime.MIDNIGHT;
        }
        try {
            String trimmed = raw.trim();
            if (trimmed.length() == 5) {
                trimmed = trimmed + ":00";
            }
            return LocalTime.parse(trimmed);
        } catch (Exception ignored) {
            return LocalTime.MIDNIGHT;
        }
    }

    private static Map<String, Object> parseCommandParams(String rawJson) {
        if (StringUtils.isBlank(rawJson)) {
            return Collections.emptyMap();
        }
        try {
            return JSONUtil.parseObj(rawJson);
        } catch (Exception ignored) {
            return Collections.emptyMap();
        }
    }

    public static String buildScheduleMessageId(String taskId, long runKey, String deviceId) {
        String raw = String.valueOf(taskId) + ":" + runKey + ":" + String.valueOf(deviceId);
        return "sched-" + SecureUtil.md5(raw);
    }

    private static void restoreTenant(String previousTenant) {
        if (StringUtils.isBlank(previousTenant)) {
            TenantContextHolder.clear();
        } else {
            TenantContextHolder.setTenantId(previousTenant);
        }
    }
}
