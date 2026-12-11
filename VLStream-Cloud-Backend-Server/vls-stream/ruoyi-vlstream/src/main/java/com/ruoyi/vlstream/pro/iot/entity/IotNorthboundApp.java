package com.ruoyi.vlstream.pro.iot.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.util.Date;

@Data
@TableName("iot_northbound_app")
public class IotNorthboundApp {

    @TableId
    private String id;
    private String tenantId;
    private String appName;
    private String appKey;
    private String appSecretEnc;
    private String webhookUrl;
    private String subscribedProductIdsJson;
    private String description;
    private String status;
    private Date lastUsedAt;
    @Version
    private Integer revision;
    @TableLogic(value = "0", delval = "1")
    private String delFlag;
    private String createBy;
    private Date createTime;
    private Date updateTime;
}
