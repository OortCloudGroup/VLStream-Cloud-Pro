package com.ruoyi.vlstream.pro.mall.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("vls_recording_oss_archive")
public class VlsRecordingOssArchive {
    @TableId
    private String id;
    private String tenantId;
    private String sourceId;
    private String segmentId;
    private String deviceId;
    private String ossConfigKey;
    private String ossObjectKey;
    private Long sizeBytes;
    private String status;
    private String errorMessage;
    private Date archivedAt;
    private Date createTime;
}
