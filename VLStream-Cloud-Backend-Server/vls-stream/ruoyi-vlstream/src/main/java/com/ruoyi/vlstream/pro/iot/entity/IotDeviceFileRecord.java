package com.ruoyi.vlstream.pro.iot.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("iot_device_file_record")
public class IotDeviceFileRecord {

    @TableId
    private String id;
    private String tenantId;
    private String productId;
    private String deviceId;
    private String fileName;
    private String contentType;
    private Long sizeBytes;
    private String sha256;
    private String storageBackend;
    private String objectKey;
    private Integer validateOnly;
    private String status;
    private String errorMessage;
    private String createBy;
    private Date createTime;
    @TableLogic(value = "0", delval = "1")
    private String delFlag;
}
