package com.ruoyi.vlstream.pro.iot;

import cn.hutool.json.JSONObject;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceShadow;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotTelemetryRecord;
import com.ruoyi.vlstream.pro.iot.entity.IotThingModel;
import com.ruoyi.vlstream.pro.iot.entity.IotTraitTemplate;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceCommandLogMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceShadowMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotTelemetryRecordMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotThingModelMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotTraitTemplateMapper;
import com.ruoyi.vlstream.pro.iot.service.IotCommandService;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotShadowService;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import com.ruoyi.vlstream.pro.iot.service.IotTemplateProtocolService;
import com.ruoyi.vlstream.pro.iot.store.MysqlIotTelemetryStoreImpl;
import com.ruoyi.vlstream.pro.iot.store.TelemetryPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("dev")
class IotCoreServiceTest {

    private IotProductMapper productMapper;
    private IotThingModelMapper thingModelMapper;
    private IotTraitTemplateMapper traitTemplateMapper;
    private IotDeviceMapper deviceMapper;
    private IotDeviceShadowMapper shadowMapper;
    private IotDeviceCommandLogMapper commandLogMapper;
    private IotTelemetryRecordMapper telemetryRecordMapper;
    private IotTslValidator tslValidator;

    private IotProductService productService;
    private IotDeviceService deviceService;
    private IotShadowService shadowService;
    private IotCommandService commandService;
    private MysqlIotTelemetryStoreImpl telemetryStore;

    @BeforeEach
    void setUp() {
        productMapper = mock(IotProductMapper.class);
        thingModelMapper = mock(IotThingModelMapper.class);
        traitTemplateMapper = mock(IotTraitTemplateMapper.class);
        deviceMapper = mock(IotDeviceMapper.class);
        shadowMapper = mock(IotDeviceShadowMapper.class);
        commandLogMapper = mock(IotDeviceCommandLogMapper.class);
        telemetryRecordMapper = mock(IotTelemetryRecordMapper.class);
        tslValidator = new IotTslValidator();

        productService = new IotProductService(productMapper, thingModelMapper, traitTemplateMapper, deviceMapper,
            tslValidator, mock(IotTemplateProtocolService.class));
        deviceService = new IotDeviceService(deviceMapper, shadowMapper, productService);
        shadowService = new IotShadowService(shadowMapper, deviceService, productService, tslValidator);
        commandService = new IotCommandService(commandLogMapper, deviceService, productService, tslValidator, shadowService);
        telemetryStore = new MysqlIotTelemetryStoreImpl(telemetryRecordMapper);

        TenantContextHolder.setTenantId("tenant-A");
        ProAuthContext.setTestActor("user-1", "alice", false);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        ProAuthContext.clearTestActor();
    }

    @Test
    void clonesOfficialTemplateAcrossTenantsIntoDraft() {
        IotProduct official = new IotProduct();
        official.setId("prod-tpl-env-th-sensor");
        official.setTenantId("000000");
        official.setProductKey("ENV-TH-SENSOR");
        official.setName("温湿度环境传感器（官方样板）");
        official.setNodeType("DIRECT");
        official.setProtocolType("VLS_MQTT_V3");
        official.setDataFormat("TSL_JSON");
        official.setTraitCodesJson("[\"basic_hardware\"]");
        official.setIsTemplate(1);
        official.setPublishedVersion(1);

        IotThingModel officialModel = new IotThingModel();
        officialModel.setProductId(official.getId());
        officialModel.setVersion(1);
        officialModel.setState("PUBLISHED");
        officialModel.setTslJson("{\"properties\":[{\"identifier\":\"temperature\",\"name\":\"温度\",\"dataType\":\"DOUBLE\",\"accessMode\":\"r\",\"specs\":{\"min\":-40,\"max\":125}}],\"events\":[],\"services\":[]}");

        when(productMapper.selectVisibleTemplateById("prod-tpl-env-th-sensor", "tenant-A")).thenReturn(official);
        when(thingModelMapper.selectPublishedTemplateVersion("prod-tpl-env-th-sensor", "000000", 1)).thenReturn(officialModel);

        IotProduct cloned = productService.cloneFromTemplate("prod-tpl-env-th-sensor", "冷库传感器");

        assertEquals("tenant-A", cloned.getTenantId());
        assertEquals(0, cloned.getIsTemplate());
        assertEquals("DRAFT", cloned.getStatus());
        assertEquals(0, cloned.getPublishedVersion());
        assertEquals("prod-tpl-env-th-sensor", cloned.getSourceTemplateId());

        ArgumentCaptor<IotThingModel> tmCaptor = ArgumentCaptor.forClass(IotThingModel.class);
        verify(thingModelMapper).insert(tmCaptor.capture());
        assertEquals("DRAFT", tmCaptor.getValue().getState());
        assertEquals(1, tmCaptor.getValue().getVersion());
        assertEquals("tenant-A", tmCaptor.getValue().getTenantId());
    }

    @Test
    void tslDraftAndPublishKeepPublishedVersionsImmutable() {
        IotProduct prod = new IotProduct();
        prod.setId("prod-1");
        prod.setTenantId("tenant-A");
        prod.setPublishedVersion(1);
        prod.setTraitCodesJson("[]");
        when(productMapper.selectOne(any())).thenReturn(prod);

        IotThingModel publishedV1 = new IotThingModel();
        publishedV1.setId("tm-1");
        publishedV1.setProductId("prod-1");
        publishedV1.setTenantId("tenant-A");
        publishedV1.setVersion(1);
        publishedV1.setState("PUBLISHED");
        publishedV1.setTslJson("{\"properties\":[],\"events\":[],\"services\":[]}");
        when(thingModelMapper.selectList(any())).thenReturn(Collections.singletonList(publishedV1));
        when(traitTemplateMapper.selectList(any())).thenReturn(Collections.emptyList());

        IotThingModel newDraft = productService.saveDraftTsl("prod-1",
                "{\"properties\":[{\"identifier\":\"temp\",\"name\":\"温度\",\"dataType\":\"DOUBLE\",\"accessMode\":\"r\",\"specs\":{\"min\":-40,\"max\":125}}],\"events\":[],\"services\":[]}",
                Collections.<String>emptyList());

        assertEquals(2, newDraft.getVersion());
        assertEquals("DRAFT", newDraft.getState());
        verify(thingModelMapper).insert(newDraft);
        verify(thingModelMapper, never()).updateById(publishedV1);

        when(thingModelMapper.selectList(any())).thenReturn(Arrays.asList(newDraft, publishedV1));
        IotThingModel publishedV2 = productService.publishTsl("prod-1");
        assertEquals("PUBLISHED", publishedV2.getState());
        assertEquals(2, prod.getPublishedVersion());
        assertEquals("PUBLISHED", prod.getStatus());
    }

    @Test
    void rejectsInvalidNumericBoundsAndNonIntegralIntegerReports() {
        String prefix = "{properties:[{identifier:'count',dataType:'INT',specs:";
        for (String bounds : new String[]{"{min:2,max:1}", "{max:'oops'}", "{min:'Infinity'}"}) {
            assertThrows(ServiceException.class, () -> tslValidator.normalizeAndValidateTsl(prefix + bounds + "}]}"));
        }
        String schema = prefix + "{min:0,max:10}}]}";
        for (Object value : new Object[]{1.5, Double.NaN, "Infinity"}) {
            assertThrows(ServiceException.class, () -> tslValidator.validateReportedProperties(
                schema, Collections.singletonMap("count", value)));
        }
        assertDoesNotThrow(() -> tslValidator.validateReportedProperties(schema, Collections.singletonMap("count", "0")));
    }

    @Test
    void tslValidatorRejectsNumuicTypoOutOfRangeAndReadOnlyDesiredWrite() {
        assertThrows(ServiceException.class, () -> tslValidator.normalizeAndValidateTsl(
                "{\"properties\":[{\"identifier\":\"bad\",\"dataType\":\"NUMUIC\"}],\"events\":[],\"services\":[]}"));

        String tsl = "{\"properties\":[{\"identifier\":\"temperature\",\"dataType\":\"DOUBLE\",\"accessMode\":\"r\",\"specs\":{\"min\":-40,\"max\":125}},{\"identifier\":\"power_switch\",\"dataType\":\"BOOL\",\"accessMode\":\"rw\",\"specs\":{}}],\"events\":[],\"services\":[]}";

        assertThrows(ServiceException.class, () ->
                tslValidator.validateReportedProperties(tsl, Collections.<String, Object>singletonMap("temperature", 150.0)));
        assertThrows(ServiceException.class, () ->
                tslValidator.validateDesiredProperties(tsl, Collections.<String, Object>singletonMap("temperature", 25.0)));
        assertDoesNotThrow(() ->
                tslValidator.validateDesiredProperties(tsl, Collections.<String, Object>singletonMap("power_switch", true)));
    }

    @Test
    void gatewayOfflineCascadesToSubDevicesAndShadowComputesDelta() {
        IotDevice gw = new IotDevice();
        gw.setId("id-gw");
        gw.setTenantId("tenant-A");
        gw.setDeviceId("gw-01");
        gw.setProductId("prod-gw");
        gw.setNodeType("GATEWAY");

        IotDevice child = new IotDevice();
        child.setId("id-sw");
        child.setTenantId("tenant-A");
        child.setDeviceId("sw-01");
        child.setProductId("prod-sw");
        child.setNodeType("SUB_DEVICE");
        child.setParentGatewayDeviceId("gw-01");
        child.setOnlineStatus("ONLINE");

        when(deviceMapper.selectOne(any())).thenReturn(gw);
        when(deviceMapper.selectList(any())).thenReturn(Collections.singletonList(child));

        deviceService.updateOnlineStatus("tenant-A", "gw-01", "OFFLINE", new Date());
        assertEquals("OFFLINE", gw.getOnlineStatus());
        assertEquals("OFFLINE", child.getOnlineStatus());

        JSONObject desired = new JSONObject().set("power_switch", true).set("brightness", 80);
        JSONObject reported = new JSONObject().set("power_switch", false).set("brightness", 80);
        JSONObject delta = IotShadowService.computeDelta(desired, reported);
        assertEquals(1, delta.size());
        assertEquals(true, delta.get("power_switch"));
    }

    @Test
    void commandDispatchIsIdempotentByMessageId() {
        IotDevice dev = new IotDevice();
        dev.setId("id-1");
        dev.setTenantId("tenant-A");
        dev.setDeviceId("sw-01");
        dev.setProductId("prod-sw");
        dev.setOnlineStatus("OFFLINE");

        IotProduct prod = new IotProduct();
        prod.setId("prod-sw");
        prod.setTenantId("tenant-A");

        IotThingModel tm = new IotThingModel();
        tm.setState("PUBLISHED");
        tm.setTslJson("{\"properties\":[{\"identifier\":\"power_switch\",\"dataType\":\"BOOL\",\"accessMode\":\"rw\",\"specs\":{}}],\"events\":[],\"services\":[{\"identifier\":\"toggle_relay\",\"callType\":\"sync\"}]}");

        when(deviceMapper.selectOne(any())).thenReturn(dev);
        when(productMapper.selectOne(any())).thenReturn(prod);
        when(thingModelMapper.selectList(any())).thenReturn(Collections.singletonList(tm));

        IotDeviceCommandLog first = new IotDeviceCommandLog();
        first.setId("cmd-1");
        first.setMessageId("msg-idemp-1");
        first.setStatus("PENDING");

        when(commandLogMapper.selectOne(any())).thenReturn(null).thenReturn(first);

        IotDeviceCommandLog created = commandService.invokeService("sw-01", "toggle_relay",
                Collections.<String, Object>singletonMap("state", true), "msg-idemp-1");
        assertEquals("PENDING", created.getStatus());

        IotDeviceCommandLog replayed = commandService.invokeService("sw-01", "toggle_relay",
                Collections.<String, Object>singletonMap("state", true), "msg-idemp-1");
        assertSame(first, replayed);
        verify(commandLogMapper, times(1)).insert(any());
    }

    @Test
    void measurementFrameUsesOneInsertAndPreservesFieldTypesAndSampleTime() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("mic1_dbfs", 0.0);
        values.put("mic1_dba", 57.3);
        values.put("mic1_status", "ok");
        values.put("mic2_status", "fault");
        Instant sampled = Instant.parse("2026-12-16T10:01:00Z");
        when(telemetryRecordMapper.insertReadings(anyList())).thenAnswer(invocation -> {
            List<IotTelemetryRecord> rows = invocation.getArgument(0);
            assertEquals(4, rows.size());
            assertEquals(0.0, rows.get(0).getValueNum().doubleValue());
            assertEquals(57.3, rows.get(1).getValueNum().doubleValue());
            assertEquals("ok", rows.get(2).getValueStr());
            assertEquals("fault", rows.get(3).getValueStr());
            for (IotTelemetryRecord row : rows) {
                assertEquals("tenant-A", row.getTenantId());
                assertEquals("mic", row.getDeviceId());
                assertEquals(Date.from(sampled), row.getReportedAt());
            }
            return rows.size();
        });
        telemetryStore.writeTelemetry("tenant-A", "mic", "array", values, sampled);
        verify(telemetryRecordMapper).insertReadings(anyList());
        verify(telemetryRecordMapper, never()).insert(any(IotTelemetryRecord.class));
        doReturn(3).when(telemetryRecordMapper).insertReadings(anyList());
        assertThrows(IllegalStateException.class, () -> telemetryStore.writeTelemetry("tenant-A", "mic", "array", values, sampled));
    }

    @Test
    void telemetryStoreWritesAndQueriesTimeSeries() {
        Map<String, Object> values = new LinkedHashMap<String, Object>();
        values.put("temperature", 26.5);
        values.put("mode", "COOL");

        telemetryStore.writeTelemetry("tenant-A", "dev-1", "prod-1", values, Instant.now());
        verify(telemetryRecordMapper, times(2)).insert(any(IotTelemetryRecord.class));

        IotTelemetryRecord r1 = new IotTelemetryRecord();
        r1.setDeviceId("dev-1");
        r1.setIdentifier("temperature");
        r1.setValueNum(26.5);
        r1.setReportedAt(new Date());
        when(telemetryRecordMapper.selectList(any())).thenReturn(Collections.singletonList(r1));

        List<TelemetryPoint> series = telemetryStore.querySeries("tenant-A", "dev-1", "temperature", null, null, 50);
        assertEquals(1, series.size());
        assertEquals(26.5, series.get(0).getValueNum());
    }
}
