package com.oortcloud.vlstream.gateway.vendor.hik.isup;

import com.oortcloud.vlstream.gateway.model.StandardEventType;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 海康 ISAPI / EHome 事件类型 → 标准 eventType（《统一AI事件模型契约》§3）
 *
 * 海康 ISUP 绝大多数 AI 事件都在 EHOME_ISAPI_ALARM(13) 中，以 ISAPI 报文的 eventType 区分子类型。
 * 未识别的类型落 OTHER 并保留 vendorEventType / rawPayload，由业务侧人工判定或后续补充映射。
 */
public final class HikIsapiEventMapper {

    private static final Map<String, String> MAPPING = new HashMap<>();

    static {
        // 越界 / 区域
        put(StandardEventType.LINE_CROSSING, "linedetection", "linecrossing", "linecrossingdetection", "traversingplane");
        put(StandardEventType.REGION_INTRUSION, "fielddetection", "regionentrance", "regionexiting", "intrusion", "regionintrusion");
        put(StandardEventType.LOITERING, "loitering", "loiteringdetection");
        put(StandardEventType.STAY, "stay", "stayDetection", "personstay");
        put(StandardEventType.CROWD_GATHER, "group", "peoplegathering", "gathering", "crowdgathering");
        put(StandardEventType.CROWD_DENSITY, "persondensitydetection", "peopledensity", "crowddensity", "personqueuedetection");
        put(StandardEventType.ABNORMAL_RUN, "rapidmove", "running", "abnormalrun");
        put(StandardEventType.FALL_DOWN, "faildown", "falldown", "falldowndetection", "personfall");
        put(StandardEventType.FIGHT, "violentmotion", "fight", "fighting");
        // 物品
        put(StandardEventType.OBJECT_LEFT, "unattendedbaggage", "objectleft", "leftdetection");
        put(StandardEventType.OBJECT_REMOVED, "attendedbaggage", "objectremoval", "takenaway");
        // 车辆 / 道路
        put(StandardEventType.ILLEGAL_PARKING, "parking", "illegalparking", "parkingdetection", "vehicleparking", "illegalparkingofnon-motorvehicle");
        put(StandardEventType.ROAD_TOSS, "throwing", "throwingobject", "roadthrow", "droppingobject", "spill");
        put(StandardEventType.LPR, "anpr", "vehicledetection_anpr", "platerecognition");
        put(StandardEventType.VEHICLE_DETECT, "vehicledetection", "vehicle");
        // 火 / 烟
        put(StandardEventType.FIRE, "firedetection", "fire", "flame", "flamedetection");
        put(StandardEventType.SMOKE, "smokedetection", "smoke", "smokeandfiredetection", "smokingdetection", "openburning", "burning");
        // 环卫专属（海康环卫算法 / 第三方算法仓常见命名）
        put(StandardEventType.GARBAGE_EXPOSED, "exposedgarbage", "garbageexposed", "garbagedetection", "rubbishdetection", "litter", "exposegarbage", "packgarbage");
        put(StandardEventType.GARBAGE_OVERFLOW, "garbageoverflow", "binoverflow", "trashoverflow", "overflowdetection", "dustbinoverflow");
        put(StandardEventType.GARBAGE_MIXED, "garbagemixed", "garbageclassification", "garbagesorting", "mixeddumping");
        put(StandardEventType.ILLEGAL_DUMPING, "illegaldumping", "garbagedumping", "dumping", "illegalheap");
        put(StandardEventType.ILLEGAL_STALL, "stalloccupyingroad", "unregisteredstreetvendor", "stalloutsideshop", "stallunderumbrella");
        put(StandardEventType.HANG_CLOTHES, "hangclothingalongstreet");
        put(StandardEventType.ROAD_WATERLOGGING, "stagnantroad");
        put(StandardEventType.ILLEGAL_ADVERTISEMENT, "illegaloutdooradvertisement");
        // 人脸 / 人体 / 结构化
        put(StandardEventType.FACE_CAPTURE, "facesnap", "facecapture", "facedetection", "facecapturemsg", "facepiccomparison");
        put(StandardEventType.PERSON_DETECT, "humanrecognition", "persondetection", "pedestrian", "mixedtargetdetection");
        put(StandardEventType.HUMAN_TRAIT, "humanbody", "humanattribute", "personattribute");
        // 声音
        put(StandardEventType.AUDIO_ABNORMAL, "audioexception", "audiodetection", "soundintensity");
        // 设备故障
        put(StandardEventType.DEVICE_FAULT, "videoloss", "shelteralarm", "tamperdetection", "defocus", "scenechangedetection",
                "diskfull", "diskerror", "hdfull", "hderror", "illaccess", "ipconflict", "nicbroken");
    }

    private HikIsapiEventMapper() {
    }

    private static void put(String std, String... vendorTypes) {
        for (String v : vendorTypes) {
            MAPPING.put(v.toLowerCase(Locale.ROOT), std);
        }
    }

    private static final java.util.Set<String> MOTION_TYPES = java.util.Set.of("vmd", "motiondetection", "videomotion");

    /**
     * @param vendorEventType ISAPI eventType（大小写不敏感）
     * @param targetType      mixedTargetDetection 等报文里的目标类型（human / vehicle），可为空
     */
    public static String map(String vendorEventType, String targetType) {
        if (vendorEventType == null || vendorEventType.isBlank()) {
            return StandardEventType.OTHER;
        }
        String key = vendorEventType.trim().toLowerCase(Locale.ROOT);
        if ("mixedtargetdetection".equals(key) && targetType != null && targetType.toLowerCase(Locale.ROOT).contains("vehicle")) {
            return StandardEventType.VEHICLE_DETECT;
        }
        if (isMotionType(key)) {
            String target = motionTarget(targetType);
            if (target != null) {
                return target;
            }
        }
        String std = MAPPING.get(key);
        return std == null ? StandardEventType.OTHER : std;
    }

    public static boolean isMotionType(String vendorEventType) {
        return vendorEventType != null && MOTION_TYPES.contains(vendorEventType.trim().toLowerCase(Locale.ROOT));
    }

    public static String motionTarget(String targetType) {
        if (targetType == null || targetType.isBlank()) {
            return null;
        }
        String t = targetType.toLowerCase(Locale.ROOT);
        if (t.contains("vehicle") || t.contains("car")) {
            return StandardEventType.VEHICLE_DETECT;
        }
        if (t.contains("human") || t.contains("person") || t.contains("pedestrian")) {
            return StandardEventType.PERSON_DETECT;
        }
        return null;
    }

    /**
     * EHOME_ALARM(1) 基本报警 dwAlarmType → 标准类型（HCISUPAlarm.h EN_ALARM_TYPE）
     * 返回 null 表示忽略（移动侦测、定时状态上报等噪声）
     */
    public static String mapBasicAlarm(int alarmType) {
        switch (alarmType) {
            // 8-移动侦测、703~705 定时状态、110/111 人流统计、14 布撤防、15 码流隐私
            case 8:
            case 14:
            case 15:
            case 110:
            case 111:
            case 703:
            case 704:
            case 705:
                return null;
            // 0-硬盘满 1-硬盘错 5-视频丢失 7-视频遮盖 9-制式不匹配 16-上传图片失败 17-本地录像异常 18-升级失败 98-虚焦 100-场景变更 702-磁盘状态 706-录像异常
            case 0:
            case 1:
            case 5:
            case 7:
            case 9:
            case 16:
            case 17:
            case 18:
            case 98:
            case 100:
            case 702:
            case 706:
                return StandardEventType.DEVICE_FAULT;
            case 99:
                return StandardEventType.AUDIO_ABNORMAL;
            case 101:
                return StandardEventType.LINE_CROSSING;
            case 102:
            case 103:
            case 104:
                return StandardEventType.REGION_INTRUSION;
            case 105:
                return StandardEventType.LOITERING;
            case 106:
            case 112:
                return StandardEventType.OBJECT_LEFT;
            case 113:
                return StandardEventType.OBJECT_REMOVED;
            case 107:
                return StandardEventType.ILLEGAL_PARKING;
            case 108:
                return StandardEventType.ABNORMAL_RUN;
            case 109:
                return StandardEventType.CROWD_GATHER;
            case 97:
                return StandardEventType.FACE_CAPTURE;
            default:
                return StandardEventType.OTHER;
        }
    }
}
