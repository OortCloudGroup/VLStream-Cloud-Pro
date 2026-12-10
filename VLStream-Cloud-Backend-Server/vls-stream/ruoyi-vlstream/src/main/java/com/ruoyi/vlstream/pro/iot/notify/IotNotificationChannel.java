package com.ruoyi.vlstream.pro.iot.notify;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableLogic;
import lombok.Data;
import java.util.Date;

@Data
@TableName("iot_notification_channel")
public class IotNotificationChannel {
    @TableId
    private String id;
    private String tenantId;
    private String name;
    private String channelType;
    private String endpointUrl;
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String secretEncrypted;
    @com.baomidou.mybatisplus.annotation.TableField(exist = false)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    private String secret;

    public boolean getHasSecret() { return secretEncrypted != null && !secretEncrypted.isEmpty(); }
    private String extraConfigJson;
    private Integer enabled;
    private String lastTestStatus;
    private Date lastTestAt;
    private String lastError;
    private Integer revision;
    @TableLogic(value = "0", delval = "1")
    private String delFlag;
    private String createBy;
    private Date createTime;
    private Date updateTime;
}
