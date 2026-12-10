package com.ruoyi.vlstream.pro.iot.linkage.mapper;

import com.ruoyi.vlstream.pro.iot.linkage.IotSceneLinkage;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface IotSceneLinkageMapper extends BaseMapper<IotSceneLinkage> {
    @org.apache.ibatis.annotations.Update("UPDATE iot_scene_linkage SET last_triggered_at = NOW() WHERE id = #{id} AND tenant_id = #{tenant} "
            + "AND enabled = 1 AND del_flag = '0' AND revision = #{revision} AND (last_triggered_at IS NULL "
            + "OR TIMESTAMPDIFF(SECOND, last_triggered_at, NOW()) >= cooldown_seconds)")
    int claim(@Param("id") String id, @Param("tenant") String tenant, @Param("revision") Integer revision);

}
