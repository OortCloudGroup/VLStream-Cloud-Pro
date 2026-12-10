package com.ruoyi.vlstream.pro.iot.openapi.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ruoyi.vlstream.pro.iot.openapi.IotOpenApiApp;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface IotOpenApiAppMapper extends BaseMapper<IotOpenApiApp> {
    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT * FROM iot_open_api_app WHERE app_key = #{appKey} AND del_flag = '0' LIMIT 1")
    IotOpenApiApp findByAppKey(@Param("appKey") String appKey);

    @Update("UPDATE iot_open_api_app SET call_count = call_count + 1, last_used_at = CURRENT_TIMESTAMP "
        + "WHERE id = #{id} AND tenant_id = #{tenantId} AND enabled = 1 AND del_flag = '0' AND revision = #{revision}")
    int recordUse(IotOpenApiApp app);
}
