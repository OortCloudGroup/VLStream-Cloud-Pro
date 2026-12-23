package com.ruoyi.vlstream.pro.iot.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.util.Date;

@Data
@TableName("iot_rule_trigger")
public class IotRuleTrigger {

    @TableId
    private String id;
    private String tenantId;
    private String productId;
    private String name;
    private String identifier;
    private String conditionOp;
    private Double thresholdX;
    private Double thresholdY;
    private String thresholdValue;
    private Integer durationMinutes;
    private Integer cooldownSeconds;
    private String alarmTemplate;
    private String notifyChannelsJson;
    private String notifyContactsJson;
    private Integer linkageEnabled;
    private String linkageTargetDeviceId;
    private String linkageServiceIdentifier;
    private String linkageParamsJson;
    private Integer enabled;
    private Date lastTriggeredAt;
    @Version
    private Integer revision;
    @TableLogic(value = "0", delval = "1")
    private String delFlag;
    private String createBy;
    private Date createTime;
    private Date updateTime;
}
