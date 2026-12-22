package com.ruoyi.vlstream.pro.iot.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface IotGatewayEndpointMapper extends BaseMapper<IotGatewayEndpoint> {
    // Explicit projection keeps host, device identity, secrets and counters out of the template copy path.
    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT name,protocol_type,transport_mode,port,slave_id,poll_interval_seconds,frame_delimiter," +
        "register_mapping_json,codec_id,snmp_version FROM iot_gateway_endpoint " +
        "WHERE tenant_id=#{tenantId} AND product_id=#{productId} AND del_flag='0'")
    List<IotGatewayEndpoint> selectTemplateMappings(@Param("tenantId") String tenantId,
                                                   @Param("productId") String productId);

    @Update("UPDATE iot_gateway_endpoint SET received_count=received_count+1, last_message_at=CURRENT_TIMESTAMP, last_error=NULL WHERE tenant_id=#{tenant} AND id=#{id} AND del_flag='0'")
    int received(@Param("tenant") String tenant, @Param("id") String id);

    @Update("UPDATE iot_gateway_endpoint SET last_error=#{error} WHERE tenant_id=#{tenant} AND id=#{id} AND del_flag='0'")
    int error(@Param("tenant") String tenant, @Param("id") String id, @Param("error") String error);

    @InterceptorIgnore(tenantLine = "true")
    @Update("UPDATE iot_gateway_endpoint SET status='STOPPED', active_port=NULL, last_error=#{reason} WHERE status='RUNNING' AND del_flag='0'")
    int resetStaleRunningGateways(@Param("reason") String reason);
}
