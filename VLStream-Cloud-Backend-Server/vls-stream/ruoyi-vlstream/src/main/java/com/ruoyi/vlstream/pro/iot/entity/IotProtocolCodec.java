package com.ruoyi.vlstream.pro.iot.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.util.Date;

@Data
@TableName("iot_protocol_codec")
public class IotProtocolCodec {

    @TableId
    private String id;
    private String tenantId;
    private String productId;
    private String name;
    private String codecType;
    private String direction;
    private String sourceParserUid;
    private String sourceParserVersion;
    private String scriptContent;
    private String mappingJson;
    private Integer enabled;
    @Version
    private Integer revision;
    @TableLogic(value = "0", delval = "1")
    private String delFlag;
    private String createBy;
    private Date createTime;
    private Date updateTime;
}
