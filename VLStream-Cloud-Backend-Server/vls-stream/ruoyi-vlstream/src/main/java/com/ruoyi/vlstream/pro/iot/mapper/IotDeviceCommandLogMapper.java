package com.ruoyi.vlstream.pro.iot.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ruoyi.vlstream.pro.iot.entity.IotDeviceCommandLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

@Mapper
public interface IotDeviceCommandLogMapper extends BaseMapper<IotDeviceCommandLog> {

    @InterceptorIgnore(tenantLine = "true")
    @Update("UPDATE iot_device_command_log SET status='TIMEOUT', error_message=#{reason} " +
            "WHERE status='PENDING' AND created_at < #{cutoff}")
    int markPendingCommandsTimedOut(@Param("cutoff") Date cutoff, @Param("reason") String reason);
}
