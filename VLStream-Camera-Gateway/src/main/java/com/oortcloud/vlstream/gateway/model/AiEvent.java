package com.oortcloud.vlstream.gateway.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 统一 AI 事件模型（《统一AI事件模型契约》v1.0，网关 → 业务系统）
 *
 * 字段与 person-server AiEventReceiveReqVO 保持一致。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AiEvent {

    private String eventId;
    private String vendor;
    private String accessProtocol;
    private String deviceCode;
    private String deviceSerial;
    private Integer channel;
    /** 标准事件类型，见 {@link StandardEventType} */
    private String eventType;
    private String vendorEventType;
    private String eventName;
    /** ISO8601，带时区 */
    private String eventTime;
    private String severity;
    /** AI_EVENT / NORMAL_ALARM / DEVICE_STATUS */
    private String sourceType;
    private String createTime;
    private List<Target> targets = new ArrayList<>();
    private String imageUrl;
    private String bgImageUrl;
    private String imageBase64;
    private String imageFileName;
    private String videoClipUrl;
    private Location location;
    private String description;
    private String rawPayload;
    private Map<String, Object> attributes = new LinkedHashMap<>();

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Target {
        private String targetType;
        private String targetId;
        private Map<String, Object> bbox;
        private Map<String, Object> faceBox;
        private Map<String, Object> attributes;
        private Double score;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Location {
        private String pointId;
        private Double lng;
        private Double lat;
        private String address;
    }

    /**
     * 日志用简述（不含图片）
     */
    public String brief() {
        return "eventId=" + eventId + ", device=" + deviceCode + ", ch=" + channel + ", type=" + eventType
                + "(" + vendorEventType + "), time=" + eventTime + ", image=" + (imageBase64 != null ? imageBase64.length() + "b64" : imageUrl);
    }
}
