/*
 * SPDX-FileCopyrightText: 2021 RuoYi-Flowable-Plus
 * SPDX-FileCopyrightText: 2026 OortCloud (https://vls.oortcloudsmart.com/en/)
 * SPDX-License-Identifier: MIT
 * Created by: RuoYi-Flowable-Plus
 * Updated by: ChaoQun Lei
 */

package com.ruoyi.workorder.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.ruoyi.common.core.mapper.BaseMapperPlus;
import com.ruoyi.flowable.core.domain.ProcessQuery;
import com.ruoyi.workorder.domain.WorkOrder;
import com.ruoyi.workorder.domain.bo.WorkOrderBo;
import com.ruoyi.workorder.domain.vo.WorkOrderVo;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.Date;
import java.util.List;

/**
 * work orderMapperinterface
 *
 * @author
 * @date 2025-01-02
 */
public interface WorkOrderMapper extends BaseMapperPlus<WorkOrderMapper, WorkOrder, WorkOrderVo> {

    @InterceptorIgnore(tenantLine = "true")
    long countOwnWorkOrderProcInsIds(@Param("tenant") String tenant,
                                     @Param("userId") String userId,
                                     @Param("ordinaryAllowed") boolean ordinaryAllowed,
                                     @Param("bo") WorkOrderBo bo,
                                     @Param("pq") ProcessQuery pq,
                                     @Param("categoryIds") Collection<String> categoryIds);

    @InterceptorIgnore(tenantLine = "true")
    List<String> selectOwnWorkOrderProcInsIdsPage(@Param("tenant") String tenant,
                                                  @Param("userId") String userId,
                                                  @Param("ordinaryAllowed") boolean ordinaryAllowed,
                                                  @Param("bo") WorkOrderBo bo,
                                                  @Param("pq") ProcessQuery pq,
                                                  @Param("categoryIds") Collection<String> categoryIds,
                                                  @Param("offset") long offset,
                                                  @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    long countTodoWorkOrderTaskIds(@Param("tenant") String tenant,
                                   @Param("userId") String userId,
                                   @Param("ordinaryAllowed") boolean ordinaryAllowed,
                                   @Param("bo") WorkOrderBo bo,
                                   @Param("pq") ProcessQuery pq,
                                   @Param("categoryIds") Collection<String> categoryIds,
                                   @Param("taskBeginTime") Date taskBeginTime,
                                   @Param("taskEndTime") Date taskEndTime);

    @InterceptorIgnore(tenantLine = "true")
    List<String> selectTodoWorkOrderTaskIdsPage(@Param("tenant") String tenant,
                                                @Param("userId") String userId,
                                                @Param("ordinaryAllowed") boolean ordinaryAllowed,
                                                @Param("bo") WorkOrderBo bo,
                                                @Param("pq") ProcessQuery pq,
                                                @Param("categoryIds") Collection<String> categoryIds,
                                                @Param("taskBeginTime") Date taskBeginTime,
                                                @Param("taskEndTime") Date taskEndTime,
                                                @Param("offset") long offset,
                                                @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    long countFinishedWorkOrderTaskIds(@Param("tenant") String tenant,
                                       @Param("userId") String userId,
                                       @Param("ordinaryAllowed") boolean ordinaryAllowed,
                                       @Param("bo") WorkOrderBo bo,
                                       @Param("categoryIds") Collection<String> categoryIds);

    @InterceptorIgnore(tenantLine = "true")
    List<String> selectFinishedWorkOrderTaskIdsPage(@Param("tenant") String tenant,
                                                    @Param("userId") String userId,
                                                    @Param("ordinaryAllowed") boolean ordinaryAllowed,
                                                    @Param("bo") WorkOrderBo bo,
                                                    @Param("categoryIds") Collection<String> categoryIds,
                                                    @Param("offset") long offset,
                                                    @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    long countClaimWorkOrderTaskIds(@Param("tenant") String tenant,
                                    @Param("userId") String userId,
                                    @Param("candidateGroups") Collection<String> candidateGroups,
                                    @Param("ordinaryAllowed") boolean ordinaryAllowed,
                                    @Param("bo") WorkOrderBo bo,
                                    @Param("pq") ProcessQuery pq,
                                    @Param("categoryIds") Collection<String> categoryIds,
                                    @Param("taskBeginTime") Date taskBeginTime,
                                    @Param("taskEndTime") Date taskEndTime);

    @InterceptorIgnore(tenantLine = "true")
    List<String> selectClaimWorkOrderTaskIdsPage(@Param("tenant") String tenant,
                                                 @Param("userId") String userId,
                                                 @Param("candidateGroups") Collection<String> candidateGroups,
                                                 @Param("ordinaryAllowed") boolean ordinaryAllowed,
                                                 @Param("bo") WorkOrderBo bo,
                                                 @Param("pq") ProcessQuery pq,
                                                 @Param("categoryIds") Collection<String> categoryIds,
                                                 @Param("taskBeginTime") Date taskBeginTime,
                                                 @Param("taskEndTime") Date taskEndTime,
                                                 @Param("offset") long offset,
                                                 @Param("limit") int limit);
}
