package com.ruoyi.vlstream.pro.iot.notify.mapper;

import com.ruoyi.vlstream.pro.iot.notify.IotNotificationChannel;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface IotNotificationChannelMapper extends BaseMapper<IotNotificationChannel> {
    @org.apache.ibatis.annotations.Insert("INSERT INTO sys_notice (notice_id, tenant_id, notice_title, notice_type, notice_content, status, create_time) "
            + "VALUES (#{id}, #{tenant}, #{title}, '1', #{body}, '0', NOW())")
    int insertInbox(@org.apache.ibatis.annotations.Param("id") long id, @org.apache.ibatis.annotations.Param("tenant") String tenant,
                    @org.apache.ibatis.annotations.Param("title") String title, @org.apache.ibatis.annotations.Param("body") String body);
}
