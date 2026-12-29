package com.ruoyi.workflow.service.impl;

import com.ruoyi.workflow.domain.WfApp;
import com.ruoyi.workflow.domain.WfSynthesis;
import com.ruoyi.workflow.domain.WorkOrderApp;
import com.ruoyi.workflow.domain.WorkOrderSynthesis;
import com.ruoyi.workflow.service.IWfAppService;
import com.ruoyi.workflow.service.IWfSynthesisService;
import com.ruoyi.workflow.service.IWorkOrderAppService;
import com.ruoyi.workflow.service.IWorkOrderSynthesisService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("dev")
class CategoryLookupServiceTest {

    private final IWfAppService wfAppService = mock(IWfAppService.class);
    private final IWfSynthesisService wfSynthesisService = mock(IWfSynthesisService.class);
    private final IWorkOrderAppService workOrderAppService = mock(IWorkOrderAppService.class);
    private final IWorkOrderSynthesisService workOrderSynthesisService = mock(IWorkOrderSynthesisService.class);
    private final CategoryLookupService service = new CategoryLookupService(
        wfAppService, wfSynthesisService, workOrderAppService, workOrderSynthesisService);

    @Test
    void returnsNullWhenCategoryIdIsNullOrBlank() {
        assertNull(service.queryCategoryName(null, "WorkOrderAppAll"));
        assertNull(service.queryCategoryName("  ", null));
    }

    @Test
    void fallsBackToWorkOrderAppAndSynthesisWhenCategoryTypeIsNull() {
        WorkOrderApp app = new WorkOrderApp();
        app.setAppId("app-1");
        app.setApplicationName("设备巡检");
        WorkOrderSynthesis syn = new WorkOrderSynthesis();
        syn.setSynthesisId("syn-1");
        syn.setCategoryName("综合工单");
        when(workOrderAppService.list()).thenReturn(Collections.singletonList(app));
        when(workOrderSynthesisService.list()).thenReturn(Collections.singletonList(syn));

        assertEquals("设备巡检", service.queryCategoryName("app-1", null));
        assertEquals("综合工单", service.queryCategoryName("syn-1", " "));
        assertNull(service.queryCategoryName("missing", null));
    }

    @Test
    void preservesExplicitCategoryTypesAndRejectsUnknownType() {
        WfApp wfApp = new WfApp();
        wfApp.setAppId("wf-app-1");
        wfApp.setApplicationName("流程应用");
        WfSynthesis wfSyn = new WfSynthesis();
        wfSyn.setSynthesisId("wf-syn-1");
        wfSyn.setCategoryName("流程综合");
        WorkOrderApp woApp = new WorkOrderApp();
        woApp.setAppId(null);
        woApp.setApplicationName("空ID");
        WorkOrderApp woApp2 = new WorkOrderApp();
        woApp2.setAppId("wo-app-1");
        woApp2.setApplicationName("工单应用");
        WorkOrderSynthesis woSyn = new WorkOrderSynthesis();
        woSyn.setSynthesisId("wo-syn-1");
        woSyn.setCategoryName("工单综合");

        when(wfAppService.list()).thenReturn(Collections.singletonList(wfApp));
        when(wfSynthesisService.list()).thenReturn(Collections.singletonList(wfSyn));
        when(workOrderAppService.list()).thenReturn(java.util.Arrays.asList(woApp, woApp2));
        when(workOrderSynthesisService.list()).thenReturn(Collections.singletonList(woSyn));

        assertEquals("流程应用", service.queryCategoryName("wf-app-1", "wfAppAll"));
        assertEquals("流程综合", service.queryCategoryName("wf-syn-1", "wfSynthesisAll"));
        assertEquals("工单应用", service.queryCategoryName("wo-app-1", "WorkOrderAppAll"));
        assertEquals("工单综合", service.queryCategoryName("wo-syn-1", "WorkOrderSynthesisAll"));
        assertThrows(RuntimeException.class, () -> service.queryCategoryName("x", "unknownType"));
    }
}
