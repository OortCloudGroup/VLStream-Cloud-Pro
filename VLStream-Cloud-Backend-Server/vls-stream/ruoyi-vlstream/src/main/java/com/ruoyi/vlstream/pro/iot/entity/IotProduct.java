package com.ruoyi.vlstream.pro.iot.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.util.Date;

@Data
@TableName("iot_product")
public class IotProduct {

    @TableId
    private String id;
    private String tenantId;
    private String productKey;
    private String name;
    private String vendor;
    private String category;
    private String serialParams;
    private String nodeType;
    private String protocolType;
    private String dataFormat;
    private String traitCodesJson;
    private String iconUrl;
    private String coverImagesJson;
    private String description;
    private String detailHtml;
    private Integer isTemplate;
    private String sourceTemplateId;
    private String sourceDeploymentUid;
    private String sourceDeploymentVersion;
    private Integer publishedVersion;
    private String status;
    @Version
    private Integer revision;
    @TableLogic(value = "0", delval = "1")
    private String delFlag;
    private String createBy;
    private Date createTime;
    private Date updateTime;
}
