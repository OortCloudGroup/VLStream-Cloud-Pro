package com.ruoyi.vlstream.test.vlstream.finetune;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@TableName("vls_finetune_session")
public class FineTuneSession {
    @TableId
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    private String tenantId;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long actorId;
    private String sessionName;
    private String sourceType;
    private String protocol;
    private String deviceRowId;
    private String channelId;
    private String streamUrl;
    private Date recordingStart;
    private Date recordingEnd;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long sourceDatasetId;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long mergeBaseDatasetId;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long algorithmId;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long baseModelId;
    private String targetVersion;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long nodeId;
    private Integer epochs;
    private Integer batchSize;
    private Integer imgSize;
    private Integer frameCount;
    private Double intervalSec;
    private String autoLabelMode;
    private BigDecimal acceptThreshold;
    private String status;
    private Integer progress;
    private Integer capturedCount;
    private Integer labeledCount;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long trainingId;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long publishedModelId;
    private String logsJson;
    private String errorMessage;
    @TableLogic
    private Integer isDeleted;
    private Date createTime;
    private Date updateTime;
}
