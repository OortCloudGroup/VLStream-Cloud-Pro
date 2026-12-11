package com.ruoyi.vlstream.pro.iot.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("iot_bim_layout")
public class IotBimLayout {

    @TableId
    private String id;
    private String tenantId;
    private String templateId;
    private String stylePreset;
    private String pinsJson;
    private Integer revision;
    private String createBy;
    private Date createTime;
    private String updateBy;
    private Date updateTime;
}
