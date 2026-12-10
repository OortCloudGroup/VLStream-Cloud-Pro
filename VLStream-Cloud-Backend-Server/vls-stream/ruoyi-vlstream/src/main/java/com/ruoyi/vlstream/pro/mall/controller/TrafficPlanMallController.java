package com.ruoyi.vlstream.pro.mall.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ruoyi.vlstream.pro.mall.entity.VlsSimCard;
import com.ruoyi.vlstream.pro.mall.service.TrafficPlanService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/vls/mall/traffic")
@SaCheckLogin
@SaCheckPermission("vls:mall:traffic")
@RequiredArgsConstructor
public class TrafficPlanMallController {

    private final TrafficPlanService trafficPlanService;

    @GetMapping("/summary")
    public R<?> summary() {
        return R.data(trafficPlanService.getSummary());
    }

    @GetMapping("/cards")
    public R<?> cards(@RequestParam(required = false) String keyword,
                      @RequestParam(required = false) String region,
                      @RequestParam(required = false) String status) {
        return R.data(trafficPlanService.listCards(keyword, region, status));
    }

    @PostMapping("/cards")
    public R<?> createCard(@RequestBody VlsSimCard body) {
        return R.data(trafficPlanService.createCard(body));
    }

    @PostMapping("/cards/import")
    public R<?> importCards(@RequestBody ImportCsvRequest body) {
        return R.data(trafficPlanService.importCardsCsv(body == null ? null : body.getCsvContent()));
    }

    @PostMapping("/cards/{id}/sync")
    public R<?> syncCard(@PathVariable String id) {
        return R.data(trafficPlanService.syncCardUsage(id));
    }

    @PutMapping("/cards/{id}/status")
    public R<?> updateStatus(@PathVariable String id, @RequestBody StatusRequest body) {
        return R.data(trafficPlanService.updateStatus(id, body == null ? null : body.getStatus()));
    }

    @PostMapping("/cards/{id}/renew")
    public R<?> renewCard(@PathVariable String id, @RequestBody(required = false) RenewRequest body) {
        int extraDays = body == null || body.getExtraDays() == null ? 30 : body.getExtraDays();
        return R.data(trafficPlanService.renewCard(id, extraDays));
    }

    @Data
    public static class ImportCsvRequest {
        private String csvContent;
    }

    @Data
    public static class StatusRequest {
        private String status;
    }

    @Data
    public static class RenewRequest {
        private Integer extraDays;
    }
}
