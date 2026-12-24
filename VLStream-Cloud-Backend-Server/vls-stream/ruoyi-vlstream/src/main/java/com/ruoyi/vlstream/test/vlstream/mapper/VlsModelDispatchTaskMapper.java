/*
 * SPDX-FileCopyrightText: 2021 RuoYi-Flowable-Plus
 * SPDX-FileCopyrightText: 2026 OortCloud (https://vls.oortcloudsmart.com/en/)
 * SPDX-License-Identifier: MIT
 * Created by: RuoYi-Flowable-Plus
 * Updated by: ChaoQun Lei
 */

package com.ruoyi.vlstream.test.vlstream.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.ModelDispatchTask;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * Model dispatch task mapper.
 */
public interface VlsModelDispatchTaskMapper extends BaseMapper<ModelDispatchTask> {

	@InterceptorIgnore(tenantLine = "true")
	@Select("SELECT * FROM vls_model_dispatch_task WHERE request_id = #{requestId} AND (is_deleted = 0 OR is_deleted IS NULL) LIMIT 1")
	ModelDispatchTask selectByRequestIdIgnoreTenant(@Param("requestId") String requestId);
}
