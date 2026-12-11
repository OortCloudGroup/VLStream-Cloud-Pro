package com.ruoyi.vlstream.pro.mall.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ruoyi.vlstream.pro.mall.service.SubscriptionOrderService;
import com.ruoyi.vlstream.pro.mall.service.MallOortCloudBillingService;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.RequiredArgsConstructor;
import org.springblade.core.tool.api.R;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/vls/mall")
@SaCheckLogin
@RequiredArgsConstructor
public class ServiceMallCatalogController {

    private final SubscriptionOrderService orderService;
    @Autowired(required = false) private MallOortCloudBillingService mallBillingService;

    @SaCheckPermission(value = {"vls:mall:cloud-storage", "vls:mall:traffic", "vls:mall:smart-service", "vls:mall:order"}, mode = SaMode.OR)
    @GetMapping("/billing/status")
    public R<?> billingStatus() {
        return R.data(mallBillingService == null ? MallOortCloudBillingService.unavailableStatus() : mallBillingService.getBillingStatus());
    }

    @SaCheckPermission(value = {"vls:mall:cloud-storage", "vls:mall:traffic", "vls:mall:smart-service", "vls:mall:order"}, mode = SaMode.OR)
    @GetMapping("/catalog")
    public R<?> catalog(@RequestParam(required = false) String category) {
        return R.data(orderService.listCatalog(category));
    }

    @SaCheckPermission(value = {"vls:mall:cloud-storage", "vls:mall:traffic", "vls:mall:smart-service", "vls:mall:order"}, mode = SaMode.OR)
    @GetMapping("/orders")
    public R<?> orders(@RequestParam(required = false) String category) {
        return R.data(orderService.listOrders(category));
    }

    @SaCheckPermission(value = {"vls:mall:order", "vls:mall:cloud-storage", "vls:mall:traffic", "vls:mall:smart-service"}, mode = SaMode.OR)
    @PostMapping("/orders")
    public R<?> createOrder(@RequestBody SubscriptionOrderService.CreateOrderRequest body) {
        return R.data(orderService.createOrder(body));
    }
}
