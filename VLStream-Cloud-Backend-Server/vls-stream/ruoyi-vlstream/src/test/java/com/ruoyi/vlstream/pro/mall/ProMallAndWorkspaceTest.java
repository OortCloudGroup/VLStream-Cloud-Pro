package com.ruoyi.vlstream.pro.mall;

import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.mall.entity.VlsDeviceEntitlement;
import com.ruoyi.vlstream.pro.mall.entity.VlsServiceCatalog;
import com.ruoyi.vlstream.pro.mall.entity.VlsSimCard;
import com.ruoyi.vlstream.pro.mall.entity.VlsSmartServiceBinding;
import com.ruoyi.vlstream.pro.mall.entity.VlsSubscriptionOrder;
import com.ruoyi.vlstream.pro.mall.mapper.VlsDeviceEntitlementMapper;
import com.ruoyi.vlstream.pro.mall.mapper.VlsServiceCatalogMapper;
import com.ruoyi.vlstream.pro.mall.mapper.VlsSimCardMapper;
import com.ruoyi.vlstream.pro.mall.mapper.VlsSimUsageLogMapper;
import com.ruoyi.vlstream.pro.mall.mapper.VlsSmartServiceBindingMapper;
import com.ruoyi.vlstream.pro.mall.mapper.VlsSubscriptionOrderMapper;
import com.ruoyi.vlstream.pro.mall.service.DeviceEntitlementService;
import com.ruoyi.vlstream.pro.mall.service.EntitlementExpiryJob;
import com.ruoyi.vlstream.pro.mall.service.ProWorkspaceApprovalService;
import com.ruoyi.vlstream.pro.mall.service.SmartServiceMallService;
import com.ruoyi.vlstream.pro.mall.service.SubscriptionOrderService;
import com.ruoyi.vlstream.pro.mall.service.TrafficPlanService;
import com.ruoyi.vlstream.pro.mall.spi.DefaultSmartServiceProvisioner;
import com.ruoyi.vlstream.pro.mall.spi.ManualMockSimProvider;
import com.ruoyi.vlstream.test.vlstream.service.IVlsCameraApplyRecordService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@Tag("dev")
class ProMallAndWorkspaceTest {

    private VlsServiceCatalogMapper catalogMapper;
    private VlsSubscriptionOrderMapper orderMapper;
    private VlsDeviceEntitlementMapper entitlementMapper;
    private VlsSimCardMapper simCardMapper;
    private VlsSimUsageLogMapper simUsageLogMapper;
    private VlsSmartServiceBindingMapper smartBindingMapper;
    private JdbcTemplate jdbcTemplate;

    private SubscriptionOrderService orderService;
    private DeviceEntitlementService entitlementService;
    private EntitlementExpiryJob expiryJob;
    private TrafficPlanService trafficPlanService;
    private SmartServiceMallService smartServiceMallService;
    private ProWorkspaceApprovalService approvalService;

    @BeforeEach
    void setUp() {
        catalogMapper = mock(VlsServiceCatalogMapper.class);
        orderMapper = mock(VlsSubscriptionOrderMapper.class);
        entitlementMapper = mock(VlsDeviceEntitlementMapper.class);
        simCardMapper = mock(VlsSimCardMapper.class);
        simUsageLogMapper = mock(VlsSimUsageLogMapper.class);
        smartBindingMapper = mock(VlsSmartServiceBindingMapper.class);
        jdbcTemplate = mock(JdbcTemplate.class);

        orderService = new SubscriptionOrderService(catalogMapper, orderMapper, entitlementMapper);
        entitlementService = new DeviceEntitlementService(entitlementMapper, mock(com.ruoyi.vlstream.pro.mall.mapper.VlsMallPolicyConfigMapper.class), jdbcTemplate);
        expiryJob = new EntitlementExpiryJob(entitlementMapper);
        trafficPlanService = new TrafficPlanService(simCardMapper, simUsageLogMapper, new ManualMockSimProvider());
        smartServiceMallService = new SmartServiceMallService(catalogMapper, entitlementMapper, smartBindingMapper,
                new DefaultSmartServiceProvisioner());
        approvalService = new ProWorkspaceApprovalService(jdbcTemplate, mock(IVlsCameraApplyRecordService.class));

        TenantContextHolder.setTenantId("tenant-server");
        ProAuthContext.setTestActor("user-server-99", "bob", false);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        ProAuthContext.clearTestActor();
    }

    @Test
    void orderCreationUsesServerIdentityIsIdempotentAndRejectsComingSoon() {
        VlsServiceCatalog comingSoon = new VlsServiceCatalog();
        comingSoon.setSkuCode("SS-PET-DETECT");
        comingSoon.setName("宠物识别服务");
        comingSoon.setStatus("COMING_SOON");
        when(catalogMapper.selectOne(any())).thenReturn(comingSoon);

        SubscriptionOrderService.CreateOrderRequest comingReq = new SubscriptionOrderService.CreateOrderRequest();
        comingReq.setSkuCode("SS-PET-DETECT");
        assertThrows(ServiceException.class, () -> orderService.createOrder(comingReq));

        VlsServiceCatalog sku = new VlsServiceCatalog();
        sku.setSkuCode("CS-7D-1080P");
        sku.setCategory("CLOUD_STORAGE");
        sku.setName("7天循环云存储");
        sku.setTrialDays(7);
        sku.setPriceCents(1900L);
        sku.setSpecJson("{\"retentionDays\":7}");
        sku.setStatus("ACTIVE");
        when(catalogMapper.selectOne(any())).thenReturn(sku);
        when(orderMapper.selectOne(any())).thenReturn(null);

        SubscriptionOrderService.CreateOrderRequest req = new SubscriptionOrderService.CreateOrderRequest();
        req.setSkuCode("CS-7D-1080P");
        req.setGrantMode("FREE_TRIAL");
        req.setBillingBusinessId("biz-order-1");
        req.setQuantity(2);

        Map<String, Object> created = orderService.createOrder(req);
        assertEquals(false, created.get("idempotentReplay"));

        ArgumentCaptor<VlsSubscriptionOrder> orderCaptor = ArgumentCaptor.forClass(VlsSubscriptionOrder.class);
        verify(orderMapper).insert(orderCaptor.capture());
        assertEquals("tenant-server", orderCaptor.getValue().getTenantId());
        assertEquals("user-server-99", orderCaptor.getValue().getPayerPlatformUserId());
        verify(entitlementMapper, times(2)).insert(any(VlsDeviceEntitlement.class));

        // Idempotent replay with same billingBusinessId
        when(orderMapper.selectOne(any())).thenReturn(orderCaptor.getValue());
        when(entitlementMapper.selectList(any())).thenReturn(Collections.emptyList());
        Map<String, Object> replay = orderService.createOrder(req);
        assertEquals(true, replay.get("idempotentReplay"));
        verify(orderMapper, times(1)).insert(any());
    }

    @Test
    void cloudStorageSummaryAndEntitlementGateUseRealMetrics() throws Exception {
        VlsDeviceEntitlement e1 = new VlsDeviceEntitlement();
        e1.setDeviceId("cam-1");
        e1.setStatus("ACTIVE");
        VlsDeviceEntitlement e2 = new VlsDeviceEntitlement();
        e2.setDeviceId("cam-2");
        e2.setStatus("EXPIRING_SOON");
        when(entitlementMapper.selectList(any())).thenReturn(Arrays.asList(e1, e2));
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), eq("tenant-server"))).thenReturn(5368709120L);

        Map<String, Object> summary = entitlementService.getCloudStorageSummary();
        assertEquals(2, summary.get("activatedDeviceCount"));
        assertEquals(2L, summary.get("activeServiceCount"));
        assertEquals(1L, summary.get("expiringSoonCount"));
        assertEquals(5368709120L, summary.get("totalStorageBytes"));

        Field gateField = DeviceEntitlementService.class.getDeclaredField("enforceRecordingEntitlement");
        gateField.setAccessible(true);
        gateField.set(entitlementService, true);
        when(entitlementMapper.selectActiveForDevice("tenant-server", "CLOUD_STORAGE", "cam-unlicensed")).thenReturn(null);
        assertThrows(ServiceException.class,
                () -> entitlementService.enforceCloudStorageEntitlement("tenant-server", "cam-unlicensed"));
    }

    @Test
    void trafficPlanComputesExact72PercentFor36GbOutOf50GbAndSyncsViaMockSpi() {
        assertEquals(72, TrafficPlanService.calculateUsagePercent(36864L, 51200L));
        assertEquals("ACTIVE", TrafficPlanService.resolveQuotaStatus(36864L, 51200L));
        assertEquals("NEAR_LIMIT", TrafficPlanService.resolveQuotaStatus(45000L, 51200L));

        VlsSimCard card = new VlsSimCard();
        card.setId("sim-1");
        card.setTenantId("tenant-server");
        card.setIccid("8986040210245600001");
        card.setMonthlyQuotaMb(51200L);
        card.setUsedMb(36864L);
        when(simCardMapper.selectOne(any())).thenReturn(card);

        Map<String, Object> synced = trafficPlanService.syncCardUsage("sim-1");
        VlsSimCard updated = (VlsSimCard) synced.get("card");
        assertTrue(updated.getUsedMb() > 36864L);
        assertEquals(TrafficPlanService.calculateUsagePercent(updated.getUsedMb(), 51200L), synced.get("usagePercent"));
        verify(simUsageLogMapper).insert(any());
    }

    @Test
    void entitlementExpiryJobTransitionsAcrossLifecycleStates() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 9, 12, 0);
        ZoneId zone = ZoneId.of("Asia/Shanghai");

        VlsDeviceEntitlement expiringSoon = new VlsDeviceEntitlement();
        expiringSoon.setId("e1");
        expiringSoon.setTenantId("tenant-server");
        expiringSoon.setStatus("ACTIVE");
        expiringSoon.setExpiresAt(Date.from(now.plusDays(3).atZone(zone).toInstant()));

        VlsDeviceEntitlement grace = new VlsDeviceEntitlement();
        grace.setId("e2");
        grace.setTenantId("tenant-server");
        grace.setStatus("EXPIRING_SOON");
        grace.setExpiresAt(Date.from(now.minusDays(1).atZone(zone).toInstant()));

        VlsDeviceEntitlement expired = new VlsDeviceEntitlement();
        expired.setId("e3");
        expired.setTenantId("tenant-server");
        expired.setStatus("GRACE_PERIOD");
        expired.setExpiresAt(Date.from(now.minusDays(5).atZone(zone).toInstant()));

        when(entitlementMapper.selectSweepCandidatesUnscoped()).thenReturn(Arrays.asList(expiringSoon, grace, expired));

        int updated = expiryJob.refreshStatuses(now);
        assertEquals(3, updated);
        assertEquals("EXPIRING_SOON", expiringSoon.getStatus());
        assertEquals("GRACE_PERIOD", grace.getStatus());
        assertEquals("EXPIRED", expired.getStatus());
    }

    @Test
    void smartServicesCount11ActiveAnd4ComingSoonAndBindWithRoi() {
        List<VlsServiceCatalog> skus = new ArrayList<VlsServiceCatalog>();
        for (int i = 1; i <= 11; i++) {
            VlsServiceCatalog s = new VlsServiceCatalog();
            s.setSkuCode("SS-ACT-" + i);
            s.setName("Active " + i);
            s.setStatus("ACTIVE");
            s.setRouteMode("CLOUD_AI");
            skus.add(s);
        }
        for (int i = 1; i <= 4; i++) {
            VlsServiceCatalog s = new VlsServiceCatalog();
            s.setSkuCode("SS-SOON-" + i);
            s.setName("Soon " + i);
            s.setStatus("COMING_SOON");
            skus.add(s);
        }
        when(catalogMapper.selectList(any())).thenReturn(skus);
        when(entitlementMapper.selectList(any())).thenReturn(Collections.emptyList());
        when(smartBindingMapper.selectList(any())).thenReturn(Collections.emptyList());

        Map<String, Object> view = smartServiceMallService.listServicesWithStatus(null);
        assertEquals(11, view.get("activeCount"));
        assertEquals(4, view.get("comingSoonCount"));

        VlsServiceCatalog crowdSku = new VlsServiceCatalog();
        crowdSku.setSkuCode("SS-CROWD-COUNT");
        crowdSku.setStatus("ACTIVE");
        crowdSku.setRouteMode("CLOUD_AI");
        when(catalogMapper.selectOne(any())).thenReturn(crowdSku);

        VlsDeviceEntitlement ent = new VlsDeviceEntitlement();
        ent.setId("ent-ss-1");
        ent.setTenantId("tenant-server");
        ent.setStatus("ACTIVE");
        when(entitlementMapper.selectOne(any())).thenReturn(ent);
        when(smartBindingMapper.selectOne(any())).thenReturn(null);

        SmartServiceMallService.DeviceBindingInput bindReq = new SmartServiceMallService.DeviceBindingInput();
        bindReq.setDeviceId("cam-1");
        bindReq.setDeviceName("入口摄像机");
        bindReq.setRoiPolygons(Collections.singletonList(Arrays.asList(0.1, 0.1, 0.9, 0.9)));

        List<VlsSmartServiceBinding> bindings = smartServiceMallService.bindDevices("SS-CROWD-COUNT",
                Collections.singletonList(bindReq));
        assertEquals(1, bindings.size());
        assertEquals("PENDING_GPU_BINDING", bindings.get(0).getDispatchStatus());
    }

    @Test
    void workspaceApprovalsReturnRealCountsInsteadOfHardcodedMocks() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), any(Object.class)))
                .thenReturn(2L, 5L, 9L, 2L);
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), any(Object.class), any(Object.class)))
                .thenReturn(2L, 3L, 4L);
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), any(Object.class), any(Object.class), any(Object.class)))
                .thenReturn(1L, 1L, 2L);
        when(jdbcTemplate.queryForList(anyString(), any(Object.class), any(Object.class), any(Object.class)))
                .thenReturn(Collections.<Map<String, Object>>singletonList(
                        Collections.<String, Object>singletonMap("deviceName", "东门球机")));

        Map<String, Object> summary = approvalService.getSummary();
        assertEquals(2L, summary.get("pendingCount"));
        assertEquals(5L, summary.get("approvedCount"));
        assertEquals(9L, summary.get("totalCount"));
        assertEquals(1L, summary.get("pendingDeltaYesterday"));

        Map<String, Object> pending = approvalService.listPending(1, 10);
        assertEquals(2L, pending.get("total"));
        assertEquals(1, ((List<?>) pending.get("records")).size());
    }

    @Test
    void renewCardExtendsExpiryAndMaintainsActiveStatus() {
        Date future = Date.from(LocalDateTime.now().plusDays(10).atZone(ZoneId.systemDefault()).toInstant());
        VlsSimCard card = new VlsSimCard();
        card.setId("sim-1");
        card.setTenantId("tenant-server");
        card.setIccid("8986040100001");
        card.setMonthlyQuotaMb(51200L);
        card.setUsedMb(10240L);
        card.setStatus("ACTIVE");
        card.setExpiresAt(future);
        card.setDelFlag("0");
        when(simCardMapper.selectOne(any())).thenReturn(card);
        when(simCardMapper.updateById(any())).thenReturn(1);

        Map<String, Object> result = trafficPlanService.renewCard("sim-1", 60);
        VlsSimCard updated = (VlsSimCard) result.get("card");
        assertTrue(updated.getExpiresAt().after(Date.from(LocalDateTime.now().plusDays(65).atZone(ZoneId.systemDefault()).toInstant())));
        assertEquals("ACTIVE", updated.getStatus());
        verify(simCardMapper).updateById(any(VlsSimCard.class));
    }
}
