package com.ruoyi.vlstream.test.vlstream.gateway;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@TableName("vls_gateway_camera")
public class GatewayCamera {
    @TableId
    private Long id;
    private String tenantId;
    private String protocol;
    private String deviceId;
    private String deviceName;
    private String serialNo;
    private String ipAddress;
    private Integer port;
    private String username;
    private String passwordEnc;
    private Integer channelNo;
    private String status;
    private Date lastHeartbeatAt;
    private BigDecimal latitude;
    private BigDecimal longitude;
    private String address;
    private String remark;
    private String extraJson;
    @TableLogic
    private Integer isDeleted;
    private Long createUser;
    private Date createTime;
    private Date updateTime;

    @TableField(exist = false)
    private boolean hasPassword;
    @TableField(exist = false)
    private String password;
}
