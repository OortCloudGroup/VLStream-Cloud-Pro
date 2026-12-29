package com.ruoyi.workorder.service.impl;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.SaTokenContextForThreadLocalStorage;
import cn.dev33.satoken.context.model.SaStorage;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ruoyi.workorder.domain.WorkOrder;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import com.ruoyi.common.core.domain.PageQuery;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.core.service.UserService;
import com.ruoyi.common.helper.LoginHelper;
import com.ruoyi.flowable.core.domain.ProcessQuery;
import com.ruoyi.system.service.ISysDeptService;
import com.ruoyi.system.service.ISysUserService;
import com.ruoyi.system.service.impl.SysUserServiceImpl;
import com.ruoyi.workflow.service.IProcessViewLogService;
import com.ruoyi.workflow.service.IWfUserInterfaceFieldService;
import com.ruoyi.workflow.service.IWorkOrderAppService;
import com.ruoyi.workflow.service.IWorkOrderSynthesisService;
import com.ruoyi.workflow.service.impl.CategoryLookupService;
import com.ruoyi.workorder.domain.bo.WorkOrderBo;
import com.ruoyi.workorder.domain.vo.WorkOrderVo;
import com.ruoyi.workorder.mapper.WorkOrderMapper;
import org.flowable.engine.HistoryService;
import org.flowable.engine.ProcessEngine;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.history.HistoricProcessInstanceQuery;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.repository.ProcessDefinitionQuery;
import org.flowable.task.api.Task;
import org.flowable.task.api.TaskQuery;
import org.flowable.task.api.history.HistoricTaskInstance;
import org.flowable.task.api.history.HistoricTaskInstanceQuery;
import org.flowable.variable.api.history.HistoricVariableInstanceQuery;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
class WorkOrderPageSqlPaginationTest {

    private static Path mapperXmlPath() {
        return Paths.get("src/main/resources/mapper/workorder/WorkOrderMapper.xml");
    }

    @Test
    void mapperXmlUsesLowercaseTablesAndBinaryOwnershipChecks() throws Exception {
        String xml = new String(Files.readAllBytes(mapperXmlPath()), StandardCharsets.UTF_8);

        // No uppercase Flowable or work_order table references (Linux MySQL lower_case_table_names=0).
        Pattern tableRef = Pattern.compile("\\b(?:FROM|JOIN)\\s+([A-Za-z0-9_]+)", Pattern.CASE_INSENSITIVE);
        Matcher matcher = tableRef.matcher(xml);
        int tableCount = 0;
        while (matcher.find()) {
            String table = matcher.group(1);
            assertEquals(table.toLowerCase(), table, "Table name must be lowercase: " + table);
            tableCount++;
        }
        assertTrue(tableCount >= 8, "Expected JOIN/FROM clauses for all 4 pagination queries");

        for (String required : Arrays.asList(
                "act_hi_procinst", "act_ru_task", "act_hi_taskinst", "act_ru_identitylink",
                "act_re_procdef", "act_hi_varinst", "act_ru_variable", "work_order", "vls_workflow_ownership")) {
            assertTrue(xml.contains(required), "Missing lowercase table: " + required);
        }

        assertTrue(xml.contains("vwo.tenant_id = CAST(#{tenant} AS BINARY)"));
        assertTrue(xml.contains("CAST(w.tenant_id AS BINARY) = vwo.tenant_id"));
        assertTrue(xml.contains("CAST(w.proc_ins_id AS BINARY) = vwo.proc_ins_id"));
        assertTrue(xml.contains("vwo.business_type = 'PERIODIC_WORK_ORDER'"));
        assertTrue(xml.contains("vwo.business_type = 'WORK_ORDER' AND #{ordinaryAllowed} = 1"));
        assertFalse(xml.contains("10001"), "SQL pagination must not rely on LIMIT 10001 cap");

        // Parse with real MyBatis XMLMapperBuilder and verify all 8 BoundSql statements render cleanly.
        org.apache.ibatis.session.Configuration config = new org.apache.ibatis.session.Configuration();
        try (java.io.InputStream xmlStream = Files.newInputStream(mapperXmlPath())) {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(
                    xmlStream, config, mapperXmlPath().toString(), config.getSqlFragments()).parse();
        }
        String ns = WorkOrderMapper.class.getName() + ".";
        java.util.List<String> expectedStatements = Arrays.asList(
                "countOwnWorkOrderProcInsIds", "selectOwnWorkOrderProcInsIdsPage",
                "countTodoWorkOrderTaskIds", "selectTodoWorkOrderTaskIdsPage",
                "countFinishedWorkOrderTaskIds", "selectFinishedWorkOrderTaskIdsPage",
                "countClaimWorkOrderTaskIds", "selectClaimWorkOrderTaskIdsPage");
        WorkOrderBo bo = new WorkOrderBo();
        bo.setProjectId("p-1");
        bo.setWorkorderId("wo-type-1");
        bo.setTitle("漏水");
        bo.setCreateTime(new Date(1000L));
        bo.setUpdateTime(new Date(2000L));
        ProcessQuery pq = new ProcessQuery();
        pq.setProcessKey("repair");
        pq.setProcessName("维修");
        pq.setCategory("cat-a");
        pq.setState("running");
        pq.setProStartBeginTime(new Date(1000L));
        pq.setProStartEndTime(new Date(3000L));

        java.util.Map<String, Object> populated = new java.util.HashMap<>();
        populated.put("tenant", "t1");
        populated.put("userId", "u1");
        populated.put("ordinaryAllowed", true);
        populated.put("bo", bo);
        populated.put("pq", pq);
        populated.put("categoryIds", Arrays.asList("cat-a", "cat-b"));
        populated.put("candidateGroups", Arrays.asList("ROLE1", "DEPT2"));
        populated.put("taskBeginTime", new Date(1000L));
        populated.put("taskEndTime", new Date(2000L));
        populated.put("offset", 20L);
        populated.put("limit", 10);

        java.util.Map<String, Object> minimal = new java.util.HashMap<>();
        minimal.put("tenant", "t1");
        minimal.put("userId", "u1");
        minimal.put("ordinaryAllowed", false);
        minimal.put("bo", new WorkOrderBo());
        minimal.put("pq", new ProcessQuery());
        minimal.put("categoryIds", Collections.emptyList());
        minimal.put("candidateGroups", Collections.emptyList());
        minimal.put("taskBeginTime", null);
        minimal.put("taskEndTime", null);
        minimal.put("offset", 0L);
        minimal.put("limit", 10);

        for (String id : expectedStatements) {
            org.apache.ibatis.mapping.MappedStatement ms = config.getMappedStatement(ns + id);
            String sqlPop = ms.getBoundSql(populated).getSql();
            String sqlMin = ms.getBoundSql(minimal).getSql();
            assertFalse(sqlPop.contains("10001"), id);
            assertFalse(sqlMin.contains("IN ()"), id + " must not emit empty IN ()");
            assertTrue(sqlPop.contains("vls_workflow_ownership"), id);
            if (id.startsWith("select")) {
                assertTrue(sqlPop.contains("LIMIT") && sqlPop.contains("OFFSET"), id);
            }
        }
        String claimEmptyGroups = config.getMappedStatement(ns + "selectClaimWorkOrderTaskIdsPage")
                .getBoundSql(minimal).getSql();
        assertFalse(claimEmptyGroups.contains("GROUP_ID_ IN"), "Empty candidateGroups must omit GROUP_ID_ IN clause");
    }

    @Test
    void ownPageHydratesOnlyCurrentPageIdsWithoutLimit10001() {
        Fixture f = new Fixture();
        when(f.mapper.countOwnWorkOrderProcInsIds(eq("t1"), eq("u1"), eq(true), any(), any(), any())).thenReturn(20541L);
        when(f.mapper.selectOwnWorkOrderProcInsIdsPage(eq("t1"), eq("u1"), eq(true), any(), any(), any(), eq(20L), eq(10)))
                .thenReturn(Arrays.asList("pi-21", "pi-22"));
        when(f.mapper.selectVoList(any())).thenReturn(Arrays.asList(vo("pi-22"), vo("pi-21")));

        HistoricProcessInstance pi21 = mock(HistoricProcessInstance.class);
        when(pi21.getId()).thenReturn("pi-21");
        when(pi21.getStartTime()).thenReturn(new Date(1000L));
        HistoricProcessInstance pi22 = mock(HistoricProcessInstance.class);
        when(pi22.getId()).thenReturn("pi-22");
        when(pi22.getStartTime()).thenReturn(new Date(2000L));
        when(f.hisProcQuery.list()).thenReturn(Arrays.asList(pi22, pi21));
        when(f.taskQuery.list()).thenReturn(Collections.emptyList());
        when(f.categoryLookup.queryCategoryName(any(), any())).thenReturn("报修");

        withSecurityContext(f.loginUser, true, () -> {
            PageQuery pq = new PageQuery();
            pq.setPageNum(3);
            pq.setPageSize(10);
            TableDataInfo<WorkOrderVo> table = f.service.selectPageOwnWorkOrderList(
                    new ProcessQuery(), new WorkOrderBo(), pq, f.sysUser);

            assertEquals(20541L, table.getTotal());
            assertEquals(2, table.getRows().size());
            assertEquals("pi-21", table.getRows().get(0).getProcInsId());
            assertEquals("pi-22", table.getRows().get(1).getProcInsId());
            verify(f.hisProcQuery, never()).listPage(anyInt(), anyInt());
            ArgumentCaptor<LambdaQueryWrapper> wrapper = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
            verify(f.mapper).selectVoList(wrapper.capture());
            String sqlSegment = wrapper.getValue().getSqlSegment();
            assertFalse(sqlSegment.contains("10001"));
            assertTrue(sqlSegment.contains("IN"));
        });
    }

    @Test
    void todoFinishedAndClaimHydrateOnlyCurrentPageAndSkipEmptyPages() {
        Fixture f = new Fixture();
        withSecurityContext(f.loginUser, true, () -> {
            // Empty page skips hydration completely
            when(f.mapper.countTodoWorkOrderTaskIds(eq("t1"), eq("u1"), eq(true), any(), any(), any(), any(), any())).thenReturn(0L);
            TableDataInfo<WorkOrderVo> emptyTodo = f.service.selectPageTodoWorkOrderList(
                    new ProcessQuery(), new WorkOrderBo(), page(1, 10), f.sysUser);
            assertEquals(0L, emptyTodo.getTotal());
            assertTrue(emptyTodo.getRows().isEmpty());
            verify(f.mapper, never()).selectTodoWorkOrderTaskIdsPage(any(), any(), anyBoolean(), any(), any(), any(), any(), any(), anyLong(), anyInt());

            // Non-empty finished page hydrates only 1 task
            when(f.mapper.countFinishedWorkOrderTaskIds(eq("t1"), eq("u1"), eq(true), any(), any())).thenReturn(41729L);
            when(f.mapper.selectFinishedWorkOrderTaskIdsPage(eq("t1"), eq("u1"), eq(true), any(), any(), eq(0L), eq(10)))
                    .thenReturn(Collections.singletonList("ht-1"));
            HistoricTaskInstance hti = mock(HistoricTaskInstance.class);
            when(hti.getId()).thenReturn("ht-1");
            when(hti.getProcessInstanceId()).thenReturn("pi-9");
            when(hti.getName()).thenReturn("复核");
            when(hti.getProcessDefinitionId()).thenReturn("pd-1");
            when(hti.getProcessVariables()).thenReturn(Collections.singletonMap("processStatus", "completed"));
            when(f.hisTaskQuery.list()).thenReturn(Collections.singletonList(hti));
            when(f.mapper.selectVoList(any())).thenReturn(Collections.singletonList(vo("pi-9")));
            when(f.pd.getName()).thenReturn("工单流程");
            when(f.pd.getVersion()).thenReturn(1);
            when(f.categoryLookup.queryCategoryName(any(), any())).thenReturn("巡检");
            HistoricProcessInstance pi = mock(HistoricProcessInstance.class);
            when(pi.getStartUserId()).thenReturn("u2");
            doReturn(pi).when(f.hisProcQuery).singleResult();
            when(f.userService.selectUserNameById("u2")).thenReturn("张三");

            TableDataInfo<WorkOrderVo> finished = f.service.selectPageFinishedWorkOrderList(
                    new ProcessQuery(), new WorkOrderBo(), page(1, 10), f.sysUser);
            assertEquals(41729L, finished.getTotal());
            assertEquals(1, finished.getRows().size());
            assertEquals("ht-1", finished.getRows().get(0).getTaskId());
            assertEquals("张三", finished.getRows().get(0).getStartUserName());

            // Non-empty claim page hydrates only 1 task
            when(f.mapper.countClaimWorkOrderTaskIds(eq("t1"), eq("u1"), any(), eq(true), any(), any(), any(), any(), any())).thenReturn(15L);
            when(f.mapper.selectClaimWorkOrderTaskIdsPage(eq("t1"), eq("u1"), any(), eq(true), any(), any(), any(), any(), any(), eq(0L), eq(10)))
                    .thenReturn(Collections.singletonList("t-7"));
            Task claimTask = mock(Task.class);
            when(claimTask.getId()).thenReturn("t-7");
            when(claimTask.getProcessInstanceId()).thenReturn("pi-7");
            when(claimTask.getName()).thenReturn("接单");
            when(claimTask.getProcessDefinitionId()).thenReturn("pd-1");
            when(f.taskQuery.list()).thenReturn(Collections.singletonList(claimTask));
            when(f.mapper.selectVoList(any())).thenReturn(Collections.singletonList(vo("pi-7")));

            TableDataInfo<WorkOrderVo> claim = f.service.selectPageClaimWorkOrderList(
                    new ProcessQuery(), new WorkOrderBo(), page(1, 10), f.sysUser);
            assertEquals(15L, claim.getTotal());
            assertEquals(1, claim.getRows().size());
            assertEquals("t-7", claim.getRows().get(0).getTaskId());
            verify(f.taskQuery, never()).listPage(anyInt(), anyInt());
            verify(f.hisTaskQuery, never()).listPage(anyInt(), anyInt());
        });
    }

    @Test
    void todoUsesTrustedTenantWhenSysUserTenantIsBlank() {
        Fixture f = new Fixture();
        f.sysUser.setTenantId(null);
        when(f.mapper.countTodoWorkOrderTaskIds(eq("t1"), eq("u1"), eq(true), any(), any(), any(), any(), any())).thenReturn(1L);
        when(f.mapper.selectTodoWorkOrderTaskIdsPage(eq("t1"), eq("u1"), eq(true), any(), any(), any(), any(), any(), eq(0L), eq(10)))
                .thenReturn(Collections.singletonList("task-1"));
        Task task = mock(Task.class);
        when(task.getId()).thenReturn("task-1");
        when(task.getProcessInstanceId()).thenReturn("pi-1");
        when(task.getName()).thenReturn("审批");
        when(task.getProcessDefinitionId()).thenReturn("pd-1");
        when(f.taskQuery.list()).thenReturn(Collections.singletonList(task));
        when(f.mapper.selectVoList(any())).thenReturn(Collections.singletonList(vo("pi-1")));
        when(f.pd.getName()).thenReturn("工单流程");
        when(f.pd.getVersion()).thenReturn(2);
        when(f.categoryLookup.queryCategoryName(any(), any())).thenReturn("巡检");

        withSecurityContext(f.loginUser, true, () -> {
            TableDataInfo<WorkOrderVo> table = f.service.selectPageTodoWorkOrderList(
                    new ProcessQuery(), new WorkOrderBo(), page(1, 10), f.sysUser);
            assertEquals(1, table.getRows().size());
            assertEquals("工单流程", table.getRows().get(0).getProcDefName());
            verify(f.pdQuery).processDefinitionTenantId("t1");
        });
    }

    private static void withSecurityContext(LoginUser loginUser, boolean allowed, Runnable body) {
        SaTokenContext previousContext = SaManager.getSaTokenContextOrSecond();
        StpLogic previousLogic = StpUtil.getStpLogic();
        StpLogic logic = mock(StpLogic.class);
        when(logic.hasPermission(any())).thenReturn(allowed);
        java.util.Map<String, Object> attrs = new java.util.HashMap<>();
        SaStorage storage = new SaStorage() {
            @Override public Object getSource() { return attrs; }
            @Override public Object get(String key) { return attrs.get(key); }
            @Override public SaStorage set(String key, Object value) { attrs.put(key, value); return this; }
            @Override public SaStorage delete(String key) { attrs.remove(key); return this; }
        };
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextForThreadLocalStorage.setBox(null, null, storage);
        StpUtil.setStpLogic(logic);
        SaHolder.getStorage().set(LoginHelper.LOGIN_USER_KEY, loginUser);
        try {
            body.run();
        } finally {
            SaTokenContextForThreadLocalStorage.clearBox();
            StpUtil.setStpLogic(previousLogic);
            SaManager.setSaTokenContext(previousContext);
        }
    }

    private static PageQuery page(int num, int size) {
        PageQuery pq = new PageQuery();
        pq.setPageNum(num);
        pq.setPageSize(size);
        return pq;
    }

    private static WorkOrderVo vo(String procInsId) {
        WorkOrderVo vo = new WorkOrderVo();
        vo.setId("wo-" + procInsId);
        vo.setProcInsId(procInsId);
        vo.setWorkorderId("cat-1");
        return vo;
    }

    private static class Fixture {
        final WorkOrderMapper mapper = mock(WorkOrderMapper.class);
        final RepositoryService repo = mock(RepositoryService.class);
        final UserService userService = mock(UserService.class);
        final TaskService taskService = mock(TaskService.class);
        final RuntimeService runtimeService = mock(RuntimeService.class);
        final HistoryService historyService = mock(HistoryService.class);
        final ProcessEngine engine = mock(ProcessEngine.class);
        final IWorkOrderAppService appService = mock(IWorkOrderAppService.class);
        final IWorkOrderSynthesisService synthesisService = mock(IWorkOrderSynthesisService.class);
        final CategoryLookupService categoryLookup = mock(CategoryLookupService.class);
        final ISysDeptService deptService = mock(ISysDeptService.class);
        final ISysUserService sysUserService = mock(ISysUserService.class);
        final SysUserServiceImpl sysUserServiceImpl = mock(SysUserServiceImpl.class);
        final IWfUserInterfaceFieldService fieldService = mock(IWfUserInterfaceFieldService.class);
        final IProcessViewLogService viewLogService = mock(IProcessViewLogService.class);

        final HistoricProcessInstanceQuery hisProcQuery = mock(HistoricProcessInstanceQuery.class, RETURNS_SELF);
        final HistoricVariableInstanceQuery hisVarQuery = mock(HistoricVariableInstanceQuery.class, RETURNS_SELF);
        final HistoricTaskInstanceQuery hisTaskQuery = mock(HistoricTaskInstanceQuery.class, RETURNS_SELF);
        final TaskQuery taskQuery = mock(TaskQuery.class, RETURNS_SELF);
        final ProcessDefinitionQuery pdQuery = mock(ProcessDefinitionQuery.class, RETURNS_SELF);
        final ProcessDefinition pd = mock(ProcessDefinition.class);

        final LoginUser loginUser = new LoginUser();
        final SysUser sysUser = new SysUser();
        final WorkOrderServiceImpl service;

        Fixture() {
            loginUser.setTenantId("t1");
            sysUser.setTenantId("t1");
            sysUser.setUserId("u1");
            SysRole role = new SysRole();
            role.setRoleId("r1");
            sysUser.setRoles(Collections.singletonList(role));
            when(historyService.createHistoricProcessInstanceQuery()).thenReturn(hisProcQuery);
            when(historyService.createHistoricVariableInstanceQuery()).thenReturn(hisVarQuery);
            doReturn(null).when(hisVarQuery).singleResult();
            when(historyService.createHistoricTaskInstanceQuery()).thenReturn(hisTaskQuery);
            when(taskService.createTaskQuery()).thenReturn(taskQuery);
            when(repo.createProcessDefinitionQuery()).thenReturn(pdQuery);
            doReturn(pd).when(pdQuery).singleResult();
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), WorkOrder.class);
            service = new WorkOrderServiceImpl(
                    mapper, repo, userService, taskService, runtimeService, historyService, engine,
                    appService, synthesisService, categoryLookup, deptService, sysUserService,
                    sysUserServiceImpl, fieldService, viewLogService);
        }
    }
}
