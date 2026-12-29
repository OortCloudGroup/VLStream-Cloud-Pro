package com.ruoyi.vlstream.test.vlstream.scene;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@TableName("vls_scene_schedule_rule")
public class SceneScheduleRule {
    @TableId
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    private String tenantId;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long actorId;
    private String ruleName;
    private String sceneId;
    private String executionMode;
    private String deviceProtocol;
    private String deviceRowId;
    private String deviceBusinessId;
    private String deviceName;
    private String channelId;
    private String streamGrantId;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long algorithmId;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long modelId;
    private String algorithmName;
    private String eventType;
    private String eventLabel;
    private String targetClassesJson;
    private BigDecimal confidence;
    private Integer confirmFrames;
    private Integer cooldownSeconds;
    private String roiPolygonsJson;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long nodeId;
    private String scheduleKind;
    private String weekdaysJson;
    private String startTime;
    private String endTime;
    private String validFrom;
    private String validTo;
    private Integer priority;
    private Boolean enabled;
    private Boolean vlmReviewEnabled;
    private Boolean autoWorkOrder;
    private String severity;
    private String color;
    @TableLogic
    private Integer isDeleted;
    private Date createTime;
    private Date updateTime;

    @TableField(exist = false)
    private String cameraKey;

    public String resolvedCameraKey() {
        String proto = deviceProtocol == null ? "UNKNOWN" : deviceProtocol.trim().toUpperCase();
        String row = deviceRowId == null ? "" : deviceRowId.trim();
        String ch = (channelId == null || channelId.trim().isEmpty()) ? "1" : channelId.trim();
        return proto + ":" + row + ":" + ch;
    }
}
