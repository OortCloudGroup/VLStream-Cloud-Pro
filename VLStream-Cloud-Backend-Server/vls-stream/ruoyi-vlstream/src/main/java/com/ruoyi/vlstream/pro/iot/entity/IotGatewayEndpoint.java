package com.ruoyi.vlstream.pro.iot.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.util.Date;

@Data
@TableName("iot_gateway_endpoint")
public class IotGatewayEndpoint {
    @TableId
    private String id;
    private String tenantId;
    private String productId;
    private String deviceId;
    private String name;
    private String protocolType;
    private String transportMode;
    private String host;
    private Integer port;
    private Integer slaveId;
    private Integer pollIntervalSeconds;
    private String frameDelimiter;
    private String registerMappingJson;
    private String codecId;
    private String status;
    private Integer activePort;
    private Long receivedCount;
    private Date lastMessageAt;
    private String lastError;
    private Integer revision;
    @TableLogic(value = "0", delval = "1")
    private String delFlag;
    private String createBy;
    private Date createTime;
    private Date updateTime;
}
