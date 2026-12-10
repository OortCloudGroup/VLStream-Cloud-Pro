package com.ruoyi.vlstream.pro.iot.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.util.Date;

@Data
@TableName("iot_video_restream_task")
public class IotVideoRestreamTask {

    @TableId
    private String id;
    private String tenantId;
    private String productId;
    private String deviceId;
    private String name;
    private String targetRtmpUrl;
    private String streamKeyEnc;
    private String sourceStreamUrl;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String zlmProxyKey;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String lastError;
    private Date lastSyncedAt;
    private String status;
    private Integer enabled;
    @Version
    private Integer revision;
    @TableLogic(value = "0", delval = "1")
    private String delFlag;
    private String createBy;
    private Date createTime;
    private Date updateTime;
}
