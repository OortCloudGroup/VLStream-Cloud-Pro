package com.ruoyi.vlstream.pro.iot;

import cn.hutool.json.JSONObject;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceShadow;
import com.ruoyi.vlstream.pro.iot.entity.IotNorthboundApp;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleTrigger;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceShadowMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotNorthboundAppMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProtocolCodecMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleAlarmLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotRuleTriggerMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotScheduleTaskMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotTraitTemplateMapper;
import com.ruoyi.vlstream.pro.iot.mqtt.VlsMqttV3Dispatcher;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotNorthboundAppService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotRouteSecretCipher;
import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.service.IotTemplateProtocolService;
import com.ruoyi.vlstream.pro.iot.service.WvpCameraEnrollmentService;
import com.ruoyi.vlstream.pro.iot.store.IotTelemetryStore;
import com.ruoyi.vlstream.test.vlstream.config.WvpVlStreamDeviceProperties;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@Tag("dev")
class IotUniversalTreeAndNorthboundTest {

    private Map<String, IotDevice> deviceStore;
    private Map<String, IotProduct> productStore;
    private Map<String, IotNorthboundApp> appStore;

    private IotDeviceMapper deviceMapper;
    private IotDeviceShadowMapper shadowMapper;
    private IotProductMapper productMapper;
    private IotThingModelMapper thingModelMapper;
    private IotNorthboundAppMapper appMapper;

    private IotProductService productService;
    private IotDeviceService deviceService;

    @BeforeAll
    static void initMybatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, IotDevice.class);
        TableInfoHelper.initTableInfo(assistant, IotProduct.class);
        TableInfoHelper.initTableInfo(assistant, IotNorthboundApp.class);
    }

    @BeforeEach
    void setUp() {
        deviceStore = new LinkedHashMap<String, IotDevice>();
        productStore = new LinkedHashMap<String, IotProduct>();
        appStore = new LinkedHashMap<String, IotNorthboundApp>();

        deviceMapper = mock(IotDeviceMapper.class);
        shadowMapper = mock(IotDeviceShadowMapper.class);
        productMapper = mock(IotProductMapper.class);
        thingModelMapper = mock(IotThingModelMapper.class);
        appMapper = mock(IotNorthboundAppMapper.class);

        wireStatefulDeviceMapper();
        wireStatefulProductMapper();
        wireStatefulAppMapper();

        productService = new IotProductService(
                productMapper, thingModelMapper, mock(IotTraitTemplateMapper.class),
                deviceMapper, new IotTslValidator(), mock(IotTemplateProtocolService.class));
        deviceService = new IotDeviceService(deviceMapper, shadowMapper, productService);
        setDeviceServiceProductMapper(deviceService, productMapper);

        TenantContextHolder.setTenantId("tenant-A");
        ProAuthContext.setTestActor("user-1", "alice", false);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        ProAuthContext.clearTestActor();
    }

    private static void setDeviceServiceProductMapper(IotDeviceService svc, IotProductMapper mapper) {
        try {
            java.lang.reflect.Field f = IotDeviceService.class.getDeclaredField("productMapper");
            f.setAccessible(true);
            f.set(svc, mapper);
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    private void wireStatefulDeviceMapper() {
        when(deviceMapper.selectByDeviceIdUnscoped(anyString())).thenAnswer(inv -> {
            String devId = inv.getArgument(0);
            IotDevice d = deviceStore.get(devId);
            return (d != null && "0".equals(d.getDelFlag())) ? d : null;
        });
        when(deviceMapper.insert(any(IotDevice.class))).thenAnswer(inv -> {
            IotDevice d = inv.getArgument(0);
            deviceStore.put(d.getDeviceId(), d);
            return 1;
        });
        when(deviceMapper.updateById(any(IotDevice.class))).thenAnswer(inv -> {
            IotDevice d = inv.getArgument(0);
            deviceStore.put(d.getDeviceId(), d);
            return 1;
        });
        when(deviceMapper.update(any(), any())).thenAnswer(inv -> {
            Object wrapper = inv.getArgument(1);
            if (wrapper instanceof AbstractWrapper) {
                AbstractWrapper<?, ?, ?> w = (AbstractWrapper<?, ?, ?>) wrapper;
                w.getSqlSegment();
                Collection<Object> vals = w.getParamNameValuePairs().values();
                for (IotDevice d : deviceStore.values()) {
                    if (vals.contains(d.getId())) {
                        d.setParentGatewayDeviceId(null);
                    }
                }
            }
            return 1;
        });
        when(deviceMapper.deleteById(any(Serializable.class))).thenAnswer(inv -> {
            Serializable id = inv.getArgument(0);
            String toRemove = null;
            for (Map.Entry<String, IotDevice> entry : deviceStore.entrySet()) {
                if (String.valueOf(id).equals(entry.getValue().getId())) {
                    toRemove = entry.getKey();
                    break;
                }
            }
            if (toRemove != null) {
                deviceStore.remove(toRemove);
            }
            return 1;
        });
        when(deviceMapper.selectOne(any())).thenAnswer(inv -> {
            AbstractWrapper<?, ?, ?> w = inv.getArgument(0);
            w.getSqlSegment();
            Collection<Object> vals = w.getParamNameValuePairs().values();
            String tenant = TenantContextHolder.getTenantId();
            for (IotDevice d : deviceStore.values()) {
                if ("0".equals(d.getDelFlag())
                        && vals.contains(d.getDeviceId())
                        && (tenant == null || vals.contains(d.getTenantId()))) {
                    return d;
                }
            }
            return null;
        });
        when(deviceMapper.selectList(any())).thenAnswer(inv -> {
            AbstractWrapper<?, ?, ?> w = inv.getArgument(0);
            String sql = w.getSqlSegment();
            Collection<Object> vals = w.getParamNameValuePairs().values();
            List<IotDevice> out = new ArrayList<IotDevice>();
            for (IotDevice d : deviceStore.values()) {
                if (!"0".equals(d.getDelFlag()) || !vals.contains(d.getTenantId())) {
                    continue;
                }
                if (sql != null && sql.contains("parent_gateway_device_id")) {
                    if (d.getParentGatewayDeviceId() != null && vals.contains(d.getParentGatewayDeviceId())) {
                        out.add(d);
                    }
                } else if (sql != null && sql.contains("product_id")) {
                    if (d.getProductId() != null && vals.contains(d.getProductId())) {
                        out.add(d);
                    }
                } else {
                    out.add(d);
                }
            }
            return out;
        });
        when(deviceMapper.selectCount(any())).thenAnswer(inv -> {
            AbstractWrapper<?, ?, ?> w = inv.getArgument(0);
            String sql = w.getSqlSegment();
            Collection<Object> vals = w.getParamNameValuePairs().values();
            long count = 0;
            for (IotDevice d : deviceStore.values()) {
                if (!"0".equals(d.getDelFlag()) || !vals.contains(d.getTenantId())) {
                    continue;
                }
                if (sql != null && sql.contains("parent_gateway_device_id")) {
                    if (d.getParentGatewayDeviceId() != null && vals.contains(d.getParentGatewayDeviceId())) {
                        count++;
                    }
                }
            }
            return count;
        });
        when(shadowMapper.selectList(any())).thenReturn(Collections.<IotDeviceShadow>emptyList());
    }

    private void wireStatefulProductMapper() {
        when(productMapper.selectOne(any())).thenAnswer(inv -> {
            AbstractWrapper<?, ?, ?> w = inv.getArgument(0);
            String sql = w.getSqlSegment();
            Collection<Object> vals = w.getParamNameValuePairs().values();
            for (IotProduct p : productStore.values()) {
                if (!"0".equals(p.getDelFlag()) || !vals.contains(p.getTenantId())) {
                    continue;
                }
                if (vals.contains(p.getId())) {
                    return p;
                }
                if (sql != null && sql.contains("product_key") && p.getProductKey() != null) {
                    for (Object v : vals) {
                        if (v instanceof String) {
                            String s = (String) v;
                            if (s.endsWith("%") && p.getProductKey().startsWith(s.substring(0, s.length() - 1))) {
                                return p;
                            }
                            if (p.getProductKey().equals(s)) {
                                return p;
                            }
                        }
                    }
                }
            }
            return null;
        });
        when(productMapper.selectList(any())).thenAnswer(inv -> {
            AbstractWrapper<?, ?, ?> w = inv.getArgument(0);
            w.getSqlSegment();
            Collection<Object> vals = w.getParamNameValuePairs().values();
            List<IotProduct> out = new ArrayList<IotProduct>();
            for (IotProduct p : productStore.values()) {
                if ("0".equals(p.getDelFlag()) && vals.contains(p.getTenantId())) {
                    out.add(p);
                }
            }
            return out;
        });
    }

    private void wireStatefulAppMapper() {
        when(appMapper.insert(any(IotNorthboundApp.class))).thenAnswer(inv -> {
            IotNorthboundApp app = inv.getArgument(0);
            appStore.put(app.getId(), app);
            return 1;
        });
        when(appMapper.updateById(any(IotNorthboundApp.class))).thenAnswer(inv -> {
            IotNorthboundApp app = inv.getArgument(0);
            appStore.put(app.getId(), app);
            return 1;
        });
        when(appMapper.deleteById(any(Serializable.class))).thenAnswer(inv -> {
            Serializable id = inv.getArgument(0);
            appStore.remove(String.valueOf(id));
            return 1;
        });
        when(appMapper.selectOne(any())).thenAnswer(inv -> {
            AbstractWrapper<?, ?, ?> w = inv.getArgument(0);
            w.getSqlSegment();
            Collection<Object> vals = w.getParamNameValuePairs().values();
            for (IotNorthboundApp app : appStore.values()) {
                if ("0".equals(app.getDelFlag()) && vals.contains(app.getId()) && vals.contains(app.getTenantId())) {
                    return app;
                }
            }
            return null;
        });
        when(appMapper.selectList(any())).thenAnswer(inv -> {
            AbstractWrapper<?, ?, ?> w = inv.getArgument(0);
            w.getSqlSegment();
            Collection<Object> vals = w.getParamNameValuePairs().values();
            List<IotNorthboundApp> out = new ArrayList<IotNorthboundApp>();
            for (IotNorthboundApp app : appStore.values()) {
                if ("0".equals(app.getDelFlag()) && vals.contains(app.getTenantId())) {
                    out.add(app);
                }
            }
            return out;
        });
    }

    private IotProduct seedProduct(String id, String key, String name, String nodeType, String traitsJson) {
        IotProduct p = new IotProduct();
        p.setId(id);
        p.setTenantId("tenant-A");
        p.setProductKey(key);
        p.setName(name);
        p.setNodeType(nodeType);
        p.setProtocolType("VLS_MQTT_V3");
        p.setTraitCodesJson(traitsJson);
        p.setPublishedVersion(1);
        p.setDelFlag("0");
        productStore.put(id, p);
        return p;
    }

    @Test
    void directAndCameraMainDevicesCanMountSubDevicesAndCascadeOffline() {
        IotProduct camProd = seedProduct("prod-cam", "VLS-AI-IPC", "AI 摄像机", "DIRECT", "[\"basic_hardware\",\"video_stream\"]");
        IotProduct subProd = seedProduct("prod-sub", "SMART-SWITCH", "智能开关子设备", "SUB_DEVICE", "[\"basic_hardware\"]");

        IotDevice cam = new IotDevice();
        cam.setDeviceId("cam-01");
        cam.setProductId(camProd.getId());
        cam.setDeviceName("大厅主摄像机");
        cam.setNodeType("DIRECT");
        deviceService.registerDevice(cam);

        // Level 2: SUB_DEVICE mounted under DIRECT camera (previously blocked by GATEWAY-only rule)
        IotDevice child = new IotDevice();
        child.setDeviceId("relay-01");
        child.setProductId(subProd.getId());
        child.setDeviceName("RS485 报警继电器");
        child.setNodeType("SUB_DEVICE");
        child.setParentGatewayDeviceId("cam-01");
        IotDevice savedChild = deviceService.registerDevice(child);
        assertEquals("cam-01", savedChild.getParentGatewayDeviceId());

        // Level 3: grandchild mounted under level-2 node
        IotDevice grandChild = new IotDevice();
        grandChild.setDeviceId("sensor-01");
        grandChild.setProductId(subProd.getId());
        grandChild.setDeviceName("温湿度探头");
        grandChild.setNodeType("SUB_DEVICE");
        grandChild.setParentGatewayDeviceId("relay-01");
        assertDoesNotThrow(() -> deviceService.registerDevice(grandChild));

        // Level 4: exceeds MAX_CASCADE_DEPTH = 3 -> rejected
        IotDevice level4 = new IotDevice();
        level4.setDeviceId("too-deep-01");
        level4.setProductId(subProd.getId());
        level4.setDeviceName("四级设备");
        level4.setNodeType("SUB_DEVICE");
        level4.setParentGatewayDeviceId("sensor-01");
        assertThrows(ServiceException.class, () -> deviceService.registerDevice(level4));

        // Self-mount and cycle A -> B -> C -> A rejected
        ServiceException selfEx = assertThrows(ServiceException.class,
                () -> deviceService.attachSubDevice("cam-01", "cam-01"));
        assertTrue(selfEx.getMessage().contains("自身"));

        ServiceException cycleEx = assertThrows(ServiceException.class,
                () -> deviceService.attachSubDevice("sensor-01", "cam-01"));
        assertTrue(cycleEx.getMessage().contains("成环"));

        // Mark all online then offline DIRECT root -> recursively marks children and grandchildren offline
        deviceService.updateOnlineStatus("tenant-A", "cam-01", "ONLINE", new Date());
        deviceService.updateOnlineStatus("tenant-A", "relay-01", "ONLINE", new Date());
        deviceService.updateOnlineStatus("tenant-A", "sensor-01", "ONLINE", new Date());

        deviceService.updateOnlineStatus("tenant-A", "cam-01", "OFFLINE", new Date());
        assertEquals("OFFLINE", deviceStore.get("cam-01").getOnlineStatus());
        assertEquals("OFFLINE", deviceStore.get("relay-01").getOnlineStatus());
        assertEquals("OFFLINE", deviceStore.get("sensor-01").getOnlineStatus());

        // Unified tree & graph verification
        Map<String, Object> excludedTreeRes = deviceService.listDeviceTree(null, null, null, null, true);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> nonVideoItems = (List<Map<String, Object>>) excludedTreeRes.get("items");
        @SuppressWarnings("unchecked")
        Map<String, Object> nonVideoSummary = (Map<String, Object>) excludedTreeRes.get("summary");
        assertEquals(1, nonVideoItems.size());
        assertEquals("relay-01", nonVideoItems.get(0).get("deviceId"));
        assertEquals("cam-01", nonVideoItems.get(0).get("parentDeviceId"));
        assertEquals("大厅主摄像机", nonVideoItems.get(0).get("parentDeviceName"));
        assertEquals(Boolean.TRUE, nonVideoItems.get(0).get("parentIsVideoDevice"));
        assertEquals(2, nonVideoSummary.get("total"));
        assertEquals(0, nonVideoSummary.get("videoCount"));

        Map<String, Object> fullTreeRes = deviceService.listDeviceTree(null, null, null, null, false);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> fullItems = (List<Map<String, Object>>) fullTreeRes.get("items");
        @SuppressWarnings("unchecked")
        Map<String, Object> fullSummary = (Map<String, Object>) fullTreeRes.get("summary");
        assertEquals(1, fullItems.size());
        assertEquals("cam-01", fullItems.get(0).get("deviceId"));
        assertEquals(3, fullSummary.get("total"));

        Map<String, Object> graph = deviceService.getUnifiedDeviceGraph(null, null, null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> edges = (List<Map<String, Object>>) graph.get("edges");
        assertEquals(2, edges.size());
    }

    @Test
    void deleteMainDeviceWithChildrenIsBlockedAndDetachUnblocks() {
        IotProduct directProd = seedProduct("prod-dir", "ENV-TH", "主控盒", "DIRECT", "[\"basic_hardware\"]");
        IotProduct subProd = seedProduct("prod-sub", "SMART-SW", "子开关", "SUB_DEVICE", "[\"basic_hardware\"]");

        IotDevice parent = new IotDevice();
        parent.setDeviceId("box-01");
        parent.setProductId(directProd.getId());
        parent.setDeviceName("边缘控制盒");
        parent.setNodeType("DIRECT");
        deviceService.registerDevice(parent);

        IotDevice sub = new IotDevice();
        sub.setDeviceId("sw-sub-01");
        sub.setProductId(subProd.getId());
        sub.setDeviceName("排风开关");
        sub.setNodeType("SUB_DEVICE");
        sub.setParentGatewayDeviceId("box-01");
        deviceService.registerDevice(sub);

        ServiceException blocked = assertThrows(ServiceException.class, () -> deviceService.deleteDevice("box-01"));
        assertEquals(400, blocked.getCode().intValue());

        IotDevice detached = deviceService.detachSubDevice("sw-sub-01");
        assertNull(detached.getParentGatewayDeviceId());

        assertDoesNotThrow(() -> deviceService.deleteDevice("box-01"));
        assertFalse(deviceStore.containsKey("box-01"));
    }

    @Test
    void mqttV3AllowsDirectMainDeviceToProxyAndReportSubDevices() {
        IotDevice directCam = new IotDevice();
        directCam.setDeviceId("cam-main-1");
        directCam.setTenantId("tenant-A");
        directCam.setProductId("prod-cam");
        directCam.setNodeType("DIRECT");
        directCam.setTenantBindingProof("sig-cam");
        directCam.setDelFlag("0");

        IotDevice sub = new IotDevice();
        sub.setDeviceId("alarm-sub-1");
        sub.setTenantId("tenant-A");
        sub.setProductId("prod-alarm");
        sub.setNodeType("SUB_DEVICE");
        sub.setParentGatewayDeviceId("cam-main-1");
        sub.setTenantBindingProof("sig-sub");
        sub.setDelFlag("0");

        deviceStore.put("cam-main-1", directCam);
        deviceStore.put("alarm-sub-1", sub);

        IotProductService mockProdSvc = mock(IotProductService.class);
        when(mockProdSvc.resolveEffectiveTslJson("prod-alarm", "tenant-A"))
                .thenReturn("{\"properties\":[{\"identifier\":\"alarm_state\",\"dataType\":\"BOOL\",\"accessMode\":\"rw\",\"specs\":{}}],\"events\":[],\"services\":[]}");
        IotShadowService mockShadowSvc = mock(IotShadowService.class);
        when(mockShadowSvc.updateReported(eq("tenant-A"), eq("alarm-sub-1"), any()))
                .thenReturn(Collections.<String, Object>singletonMap("reportedVersion", 1L));

        VlsMqttV3Dispatcher dispatcher = new VlsMqttV3Dispatcher(
                deviceMapper, deviceService, mockProdSvc, new IotTslValidator(),
                mockShadowSvc, mock(IotTelemetryStore.class), mock(IotCommandService.class), mock(IotRuleEngineService.class));

        JSONObject statusReply = dispatcher.dispatch("vlstream/v3.0/dev/cam-main-1/up",
                "{\"protocolVersion\":\"3.0\",\"messageId\":\"s1\",\"deviceId\":\"cam-main-1\",\"tenantBindingProof\":\"sig-cam\",\"action\":\"gateway.subdev.status\",\"data\":{\"subDevices\":[{\"subDeviceId\":\"alarm-sub-1\",\"onlineStatus\":\"ONLINE\"}]}}");
        assertEquals(200, statusReply.getInt("code"));
        assertEquals(1, statusReply.getJSONObject("data").getInt("updatedCount"));

        JSONObject proxyReply = dispatcher.dispatch("vlstream/v3.0/dev/cam-main-1/up",
                "{\"protocolVersion\":\"3.0\",\"messageId\":\"s2\",\"deviceId\":\"cam-main-1\",\"tenantBindingProof\":\"sig-cam\",\"action\":\"gateway.subdev.proxy\",\"data\":{\"subDeviceId\":\"alarm-sub-1\",\"action\":\"property.report\",\"payload\":{\"alarm_state\":true}}}");
        assertEquals(200, proxyReply.getInt("code"));

        JSONObject subRejected = dispatcher.dispatch("vlstream/v3.0/dev/alarm-sub-1/up",
                "{\"protocolVersion\":\"3.0\",\"messageId\":\"s3\",\"deviceId\":\"alarm-sub-1\",\"tenantBindingProof\":\"sig-sub\",\"action\":\"gateway.subdev.proxy\",\"data\":{\"subDeviceId\":\"cam-main-1\",\"action\":\"property.report\",\"payload\":{}}}");
        assertEquals(403, subRejected.getInt("code"));
    }

    @Test
    void referencedTriggersListsCrossModelLinksForTargetProduct() {
        IotProduct sensorProd = seedProduct("prod-sensor", "ENV-TH", "温湿度传感器", "DIRECT", "[]");
        IotProduct relayProd = seedProduct("prod-relay", "RELAY-SW", "智能排风开关", "DIRECT", "[]");

        IotDevice relayDev = new IotDevice();
        relayDev.setId("d-relay");
        relayDev.setTenantId("tenant-A");
        relayDev.setDeviceId("relay-fan-01");
        relayDev.setDeviceName("机房排风扇");
        relayDev.setProductId(relayProd.getId());
        relayDev.setDelFlag("0");
        deviceStore.put(relayDev.getDeviceId(), relayDev);

        IotRuleTrigger crossTrigger = new IotRuleTrigger();
        crossTrigger.setId("trig-1");
        crossTrigger.setTenantId("tenant-A");
        crossTrigger.setProductId(sensorProd.getId());
        crossTrigger.setName("高温联动排风");
        crossTrigger.setIdentifier("temperature");
        crossTrigger.setConditionOp("GT");
        crossTrigger.setThresholdX(38.0);
        crossTrigger.setLinkageEnabled(1);
        crossTrigger.setLinkageTargetDeviceId("relay-fan-01");
        crossTrigger.setLinkageServiceIdentifier("toggle_relay");
        crossTrigger.setEnabled(1);
        crossTrigger.setDelFlag("0");

        IotRuleTriggerMapper triggerMapper = mock(IotRuleTriggerMapper.class);
        when(triggerMapper.selectList(any())).thenReturn(Collections.singletonList(crossTrigger));

        IotRuleEngineService ruleEngine = new IotRuleEngineService(
                triggerMapper,
                mock(IotRuleAlarmLogMapper.class),
                mock(IotScheduleTaskMapper.class),
                mock(IotRouteRuleMapper.class),
                mock(IotProtocolCodecMapper.class),
                productService,
                new IotTslValidator(),
                new IotSecurityGuard(),
                mock(IotCommandService.class));
        ruleEngine.setDeviceMapper(deviceMapper);
        ruleEngine.setProductMapper(productMapper);

        List<Map<String, Object>> refs = ruleEngine.listReferencedTriggers(relayProd.getId());
        assertEquals(1, refs.size());
        assertEquals(Boolean.TRUE, refs.get(0).get("crossModel"));
        assertEquals("温湿度传感器", refs.get(0).get("sourceProductName"));
        assertEquals("toggle_relay", refs.get(0).get("linkageServiceIdentifier"));
        assertEquals("机房排风扇", refs.get(0).get("linkageTargetDeviceName"));
    }

    @Test
    void northboundAppEncryptsSecretMasksOnListBlocksSsrfAndTogglesSubscription() {
        IotProduct p1 = seedProduct("prod-1", "ENV-TH", "温湿度传感器", "DIRECT", "[]");
        IotProduct p2 = seedProduct("prod-2", "AI-CAM", "AI 摄像机", "DIRECT", "[]");

        IotNorthboundAppService appService = new IotNorthboundAppService(
                appMapper, new IotRouteSecretCipher(), new IotSecurityGuard(), productService);

        // SSRF check rejects loopback webhook
        IotNorthboundAppService.AppUpsertRequest badReq = new IotNorthboundAppService.AppUpsertRequest();
        badReq.setAppName("本地回环测试");
        badReq.setWebhookUrl("http://127.0.0.1:8080/hook");
        assertThrows(ServiceException.class, () -> appService.createApp(badReq));

        // Valid create returns plainAppSecret once and encrypts at rest
        IotNorthboundAppService.AppUpsertRequest req = new IotNorthboundAppService.AppUpsertRequest();
        req.setAppName("第三方智慧楼宇平台");
        req.setWebhookUrl("https://open.example.invalid/webhook");
        req.setSubscribedProductIds(Arrays.asList(p1.getId()));
        Map<String, Object> created = appService.createApp(req);

        String plainSecret = (String) created.get("plainAppSecret");
        assertNotNull(plainSecret);
        assertTrue(plainSecret.startsWith("sk_"));
        String appId = (String) created.get("id");
        assertTrue(appStore.get(appId).getAppSecretEnc().startsWith(IotRouteSecretCipher.ENC_PREFIX));

        // listApps never leaks plaintext secret
        List<Map<String, Object>> listed = appService.listApps(p1.getId());
        assertEquals(1, listed.size());
        assertNull(listed.get(0).get("plainAppSecret"));
        assertEquals(IotRouteSecretCipher.MASK_PLACEHOLDER, listed.get(0).get("appSecretMasked"));
        assertEquals(Boolean.TRUE, listed.get(0).get("subscribedToProduct"));

        // Toggle subscription for p2
        Map<String, Object> subscribedP2 = appService.toggleProductSubscription(appId, p2.getId(), true);
        assertEquals(Boolean.TRUE, subscribedP2.get("subscribedToProduct"));
        @SuppressWarnings("unchecked")
        List<String> subIds = (List<String>) subscribedP2.get("subscribedProductIds");
        assertEquals(2, subIds.size());

        // Rotate secret generates a new plainAppSecret once
        Map<String, Object> rotated = appService.rotateSecret(appId);
        assertNotNull(rotated.get("plainAppSecret"));
        assertNotEquals(plainSecret, rotated.get("plainAppSecret"));

        // Ensure camera registration works cleanly
        WvpCameraEnrollmentService enrollment = new WvpCameraEnrollmentService(
                deviceMapper, shadowMapper, productMapper, productService,
                new WvpVlStreamDeviceProperties(), mock(JdbcTemplate.class));
        seedProduct("prod-cam-tpl", "VLS-AI-IPC", "AI 摄像机", "DIRECT", "[\"video_stream\"]");
        IotDevice ensured = enrollment.ensureCameraDevice("cam-rtsp-9", "门口RTSP枪机", "RTSP", "9", "rtsp://192.0.2.10/live");
        assertEquals("cam-rtsp-9", ensured.getDeviceId());
        assertTrue(ensured.getExternalAdapterRefJson().contains("\"wvpProtocol\":\"RTSP\""));
    }
}
