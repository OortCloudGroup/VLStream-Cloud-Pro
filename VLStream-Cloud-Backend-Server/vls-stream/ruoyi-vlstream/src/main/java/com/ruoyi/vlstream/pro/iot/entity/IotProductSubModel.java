package com.ruoyi.vlstream.pro.iot.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("iot_product_sub_model")
public class IotProductSubModel {

    @TableId
    private String id;
    private String tenantId;
    private String parentProductId;
    private String subProductId;
    private String displayAlias;
    private Integer sortOrder;
    private String createBy;
    private Date createTime;
    private Date updateTime;
}
