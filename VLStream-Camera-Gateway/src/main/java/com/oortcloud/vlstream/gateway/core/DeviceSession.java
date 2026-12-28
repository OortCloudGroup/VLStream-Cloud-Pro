package com.oortcloud.vlstream.gateway.core;

import lombok.Data;

import java.time.OffsetDateTime;

/**
 * 在线设备会话
 */
@Data
public class DeviceSession {

    private String adapter;
    /** 设备注册 ID（ISUP 设备ID） */
    private String deviceId;
    /** 业务设备编码（映射后） */
    private String deviceCode;
    private String serial;
    private Integer loginId;
    private String ip;
    private Integer port;
    private String firmware;
    private String protocolVersion;
    private OffsetDateTime onlineTime;
    private OffsetDateTime lastEventTime;
}
