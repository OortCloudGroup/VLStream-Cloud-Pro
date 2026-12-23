package com.ruoyi.vlstream.pro.iot.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ruoyi.vlstream.pro.iot.entity.IotProtocolCodec;
import com.ruoyi.vlstream.pro.iot.entity.IotRouteRule;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleTrigger;
import com.ruoyi.vlstream.pro.iot.entity.IotScheduleTask;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotScheduleDispatcherJob;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/vls/iot/products/{productId}")
@SaCheckLogin
@RequiredArgsConstructor
public class IotRuleController {

    private final IotRuleEngineService ruleEngineService;
    private final IotScheduleDispatcherJob scheduleDispatcherJob;

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/triggers")
    public R<?> listTriggers(@PathVariable String productId) {
        return R.data(ruleEngineService.listTriggers(productId));
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/referenced-triggers")
    public R<?> listReferencedTriggers(@PathVariable String productId) {
        return R.data(ruleEngineService.listReferencedTriggers(productId));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/triggers")
    public R<?> saveTrigger(@PathVariable String productId, @RequestBody IotRuleTrigger body) {
        return R.data(ruleEngineService.saveTrigger(productId, body));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @DeleteMapping("/triggers/{triggerId}")
    public R<?> deleteTrigger(@PathVariable String productId, @PathVariable String triggerId) {
        ruleEngineService.deleteTrigger(productId, triggerId);
        return R.success("触发器已删除");
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/alarm-logs")
    public R<?> alarmLogs(@PathVariable String productId) {
        return R.data(ruleEngineService.listAlarmLogs(productId));
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/schedules")
    public R<?> listSchedules(@PathVariable String productId) {
        return R.data(ruleEngineService.listSchedules(productId));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/schedules")
    public R<?> saveSchedule(@PathVariable String productId, @RequestBody IotScheduleTask body) {
        return R.data(ruleEngineService.saveSchedule(productId, body));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @DeleteMapping("/schedules/{taskId}")
    public R<?> deleteSchedule(@PathVariable String productId, @PathVariable String taskId) {
        ruleEngineService.deleteSchedule(productId, taskId);
        return R.success("定时任务已删除");
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/schedule-logs")
    public R<?> listScheduleLogs(@PathVariable String productId) {
        return R.data(scheduleDispatcherJob.listScheduleLogs(productId));
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/schedule-logs/page")
    public R<?> listScheduleLogsPage(@PathVariable String productId,
                                     @RequestParam(defaultValue = "1") int pageNum,
                                     @RequestParam(defaultValue = "20") int pageSize) {
        return R.data(scheduleDispatcherJob.listScheduleLogsPage(productId, pageNum, pageSize));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/schedules/{taskId}/run-now")
    public R<?> runScheduleNow(@PathVariable String productId,
                               @PathVariable String taskId,
                               @RequestParam(defaultValue = "false") boolean force) {
        return R.data(scheduleDispatcherJob.runTaskNow(productId, taskId, force));
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/routes")
    public R<?> listRoutes(@PathVariable String productId) {
        return R.data(ruleEngineService.listRoutes(productId));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/routes")
    public R<?> saveRoute(@PathVariable String productId, @RequestBody IotRouteRule body) {
        return R.data(ruleEngineService.saveRoute(productId, body));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/routes/test-connection")
    public R<?> testRouteConnection(@PathVariable String productId, @RequestBody IotRouteRule body) {
        return R.data(ruleEngineService.testRouteConnection(productId, body));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @DeleteMapping("/routes/{routeId}")
    public R<?> deleteRoute(@PathVariable String productId, @PathVariable String routeId) {
        ruleEngineService.deleteRoute(productId, routeId);
        return R.success("转发规则已删除");
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/route-logs")
    public R<?> listRouteLogs(@PathVariable String productId,
                              @RequestParam(required = false) String routeType,
                              @RequestParam(required = false) String status,
                              @RequestParam(defaultValue = "1") int pageNum,
                              @RequestParam(defaultValue = "20") int pageSize) {
        return R.data(ruleEngineService.listRouteLogs(productId, routeType, status, pageNum, pageSize));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/route-logs/{logId}/retry")
    public R<?> retryRouteLog(@PathVariable String productId, @PathVariable String logId) {
        return R.data(ruleEngineService.retryRouteLog(productId, logId));
    }

    @SaCheckPermission(value = {"vls:iot:product:list", "vls:iot:product:edit"}, mode = SaMode.OR)
    @GetMapping("/codecs")
    public R<?> listCodecs(@PathVariable String productId) {
        return R.data(ruleEngineService.listCodecs(productId));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @PostMapping("/codecs")
    public R<?> saveCodec(@PathVariable String productId, @RequestBody IotProtocolCodec body) {
        return R.data(ruleEngineService.saveCodec(productId, body));
    }

    @SaCheckPermission("vls:iot:product:edit")
    @DeleteMapping("/codecs/{codecId}")
    public R<?> deleteCodec(@PathVariable String productId, @PathVariable String codecId) {
        ruleEngineService.deleteCodec(productId, codecId);
        return R.success("编解码规则已删除");
    }
}
