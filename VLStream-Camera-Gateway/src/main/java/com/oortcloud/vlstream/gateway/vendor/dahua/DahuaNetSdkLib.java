package com.oortcloud.vlstream.gateway.vendor.dahua;

import com.sun.jna.Callback;
import com.sun.jna.IntegerType;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.ptr.IntByReference;
import lombok.extern.slf4j.Slf4j;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * 大华 Linux64 NetSDK JNA 最小绑定（仅定义主动注册、AI 图文订阅、普通报警及 GBPS 实时推流所需接口与结构体）
 * <p>
 * 严格遵循 General_NetSDK_ChnEng_JAVA_Linux64_IS_V3.061.0000001.0.R.260826 C ABI：
 * - LLong 为 64 位整数（Linux64 / Win64 为 8 字节）
 * - NET_MSG_OBJECT / DH_MSG_OBJECT / NET_MSG_OBJECT_EX2 / NET_GPS_INFO 覆盖 getNativeAlignment (max 4)
 * - NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY 在 emSpecCap 后保留 byReserved[4] 对齐 pCapParam
 * - DH_RECT 使用 NativeLong（Linux64 共 32 字节），NET_RECT 使用 int（16 字节）
 * - CLIENT_SetSDKLocalCfg(0/1/2) 必须在 CLIENT_Init 之前调用以隔离 /app/lib OpenSSL
 */
public interface DahuaNetSdkLib extends Library {

    /** 尺寸、容量或缓冲字节大小（字段：POINTERSIZE，类型：int） */
    int POINTERSIZE = Native.POINTER_SIZE;
    /** 文件路径或接口路径（字段：MAX_PATH，类型：int） */
    int MAX_PATH = 260;
    /** 数据长度或元素个数（字段：NET_SERIALNO_LEN，类型：int） */
    int NET_SERIALNO_LEN = 48;
    /** 数据长度或元素个数（字段：NET_EVENT_NAME_LEN，类型：int） */
    int NET_EVENT_NAME_LEN = 128;
    /** 大华 NetSDK 协议字段 NET_COMMON_STRING_16（原生类型：int，严格对齐头文件顺序） */
    int NET_COMMON_STRING_16 = 16;
    /** 大华 NetSDK 协议字段 NET_COMMON_STRING_32（原生类型：int，严格对齐头文件顺序） */
    int NET_COMMON_STRING_32 = 32;
    /** 大华 NetSDK 协议字段 NET_COMMON_STRING_64（原生类型：int，严格对齐头文件顺序） */
    int NET_COMMON_STRING_64 = 64;
    /** 大华 NetSDK 协议字段 NET_COMMON_STRING_128（原生类型：int，严格对齐头文件顺序） */
    int NET_COMMON_STRING_128 = 128;
    /** 大华 NetSDK 协议字段 NET_COMMON_STRING_256（原生类型：int，严格对齐头文件顺序） */
    int NET_COMMON_STRING_256 = 256;
    /** 大华 NetSDK 协议字段 NET_MAX_POLYGON_NUM（原生类型：int，严格对齐头文件顺序） */
    int NET_MAX_POLYGON_NUM = 16;
    /** 大华 NetSDK 协议字段 NET_MAX_OBJECT_LIST（原生类型：int，严格对齐头文件顺序） */
    int NET_MAX_OBJECT_LIST = 16;
    /** 大华 NetSDK 协议字段 NET_MAX_OBJECT_NUM（原生类型：int，严格对齐头文件顺序） */
    int NET_MAX_OBJECT_NUM = 32;
    /** 大华 NetSDK 协议字段 DH_MAX_OBJECT_NUM（原生类型：int，严格对齐头文件顺序） */
    int DH_MAX_OBJECT_NUM = 32;
    /** 大华 NetSDK 协议字段 HDBJ_MAX_OBJECTS_NUM（原生类型：int，严格对齐头文件顺序） */
    int HDBJ_MAX_OBJECTS_NUM = 200;
    /** 大华 NetSDK 协议字段 NET_MAX_DETECT_REGION_NUM（原生类型：int，严格对齐头文件顺序） */
    int NET_MAX_DETECT_REGION_NUM = 20;
    /** 大华 NetSDK 协议字段 NET_MAX_DETECT_LINE_NUM（原生类型：int，严格对齐头文件顺序） */
    int NET_MAX_DETECT_LINE_NUM = 20;
    /** 大华 NetSDK 协议字段 NET_MAX_TRACK_LINE_NUM（原生类型：int，严格对齐头文件顺序） */
    int NET_MAX_TRACK_LINE_NUM = 20;
    /** 大华 NetSDK 协议字段 NET_MAX_FACEDETECT_FEATURE_NUM（原生类型：int，严格对齐头文件顺序） */
    int NET_MAX_FACEDETECT_FEATURE_NUM = 32;
    /** 数据长度或元素个数（字段：MAX_EVENT_ID_LEN，类型：int） */
    int MAX_EVENT_ID_LEN = 52;
    /** 视频通道编号或通道信息（字段：MAX_CARGO_CHANNEL_NUM，类型：int） */
    int MAX_CARGO_CHANNEL_NUM = 8;

    // SDK 本地路径配置类型 (NET_EM_SDK_LOCAL_CFG_TYPE)
    int NET_SDK_LOCAL_CFG_TYPE_OPENSSL = 0;
    /** 实时流名称或流地址（字段：NET_SDK_LOCAL_CFG_TYPE_STREAMCONVERTOR，类型：int） */
    int NET_SDK_LOCAL_CFG_TYPE_STREAMCONVERTOR = 1;
    /** 类型编码或枚举值（字段：NET_SDK_LOCAL_CFG_TYPE_AVNETSDK，类型：int） */
    int NET_SDK_LOCAL_CFG_TYPE_AVNETSDK = 2;

    // 登录类型 (EM_LOGIN_SPAC_CAP_TYPE)
    int EM_LOGIN_SPEC_CAP_TCP = 0;
    /** 大华 NetSDK 协议字段 EM_LOGIN_SPEC_CAP_ANY（原生类型：int，严格对齐头文件顺序） */
    int EM_LOGIN_SPEC_CAP_ANY = 1;
    /** 大华 NetSDK 协议字段 EM_LOGIN_SPEC_CAP_SERVER_CONN（原生类型：int，严格对齐头文件顺序） */
    int EM_LOGIN_SPEC_CAP_SERVER_CONN = 2;

    // 主动注册回调命令 (EM_LISTEN_TYPE)
    int NET_DVR_DISCONNECT = -1;
    /** 大华 NetSDK 协议字段 NET_DVR_SERIAL_RETURN（原生类型：int，严格对齐头文件顺序） */
    int NET_DVR_SERIAL_RETURN = 1;
    /** 大华 NetSDK 协议字段 NET_DEV_AUTOREGISTER_RETURN（原生类型：int，严格对齐头文件顺序） */
    int NET_DEV_AUTOREGISTER_RETURN = 2;
    /** 大华 NetSDK 协议字段 NET_DEV_NOTIFY_IP_RETURN（原生类型：int，严格对齐头文件顺序） */
    int NET_DEV_NOTIFY_IP_RETURN = 3;

    // 实时预览码流类型 (NET_RealPlayType)：切勿传 1 (Multiplay)
    int NET_RType_Realplay = 0;
    /** 类型编码或枚举值（字段：NET_RType_Multiplay，类型：int） */
    int NET_RType_Multiplay = 1;
    /** 类型编码或枚举值（字段：NET_RType_Realplay_0，类型：int） */
    int NET_RType_Realplay_0 = 2;
    /** 类型编码或枚举值（字段：NET_RType_Realplay_1，类型：int） */
    int NET_RType_Realplay_1 = 3;
    /** 类型编码或枚举值（字段：NET_RType_Realplay_2，类型：int） */
    int NET_RType_Realplay_2 = 4;

    // 实时预览回调数据类型 (EM_REAL_DATA_TYPE)
    int EM_REAL_DATA_TYPE_PRIVATE = 0;
    /** 类型编码或枚举值（字段：EM_REAL_DATA_TYPE_GBPS，类型：int） */
    int EM_REAL_DATA_TYPE_GBPS = 1;
    /** 大华 NetSDK 协议字段 NET_DATA_CALL_BACK_VALUE（原生类型：int，严格对齐头文件顺序） */
    int NET_DATA_CALL_BACK_VALUE = 1000;
    int GBPS_CALLBACK_DATA_TYPE = NET_DATA_CALL_BACK_VALUE + EM_REAL_DATA_TYPE_GBPS; // 1001

    // 通用报警类型 (fMessCallBack)
    int NET_EVENT_MOTIONDETECT = 0x0000218F;

    // 智能分析订阅及事件类型 (EM_EVENT_IVS_TYPE)
    int EVENT_IVS_ALL = 0x00000001;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_CROSSLINEDETECTION，类型：int） */
    int EVENT_IVS_CROSSLINEDETECTION = 0x00000002;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_CROSSREGIONDETECTION，类型：int） */
    int EVENT_IVS_CROSSREGIONDETECTION = 0x00000003;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_LEFTDETECTION，类型：int） */
    int EVENT_IVS_LEFTDETECTION = 0x00000005;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_STAYDETECTION，类型：int） */
    int EVENT_IVS_STAYDETECTION = 0x00000006;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_WANDERDETECTION，类型：int） */
    int EVENT_IVS_WANDERDETECTION = 0x00000007;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_RIOTERDETECTION，类型：int） */
    int EVENT_IVS_RIOTERDETECTION = 0x0000000B;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_FIREDETECTION，类型：int） */
    int EVENT_IVS_FIREDETECTION = 0x0000000C;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_SMOKEDETECTION，类型：int） */
    int EVENT_IVS_SMOKEDETECTION = 0x0000000D;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_FIGHTDETECTION，类型：int） */
    int EVENT_IVS_FIGHTDETECTION = 0x0000000E;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_VIDEOABNORMALDETECTION，类型：int） */
    int EVENT_IVS_VIDEOABNORMALDETECTION = 0x00000013;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_TRAFFICJUNCTION，类型：int） */
    int EVENT_IVS_TRAFFICJUNCTION = 0x00000017;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_TRAFFICGATE，类型：int） */
    int EVENT_IVS_TRAFFICGATE = 0x00000018;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_FACEDETECT，类型：int） */
    int EVENT_IVS_FACEDETECT = 0x0000001A;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_TRAFFIC_PARKING，类型：int） */
    int EVENT_IVS_TRAFFIC_PARKING = 0x00000108;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_ABNORMALRUNDETECTION，类型：int） */
    int EVENT_IVS_ABNORMALRUNDETECTION = 0x00000112;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_TAKENAWAYDETECTION，类型：int） */
    int EVENT_IVS_TAKENAWAYDETECTION = 0x00000115;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_PARKINGDETECTION，类型：int） */
    int EVENT_IVS_PARKINGDETECTION = 0x00000116;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_FACERECOGNITION，类型：int） */
    int EVENT_IVS_FACERECOGNITION = 0x00000117;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_TRAFFIC_TOLLGATE，类型：int） */
    int EVENT_IVS_TRAFFIC_TOLLGATE = 0x00000120;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_DENSITYDETECTION，类型：int） */
    int EVENT_IVS_DENSITYDETECTION = 0x00000121;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_AUDIO_ABNORMALDETECTION，类型：int） */
    int EVENT_IVS_AUDIO_ABNORMALDETECTION = 0x00000126;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_TRAFFIC_THROW，类型：int） */
    int EVENT_IVS_TRAFFIC_THROW = 0x0000012E;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_CROSSLINEDETECTION_EX，类型：int） */
    int EVENT_IVS_CROSSLINEDETECTION_EX = 0x00000151;
    /** 告警类型、等级或原始报文（字段：EVENT_ALARM_VIDEOBLIND，类型：int） */
    int EVENT_ALARM_VIDEOBLIND = 0x00000153;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_OBJECTSTRUCTLIZE_PERSON，类型：int） */
    int EVENT_IVS_OBJECTSTRUCTLIZE_PERSON = 0x00000175;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_OBJECTSTRUCTLIZE_NONMOTOR，类型：int） */
    int EVENT_IVS_OBJECTSTRUCTLIZE_NONMOTOR = 0x00000176;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_TUMBLE_DETECTION，类型：int） */
    int EVENT_IVS_TUMBLE_DETECTION = 0x00000177;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_VEHICLEANALYSE，类型：int） */
    int EVENT_IVS_VEHICLEANALYSE = 0x00000202;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_HUMANTRAIT，类型：int） */
    int EVENT_IVS_HUMANTRAIT = 0x00000215;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_CROWDDETECTION，类型：int） */
    int EVENT_IVS_CROWDDETECTION = 0x0000022C;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_BANNER_DETECTION，类型：int） */
    int EVENT_IVS_BANNER_DETECTION = 0x0000023B;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_VEHICLEDETECT，类型：int） */
    int EVENT_IVS_VEHICLEDETECT = 0x0000023F;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_FIREWARNING，类型：int） */
    int EVENT_IVS_FIREWARNING = 0x00000245;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_SHOPPRESENCE，类型：int） */
    int EVENT_IVS_SHOPPRESENCE = 0x00000246;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_WASTEDUMPED，类型：int） */
    int EVENT_IVS_WASTEDUMPED = 0x00000247;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_SPILLEDMATERIAL_DETECTION，类型：int） */
    int EVENT_IVS_SPILLEDMATERIAL_DETECTION = 0x00000248;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_FLOWBUSINESS，类型：int） */
    int EVENT_IVS_FLOWBUSINESS = 0x0000024E;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_CITY_MOTORPARKING，类型：int） */
    int EVENT_IVS_CITY_MOTORPARKING = 0x0000024F;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_CITY_NONMOTORPARKING，类型：int） */
    int EVENT_IVS_CITY_NONMOTORPARKING = 0x00000250;
    /** 告警类型、等级或原始报文（字段：EVENT_IVS_VIDEOUNFOCUS_ALARM，类型：int） */
    int EVENT_IVS_VIDEOUNFOCUS_ALARM = 0x00000256;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_WATER_LEVEL_DETECTION，类型：int） */
    int EVENT_IVS_WATER_LEVEL_DETECTION = 0x0000025D;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_GARBAGE_EXPOSURE，类型：int） */
    int EVENT_IVS_GARBAGE_EXPOSURE = 0x0000025F;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_DUSTBIN_OVER_FLOW，类型：int） */
    int EVENT_IVS_DUSTBIN_OVER_FLOW = 0x00000260;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_DOOR_FRONT_DIRTY，类型：int） */
    int EVENT_IVS_DOOR_FRONT_DIRTY = 0x00000261;
    /** 告警类型、等级或原始报文（字段：EVENT_ALARM_SMARTMOTION_HUMAN，类型：int） */
    int EVENT_ALARM_SMARTMOTION_HUMAN = 0x00000279;
    /** 告警类型、等级或原始报文（字段：EVENT_ALARM_SMARTMOTION_VEHICLE，类型：int） */
    int EVENT_ALARM_SMARTMOTION_VEHICLE = 0x0000027A;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_DREGS_UNCOVERED，类型：int） */
    int EVENT_IVS_DREGS_UNCOVERED = 0x00000299;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_WATER_STAGE_MONITOR，类型：int） */
    int EVENT_IVS_WATER_STAGE_MONITOR = 0x0000030D;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_BREAK_RULE_BUILDING_DETECTION，类型：int） */
    int EVENT_IVS_BREAK_RULE_BUILDING_DETECTION = 0x0000030F;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_ROADOCCUPATION_BY_FOREIGNOBJECT，类型：int） */
    int EVENT_IVS_ROADOCCUPATION_BY_FOREIGNOBJECT = 0x0000033B;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_STREET_SUNCURE，类型：int） */
    int EVENT_IVS_STREET_SUNCURE = 0x00000347;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_OUTDOOR_ADVERTISEMENT，类型：int） */
    int EVENT_IVS_OUTDOOR_ADVERTISEMENT = 0x00000348;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_HUDDLE_MATERIAL，类型：int） */
    int EVENT_IVS_HUDDLE_MATERIAL = 0x00000349;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_OBJECT_PLACEMENT_DETECTION，类型：int） */
    int EVENT_IVS_OBJECT_PLACEMENT_DETECTION = 0x00000369;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_OBJECT_REMOVAL_DETECTION，类型：int） */
    int EVENT_IVS_OBJECT_REMOVAL_DETECTION = 0x0000036A;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_TRASH_WITHOUT_COVER_DETECTION，类型：int） */
    int EVENT_IVS_TRASH_WITHOUT_COVER_DETECTION = 0x00000373;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_CROWD_LEVEL_DETECTION，类型：int） */
    int EVENT_IVS_CROWD_LEVEL_DETECTION = 0x00000395;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_DUSTBIN_DETECTION，类型：int） */
    int EVENT_IVS_DUSTBIN_DETECTION = 0x00000397;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_OPEN_INTELLI，类型：int） */
    int EVENT_IVS_OPEN_INTELLI = 0x0000039D;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_ROAD_DAMAGE，类型：int） */
    int EVENT_IVS_ROAD_DAMAGE = 0x0000040E;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_WASTE_MIXED_INVEST，类型：int） */
    int EVENT_IVS_WASTE_MIXED_INVEST = 0x00000425;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_UNBROKEN_TRASHBAG，类型：int） */
    int EVENT_IVS_UNBROKEN_TRASHBAG = 0x00000426;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_PERSON_CARRY_TRASHBAG，类型：int） */
    int EVENT_IVS_PERSON_CARRY_TRASHBAG = 0x00000427;
    /** 原生 SDK 回调强引用（防 GC 回收）（字段：EVENT_IVS_GARBAGE_PLASTICBAG，类型：int） */
    int EVENT_IVS_GARBAGE_PLASTICBAG = 0x00000459;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_WATER_LOGGED_DETECTION，类型：int） */
    int EVENT_IVS_WATER_LOGGED_DETECTION = 0x0000046A;
    /** 事件类型或事件数据节点（字段：EVENT_IVS_ROAD_SURFACE_COLLAPSE，类型：int） */
    int EVENT_IVS_ROAD_SURFACE_COLLAPSE = 0x000004CA;

    // ======================== 基础类型 ========================

    class LLong extends IntegerType {
        /** 唯一标识符字段（字段：serialVersionUID，类型：long） */
        private static final long serialVersionUID = 1L;
        /** 尺寸、容量或缓冲字节大小（字段：SIZE，类型：int） */
        public static final int SIZE;

        static {
            /** 大华 NetSDK 协议字段 s（原生类型：int，严格对齐头文件顺序） */
            int s = Native.LONG_SIZE;
            String os = System.getProperty("os.name", "").toLowerCase();
            String arch = System.getProperty("os.arch", "").toLowerCase();
            if (arch.contains("64") || os.contains("mac")) {
                s = 8;
            }
            SIZE = s;
        }

        /**
         * 构造 LLong 实例并注入依赖或初始化状态。
         */
        public LLong() {
            this(0L);
        }

        /**
         * 构造 LLong 实例并注入依赖或初始化状态。
         * @param value 参数（long）
         */
        public LLong(long value) {
            super(SIZE, value);
        }
    }

    /** 承载 DahuaNetSdkLib 内部子结构 SdkStructure 的数据或回调契约（类）。 */
    class SdkStructure extends Structure {
        /**
         * 按 C 结构体真实声明顺序返回字段名列表以保障 JNA 内存布局对齐。
         * @return 处理结果（List<String>）
         */
        @Override
        protected List<String> getFieldOrder() {
            List<String> order = new ArrayList<>();
            for (Class<?> cls = getClass(); cls != null && !cls.equals(SdkStructure.class); cls = cls.getSuperclass()) {
                for (Field f : cls.getDeclaredFields()) {
                    int m = f.getModifiers();
                    if (Modifier.isStatic(m) || !Modifier.isPublic(m)) {
                        continue;
                    }
                    order.add(f.getName());
                }
            }
            return order;
        }

        /**
         * 返回结构体字段在原生内存布局中的字节偏移量。
         * @param name 参数（String）
         * @return 处理结果（int）
         */
        @Override
        public int fieldOffset(String name) {
            return super.fieldOffset(name);
        }
    }

    static String str(byte[] bytes) {
        if (bytes == null) {
            return "";
        }
        /** 数据长度或元素个数（字段：len，类型：int） */
        int len = 0;
        while (len < bytes.length && bytes[len] != 0) {
            len++;
        }
        return new String(bytes, 0, len, StandardCharsets.UTF_8).trim();
    }

    static void put(byte[] dst, String value) {
        if (dst == null) {
            return;
        }
        java.util.Arrays.fill(dst, (byte) 0);
        if (value == null || value.isEmpty()) {
            return;
        }
        byte[] src = value.getBytes(StandardCharsets.UTF_8);
        int len = Math.min(src.length, dst.length - 1);
        if (len > 0) {
            System.arraycopy(src, 0, dst, 0, len);
        }
    }

    // ======================== 加载器 ========================

    @Slf4j
    final class Loader {
        private static final String[] LINUX_DEPS = {
                "libcrypto.so",
                "libssl.so",
                "libImageAlg.so",
                "libStreamConvertor.so",
                "libavnetsdk.so",
                "libdhconfigsdk.so"
        };
        /** 大华 NetSDK 协议字段 LINUX_MAIN（原生类型：String，严格对齐头文件顺序） */
        private static final String LINUX_MAIN = "libdhnetsdk.so";

        /**
         * 构造 Loader 实例并注入依赖或初始化状态。
         */
        private Loader() {
        }

        /**
         * 从指定目录动态加载大华 NetSDK 本地动态库并前置 JNA 搜索路径。
         * @param libDir 参数（String）
         * @return 处理结果（static DahuaNetSdkLib）
         */
        public static DahuaNetSdkLib loadFrom(String libDir) {
            if (libDir == null || libDir.isBlank()) {
                throw new IllegalStateException("未配置 ai-camera.dahua.lib-dir");
            }
            Path dir = Paths.get(libDir).toAbsolutePath().normalize();
            if (!Files.isDirectory(dir)) {
                throw new IllegalStateException("大华 NetSDK 动态库目录不存在：" + dir);
            }
            String os = System.getProperty("os.name", "").toLowerCase();
            if (os.contains("win")) {
                Path winMain = dir.resolve("dhnetsdk.dll");
                if (!Files.isRegularFile(winMain)) {
                    throw new IllegalStateException("缺少 Windows 大华 NetSDK 主库：" + winMain);
                }
                prependJnaPath(dir);
                return Native.load(winMain.toString(), DahuaNetSdkLib.class);
            }
            Path mainLib = dir.resolve(LINUX_MAIN);
            if (!Files.isRegularFile(mainLib)) {
                throw new IllegalStateException("缺少 Linux64 大华 NetSDK 主库：" + mainLib);
            }
            boolean isLinux = os.contains("linux");
            prependJnaPath(dir);
            for (String dep : LINUX_DEPS) {
                Path p = dir.resolve(dep);
                if (!Files.isRegularFile(p)) {
                    if (isLinux) {
                        log.error("[大华NetSDK] 缺少 Linux64 依赖库：{}（请确认宿主机 /opt/dahua-lib/*.so 已同步并挂载）", p);
                    } else {
                        log.warn("[大华NetSDK] 缺少依赖库：{}", p);
                    }
                    continue;
                }
                try {
                    System.load(p.toString());
                    log.debug("[大华NetSDK] 已预加载 {}", p);
                } catch (UnsatisfiedLinkError ex) {
                    if (isLinux) {
                        log.error("[大华NetSDK] 预加载 Linux64 依赖库 {} 失败（请检查 {}/*.so 完整性与 LD_LIBRARY_PATH）：{}",
                                p, dir, ex.getMessage(), ex);
                    } else {
                        log.warn("[大华NetSDK] 预加载 {} 失败：{}", p, ex.getMessage());
                    }
                }
            }
            try {
                System.load(mainLib.toString());
            } catch (UnsatisfiedLinkError ex) {
                if (isLinux) {
                    log.error("[大华NetSDK] 加载 Linux64 主库 {} 失败（请检查 {}/*.so 及 LD_LIBRARY_PATH）：{}",
                            mainLib, dir, ex.getMessage(), ex);
                }
                throw ex;
            }
            return Native.load(mainLib.toString(), DahuaNetSdkLib.class);
        }

        /**
         * 将指定本地库目录前置写入 jna.library.path 系统属性。
         * @param dir 参数（Path）
         * @return 处理结果（static void）
         */
        private static void prependJnaPath(Path dir) {
            String p = dir.toString();
            String existing = System.getProperty("jna.library.path", "");
            if (existing.isBlank()) {
                System.setProperty("jna.library.path", p);
            } else if (!existing.contains(p)) {
                System.setProperty("jna.library.path", p + java.io.File.pathSeparator + existing);
            }
        }
    }

    // ======================== 回调函数签名 ========================

    interface fDisConnect extends Callback {
        /**
         * 执行 invoke 对应的业务逻辑与数据转换。
         * @param lLoginID 参数（LLong）
         * @param pchDVRIP 参数（String）
         * @param nDVRPort 参数（int）
         * @param dwUser 参数（Pointer）
         */
        void invoke(LLong lLoginID, String pchDVRIP, int nDVRPort, Pointer dwUser);
    }

    /** 承载 DahuaNetSdkLib 内部子结构 fHaveReConnect 的数据或回调契约（接口）。 */
    interface fHaveReConnect extends Callback {
        /**
         * 执行 invoke 对应的业务逻辑与数据转换。
         * @param lLoginID 参数（LLong）
         * @param pchDVRIP 参数（String）
         * @param nDVRPort 参数（int）
         * @param dwUser 参数（Pointer）
         */
        void invoke(LLong lLoginID, String pchDVRIP, int nDVRPort, Pointer dwUser);
    }

    /** 承载 DahuaNetSdkLib 内部子结构 fServiceCallBack 的数据或回调契约（接口）。 */
    interface fServiceCallBack extends Callback {
        /**
         * 执行 invoke 对应的业务逻辑与数据转换。
         * @param lHandle 参数（LLong）
         * @param pIp 参数（String）
         * @param wPort 参数（int）
         * @param lCommand 参数（int）
         * @param pParam 参数（Pointer）
         * @param dwParamLen 参数（int）
         * @param dwUserData 参数（Pointer）
         * @return 处理结果（int）
         */
        int invoke(LLong lHandle, String pIp, int wPort, int lCommand, Pointer pParam, int dwParamLen, Pointer dwUserData);
    }

    /** 承载 DahuaNetSdkLib 内部子结构 fAnalyzerDataCallBack 的数据或回调契约（接口）。 */
    interface fAnalyzerDataCallBack extends Callback {
        int invoke(LLong lAnalyzerHandle, int dwAlarmType, Pointer pAlarmInfo, Pointer pBuffer, int dwBufSize,
                   Pointer dwUser, int nSequence, Pointer reserved);
    }

    /** 承载 DahuaNetSdkLib 内部子结构 fMessCallBack 的数据或回调契约（接口）。 */
    interface fMessCallBack extends Callback {
        boolean invoke(int lCommand, LLong lLoginID, Pointer pStuEvent, int dwBufLen, String strDeviceIP,
                       NativeLong nDevicePort, Pointer dwUser);
    }

    /** 承载 DahuaNetSdkLib 内部子结构 fRealDataCallBackEx 的数据或回调契约（接口）。 */
    interface fRealDataCallBackEx extends Callback {
        /**
         * 执行 invoke 对应的业务逻辑与数据转换。
         * @param lRealHandle 参数（LLong）
         * @param dwDataType 参数（int）
         * @param pBuffer 参数（Pointer）
         * @param dwBufSize 参数（int）
         * @param param 参数（int）
         * @param dwUser 参数（Pointer）
         */
        void invoke(LLong lRealHandle, int dwDataType, Pointer pBuffer, int dwBufSize, int param, Pointer dwUser);
    }

    /** 承载 DahuaNetSdkLib 内部子结构 fRealDataCallBackEx2 的数据或回调契约（接口）。 */
    interface fRealDataCallBackEx2 extends Callback {
        /**
         * 执行 invoke 对应的业务逻辑与数据转换。
         * @param lRealHandle 参数（LLong）
         * @param dwDataType 参数（int）
         * @param pBuffer 参数（Pointer）
         * @param dwBufSize 参数（int）
         * @param param 参数（LLong）
         * @param dwUser 参数（Pointer）
         */
        void invoke(LLong lRealHandle, int dwDataType, Pointer pBuffer, int dwBufSize, LLong param, Pointer dwUser);
    }

    /** 承载 DahuaNetSdkLib 内部子结构 fDataCallBackEx 的数据或回调契约（接口）。 */
    interface fDataCallBackEx extends Callback {
        /**
         * 执行 invoke 对应的业务逻辑与数据转换。
         * @param lRealHandle 参数（LLong）
         * @param pDataCallBack 参数（Pointer）
         * @param dwUser 参数（Pointer）
         * @return 处理结果（int）
         */
        int invoke(LLong lRealHandle, Pointer pDataCallBack, Pointer dwUser);
    }

    /** 承载 DahuaNetSdkLib 内部子结构 fSnapRev 的数据或回调契约（接口）。 */
    interface fSnapRev extends Callback {
        /**
         * 执行 invoke 对应的业务逻辑与数据转换。
         * @param lLoginID 参数（LLong）
         * @param pBuf 参数（Pointer）
         * @param RevLen 参数（int）
         * @param EncodeType 参数（int）
         * @param CmdSerial 参数（int）
         * @param dwUser 参数（Pointer）
         */
        void invoke(LLong lLoginID, Pointer pBuf, int RevLen, int EncodeType, int CmdSerial, Pointer dwUser);
    }

    // ======================== 原生函数 ========================

    boolean CLIENT_SetSDKLocalCfg(int emCfgType, Pointer szInBuffer);

    /**
     * 执行 CLIENT_Init 对应的业务逻辑与数据转换。
     * @param cbDisConnect 参数（fDisConnect）
     * @param dwUser 参数（Pointer）
     * @return 处理结果（boolean）
     */
    boolean CLIENT_Init(fDisConnect cbDisConnect, Pointer dwUser);

    /**
     * 执行 CLIENT_Cleanup 对应的业务逻辑与数据转换。
     */
    void CLIENT_Cleanup();

    /**
     * 执行 CLIENT_SetAutoReconnect 对应的业务逻辑与数据转换。
     * @param cbAutoConnect 参数（fHaveReConnect）
     * @param dwUser 参数（Pointer）
     */
    void CLIENT_SetAutoReconnect(fHaveReConnect cbAutoConnect, Pointer dwUser);

    /**
     * 执行 CLIENT_SetNetworkParam 对应的业务逻辑与数据转换。
     * @param pNetParam 参数（NET_PARAM）
     */
    void CLIENT_SetNetworkParam(NET_PARAM pNetParam);

    /**
     * 执行 CLIENT_GetLastError 对应的业务逻辑与数据转换。
     * @return 处理结果（int）
     */
    int CLIENT_GetLastError();

    /**
     * 执行 CLIENT_ListenServer 对应的业务逻辑与数据转换。
     * @param ip 参数（String）
     * @param port 参数（int）
     * @param nTimeout 参数（int）
     * @param cbListen 参数（fServiceCallBack）
     * @param dwUserData 参数（Pointer）
     * @return 处理结果（LLong）
     */
    LLong CLIENT_ListenServer(String ip, int port, int nTimeout, fServiceCallBack cbListen, Pointer dwUserData);

    /**
     * 执行 CLIENT_StopListenServer 对应的业务逻辑与数据转换。
     * @param lServerHandle 参数（LLong）
     * @return 处理结果（boolean）
     */
    boolean CLIENT_StopListenServer(LLong lServerHandle);

    LLong CLIENT_LoginWithHighLevelSecurity(NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY pstInParam,
                                            NET_OUT_LOGIN_WITH_HIGHLEVEL_SECURITY pstOutParam);

    /**
     * 执行 CLIENT_Logout 对应的业务逻辑与数据转换。
     * @param lLoginID 参数（LLong）
     * @return 处理结果（boolean）
     */
    boolean CLIENT_Logout(LLong lLoginID);

    LLong CLIENT_RealLoadPictureEx(LLong lLoginID, int nChannelID, int dwAlarmType, int bNeedPicFile,
                                   fAnalyzerDataCallBack cbAnalyzerData, Pointer dwUser, Pointer reserved);

    /**
     * 执行 CLIENT_StopLoadPic 对应的业务逻辑与数据转换。
     * @param lAnalyzerHandle 参数（LLong）
     * @return 处理结果（boolean）
     */
    boolean CLIENT_StopLoadPic(LLong lAnalyzerHandle);

    /**
     * 执行 CLIENT_SetDVRMessCallBack 对应的业务逻辑与数据转换。
     * @param cbMessage 参数（fMessCallBack）
     * @param dwUser 参数（Pointer）
     */
    void CLIENT_SetDVRMessCallBack(fMessCallBack cbMessage, Pointer dwUser);

    /**
     * 执行 CLIENT_StartListenEx 对应的业务逻辑与数据转换。
     * @param lLoginID 参数（LLong）
     * @return 处理结果（boolean）
     */
    boolean CLIENT_StartListenEx(LLong lLoginID);

    /**
     * 执行 CLIENT_StopListen 对应的业务逻辑与数据转换。
     * @param lLoginID 参数（LLong）
     * @return 处理结果（boolean）
     */
    boolean CLIENT_StopListen(LLong lLoginID);

    /**
     * 执行 CLIENT_SetSnapRevCallBack 对应的业务逻辑与数据转换。
     * @param onSnapRevMessage 参数（fSnapRev）
     * @param dwUser 参数（Pointer）
     */
    void CLIENT_SetSnapRevCallBack(fSnapRev onSnapRevMessage, Pointer dwUser);

    /**
     * 执行 CLIENT_SnapPictureEx 对应的业务逻辑与数据转换。
     * @param lLoginID 参数（LLong）
     * @param par 参数（SNAP_PARAMS）
     * @param reserved 参数（IntByReference）
     * @return 处理结果（boolean）
     */
    int NET_PTZ_UP_CONTROL = 0;
    int NET_PTZ_DOWN_CONTROL = 1;
    int NET_PTZ_LEFT_CONTROL = 2;
    int NET_PTZ_RIGHT_CONTROL = 3;
    int NET_PTZ_ZOOM_ADD_CONTROL = 4;
    int NET_PTZ_ZOOM_DEC_CONTROL = 5;
    int NET_PTZ_FOCUS_ADD_CONTROL = 6;
    int NET_PTZ_FOCUS_DEC_CONTROL = 7;
    int NET_EXTPTZ_LEFTTOP = 0x20;
    int NET_EXTPTZ_RIGHTTOP = 0x21;
    int NET_EXTPTZ_LEFTDOWN = 0x22;
    int NET_EXTPTZ_RIGHTDOWN = 0x23;

    boolean CLIENT_DHPTZControlEx2(LLong lLoginID, int nChannelID, int dwPTZCommand,
                                   int lParam1, int lParam2, int lParam3, boolean dwStop, Pointer param);

    boolean CLIENT_SnapPictureEx(LLong lLoginID, SNAP_PARAMS par, IntByReference reserved);

    LLong CLIENT_RealPlayByDataType(LLong lLoginID, NET_IN_REALPLAY_BY_DATA_TYPE pstInParam,
                                    NET_OUT_REALPLAY_BY_DATA_TYPE pstOutParam, int dwWaitTime);

    /**
     * 执行 CLIENT_StopRealPlayEx 对应的业务逻辑与数据转换。
     * @param lRealHandle 参数（LLong）
     * @return 处理结果（boolean）
     */
    boolean CLIENT_StopRealPlayEx(LLong lRealHandle);

    // ======================== OpenSSL / 本地路径隔离结构体 ========================

    class NET_CONFIG_OPENSSL_INFO extends SdkStructure {
        /** 大华 NetSDK 协议字段 szSsleay（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szSsleay = new byte[MAX_PATH];
        /** 大华 NetSDK 协议字段 szLibeay（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szLibeay = new byte[MAX_PATH];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[504];
    }

    /** 大华 NetSDK 原生结构体 NET_CONFIG_STREAMCONVERTOR_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_CONFIG_STREAMCONVERTOR_INFO extends SdkStructure {
        /** 实时流名称或流地址（字段：szStreamConvertor，类型：byte[]） */
        public byte[] szStreamConvertor = new byte[MAX_PATH];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[764];
    }

    /** 大华 NetSDK 原生结构体 NET_CONFIG_AVNETSDK_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_CONFIG_AVNETSDK_INFO extends SdkStructure {
        /** 大华 NetSDK 协议字段 szAvnetsdk（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szAvnetsdk = new byte[MAX_PATH];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[764];
    }

    // ======================== 连接 / 登录 / 实时流结构体 ========================

    class NET_PARAM extends SdkStructure {
        /** 时间戳或时间格式化值（字段：nWaittime，类型：int） */
        public int nWaittime;
        /** 时间戳或时间格式化值（字段：nConnectTime，类型：int） */
        public int nConnectTime;
        /** 大华 NetSDK 协议字段 nConnectTryNum（原生类型：int，严格对齐头文件顺序） */
        public int nConnectTryNum;
        /** 时间戳或时间格式化值（字段：nSubConnectSpaceTime，类型：int） */
        public int nSubConnectSpaceTime;
        /** 车辆识别码（VIN）（字段：nGetDevInfoTime，类型：int） */
        public int nGetDevInfoTime;
        /** 尺寸、容量或缓冲字节大小（字段：nConnectBufSize，类型：int） */
        public int nConnectBufSize;
        /** 时间戳或时间格式化值（字段：nGetConnInfoTime，类型：int） */
        public int nGetConnInfoTime;
        /** 时间戳或时间格式化值（字段：nSearchRecordTime，类型：int） */
        public int nSearchRecordTime;
        /** 时间戳或时间格式化值（字段：nsubDisconnetTime，类型：int） */
        public int nsubDisconnetTime;
        /** 类型编码或枚举值（字段：byNetType，类型：byte） */
        public byte byNetType;
        /** 尺寸、容量或缓冲字节大小（字段：byPlaybackBufSize，类型：byte） */
        public byte byPlaybackBufSize;
        /** 时间戳或时间格式化值（字段：bDetectDisconnTime，类型：byte） */
        public byte bDetectDisconnTime;
        /** 周期执行或轮询时间间隔（字段：bKeepLifeInterval，类型：byte） */
        public byte bKeepLifeInterval;
        /** 尺寸、容量或缓冲字节大小（字段：nPicBufSize，类型：int） */
        public int nPicBufSize;
        /** 时间戳或时间格式化值（字段：wBSIDLowPowerSubDisconnTime，类型：short） */
        public short wBSIDLowPowerSubDisconnTime;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[2];
    }

    /** 大华 NetSDK 原生结构体 NET_DEVICEINFO_Ex（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_DEVICEINFO_Ex extends SdkStructure {
        /** 大华 NetSDK 协议字段 sSerialNumber（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] sSerialNumber = new byte[NET_SERIALNO_LEN];
        /** 网络监听或连接端口号（字段：byAlarmInPortNum，类型：int） */
        public int byAlarmInPortNum;
        /** 网络监听或连接端口号（字段：byAlarmOutPortNum，类型：int） */
        public int byAlarmOutPortNum;
        /** 大华 NetSDK 协议字段 byDiskNum（原生类型：int，严格对齐头文件顺序） */
        public int byDiskNum;
        /** 类型编码或枚举值（字段：byDVRType，类型：int） */
        public int byDVRType;
        /** 大华 NetSDK 协议字段 byChanNum（原生类型：int，严格对齐头文件顺序） */
        public int byChanNum;
        /** 时间戳或时间格式化值（字段：byLimitLoginTime，类型：byte） */
        public byte byLimitLoginTime;
        /** 时间戳或时间格式化值（字段：byLeftLogTimes，类型：byte） */
        public byte byLeftLogTimes;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[2];
        /** 并发同步锁对象（字段：byLockLeftTime，类型：int） */
        public int byLockLeftTime;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：Reserved，类型：byte[]） */
        public byte[] Reserved = new byte[4];
        /** 网络监听或连接端口号（字段：nNTlsPort，类型：int） */
        public int nNTlsPort;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：Reserved2，类型：byte[]） */
        public byte[] Reserved2 = new byte[16];
    }

    /** 大华 NetSDK 原生结构体 NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY extends SdkStructure {
        /** 尺寸、容量或缓冲字节大小（字段：dwSize，类型：int） */
        public int dwSize;
        /** 大华 NetSDK 协议字段 szIP（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szIP = new byte[64];
        /** 网络监听或连接端口号（字段：nPort，类型：int） */
        public int nPort;
        /** 名称或展示标签（字段：szUserName，类型：byte[]） */
        public byte[] szUserName = new byte[64];
        /** 认证口令或摘要配置字段（字段：szPassword，类型：byte[]） */
        public byte[] szPassword = new byte[64];
        /** 以毫秒为单位的时间参数（字段：emSpecCap，类型：int） */
        public int emSpecCap;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[4];
        /** 大华 NetSDK 协议字段 pCapParam（原生类型：Pointer，严格对齐头文件顺序） */
        public Pointer pCapParam;
        /** 大华 NetSDK 协议字段 emTLSCap（原生类型：int，严格对齐头文件顺序） */
        public int emTLSCap;
        /** 大华 NetSDK 协议字段 szLocalIP（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szLocalIP = new byte[64];
        /** 底层通信客户端实例（字段：nClientType，类型：int） */
        public int nClientType;
        /** 大华 NetSDK 协议字段 nSpecEx（原生类型：int，严格对齐头文件顺序） */
        public int nSpecEx;
        /** 大华 NetSDK 协议字段 nVendor（原生类型：int，严格对齐头文件顺序） */
        public int nVendor;

        /**
         * 构造 NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY 实例并注入依赖或初始化状态。
         */
        public NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY() {
            this.dwSize = this.size();
        }
    }

    /** 大华 NetSDK 原生结构体 NET_OUT_LOGIN_WITH_HIGHLEVEL_SECURITY（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_OUT_LOGIN_WITH_HIGHLEVEL_SECURITY extends SdkStructure {
        /** 尺寸、容量或缓冲字节大小（字段：dwSize，类型：int） */
        public int dwSize;
        public NET_DEVICEINFO_Ex stuDeviceInfo = new NET_DEVICEINFO_Ex();
        /** 最近一次异常错误摘要（字段：nError，类型：int） */
        public int nError;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[132];

        /**
         * 构造 NET_OUT_LOGIN_WITH_HIGHLEVEL_SECURITY 实例并注入依赖或初始化状态。
         */
        public NET_OUT_LOGIN_WITH_HIGHLEVEL_SECURITY() {
            this.dwSize = this.size();
        }
    }

    /** 大华 NetSDK 原生结构体 NET_IN_REALPLAY_BY_DATA_TYPE（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_IN_REALPLAY_BY_DATA_TYPE extends SdkStructure {
        /** 尺寸、容量或缓冲字节大小（字段：dwSize，类型：int） */
        public int dwSize;
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 hWnd（原生类型：Pointer，严格对齐头文件顺序） */
        public Pointer hWnd;
        /** 类型编码或枚举值（字段：rType，类型：int） */
        public int rType;
        /** 原生 SDK 回调强引用（防 GC 回收）（字段：cbRealData，类型：fRealDataCallBackEx） */
        public fRealDataCallBackEx cbRealData;
        /** 类型编码或枚举值（字段：emDataType，类型：int） */
        public int emDataType;
        /** 大华 NetSDK 协议字段 dwUser（原生类型：Pointer，严格对齐头文件顺序） */
        public Pointer dwUser;
        /** 数据长度或元素个数（字段：szSaveFileName，类型：String） */
        public String szSaveFileName;
        /** 原生 SDK 回调强引用（防 GC 回收）（字段：cbRealDataEx，类型：fRealDataCallBackEx2） */
        public fRealDataCallBackEx2 cbRealDataEx;
        /** 类型编码或枚举值（字段：emAudioType，类型：int） */
        public int emAudioType;
        /** 原生 SDK 回调强引用（防 GC 回收）（字段：cbRealDataEx2，类型：fDataCallBackEx） */
        public fDataCallBackEx cbRealDataEx2;
        /** 类型编码或枚举值（字段：nMP4Type，类型：int） */
        public int nMP4Type;

        /**
         * 构造 NET_IN_REALPLAY_BY_DATA_TYPE 实例并注入依赖或初始化状态。
         */
        public NET_IN_REALPLAY_BY_DATA_TYPE() {
            this.dwSize = this.size();
        }
    }

    /** 大华 NetSDK 原生结构体 NET_OUT_REALPLAY_BY_DATA_TYPE（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_OUT_REALPLAY_BY_DATA_TYPE extends SdkStructure {
        /** 尺寸、容量或缓冲字节大小（字段：dwSize，类型：int） */
        public int dwSize;

        /**
         * 构造 NET_OUT_REALPLAY_BY_DATA_TYPE 实例并注入依赖或初始化状态。
         */
        public NET_OUT_REALPLAY_BY_DATA_TYPE() {
            this.dwSize = this.size();
        }
    }

    /** 承载 DahuaNetSdkLib 内部子结构 SNAP_PARAMS 的数据或回调契约（类）。 */
    class SNAP_PARAMS extends SdkStructure {
        /** 视频通道编号或通道信息（字段：Channel，类型：int） */
        public int Channel;
        /** 大华 NetSDK 协议字段 Quality（原生类型：int，严格对齐头文件顺序） */
        public int Quality;
        /** 尺寸、容量或缓冲字节大小（字段：ImageSize，类型：int） */
        public int ImageSize;
        /** 运行或工作模式标识（字段：mode，类型：int） */
        public int mode;
        /** 设备序列号（SN）（字段：InterSnap，类型：int） */
        public int InterSnap;
        /** 大华 NetSDK 协议字段 CmdSerial（原生类型：int，严格对齐头文件顺序） */
        public int CmdSerial;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：Reserved，类型：int[]） */
        public int[] Reserved = new int[4];
    }

    // ======================== 公共子结构体 ========================

    class NET_RECT extends SdkStructure {
        /** 大华 NetSDK 协议字段 left（原生类型：int，严格对齐头文件顺序） */
        public int left;
        /** 大华 NetSDK 协议字段 top（原生类型：int，严格对齐头文件顺序） */
        public int top;
        /** 大华 NetSDK 协议字段 right（原生类型：int，严格对齐头文件顺序） */
        public int right;
        /** 大华 NetSDK 协议字段 bottom（原生类型：int，严格对齐头文件顺序） */
        public int bottom;
    }

    /** 大华 NetSDK 原生结构体 DH_RECT（字段顺序严格对应 C 头文件布局）（类）。 */
    class DH_RECT extends SdkStructure {
        public NativeLong left = new NativeLong();
        public NativeLong top = new NativeLong();
        public NativeLong right = new NativeLong();
        public NativeLong bottom = new NativeLong();
    }

    /** 大华 NetSDK 原生结构体 NET_POINT（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_POINT extends SdkStructure {
        /** 大华 NetSDK 协议字段 nx（原生类型：short，严格对齐头文件顺序） */
        public short nx;
        /** 大华 NetSDK 协议字段 ny（原生类型：short，严格对齐头文件顺序） */
        public short ny;
    }

    /** 大华 NetSDK 原生结构体 DH_POINT（字段顺序严格对应 C 头文件布局）（类）。 */
    class DH_POINT extends SdkStructure {
        /** 大华 NetSDK 协议字段 nx（原生类型：short，严格对齐头文件顺序） */
        public short nx;
        /** 大华 NetSDK 协议字段 ny（原生类型：short，严格对齐头文件顺序） */
        public short ny;
    }

    /** 大华 NetSDK 原生结构体 NET_POINT_EX（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_POINT_EX extends SdkStructure {
        /** 大华 NetSDK 协议字段 nx（原生类型：short，严格对齐头文件顺序） */
        public short nx;
        /** 大华 NetSDK 协议字段 ny（原生类型：short，严格对齐头文件顺序） */
        public short ny;
    }

    /** 大华 NetSDK 原生结构体 NET_TIME（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_TIME extends SdkStructure {
        /** 大华 NetSDK 协议字段 dwYear（原生类型：int，严格对齐头文件顺序） */
        public int dwYear;
        /** 大华 NetSDK 协议字段 dwMonth（原生类型：int，严格对齐头文件顺序） */
        public int dwMonth;
        /** 大华 NetSDK 协议字段 dwDay（原生类型：int，严格对齐头文件顺序） */
        public int dwDay;
        /** 大华 NetSDK 协议字段 dwHour（原生类型：int，严格对齐头文件顺序） */
        public int dwHour;
        /** 大华 NetSDK 协议字段 dwMinute（原生类型：int，严格对齐头文件顺序） */
        public int dwMinute;
        /** 大华 NetSDK 协议字段 dwSecond（原生类型：int，严格对齐头文件顺序） */
        public int dwSecond;
    }

    /** 大华 NetSDK 原生结构体 NET_TIME_EX（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_TIME_EX extends SdkStructure {
        /** 大华 NetSDK 协议字段 dwYear（原生类型：int，严格对齐头文件顺序） */
        public int dwYear;
        /** 大华 NetSDK 协议字段 dwMonth（原生类型：int，严格对齐头文件顺序） */
        public int dwMonth;
        /** 大华 NetSDK 协议字段 dwDay（原生类型：int，严格对齐头文件顺序） */
        public int dwDay;
        /** 大华 NetSDK 协议字段 dwHour（原生类型：int，严格对齐头文件顺序） */
        public int dwHour;
        /** 大华 NetSDK 协议字段 dwMinute（原生类型：int，严格对齐头文件顺序） */
        public int dwMinute;
        /** 大华 NetSDK 协议字段 dwSecond（原生类型：int，严格对齐头文件顺序） */
        public int dwSecond;
        /** 以毫秒为单位的时间阈值参数（字段：dwMillisecond，类型：int） */
        public int dwMillisecond;
        /** 大华 NetSDK 协议字段 dwUTC（原生类型：int，严格对齐头文件顺序） */
        public int dwUTC;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：dwReserved，类型：int[]） */
        public int[] dwReserved = new int[1];
    }

    /** 大华 NetSDK 原生结构体 NET_TIME_EX2（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_TIME_EX2 extends SdkStructure {
        /** 大华 NetSDK 协议字段 dwYear（原生类型：int，严格对齐头文件顺序） */
        public int dwYear;
        /** 大华 NetSDK 协议字段 dwMonth（原生类型：int，严格对齐头文件顺序） */
        public int dwMonth;
        /** 大华 NetSDK 协议字段 dwDay（原生类型：int，严格对齐头文件顺序） */
        public int dwDay;
        /** 大华 NetSDK 协议字段 dwHour（原生类型：int，严格对齐头文件顺序） */
        public int dwHour;
        /** 大华 NetSDK 协议字段 dwMinute（原生类型：int，严格对齐头文件顺序） */
        public int dwMinute;
        /** 大华 NetSDK 协议字段 dwSecond（原生类型：int，严格对齐头文件顺序） */
        public int dwSecond;
        /** 以毫秒为单位的时间阈值参数（字段：dwMillisecond，类型：int） */
        public int dwMillisecond;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：dwReserved，类型：int[]） */
        public int[] dwReserved = new int[1];
        public LLong dwUTC = new LLong();
    }

    /** 大华 NetSDK 原生结构体 NET_PIC_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_PIC_INFO extends SdkStructure {
        /** 偏移量或时钟偏差值（字段：dwOffSet，类型：int） */
        public int dwOffSet;
        /** 数据长度或元素个数（字段：dwFileLenth，类型：int） */
        public int dwFileLenth;
        /** 唯一标识符字段（字段：wWidth，类型：short） */
        public short wWidth;
        /** 大华 NetSDK 协议字段 wHeight（原生类型：short，严格对齐头文件顺序） */
        public short wHeight;
        /** 文件路径或接口路径（字段：pszFilePath，类型：Pointer） */
        public Pointer pszFilePath;
        /** 大华 NetSDK 协议字段 bIsDetected（原生类型：byte，严格对齐头文件顺序） */
        public byte bIsDetected;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[2];
        /** 评分或置信度数值（字段：byQulityScore，类型：byte） */
        public byte byQulityScore;
        /** 数据长度或元素个数（字段：nFilePathLen，类型：int） */
        public int nFilePathLen;
        public NET_POINT stuPoint = new NET_POINT();
        /** 大华 NetSDK 协议字段 nIndexInData（原生类型：int，严格对齐头文件顺序） */
        public int nIndexInData;
    }

    /** 大华 NetSDK 原生结构体 NET_EVENT_FILE_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_EVENT_FILE_INFO extends SdkStructure {
        /** 累计计数或数量统计（字段：bCount，类型：byte） */
        public byte bCount;
        /** 大华 NetSDK 协议字段 bIndex（原生类型：byte，严格对齐头文件顺序） */
        public byte bIndex;
        /** 文件对象或文件名（字段：bFileTag，类型：byte） */
        public byte bFileTag;
        /** 类型编码或枚举值（字段：bFileType，类型：byte） */
        public byte bFileType;
        public NET_TIME_EX stuFileTime = new NET_TIME_EX();
        /** 唯一标识符字段（字段：nGroupId，类型：int） */
        public int nGroupId;
    }

    /** 承载 DahuaNetSdkLib 内部子结构 EVENT_INTELLI_COMM_INFO 的数据或回调契约（类）。 */
    class EVENT_INTELLI_COMM_INFO extends SdkStructure {
        /** 类型编码或枚举值（字段：emClassType，类型：int） */
        public int emClassType;
        /** 唯一标识符字段（字段：nPresetID，类型：int） */
        public int nPresetID;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[124];
    }

    /** 大华 NetSDK 原生结构体 NET_EXTENSION_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_EXTENSION_INFO extends SdkStructure {
        /** 事件类型或事件数据节点（字段：szEventID，类型：byte[]） */
        public byte[] szEventID = new byte[MAX_EVENT_ID_LEN];
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[80];
    }

    /** 大华 NetSDK 原生结构体 NET_PRESET_POSITION（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_PRESET_POSITION extends SdkStructure {
        /** 大华 NetSDK 协议字段 nHorizontal（原生类型：int，严格对齐头文件顺序） */
        public int nHorizontal;
        /** 大华 NetSDK 协议字段 nVertical（原生类型：int，严格对齐头文件顺序） */
        public int nVertical;
        /** 大华 NetSDK 协议字段 nMagnification（原生类型：int，严格对齐头文件顺序） */
        public int nMagnification;
    }

    /** 大华 NetSDK 原生结构体 NET_RESOLUTION_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_RESOLUTION_INFO extends SdkStructure {
        /** 设备序列号（SN）（字段：snWidth，类型：short） */
        public short snWidth;
        /** 设备序列号（SN）（字段：snHight，类型：short） */
        public short snHight;
    }

    /** 大华 NetSDK 原生结构体 NET_POSTION（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_POSTION extends SdkStructure {
        /** 大华 NetSDK 协议字段 nHorizontalCoordinate（原生类型：int，严格对齐头文件顺序） */
        public int nHorizontalCoordinate;
        /** 大华 NetSDK 协议字段 nVerticalCoordinate（原生类型：int，严格对齐头文件顺序） */
        public int nVerticalCoordinate;
        /** 大华 NetSDK 协议字段 nMagnification（原生类型：int，严格对齐头文件顺序） */
        public int nMagnification;
    }

    /** 承载 DahuaNetSdkLib 内部子结构 PTZ_NORMALIZED_POSITION_UNIT 的数据或回调契约（类）。 */
    class PTZ_NORMALIZED_POSITION_UNIT extends SdkStructure {
        /** 大华 NetSDK 协议字段 dbPositionX（原生类型：double，严格对齐头文件顺序） */
        public double dbPositionX;
        /** 大华 NetSDK 协议字段 dbPositionY（原生类型：double，严格对齐头文件顺序） */
        public double dbPositionY;
        /** 大华 NetSDK 协议字段 dbZoom（原生类型：double，严格对齐头文件顺序） */
        public double dbZoom;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：szReserved，类型：byte[]） */
        public byte[] szReserved = new byte[32];
    }

    /** 承载 DahuaNetSdkLib 内部子结构 PTZ_SPACE_UNIT 的数据或回调契约（类）。 */
    class PTZ_SPACE_UNIT extends SdkStructure {
        /** 大华 NetSDK 协议字段 nPositionX（原生类型：int，严格对齐头文件顺序） */
        public int nPositionX;
        /** 大华 NetSDK 协议字段 nPositionY（原生类型：int，严格对齐头文件顺序） */
        public int nPositionY;
        /** 大华 NetSDK 协议字段 nZoom（原生类型：int，严格对齐头文件顺序） */
        public int nZoom;
        /** 大华 NetSDK 协议字段 szReserve（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szReserve = new byte[32];
    }

    /** 大华 NetSDK 原生结构体 NET_POLY_POINTS（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_POLY_POINTS extends SdkStructure {
        /** 大华 NetSDK 协议字段 nPointNum（原生类型：int，严格对齐头文件顺序） */
        public int nPointNum;
        /** 大华 NetSDK 协议字段 stuPoints（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] stuPoints = new NET_POINT[NET_MAX_DETECT_REGION_NUM];

        /**
         * 构造 NET_POLY_POINTS 实例并注入依赖或初始化状态。
         */
        public NET_POLY_POINTS() {
            for (int i = 0; i < stuPoints.length; i++) {
                stuPoints[i] = new NET_POINT();
            }
        }
    }

    /** 大华 NetSDK 原生结构体 NET_CUSTOM_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_CUSTOM_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nCargoChannelNum，类型：int） */
        public int nCargoChannelNum;
        /** 大华 NetSDK 协议字段 fCoverageRate（原生类型：float[]，严格对齐头文件顺序） */
        public float[] fCoverageRate = new float[MAX_CARGO_CHANNEL_NUM];
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[40];
    }

    /** 承载 DahuaNetSdkLib 内部子结构 SCENE_IMAGE_INFO 的数据或回调契约（类）。 */
    class SCENE_IMAGE_INFO extends SdkStructure {
        /** 偏移量或时钟偏差值（字段：nOffSet，类型：int） */
        public int nOffSet;
        /** 数据长度或元素个数（字段：nLength，类型：int） */
        public int nLength;
        /** 唯一标识符字段（字段：nWidth，类型：int） */
        public int nWidth;
        /** 大华 NetSDK 协议字段 nHeight（原生类型：int，严格对齐头文件顺序） */
        public int nHeight;
        /** 大华 NetSDK 协议字段 nIndexInData（原生类型：int，严格对齐头文件顺序） */
        public int nIndexInData;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[52];
    }

    /** 承载 DahuaNetSdkLib 内部子结构 SCENE_IMAGE_INFO_EX 的数据或回调契约（类）。 */
    class SCENE_IMAGE_INFO_EX extends SdkStructure {
        /** 偏移量或时钟偏差值（字段：nOffSet，类型：int） */
        public int nOffSet;
        /** 数据长度或元素个数（字段：nLength，类型：int） */
        public int nLength;
        /** 唯一标识符字段（字段：nWidth，类型：int） */
        public int nWidth;
        /** 大华 NetSDK 协议字段 nHeight（原生类型：int，严格对齐头文件顺序） */
        public int nHeight;
        /** 文件路径或接口路径（字段：szFilePath，类型：byte[]） */
        public byte[] szFilePath = new byte[260];
        /** 大华 NetSDK 协议字段 nIndexInData（原生类型：int，严格对齐头文件顺序） */
        public int nIndexInData;
        /** 唯一标识符字段（字段：szImageID，类型：byte[]） */
        public byte[] szImageID = new byte[42];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：szReserved，类型：byte[]） */
        public byte[] szReserved = new byte[6];
        public NET_TIME_EX SnapTime = new NET_TIME_EX();
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[424];
    }

    /** 大华 NetSDK 原生结构体 NET_IMAGE_INFO_EX2（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_IMAGE_INFO_EX2 extends SdkStructure {
        /** 类型编码或枚举值（字段：emType，类型：int） */
        public int emType;
        /** 偏移量或时钟偏差值（字段：nOffset，类型：int） */
        public int nOffset;
        /** 数据长度或元素个数（字段：nLength，类型：int） */
        public int nLength;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserverd，类型：byte[]） */
        public byte[] byReserverd = new byte[4];
        /** 文件路径或接口路径（字段：szPath，类型：byte[]） */
        public byte[] szPath = new byte[256];
    }

    /** 大华 NetSDK 原生结构体 NET_IMAGE_INFO_EX3（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_IMAGE_INFO_EX3 extends SdkStructure {
        /** 类型编码或枚举值（字段：emType，类型：int） */
        public int emType;
        /** 偏移量或时钟偏差值（字段：nOffset，类型：int） */
        public int nOffset;
        /** 数据长度或元素个数（字段：nLength，类型：int） */
        public int nLength;
        /** 大华 NetSDK 协议字段 nEncryptFlag（原生类型：int，严格对齐头文件顺序） */
        public int nEncryptFlag;
        /** 文件路径或接口路径（字段：szPath，类型：byte[]） */
        public byte[] szPath = new byte[256];
        /** 大华 NetSDK 协议字段 szEncryptKey（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szEncryptKey = new byte[128];
        /** 大华 NetSDK 协议字段 szEncryptLKey（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szEncryptLKey = new byte[256];
        /** 唯一标识符字段（字段：nWidth，类型：int） */
        public int nWidth;
        /** 大华 NetSDK 协议字段 nHeight（原生类型：int，严格对齐头文件顺序） */
        public int nHeight;
        /** 文件路径或接口路径（字段：szUploadFilePath，类型：byte[]） */
        public byte[] szUploadFilePath = new byte[260];
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserverd2，类型：byte[]） */
        public byte[] byReserverd2 = new byte[500];
    }

    /** 大华 NetSDK 原生结构体 NET_EVENT_INFO_EXTEND（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_EVENT_INFO_EXTEND extends SdkStructure {
        /** 大华 NetSDK 协议字段 bRealUTC（原生类型：int，严格对齐头文件顺序） */
        public int bRealUTC;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[4];
        public NET_TIME_EX stuRealUTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：bIsEventsTypeValid，类型：int） */
        public int bIsEventsTypeValid;
        /** 事件类型或事件数据节点（字段：szEventsType，类型：int） */
        public int szEventsType;
        /** 大华 NetSDK 协议字段 nTransfer（原生类型：int，严格对齐头文件顺序） */
        public int nTransfer;
        public NET_TIME_EX2 stuRealUTCEx = new NET_TIME_EX2();
        public NET_TIME_EX2 stuUTCex = new NET_TIME_EX2();
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：szReserved，类型：byte[]） */
        public byte[] szReserved = new byte[928];
    }

    /** 大华 NetSDK 原生结构体 NET_GPS_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_GPS_INFO extends SdkStructure {
        /** 经度坐标（字段：nLongitude，类型：int） */
        public int nLongitude;
        /** 纬度坐标（字段：nLatidude，类型：int） */
        public int nLatidude;
        /** 高度或海拔值（字段：dbAltitude，类型：double） */
        public double dbAltitude;
        /** 运行速度值（字段：dbSpeed，类型：double） */
        public double dbSpeed;
        /** 大华 NetSDK 协议字段 dbBearing（原生类型：double，严格对齐头文件顺序） */
        public double dbBearing;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[8];

        /**
         * 覆写 JNA 原生内存对齐策略以匹配大华 Linux64 SDK ABI。
         * @param type 参数（Class<?>）
         * @param value 参数（Object）
         * @param isFirstElement 参数（boolean）
         * @return 处理结果（int）
         */
        @Override
        protected int getNativeAlignment(Class<?> type, Object value, boolean isFirstElement) {
            int alignment = super.getNativeAlignment(type, value, isFirstElement);
            return Math.min(4, alignment);
        }
    }

    /** 大华 NetSDK 原生结构体 NET_GPS_STATUS_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_GPS_STATUS_INFO extends SdkStructure {
        public NET_TIME revTime = new NET_TIME();
        /** 大华 NetSDK 协议字段 DvrSerial（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] DvrSerial = new byte[50];
        /** 大华 NetSDK 协议字段 byRserved1（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] byRserved1 = new byte[6];
        /** 经度坐标（字段：longitude，类型：double） */
        public double longitude;
        /** 纬度坐标（字段：latidude，类型：double） */
        public double latidude;
        /** 大华 NetSDK 协议字段 height（原生类型：double，严格对齐头文件顺序） */
        public double height;
        /** 大华 NetSDK 协议字段 angle（原生类型：double，严格对齐头文件顺序） */
        public double angle;
        /** 运行速度值（字段：speed，类型：double） */
        public double speed;
        /** 累计计数或数量统计（字段：starCount，类型：short） */
        public short starCount;
        /** 大华 NetSDK 协议字段 byRserved2（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] byRserved2 = new byte[2];
        /** 当前状态机值或运行时状态（字段：antennaState，类型：int） */
        public int antennaState;
        /** 当前状态机值或运行时状态（字段：orientationState，类型：int） */
        public int orientationState;
        /** 大华 NetSDK 协议字段 workStae（原生类型：int，严格对齐头文件顺序） */
        public int workStae;
        /** 累计计数或数量统计（字段：nAlarmCount，类型：int） */
        public int nAlarmCount;
        /** 以毫秒为单位的时间参数（字段：nAlarmState，类型：int[]） */
        public int[] nAlarmState = new int[128];
        /** 大华 NetSDK 协议字段 bOffline（原生类型：byte，严格对齐头文件顺序） */
        public byte bOffline;
        /** 设备序列号（SN）（字段：bSNR，类型：byte） */
        public byte bSNR;
        /** 大华 NetSDK 协议字段 byRserved3（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] byRserved3 = new byte[2];
        /** 大华 NetSDK 协议字段 emDateSource（原生类型：int，严格对齐头文件顺序） */
        public int emDateSource;
        /** 通信信号强度（字段：nSignalStrength，类型：int） */
        public int nSignalStrength;
        /** 大华 NetSDK 协议字段 fHdop（原生类型：float，严格对齐头文件顺序） */
        public float fHdop;
        /** 大华 NetSDK 协议字段 fPdop（原生类型：float，严格对齐头文件顺序） */
        public float fPdop;
        /** 大华 NetSDK 协议字段 nMileage（原生类型：int，严格对齐头文件顺序） */
        public int nMileage;
        /** 大华 NetSDK 协议字段 byRserved（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] byRserved = new byte[96];
    }

    /** 大华 NetSDK 原生结构体 NET_MSG_OBJECT（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_MSG_OBJECT extends SdkStructure {
        /** 唯一标识符字段（字段：nObjectID，类型：int） */
        public int nObjectID;
        /** 类型编码或枚举值（字段：szObjectType，类型：byte[]） */
        public byte[] szObjectType = new byte[128];
        /** 识别置信度分数（字段：nConfidence，类型：int） */
        public int nConfidence;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        public DH_RECT BoundingBox = new DH_RECT();
        public NET_POINT Center = new NET_POINT();
        /** 大华 NetSDK 协议字段 nPolygonNum（原生类型：int，严格对齐头文件顺序） */
        public int nPolygonNum;
        /** 大华 NetSDK 协议字段 Contour（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] Contour = new NET_POINT[NET_MAX_POLYGON_NUM];
        /** 颜色编码属性（字段：rgbaMainColor，类型：int） */
        public int rgbaMainColor;
        /** 大华 NetSDK 协议字段 szText（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szText = new byte[128];
        /** 类型编码或枚举值（字段：szObjectSubType，类型：byte[]） */
        public byte[] szObjectSubType = new byte[62];
        /** 颜色编码属性（字段：wColorLogoIndex，类型：short） */
        public short wColorLogoIndex;
        /** 大华 NetSDK 协议字段 wSubBrand（原生类型：short，严格对齐头文件顺序） */
        public short wSubBrand;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved1，类型：byte） */
        public byte byReserved1;
        /** 抓拍图片缓冲或配置（字段：bPicEnble，类型：byte） */
        public byte bPicEnble;
        public NET_PIC_INFO stPicInfo = new NET_PIC_INFO();
        /** 大华 NetSDK 协议字段 bShotFrame（原生类型：byte，严格对齐头文件顺序） */
        public byte bShotFrame;
        /** 颜色编码属性（字段：bColor，类型：byte） */
        public byte bColor;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved2，类型：byte） */
        public byte byReserved2;
        /** 时间戳或时间格式化值（字段：byTimeType，类型：byte） */
        public byte byTimeType;
        public NET_TIME_EX stuCurrentTime = new NET_TIME_EX();
        public NET_TIME_EX stuStartTime = new NET_TIME_EX();
        public NET_TIME_EX stuEndTime = new NET_TIME_EX();
        public DH_RECT stuOriginalBoundingBox = new DH_RECT();
        public DH_RECT stuSignBoundingBox = new DH_RECT();
        /** 大华 NetSDK 协议字段 dwCurrentSequence（原生类型：int，严格对齐头文件顺序） */
        public int dwCurrentSequence;
        /** 大华 NetSDK 协议字段 dwBeginSequence（原生类型：int，严格对齐头文件顺序） */
        public int dwBeginSequence;
        /** 大华 NetSDK 协议字段 dwEndSequence（原生类型：int，严格对齐头文件顺序） */
        public int dwEndSequence;
        /** 文件对象或文件名（字段：nBeginFileOffse，类型：long） */
        public long nBeginFileOffse;
        /** 偏移量或时钟偏差值（字段：nEndFileOffset，类型：long） */
        public long nEndFileOffset;
        /** 颜色编码属性（字段：byColorSimilar，类型：byte[]） */
        public byte[] byColorSimilar = new byte[8];
        /** 颜色编码属性（字段：byUpperBodyColorSimilar，类型：byte[]） */
        public byte[] byUpperBodyColorSimilar = new byte[8];
        /** 颜色编码属性（字段：byLowerBodyColorSimilar，类型：byte[]） */
        public byte[] byLowerBodyColorSimilar = new byte[8];
        /** 纬度坐标（字段：nRelativeID，类型：int） */
        public int nRelativeID;
        /** 大华 NetSDK 协议字段 szSubText（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szSubText = new byte[20];
        /** 大华 NetSDK 协议字段 wBrandYear（原生类型：short，严格对齐头文件顺序） */
        public short wBrandYear;

        /**
         * 构造 NET_MSG_OBJECT 实例并注入依赖或初始化状态。
         */
        public NET_MSG_OBJECT() {
            for (int i = 0; i < Contour.length; i++) {
                Contour[i] = new NET_POINT();
            }
        }

        /**
         * 覆写 JNA 原生内存对齐策略以匹配大华 Linux64 SDK ABI。
         * @param type 参数（Class<?>）
         * @param value 参数（Object）
         * @param isFirstElement 参数（boolean）
         * @return 处理结果（int）
         */
        @Override
        protected int getNativeAlignment(Class<?> type, Object value, boolean isFirstElement) {
            int alignment = super.getNativeAlignment(type, value, isFirstElement);
            return Math.min(4, alignment);
        }
    }

    /** 大华 NetSDK 原生结构体 DH_MSG_OBJECT（字段顺序严格对应 C 头文件布局）（类）。 */
    class DH_MSG_OBJECT extends SdkStructure {
        /** 唯一标识符字段（字段：nObjectID，类型：int） */
        public int nObjectID;
        /** 类型编码或枚举值（字段：szObjectType，类型：byte[]） */
        public byte[] szObjectType = new byte[128];
        /** 识别置信度分数（字段：nConfidence，类型：int） */
        public int nConfidence;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        public DH_RECT BoundingBox = new DH_RECT();
        public NET_POINT Center = new NET_POINT();
        /** 大华 NetSDK 协议字段 nPolygonNum（原生类型：int，严格对齐头文件顺序） */
        public int nPolygonNum;
        /** 大华 NetSDK 协议字段 Contour（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] Contour = new NET_POINT[NET_MAX_POLYGON_NUM];
        /** 颜色编码属性（字段：rgbaMainColor，类型：int） */
        public int rgbaMainColor;
        /** 大华 NetSDK 协议字段 szText（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szText = new byte[128];
        /** 类型编码或枚举值（字段：szObjectSubType，类型：byte[]） */
        public byte[] szObjectSubType = new byte[62];
        /** 颜色编码属性（字段：wColorLogoIndex，类型：short） */
        public short wColorLogoIndex;
        /** 大华 NetSDK 协议字段 wSubBrand（原生类型：short，严格对齐头文件顺序） */
        public short wSubBrand;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved1，类型：byte） */
        public byte byReserved1;
        /** 抓拍图片缓冲或配置（字段：bPicEnble，类型：byte） */
        public byte bPicEnble;
        public NET_PIC_INFO stPicInfo = new NET_PIC_INFO();
        /** 大华 NetSDK 协议字段 bShotFrame（原生类型：byte，严格对齐头文件顺序） */
        public byte bShotFrame;
        /** 颜色编码属性（字段：bColor，类型：byte） */
        public byte bColor;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved2，类型：byte） */
        public byte byReserved2;
        /** 时间戳或时间格式化值（字段：byTimeType，类型：byte） */
        public byte byTimeType;
        public NET_TIME_EX stuCurrentTime = new NET_TIME_EX();
        public NET_TIME_EX stuStartTime = new NET_TIME_EX();
        public NET_TIME_EX stuEndTime = new NET_TIME_EX();
        public DH_RECT stuOriginalBoundingBox = new DH_RECT();
        public DH_RECT stuSignBoundingBox = new DH_RECT();
        /** 大华 NetSDK 协议字段 dwCurrentSequence（原生类型：int，严格对齐头文件顺序） */
        public int dwCurrentSequence;
        /** 大华 NetSDK 协议字段 dwBeginSequence（原生类型：int，严格对齐头文件顺序） */
        public int dwBeginSequence;
        /** 大华 NetSDK 协议字段 dwEndSequence（原生类型：int，严格对齐头文件顺序） */
        public int dwEndSequence;
        /** 偏移量或时钟偏差值（字段：nBeginFileOffset，类型：long） */
        public long nBeginFileOffset;
        /** 偏移量或时钟偏差值（字段：nEndFileOffset，类型：long） */
        public long nEndFileOffset;
        /** 颜色编码属性（字段：byColorSimilar，类型：byte[]） */
        public byte[] byColorSimilar = new byte[8];
        /** 颜色编码属性（字段：byUpperBodyColorSimilar，类型：byte[]） */
        public byte[] byUpperBodyColorSimilar = new byte[8];
        /** 颜色编码属性（字段：byLowerBodyColorSimilar，类型：byte[]） */
        public byte[] byLowerBodyColorSimilar = new byte[8];
        /** 纬度坐标（字段：nRelativeID，类型：int） */
        public int nRelativeID;
        /** 大华 NetSDK 协议字段 szSubText（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szSubText = new byte[20];
        /** 大华 NetSDK 协议字段 wBrandYear（原生类型：short，严格对齐头文件顺序） */
        public short wBrandYear;

        /**
         * 构造 DH_MSG_OBJECT 实例并注入依赖或初始化状态。
         */
        public DH_MSG_OBJECT() {
            for (int i = 0; i < Contour.length; i++) {
                Contour[i] = new NET_POINT();
            }
        }

        /**
         * 覆写 JNA 原生内存对齐策略以匹配大华 Linux64 SDK ABI。
         * @param type 参数（Class<?>）
         * @param value 参数（Object）
         * @param isFirstElement 参数（boolean）
         * @return 处理结果（int）
         */
        @Override
        protected int getNativeAlignment(Class<?> type, Object value, boolean isFirstElement) {
            int alignment = super.getNativeAlignment(type, value, isFirstElement);
            return Math.min(4, alignment);
        }
    }

    /** 大华 NetSDK 原生结构体 NET_MSG_OBJECT_OBJECTUUID_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_MSG_OBJECT_OBJECTUUID_INFO extends SdkStructure {
        /** 唯一标识符字段（字段：szUUID，类型：byte[]） */
        public byte[] szUUID = new byte[48];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：szReserved，类型：byte[]） */
        public byte[] szReserved = new byte[208];
    }

    /** 大华 NetSDK 原生结构体 NET_VAO_EXTRA_VEHICLE_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_VAO_EXTRA_VEHICLE_INFO extends SdkStructure {
        /** 当前状态机值或运行时状态（字段：nCargoState，类型：int） */
        public int nCargoState;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：szReserved，类型：byte[]） */
        public byte[] szReserved = new byte[1020];
    }

    /** 大华 NetSDK 原生结构体 NET_MSG_OBJECT_EX2（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_MSG_OBJECT_EX2 extends SdkStructure {
        /** 尺寸、容量或缓冲字节大小（字段：dwSize，类型：int） */
        public int dwSize;
        /** 唯一标识符字段（字段：nObjectID，类型：int） */
        public int nObjectID;
        /** 类型编码或枚举值（字段：szObjectType，类型：byte[]） */
        public byte[] szObjectType = new byte[128];
        /** 识别置信度分数（字段：nConfidence，类型：int） */
        public int nConfidence;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        public NET_RECT BoundingBox = new NET_RECT();
        public NET_POINT Center = new NET_POINT();
        /** 大华 NetSDK 协议字段 nPolygonNum（原生类型：int，严格对齐头文件顺序） */
        public int nPolygonNum;
        /** 大华 NetSDK 协议字段 Contour（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] Contour = new NET_POINT[16];
        /** 颜色编码属性（字段：rgbaMainColor，类型：int） */
        public int rgbaMainColor;
        /** 大华 NetSDK 协议字段 szText（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szText = new byte[128];
        /** 类型编码或枚举值（字段：szObjectSubType，类型：byte[]） */
        public byte[] szObjectSubType = new byte[64];
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved1，类型：byte[]） */
        public byte[] byReserved1 = new byte[3];
        /** 抓拍图片缓冲或配置（字段：bPicEnble，类型：byte） */
        public byte bPicEnble;
        public NET_PIC_INFO stPicInfo = new NET_PIC_INFO();
        /** 大华 NetSDK 协议字段 bShotFrame（原生类型：byte，严格对齐头文件顺序） */
        public byte bShotFrame;
        /** 颜色编码属性（字段：bColor，类型：byte） */
        public byte bColor;
        /** 颜色编码属性（字段：bLowerBodyColor，类型：byte） */
        public byte bLowerBodyColor;
        /** 时间戳或时间格式化值（字段：byTimeType，类型：byte） */
        public byte byTimeType;
        public NET_TIME_EX stuCurrentTime = new NET_TIME_EX();
        public NET_TIME_EX stuStartTime = new NET_TIME_EX();
        public NET_TIME_EX stuEndTime = new NET_TIME_EX();
        public NET_RECT stuOriginalBoundingBox = new NET_RECT();
        public NET_RECT stuSignBoundingBox = new NET_RECT();
        /** 大华 NetSDK 协议字段 dwCurrentSequence（原生类型：int，严格对齐头文件顺序） */
        public int dwCurrentSequence;
        /** 大华 NetSDK 协议字段 dwBeginSequence（原生类型：int，严格对齐头文件顺序） */
        public int dwBeginSequence;
        /** 大华 NetSDK 协议字段 dwEndSequence（原生类型：int，严格对齐头文件顺序） */
        public int dwEndSequence;
        /** 偏移量或时钟偏差值（字段：nBeginFileOffset，类型：long） */
        public long nBeginFileOffset;
        /** 偏移量或时钟偏差值（字段：nEndFileOffset，类型：long） */
        public long nEndFileOffset;
        /** 颜色编码属性（字段：byColorSimilar，类型：byte[]） */
        public byte[] byColorSimilar = new byte[8];
        /** 颜色编码属性（字段：byUpperBodyColorSimilar，类型：byte[]） */
        public byte[] byUpperBodyColorSimilar = new byte[8];
        /** 颜色编码属性（字段：byLowerBodyColorSimilar，类型：byte[]） */
        public byte[] byLowerBodyColorSimilar = new byte[8];
        /** 纬度坐标（字段：nRelativeID，类型：int） */
        public int nRelativeID;
        /** 大华 NetSDK 协议字段 szSubText（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szSubText = new byte[20];
        /** 大华 NetSDK 协议字段 nPersonStature（原生类型：int，严格对齐头文件顺序） */
        public int nPersonStature;
        /** 目标检测矩形框坐标（字段：emPersonDirection，类型：int） */
        public int emPersonDirection;
        /** 颜色编码属性（字段：rgbaLowerBodyColor，类型：int） */
        public int rgbaLowerBodyColor;
        /** 运行速度值（字段：nSynopsisSpeed，类型：int） */
        public int nSynopsisSpeed;
        /** 尺寸、容量或缓冲字节大小（字段：nSynopsisSize，类型：int） */
        public int nSynopsisSize;
        /** 功能或适配器启用开关（字段：bEnableDirection，类型：int） */
        public int bEnableDirection;
        public NET_POINT stuSynopsisStartLocation = new NET_POINT();
        public NET_POINT stuSynopsisEndLocation = new NET_POINT();
        /** 唯一标识符字段（字段：szSerialUUID，类型：byte[]） */
        public byte[] szSerialUUID = new byte[22];
        /** 大华 NetSDK 协议字段 nCarLogoIndex（原生类型：short，严格对齐头文件顺序） */
        public short nCarLogoIndex;
        /** 类型编码或枚举值（字段：nCategoryType，类型：int） */
        public int nCategoryType;
        /** 类型编码或枚举值（字段：szInductiveVehicleType，类型：byte[]） */
        public byte[] szInductiveVehicleType = new byte[32];
        /** 目标检测矩形框坐标（字段：szTextDirection，类型：byte[]） */
        public byte[] szTextDirection = new byte[32];
        /** 编码、状态码或设备号（字段：szQRCode，类型：byte[]） */
        public byte[] szQRCode = new byte[64];
        public NET_MSG_OBJECT_OBJECTUUID_INFO stuObjectUUID = new NET_MSG_OBJECT_OBJECTUUID_INFO();
        /** 唯一标识符字段（字段：nTextRegionID，类型：int） */
        public int nTextRegionID;
        /** 大华 NetSDK 协议字段 nCloseDistance（原生类型：int，严格对齐头文件顺序） */
        public int nCloseDistance;
        /** 运行速度值（字段：nSpeed，类型：int） */
        public int nSpeed;
        /** 唯一标识符字段（字段：szVehicleIDNumber，类型：byte[]） */
        public byte[] szVehicleIDNumber = new byte[128];
        /** 目标检测矩形框坐标（字段：nCarTripLineDirection，类型：int） */
        public int nCarTripLineDirection;
        public NET_VAO_EXTRA_VEHICLE_INFO stuVehicleExtra = new NET_VAO_EXTRA_VEHICLE_INFO();
        /** 唯一标识符字段（字段：szTrafficUUID，类型：byte[]） */
        public byte[] szTrafficUUID = new byte[33];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：szReserved2，类型：byte[]） */
        public byte[] szReserved2 = new byte[3];
        /** 经度坐标（字段：dbLongitude，类型：double） */
        public double dbLongitude;
        /** 纬度坐标（字段：dbLatitude，类型：double） */
        public double dbLatitude;
        /** 大华 NetSDK 协议字段 nElevation（原生类型：int，严格对齐头文件顺序） */
        public int nElevation;
        /** 车辆牌照号或设备标识（字段：nPlateEvaluation，类型：int） */
        public int nPlateEvaluation;
        /** 大华 NetSDK 协议字段 pstuFusionInfo（原生类型：Pointer，严格对齐头文件顺序） */
        public Pointer pstuFusionInfo;
        /** 大华 NetSDK 协议字段 pstuVehicleEx（原生类型：Pointer，严格对齐头文件顺序） */
        public Pointer pstuVehicleEx;
        /** 大华 NetSDK 协议字段 pstuVAOExtraDangerInfo（原生类型：Pointer，严格对齐头文件顺序） */
        public Pointer pstuVAOExtraDangerInfo;
        /** 大华 NetSDK 协议字段 nVAOExtraDangerInfoNum（原生类型：int，严格对齐头文件顺序） */
        public int nVAOExtraDangerInfoNum;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved3，类型：byte[]） */
        public byte[] byReserved3 = new byte[4];
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[400 - 3 * POINTERSIZE];

        /**
         * 构造 NET_MSG_OBJECT_EX2 实例并注入依赖或初始化状态。
         */
        public NET_MSG_OBJECT_EX2() {
            for (int i = 0; i < Contour.length; i++) {
                Contour[i] = new NET_POINT();
            }
            this.dwSize = this.size();
        }

        /**
         * 覆写 JNA 原生内存对齐策略以匹配大华 Linux64 SDK ABI。
         * @param type 参数（Class<?>）
         * @param value 参数（Object）
         * @param isFirstElement 参数（boolean）
         * @return 处理结果（int）
         */
        @Override
        protected int getNativeAlignment(Class<?> type, Object value, boolean isFirstElement) {
            int alignment = super.getNativeAlignment(type, value, isFirstElement);
            return Math.min(4, alignment);
        }
    }

    /** 大华 NetSDK 原生结构体 NET_VAOBJECT_NUMMAN（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_VAOBJECT_NUMMAN extends SdkStructure {
        /** 唯一标识符字段（字段：nObjectID，类型：int） */
        public int nObjectID;
        /** 以毫秒为单位的时间参数（字段：emUniformStyle，类型：int） */
        public int emUniformStyle;
        public NET_RECT stuBoundingBox = new NET_RECT();
        public NET_RECT stuOriginalBoundingBox = new NET_RECT();
        /** 异步缓冲队列（字段：nQueueDuration，类型：long） */
        public long nQueueDuration;
        /** 大华 NetSDK 协议字段 pstuHumanAttributes（原生类型：Pointer，严格对齐头文件顺序） */
        public Pointer pstuHumanAttributes;
        /** 大华 NetSDK 协议字段 pstuHumanAttributesEx（原生类型：Pointer，严格对齐头文件顺序） */
        public Pointer pstuHumanAttributesEx;
        /** 大华 NetSDK 协议字段 pstuFaceAttributes（原生类型：Pointer，严格对齐头文件顺序） */
        public Pointer pstuFaceAttributes;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[120 - 3 * POINTERSIZE];
    }

    /** 大华 NetSDK 原生结构体 NET_BOAT_OBJECT（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_BOAT_OBJECT extends SdkStructure {
        /** 唯一标识符字段（字段：nObjectID，类型：int） */
        public int nObjectID;
        /** 大华 NetSDK 协议字段 nDistance（原生类型：int，严格对齐头文件顺序） */
        public int nDistance;
        /** 大华 NetSDK 协议字段 nHeight（原生类型：int，严格对齐头文件顺序） */
        public int nHeight;
        /** 唯一标识符字段（字段：nWidth，类型：int） */
        public int nWidth;
        /** 运行速度值（字段：nSpeed，类型：int） */
        public int nSpeed;
        /** 类型编码或枚举值（字段：emActionType，类型：int） */
        public int emActionType;
        public NET_RECT stuBoundingBox = new NET_RECT();
        public NET_RECT stuOriginalBoundingBox = new NET_RECT();
        /** 目标检测矩形框坐标（字段：emDirection，类型：int） */
        public int emDirection;
        /** 编码、状态码或设备号（字段：szBoatCode，类型：byte[]） */
        public byte[] szBoatCode = new byte[64];
        /** 类型编码或枚举值（字段：nBoatType，类型：int） */
        public int nBoatType;
        /** 类型编码或枚举值（字段：emBoatCargoType，类型：int） */
        public int emBoatCargoType;
        /** 车辆牌照号或设备标识（字段：bBoatPlateFlag，类型：int） */
        public int bBoatPlateFlag;
        /** 大华 NetSDK 协议字段 nWarehouseClosed（原生类型：int，严格对齐头文件顺序） */
        public int nWarehouseClosed;
        /** 大华 NetSDK 协议字段 nHangFlag（原生类型：int，严格对齐头文件顺序） */
        public int nHangFlag;
        /** 大华 NetSDK 协议字段 nCarryJacket（原生类型：int，严格对齐头文件顺序） */
        public int nCarryJacket;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[36];
    }

    /** 大华 NetSDK 原生结构体 NET_FACE_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_FACE_INFO extends SdkStructure {
        /** 唯一标识符字段（字段：nObjectID，类型：int） */
        public int nObjectID;
        /** 类型编码或枚举值（字段：szObjectType，类型：byte[]） */
        public byte[] szObjectType = new byte[128];
        /** 纬度坐标（字段：nRelativeID，类型：int） */
        public int nRelativeID;
        public DH_RECT BoundingBox = new DH_RECT();
        public NET_POINT Center = new NET_POINT();
    }

    /** 大华 NetSDK 原生结构体 NET_MOTIONDETECT_REGION_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_MOTIONDETECT_REGION_INFO extends SdkStructure {
        /** 唯一标识符字段（字段：nRegionID，类型：int） */
        public int nRegionID;
        /** 名称或展示标签（字段：szRegionName，类型：byte[]） */
        public byte[] szRegionName = new byte[64];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[508];
    }

    /** 大华 NetSDK 原生结构体 NET_SMARTDETECT_HUMAN_OBJECT（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_SMARTDETECT_HUMAN_OBJECT extends SdkStructure {
        /** 唯一标识符字段（字段：nHumanID，类型：int） */
        public int nHumanID;
        public NET_RECT stuRect = new NET_RECT();
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[508];
    }

    /** 大华 NetSDK 原生结构体 NET_SMARTDETECT_VEHICLE_OBJECT（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_SMARTDETECT_VEHICLE_OBJECT extends SdkStructure {
        /** 唯一标识符字段（字段：nVehicleID，类型：int） */
        public int nVehicleID;
        public NET_RECT stuRect = new NET_RECT();
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[508];
    }

    /** 大华 NetSDK 原生结构体 NET_OPEN_INTELLI_OBJECT_ATTRIBUTE_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_OPEN_INTELLI_OBJECT_ATTRIBUTE_INFO extends SdkStructure {
        /** 类型编码或枚举值（字段：szAttrTypeName，类型：byte[]） */
        public byte[] szAttrTypeName = new byte[128];
        /** 名称或展示标签（字段：szAttrValueName，类型：byte[]） */
        public byte[] szAttrValueName = new byte[128];
    }

    /** 大华 NetSDK 原生结构体 NET_OPEN_INTELLI_OBJECT_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_OPEN_INTELLI_OBJECT_INFO extends SdkStructure {
        /** 唯一标识符字段（字段：nObjectId，类型：int） */
        public int nObjectId;
        public NET_RECT stuBoundingBox = new NET_RECT();
        /** 类型编码或枚举值（字段：szObjectTypeName，类型：byte[]） */
        public byte[] szObjectTypeName = new byte[128];
        /** 以毫秒为单位的时间参数（字段：nObjectAttributeNums，类型：int） */
        public int nObjectAttributeNums;
        public NET_OPEN_INTELLI_OBJECT_ATTRIBUTE_INFO[] stuObjectAttributes =
                new NET_OPEN_INTELLI_OBJECT_ATTRIBUTE_INFO[128];

        /**
         * 构造 NET_OPEN_INTELLI_OBJECT_INFO 实例并注入依赖或初始化状态。
         */
        public NET_OPEN_INTELLI_OBJECT_INFO() {
            for (int i = 0; i < stuObjectAttributes.length; i++) {
                stuObjectAttributes[i] = new NET_OPEN_INTELLI_OBJECT_ATTRIBUTE_INFO();
            }
        }
    }

    /** 大华 NetSDK 原生结构体 NET_OPEN_INTELLI_USER_DATA_INFO（字段顺序严格对应 C 头文件布局）（类）。 */
    class NET_OPEN_INTELLI_USER_DATA_INFO extends SdkStructure {
        /** 告警类型、等级或原始报文（字段：nAlarmId，类型：int） */
        public int nAlarmId;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：szReserved，类型：byte[]） */
        public byte[] szReserved = new byte[512];
    }

    /** 承载 DahuaNetSdkLib 内部子结构 DREGS_UNCOVERED_VEHICLE_INFO 的数据或回调契约（类）。 */
    class DREGS_UNCOVERED_VEHICLE_INFO extends SdkStructure {
        /** 车辆牌照号或设备标识（字段：szPlateNumber，类型：byte[]） */
        public byte[] szPlateNumber = new byte[64];
        public NET_RECT stuBoundingBox = new NET_RECT();
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[512];
    }

    // ======================== 按事件类型精确划分的 DEV_EVENT_* 结构体 ========================

    /** Pattern A: 警戒线 (0x02 / 0x151) */
    class DEV_EVENT_CROSSLINE_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_MSG_OBJECT stuObject = new NET_MSG_OBJECT();
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 DetectLine（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectLine = new NET_POINT[NET_MAX_DETECT_LINE_NUM];
        /** 大华 NetSDK 协议字段 nDetectLineNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectLineNum;
        /** 大华 NetSDK 协议字段 TrackLine（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] TrackLine = new NET_POINT[NET_MAX_TRACK_LINE_NUM];
        /** 大华 NetSDK 协议字段 nTrackLineNum（原生类型：int，严格对齐头文件顺序） */
        public int nTrackLineNum;
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** 目标检测矩形框坐标（字段：bDirection，类型：byte） */
        public byte bDirection;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[1];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 nSourceIndex（原生类型：int，严格对齐头文件顺序） */
        public int nSourceIndex;
        /** 设备编码、描述符或句柄信息（字段：szSourceDevice，类型：byte[]） */
        public byte[] szSourceDevice = new byte[MAX_PATH];
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        public NET_EXTENSION_INFO stuExtensionInfo = new NET_EXTENSION_INFO();
        public SCENE_IMAGE_INFO_EX stuSceneImage = new SCENE_IMAGE_INFO_EX();
        /** 设备序列号（SN）（字段：nObjetcHumansNum，类型：int） */
        public int nObjetcHumansNum;
        /** 大华 NetSDK 协议字段 stuObjetcHumans（原生类型：NET_VAOBJECT_NUMMAN[]，严格对齐头文件顺序） */
        public NET_VAOBJECT_NUMMAN[] stuObjetcHumans = new NET_VAOBJECT_NUMMAN[100];
        /** 唯一标识符字段（字段：nRuleID，类型：int） */
        public int nRuleID;
        /** 事件类型或事件数据节点（字段：emEventType，类型：int） */
        public int emEventType;
        public NET_PRESET_POSITION stPosition = new NET_PRESET_POSITION();
        /** 大华 NetSDK 协议字段 nVisibleHFOV（原生类型：int，严格对齐头文件顺序） */
        public int nVisibleHFOV;
        /** 大华 NetSDK 协议字段 nVisibleVFOV（原生类型：int，严格对齐头文件顺序） */
        public int nVisibleVFOV;
        /** 视频通道编号或通道信息（字段：nCurChannelHFOV，类型：int） */
        public int nCurChannelHFOV;
        /** 视频通道编号或通道信息（字段：nCurChannelVFOV，类型：int） */
        public int nCurChannelVFOV;
        /** 图像内容或描述信息（字段：nImageNum，类型：int） */
        public int nImageNum;
        /** 图像内容或描述信息（字段：pImageArray，类型：Pointer） */
        public Pointer pImageArray;
        /** 业务状态编码或文本（字段：nCarMirrorStatus，类型：int） */
        public int nCarMirrorStatus;
        /** 业务状态编码或文本（字段：nCarLightStatus，类型：int） */
        public int nCarLightStatus;
        /** 设备序列号（SN）（字段：nObjectBoatsNum，类型：int） */
        public int nObjectBoatsNum;
        /** 大华 NetSDK 协议字段 stuBoatObjects（原生类型：NET_BOAT_OBJECT[]，严格对齐头文件顺序） */
        public NET_BOAT_OBJECT[] stuBoatObjects = new NET_BOAT_OBJECT[100];
        /** 大华 NetSDK 协议字段 nUpDownGoing（原生类型：int，严格对齐头文件顺序） */
        public int nUpDownGoing;
        public NET_EVENT_INFO_EXTEND stuEventInfoEx = new NET_EVENT_INFO_EXTEND();
        /** 图像内容或描述信息（字段：nIndexInDataInHumanImage，类型：int） */
        public int nIndexInDataInHumanImage;
        /** 图像内容或描述信息（字段：nIndexInDataInFaceImage，类型：int） */
        public int nIndexInDataInFaceImage;
        /** 图像内容或描述信息（字段：nIndexInDataInFaceSceneImage，类型：int） */
        public int nIndexInDataInFaceSceneImage;
        /** 唯一标识符字段（字段：nPresetID，类型：int） */
        public int nPresetID;
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[64];
        /** 网络监听或连接端口号（字段：bMisReport，类型：int） */
        public int bMisReport;
        /** 大华 NetSDK 协议字段 nSecondEvaluation（原生类型：int，严格对齐头文件顺序） */
        public int nSecondEvaluation;
        /** 类型编码或枚举值（字段：nSceneType，类型：int） */
        public int nSceneType;
        /** 业务状态编码或文本（字段：nLoadingStatus，类型：int） */
        public int nLoadingStatus;
        /** 告警类型、等级或原始报文（字段：nLinkAlarmID，类型：int） */
        public int nLinkAlarmID;
        /** 识别置信度分数（字段：nConfidence，类型：int） */
        public int nConfidence;

        /**
         * 构造 DEV_EVENT_CROSSLINE_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_CROSSLINE_INFO() {
            for (int i = 0; i < DetectLine.length; i++) DetectLine[i] = new NET_POINT();
            for (int i = 0; i < TrackLine.length; i++) TrackLine[i] = new NET_POINT();
            for (int i = 0; i < stuObjetcHumans.length; i++) stuObjetcHumans[i] = new NET_VAOBJECT_NUMMAN();
            for (int i = 0; i < stuBoatObjects.length; i++) stuBoatObjects[i] = new NET_BOAT_OBJECT();
        }
    }

    /** Pattern A: 警戒区 / 区域入侵 (0x03，含 szRealEventType="IllegalDumping") */
    class DEV_EVENT_CROSSREGION_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_MSG_OBJECT stuObject = new NET_MSG_OBJECT();
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 TrackLine（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] TrackLine = new NET_POINT[NET_MAX_TRACK_LINE_NUM];
        /** 大华 NetSDK 协议字段 nTrackLineNum（原生类型：int，严格对齐头文件顺序） */
        public int nTrackLineNum;
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** 目标检测矩形框坐标（字段：bDirection，类型：byte） */
        public byte bDirection;
        /** 类型编码或枚举值（字段：bActionType，类型：byte） */
        public byte bActionType;
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 nSourceIndex（原生类型：int，严格对齐头文件顺序） */
        public int nSourceIndex;
        /** 设备编码、描述符或句柄信息（字段：szSourceDevice，类型：byte[]） */
        public byte[] szSourceDevice = new byte[MAX_PATH];
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        public NET_CUSTOM_INFO stuCustom = new NET_CUSTOM_INFO();
        public NET_EXTENSION_INFO stuExtensionInfo = new NET_EXTENSION_INFO();
        /** 唯一标识符字段（字段：nRuleID，类型：int） */
        public int nRuleID;
        public NET_PRESET_POSITION stPosition = new NET_PRESET_POSITION();
        /** 大华 NetSDK 协议字段 nVisibleHFOV（原生类型：int，严格对齐头文件顺序） */
        public int nVisibleHFOV;
        /** 大华 NetSDK 协议字段 nVisibleVFOV（原生类型：int，严格对齐头文件顺序） */
        public int nVisibleVFOV;
        /** 视频通道编号或通道信息（字段：nCurChannelHFOV，类型：int） */
        public int nCurChannelHFOV;
        /** 视频通道编号或通道信息（字段：nCurChannelVFOV，类型：int） */
        public int nCurChannelVFOV;
        /** 事件类型或事件数据节点（字段：szRealEventType，类型：byte[]） */
        public byte[] szRealEventType = new byte[32];
        /** 大华 NetSDK 协议字段 pstuBoatObjectEx（原生类型：Pointer，严格对齐头文件顺序） */
        public Pointer pstuBoatObjectEx;
        /** 事件类型或事件数据节点（字段：nEventType，类型：int） */
        public int nEventType;
        /** 唯一标识符字段（字段：szLinkTargetUUID，类型：byte[]） */
        public byte[] szLinkTargetUUID = new byte[128];
        /** 运行或工作模式标识（字段：nReviewMode，类型：int） */
        public int nReviewMode;
        /** 累计计数或数量统计（字段：nVehicleCount，类型：int） */
        public int nVehicleCount;
        /** 图像内容或描述信息（字段：nIndexInDataInHumanImage，类型：int） */
        public int nIndexInDataInHumanImage;
        /** 图像内容或描述信息（字段：nIndexInDataInFaceImage，类型：int） */
        public int nIndexInDataInFaceImage;
        /** 图像内容或描述信息（字段：nIndexInDataInFaceSceneImage，类型：int） */
        public int nIndexInDataInFaceSceneImage;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：szReserved3，类型：byte[]） */
        public byte[] szReserved3 = new byte[4];
        /** 唯一标识符字段（字段：nPresetID，类型：int） */
        public int nPresetID;
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[64];
        /** 网络监听或连接端口号（字段：bMisReport，类型：int） */
        public int bMisReport;
        /** 大华 NetSDK 协议字段 nSecondEvaluation（原生类型：int，严格对齐头文件顺序） */
        public int nSecondEvaluation;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[32 - POINTERSIZE];
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        /** 唯一标识符字段（字段：stuObjectIDs，类型：NET_MSG_OBJECT[]） */
        public NET_MSG_OBJECT[] stuObjectIDs = new NET_MSG_OBJECT[NET_MAX_OBJECT_LIST];
        /** 大华 NetSDK 协议字段 nTrackNum（原生类型：int，严格对齐头文件顺序） */
        public int nTrackNum;
        /** 大华 NetSDK 协议字段 stuTrackInfo（原生类型：NET_POLY_POINTS[]，严格对齐头文件顺序） */
        public NET_POLY_POINTS[] stuTrackInfo = new NET_POLY_POINTS[NET_MAX_OBJECT_LIST];
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        public SCENE_IMAGE_INFO_EX stuSceneImage = new SCENE_IMAGE_INFO_EX();

        /**
         * 构造 DEV_EVENT_CROSSREGION_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_CROSSREGION_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < TrackLine.length; i++) TrackLine[i] = new NET_POINT();
            for (int i = 0; i < stuObjectIDs.length; i++) stuObjectIDs[i] = new NET_MSG_OBJECT();
            for (int i = 0; i < stuTrackInfo.length; i++) stuTrackInfo[i] = new NET_POLY_POINTS();
        }
    }

    /** Pattern A: 物品遗留 (0x05) */
    class DEV_EVENT_LEFT_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_MSG_OBJECT stuObject = new NET_MSG_OBJECT();
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[2];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 nSourceIndex（原生类型：int，严格对齐头文件顺序） */
        public int nSourceIndex;
        /** 设备编码、描述符或句柄信息（字段：szSourceDevice，类型：byte[]） */
        public byte[] szSourceDevice = new byte[MAX_PATH];
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 唯一标识符字段（字段：nPreserID，类型：short） */
        public short nPreserID;
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[64];
        public NET_EXTENSION_INFO stuExtensionInfo = new NET_EXTENSION_INFO();
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved2，类型：byte[]） */
        public byte[] byReserved2 = new byte[2];
        public NET_GPS_INFO stuGPSInfo = new NET_GPS_INFO();
        /** 唯一标识符字段（字段：szVideoPath，类型：byte[]） */
        public byte[] szVideoPath = new byte[256];
        public SCENE_IMAGE_INFO_EX stuSceneImage = new SCENE_IMAGE_INFO_EX();
        /** 图像内容或描述信息（字段：stuImageInfo，类型：NET_IMAGE_INFO_EX2[]） */
        public NET_IMAGE_INFO_EX2[] stuImageInfo = new NET_IMAGE_INFO_EX2[32];
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;

        /**
         * 构造 DEV_EVENT_LEFT_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_LEFT_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuImageInfo.length; i++) stuImageInfo[i] = new NET_IMAGE_INFO_EX2();
        }
    }

    /** Pattern A: 物品搬移 (0x115) */
    class DEV_EVENT_TAKENAWAYDETECTION_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_MSG_OBJECT stuObject = new NET_MSG_OBJECT();
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[2];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 nSourceIndex（原生类型：int，严格对齐头文件顺序） */
        public int nSourceIndex;
        /** 设备编码、描述符或句柄信息（字段：szSourceDevice，类型：byte[]） */
        public byte[] szSourceDevice = new byte[MAX_PATH];
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 唯一标识符字段（字段：nPreserID，类型：short） */
        public short nPreserID;
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[64];
        public NET_EXTENSION_INFO stuExtensionInfo = new NET_EXTENSION_INFO();
        /** 图像内容或描述信息（字段：stuImageInfo，类型：NET_IMAGE_INFO_EX2[]） */
        public NET_IMAGE_INFO_EX2[] stuImageInfo = new NET_IMAGE_INFO_EX2[32];
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;

        /**
         * 构造 DEV_EVENT_TAKENAWAYDETECTION_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_TAKENAWAYDETECTION_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuImageInfo.length; i++) stuImageInfo[i] = new NET_IMAGE_INFO_EX2();
        }
    }

    /** Pattern A: 停留检测 (0x06) */
    class DEV_EVENT_STAY_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public DH_MSG_OBJECT stuObject = new DH_MSG_OBJECT();
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[2];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：DH_POINT[]，严格对齐头文件顺序） */
        public DH_POINT[] DetectRegion = new DH_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 nSourceIndex（原生类型：int，严格对齐头文件顺序） */
        public int nSourceIndex;
        /** 设备编码、描述符或句柄信息（字段：szSourceDevice，类型：byte[]） */
        public byte[] szSourceDevice = new byte[MAX_PATH];
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        /** 唯一标识符字段（字段：stuObjectIDs，类型：DH_MSG_OBJECT[]） */
        public DH_MSG_OBJECT[] stuObjectIDs = new DH_MSG_OBJECT[DH_MAX_OBJECT_NUM];

        /**
         * 构造 DEV_EVENT_STAY_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_STAY_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new DH_POINT();
            for (int i = 0; i < stuObjectIDs.length; i++) stuObjectIDs[i] = new DH_MSG_OBJECT();
        }
    }

    /** Pattern A: 徘徊检测 (0x07) */
    class DEV_EVENT_WANDER_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[2];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        /** 唯一标识符字段（字段：stuObjectIDs，类型：NET_MSG_OBJECT[]） */
        public NET_MSG_OBJECT[] stuObjectIDs = new NET_MSG_OBJECT[NET_MAX_OBJECT_LIST];
        /** 大华 NetSDK 协议字段 nTrackNum（原生类型：int，严格对齐头文件顺序） */
        public int nTrackNum;
        /** 大华 NetSDK 协议字段 stuTrackInfo（原生类型：NET_POLY_POINTS[]，严格对齐头文件顺序） */
        public NET_POLY_POINTS[] stuTrackInfo = new NET_POLY_POINTS[NET_MAX_OBJECT_LIST];
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 nSourceIndex（原生类型：int，严格对齐头文件顺序） */
        public int nSourceIndex;
        /** 设备编码、描述符或句柄信息（字段：szSourceDevice，类型：byte[]） */
        public byte[] szSourceDevice = new byte[MAX_PATH];
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 唯一标识符字段（字段：nPreserID，类型：short） */
        public short nPreserID;
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[64];
        public NET_EXTENSION_INFO stuExtensionInfo = new NET_EXTENSION_INFO();
        public NET_POSTION stuPostion = new NET_POSTION();
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved2，类型：byte[]） */
        public byte[] byReserved2 = new byte[4];
        /** 视频通道编号或通道信息（字段：nCurChannelHFOV，类型：int） */
        public int nCurChannelHFOV;
        /** 视频通道编号或通道信息（字段：nCurChannelVFOV，类型：int） */
        public int nCurChannelVFOV;
        /** 图像内容或描述信息（字段：stuImageInfo，类型：NET_IMAGE_INFO_EX2[]） */
        public NET_IMAGE_INFO_EX2[] stuImageInfo = new NET_IMAGE_INFO_EX2[32];
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;
        public NET_EVENT_INFO_EXTEND stuEventInfoEx = new NET_EVENT_INFO_EXTEND();
        /** 图像内容或描述信息（字段：bSceneImage，类型：int） */
        public int bSceneImage;
        /** 图像内容或描述信息（字段：pstuSceneImage，类型：Pointer） */
        public Pointer pstuSceneImage;

        /**
         * 构造 DEV_EVENT_WANDER_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_WANDER_INFO() {
            for (int i = 0; i < stuObjectIDs.length; i++) stuObjectIDs[i] = new NET_MSG_OBJECT();
            for (int i = 0; i < stuTrackInfo.length; i++) stuTrackInfo[i] = new NET_POLY_POINTS();
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuImageInfo.length; i++) stuImageInfo[i] = new NET_IMAGE_INFO_EX2();
        }
    }

    /** Pattern A: 聚众事件 (0x0B) */
    class DEV_EVENT_RIOTERL_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        /** 唯一标识符字段（字段：stuObjectIDs，类型：NET_MSG_OBJECT[]） */
        public NET_MSG_OBJECT[] stuObjectIDs = new NET_MSG_OBJECT[NET_MAX_OBJECT_LIST];
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[2];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 nSourceIndex（原生类型：int，严格对齐头文件顺序） */
        public int nSourceIndex;
        /** 设备编码、描述符或句柄信息（字段：szSourceDevice，类型：byte[]） */
        public byte[] szSourceDevice = new byte[MAX_PATH];
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        public NET_EXTENSION_INFO stuExtensionInfo = new NET_EXTENSION_INFO();
        /** 唯一标识符字段（字段：szSourceID，类型：byte[]） */
        public byte[] szSourceID = new byte[32];
        /** 图像内容或描述信息（字段：stuImageInfo，类型：NET_IMAGE_INFO_EX2[]） */
        public NET_IMAGE_INFO_EX2[] stuImageInfo = new NET_IMAGE_INFO_EX2[32];
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;
        public NET_EVENT_INFO_EXTEND stuEventInfoEx = new NET_EVENT_INFO_EXTEND();
        /** 图像内容或描述信息（字段：bSceneImage，类型：int） */
        public int bSceneImage;
        /** 图像内容或描述信息（字段：pstuSceneImage，类型：Pointer） */
        public Pointer pstuSceneImage;

        /**
         * 构造 DEV_EVENT_RIOTERL_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_RIOTERL_INFO() {
            for (int i = 0; i < stuObjectIDs.length; i++) stuObjectIDs[i] = new NET_MSG_OBJECT();
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuImageInfo.length; i++) stuImageInfo[i] = new NET_IMAGE_INFO_EX2();
        }
    }

    /** Pattern A: 火警事件 (0x0C) */
    class DEV_EVENT_FIRE_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_MSG_OBJECT stuObject = new NET_MSG_OBJECT();
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[2];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 nSourceIndex（原生类型：int，严格对齐头文件顺序） */
        public int nSourceIndex;
        /** 设备编码、描述符或句柄信息（字段：szSourceDevice，类型：byte[]） */
        public byte[] szSourceDevice = new byte[MAX_PATH];
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 图像内容或描述信息（字段：bSceneImage，类型：int） */
        public int bSceneImage;
        public SCENE_IMAGE_INFO_EX stuSceneImage = new SCENE_IMAGE_INFO_EX();

        /**
         * 构造 DEV_EVENT_FIRE_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_FIRE_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
        }
    }

    /** Pattern A: 斗殴事件 (0x0E) */
    class DEV_EVENT_FIGHT_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        /** 唯一标识符字段（字段：stuObjectIDs，类型：NET_MSG_OBJECT[]） */
        public NET_MSG_OBJECT[] stuObjectIDs = new NET_MSG_OBJECT[NET_MAX_OBJECT_LIST];
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[2];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 nSourceIndex（原生类型：int，严格对齐头文件顺序） */
        public int nSourceIndex;
        /** 设备编码、描述符或句柄信息（字段：szSourceDevice，类型：byte[]） */
        public byte[] szSourceDevice = new byte[MAX_PATH];
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        public NET_EXTENSION_INFO stuExtensionInfo = new NET_EXTENSION_INFO();
        /** 唯一标识符字段（字段：szSourceID，类型：byte[]） */
        public byte[] szSourceID = new byte[32];
        /** 类型编码或枚举值（字段：emActionType，类型：int） */
        public int emActionType;
        public SCENE_IMAGE_INFO stuSceneImage = new SCENE_IMAGE_INFO();
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;

        /**
         * 构造 DEV_EVENT_FIGHT_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_FIGHT_INFO() {
            for (int i = 0; i < stuObjectIDs.length; i++) stuObjectIDs[i] = new NET_MSG_OBJECT();
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
        }
    }

    /** Pattern A: 非法停车 (0x116) */
    class DEV_EVENT_PARKINGDETECTION_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_MSG_OBJECT stuObject = new NET_MSG_OBJECT();
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[2];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 nSourceIndex（原生类型：int，严格对齐头文件顺序） */
        public int nSourceIndex;
        /** 设备编码、描述符或句柄信息（字段：szSourceDevice，类型：byte[]） */
        public byte[] szSourceDevice = new byte[MAX_PATH];
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        public NET_EXTENSION_INFO stuExtensionInfo = new NET_EXTENSION_INFO();
        /** 大华 NetSDK 协议字段 szCustomParkNo（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szCustomParkNo = new byte[64];
        public NET_PRESET_POSITION stPosition = new NET_PRESET_POSITION();
        /** 视频通道编号或通道信息（字段：nCurChannelHFOV，类型：int） */
        public int nCurChannelHFOV;
        /** 视频通道编号或通道信息（字段：nCurChannelVFOV，类型：int） */
        public int nCurChannelVFOV;
        public SCENE_IMAGE_INFO_EX stuSceneImage = new SCENE_IMAGE_INFO_EX();
        /** 图像内容或描述信息（字段：stuImageInfo，类型：NET_IMAGE_INFO_EX2[]） */
        public NET_IMAGE_INFO_EX2[] stuImageInfo = new NET_IMAGE_INFO_EX2[32];
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;

        /**
         * 构造 DEV_EVENT_PARKINGDETECTION_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_PARKINGDETECTION_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuImageInfo.length; i++) stuImageInfo[i] = new NET_IMAGE_INFO_EX2();
        }
    }

    /** Pattern A: 异常奔跑 (0x112) */
    class DEV_EVENT_ABNORMALRUNDETECTION_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_MSG_OBJECT stuObject = new NET_MSG_OBJECT();
        /** 运行速度值（字段：dbSpeed，类型：double） */
        public double dbSpeed;
        /** 运行速度值（字段：dbTriggerSpeed，类型：double） */
        public double dbTriggerSpeed;
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 大华 NetSDK 协议字段 nTrackLineNum（原生类型：int，严格对齐头文件顺序） */
        public int nTrackLineNum;
        /** 大华 NetSDK 协议字段 TrackLine（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] TrackLine = new NET_POINT[NET_MAX_TRACK_LINE_NUM];
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** 类型编码或枚举值（字段：bRunType，类型：byte） */
        public byte bRunType;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[1];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 nSourceIndex（原生类型：int，严格对齐头文件顺序） */
        public int nSourceIndex;
        /** 设备编码、描述符或句柄信息（字段：szSourceDevice，类型：byte[]） */
        public byte[] szSourceDevice = new byte[MAX_PATH];
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;
        public NET_EVENT_INFO_EXTEND stuEventInfoEx = new NET_EVENT_INFO_EXTEND();
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：szReserved3，类型：byte[]） */
        public byte[] szReserved3 = new byte[4];
        /** 图像内容或描述信息（字段：pstuSceneImage，类型：Pointer） */
        public Pointer pstuSceneImage;

        /**
         * 构造 DEV_EVENT_ABNORMALRUNDETECTION_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_ABNORMALRUNDETECTION_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < TrackLine.length; i++) TrackLine[i] = new NET_POINT();
        }
    }

    /** Pattern A: 声音异常 (0x126) */
    class DEV_EVENT_IVS_AUDIO_ABNORMALDETECTION_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 nDecibel（原生类型：int，严格对齐头文件顺序） */
        public int nDecibel;
        /** 大华 NetSDK 协议字段 nFrequency（原生类型：int，严格对齐头文件顺序） */
        public int nFrequency;
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[2];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        public NET_RESOLUTION_INFO stuResolution = new NET_RESOLUTION_INFO();
    }

    /** Pattern A: 商铺占道经营 (0x246) */
    class DEV_EVENT_SHOPPRESENCE_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_MSG_OBJECT stuObject = new NET_MSG_OBJECT();
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[2];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 nSourceIndex（原生类型：int，严格对齐头文件顺序） */
        public int nSourceIndex;
        /** 设备编码、描述符或句柄信息（字段：szSourceDevice，类型：byte[]） */
        public byte[] szSourceDevice = new byte[MAX_PATH];
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[64];
        /** 事件类型或事件数据节点（字段：emEventLevel，类型：int） */
        public int emEventLevel;
        /** 大华 NetSDK 协议字段 szShopAddress（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szShopAddress = new byte[256];
        /** 纬度坐标（字段：nViolationDuration，类型：int） */
        public int nViolationDuration;
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT[] stuObjects = new NET_MSG_OBJECT[HDBJ_MAX_OBJECTS_NUM];
        /** 唯一标识符字段（字段：szSourceID，类型：byte[]） */
        public byte[] szSourceID = new byte[32];
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;
        public SCENE_IMAGE_INFO_EX stuSceneImage = new SCENE_IMAGE_INFO_EX();

        /**
         * 构造 DEV_EVENT_SHOPPRESENCE_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_SHOPPRESENCE_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT();
        }
    }

    /** Pattern A: 人脸检测 (0x1A) — 仅读取标准前缀至 stuFaces */
    class DEV_EVENT_FACEDETECT_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_MSG_OBJECT stuObject = new NET_MSG_OBJECT();
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：reserved，类型：byte[]） */
        public byte[] reserved = new byte[2];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 设备序列号（SN）（字段：szSnapDevAddress，类型：byte[]） */
        public byte[] szSnapDevAddress = new byte[MAX_PATH];
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        /** 以毫秒为单位的时间参数（字段：emSex，类型：int） */
        public int emSex;
        /** 大华 NetSDK 协议字段 nAge（原生类型：int，严格对齐头文件顺序） */
        public int nAge;
        /** 唯一标识符字段（字段：nFeatureValidNum，类型：int） */
        public int nFeatureValidNum;
        /** 大华 NetSDK 协议字段 emFeature（原生类型：int[]，严格对齐头文件顺序） */
        public int[] emFeature = new int[NET_MAX_FACEDETECT_FEATURE_NUM];
        /** 设备序列号（SN）（字段：nFacesNum，类型：int） */
        public int nFacesNum;
        /** 大华 NetSDK 协议字段 stuFaces（原生类型：NET_FACE_INFO[]，严格对齐头文件顺序） */
        public NET_FACE_INFO[] stuFaces = new NET_FACE_INFO[10];

        /**
         * 构造 DEV_EVENT_FACEDETECT_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_FACEDETECT_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuFaces.length; i++) stuFaces[i] = new NET_FACE_INFO();
        }
    }

    /** Pattern A: 交通违章停车 (0x108，含 byPreAlarm) */
    class DEV_EVENT_TRAFFIC_PARKING_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved1，类型：byte[]） */
        public byte[] bReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_MSG_OBJECT stuObject = new NET_MSG_OBJECT();
        public NET_MSG_OBJECT stuVehicle = new NET_MSG_OBJECT();
        /** 大华 NetSDK 协议字段 nLane（原生类型：int，严格对齐头文件顺序） */
        public int nLane;
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：reserved，类型：byte[]） */
        public byte[] reserved = new byte[2];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        public NET_TIME_EX stuStartParkingTime = new NET_TIME_EX();
        /** 大华 NetSDK 协议字段 nSequence（原生类型：int，严格对齐头文件顺序） */
        public int nSequence;
        /** 周期执行或轮询时间间隔（字段：nAlarmIntervalTime，类型：int） */
        public int nAlarmIntervalTime;
        /** 时间戳或时间格式化值（字段：nParkingAllowedTime，类型：int） */
        public int nParkingAllowedTime;
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        public NET_RESOLUTION_INFO stuResolution = new NET_RESOLUTION_INFO();
        /** 告警类型、等级或原始报文（字段：bIsExistAlarmRecord，类型：int） */
        public int bIsExistAlarmRecord;
        /** 尺寸、容量或缓冲字节大小（字段：dwAlarmRecordSize，类型：int） */
        public int dwAlarmRecordSize;
        /** 告警类型、等级或原始报文（字段：szAlarmRecordPath，类型：byte[]） */
        public byte[] szAlarmRecordPath = new byte[NET_COMMON_STRING_256];
        /** 文件路径或接口路径（字段：szFTPPath，类型：byte[]） */
        public byte[] szFTPPath = new byte[NET_COMMON_STRING_256];
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 告警类型、等级或原始报文（字段：byPreAlarm，类型：byte） */
        public byte byPreAlarm;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved2，类型：byte[]） */
        public byte[] bReserved2 = new byte[3];
        public NET_GPS_INFO stuGPSInfo = new NET_GPS_INFO();
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;
        /** 唯一标识符字段（字段：nPresetID，类型：int） */
        public int nPresetID;
        /** 设备序列号（SN）（字段：szSN，类型：byte[]） */
        public byte[] szSN = new byte[32];
        /** 设备序列号（SN）（字段：emViolationSnapSource，类型：int） */
        public int emViolationSnapSource;
        /** 大华 NetSDK 协议字段 bIsStrictArea（原生类型：int，严格对齐头文件顺序） */
        public int bIsStrictArea;
        /** 图像内容或描述信息（字段：pstuSceneImage，类型：Pointer） */
        public Pointer pstuSceneImage;

        /**
         * 构造 DEV_EVENT_TRAFFIC_PARKING_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_TRAFFIC_PARKING_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
        }
    }

    /** Pattern A: 交通路口/卡口 (0x17 / 0x120) — 读取至 stuVehicle */
    class DEV_EVENT_TRAFFICJUNCTION_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 byMainSeatBelt（原生类型：byte，严格对齐头文件顺序） */
        public byte byMainSeatBelt;
        /** 大华 NetSDK 协议字段 bySlaveSeatBelt（原生类型：byte，严格对齐头文件顺序） */
        public byte bySlaveSeatBelt;
        /** 目标检测矩形框坐标（字段：byVehicleDirection，类型：byte） */
        public byte byVehicleDirection;
        /** 当前状态机值或运行时状态（字段：byOpenStrobeState，类型：byte） */
        public byte byOpenStrobeState;
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_MSG_OBJECT stuObject = new NET_MSG_OBJECT();
        /** 大华 NetSDK 协议字段 nLane（原生类型：int，严格对齐头文件顺序） */
        public int nLane;
        /** 大华 NetSDK 协议字段 dwBreakingRule（原生类型：int，严格对齐头文件顺序） */
        public int dwBreakingRule;
        public NET_TIME_EX RedLightUTC = new NET_TIME_EX();
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 nSequence（原生类型：int，严格对齐头文件顺序） */
        public int nSequence;
        /** 运行速度值（字段：nSpeed，类型：int） */
        public int nSpeed;
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** 目标检测矩形框坐标（字段：byDirection，类型：byte） */
        public byte byDirection;
        /** 当前状态机值或运行时状态（字段：byLightState，类型：byte） */
        public byte byLightState;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte） */
        public byte byReserved;
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        public NET_MSG_OBJECT stuVehicle = new NET_MSG_OBJECT();
    }

    /** Pattern B: 垃圾暴露检测 (0x25F) */
    class DEV_EVENT_GARBAGE_EXPOSURE_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT[] stuObjects = new NET_MSG_OBJECT[HDBJ_MAX_OBJECTS_NUM];
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[64];
        /** 纬度坐标（字段：nViolationDuration，类型：int） */
        public int nViolationDuration;
        /** 唯一标识符字段（字段：szSourceID，类型：byte[]） */
        public byte[] szSourceID = new byte[32];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;
        public NET_EVENT_INFO_EXTEND stuEventInfoEx = new NET_EVENT_INFO_EXTEND();
        public SCENE_IMAGE_INFO_EX stuSceneImage = new SCENE_IMAGE_INFO_EX();

        /**
         * 构造 DEV_EVENT_GARBAGE_EXPOSURE_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_GARBAGE_EXPOSURE_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT();
        }
    }

    /** Pattern B: 垃圾桶满溢 (0x260) */
    class DEV_EVENT_DUSTBIN_OVER_FLOW_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT[] stuObjects = new NET_MSG_OBJECT[HDBJ_MAX_OBJECTS_NUM];
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[64];
        /** 纬度坐标（字段：nViolationDuration，类型：int） */
        public int nViolationDuration;
        /** 唯一标识符字段（字段：szSourceID，类型：byte[]） */
        public byte[] szSourceID = new byte[32];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;
        /** 唯一标识符字段（字段：nRuleId，类型：int） */
        public int nRuleId;
        /** 数据长度或元素个数（字段：szRuleName，类型：byte[]） */
        public byte[] szRuleName = new byte[128];
        public NET_EVENT_INFO_EXTEND stuEventInfoEx = new NET_EVENT_INFO_EXTEND();
        public SCENE_IMAGE_INFO_EX stuSceneImage = new SCENE_IMAGE_INFO_EX();

        /**
         * 构造 DEV_EVENT_DUSTBIN_OVER_FLOW_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_DUSTBIN_OVER_FLOW_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT();
        }
    }

    /** Pattern B: 门前脏乱 (0x261) */
    class DEV_EVENT_DOOR_FRONT_DIRTY_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT[] stuObjects = new NET_MSG_OBJECT[HDBJ_MAX_OBJECTS_NUM];
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;

        /**
         * 构造 DEV_EVENT_DOOR_FRONT_DIRTY_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_DOOR_FRONT_DIRTY_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT();
        }
    }

    /** Pattern B: 沿街晾晒 (0x347) */
    class DEV_EVENT_STREET_SUNCURE_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[NET_COMMON_STRING_128];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT[] stuObjects = new NET_MSG_OBJECT[HDBJ_MAX_OBJECTS_NUM];
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[NET_COMMON_STRING_64];
        /** 纬度坐标（字段：nViolationDuration，类型：int） */
        public int nViolationDuration;
        /** 唯一标识符字段（字段：szSourceID，类型：byte[]） */
        public byte[] szSourceID = new byte[NET_COMMON_STRING_32];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 szShopAddress（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szShopAddress = new byte[64];
        public SCENE_IMAGE_INFO_EX stuSceneImage = new SCENE_IMAGE_INFO_EX();
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;

        /**
         * 构造 DEV_EVENT_STREET_SUNCURE_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_STREET_SUNCURE_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT();
        }
    }

    /** Pattern B: 户外广告 (0x348) */
    class DEV_EVENT_OUTDOOR_ADVERTISEMENT_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[NET_COMMON_STRING_128];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT[] stuObjects = new NET_MSG_OBJECT[HDBJ_MAX_OBJECTS_NUM];
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;

        /**
         * 构造 DEV_EVENT_OUTDOOR_ADVERTISEMENT_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_OUTDOOR_ADVERTISEMENT_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT();
        }
    }

    /** Pattern B: 乱堆物料 (0x349) */
    class DEV_EVENT_HUDDLE_MATERIAL_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[NET_COMMON_STRING_128];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT[] stuObjects = new NET_MSG_OBJECT[HDBJ_MAX_OBJECTS_NUM];
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[NET_COMMON_STRING_64];
        /** 纬度坐标（字段：nViolationDuration，类型：int） */
        public int nViolationDuration;
        /** 唯一标识符字段（字段：szSourceID，类型：byte[]） */
        public byte[] szSourceID = new byte[NET_COMMON_STRING_32];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        public SCENE_IMAGE_INFO_EX stuSceneImage = new SCENE_IMAGE_INFO_EX();
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;

        /**
         * 构造 DEV_EVENT_HUDDLE_MATERIAL_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_HUDDLE_MATERIAL_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT();
        }
    }

    /** Pattern B: 流动摊贩 (0x24E) */
    class DEV_EVENT_FLOWBUSINESS_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[64];
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 纬度坐标（字段：nViolationDuration，类型：int） */
        public int nViolationDuration;
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT[] stuObjects = new NET_MSG_OBJECT[HDBJ_MAX_OBJECTS_NUM];
        /** 唯一标识符字段（字段：szSourceID，类型：byte[]） */
        public byte[] szSourceID = new byte[32];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;

        /**
         * 构造 DEV_EVENT_FLOWBUSINESS_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_FLOWBUSINESS_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT();
        }
    }

    /** Pattern B: 城市机动车违停 (0x24F，含 emPreAlarm) */
    class DEV_EVENT_CITY_MOTORPARKING_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT[] stuObjects = new NET_MSG_OBJECT[NET_MAX_OBJECT_NUM];
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[64];
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 大华 NetSDK 协议字段 nParkingDuration（原生类型：int，严格对齐头文件顺序） */
        public int nParkingDuration;
        /** 唯一标识符字段（字段：szSourceID，类型：byte[]） */
        public byte[] szSourceID = new byte[32];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 大华 NetSDK 协议字段 bPtzPosition（原生类型：int，严格对齐头文件顺序） */
        public int bPtzPosition;
        public PTZ_NORMALIZED_POSITION_UNIT stuPtzPosition = new PTZ_NORMALIZED_POSITION_UNIT();
        /** 业务状态编码或文本（字段：emMotorStatus，类型：int） */
        public int emMotorStatus;
        public SCENE_IMAGE_INFO stuSceneImage = new SCENE_IMAGE_INFO();
        /** 告警类型、等级或原始报文（字段：emPreAlarm，类型：int） */
        public int emPreAlarm;
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;

        /**
         * 构造 DEV_EVENT_CITY_MOTORPARKING_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_CITY_MOTORPARKING_INFO() {
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT();
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
        }
    }

    /** Pattern B: 城市非机动车违停 (0x250) */
    class DEV_EVENT_CITY_NONMOTORPARKING_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 告警类型、等级或原始报文（字段：nAlarmNum，类型：int） */
        public int nAlarmNum;
        /** 大华 NetSDK 协议字段 nNoMotorNum（原生类型：int，严格对齐头文件顺序） */
        public int nNoMotorNum;
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[64];
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        /** 纬度坐标（字段：nViolationDuration，类型：int） */
        public int nViolationDuration;
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT[] stuObjects = new NET_MSG_OBJECT[HDBJ_MAX_OBJECTS_NUM];
        /** 唯一标识符字段（字段：szSourceID，类型：byte[]） */
        public byte[] szSourceID = new byte[32];
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        public SCENE_IMAGE_INFO stuSceneImage = new SCENE_IMAGE_INFO();
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;

        /**
         * 构造 DEV_EVENT_CITY_NONMOTORPARKING_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_CITY_NONMOTORPARKING_INFO() {
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT();
        }
    }

    /** Pattern B: 智能动检(人) (0x279) */
    class DEV_EVENT_SMARTMOTION_HUMAN_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        /** 大华 NetSDK 协议字段 stuSmartRegion（原生类型：NET_MOTIONDETECT_REGION_INFO[]，严格对齐头文件顺序） */
        public NET_MOTIONDETECT_REGION_INFO[] stuSmartRegion = new NET_MOTIONDETECT_REGION_INFO[32];
        /** 大华 NetSDK 协议字段 nSmartRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nSmartRegionNum;
        /** 大华 NetSDK 协议字段 nHumanObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nHumanObjectNum;
        /** 大华 NetSDK 协议字段 stuHumanObject（原生类型：NET_SMARTDETECT_HUMAN_OBJECT[]，严格对齐头文件顺序） */
        public NET_SMARTDETECT_HUMAN_OBJECT[] stuHumanObject = new NET_SMARTDETECT_HUMAN_OBJECT[64];
        public NET_EVENT_INFO_EXTEND stuEventInfoEx = new NET_EVENT_INFO_EXTEND();
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[980];

        /**
         * 构造 DEV_EVENT_SMARTMOTION_HUMAN_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_SMARTMOTION_HUMAN_INFO() {
            for (int i = 0; i < stuSmartRegion.length; i++) stuSmartRegion[i] = new NET_MOTIONDETECT_REGION_INFO();
            for (int i = 0; i < stuHumanObject.length; i++) stuHumanObject[i] = new NET_SMARTDETECT_HUMAN_OBJECT();
        }
    }

    /** Pattern B: 智能动检(车) (0x27A) */
    class DEV_EVENT_SMARTMOTION_VEHICLE_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        /** 大华 NetSDK 协议字段 stuSmartRegion（原生类型：NET_MOTIONDETECT_REGION_INFO[]，严格对齐头文件顺序） */
        public NET_MOTIONDETECT_REGION_INFO[] stuSmartRegion = new NET_MOTIONDETECT_REGION_INFO[32];
        /** 大华 NetSDK 协议字段 nSmartRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nSmartRegionNum;
        /** 大华 NetSDK 协议字段 nVehicleObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nVehicleObjectNum;
        /** 大华 NetSDK 协议字段 stuVehicleObject（原生类型：NET_SMARTDETECT_VEHICLE_OBJECT[]，严格对齐头文件顺序） */
        public NET_SMARTDETECT_VEHICLE_OBJECT[] stuVehicleObject = new NET_SMARTDETECT_VEHICLE_OBJECT[64];
        public NET_EVENT_INFO_EXTEND stuEventInfoEx = new NET_EVENT_INFO_EXTEND();
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：bReserved，类型：byte[]） */
        public byte[] bReserved = new byte[980];

        /**
         * 构造 DEV_EVENT_SMARTMOTION_VEHICLE_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_SMARTMOTION_VEHICLE_INFO() {
            for (int i = 0; i < stuSmartRegion.length; i++) stuSmartRegion[i] = new NET_MOTIONDETECT_REGION_INFO();
            for (int i = 0; i < stuVehicleObject.length; i++) stuVehicleObject[i] = new NET_SMARTDETECT_VEHICLE_OBJECT();
        }
    }

    /** Pattern B: 渣土车未遮盖载货 (0x299) */
    class DEV_EVENT_DREGS_UNCOVERED_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        /** 类型编码或枚举值（字段：emClassType，类型：int） */
        public int emClassType;
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 stuDetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] stuDetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        public DREGS_UNCOVERED_VEHICLE_INFO stuVehicleInfo = new DREGS_UNCOVERED_VEHICLE_INFO();
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[1024];

        /**
         * 构造 DEV_EVENT_DREGS_UNCOVERED_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_DREGS_UNCOVERED_INFO() {
            for (int i = 0; i < stuDetectRegion.length; i++) stuDetectRegion[i] = new NET_POINT();
        }
    }

    /** Pattern C: 开放智能事件 (0x39D) */
    class DEV_EVENT_OPEN_INTELLI_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 编码、状态码或设备号（字段：szOpenCode，类型：byte[]） */
        public byte[] szOpenCode = new byte[32];
        /** 名称或展示标签（字段：szOpenName，类型：byte[]） */
        public byte[] szOpenName = new byte[128];
        /** 类型编码或枚举值（字段：szRuleType，类型：byte[]） */
        public byte[] szRuleType = new byte[32];
        /** 大华 NetSDK 协议字段 pstuOpenData（原生类型：Pointer，严格对齐头文件顺序） */
        public Pointer pstuOpenData;
        /** 以毫秒为单位的时间参数（字段：nObjectNums，类型：int） */
        public int nObjectNums;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_OPEN_INTELLI_OBJECT_INFO[]，严格对齐头文件顺序） */
        public NET_OPEN_INTELLI_OBJECT_INFO[] stuObjects = new NET_OPEN_INTELLI_OBJECT_INFO[100];
        public NET_OPEN_INTELLI_USER_DATA_INFO stuUserData = new NET_OPEN_INTELLI_USER_DATA_INFO();
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：szReserved，类型：byte[]） */
        public byte[] szReserved = new byte[1024];

        /**
         * 构造 DEV_EVENT_OPEN_INTELLI_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_OPEN_INTELLI_INFO() {
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_OPEN_INTELLI_OBJECT_INFO();
        }
    }

    /** Pattern D: 烟雾报警 (0x0D) — 精确读取至 stuSceneImage */
    class DEV_EVENT_SMOKE_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 唯一标识符字段（字段：nRuleID，类型：int） */
        public int nRuleID;
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        public NET_MSG_OBJECT stuObject = new NET_MSG_OBJECT();
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 事件类型或事件数据节点（字段：bEventAction，类型：byte） */
        public byte bEventAction;
        /** SDK 结构体协议保留填充字节（对齐 C 头文件布局）（字段：byReserved，类型：byte[]） */
        public byte[] byReserved = new byte[2];
        /** 图像内容或描述信息（字段：byImageIndex，类型：byte） */
        public byte byImageIndex;
        /** 设备序列号（SN）（字段：dwSnapFlagMask，类型：int） */
        public int dwSnapFlagMask;
        /** 累计计数或数量统计（字段：nOccurrenceCount，类型：int） */
        public int nOccurrenceCount;
        public EVENT_INTELLI_COMM_INFO stuIntelliCommInfo = new EVENT_INTELLI_COMM_INFO();
        public PTZ_SPACE_UNIT stuPtzPosition = new PTZ_SPACE_UNIT();
        /** 图像内容或描述信息（字段：bSceneImage，类型：int） */
        public int bSceneImage;
        public SCENE_IMAGE_INFO_EX stuSceneImage = new SCENE_IMAGE_INFO_EX();
    }

    /** Pattern D: 火情预警 (0x245) */
    class DEV_EVENT_FIREWARNING_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[NET_EVENT_NAME_LEN];
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 唯一标识符字段（字段：nFSID，类型：int） */
        public int nFSID;
        /** 类型编码或枚举值（字段：emPicType，类型：int） */
        public int emPicType;
        /** 大华 NetSDK 协议字段 bIsLeaveFireDetect（原生类型：int，严格对齐头文件顺序） */
        public int bIsLeaveFireDetect;
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;
    }

    /** Pattern D: 拉横幅 (0x23B) */
    class DEV_EVENT_BANNER_DETECTION_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[NET_EVENT_NAME_LEN];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 类型编码或枚举值（字段：emClassType，类型：int） */
        public int emClassType;
        public NET_EVENT_FILE_INFO stuFileInfo = new NET_EVENT_FILE_INFO();
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT[] stuObjects = new NET_MSG_OBJECT[32];
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 DetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] DetectRegion = new NET_POINT[NET_MAX_DETECT_REGION_NUM];
        /** 累计计数或数量统计（字段：nCount，类型：int） */
        public int nCount;
        /** 唯一标识符字段（字段：nPresetID，类型：int） */
        public int nPresetID;
        public NET_EXTENSION_INFO stuExtensionInfo = new NET_EXTENSION_INFO();
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;
        /** 图像内容或描述信息（字段：bSceneImage，类型：int） */
        public int bSceneImage;
        /** 图像内容或描述信息（字段：pstuSceneImage，类型：Pointer） */
        public Pointer pstuSceneImage;

        /**
         * 构造 DEV_EVENT_BANNER_DETECTION_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_BANNER_DETECTION_INFO() {
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT();
            for (int i = 0; i < DetectRegion.length; i++) DetectRegion[i] = new NET_POINT();
        }
    }

    /** Pattern D: 倒地报警 (0x177) */
    class DEV_EVENT_TUMBLE_DETECTION_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[NET_EVENT_NAME_LEN];
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        /** 以毫秒为单位的时间参数（字段：UTCMS，类型：int） */
        public int UTCMS;
        /** 类型编码或枚举值（字段：emClassType，类型：int） */
        public int emClassType;
        /** 唯一标识符字段（字段：nObjectID，类型：int） */
        public int nObjectID;
        /** 类型编码或枚举值（字段：szObjectType，类型：byte[]） */
        public byte[] szObjectType = new byte[NET_COMMON_STRING_16];
        public NET_RECT stuBoundingBox = new NET_RECT();
        /** 唯一标识符字段（字段：szSerialUUID，类型：byte[]） */
        public byte[] szSerialUUID = new byte[22];
        public SCENE_IMAGE_INFO stuSceneImage = new SCENE_IMAGE_INFO();
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;
    }

    /** Pattern D: 垃圾混投 (0x425) */
    class NET_DEV_EVENT_WASTE_MIXED_INVEST_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 szClass（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szClass = new byte[16];
        /** 唯一标识符字段（字段：nRuleID，类型：int） */
        public int nRuleID;
        /** 唯一标识符字段（字段：nGroupID，类型：int） */
        public int nGroupID;
        /** 累计计数或数量统计（字段：nCountInGroup，类型：int） */
        public int nCountInGroup;
        /** 大华 NetSDK 协议字段 nIndexInGroup（原生类型：int，严格对齐头文件顺序） */
        public int nIndexInGroup;
        /** 大华 NetSDK 协议字段 dbPTS（原生类型：double，严格对齐头文件顺序） */
        public double dbPTS;
        public NET_TIME_EX stuUTC = new NET_TIME_EX();
        /** 以毫秒为单位的时间参数（字段：nUTCMS，类型：int） */
        public int nUTCMS;
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        /** 唯一标识符字段（字段：nPresetID，类型：int） */
        public int nPresetID;
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[64];
        /** 设备序列号（SN）（字段：nObjectsNum，类型：int） */
        public int nObjectsNum;
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 stuDetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] stuDetectRegion = new NET_POINT[20];
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT[] stuObjects = new NET_MSG_OBJECT[64];
        /** 唯一标识符字段（字段：szSourceID，类型：byte[]） */
        public byte[] szSourceID = new byte[32];
        /** 数据长度或元素个数（字段：szRuleName，类型：byte[]） */
        public byte[] szRuleName = new byte[128];
        /** 唯一标识符字段（字段：nRuleId，类型：int） */
        public int nRuleId;
        /** 纬度坐标（字段：nViolationDuration，类型：int） */
        public int nViolationDuration;
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;

        /**
         * 构造 NET_DEV_EVENT_WASTE_MIXED_INVEST_INFO 实例并注入依赖或初始化状态。
         */
        public NET_DEV_EVENT_WASTE_MIXED_INVEST_INFO() {
            for (int i = 0; i < stuDetectRegion.length; i++) stuDetectRegion[i] = new NET_POINT();
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT();
        }
    }

    /** Pattern D: 垃圾桶未盖盖子 (0x373) */
    class DEV_EVENT_TRASH_WITHOUT_COVER_DETECTION_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 类型编码或枚举值（字段：emClassType，类型：int） */
        public int emClassType;
        /** 唯一标识符字段（字段：nRuleID，类型：int） */
        public int nRuleID;
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        /** 唯一标识符字段（字段：nGroupID，类型：int） */
        public int nGroupID;
        /** 累计计数或数量统计（字段：nCountInGroup，类型：int） */
        public int nCountInGroup;
        /** 大华 NetSDK 协议字段 nIndexInGroup（原生类型：int，严格对齐头文件顺序） */
        public int nIndexInGroup;
        /** 唯一标识符字段（字段：nPresetID，类型：int） */
        public int nPresetID;
        /** SDK 协议预留字节数组（对齐 C 结构体偏移）（字段：szReserved1，类型：byte[]） */
        public byte[] szReserved1 = new byte[4];
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：DH_MSG_OBJECT[]，严格对齐头文件顺序） */
        public DH_MSG_OBJECT[] stuObjects = new DH_MSG_OBJECT[128];
        public SCENE_IMAGE_INFO_EX stuSceneImage = new SCENE_IMAGE_INFO_EX();
        /** 图像内容或描述信息（字段：stuImageInfo，类型：NET_IMAGE_INFO_EX2[]） */
        public NET_IMAGE_INFO_EX2[] stuImageInfo = new NET_IMAGE_INFO_EX2[32];
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;

        /**
         * 构造 DEV_EVENT_TRASH_WITHOUT_COVER_DETECTION_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_TRASH_WITHOUT_COVER_DETECTION_INFO() {
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new DH_MSG_OBJECT();
            for (int i = 0; i < stuImageInfo.length; i++) stuImageInfo[i] = new NET_IMAGE_INFO_EX2();
        }
    }

    /** Pattern D: 道路损坏 (0x40E) */
    class DEV_EVENT_ROAD_DAMAGE_ALARM_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 szClass（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szClass = new byte[16];
        /** 唯一标识符字段（字段：nGroupID，类型：int） */
        public int nGroupID;
        /** 累计计数或数量统计（字段：nCountInGroup，类型：int） */
        public int nCountInGroup;
        /** 大华 NetSDK 协议字段 nIndexInGroup（原生类型：int，严格对齐头文件顺序） */
        public int nIndexInGroup;
        /** 以毫秒为单位的时间参数（字段：nUTCMS，类型：int） */
        public int nUTCMS;
        /** 大华 NetSDK 协议字段 dbPTS（原生类型：double，严格对齐头文件顺序） */
        public double dbPTS;
        public NET_TIME_EX stuUTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;
        /** 设备序列号（SN）（字段：nObjectsNum，类型：int） */
        public int nObjectsNum;
        /** 大华 NetSDK 协议字段 pstuObjects（原生类型：Pointer，严格对齐头文件顺序） */
        public Pointer pstuObjects;
    }

    /** Pattern D: 内涝积水 (0x46A) */
    class NET_DEV_EVENT_WATER_LOGGED_DETECTION_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        public NET_EVENT_INFO_EXTEND stuEventInfoEx = new NET_EVENT_INFO_EXTEND();
        public NET_TIME_EX stuUTC = new NET_TIME_EX();
        /** 唯一标识符字段（字段：nGroupID，类型：int） */
        public int nGroupID;
        /** 累计计数或数量统计（字段：nCountInGroup，类型：int） */
        public int nCountInGroup;
        /** 大华 NetSDK 协议字段 nIndexInGroup（原生类型：int，严格对齐头文件顺序） */
        public int nIndexInGroup;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 szClass（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szClass = new byte[16];
        /** 大华 NetSDK 协议字段 dbPTS（原生类型：double，严格对齐头文件顺序） */
        public double dbPTS;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT[] stuObjects = new NET_MSG_OBJECT[100];
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 大华 NetSDK 协议字段 stuDetectRegion（原生类型：NET_POINT_EX[]，严格对齐头文件顺序） */
        public NET_POINT_EX[] stuDetectRegion = new NET_POINT_EX[20];
        /** 唯一标识符字段（字段：nPresetID，类型：int） */
        public int nPresetID;
        /** 告警类型、等级或原始报文（字段：nAlarmLevel，类型：int） */
        public int nAlarmLevel;
        /** 告警类型、等级或原始报文（字段：nAlarmRatio，类型：int） */
        public int nAlarmRatio;
        /** 图像内容或描述信息（字段：nIndexInDataInSceneImage，类型：int） */
        public int nIndexInDataInSceneImage;

        /**
         * 构造 NET_DEV_EVENT_WATER_LOGGED_DETECTION_INFO 实例并注入依赖或初始化状态。
         */
        public NET_DEV_EVENT_WATER_LOGGED_DETECTION_INFO() {
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT();
            for (int i = 0; i < stuDetectRegion.length; i++) stuDetectRegion[i] = new NET_POINT_EX();
        }
    }

    /** Pattern D: 垃圾桶检测 (0x397) */
    class DEV_EVENT_DUSTBIN_DETECTION_INFO extends SdkStructure {
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 nAction（原生类型：int，严格对齐头文件顺序） */
        public int nAction;
        /** 名称或展示标签（字段：szName，类型：byte[]） */
        public byte[] szName = new byte[128];
        /** 大华 NetSDK 协议字段 szClass（原生类型：byte[]，严格对齐头文件顺序） */
        public byte[] szClass = new byte[16];
        /** 唯一标识符字段（字段：nGroupID，类型：int） */
        public int nGroupID;
        /** 累计计数或数量统计（字段：nCountInGroup，类型：int） */
        public int nCountInGroup;
        /** 大华 NetSDK 协议字段 nIndexInGroup（原生类型：int，严格对齐头文件顺序） */
        public int nIndexInGroup;
        /** 以毫秒为单位的时间参数（字段：nUTCMS，类型：int） */
        public int nUTCMS;
        /** 大华 NetSDK 协议字段 dbPTS（原生类型：double，严格对齐头文件顺序） */
        public double dbPTS;
        public NET_TIME_EX stuUTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        /** 大华 NetSDK 协议字段 nObjectNum（原生类型：int，严格对齐头文件顺序） */
        public int nObjectNum;
        /** 大华 NetSDK 协议字段 stuObjects（原生类型：NET_MSG_OBJECT_EX2[]，严格对齐头文件顺序） */
        public NET_MSG_OBJECT_EX2[] stuObjects = new NET_MSG_OBJECT_EX2[64];
        /** 大华 NetSDK 协议字段 stuDetectRegion（原生类型：NET_POINT[]，严格对齐头文件顺序） */
        public NET_POINT[] stuDetectRegion = new NET_POINT[20];
        /** 大华 NetSDK 协议字段 nDetectRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nDetectRegionNum;
        /** 唯一标识符字段（字段：nPresetID，类型：int） */
        public int nPresetID;
        /** 名称或展示标签（字段：szPresetName，类型：byte[]） */
        public byte[] szPresetName = new byte[64];
        /** 纬度坐标（字段：nViolationDuration，类型：int） */
        public int nViolationDuration;
        /** 唯一标识符字段（字段：szSourceID，类型：byte[]） */
        public byte[] szSourceID = new byte[32];
        /** 图像内容或描述信息（字段：pstuImageInfo，类型：Pointer） */
        public Pointer pstuImageInfo;
        /** 图像内容或描述信息（字段：nImageInfoNum，类型：int） */
        public int nImageInfoNum;

        /**
         * 构造 DEV_EVENT_DUSTBIN_DETECTION_INFO 实例并注入依赖或初始化状态。
         */
        public DEV_EVENT_DUSTBIN_DETECTION_INFO() {
            for (int i = 0; i < stuObjects.length; i++) stuObjects[i] = new NET_MSG_OBJECT_EX2();
            for (int i = 0; i < stuDetectRegion.length; i++) stuDetectRegion[i] = new NET_POINT();
        }
    }

    /** 普通报警：视频移动侦测 (lCommand = 0x218F) */
    class ALARM_MOTIONDETECT_INFO extends SdkStructure {
        /** 尺寸、容量或缓冲字节大小（字段：dwSize，类型：int） */
        public int dwSize;
        /** 视频通道编号或通道信息（字段：nChannelID，类型：int） */
        public int nChannelID;
        /** 大华 NetSDK 协议字段 PTS（原生类型：double，严格对齐头文件顺序） */
        public double PTS;
        public NET_TIME_EX UTC = new NET_TIME_EX();
        /** 事件类型或事件数据节点（字段：nEventID，类型：int） */
        public int nEventID;
        /** 事件类型或事件数据节点（字段：nEventAction，类型：int） */
        public int nEventAction;
        /** 大华 NetSDK 协议字段 nRegionNum（原生类型：int，严格对齐头文件顺序） */
        public int nRegionNum;
        /** 大华 NetSDK 协议字段 stuRegion（原生类型：NET_MOTIONDETECT_REGION_INFO[]，严格对齐头文件顺序） */
        public NET_MOTIONDETECT_REGION_INFO[] stuRegion = new NET_MOTIONDETECT_REGION_INFO[32];
        /** 大华 NetSDK 协议字段 bSmartMotionEnable（原生类型：int，严格对齐头文件顺序） */
        public int bSmartMotionEnable;
        /** 类型编码或枚举值（字段：nDetectTypeNum，类型：int） */
        public int nDetectTypeNum;
        /** 类型编码或枚举值（字段：emDetectType，类型：int[]） */
        public int[] emDetectType = new int[32];
        public NET_EVENT_INFO_EXTEND stuEventInfoEx = new NET_EVENT_INFO_EXTEND();
        public NET_GPS_STATUS_INFO stuGPSStatusInfo = new NET_GPS_STATUS_INFO();

        /**
         * 构造 ALARM_MOTIONDETECT_INFO 实例并注入依赖或初始化状态。
         */
        public ALARM_MOTIONDETECT_INFO() {
            for (int i = 0; i < stuRegion.length; i++) {
                stuRegion[i] = new NET_MOTIONDETECT_REGION_INFO();
            }
            this.dwSize = this.size();
        }
    }
}
