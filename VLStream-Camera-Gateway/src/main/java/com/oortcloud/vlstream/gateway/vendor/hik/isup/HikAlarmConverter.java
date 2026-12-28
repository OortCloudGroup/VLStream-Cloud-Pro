package com.oortcloud.vlstream.gateway.vendor.hik.isup;

import com.oortcloud.vlstream.gateway.model.AiEvent;
import com.oortcloud.vlstream.gateway.model.StandardEventType;
import com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk.HCISUPAlarm;
import com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk.HikStructure;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * 海康报警（已拷贝的原始数据）→ 统一 AI 事件草稿（设备编码 / 图片由适配器补齐）
 */
public final class HikAlarmConverter {

    public static final String VENDOR = "HIKVISION";
    public static final String PROTOCOL = "ISUP";
    private static final ZoneOffset DEFAULT_OFFSET = ZoneOffset.ofHours(8);
    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private HikAlarmConverter() {
    }

    /**
     * 转换结果（附带厂商报文里的设备标识，供适配器匹配设备）
     */
    public static class Draft {
        public AiEvent event;
        public String payloadDeviceId;
        public String payloadIp;
        public List<String> pictureUrls = new ArrayList<>();
        private String trafficSubtype;
        boolean hasCaptureContext;

        private void setEventContext(AiEvent event, Integer channel, String time, ZoneOffset offset) {
            String reportedTime = normalizeTime(time, offset);
            hasCaptureContext = channel != null && channel == 1 && reportedTime != null;
            event.setChannel(channel == null || channel <= 0 ? 1 : channel);
            event.setEventTime(reportedTime == null ? OffsetDateTime.now(DEFAULT_OFFSET).toString() : reportedTime);
        }

        /** Resolve only after mapping the SDK session to the registered device. */
        void applyTrafficRules(Set<String> devices) {
            if (trafficSubtype != null && ((event.getDeviceCode() != null && devices.contains(event.getDeviceCode()))
                    || (event.getDeviceSerial() != null && devices.contains(event.getDeviceSerial())))) {
                if ("illegalParking".equalsIgnoreCase(trafficSubtype)) {
                    event.setEventType(StandardEventType.ILLEGAL_PARKING);
                }
            }
        }
    }

    /**
     * @param ignoreVendorTypes 忽略的厂商事件类型（小写）
     * @return 草稿；忽略的事件返回 null
     */
    public static Draft convert(HikRawAlarm raw, Set<String> ignoreVendorTypes) {
        switch (raw.alarmType) {
            case HCISUPAlarm.EHOME_ISAPI_ALARM:
                return fromIsapi(raw, ignoreVendorTypes);
            case HCISUPAlarm.EHOME_ALARM_FACESNAP_REPORT:
                return fromFaceSnap(raw);
            case HCISUPAlarm.EHOME_ALARM:
                return fromBasic(raw);
            default:
                return null;
        }
    }

    static Draft fromIsapi(HikRawAlarm raw, Set<String> ignoreVendorTypes) {
        String data = raw.isapiData != null ? new String(raw.isapiData, StandardCharsets.UTF_8)
                : raw.xml != null ? new String(raw.xml, StandardCharsets.UTF_8) : null;
        HikIsapiPayloadParser.IsapiEvent isapi = HikIsapiPayloadParser.parse(data);
        if (isapi == null || isapi.getEventType() == null) {
            return null;
        }
        String vendorType = isapi.getEventType().trim();
        boolean aiMotion = HikIsapiEventMapper.isMotionType(vendorType) && HikIsapiEventMapper.motionTarget(isapi.getTargetType()) != null;
        if (!aiMotion && ignoreVendorTypes != null && ignoreVendorTypes.contains(vendorType.toLowerCase(Locale.ROOT))) {
            return null;
        }
        // 只处理事件开始（active），inactive 为事件结束
        if (isapi.getEventState() != null && "inactive".equalsIgnoreCase(isapi.getEventState().trim())) {
            return null;
        }
        Draft d = new Draft();
        AiEvent e = base();
        d.setEventContext(e, isapi.getChannelId(), isapi.getDateTime(), null);
        d.hasCaptureContext &= !isapi.isRetransmission();
        String subType = isapi.getSubEventType() == null ? null : isapi.getSubEventType().trim();
        String mapType = subType == null || subType.isEmpty() ? vendorType : subType;
        e.setVendorEventType(mapType.equals(vendorType) ? vendorType : vendorType + "/" + mapType);
        e.setEventType(HikIsapiEventMapper.map(mapType, isapi.getTargetType()));
        if (isapi.getIllegalTrafficEvent() != null) {
            d.trafficSubtype = isapi.getIllegalTrafficEvent();
            e.setVendorEventType(vendorType + "/" + d.trafficSubtype);
        } else if (vendorType.regionMatches(true, 0, "TFS_", 0, 4) || vendorType.regionMatches(true, 0, "AID_", 0, 4)) {
            d.trafficSubtype = vendorType.substring(4);
        }
        e.setSourceType(StandardEventType.DEVICE_FAULT.equals(e.getEventType()) ? "NORMAL_ALARM" : "AI_EVENT");
        e.setDescription(isapi.getDescription());
        e.setRawPayload(data);
        e.getTargets().addAll(isapi.getTargets());
        if (e.getTargets().isEmpty() && isapi.getConfidence() != null) {
            double c = isapi.getConfidence() > 1 ? isapi.getConfidence() / 100d : isapi.getConfidence();
            AiEvent.Target t = new AiEvent.Target();
            t.setTargetType(isapi.getTargetType() == null ? "OBJECT" : isapi.getTargetType().toUpperCase(Locale.ROOT));
            t.setScore(c);
            e.getTargets().add(t);
        }
        e.getAttributes().put("channelName", isapi.getChannelName());
        e.getAttributes().put("ipAddress", isapi.getIpAddress());
        e.getAttributes().put("macAddress", isapi.getMacAddress());
        e.getAttributes().put("activePostCount", isapi.getActivePostCount());
        e.getAttributes().values().removeIf(Objects::isNull);
        d.event = e;
        d.payloadDeviceId = isapi.getDeviceId();
        d.payloadIp = isapi.getIpAddress();
        d.pictureUrls.addAll(isapi.getPictureUrls());
        return d;
    }

    static Draft fromFaceSnap(HikRawAlarm raw) {
        HCISUPAlarm.NET_EHOME_FACESNAP_REPORT f = raw.faceSnap;
        if (f == null) {
            return null;
        }
        Draft d = new Draft();
        AiEvent e = base();
        d.setEventContext(e, f.dwVideoChannel, HikStructure.str(f.byAlarmTime), offset(f.byTimeDiffH, f.byTimeDiffM));
        e.setVendorEventType("EHOME_ALARM_FACESNAP_REPORT");
        e.setEventType(StandardEventType.FACE_CAPTURE);
        e.setSourceType("AI_EVENT");
        AiEvent.Target t = new AiEvent.Target();
        t.setTargetType("FACE");
        t.setTargetId(String.valueOf(f.dwTargetID));
        t.setScore(f.dwFaceScore / 100d);
        t.setBbox(box(f.struTarketZone));
        t.setFaceBox(box(f.struFacePicZone));
        Map<String, Object> attrs = new LinkedHashMap<>();
        attrs.put("age", f.struHumanFeature.byAgeGroup & 0xff);
        attrs.put("sex", f.struHumanFeature.bySex & 0xff);
        attrs.put("glass", f.struHumanFeature.byEyeGlass & 0xff);
        attrs.put("mask", f.struHumanFeature.byMask & 0xff);
        attrs.put("stayDuration", f.dwStayDuration);
        t.setAttributes(attrs);
        e.getTargets().add(t);
        d.event = e;
        d.payloadDeviceId = HikStructure.str(f.byDeviceID);
        addUrl(d, HikStructure.str(f.byFacePicUrl));
        addUrl(d, HikStructure.str(f.byBackgroudPicUrl));
        return d;
    }

    static Draft fromBasic(HikRawAlarm raw) {
        HCISUPAlarm.NET_EHOME_ALARM_INFO a = raw.basicAlarm;
        if (a == null || a.dwAlarmAction != 0) {
            // 只处理报警开始
            return null;
        }
        String std = HikIsapiEventMapper.mapBasicAlarm(a.dwAlarmType);
        if (std == null) {
            return null;
        }
        Draft d = new Draft();
        AiEvent e = base();
        d.setEventContext(e, a.dwVideoChannel, HikStructure.str(a.szAlarmTime), offset(a.byTimeDiffH, a.byTimeDiffM));
        e.setVendorEventType("EHOME_ALARM_" + a.dwAlarmType);
        e.setEventType(std);
        e.setSourceType("NORMAL_ALARM");
        String remark = HikStructure.str(a.byRemark);
        if (!remark.isEmpty()) {
            e.setDescription(remark);
        }
        d.event = e;
        d.payloadDeviceId = HikStructure.str(a.szDeviceID);
        return d;
    }

    // ======================== util ========================

    private static AiEvent base() {
        AiEvent e = new AiEvent();
        e.setVendor(VENDOR);
        e.setAccessProtocol(PROTOCOL);
        e.setCreateTime(OffsetDateTime.now(DEFAULT_OFFSET).toString());
        return e;
    }

    private static void addUrl(Draft d, String url) {
        if (url != null && !url.isBlank() && !d.pictureUrls.contains(url)) {
            d.pictureUrls.add(url);
        }
    }

    private static Map<String, Object> box(HCISUPAlarm.NET_EHOME_ZONE z) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("x", z.dwX);
        m.put("y", z.dwY);
        m.put("w", z.dwWidth);
        m.put("h", z.dwHeight);
        return m;
    }

    /**
     * byTimeDiffH / byTimeDiffM：与 UTC 的时差，0xff 表示无效
     */
    static ZoneOffset offset(byte diffH, byte diffM) {
        if ((diffH & 0xff) == 0xff) {
            return null;
        }
        int h = diffH;
        int m = (diffM & 0xff) == 0xff ? 0 : diffM;
        try {
            return ZoneOffset.ofHoursMinutes(h, h < 0 ? -Math.abs(m) : Math.abs(m));
        } catch (Exception ex) {
            return null;
        }
    }

    /**
     * 统一为带时区的 ISO8601；设备未带时区时按 offset（无则东八区）
     */
    static String normalizeTime(String time, ZoneOffset offset) {
        ZoneOffset off = offset == null ? DEFAULT_OFFSET : offset;
        if (time == null || time.isBlank()) {
            return null;
        }
        String t = time.trim();
        try {
            return OffsetDateTime.parse(t).toString();
        } catch (DateTimeParseException ignored) {
            // next
        }
        try {
            return LocalDateTime.parse(t.replace(' ', 'T')).atOffset(off).toString();
        } catch (DateTimeParseException ignored) {
            // next
        }
        try {
            return LocalDateTime.parse(t, LOCAL).atOffset(off).toString();
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    /**
     * 确定性事件ID：同一报警重复推送（activePostCount 递增）得到相同 ID，由业务侧幂等
     */
    public static String eventId(AiEvent e) {
        String key = String.join("|", VENDOR, String.valueOf(e.getDeviceCode()), String.valueOf(e.getChannel()),
                String.valueOf(e.getVendorEventType()), String.valueOf(e.getEventTime()));
        return "HIK-" + UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }
}
