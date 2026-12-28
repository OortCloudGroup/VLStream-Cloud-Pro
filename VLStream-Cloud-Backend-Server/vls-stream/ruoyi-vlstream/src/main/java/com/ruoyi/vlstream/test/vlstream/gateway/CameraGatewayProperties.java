package com.ruoyi.vlstream.test.vlstream.gateway;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 独立多协议摄像头网关（ISUP / 大华）连接配置
 */
@Data
@Component
@ConfigurationProperties(prefix = "vlstream.camera-gateway")
public class CameraGatewayProperties {
    private boolean enabled = false;
    private String baseUrl = "http://127.0.0.1:8095";
    private String token = "";
    private String zlmPublicBaseUrl = "";
    private long syncIntervalMs = 30000L;
    private int timeoutSeconds = 12;
}
