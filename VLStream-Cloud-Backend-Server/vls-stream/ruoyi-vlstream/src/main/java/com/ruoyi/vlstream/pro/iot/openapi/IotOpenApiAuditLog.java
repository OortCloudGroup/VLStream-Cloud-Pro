package com.ruoyi.vlstream.pro.iot.openapi;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.util.Date;

@Data
@TableName("iot_open_api_audit_log")
public class IotOpenApiAuditLog {
    @TableId private String id;
    private String tenantId;
    private String appId;
    private String appKey;
    private String httpMethod;
    private String requestPath;
    private String clientIp;
    private String nonce;
    private Integer responseStatus;
    private Long latencyMs;
    private String errorMessage;
    private Date createdAt;
}
