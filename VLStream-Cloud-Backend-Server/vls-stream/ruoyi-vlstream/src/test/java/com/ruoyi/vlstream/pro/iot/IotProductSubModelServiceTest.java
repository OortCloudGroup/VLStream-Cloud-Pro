package com.ruoyi.vlstream.pro.iot;

import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotProductSubModel;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductMapper;
import com.ruoyi.vlstream.pro.iot.mapper.IotProductSubModelMapper;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotProductSubModelService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@Tag("dev")
class IotProductSubModelServiceTest {

    private IotProductSubModelMapper subModelMapper;
    private IotProductMapper productMapper;
    private IotProductService productService;
    private IotProductSubModelService service;

    @BeforeEach
    void setUp() {
        subModelMapper = mock(IotProductSubModelMapper.class);
        productMapper = mock(IotProductMapper.class);
        productService = mock(IotProductService.class);
        service = new IotProductSubModelService(subModelMapper, productMapper, productService);

        TenantContextHolder.setTenantId("tenant-A");
        ProAuthContext.setTestActor("user-1", "alice", false);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        ProAuthContext.clearTestActor();
    }

    private IotProduct product(String id, String name, String protocol, String vendor) {
        IotProduct p = new IotProduct();
        p.setId(id);
        p.setTenantId("tenant-A");
        p.setName(name);
        p.setProductKey("KEY-" + id);
        p.setNodeType("DIRECT");
        p.setProtocolType(protocol);
        p.setVendor(vendor);
        p.setIsTemplate(0);
        p.setDelFlag("0");
        return p;
    }

    private IotProductSubModel link(String id, String parentId, String subId, String alias, int sortOrder) {
        IotProductSubModel l = new IotProductSubModel();
        l.setId(id);
        l.setTenantId("tenant-A");
        l.setParentProductId(parentId);
        l.setSubProductId(subId);
        l.setDisplayAlias(alias);
        l.setSortOrder(sortOrder);
        l.setCreateTime(new Date());
        return l;
    }

    @Test
    void listSubModelsFiltersDeletedSubProductsAndPreservesOrder() {
        when(productService.requireOwnedProduct("main-1", "tenant-A"))
            .thenReturn(product("main-1", "主设备", "VLS_MQTT_V3", "VLStream"));
        when(subModelMapper.selectList(any())).thenReturn(Arrays.asList(
            link("l1", "main-1", "sub-1", "打印机", 1),
            link("l2", "main-1", "sub-deleted", "已删模型", 2),
            link("l3", "main-1", "sub-2", null, 3)
        ));
        when(productMapper.selectList(any())).thenReturn(Arrays.asList(
            product("sub-1", "网络打印机", "HTTP_JSON", "VLStream"),
            product("sub-2", "温湿度探头", "MODBUS_RTU", "VLStream")
        ));

        List<Map<String, Object>> result = service.listSubModels("main-1");

        assertEquals(2, result.size());
        assertEquals("sub-1", result.get(0).get("subProductId"));
        assertEquals("打印机", result.get(0).get("displayAlias"));
        assertEquals("sub-2", result.get(1).get("subProductId"));
        assertEquals("温湿度探头", ((IotProduct) result.get(1).get("subProduct")).getName());
    }

    @Test
    void attachSubModelSucceedsWithTrimmedAliasAndServerTenant() {
        IotProduct main = product("main-1", "主设备", "VLS_MQTT_V3", "VLStream");
        IotProduct sub = product("sub-1", "温湿度探头", "MODBUS_RTU", "VendorX");
        when(productService.requireOwnedProduct("main-1", "tenant-A")).thenReturn(main);
        when(productService.requireOwnedProduct("sub-1", "tenant-A")).thenReturn(sub);
        when(subModelMapper.selectCount(any())).thenReturn(0L);
        when(subModelMapper.selectList(any())).thenReturn(Collections.emptyList());

        Map<String, Object> created = service.attachSubModel("main-1", "sub-1", "  探头A  ");

        ArgumentCaptor<IotProductSubModel> captor = ArgumentCaptor.forClass(IotProductSubModel.class);
        verify(subModelMapper).insert(captor.capture());
        IotProductSubModel saved = captor.getValue();
        assertEquals("tenant-A", saved.getTenantId());
        assertEquals("main-1", saved.getParentProductId());
        assertEquals("sub-1", saved.getSubProductId());
        assertEquals("探头A", saved.getDisplayAlias());
        assertEquals(1, saved.getSortOrder());
        assertEquals("alice", saved.getCreateBy());
        assertSame(sub, created.get("subProduct"));
    }

    @Test
    void attachSubModelRejectsSelfAssociation() {
        IotProduct main = product("main-1", "主设备", "VLS_MQTT_V3", "VLStream");
        when(productService.requireOwnedProduct("main-1", "tenant-A")).thenReturn(main);

        ServiceException ex = assertThrows(ServiceException.class,
            () -> service.attachSubModel("main-1", "main-1", null));
        assertEquals(400, ex.getCode());
        verify(subModelMapper, never()).insert(any());
    }

    @Test
    void attachSubModelRejectsDuplicateAssociation() {
        when(productService.requireOwnedProduct("main-1", "tenant-A"))
            .thenReturn(product("main-1", "主设备", "VLS_MQTT_V3", "VLStream"));
        when(productService.requireOwnedProduct("sub-1", "tenant-A"))
            .thenReturn(product("sub-1", "子设备", "MODBUS_RTU", "VLStream"));
        when(subModelMapper.selectCount(any())).thenReturn(1L);

        ServiceException ex = assertThrows(ServiceException.class,
            () -> service.attachSubModel("main-1", "sub-1", null));
        assertEquals(400, ex.getCode());
        verify(subModelMapper, never()).insert(any());
    }

    @Test
    void attachSubModelRejectsIndirectCycle() {
        when(productService.requireOwnedProduct("A", "tenant-A"))
            .thenReturn(product("A", "Model A", "VLS_MQTT_V3", "VLStream"));
        when(productService.requireOwnedProduct("C", "tenant-A"))
            .thenReturn(product("C", "Model C", "VLS_MQTT_V3", "VLStream"));
        when(subModelMapper.selectCount(any())).thenReturn(0L);
        // Existing edges: C -> B -> A, so attaching A -> C creates a cycle A -> C -> B -> A
        when(subModelMapper.selectList(any())).thenReturn(Arrays.asList(
            link("l1", "C", "B", null, 1),
            link("l2", "B", "A", null, 1)
        ));

        ServiceException ex = assertThrows(ServiceException.class,
            () -> service.attachSubModel("A", "C", null));
        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("循环"));
        verify(subModelMapper, never()).insert(any());
    }

    @Test
    void createAndAttachSubModelCreatesSubDeviceInheritingParentProtocol() {
        IotProduct parent = product("main-1", "网关主设备", "MODBUS_TCP", "OortVendor");
        IotProduct createdSub = product("sub-new", "环境传感器", "MODBUS_TCP", "OortVendor");
        createdSub.setNodeType("SUB_DEVICE");
        when(productService.requireOwnedProduct("main-1", "tenant-A")).thenReturn(parent);
        when(productService.requireOwnedProduct("sub-new", "tenant-A")).thenReturn(createdSub);
        when(productService.createProduct(any(IotProduct.class), isNull())).thenReturn(createdSub);
        when(subModelMapper.selectCount(any())).thenReturn(0L);
        when(subModelMapper.selectList(any())).thenReturn(Collections.emptyList());

        IotProductSubModelService.CreateSubModelRequest req = new IotProductSubModelService.CreateSubModelRequest();
        req.setName("环境传感器");
        req.setDisplayAlias("温湿度");
        req.setDescription("RS485 采集探头");

        Map<String, Object> result = service.createAndAttachSubModel("main-1", req);

        ArgumentCaptor<IotProduct> prodCaptor = ArgumentCaptor.forClass(IotProduct.class);
        verify(productService).createProduct(prodCaptor.capture(), isNull());
        assertEquals("SUB_DEVICE", prodCaptor.getValue().getNodeType());
        assertEquals("MODBUS_TCP", prodCaptor.getValue().getProtocolType());
        assertEquals("OortVendor", prodCaptor.getValue().getVendor());
        assertEquals("sub-new", result.get("subProductId"));
        assertEquals("温湿度", result.get("displayAlias"));
        verify(subModelMapper).insert(any(IotProductSubModel.class));
    }

    @Test
    void cloneTemplateAndAttachSubModelClonesSubTemplateAndLinksToParent() {
        IotProduct parent = product("main-1", "动环网关", "SNMP", "AKCP");
        parent.setNodeType("GATEWAY");
        IotProduct clonedSub = product("sub-cloned", "电量仪 施耐德 PM5000 RTU", "MODBUS", "施耐德");
        clonedSub.setNodeType("SUB_DEVICE");
        when(productService.requireOwnedProduct("main-1", "tenant-A")).thenReturn(parent);
        when(productService.cloneSubDeviceFromTemplate("env-a223", "1号柜电表")).thenReturn(clonedSub);
        when(productService.requireOwnedProduct("sub-cloned", "tenant-A")).thenReturn(clonedSub);
        when(subModelMapper.selectCount(any())).thenReturn(0L);
        when(subModelMapper.selectList(any())).thenReturn(Collections.emptyList());

        Map<String, Object> result = service.cloneTemplateAndAttachSubModel("main-1", "env-a223", "1号柜电表", " 1号电表 ");

        verify(productService).cloneSubDeviceFromTemplate("env-a223", "1号柜电表");
        assertEquals("sub-cloned", result.get("subProductId"));
        assertEquals("1号电表", result.get("displayAlias"));
        assertSame(clonedSub, result.get("subProduct"));
        verify(subModelMapper).insert(any(IotProductSubModel.class));
    }

    @Test
    void detachSubModelDeletesOnlyAssociationLink() {
        when(productService.requireOwnedProduct("main-1", "tenant-A"))
            .thenReturn(product("main-1", "主设备", "VLS_MQTT_V3", "VLStream"));

        service.detachSubModel("main-1", "sub-1");

        verify(subModelMapper).delete(any());
        verify(productService, never()).deleteProduct(any());
    }
}
