package com.ruoyi.vlstream.pro.iot.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface IotGatewayEndpointMapper extends BaseMapper<IotGatewayEndpoint> {
    @Update("UPDATE iot_gateway_endpoint SET received_count=received_count+1, last_message_at=CURRENT_TIMESTAMP, last_error=NULL WHERE tenant_id=#{tenant} AND id=#{id} AND del_flag='0'")
    int received(@Param("tenant") String tenant, @Param("id") String id);

    @Update("UPDATE iot_gateway_endpoint SET last_error=#{error} WHERE tenant_id=#{tenant} AND id=#{id} AND del_flag='0'")
    int error(@Param("tenant") String tenant, @Param("id") String id, @Param("error") String error);
}
