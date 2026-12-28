package com.oortcloud.vlstream.gateway.model;

/**
 * 标准事件类型（与 person-server AiEventTypeEnum 一致，业务侧只认这些值）
 */
public final class StandardEventType {

    public static final String SMOKE = "SMOKE";
    public static final String FIRE = "FIRE";
    public static final String GARBAGE_EXPOSED = "GARBAGE_EXPOSED";
    public static final String GARBAGE_OVERFLOW = "GARBAGE_OVERFLOW";
    public static final String GARBAGE_MIXED = "GARBAGE_MIXED";
    public static final String GARBAGE_SCATTERED = "GARBAGE_SCATTERED";
    public static final String GARBAGE_OFF_HOURS = "GARBAGE_OFF_HOURS";
    public static final String ILLEGAL_BUILDING = "ILLEGAL_BUILDING";
    public static final String TREE_FALLEN = "TREE_FALLEN";
    public static final String MANHOLE_COVER = "MANHOLE_COVER";
    public static final String ROAD_DAMAGE = "ROAD_DAMAGE";
    public static final String GUARDRAIL_DAMAGE = "GUARDRAIL_DAMAGE";
    public static final String PEDESTRIAN_GREENBELT = "PEDESTRIAN_GREENBELT";
    public static final String PEDESTRIAN_CROSS_BARRIER = "PEDESTRIAN_CROSS_BARRIER";
    public static final String PLANT_PEST = "PLANT_PEST";
    public static final String ILLEGAL_DUMPING = "ILLEGAL_DUMPING";
    public static final String OBJECT_LEFT = "OBJECT_LEFT";
    public static final String OBJECT_REMOVED = "OBJECT_REMOVED";
    public static final String ROAD_TOSS = "ROAD_TOSS";
    public static final String ILLEGAL_PARKING = "ILLEGAL_PARKING";
    public static final String ILLEGAL_STALL = "ILLEGAL_STALL";
    public static final String HANG_CLOTHES = "HANG_CLOTHES";
    public static final String ROAD_WATERLOGGING = "ROAD_WATERLOGGING";
    public static final String ILLEGAL_ADVERTISEMENT = "ILLEGAL_ADVERTISEMENT";
    public static final String LINE_CROSSING = "LINE_CROSSING";
    public static final String REGION_INTRUSION = "REGION_INTRUSION";
    public static final String LOITERING = "LOITERING";
    public static final String STAY = "STAY";
    public static final String CROWD_GATHER = "CROWD_GATHER";
    public static final String CROWD_DENSITY = "CROWD_DENSITY";
    public static final String FIGHT = "FIGHT";
    public static final String FALL_DOWN = "FALL_DOWN";
    public static final String ABNORMAL_RUN = "ABNORMAL_RUN";
    public static final String AUDIO_ABNORMAL = "AUDIO_ABNORMAL";
    public static final String FACE_CAPTURE = "FACE_CAPTURE";
    public static final String PERSON_DETECT = "PERSON_DETECT";
    public static final String VEHICLE_DETECT = "VEHICLE_DETECT";
    public static final String LPR = "LPR";
    public static final String HUMAN_TRAIT = "HUMAN_TRAIT";
    public static final String DEVICE_FAULT = "DEVICE_FAULT";
    public static final String DEVICE_ONLINE = "DEVICE_ONLINE";
    public static final String DEVICE_OFFLINE = "DEVICE_OFFLINE";
    public static final String OTHER = "OTHER";

    private StandardEventType() {
    }
}
