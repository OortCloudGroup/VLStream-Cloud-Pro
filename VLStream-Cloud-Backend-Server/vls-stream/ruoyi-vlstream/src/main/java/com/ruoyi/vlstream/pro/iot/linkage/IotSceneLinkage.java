package com.ruoyi.vlstream.pro.iot.linkage;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableLogic;
import lombok.Data;
import java.util.Date;

@Data
@TableName("iot_scene_linkage")
public class IotSceneLinkage {
    @TableId
    private String id;
    private String tenantId;
    private String name;
    private String description;
    private String triggerLogic;
    private String conditionsJson;
    private String actionsJson;
    private String timeWindowJson;
    private Integer cooldownSeconds;
    private Integer enabled;
    private Date lastTriggeredAt;
    private Integer revision;
    @TableLogic(value = "0", delval = "1")
    private String delFlag;
    private String createBy;
    private Date createTime;
    private Date updateTime;
}
