package com.ruoyi.vlstream.pro.iot.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import lombok.Getter;
import lombok.Setter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Date;
import java.util.List;

@Mapper
public interface IotDeviceMapper extends BaseMapper<IotDevice> {

    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT * FROM iot_device WHERE device_id = #{deviceId} AND del_flag = '0' LIMIT 1")
    IotDevice selectByDeviceIdUnscoped(@Param("deviceId") String deviceId);

    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT * FROM iot_device WHERE del_flag = '0' AND online_status = 'ONLINE' " +
            "AND last_heartbeat_at IS NOT NULL AND last_heartbeat_at < #{cutoff} LIMIT 500")
    List<IotDevice> selectOnlineHeartbeatExpiredUnscoped(@Param("cutoff") Date cutoff);

    // One snapshot for each dialog refresh. The enrollment version may predate later publications.
    @Select("SELECT d.product_id, d.external_adapter_ref_json, m.version, m.tsl_json, s.reported_json " +
        "FROM iot_device d JOIN iot_product p ON p.id=d.product_id AND p.tenant_id=d.tenant_id " +
        "AND p.del_flag='0' AND p.is_template=0 AND p.published_version>0 " +
        "JOIN iot_thing_model m ON m.product_id=p.id AND m.tenant_id=p.tenant_id " +
        "AND m.version=p.published_version AND m.state='PUBLISHED' " +
        "LEFT JOIN iot_device_shadow s ON s.device_id=d.device_id AND s.tenant_id=d.tenant_id " +
        "WHERE d.tenant_id=#{tenantId} AND d.device_id=#{deviceId} AND d.del_flag='0'")
    DetailSource selectPublishedDetail(@Param("tenantId") String tenantId, @Param("deviceId") String deviceId);

    @Getter
    @Setter
    class DetailSource {
        private String productId;
        private String externalAdapterRefJson;
        private Integer version;
        private String tslJson;
        private String reportedJson;
    }
}
