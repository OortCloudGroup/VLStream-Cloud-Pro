package com.ruoyi.vlstream.test.vlstream.scene;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.util.Date;

@Data
@TableName("vls_camera_schedule_state")
public class CameraScheduleState {
    @TableId
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    private String tenantId;
    private String cameraKey;
    private String deviceName;
    private String activeRuleIdsJson;
    private String activeAlgorithmsJson;
    private Date nextSwitchAt;
    private String nextAlgorithmsJson;
    private String syncChannel;
    private String syncStatus;
    private String syncMessage;
    private Date lastSyncedAt;
    private Date createTime;
    private Date updateTime;
}
