package com.oortcloud.vlstream.gateway.vendor.dahua;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.core.DeviceSession;
import com.oortcloud.vlstream.gateway.model.AiEvent;
import com.oortcloud.vlstream.gateway.model.StandardEventType;
import com.fasterxml.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 大华全量 AI 事件转换器：统一处理 NetSDK {@code dwAlarmType} 与 HTTP 主动上传 JSON {@code Code}，
 * 完整映射至 {@link StandardEventType}（未枚举 AI 事件兜底 {@code OTHER} 不丢弃），并将 [0, 8192] 识别框归一化至 [0, 1]。
 */
public final class DahuaEventConverter {

    /** 字段 VENDOR（类型：String） */
    public static final String VENDOR = "DAHUA";
    /** 字段 PROTOCOL_NETSDK（类型：String） */
    public static final String PROTOCOL_NETSDK = "NETSDK";
    /** 字段 PROTOCOL_HTTP_PUSH（类型：String） */
    public static final String PROTOCOL_HTTP_PUSH = "HTTP_PUSH";
    /** 字段 DAHUA_COORD_MAX（类型：double） */
    private static final double DAHUA_COORD_MAX = 8192.0;
    private static final ZoneOffset DEFAULT_OFFSET = ZoneOffset.ofHours(8);
    private static final DateTimeFormatter LOCAL_SPACE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter ISO_SEC = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    private static final Map<Integer, String> HEX_TO_VENDOR_NAME = new HashMap<>();
    private static final Map<Integer, String> HEX_TO_STANDARD = new HashMap<>();
    private static final Map<String, String> CODE_TO_STANDARD = new HashMap<>();

    static {
        // 垃圾分类 / 市容城管
        registerHex(DahuaNetSdkLib.EVENT_IVS_DUSTBIN_OVER_FLOW, "EVENT_IVS_DUSTBIN_OVER_FLOW", StandardEventType.GARBAGE_OVERFLOW);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_GARBAGE_EXPOSURE, "EVENT_IVS_GARBAGE_EXPOSURE", StandardEventType.GARBAGE_EXPOSED);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_DOOR_FRONT_DIRTY, "EVENT_IVS_DOOR_FRONT_DIRTY", StandardEventType.GARBAGE_EXPOSED);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_TRASH_WITHOUT_COVER_DETECTION, "EVENT_IVS_TRASH_WITHOUT_COVER_DETECTION", StandardEventType.GARBAGE_EXPOSED);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_WASTE_MIXED_INVEST, "EVENT_IVS_WASTE_MIXED_INVEST", StandardEventType.GARBAGE_MIXED);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_UNBROKEN_TRASHBAG, "EVENT_IVS_UNBROKEN_TRASHBAG", StandardEventType.GARBAGE_MIXED);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_GARBAGE_PLASTICBAG, "EVENT_IVS_GARBAGE_PLASTICBAG", StandardEventType.GARBAGE_SCATTERED);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_PERSON_CARRY_TRASHBAG, "EVENT_IVS_PERSON_CARRY_TRASHBAG", StandardEventType.GARBAGE_OFF_HOURS);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_DUSTBIN_DETECTION, "EVENT_IVS_DUSTBIN_DETECTION", StandardEventType.OTHER);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_WASTEDUMPED, "EVENT_IVS_WASTEDUMPED", StandardEventType.ILLEGAL_DUMPING);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_HUDDLE_MATERIAL, "EVENT_IVS_HUDDLE_MATERIAL", StandardEventType.ILLEGAL_DUMPING);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_SHOPPRESENCE, "EVENT_IVS_SHOPPRESENCE", StandardEventType.ILLEGAL_STALL);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_FLOWBUSINESS, "EVENT_IVS_FLOWBUSINESS", StandardEventType.ILLEGAL_STALL);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_ROADOCCUPATION_BY_FOREIGNOBJECT, "EVENT_IVS_ROADOCCUPATION_BY_FOREIGNOBJECT", StandardEventType.ILLEGAL_STALL);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_CITY_MOTORPARKING, "EVENT_IVS_CITY_MOTORPARKING", StandardEventType.ILLEGAL_PARKING);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_CITY_NONMOTORPARKING, "EVENT_IVS_CITY_NONMOTORPARKING", StandardEventType.ILLEGAL_PARKING);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_PARKINGDETECTION, "EVENT_IVS_PARKINGDETECTION", StandardEventType.ILLEGAL_PARKING);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_TRAFFIC_PARKING, "EVENT_IVS_TRAFFIC_PARKING", StandardEventType.ILLEGAL_PARKING);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_STREET_SUNCURE, "EVENT_IVS_STREET_SUNCURE", StandardEventType.HANG_CLOTHES);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_OUTDOOR_ADVERTISEMENT, "EVENT_IVS_OUTDOOR_ADVERTISEMENT", StandardEventType.ILLEGAL_ADVERTISEMENT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_BANNER_DETECTION, "EVENT_IVS_BANNER_DETECTION", StandardEventType.ILLEGAL_ADVERTISEMENT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_DREGS_UNCOVERED, "EVENT_IVS_DREGS_UNCOVERED", StandardEventType.ROAD_TOSS);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_TRAFFIC_THROW, "EVENT_IVS_TRAFFIC_THROW", StandardEventType.ROAD_TOSS);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_SPILLEDMATERIAL_DETECTION, "EVENT_IVS_SPILLEDMATERIAL_DETECTION", StandardEventType.ROAD_TOSS);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_BREAK_RULE_BUILDING_DETECTION, "EVENT_IVS_BREAK_RULE_BUILDING_DETECTION", StandardEventType.ILLEGAL_BUILDING);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_ROAD_DAMAGE, "EVENT_IVS_ROAD_DAMAGE", StandardEventType.ROAD_DAMAGE);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_ROAD_SURFACE_COLLAPSE, "EVENT_IVS_ROAD_SURFACE_COLLAPSE", StandardEventType.ROAD_DAMAGE);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_WATER_LEVEL_DETECTION, "EVENT_IVS_WATER_LEVEL_DETECTION", StandardEventType.ROAD_WATERLOGGING);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_WATER_STAGE_MONITOR, "EVENT_IVS_WATER_STAGE_MONITOR", StandardEventType.ROAD_WATERLOGGING);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_WATER_LOGGED_DETECTION, "EVENT_IVS_WATER_LOGGED_DETECTION", StandardEventType.ROAD_WATERLOGGING);

        // 通用行为与安全
        registerHex(DahuaNetSdkLib.EVENT_IVS_CROSSLINEDETECTION, "EVENT_IVS_CROSSLINEDETECTION", StandardEventType.LINE_CROSSING);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_CROSSLINEDETECTION_EX, "EVENT_IVS_CROSSLINEDETECTION_EX", StandardEventType.LINE_CROSSING);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_CROSSREGIONDETECTION, "EVENT_IVS_CROSSREGIONDETECTION", StandardEventType.REGION_INTRUSION);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_WANDERDETECTION, "EVENT_IVS_WANDERDETECTION", StandardEventType.LOITERING);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_STAYDETECTION, "EVENT_IVS_STAYDETECTION", StandardEventType.STAY);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_RIOTERDETECTION, "EVENT_IVS_RIOTERDETECTION", StandardEventType.CROWD_GATHER);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_CROWDDETECTION, "EVENT_IVS_CROWDDETECTION", StandardEventType.CROWD_GATHER);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_DENSITYDETECTION, "EVENT_IVS_DENSITYDETECTION", StandardEventType.CROWD_DENSITY);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_CROWD_LEVEL_DETECTION, "EVENT_IVS_CROWD_LEVEL_DETECTION", StandardEventType.CROWD_DENSITY);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_LEFTDETECTION, "EVENT_IVS_LEFTDETECTION", StandardEventType.OBJECT_LEFT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_OBJECT_PLACEMENT_DETECTION, "EVENT_IVS_OBJECT_PLACEMENT_DETECTION", StandardEventType.OBJECT_LEFT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_TAKENAWAYDETECTION, "EVENT_IVS_TAKENAWAYDETECTION", StandardEventType.OBJECT_REMOVED);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_OBJECT_REMOVAL_DETECTION, "EVENT_IVS_OBJECT_REMOVAL_DETECTION", StandardEventType.OBJECT_REMOVED);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_FIGHTDETECTION, "EVENT_IVS_FIGHTDETECTION", StandardEventType.FIGHT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_TUMBLE_DETECTION, "EVENT_IVS_TUMBLE_DETECTION", StandardEventType.FALL_DOWN);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_ABNORMALRUNDETECTION, "EVENT_IVS_ABNORMALRUNDETECTION", StandardEventType.ABNORMAL_RUN);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_FIREDETECTION, "EVENT_IVS_FIREDETECTION", StandardEventType.FIRE);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_FIREWARNING, "EVENT_IVS_FIREWARNING", StandardEventType.FIRE);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_SMOKEDETECTION, "EVENT_IVS_SMOKEDETECTION", StandardEventType.SMOKE);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_AUDIO_ABNORMALDETECTION, "EVENT_IVS_AUDIO_ABNORMALDETECTION", StandardEventType.AUDIO_ABNORMAL);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_ALARM_VIDEOBLIND, "EVENT_ALARM_VIDEOBLIND", StandardEventType.DEVICE_FAULT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_VIDEOABNORMALDETECTION, "EVENT_IVS_VIDEOABNORMALDETECTION", StandardEventType.DEVICE_FAULT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_VIDEOUNFOCUS_ALARM, "EVENT_IVS_VIDEOUNFOCUS_ALARM", StandardEventType.DEVICE_FAULT);

        // 人 / 车 / 动检
        registerHex(DahuaNetSdkLib.EVENT_IVS_FACEDETECT, "EVENT_IVS_FACEDETECT", StandardEventType.FACE_CAPTURE);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_FACERECOGNITION, "EVENT_IVS_FACERECOGNITION", StandardEventType.FACE_CAPTURE);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_HUMANTRAIT, "EVENT_IVS_HUMANTRAIT", StandardEventType.PERSON_DETECT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_OBJECTSTRUCTLIZE_PERSON, "EVENT_IVS_OBJECTSTRUCTLIZE_PERSON", StandardEventType.PERSON_DETECT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_ALARM_SMARTMOTION_HUMAN, "EVENT_ALARM_SMARTMOTION_HUMAN", StandardEventType.PERSON_DETECT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_VEHICLEANALYSE, "EVENT_IVS_VEHICLEANALYSE", StandardEventType.VEHICLE_DETECT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_VEHICLEDETECT, "EVENT_IVS_VEHICLEDETECT", StandardEventType.VEHICLE_DETECT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_OBJECTSTRUCTLIZE_NONMOTOR, "EVENT_IVS_OBJECTSTRUCTLIZE_NONMOTOR", StandardEventType.VEHICLE_DETECT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_ALARM_SMARTMOTION_VEHICLE, "EVENT_ALARM_SMARTMOTION_VEHICLE", StandardEventType.VEHICLE_DETECT);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_TRAFFICJUNCTION, "EVENT_IVS_TRAFFICJUNCTION", StandardEventType.LPR);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_TRAFFICGATE, "EVENT_IVS_TRAFFICGATE", StandardEventType.LPR);
        // 注册大华十六进制事件码至平台标准 AI 事件映射
        registerHex(DahuaNetSdkLib.EVENT_IVS_TRAFFIC_TOLLGATE, "EVENT_IVS_TRAFFIC_TOLLGATE", StandardEventType.LPR);

        // 开放智能 & 普通移动侦测
        HEX_TO_VENDOR_NAME.put(DahuaNetSdkLib.EVENT_IVS_OPEN_INTELLI, "EVENT_IVS_OPEN_INTELLI");
        HEX_TO_VENDOR_NAME.put(DahuaNetSdkLib.NET_EVENT_MOTIONDETECT, "videomotion");

        // HTTP Code / 字符串别名映射（忽略大小写）
        registerCode("DustbinOverFlow", StandardEventType.GARBAGE_OVERFLOW);
        // 注册大华 HTTP 文本事件码映射
        registerCode("DUSTBIN_OVER_FLOW", StandardEventType.GARBAGE_OVERFLOW);
        // 注册大华 HTTP 文本事件码映射
        registerCode("GarbageExposure", StandardEventType.GARBAGE_EXPOSED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("GARBAGE_EXPOSURE", StandardEventType.GARBAGE_EXPOSED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("DoorFrontDirty", StandardEventType.GARBAGE_EXPOSED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("DOOR_FRONT_DIRTY", StandardEventType.GARBAGE_EXPOSED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TrashWithoutCoverDetection", StandardEventType.GARBAGE_EXPOSED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TRASH_WITHOUT_COVER_DETECTION", StandardEventType.GARBAGE_EXPOSED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("WasteMixedInvest", StandardEventType.GARBAGE_MIXED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("WASTE_MIXED_INVEST", StandardEventType.GARBAGE_MIXED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("UnbrokenTrashbag", StandardEventType.GARBAGE_MIXED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("UNBROKEN_TRASHBAG", StandardEventType.GARBAGE_MIXED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("GarbagePlasticbag", StandardEventType.GARBAGE_SCATTERED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("GARBAGE_PLASTICBAG", StandardEventType.GARBAGE_SCATTERED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("PersonCarryTrashbag", StandardEventType.GARBAGE_OFF_HOURS);
        // 注册大华 HTTP 文本事件码映射
        registerCode("PERSON_CARRY_TRASHBAG", StandardEventType.GARBAGE_OFF_HOURS);
        // 注册大华 HTTP 文本事件码映射
        registerCode("WasteDumped", StandardEventType.ILLEGAL_DUMPING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("WASTEDUMPED", StandardEventType.ILLEGAL_DUMPING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("IllegalDumping", StandardEventType.ILLEGAL_DUMPING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("HuddleMaterial", StandardEventType.ILLEGAL_DUMPING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("HUDDLE_MATERIAL", StandardEventType.ILLEGAL_DUMPING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("ShopPresence", StandardEventType.ILLEGAL_STALL);
        // 注册大华 HTTP 文本事件码映射
        registerCode("SHOPPRESENCE", StandardEventType.ILLEGAL_STALL);
        // 注册大华 HTTP 文本事件码映射
        registerCode("FlowBusiness", StandardEventType.ILLEGAL_STALL);
        // 注册大华 HTTP 文本事件码映射
        registerCode("FLOWBUSINESS", StandardEventType.ILLEGAL_STALL);
        // 注册大华 HTTP 文本事件码映射
        registerCode("RoadOccupationByForeignObject", StandardEventType.ILLEGAL_STALL);
        // 注册大华 HTTP 文本事件码映射
        registerCode("ROADOCCUPATION_BY_FOREIGNOBJECT", StandardEventType.ILLEGAL_STALL);
        // 注册大华 HTTP 文本事件码映射
        registerCode("CityMotorParking", StandardEventType.ILLEGAL_PARKING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("CITY_MOTORPARKING", StandardEventType.ILLEGAL_PARKING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("CityNonMotorParking", StandardEventType.ILLEGAL_PARKING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("CITY_NONMOTORPARKING", StandardEventType.ILLEGAL_PARKING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("ParkingDetection", StandardEventType.ILLEGAL_PARKING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("PARKINGDETECTION", StandardEventType.ILLEGAL_PARKING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TrafficParking", StandardEventType.ILLEGAL_PARKING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TRAFFIC_PARKING", StandardEventType.ILLEGAL_PARKING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("StreetSuncure", StandardEventType.HANG_CLOTHES);
        // 注册大华 HTTP 文本事件码映射
        registerCode("STREET_SUNCURE", StandardEventType.HANG_CLOTHES);
        // 注册大华 HTTP 文本事件码映射
        registerCode("OutdoorAdvertisement", StandardEventType.ILLEGAL_ADVERTISEMENT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("OUTDOOR_ADVERTISEMENT", StandardEventType.ILLEGAL_ADVERTISEMENT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("BannerDetection", StandardEventType.ILLEGAL_ADVERTISEMENT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("BANNER_DETECTION", StandardEventType.ILLEGAL_ADVERTISEMENT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("DregsUncovered", StandardEventType.ROAD_TOSS);
        // 注册大华 HTTP 文本事件码映射
        registerCode("DREGS_UNCOVERED", StandardEventType.ROAD_TOSS);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TrafficThrow", StandardEventType.ROAD_TOSS);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TRAFFIC_THROW", StandardEventType.ROAD_TOSS);
        // 注册大华 HTTP 文本事件码映射
        registerCode("SpilledMaterialDetection", StandardEventType.ROAD_TOSS);
        // 注册大华 HTTP 文本事件码映射
        registerCode("SPILLEDMATERIAL_DETECTION", StandardEventType.ROAD_TOSS);
        // 注册大华 HTTP 文本事件码映射
        registerCode("BreakRuleBuildingDetection", StandardEventType.ILLEGAL_BUILDING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("BREAK_RULE_BUILDING_DETECTION", StandardEventType.ILLEGAL_BUILDING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("RoadDamage", StandardEventType.ROAD_DAMAGE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("ROAD_DAMAGE", StandardEventType.ROAD_DAMAGE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("RoadSurfaceCollapse", StandardEventType.ROAD_DAMAGE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("ROAD_SURFACE_COLLAPSE", StandardEventType.ROAD_DAMAGE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("WaterLevelDetection", StandardEventType.ROAD_WATERLOGGING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("WATER_LEVEL_DETECTION", StandardEventType.ROAD_WATERLOGGING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("WaterStageMonitor", StandardEventType.ROAD_WATERLOGGING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("WATER_STAGE_MONITOR", StandardEventType.ROAD_WATERLOGGING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("WaterLoggedDetection", StandardEventType.ROAD_WATERLOGGING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("WATER_LOGGED_DETECTION", StandardEventType.ROAD_WATERLOGGING);

        // 注册大华 HTTP 文本事件码映射
        registerCode("CrossLineDetection", StandardEventType.LINE_CROSSING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("CROSSLINEDETECTION", StandardEventType.LINE_CROSSING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("CROSSLINEDETECTION_EX", StandardEventType.LINE_CROSSING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("CrossRegionDetection", StandardEventType.REGION_INTRUSION);
        // 注册大华 HTTP 文本事件码映射
        registerCode("CROSSREGIONDETECTION", StandardEventType.REGION_INTRUSION);
        // 注册大华 HTTP 文本事件码映射
        registerCode("WanderDetection", StandardEventType.LOITERING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("WANDERDETECTION", StandardEventType.LOITERING);
        // 注册大华 HTTP 文本事件码映射
        registerCode("StayDetection", StandardEventType.STAY);
        // 注册大华 HTTP 文本事件码映射
        registerCode("STAYDETECTION", StandardEventType.STAY);
        // 注册大华 HTTP 文本事件码映射
        registerCode("RioterDetection", StandardEventType.CROWD_GATHER);
        // 注册大华 HTTP 文本事件码映射
        registerCode("RIOTERDETECTION", StandardEventType.CROWD_GATHER);
        // 注册大华 HTTP 文本事件码映射
        registerCode("CrowdDetection", StandardEventType.CROWD_GATHER);
        // 注册大华 HTTP 文本事件码映射
        registerCode("CROWDDETECTION", StandardEventType.CROWD_GATHER);
        // 注册大华 HTTP 文本事件码映射
        registerCode("DensityDetection", StandardEventType.CROWD_DENSITY);
        // 注册大华 HTTP 文本事件码映射
        registerCode("DENSITYDETECTION", StandardEventType.CROWD_DENSITY);
        // 注册大华 HTTP 文本事件码映射
        registerCode("CrowdLevelDetection", StandardEventType.CROWD_DENSITY);
        // 注册大华 HTTP 文本事件码映射
        registerCode("CROWD_LEVEL_DETECTION", StandardEventType.CROWD_DENSITY);
        // 注册大华 HTTP 文本事件码映射
        registerCode("LeftDetection", StandardEventType.OBJECT_LEFT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("LEFTDETECTION", StandardEventType.OBJECT_LEFT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("ObjectPlacementDetection", StandardEventType.OBJECT_LEFT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("OBJECT_PLACEMENT_DETECTION", StandardEventType.OBJECT_LEFT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TakenAwayDetection", StandardEventType.OBJECT_REMOVED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TAKENAWAYDETECTION", StandardEventType.OBJECT_REMOVED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("ObjectRemovalDetection", StandardEventType.OBJECT_REMOVED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("OBJECT_REMOVAL_DETECTION", StandardEventType.OBJECT_REMOVED);
        // 注册大华 HTTP 文本事件码映射
        registerCode("FightDetection", StandardEventType.FIGHT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("FIGHTDETECTION", StandardEventType.FIGHT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TumbleDetection", StandardEventType.FALL_DOWN);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TUMBLE_DETECTION", StandardEventType.FALL_DOWN);
        // 注册大华 HTTP 文本事件码映射
        registerCode("AbnormalRunDetection", StandardEventType.ABNORMAL_RUN);
        // 注册大华 HTTP 文本事件码映射
        registerCode("ABNORMALRUNDETECTION", StandardEventType.ABNORMAL_RUN);
        // 注册大华 HTTP 文本事件码映射
        registerCode("RunDetection", StandardEventType.ABNORMAL_RUN);
        // 注册大华 HTTP 文本事件码映射
        registerCode("RUNDETECTION", StandardEventType.ABNORMAL_RUN);
        // 注册大华 HTTP 文本事件码映射
        registerCode("FireDetection", StandardEventType.FIRE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("FIREDETECTION", StandardEventType.FIRE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("FireWarning", StandardEventType.FIRE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("FIREWARNING", StandardEventType.FIRE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("SmokeDetection", StandardEventType.SMOKE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("SMOKEDETECTION", StandardEventType.SMOKE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("AudioAbnormalDetection", StandardEventType.AUDIO_ABNORMAL);
        // 注册大华 HTTP 文本事件码映射
        registerCode("AUDIO_ABNORMALDETECTION", StandardEventType.AUDIO_ABNORMAL);
        // 注册大华 HTTP 文本事件码映射
        registerCode("AudioAbnormal", StandardEventType.AUDIO_ABNORMAL);
        // 注册大华 HTTP 文本事件码映射
        registerCode("AUDIOABNORMAL", StandardEventType.AUDIO_ABNORMAL);
        // 注册大华 HTTP 文本事件码映射
        registerCode("VideoBlind", StandardEventType.DEVICE_FAULT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("VIDEOBLIND", StandardEventType.DEVICE_FAULT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("VideoAbnormalDetection", StandardEventType.DEVICE_FAULT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("VIDEOABNORMALDETECTION", StandardEventType.DEVICE_FAULT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("VideoUnfocusAlarm", StandardEventType.DEVICE_FAULT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("VIDEOUNFOCUS_ALARM", StandardEventType.DEVICE_FAULT);

        // 注册大华 HTTP 文本事件码映射
        registerCode("FaceDetect", StandardEventType.FACE_CAPTURE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("FACEDETECT", StandardEventType.FACE_CAPTURE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("FaceDetection", StandardEventType.FACE_CAPTURE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("FaceRecognition", StandardEventType.FACE_CAPTURE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("FACERECOGNITION", StandardEventType.FACE_CAPTURE);
        // 注册大华 HTTP 文本事件码映射
        registerCode("HumanTrait", StandardEventType.PERSON_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("HUMANTRAIT", StandardEventType.PERSON_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("ObjectStructlizePerson", StandardEventType.PERSON_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("OBJECTSTRUCTLIZE_PERSON", StandardEventType.PERSON_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("SmartMotionHuman", StandardEventType.PERSON_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("SMARTMOTION_HUMAN", StandardEventType.PERSON_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("VehicleAnalyse", StandardEventType.VEHICLE_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("VEHICLEANALYSE", StandardEventType.VEHICLE_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("VehicleDetect", StandardEventType.VEHICLE_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("VEHICLEDETECT", StandardEventType.VEHICLE_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("VehicleDetection", StandardEventType.VEHICLE_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("ObjectStructlizeNonMotor", StandardEventType.VEHICLE_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("OBJECTSTRUCTLIZE_NONMOTOR", StandardEventType.VEHICLE_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("SmartMotionVehicle", StandardEventType.VEHICLE_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("SMARTMOTION_VEHICLE", StandardEventType.VEHICLE_DETECT);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TrafficJunction", StandardEventType.LPR);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TRAFFICJUNCTION", StandardEventType.LPR);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TrafficGate", StandardEventType.LPR);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TRAFFICGATE", StandardEventType.LPR);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TrafficTollgate", StandardEventType.LPR);
        // 注册大华 HTTP 文本事件码映射
        registerCode("TRAFFIC_TOLLGATE", StandardEventType.LPR);
    }

    /**
     * 注册大华 NetSDK 十六进制事件码与厂商名、标准事件类型的映射。
     * @param hex 参数（int）
     * @param vendorName 参数（String）
     * @param standardType 参数（String）
     * @return 处理结果（static void）
     */
    private static void registerHex(int hex, String vendorName, String standardType) {
        HEX_TO_VENDOR_NAME.put(hex, vendorName);
        HEX_TO_STANDARD.put(hex, standardType);
        // 注册大华 HTTP 文本事件码映射
        registerCode(vendorName, standardType);
    }

    /**
     * 注册大华 HTTP 文本事件码到平台标准事件类型的映射。
     * @param code 参数（String）
     * @param standardType 参数（String）
     * @return 处理结果（static void）
     */
    private static void registerCode(String code, String standardType) {
        CODE_TO_STANDARD.put(normalizeKey(code), standardType);
    }

    /**
     * 构造 DahuaEventConverter 实例并注入依赖或初始化状态。
     */
    private DahuaEventConverter() {
    }

    /**
     * 转换 NetSDK 回调报警；若属于 Stop / 预报警 / 忽略名单则返回 null
     */
    public static AiEvent fromNetSdk(DahuaRawAlarm raw, DeviceSession session, CameraGatewayProperties.Dahua cfg) {
        // 空值/缺失保护校验：当 raw == null || raw.getAction() == 2 || raw.isPre... 时提前返回或走兜底分支
        if (raw == null || raw.getAction() == 2 || raw.isPreAlarm()) {
            return null;
        }
        String deviceId = session != null ? session.getDeviceId() : null;
        String deviceCode = session != null && session.getDeviceCode() != null
                ? session.getDeviceCode()
                : resolveDeviceCode(deviceId, cfg);
        String serial = session != null ? session.getSerial() : deviceId;
        // 空值/缺失保护校验：当 deviceCode == null || deviceCode.isBlank() 时提前返回或走兜底分支
        if (deviceCode == null || deviceCode.isBlank()) {
            return null;
        }

        String hexStr = "0x" + String.format("%08X", raw.getDwAlarmType());
        String vendorName = resolveVendorName(raw, hexStr);
        // 条件分支判断：满足 isIgnored(vendorName, raw.getDwAlarmType(), cfg) 时执行对应业务处理
        if (isIgnored(vendorName, raw.getDwAlarmType(), cfg)) {
            return null;
        }

        String standardType = resolveStandardTypeFromNetSdk(raw, hexStr, vendorName, cfg);
        AiEvent e = new AiEvent();
        e.setVendor(VENDOR);
        e.setAccessProtocol(PROTOCOL_NETSDK);
        e.setDeviceCode(deviceCode);
        e.setDeviceSerial(serial);
        e.setChannel(Math.max(1, raw.getChannel() + 1));
        e.setEventType(standardType);
        e.setVendorEventType(vendorName);
        e.setEventName(firstNonBlank(raw.getOpenName(), raw.getSzName(), vendorName));
        e.setEventTime(normalizeTime(raw.getEventTime()));
        e.setCreateTime(OffsetDateTime.now(DEFAULT_OFFSET).toString());
        e.setSourceType(StandardEventType.DEVICE_FAULT.equals(standardType) ? "NORMAL_ALARM" : raw.getSourceType());
        e.setRawPayload(raw.getRawSummary());

        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (DahuaRawAlarm.RawTarget rt : raw.getTargets()) {
            AiEvent.Target t = toNormalizedTarget(rt.getTargetType(), rt.getTargetId(),
                    rt.getLeft(), rt.getTop(), rt.getRight(), rt.getBottom(),
                    rt.getConfidence(), rt.getConfidenceScale(), rt.getText());
            // 条件分支判断：满足 t != null 时执行对应业务处理
            if (t != null) {
                e.getTargets().add(t);
            }
        }
        // 空值/缺失保护校验：当 e.getTargets().isEmpty() && raw.getEventConfiden... 时提前返回或走兜底分支
        if (e.getTargets().isEmpty() && raw.getEventConfidence() != null && raw.getEventConfidence() > 0) {
            e.getAttributes().put("confidence", clamp01(raw.getEventConfidence() / 100.0));
        }
        // 空值/缺失保护校验：当 raw.getPlateText() != null && !raw.getPlateText(... 时提前返回或走兜底分支
        if (raw.getPlateText() != null && !raw.getPlateText().isBlank()) {
            e.getAttributes().put("plateNumber", raw.getPlateText());
        }
        e.getAttributes().put("vendorEventName", vendorName);
        e.getAttributes().put("alarmTypeHex", hexStr);

        // 条件分支判断：满足 raw.getPictureBytes() != null && raw.getPictureB... 时执行对应业务处理
        if (raw.getPictureBytes() != null && raw.getPictureBytes().length > 0) {
            e.setImageBase64(Base64.getEncoder().encodeToString(raw.getPictureBytes()));
            e.setImageFileName(deviceCode + "_" + standardType + "_" + System.currentTimeMillis() + ".jpg");
            e.getAttributes().put("imageSource", "ALARM_ATTACHMENT");
            e.getAttributes().put("bboxImageRelation", "EXACT");
        } else if (!e.getTargets().isEmpty()) {
            e.getAttributes().put("bboxImageRelation", "EXACT");
        }
        e.setEventId(deterministicEventId(deviceCode, e.getChannel(), vendorName, e.getEventTime(),
                resolveNetSdkUniqueHint(raw, e)));
        return e;
    }

    /**
     * 转换 HTTP 主动上传 JSON 单个事件节点；若属于 Stop / 忽略名单则返回 null
     */
    public static AiEvent fromHttpJson(JsonNode eventNode, String fallbackDeviceId, byte[] imageBytes,
                                       String imageFileName, CameraGatewayProperties.Dahua cfg) {
        return fromHttpJson(eventNode, fallbackDeviceId, imageBytes, imageFileName, cfg, null);
    }

    /**
     * 转换 HTTP 主动上传 JSON 单个事件节点（支持批处理索引以区分同秒事件）；若属于 Stop / 忽略名单则返回 null
     */
    public static AiEvent fromHttpJson(JsonNode eventNode, String fallbackDeviceId, byte[] imageBytes,
                                       String imageFileName, CameraGatewayProperties.Dahua cfg, Integer batchIndex) {
        // 空值/缺失保护校验：当 eventNode == null || eventNode.isMissingNode() 时提前返回或走兜底分支
        if (eventNode == null || eventNode.isMissingNode()) {
            return null;
        }
        String action = text(eventNode, "Action", "action");
        // 条件分支判断：满足 "stop".equalsIgnoreCase(action) 时执行对应业务处理
        if ("stop".equalsIgnoreCase(action)) {
            return null;
        }
        String code = firstNonBlank(
                text(eventNode, "Code", "code", "EventType", "eventType"),
                text(eventNode.path("Data"), "Code", "RuleType"));
        // 空值/缺失保护校验：当 code == null || code.isBlank() 时提前返回或走兜底分支
        if (code == null || code.isBlank()) {
            return null;
        }
        // 条件分支判断：满足 isIgnoredCode(code, cfg) 时执行对应业务处理
        if (isIgnoredCode(code, cfg)) {
            return null;
        }

        String rawDevice = firstNonBlank(
                fallbackDeviceId,
                text(eventNode, "SerialNo", "serialNo", "DeviceID", "deviceId", "MacAddress", "IPAddress"));
        // 空值/缺失保护校验：当 rawDevice == null || rawDevice.isBlank() 时提前返回或走兜底分支
        if (rawDevice == null || rawDevice.isBlank()) {
            return null;
        }
        String deviceCode = resolveDeviceCode(rawDevice, cfg);
        int rawCh = intVal(eventNode, "Channel", "channel", "ChannelID", "channelId");
        int channel = rawCh <= 0 ? 1 : rawCh;

        String ruleType = firstNonBlank(
                text(eventNode, "RuleType", "ruleType"),
                text(eventNode.path("Data"), "RuleType", "RealEventType"));
        String standardType = resolveStandardTypeFromCode(code, ruleType, cfg);

        String timeStr = firstNonBlank(
                text(eventNode, "UTC", "Time", "EventTime", "time", "DateTime"),
                text(eventNode.path("Data"), "UTC", "Time"));
        String eventTime = normalizeTime(timeStr);

        AiEvent e = new AiEvent();
        e.setVendor(VENDOR);
        e.setAccessProtocol(PROTOCOL_HTTP_PUSH);
        e.setDeviceCode(deviceCode);
        e.setDeviceSerial(rawDevice);
        e.setChannel(channel);
        e.setEventType(standardType);
        e.setVendorEventType(code);
        e.setEventName(firstNonBlank(text(eventNode, "Name", "EventName", "RuleName"),
                text(eventNode.path("Data"), "Name", "RuleName"), code));
        e.setEventTime(eventTime);
        e.setCreateTime(OffsetDateTime.now(DEFAULT_OFFSET).toString());
        e.setSourceType(StandardEventType.DEVICE_FAULT.equals(standardType) ? "NORMAL_ALARM" : "AI_EVENT");
        e.setRawPayload(eventNode.toString());

        extractJsonTargets(eventNode, e);
        e.getAttributes().put("vendorEventName", code);
        // 空值/缺失保护校验：当 ruleType != null && !ruleType.isBlank() 时提前返回或走兜底分支
        if (ruleType != null && !ruleType.isBlank()) {
            e.getAttributes().put("vendorRuleType", ruleType);
        }

        // 条件分支判断：满足 imageBytes != null && imageBytes.length > 0 时执行对应业务处理
        if (imageBytes != null && imageBytes.length > 0) {
            e.setImageBase64(Base64.getEncoder().encodeToString(imageBytes));
            e.setImageFileName(imageFileName != null && !imageFileName.isBlank()
                    ? imageFileName
                    : deviceCode + "_" + standardType + "_" + System.currentTimeMillis() + ".jpg");
            e.getAttributes().put("imageSource", "ALARM_ATTACHMENT");
            e.getAttributes().put("bboxImageRelation", "EXACT");
        } else if (!e.getTargets().isEmpty()) {
            e.getAttributes().put("bboxImageRelation", "EXACT");
        }

        e.setEventId(deterministicEventId(deviceCode, channel, code, eventTime,
                resolveHttpUniqueHint(eventNode, e, batchIndex)));
        return e;
    }

    // ======================== 事件映射解析 ========================

    private static String resolveVendorName(DahuaRawAlarm raw, String hexStr) {
        // 条件分支判断：满足 raw.getDwAlarmType() == DahuaNetSdkLib.EVENT_IVS... 时执行对应业务处理
        if (raw.getDwAlarmType() == DahuaNetSdkLib.EVENT_IVS_OPEN_INTELLI) {
            return firstNonBlank(raw.getOpenCode(), raw.getOpenRuleType(), "EVENT_IVS_OPEN_INTELLI");
        }
        String mapped = HEX_TO_VENDOR_NAME.get(raw.getDwAlarmType());
        // 条件分支判断：满足 mapped != null 时执行对应业务处理
        if (mapped != null) {
            return mapped;
        }
        return firstNonBlank(raw.getSzName(), hexStr);
    }

    private static String resolveStandardTypeFromNetSdk(DahuaRawAlarm raw, String hexStr, String vendorName,
                                                        CameraGatewayProperties.Dahua cfg) {
        // 1. 显式配置覆盖优先级最高（按 hex / vendorName / openCode / openRuleType / szName）
        String override = lookupConfiguredMapping(cfg, hexStr, vendorName, raw.getOpenCode(),
                raw.getOpenName(), raw.getOpenRuleType(), raw.getRealEventType(), raw.getSzName());
        // 条件分支判断：满足 override != null 时执行对应业务处理
        if (override != null) {
            return override;
        }
        // 2. CROSSREGION 特殊子类型 szRealEventType="IllegalDumping"
        if (raw.getDwAlarmType() == DahuaNetSdkLib.EVENT_IVS_CROSSREGIONDETECTION
                && raw.getRealEventType() != null && !raw.getRealEventType().isBlank()) {
            String sub = CODE_TO_STANDARD.get(normalizeKey(raw.getRealEventType()));
            // 条件分支判断：满足 sub != null 时执行对应业务处理
            if (sub != null) {
                return sub;
            }
        }
        // 3. OPEN_INTELLI 根据 szRuleType 映射
        if (raw.getDwAlarmType() == DahuaNetSdkLib.EVENT_IVS_OPEN_INTELLI) {
            // 空值/缺失保护校验：当 raw.getOpenRuleType() != null && !raw.getOpenRul... 时提前返回或走兜底分支
            if (raw.getOpenRuleType() != null && !raw.getOpenRuleType().isBlank()) {
                String byRule = CODE_TO_STANDARD.get(normalizeKey(raw.getOpenRuleType()));
                // 条件分支判断：满足 byRule != null 时执行对应业务处理
                if (byRule != null) {
                    return byRule;
                }
            }
            // 空值/缺失保护校验：当 raw.getOpenCode() != null && !raw.getOpenCode().... 时提前返回或走兜底分支
            if (raw.getOpenCode() != null && !raw.getOpenCode().isBlank()) {
                String byCode = CODE_TO_STANDARD.get(normalizeKey(raw.getOpenCode()));
                // 条件分支判断：满足 byCode != null 时执行对应业务处理
                if (byCode != null) {
                    return byCode;
                }
            }
            return StandardEventType.OTHER;
        }
        // 4. 内置 hex 映射表
        String byHex = HEX_TO_STANDARD.get(raw.getDwAlarmType());
        // 条件分支判断：满足 byHex != null 时执行对应业务处理
        if (byHex != null) {
            return byHex;
        }
        // 5. 兜底 OTHER，绝不丢弃
        return StandardEventType.OTHER;
    }

    /**
     * 依据 HTTP 事件 Code 与 RuleType 映射标准 AI 事件类型。
     * @param code 参数（String）
     * @param ruleType 参数（String）
     * @param cfg 参数（CameraGatewayProperties.Dahua）
     * @return 处理结果（static String）
     */
    private static String resolveStandardTypeFromCode(String code, String ruleType, CameraGatewayProperties.Dahua cfg) {
        String override = lookupConfiguredMapping(cfg, code, ruleType);
        // 条件分支判断：满足 override != null 时执行对应业务处理
        if (override != null) {
            return override;
        }
        String byCode = CODE_TO_STANDARD.get(normalizeKey(code));
        // 条件分支判断：满足 byCode != null 时执行对应业务处理
        if (byCode != null) {
            return byCode;
        }
        // 空值/缺失保护校验：当 ruleType != null && !ruleType.isBlank() 时提前返回或走兜底分支
        if (ruleType != null && !ruleType.isBlank()) {
            String byRule = CODE_TO_STANDARD.get(normalizeKey(ruleType));
            // 条件分支判断：满足 byRule != null 时执行对应业务处理
            if (byRule != null) {
                return byRule;
            }
        }
        return StandardEventType.OTHER;
    }

    /**
     * 执行 lookupConfiguredMapping 对应的业务逻辑与数据转换。
     * @param cfg 参数（CameraGatewayProperties.Dahua）
     * @param candidates 参数（String...）
     * @return 处理结果（static String）
     */
    private static String lookupConfiguredMapping(CameraGatewayProperties.Dahua cfg, String... candidates) {
        // 空值/缺失保护校验：当 cfg == null || cfg.getEventMapping() == null || ... 时提前返回或走兜底分支
        if (cfg == null || cfg.getEventMapping() == null || cfg.getEventMapping().isEmpty() || candidates == null) {
            return null;
        }
        Map<String, String> mapping = cfg.getEventMapping();
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (String c : candidates) {
            // 空值/缺失保护校验：当 c == null || c.isBlank() 时提前返回或走兜底分支
            if (c == null || c.isBlank()) {
                continue;
            }
            String exact = mapping.get(c);
            // 空值/缺失保护校验：当 exact != null && !exact.isBlank() 时提前返回或走兜底分支
            if (exact != null && !exact.isBlank()) {
                return exact.trim().toUpperCase(Locale.ROOT);
            }
            String lower = c.trim().toLowerCase(Locale.ROOT);
            // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
            for (Map.Entry<String, String> entry : mapping.entrySet()) {
                // 前置合法性/权限/开关校验：条件 entry.getKey() != null && entry.getKey().trim()....
                if (entry.getKey() != null && entry.getKey().trim().toLowerCase(Locale.ROOT).equals(lower)
                        && entry.getValue() != null && !entry.getValue().isBlank()) {
                    return entry.getValue().trim().toUpperCase(Locale.ROOT);
                }
            }
        }
        return null;
    }

    /**
     * 判定状态条件 Ignored 是否成立。
     * @param vendorName 参数（String）
     * @param dwAlarmType 参数（int）
     * @param cfg 参数（CameraGatewayProperties.Dahua）
     * @return 处理结果（static boolean）
     */
    private static boolean isIgnored(String vendorName, int dwAlarmType, CameraGatewayProperties.Dahua cfg) {
        // SmartMotionHuman / SmartMotionVehicle 明确放行
        if (dwAlarmType == DahuaNetSdkLib.EVENT_ALARM_SMARTMOTION_HUMAN
                || dwAlarmType == DahuaNetSdkLib.EVENT_ALARM_SMARTMOTION_VEHICLE) {
            return false;
        }
        return isIgnoredCode(vendorName, cfg);
    }

    /**
     * 判定状态条件 IgnoredCode 是否成立。
     * @param code 参数（String）
     * @param cfg 参数（CameraGatewayProperties.Dahua）
     * @return 处理结果（static boolean）
     */
    private static boolean isIgnoredCode(String code, CameraGatewayProperties.Dahua cfg) {
        // 空值/缺失保护校验：当 code == null || cfg == null || cfg.getIgnoreVend... 时提前返回或走兜底分支
        if (code == null || cfg == null || cfg.getIgnoreVendorEventTypes() == null) {
            return false;
        }
        String norm = code.trim().toLowerCase(Locale.ROOT);
        // 条件分支判断：满足 norm.contains("smartmotionhuman") || norm.contai... 时执行对应业务处理
        if (norm.contains("smartmotionhuman") || norm.contains("smartmotionvehicle")
                || norm.contains("smartmotion_human") || norm.contains("smartmotion_vehicle")) {
            return false;
        }
        Set<String> ignored = cfg.getIgnoreVendorEventTypes();
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (String ig : ignored) {
            // 前置合法性/权限/开关校验：条件 ig != null && ig.trim().toLowerCase(Locale.ROOT)...
            if (ig != null && ig.trim().toLowerCase(Locale.ROOT).equals(norm)) {
                return true;
            }
        }
        return false;
    }

    static String resolveDeviceCode(String deviceId, CameraGatewayProperties.Dahua cfg) {
        // 空值/缺失保护校验：当 deviceId == null 时提前返回或走兜底分支
        if (deviceId == null) {
            return null;
        }
        // 条件分支判断：满足 cfg != null && cfg.getDeviceCodeMapping() != nul... 时执行对应业务处理
        if (cfg != null && cfg.getDeviceCodeMapping() != null) {
            String mapped = cfg.getDeviceCodeMapping().get(deviceId);
            // 空值/缺失保护校验：当 mapped != null && !mapped.isBlank() 时提前返回或走兜底分支
            if (mapped != null && !mapped.isBlank()) {
                return mapped.trim();
            }
        }
        return deviceId.trim();
    }

    // ======================== BBox & JSON 解析 ========================

    private static void extractJsonTargets(JsonNode eventNode, AiEvent event) {
        JsonNode data = eventNode.path("Data");
        JsonNode objects = data.has("Objects") ? data.get("Objects") : eventNode.get("Objects");
        // 条件分支判断：满足 objects != null && objects.isArray() 时执行对应业务处理
        if (objects != null && objects.isArray()) {
            // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
            for (JsonNode obj : objects) {
                addTargetFromJsonNode(obj, event);
            }
        }
        // 空值/缺失保护校验：当 event.getTargets().isEmpty() && data.has("Object... 时提前返回或走兜底分支
        if (event.getTargets().isEmpty() && data.has("Object") && data.get("Object").isObject()) {
            addTargetFromJsonNode(data.get("Object"), event);
        }
        // 空值/缺失保护校验：当 event.getTargets().isEmpty() && data.has("Boundi... 时提前返回或走兜底分支
        if (event.getTargets().isEmpty() && data.has("BoundingBox")) {
            JsonNode confNode = data.has("Confidence") ? data.get("Confidence") : data.get("confidence");
            AiEvent.Target t = targetFromBoxNode(data.get("BoundingBox"),
                    firstNonBlank(text(data, "ObjectType"), "OBJECT"),
                    text(data, "ObjectID", "objectId"),
                    normalizeJsonConfidence(confNode));
            // 条件分支判断：满足 t != null 时执行对应业务处理
            if (t != null) {
                event.getTargets().add(t);
            }
        }
    }

    /**
     * 执行 addTargetFromJsonNode 对应的业务逻辑与数据转换。
     * @param obj 参数（JsonNode）
     * @param event 参数（AiEvent）
     * @return 处理结果（static void）
     */
    private static void addTargetFromJsonNode(JsonNode obj, AiEvent event) {
        // 空值/缺失保护校验：当 obj == null || !obj.isObject() 时提前返回或走兜底分支
        if (obj == null || !obj.isObject()) {
            return;
        }
        String rawType = firstNonBlank(text(obj, "ObjectType", "Type", "Category"), "OBJECT");
        String targetType = DahuaRawAlarm.normalizeTargetType(rawType, "OBJECT");
        String targetId = text(obj, "ObjectID", "objectId", "Id", "ID");
        JsonNode confNode = obj.has("Confidence") ? obj.get("Confidence") : obj.get("confidence");
        Double normalizedScore = normalizeJsonConfidence(confNode);
        JsonNode box = obj.has("BoundingBox") ? obj.get("BoundingBox")
                : obj.has("Rect") ? obj.get("Rect") : obj.get("bbox");
        AiEvent.Target t = targetFromBoxNode(box, targetType, targetId, normalizedScore);
        // 条件分支判断：满足 t != null 时执行对应业务处理
        if (t != null) {
            event.getTargets().add(t);
        } else if (normalizedScore != null) {
            AiEvent.Target scoreOnly = new AiEvent.Target();
            scoreOnly.setTargetType(targetType);
            scoreOnly.setTargetId(targetId);
            scoreOnly.setScore(normalizedScore);
            event.getTargets().add(scoreOnly);
        }
    }

    /**
     * 执行 targetFromBoxNode 对应的业务逻辑与数据转换。
     * @param box 参数（JsonNode）
     * @param targetType 参数（String）
     * @param targetId 参数（String）
     * @param normalizedScore 参数（Double）
     * @return 处理结果（static AiEvent.Target）
     */
    private static AiEvent.Target targetFromBoxNode(JsonNode box, String targetType, String targetId, Double normalizedScore) {
        // 空值/缺失保护校验：当 box == null || box.isMissingNode() || box.isNull... 时提前返回或走兜底分支
        if (box == null || box.isMissingNode() || box.isNull()) {
            return null;
        }
        // 条件分支判断：满足 box.isArray() && box.size() >= 4 时执行对应业务处理
        if (box.isArray() && box.size() >= 4) {
            long l = box.get(0).asLong();
            long t = box.get(1).asLong();
            long r = box.get(2).asLong();
            long b = box.get(3).asLong();
            return toNormalizedTargetWithScore(targetType, targetId, l, t, r, b, normalizedScore, null);
        }
        // 条件分支判断：满足 box.isObject() 时执行对应业务处理
        if (box.isObject()) {
            // 条件分支判断：满足 box.has("left") || box.has("Left") 时执行对应业务处理
            if (box.has("left") || box.has("Left")) {
                long l = box.has("left") ? box.get("left").asLong() : box.get("Left").asLong();
                long t = box.has("top") ? box.get("top").asLong() : box.path("Top").asLong();
                long r = box.has("right") ? box.get("right").asLong() : box.path("Right").asLong();
                long b = box.has("bottom") ? box.get("bottom").asLong() : box.path("Bottom").asLong();
                return toNormalizedTargetWithScore(targetType, targetId, l, t, r, b, normalizedScore, null);
            }
            // 条件分支判断：满足 box.has("x") && box.has("y") 时执行对应业务处理
            if (box.has("x") && box.has("y")) {
                double x = box.get("x").asDouble();
                double y = box.get("y").asDouble();
                double w = box.has("w") ? box.get("w").asDouble() : box.path("width").asDouble();
                double h = box.has("h") ? box.get("h").asDouble() : box.path("height").asDouble();
                // 条件分支判断：满足 x >= 0 && x < 1 && y >= 0 && y < 1 && w > 0 && w... 时执行对应业务处理
                if (x >= 0 && x < 1 && y >= 0 && y < 1 && w > 0 && w <= 1 && h > 0 && h <= 1) {
                    AiEvent.Target target = new AiEvent.Target();
                    target.setTargetType(targetType);
                    target.setTargetId(targetId);
                    target.setScore(normalizedScore);
                    target.setBbox(boxMap(x, y, Math.min(w, 1.0 - x), Math.min(h, 1.0 - y)));
                    target.setAttributes(Map.of("bboxCoordinateSystem", "NORMALIZED"));
                    return target;
                }
            }
        }
        return null;
    }

    public static AiEvent.Target toNormalizedTarget(String targetType, String targetId,
                                                    long left, long top, long right, long bottom,
                                                    Integer confidence, int confidenceScale, String text) {
        Double score = confidence != null
                ? normalizeConfidence(confidence.doubleValue(), confidenceScale)
                : null;
        return toNormalizedTargetWithScore(targetType, targetId, left, top, right, bottom, score, text);
    }

    private static AiEvent.Target toNormalizedTargetWithScore(String targetType, String targetId,
                                                             long left, long top, long right, long bottom,
                                                             Double normalizedScore, String text) {
        long cl = Math.max(0L, Math.min(8192L, left));
        long ct = Math.max(0L, Math.min(8192L, top));
        long cr = Math.max(0L, Math.min(8192L, right));
        long cb = Math.max(0L, Math.min(8192L, bottom));
        // 条件分支判断：满足 cr <= cl || cb <= ct 时执行对应业务处理
        if (cr <= cl || cb <= ct) {
            return null;
        }
        double x = cl / DAHUA_COORD_MAX;
        double y = ct / DAHUA_COORD_MAX;
        double w = Math.min(1.0 - x, (cr - cl) / DAHUA_COORD_MAX);
        double h = Math.min(1.0 - y, (cb - ct) / DAHUA_COORD_MAX);
        // 条件分支判断：满足 x < 0.0 || x >= 1.0 || y < 0.0 || y >= 1.0 || w ... 时执行对应业务处理
        if (x < 0.0 || x >= 1.0 || y < 0.0 || y >= 1.0 || w <= 0.0 || h <= 0.0) {
            return null;
        }
        AiEvent.Target target = new AiEvent.Target();
        target.setTargetType(targetType != null ? targetType : "OBJECT");
        // 空值/缺失保护校验：当 targetId != null && !targetId.isBlank() 时提前返回或走兜底分支
        if (targetId != null && !targetId.isBlank()) {
            target.setTargetId(targetId);
        }
        // 条件分支判断：满足 normalizedScore != null 时执行对应业务处理
        if (normalizedScore != null) {
            target.setScore(normalizedScore);
        }
        target.setBbox(boxMap(x, y, w, h));
        Map<String, Object> attrs = new LinkedHashMap<>();
        attrs.put("bboxCoordinateSystem", "NORMALIZED");
        // 空值/缺失保护校验：当 text != null && !text.isBlank() 时提前返回或走兜底分支
        if (text != null && !text.isBlank()) {
            attrs.put("text", text);
        }
        target.setAttributes(attrs);
        return target;
    }

    /**
     * 执行 boxMap 对应的业务逻辑与数据转换。
     * @param x 参数（double）
     * @param y 参数（double）
     * @param w 参数（double）
     * @param h 参数（double）
     * @return 处理结果（static Map<String, Object>）
     */
    private static Map<String, Object> boxMap(double x, double y, double w, double h) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("x", x);
        m.put("y", y);
        m.put("w", w);
        m.put("h", h);
        return m;
    }

    static Double normalizeJsonConfidence(JsonNode confNode) {
        // 空值/缺失保护校验：当 confNode == null || !confNode.isNumber() 时提前返回或走兜底分支
        if (confNode == null || !confNode.isNumber()) {
            return null;
        }
        double raw = confNode.asDouble();
        // 条件分支判断：满足 raw <= 0 时执行对应业务处理
        if (raw <= 0) {
            return null;
        }
        // 条件分支判断：满足 confNode.isFloatingPointNumber() && raw <= 1.0 时执行对应业务处理
        if (confNode.isFloatingPointNumber() && raw <= 1.0) {
            return raw;
        }
        double scale = raw > 100.0 ? 255.0 : 100.0;
        return clamp01(raw / scale);
    }

    static Double normalizeConfidence(Double raw, int defaultScale) {
        // 空值/缺失保护校验：当 raw == null || raw <= 0 时提前返回或走兜底分支
        if (raw == null || raw <= 0) {
            return null;
        }
        double scale = raw > 100.0 ? 255.0 : (defaultScale > 0 ? defaultScale : 100.0);
        return clamp01(raw / scale);
    }

    /**
     * 执行 clamp01 对应的业务逻辑与数据转换。
     * @param v 参数（double）
     * @return 处理结果（static double）
     */
    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }

    static String normalizeTime(String time) {
        // 空值/缺失保护校验：当 time == null || time.isBlank() 时提前返回或走兜底分支
        if (time == null || time.isBlank()) {
            return OffsetDateTime.now(DEFAULT_OFFSET).format(ISO_SEC);
        }
        String t = time.trim();
        // 条件分支判断：满足 t.chars().allMatch(Character::isDigit) 时执行对应业务处理
        if (t.chars().allMatch(Character::isDigit)) {
            try {
                long epoch = Long.parseLong(t);
                // 条件分支判断：满足 epoch > 10_000_000_000L 时执行对应业务处理
                if (epoch > 10_000_000_000L) {
                    return Instant.ofEpochMilli(epoch).atOffset(DEFAULT_OFFSET).format(ISO_SEC);
                }
                return Instant.ofEpochSecond(epoch).atOffset(DEFAULT_OFFSET).format(ISO_SEC);
            // 捕获 Exception 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
            } catch (Exception ignored) {
                // fall through
            }
        }
        try {
            return OffsetDateTime.parse(t).format(ISO_SEC);
        // 捕获 DateTimeParseException 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
        } catch (DateTimeParseException ignored) {
            // next
        }
        try {
            return LocalDateTime.parse(t.replace(' ', 'T')).atOffset(DEFAULT_OFFSET).format(ISO_SEC);
        // 捕获 DateTimeParseException 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
        } catch (DateTimeParseException ignored) {
            // next
        }
        try {
            return LocalDateTime.parse(t, LOCAL_SPACE).atOffset(DEFAULT_OFFSET).format(ISO_SEC);
        // 捕获 DateTimeParseException 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
        } catch (DateTimeParseException ignored) {
            return OffsetDateTime.now(DEFAULT_OFFSET).format(ISO_SEC);
        }
    }

    /**
     * 查找或推导目标对象（resolveNetSdkUniqueHint）。
     * @param raw 参数（DahuaRawAlarm）
     * @param event 参数（AiEvent）
     * @return 处理结果（static String）
     */
    private static String resolveNetSdkUniqueHint(DahuaRawAlarm raw, AiEvent event) {
        // 条件分支判断：满足 raw.getEventId() > 0 时执行对应业务处理
        if (raw.getEventId() > 0) {
            return "eid:" + raw.getEventId();
        }
        // 空值/缺失保护校验：当 event != null && !event.getTargets().isEmpty() 时提前返回或走兜底分支
        if (event != null && !event.getTargets().isEmpty()) {
            String tid = event.getTargets().get(0).getTargetId();
            // 空值/缺失保护校验：当 tid != null && !tid.isBlank() 时提前返回或走兜底分支
            if (tid != null && !tid.isBlank()) {
                return "oid:" + tid;
            }
        }
        return null;
    }

    /**
     * 查找或推导目标对象（resolveHttpUniqueHint）。
     * @param eventNode 参数（JsonNode）
     * @param event 参数（AiEvent）
     * @param batchIndex 参数（Integer）
     * @return 处理结果（static String）
     */
    private static String resolveHttpUniqueHint(JsonNode eventNode, AiEvent event, Integer batchIndex) {
        String eventId = firstNonBlank(
                text(eventNode, "EventID", "eventId", "UUID", "uuid", "Sequence", "sequence"),
                text(eventNode.path("Data"), "EventID", "eventId", "UUID", "uuid", "Sequence", "sequence"));
        String objectId = firstNonBlank(
                text(eventNode, "ObjectID", "objectId"),
                text(eventNode.path("Data"), "ObjectID", "objectId"),
                (event != null && !event.getTargets().isEmpty()) ? event.getTargets().get(0).getTargetId() : null);
        StringBuilder sb = new StringBuilder();
        // 空值/缺失保护校验：当 eventId != null && !eventId.isBlank() 时提前返回或走兜底分支
        if (eventId != null && !eventId.isBlank()) {
            sb.append("eid:").append(eventId);
        }
        // 空值/缺失保护校验：当 objectId != null && !objectId.isBlank() 时提前返回或走兜底分支
        if (objectId != null && !objectId.isBlank()) {
            // 条件分支判断：满足 sb.length() > 0) sb.append(':' 时执行对应业务处理
            if (sb.length() > 0) sb.append(':');
            sb.append("oid:").append(objectId);
        }
        // 条件分支判断：满足 batchIndex != null 时执行对应业务处理
        if (batchIndex != null) {
            // 条件分支判断：满足 sb.length() > 0) sb.append(':' 时执行对应业务处理
            if (sb.length() > 0) sb.append(':');
            sb.append("idx:").append(batchIndex);
        }
        return sb.length() > 0 ? sb.toString() : null;
    }

    /**
     * 执行 deterministicEventId 对应的业务逻辑与数据转换。
     * @param deviceCode 参数（String）
     * @param channel 参数（int）
     * @param vendorEventType 参数（String）
     * @param eventTime 参数（String）
     * @return 处理结果（static String）
     */
    public static String deterministicEventId(String deviceCode, int channel, String vendorEventType, String eventTime) {
        return deterministicEventId(deviceCode, channel, vendorEventType, eventTime, null);
    }

    public static String deterministicEventId(String deviceCode, int channel, String vendorEventType,
                                              String eventTime, String uniqueHint) {
        String key = (uniqueHint != null && !uniqueHint.isBlank())
                ? String.join("|", VENDOR, String.valueOf(deviceCode), String.valueOf(channel),
                        String.valueOf(vendorEventType), String.valueOf(eventTime), uniqueHint.trim())
                : String.join("|", VENDOR, String.valueOf(deviceCode), String.valueOf(channel),
                        String.valueOf(vendorEventType), String.valueOf(eventTime));
        return "DH-" + UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 执行 normalizeKey 对应的业务逻辑与数据转换。
     * @param s 参数（String）
     * @return 处理结果（static String）
     */
    private static String normalizeKey(String s) {
        // 空值/缺失保护校验：当 s == null 时提前返回或走兜底分支
        if (s == null) {
            return "";
        }
        return s.trim().replace("_", "").replace("-", "").toLowerCase(Locale.ROOT);
    }

    /**
     * 按候选键顺序从 JSON 节点提取首个非空文本字段。
     * @param node 参数（JsonNode）
     * @param keys 参数（String...）
     * @return 处理结果（static String）
     */
    private static String text(JsonNode node, String... keys) {
        // 空值/缺失保护校验：当 node == null || node.isMissingNode() || node.isN... 时提前返回或走兜底分支
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (String k : keys) {
            JsonNode v = node.get(k);
            // 条件分支判断：满足 v != null && !v.isNull() && v.isValueNode() 时执行对应业务处理
            if (v != null && !v.isNull() && v.isValueNode()) {
                String s = v.asText();
                // 空值/缺失保护校验：当 s != null && !s.isBlank() 时提前返回或走兜底分支
                if (s != null && !s.isBlank()) {
                    return s.trim();
                }
            }
        }
        return null;
    }

    /**
     * 执行 intVal 对应的业务逻辑与数据转换。
     * @param node 参数（JsonNode）
     * @param keys 参数（String...）
     * @return 处理结果（static int）
     */
    private static int intVal(JsonNode node, String... keys) {
        // 空值/缺失保护校验：当 node == null || node.isMissingNode() || node.isN... 时提前返回或走兜底分支
        if (node == null || node.isMissingNode() || node.isNull()) {
            return 0;
        }
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (String k : keys) {
            JsonNode v = node.get(k);
            // 条件分支判断：满足 v != null && v.isNumber() 时执行对应业务处理
            if (v != null && v.isNumber()) {
                return v.asInt();
            }
            // 条件分支判断：满足 v != null && v.isTextual() 时执行对应业务处理
            if (v != null && v.isTextual()) {
                try {
                    return Integer.parseInt(v.asText().trim());
                // 捕获 NumberFormatException 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
                } catch (NumberFormatException ignored) {
                    // continue
                }
            }
        }
        return 0;
    }

    /**
     * 返回参数列表中首个非空且非空白的字符串。
     * @param values 参数（String...）
     * @return 处理结果（static String）
     */
    private static String firstNonBlank(String... values) {
        // 空值/缺失保护校验：当 values == null 时提前返回或走兜底分支
        if (values == null) {
            return null;
        }
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (String v : values) {
            // 空值/缺失保护校验：当 v != null && !v.isBlank() 时提前返回或走兜底分支
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }
}
