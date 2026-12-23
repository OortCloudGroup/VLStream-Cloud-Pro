package com.ruoyi.vlstream.pro.iot.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.Date;

@Data
@TableName("iot_device")
public class IotDevice {

    @TableId
    private String id;
    private String tenantId;
    private String deviceId;
    private String productId;
    private String productKey;
    private Integer modelVersion;
    private String deviceName;
    private String nodeType;
    private String parentGatewayDeviceId;
    private String onlineStatus;
    private Date lastHeartbeatAt;
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String tenantBindingProof;
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String deviceSecretEnc;
    @TableField(exist = false)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String issuedDeviceSecret;
    @TableField(exist = false)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String issuedBindingProof;
    private String externalAdapterRefJson;
    private Double longitude;
    private Double latitude;
    private String address;
    @Version
    private Integer revision;
    @TableLogic(value = "0", delval = "1")
    private String delFlag;
    private String createBy;
    private Date createTime;
    private Date updateTime;
}
