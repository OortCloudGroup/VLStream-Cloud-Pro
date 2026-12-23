package com.ruoyi.vlstream.pro.iot.openapi;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.ToString;
import java.util.Date;

@Data
@TableName("iot_open_api_app")
public class IotOpenApiApp {
    @TableId private String id;
    private String tenantId;
    private String appName;
    private String appKey;
    @JsonIgnore @ToString.Exclude private String appSecretEncrypted;
    private String scopesJson;
    private String ipAllowlistJson;
    private String subscribedProductIdsJson;
    private Integer rateLimitQps;
    private Integer enabled;
    private String description;
    private Date lastUsedAt;
    private Long callCount;
    @Version private Integer revision;
    @TableLogic(value = "0", delval = "1") private String delFlag;
    private String createBy;
    private Date createTime;
    private Date updateTime;
}
