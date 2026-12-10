package com.ruoyi.vlstream.pro.mall.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("vls_mall_policy_config")
public class VlsMallPolicyConfig {
    @TableId
    private String tenantId;
    private Integer enforceRecordingEntitlement;
    private Integer enforceRetentionLimit;
    private Integer autoOssArchive;
    private String updatedBy;
    private Date updateTime;
}
