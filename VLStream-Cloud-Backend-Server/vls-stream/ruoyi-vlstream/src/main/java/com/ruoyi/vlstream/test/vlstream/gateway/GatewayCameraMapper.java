package com.ruoyi.vlstream.test.vlstream.gateway;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface GatewayCameraMapper extends BaseMapper<GatewayCamera> {

    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT * FROM vls_gateway_camera WHERE tenant_id = #{tenantId} AND protocol = #{protocol} AND device_id = #{deviceId} LIMIT 1")
    GatewayCamera selectIncludingDeleted(@Param("tenantId") String tenantId,
                                         @Param("protocol") String protocol,
                                         @Param("deviceId") String deviceId);

    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT * FROM vls_gateway_camera WHERE protocol = #{protocol} AND device_id = #{deviceId}")
    List<GatewayCamera> selectByProtocolAndDeviceIdAllTenants(@Param("protocol") String protocol,
                                                              @Param("deviceId") String deviceId);

    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT * FROM vls_gateway_camera WHERE is_deleted = 0 AND status = 'ONLINE'")
    List<GatewayCamera> selectAllOnlineAllTenants();

    @InterceptorIgnore(tenantLine = "true")
    @Update("UPDATE vls_gateway_camera SET is_deleted = 0, device_name = #{deviceName}, serial_no = #{serialNo}, "
            + "ip_address = #{ipAddress}, port = #{port}, username = #{username}, password_enc = #{passwordEnc}, "
            + "channel_no = #{channelNo}, status = #{status}, last_heartbeat_at = #{lastHeartbeatAt}, "
            + "latitude = #{latitude}, longitude = #{longitude}, address = #{address}, remark = #{remark}, "
            + "extra_json = #{extraJson}, create_user = #{createUser}, update_time = #{updateTime} WHERE id = #{id}")
    int restoreCamera(GatewayCamera cam);
}
