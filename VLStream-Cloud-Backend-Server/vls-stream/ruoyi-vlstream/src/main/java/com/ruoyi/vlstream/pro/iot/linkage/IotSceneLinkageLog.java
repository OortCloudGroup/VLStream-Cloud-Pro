package com.ruoyi.vlstream.pro.iot.linkage;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.util.Date;

@Data
@TableName("iot_scene_linkage_log")
public class IotSceneLinkageLog {
    @TableId
    private String id;
    private String tenantId;
    private String ruleId;
    private String ruleName;
    private String sourceDeviceId;
    private String triggerEvent;
    private String matchedConditionsJson;
    private String actionResultsJson;
    private String status;
    private Date triggeredAt;
}
