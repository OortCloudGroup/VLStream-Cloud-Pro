package com.ruoyi.vlstream.pro.iot;

import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotProtocolCodec;
import com.ruoyi.vlstream.pro.iot.entity.IotRouteRule;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleAlarmLog;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleTrigger;
import com.ruoyi.vlstream.pro.iot.entity.IotScheduleLog;
import com.ruoyi.vlstream.pro.iot.entity.IotScheduleTask;
import com.ruoyi.vlstream.pro.iot.entity.IotThingModel;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleAlarmLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleTriggerMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleTaskMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotTraitTemplateMapper;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotScheduleDispatcherJob;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.service.IotTemplateProtocolService;
import com.ruoyi.vlstream.pro.iot.service.IotWebhookDispatcher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("dev")
class IotRuleEngineAndSecurityTest {

    private IotRuleTriggerMapper triggerMapper;
    private IotRuleAlarmLogMapper alarmLogMapper;
    private IotScheduleTaskMapper scheduleTaskMapper;
    private IotRouteRuleMapper routeRuleMapper;
    private IotProtocolCodecMapper codecMapper;
    private IotProductMapper productMapper;
    private IotThingModelMapper thingModelMapper;
    private IotCommandService commandService;
    private IotSecurityGuard securityGuard;
    private IotRuleEngineService ruleEngineService;

    @BeforeEach
    void setUp() {
        triggerMapper = mock(IotRuleTriggerMapper.class);
        alarmLogMapper = mock(IotRuleAlarmLogMapper.class);
        scheduleTaskMapper = mock(IotScheduleTaskMapper.class);
        routeRuleMapper = mock(IotRouteRuleMapper.class);
        codecMapper = mock(IotProtocolCodecMapper.class);
        productMapper = mock(IotProductMapper.class);
        thingModelMapper = mock(IotThingModelMapper.class);
        commandService = mock(IotCommandService.class);
        securityGuard = new IotSecurityGuard();

        IotProductService productService = new IotProductService(
                productMapper, thingModelMapper, mock(IotTraitTemplateMapper.class),
                mock(IotDeviceMapper.class), new IotTslValidator(), mock(IotTemplateProtocolService.class));

        ruleEngineService = new IotRuleEngineService(
                triggerMapper, alarmLogMapper, scheduleTaskMapper, routeRuleMapper,
                codecMapper, productService, new IotTslValidator(), securityGuard, commandService);

        TenantContextHolder.setTenantId("tenant-A");
        ProAuthContext.setTestActor("user-1", "alice", false);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        ProAuthContext.clearTestActor();
    }

    @Test
    void blocksSsrfInternalUrlsAndAllowsPublicOrWhitelistedHosts() {
        assertThrows(ServiceException.class, () -> securityGuard.validateWebhookUrl("http://127.0.0.1:8080/hook"));
        assertThrows(ServiceException.class, () -> securityGuard.validateWebhookUrl("http://localhost/hook"));
        assertThrows(ServiceException.class, () -> securityGuard.validateWebhookUrl("http://169.254.169.254/latest/meta-data"));
        assertThrows(ServiceException.class, () -> securityGuard.validateWebhookUrl("https://10.0.0.5/api"));
        assertThrows(ServiceException.class, () -> securityGuard.validateWebhookUrl("https://192.168.1.10/api"));
        assertThrows(ServiceException.class, () -> securityGuard.validateWebhookUrl("http://[::1]:8080/api"));

        assertDoesNotThrow(() -> securityGuard.validateWebhookUrl("https://webhook.example.invalid/callback",
                Collections.<String>emptySet()));
        assertDoesNotThrow(() -> securityGuard.validateWebhookUrl("http://127.0.0.1:9000/hook",
                Collections.singleton("127.0.0.1")));
    }

    @Test
    void permanentlyRejectsNativeSoAndDllCodecsAndUnsafeOssPaths() {
        IotProduct prod = new IotProduct();
        prod.setId("prod-1");
        prod.setTenantId("tenant-A");
        when(productMapper.selectOne(any())).thenReturn(prod);

        IotProtocolCodec soCodec = new IotProtocolCodec();
        soCodec.setName("parser.so");
        soCodec.setCodecType("SANDBOX_SCRIPT");
        assertThrows(ServiceException.class, () -> ruleEngineService.saveCodec("prod-1", soCodec));

        IotProtocolCodec dllCodec = new IotProtocolCodec();
        dllCodec.setName("decoder");
        dllCodec.setCodecType("NATIVE_DLL");
        assertThrows(ServiceException.class, () -> ruleEngineService.saveCodec("prod-1", dllCodec));

        assertThrows(ServiceException.class, () ->
            securityGuard.validateCodecDefinition("TAG_RULE", "bad", "[H:decoder.dylib]"));
        assertThrows(ServiceException.class, () ->
            securityGuard.validateCodecDefinition("SANDBOX_SCRIPT", "bad", "var file = 'driver.exe';"));

        assertThrows(ServiceException.class, () -> securityGuard.validateOssFileRoute("minio-default", "tenant-A", "../../etc/passwd"));
        assertThrows(ServiceException.class, () -> securityGuard.validateOssFileRoute("minio-default", "tenant-A", "C:\\Windows\\system32"));
        assertEquals("tenant/tenant-A/iot/sensors/2026",
                securityGuard.validateOssFileRoute("minio-default", "tenant-A", "sensors/2026"));
    }

    @Test
    void enforcesCooldownAndMaxLinkageDepthGuard() {
        IotRuleTrigger trigger = new IotRuleTrigger();
        trigger.setId("trg-1");
        trigger.setTenantId("tenant-A");
        trigger.setProductId("prod-1");
        trigger.setIdentifier("temperature");
        trigger.setConditionOp("GT");
        trigger.setThresholdX(40.0);
        trigger.setCooldownSeconds(120);
        trigger.setLinkageEnabled(1);
        trigger.setLinkageTargetDeviceId("sw-01");
        trigger.setLinkageServiceIdentifier("toggle_relay");
        trigger.setEnabled(1);

        when(triggerMapper.selectList(any())).thenReturn(Collections.singletonList(trigger));

        // Depth > 3 immediately aborts without evaluating
        List<IotRuleAlarmLog> aborted = ruleEngineService.evaluateTelemetry("tenant-A", "prod-1", "th-01",
                Collections.<String, Object>singletonMap("temperature", 55.0), 4);
        assertTrue(aborted.isEmpty());
        verifyNoInteractions(alarmLogMapper);

        // Depth 0 triggers alarm and linkage
        List<IotRuleAlarmLog> fired = ruleEngineService.evaluateTelemetry("tenant-A", "prod-1", "th-01",
                Collections.<String, Object>singletonMap("temperature", 55.0), 0);
        assertEquals(1, fired.size());
        verify(commandService).invokeServiceScoped(eq("tenant-A"), eq("sw-01"), eq("toggle_relay"), any(), any());

        // Second evaluation inside 120s cooldown is suppressed
        trigger.setLastTriggeredAt(new Date());
        List<IotRuleAlarmLog> suppressed = ruleEngineService.evaluateTelemetry("tenant-A", "prod-1", "th-01",
                Collections.<String, Object>singletonMap("temperature", 60.0), 0);
        assertTrue(suppressed.isEmpty());
    }

    @Test
    void requiresValidTslIdentifierWhenCreatingTriggerAndValidatesRoute() {
        IotProduct prod = new IotProduct();
        prod.setId("prod-1");
        prod.setTenantId("tenant-A");
        IotThingModel tm = new IotThingModel();
        tm.setState("PUBLISHED");
        tm.setTslJson("{\"properties\":[{\"identifier\":\"temperature\",\"dataType\":\"DOUBLE\",\"accessMode\":\"r\",\"specs\":{}}],\"events\":[],\"services\":[]}");

        when(productMapper.selectOne(any())).thenReturn(prod);
        when(thingModelMapper.selectList(any())).thenReturn(Collections.singletonList(tm));

        IotRuleTrigger missingField = new IotRuleTrigger();
        missingField.setName("Bad Trigger");
        missingField.setIdentifier("non_existent_field");
        assertThrows(ServiceException.class, () -> ruleEngineService.saveTrigger("prod-1", missingField));

        IotRouteRule badWebhook = new IotRouteRule();
        badWebhook.setName("Internal Hook");
        badWebhook.setRouteType("API_WEBHOOK");
        badWebhook.setConfigJson("{\"url\":\"http://169.254.169.254/hook\"}");
        assertThrows(ServiceException.class, () -> ruleEngineService.saveRoute("prod-1", badWebhook));
    }

    @Test
    void scheduleDispatcherExecutesDueTaskOnceAndWritesScheduleLog() {
        IotScheduleLogMapper scheduleLogMapper = mock(IotScheduleLogMapper.class);
        IotDeviceMapper deviceMapper = mock(IotDeviceMapper.class);
        IotProductService productService = new IotProductService(
                productMapper, thingModelMapper, mock(IotTraitTemplateMapper.class),
                deviceMapper, new IotTslValidator(), mock(IotTemplateProtocolService.class));
        IotScheduleDispatcherJob dispatcherJob = new IotScheduleDispatcherJob(
                scheduleTaskMapper, scheduleLogMapper, deviceMapper, productService, commandService);

        IotScheduleTask task = new IotScheduleTask();
        task.setId("65ffcc6f-3d2f-4050-973f-3f5b1f55eafd");
        task.setTenantId("tenant-A");
        task.setProductId("prod-1");
        task.setExecMode("RECURRING");
        task.setCycleType("DAILY");
        task.setIntervalDays(1);
        task.setTriggerTime("09:30:00");
        task.setTimezone("Asia/Shanghai");
        task.setTargetDeviceScope("ALL_PRODUCT_DEVICES");
        task.setServiceIdentifier("reboot");
        task.setCommandPayloadJson("{}");
        task.setEnabled(1);

        IotDevice dev = new IotDevice();
        dev.setDeviceId("e2e-th-very-long-device-identifier-001");
        dev.setTenantId("tenant-A");
        dev.setProductId("prod-1");

        IotDeviceCommandLog cmdLog = new IotDeviceCommandLog();
        cmdLog.setMessageId("sched-msg-1");

        when(scheduleTaskMapper.selectEnabledTasksUnscoped()).thenReturn(Collections.singletonList(task));
        when(deviceMapper.selectList(any())).thenReturn(Collections.singletonList(dev));
        ArgumentCaptor<String> msgIdCaptor = ArgumentCaptor.forClass(String.class);
        when(commandService.invokeServiceScoped(eq("tenant-A"), eq("e2e-th-very-long-device-identifier-001"), eq("reboot"), any(), msgIdCaptor.capture()))
                .thenReturn(cmdLog);

        ZonedDateTime dueAt = ZonedDateTime.of(2026, 12, 9, 10, 0, 0, 0, ZoneId.of("Asia/Shanghai"));
        assertEquals(1, dispatcherJob.dispatchDueTasks(dueAt));
        String generatedMsgId = msgIdCaptor.getValue();
        assertNotNull(generatedMsgId);
        assertTrue(generatedMsgId.startsWith("sched-"));
        assertTrue(generatedMsgId.length() <= 64, "message_id must fit varchar(64), got " + generatedMsgId.length());
        verify(scheduleLogMapper).insert(any(IotScheduleLog.class));
        assertNotNull(task.getLastRunAt());

        // Subsequent poll on the same day after trigger time must not re-fire the daily task
        assertEquals(0, dispatcherJob.dispatchDueTasks(dueAt.plusMinutes(5)));
    }

    @Test
    void webhookDispatcherRevalidatesSsrfAndPostsJsonPayload() {
        IotWebhookDispatcher dispatcher = new IotWebhookDispatcher(routeRuleMapper, securityGuard);
        AtomicReference<String> deliveredUrl = new AtomicReference<String>();
        AtomicReference<String> deliveredBody = new AtomicReference<String>();
        dispatcher.setHttpSender((url, jsonBody, secret) -> {
            deliveredUrl.set(url);
            deliveredBody.set(jsonBody);
            return 200;
        });

        IotRouteRule ssrfRule = new IotRouteRule();
        ssrfRule.setId("route-ssrf");
        ssrfRule.setRouteType("API_WEBHOOK");
        ssrfRule.setConfigJson("{\"url\":\"http://169.254.169.254/latest/meta-data\"}");

        IotRouteRule validRule = new IotRouteRule();
        validRule.setId("route-ok");
        validRule.setRouteType("API_WEBHOOK");
        validRule.setConfigJson("{\"url\":\"https://hooks.example.invalid/vls\",\"secret\":\"s3cr3t\"}");

        when(routeRuleMapper.selectList(any())).thenReturn(Arrays.asList(ssrfRule, validRule));

        int delivered = dispatcher.dispatchTelemetrySync(
                "tenant-A", "prod-1", "th-01",
                Collections.<String, Object>singletonMap("temperature", 62.5),
                Collections.<IotRuleAlarmLog>emptyList());
        assertEquals(1, delivered);
        assertEquals("https://hooks.example.invalid/vls", deliveredUrl.get());
        assertTrue(deliveredBody.get().contains("\"temperature\":62.5"));
    }

    @Test
    void resolveLatestTslPrefersDraftWhileEffectivePrefersPublished() {
        IotThingModel draft = new IotThingModel();
        draft.setVersion(2);
        draft.setState("DRAFT");
        draft.setTslJson("{\"properties\":[{\"identifier\":\"deployed_models\",\"dataType\":\"JSON\",\"accessMode\":\"r\",\"specs\":{}}],\"events\":[],\"services\":[]}");

        IotThingModel published = new IotThingModel();
        published.setVersion(1);
        published.setState("PUBLISHED");
        published.setTslJson("{\"properties\":[{\"identifier\":\"temperature\",\"dataType\":\"DOUBLE\",\"accessMode\":\"r\",\"specs\":{}}],\"events\":[],\"services\":[]}");

        when(thingModelMapper.selectList(any())).thenReturn(Arrays.asList(draft, published));
        IotProductService productService = new IotProductService(
                productMapper, thingModelMapper, mock(IotTraitTemplateMapper.class),
                mock(IotDeviceMapper.class), new IotTslValidator(), mock(IotTemplateProtocolService.class));

        assertTrue(productService.resolveLatestTslJson("prod-1", "tenant-A").contains("deployed_models"));
        assertTrue(productService.resolveEffectiveTslJson("prod-1", "tenant-A").contains("temperature"));
        assertFalse(productService.resolveEffectiveTslJson("prod-1", "tenant-A").contains("deployed_models"));
    }
}
