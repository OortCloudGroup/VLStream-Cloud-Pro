package com.ruoyi.vlstream.pro.mall.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.util.Date;

@Data
@TableName("vls_smart_service_binding")
public class VlsSmartServiceBinding {

    @TableId
    private String id;
    private String tenantId;
    private String entitlementId;
    private String skuCode;
    private String deviceId;
    private String deviceName;
    private String routeMode;
    private String roiPolygonsJson;
    private String externalProvisionRef;
    private String provisionDetail;
    private String dispatchStatus;
    private String dispatchDetail;
    private Integer enabled;
    @Version
    private Integer revision;
    private String createBy;
    private Date createTime;
    private Date updateTime;
}
