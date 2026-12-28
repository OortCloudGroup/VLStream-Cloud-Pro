package com.ruoyi.vlstream.test.vlstream.gateway;

import cn.dev33.satoken.annotation.SaIgnore;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.vlstream.test.modules.system.service.IFileUploadService;
import com.ruoyi.vlstream.test.vlstream.cloudai.CloudAiLocalEventSink;
import com.ruoyi.vlstream.test.vlstream.enums.EventLevelEnum;
import com.ruoyi.vlstream.test.vlstream.enums.EventStatusEnum;
import com.ruoyi.vlstream.test.vlstream.mapper.VlsEventManagementMapper;
import com.ruoyi.vlstream.test.vlstream.pojo.dto.ActiveSafetyEventReport;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.EventManagement;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springblade.core.tool.api.R;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 接收 VLStream-Camera-Gateway（ISUP / 大华）推送的归一化 AI 事件。
 * 单租户写入 CloudAiLocalEventSink（主动安全+工单），多租户写入 vls_event_management；按 eventId 幂等去重。
 */
@Slf4j
@RestController
@RequestMapping("/vlsCameraGateway/internal")
@RequiredArgsConstructor
public class CameraGatewayEventIngestController {

    private static final AtomicLong EVENT_SEQ = new AtomicLong(System.currentTimeMillis());

    private final CameraGatewayProperties properties;
    private final VlsGatewayCameraService cameraService;
    private final VlsEventManagementMapper eventMapper;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private CloudAiLocalEventSink localEventSink;

    @Autowired(required = false)
    private IFileUploadService fileUploadService;

    @Value("${token.tenantType:single}")
    private String tenantType;

    @SaIgnore
    @PostMapping("/events")
    public R<Map<String, Object>> receive(
            @RequestHeader(value = CameraGatewayClient.TOKEN_HEADER, required = false) String token,
            @RequestHeader(value = "tenant-id", required = false) String headerTenant,
            @RequestBody JsonNode event) {
        if (!isAuthorized(token)) {
            throw new com.ruoyi.common.exception.ServiceException("网关令牌无效", 401);
        }
        if (event == null || !event.isObject()) {
            return R.fail("AI 事件不能为空");
        }
        String rawEventId = StringUtils.trimToEmpty(event.path("eventId").asText(""));
        String eventId = compactEventId(rawEventId);
        String deviceCode = StringUtils.trimToEmpty(event.path("deviceCode").asText(""));
        if (StringUtils.isBlank(deviceCode)) {
            return R.fail("deviceCode 不能为空");
        }
        String tenant = StringUtils.defaultIfBlank(StringUtils.trimToNull(headerTenant), "000000");

        // 幂等去重
        if (StringUtils.isNotBlank(eventId)) {
            Long dup = eventMapper.selectCount(new LambdaQueryWrapper<EventManagement>()
                    .eq(EventManagement::getTenantId, tenant)
                    .eq(EventManagement::getDeviceEventId, eventId));
            if (dup != null && dup > 0L) {
                Map<String, Object> dupRes = new LinkedHashMap<String, Object>();
                dupRes.put("processStatus", "DUPLICATE");
                dupRes.put("eventId", eventId);
                dupRes.put("message", "重复事件已忽略");
                return R.data(dupRes);
            }
        }

        String eventType = StringUtils.defaultIfBlank(event.path("eventType").asText(""), "OTHER");
        String eventName = StringUtils.defaultIfBlank(event.path("eventName").asText(""), eventType);
        String severity = StringUtils.upperCase(event.path("severity").asText("P2"), Locale.ROOT);
        String desc = StringUtils.defaultIfBlank(event.path("description").asText(""), eventName);
        String vendor = StringUtils.defaultIfBlank(event.path("vendor").asText(""), "GATEWAY");
        String protocol = StringUtils.defaultIfBlank(event.path("accessProtocol").asText(""), vendor);
        Date eventTime = parseTime(event.path("eventTime").asText(""));

        GatewayCamera cam = cameraService.findByDeviceId(tenant, deviceCode);
        String deviceName = cam != null ? cam.getDeviceName() : deviceCode;
        String address = event.path("location").path("address").asText(cam != null ? StringUtils.defaultString(cam.getAddress()) : "");

        String imageUrl = StringUtils.trimToNull(event.path("imageUrl").asText(null));
        String base64 = StringUtils.trimToNull(event.path("imageBase64").asText(null));
        if (imageUrl == null && base64 != null && fileUploadService != null) {
            imageUrl = tryUploadSnapshot(base64, event.path("imageFileName").asText(eventId + ".jpg"));
        }

        // 写入 vls_event_management（兼做幂等锚点与多租户主表）
        EventManagement row = new EventManagement();
        row.setTenantId(tenant);
        String fallbackId = StringUtils.defaultIfBlank(eventId, String.valueOf(EVENT_SEQ.incrementAndGet()));
        row.setMqttMessageId(compactEventId("gw-" + fallbackId));
        row.setDeviceEventId(fallbackId);
        row.setEventType(eventType);
        row.setEventDesc("[" + protocol + "] " + desc);
        row.setReportDevice(deviceName);
        row.setReportLocation(address);
        row.setReportImg(imageUrl);
        row.setReportTime(eventTime);
        row.setEventLevel(mapLevel(severity));
        row.setEventStatus(EventStatusEnum.pending);
        row.setEventData(event.toString());
        row.setIsReport(1);
        try {
            eventMapper.insert(row);
        } catch (org.springframework.dao.DuplicateKeyException dupEx) {
            Map<String, Object> dupRes = new LinkedHashMap<String, Object>();
            dupRes.put("processStatus", "DUPLICATE");
            dupRes.put("eventId", row.getDeviceEventId());
            dupRes.put("message", "重复事件已忽略");
            return R.data(dupRes);
        }

        // 单租户模式同步写入主动安全主表（CloudAiLocalEventSink）
        if ("single".equalsIgnoreCase(tenantType) && localEventSink != null) {
            try {
                ActiveSafetyEventReport report = ActiveSafetyEventReport.builder()
                        .sourceMessageId(row.getMqttMessageId())
                        .deviceEventId(row.getDeviceEventId())
                        .deviceId(deviceCode)
                        .deviceName(deviceName)
                        .deviceTag(protocol)
                        .eventType(eventType)
                        .description(row.getEventDesc())
                        .eventTime(eventTime)
                        .mediaId(imageUrl)
                        .imageMediaIds(imageUrl == null ? Collections.<String>emptyList() : Collections.singletonList(imageUrl))
                        .videoMediaIds(Collections.<String>emptyList())
                        .audioMediaIds(Collections.<String>emptyList())
                        .externalMedia(imageUrl != null)
                        .mqttPayloadJson(event.toString())
                        .address(address)
                        .longitude(cam != null ? cam.getLongitude() : null)
                        .latitude(cam != null ? cam.getLatitude() : null)
                        .build();
                localEventSink.create(tenant, row.getId(), report);
            } catch (Exception ex) {
                log.warn("写入主动安全事件槽位失败 eventId={} err={}", eventId, ex.getMessage());
            }
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("processStatus", "ACCEPTED");
        result.put("eventId", row.getDeviceEventId());
        result.put("id", String.valueOf(row.getId()));
        result.put("imageUrl", imageUrl);
        return R.data(result);
    }

    private boolean isAuthorized(String token) {
        String expected = properties.getToken();
        if (StringUtils.isBlank(expected) || StringUtils.isBlank(token)) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8));
    }

    private String tryUploadSnapshot(String base64, String fileName) {
        Path tempDir = null;
        Path tempPath = null;
        try {
            String pure = base64.contains(",") ? base64.substring(base64.indexOf(',') + 1) : base64;
            if (pure.length() > 28 * 1024 * 1024) {
                log.warn("网关事件抓拍图超出 20MB 限制，已跳过上传");
                return null;
            }
            byte[] bytes = Base64.getMimeDecoder().decode(pure);
            if (bytes.length == 0 || bytes.length > 20 * 1024 * 1024) {
                return null;
            }
            String lowerName = StringUtils.defaultIfBlank(fileName, "").toLowerCase(Locale.ROOT);
            String ext = lowerName.endsWith(".png") ? ".png" : (lowerName.endsWith(".webp") ? ".webp" : ".jpg");
            String safeName = java.util.UUID.randomUUID().toString().replace("-", "") + ext;
            tempDir = Files.createTempDirectory("vls-gw-evt-");
            tempPath = tempDir.resolve(safeName);
            Files.write(tempPath, bytes);
            File tempFile = tempPath.toFile();
            com.ruoyi.vlstream.test.vlstream.pojo.dto.FileResponseDto dto = fileUploadService.uploadFile("", "", tempFile);
            return dto == null ? null : StringUtils.trimToNull(dto.getUrl());
        } catch (Exception ex) {
            log.warn("网关事件抓拍图上传失败：{}", ex.getMessage());
            return null;
        } finally {
            try {
                if (tempPath != null) {
                    Files.deleteIfExists(tempPath);
                }
                if (tempDir != null) {
                    Files.deleteIfExists(tempDir);
                }
            } catch (Exception ignored) {
                // ignore cleanup errors
            }
        }
    }

    static String compactEventId(String raw) {
        if (StringUtils.isBlank(raw)) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.length() <= 64) {
            return trimmed;
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(trimmed.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (int i = 0; i < 16; i++) {
                hex.append(String.format("%02x", digest[i] & 0xff));
            }
            return trimmed.substring(0, 31) + "-" + hex.toString();
        } catch (Exception ex) {
            return trimmed.substring(0, 64);
        }
    }

    private static Date parseTime(String raw) {
        if (StringUtils.isBlank(raw)) {
            return new Date();
        }
        try {
            return Date.from(OffsetDateTime.parse(raw).toInstant());
        } catch (Exception ex) {
            return new Date();
        }
    }

    private static EventLevelEnum mapLevel(String severity) {
        if ("P1".equals(severity) || "URGENT".equals(severity) || "CRITICAL".equals(severity)) {
            return EventLevelEnum.urgent;
        }
        if ("P2".equals(severity) || "HIGH".equals(severity)) {
            return EventLevelEnum.high;
        }
        if ("P3".equals(severity) || "MEDIUM".equals(severity)) {
            return EventLevelEnum.medium;
        }
        return EventLevelEnum.low;
    }
}
