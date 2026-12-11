package com.ruoyi.vlstream.pro.iot;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotBimLayout;
import com.ruoyi.vlstream.pro.iot.mapper.IotBimLayoutMapper;
import com.ruoyi.vlstream.pro.iot.service.IotBimLayoutService;
import com.ruoyi.vlstream.pro.iot.service.IotBimLayoutService.BimLayoutSaveRequest;
import com.ruoyi.vlstream.pro.iot.service.IotBimLayoutService.PinOverrideDto;
import org.apache.commons.lang3.StringUtils;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("dev")
class IotBimLayoutServiceTest {

    private final Map<String, IotBimLayout> rows = new LinkedHashMap<>();
    private IotBimLayoutMapper mapper;
    private IotBimLayoutService service;

    @BeforeAll
    static void initMybatisPlusLambdaCache() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), IotBimLayout.class);
    }

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId("tenant-a");
        ProAuthContext.setTestActor("user-1", "alice", false);
        mapper = mock(IotBimLayoutMapper.class);
        when(mapper.selectOne(any())).thenAnswer(inv -> {
            List<IotBimLayout> matches = matchingRows(inv.getArgument(0));
            assertTrue(matches.size() <= 1);
            return matches.isEmpty() ? null : matches.get(0);
        });
        when(mapper.selectList(any())).thenAnswer(inv -> matchingRows(inv.getArgument(0)));
        when(mapper.insert(any(IotBimLayout.class))).thenAnswer(inv -> {
            IotBimLayout row = inv.getArgument(0);
            for (IotBimLayout existing : rows.values()) {
                assertFalse(existing.getTenantId().equals(row.getTenantId())
                        && existing.getTemplateId().equals(row.getTemplateId()), "Duplicate tenant/template");
            }
            assertNull(rows.put(row.getId(), row));
            return 1;
        });
        when(mapper.updateById(any(IotBimLayout.class))).thenAnswer(inv -> {
            IotBimLayout row = inv.getArgument(0);
            assertNotNull(rows.replace(row.getId(), row));
            return 1;
        });
        when(mapper.delete(any())).thenAnswer(inv -> {
            List<IotBimLayout> matches = matchingRows(inv.getArgument(0));
            for (IotBimLayout row : matches) {
                rows.remove(row.getId());
            }
            return matches.size();
        });
        service = new IotBimLayoutService(mapper);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        ProAuthContext.clearTestActor();
    }

    private List<IotBimLayout> matchingRows(AbstractWrapper<?, ?, ?> wrapper) {
        String sql = wrapper.getSqlSegment();
        assertTrue(sql.contains("tenant_id") && sql.contains("template_id"), sql);
        Collection<Object> params = wrapper.getParamNameValuePairs().values();
        List<IotBimLayout> matches = new ArrayList<>();
        for (IotBimLayout row : rows.values()) {
            if (params.contains(row.getTenantId()) && params.contains(row.getTemplateId())) {
                matches.add(row);
            }
        }
        return matches;
    }

    @Test
    void missingLayoutReturnsUnsavedDefault() {
        assertDefault(service.getLayout("hall"), "hall");
        assertTrue(rows.isEmpty());
    }

    @Test
    void savesNormalizedPinsAndIncrementsRevisionOnUpdate() {
        String label = StringUtils.repeat('z', 70);
        BimLayoutSaveRequest request = request(" NiGHT ");
        request.getPins().put(" west ", pin(-10.0, 900.0, -1, "  " + label));
        request.getPins().put("east", pin(1500.0, -10.0, null, null));
        request.getPins().put("center", pin(12.36, 57.84, 2, " lobby "));
        request.getPins().put(" ", null);
        request.getPins().put(StringUtils.repeat('x', 65), null);
        Map<String, Object> first = service.saveLayout("hall", request);
        Map<String, Object> read = service.getLayout("hall");
        assertEquals(first, read);
        assertEquals(true, read.get("saved"));
        assertEquals(1, read.get("revision"));
        assertEquals("night", read.get("stylePreset"));
        assertNotNull(read.get("updateTime"));
        Map<?, ?> pins = (Map<?, ?>) read.get("pins");
        assertEquals(3, pins.size());
        assertPin(pins, "west", 0.0, 620.0, 0, label.substring(0, 64));
        assertPin(pins, "east", 1000.0, 0.0, 0, "");
        assertPin(pins, "center", 12.4, 57.8, 2, "lobby");

        ProAuthContext.setTestActor("user-2", "bob", false);
        service.saveLayout("hall", request("Blueprint"));
        Map<String, Object> updated = service.getLayout("hall");
        assertEquals(2, updated.get("revision"));
        assertEquals("blueprint", updated.get("stylePreset"));
        assertTrue(((Map<?, ?>) updated.get("pins")).isEmpty());
        IotBimLayout row = rows.values().iterator().next();
        assertEquals("alice", row.getCreateBy());
        assertEquals("bob", row.getUpdateBy());
        verify(mapper).updateById(any(IotBimLayout.class));
    }

    @Test
    void tenantCannotReadOrResetAnotherTenantsLayout() {
        service.saveLayout("hall", request("night"));
        TenantContextHolder.setTenantId("tenant-b");
        assertDefault(service.getLayout("hall"), "hall");
        service.saveLayout("hall", request("blueprint"));
        assertDefault(service.resetLayout("hall"), "hall");
        TenantContextHolder.setTenantId("tenant-a");
        assertEquals("night", service.getLayout("hall").get("stylePreset"));
    }

    @Test
    void resetPhysicallyDeletesOnlyTheTemplateAndAllowsFreshInsert() {
        service.saveLayout("hall", request("night"));
        String originalId = rows.values().iterator().next().getId();
        service.saveLayout("annex", request("blueprint"));
        assertDefault(service.resetLayout("hall"), "hall");
        assertDefault(service.getLayout("hall"), "hall");
        assertFalse(rows.containsKey(originalId));
        assertEquals("blueprint", service.getLayout("annex").get("stylePreset"));
        Map<String, Object> fresh = service.saveLayout("hall", request("  "));
        assertEquals(true, fresh.get("saved"));
        assertEquals(1, fresh.get("revision"));
        assertEquals("day", fresh.get("stylePreset"));
        assertEquals(2, rows.size());
    }

    @Test
    void rejectsInvalidTemplateStyleAndExcessPins() {
        assertBadRequest(() -> service.getLayout("bad/id!"));
        assertBadRequest(() -> service.saveLayout("bad/id!", request(null)));
        assertBadRequest(() -> service.resetLayout("bad/id!"));
        assertBadRequest(() -> service.saveLayout("hall", request("cyber")));
        BimLayoutSaveRequest request = request(null);
        for (int index = 0; index < 501; index++) {
            request.getPins().put("pin-" + index, pin(1.0, 1.0, 0, ""));
        }
        assertBadRequest(() -> service.saveLayout("hall", request));
        assertTrue(rows.isEmpty());
        request.getPins().remove("pin-500");
        assertEquals(500, ((Map<?, ?>) service.saveLayout("hall", request).get("pins")).size());
    }

    @Test
    void rejectsMissingOrNonFiniteCoordinatesWithoutOverwritingLayout() {
        service.saveLayout("hall", request("night"));
        BimLayoutSaveRequest request = request("day");
        for (PinOverrideDto invalid : new PinOverrideDto[] {null, pin(null, 1.0, null, null),
                pin(1.0, null, null, null), pin(Double.NaN, 1.0, null, null),
                pin(1.0, Double.POSITIVE_INFINITY, null, null)}) {
            request.getPins().put("pin", invalid);
            assertBadRequest(() -> service.saveLayout("hall", request));
        }
        assertEquals(1, service.getLayout("hall").get("revision"));
        assertEquals("night", service.getLayout("hall").get("stylePreset"));
    }

    @Test
    void malformedStoredPinsDoNotHideSavedLayout() {
        service.saveLayout("hall", request(null));
        rows.values().iterator().next().setPinsJson("not-json");
        Map<String, Object> read = service.getLayout("hall");
        assertEquals(true, read.get("saved"));
        assertEquals("day", read.get("stylePreset"));
        assertTrue(((Map<?, ?>) read.get("pins")).isEmpty());
    }

    private static void assertDefault(Map<String, Object> view, String templateId) {
        assertEquals(6, view.size());
        assertEquals(templateId, view.get("templateId"));
        assertEquals(false, view.get("saved"));
        assertEquals(0, view.get("revision"));
        assertEquals("day", view.get("stylePreset"));
        assertTrue(((Map<?, ?>) view.get("pins")).isEmpty());
        assertTrue(view.containsKey("updateTime"));
        assertNull(view.get("updateTime"));
    }

    private static void assertPin(Map<?, ?> pins, String key, double x, double y, int floor, String label) {
        Map<?, ?> pin = (Map<?, ?>) pins.get(key);
        assertNotNull(pin);
        assertEquals(x, ((Number) pin.get("x")).doubleValue(), 0.0001);
        assertEquals(y, ((Number) pin.get("y")).doubleValue(), 0.0001);
        assertEquals(floor, ((Number) pin.get("floorIndex")).intValue());
        assertEquals(label, pin.get("zoneLabel"));
    }

    private static void assertBadRequest(Executable action) {
        assertEquals(Integer.valueOf(400), assertThrows(ServiceException.class, action).getCode());
    }

    private static BimLayoutSaveRequest request(String style) {
        BimLayoutSaveRequest request = new BimLayoutSaveRequest();
        request.setStylePreset(style);
        request.setPins(new LinkedHashMap<>());
        return request;
    }

    private static PinOverrideDto pin(Double x, Double y, Integer floor, String label) {
        PinOverrideDto pin = new PinOverrideDto();
        pin.setX(x);
        pin.setY(y);
        pin.setFloorIndex(floor);
        pin.setZoneLabel(label);
        return pin;
    }
}
