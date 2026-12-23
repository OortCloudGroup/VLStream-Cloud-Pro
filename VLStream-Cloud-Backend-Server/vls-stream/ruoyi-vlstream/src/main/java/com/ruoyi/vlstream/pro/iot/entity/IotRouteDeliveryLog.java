package com.ruoyi.vlstream.pro.iot.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("iot_route_delivery_log")
public class IotRouteDeliveryLog {

    @TableId
    private String id;
    private String tenantId;
    private String productId;
    private String routeId;
    private String routeType;
    private String deviceId;
    private String eventType;
    private String targetSummary;
    private String payloadJson;
    private String status;
    private Integer httpStatus;
    private String errorMessage;
    private Date deliveredAt;
}
