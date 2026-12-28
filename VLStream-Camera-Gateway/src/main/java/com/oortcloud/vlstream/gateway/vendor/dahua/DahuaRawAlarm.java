package com.oortcloud.vlstream.gateway.vendor.dahua;

import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 在 NetSDK 原生回调线程中立即深拷贝出的不可变原始报警载荷（不持有任何原生 Pointer）
 */
@Slf4j
@Data
public class DahuaRawAlarm {

    // 计算并更新局部变量/状态 DEFAULT_OFFSET
    private static final ZoneOffset DEFAULT_OFFSET = ZoneOffset.ofHours(8);
    // 计算并更新局部变量/状态 ISO_SEC
    private static final java.time.format.DateTimeFormatter ISO_SEC =
            // 调用 java.time.format.DateTimeFormatter.ofPattern 执行当前步骤处理
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    /** 告警类型、等级或原始报文（字段：dwAlarmType，类型：int） */
    private int dwAlarmType;
    /** 事件类型或事件数据节点（字段：eventId，类型：int） */
    private int eventId;
    private int channel; // 0-based from SDK
    private int action; // 0=Pulse, 1=Start, 2=Stop
    /** 告警类型、等级或原始报文（字段：preAlarm，类型：boolean） */
    private boolean preAlarm;
    /** 名称或展示标签（字段：szName，类型：String） */
    private String szName;
    /** 编码、状态码或设备号（字段：openCode，类型：String） */
    private String openCode;
    /** 名称或展示标签（字段：openName，类型：String） */
    private String openName;
    /** 类型编码或枚举值（字段：openRuleType，类型：String） */
    private String openRuleType;
    /** 事件类型或事件数据节点（字段：realEventType，类型：String） */
    private String realEventType;
    /** 车辆牌照号或设备标识（字段：plateText，类型：String） */
    private String plateText;
    /** 事件类型或事件数据节点（字段：eventTime，类型：String） */
    private String eventTime;
    /** 类型编码或枚举值（字段：sourceType，类型：String） */
    private String sourceType = "AI_EVENT";
    private Integer eventConfidence; // 0~100 when present
    // 计算并更新局部变量/状态 targets
    private List<RawTarget> targets = new ArrayList<>();
    /** 原始二进制字节缓冲（字段：pictureBytes，类型：byte[]） */
    private byte[] pictureBytes;
    /** 字段 rawSummary（类型：String） */
    private String rawSummary;

    /** 承载 DahuaRawAlarm 内部子结构 RawTarget 的数据或回调契约（类）。 */
    @Data
    public static class RawTarget {
        /** 类型编码或枚举值（字段：targetType，类型：String） */
        private String targetType;
        /** 唯一标识符字段（字段：targetId，类型：String） */
        private String targetId;
        /** 字段 left（类型：long） */
        private long left;
        /** 字段 top（类型：long） */
        private long top;
        /** 字段 right（类型：long） */
        private long right;
        /** 字段 bottom（类型：long） */
        private long bottom;
        private Integer confidence; // 0~255 (NET_MSG_OBJECT) or 0~100
        /** 识别置信度分数（字段：confidenceScale，类型：int） */
        private int confidenceScale = 255;
        /** 字段 text（类型：String） */
        private String text;
    }

    public static DahuaRawAlarm copyFromNetSdk(int dwAlarmType, Pointer pAlarmInfo, Pointer pBuffer,
                                               int dwBufSize, int pictureMaxBytes) {
        // 计算并更新局部变量/状态 raw
        DahuaRawAlarm raw = new DahuaRawAlarm();
        // 调用 raw.setDwAlarmType 执行当前步骤处理
        raw.setDwAlarmType(dwAlarmType);
        // 计算并更新局部变量/状态 allBuf
        byte[] allBuf = readBuffer(pBuffer, dwBufSize, pictureMaxBytes);
        /** 字段 sceneSlice（类型：byte[]） */
        byte[] sceneSlice = null;

        // 条件分支判断：满足 pAlarmInfo != null 时执行对应业务处理
        if (pAlarmInfo != null) {
            // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
            try {
                // 计算并更新局部变量/状态 sceneSlice
                sceneSlice = extractByAlarmType(raw, dwAlarmType, pAlarmInfo, allBuf);
            // 捕获 Throwable 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
            } catch (Throwable ex) {
                // 记录告警日志，提示限流、降级、重试或非法请求事件
                log.warn("[大华NetSDK] 解析事件结构体异常 dwAlarmType=0x{}: {}",
                        // 调用 Integer.toHexString 执行当前步骤处理
                        Integer.toHexString(dwAlarmType), ex.getMessage());
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(safeChannelPrefix(pAlarmInfo));
            }
        }

        // 条件分支判断：满足 sceneSlice != null && sceneSlice.length > 0 时执行对应业务处理
        if (sceneSlice != null && sceneSlice.length > 0) {
            // 调用 raw.setPictureBytes 执行当前步骤处理
            raw.setPictureBytes(sceneSlice);
        } else if (allBuf != null && allBuf.length > 0) {
            // 调用 raw.setPictureBytes 执行当前步骤处理
            raw.setPictureBytes(allBuf);
        }
        // 空值/缺失保护校验：当 raw.getEventTime() == null 时提前返回或走兜底分支
        if (raw.getEventTime() == null) {
            // 调用 raw.setEventTime 执行当前步骤处理
            raw.setEventTime(OffsetDateTime.now(DEFAULT_OFFSET).format(ISO_SEC));
        }
        raw.setRawSummary("dwAlarmType=0x" + String.format("%08X", dwAlarmType)
                + ",ch=" + raw.getChannel() + ",action=" + raw.getAction()
                + (raw.getSzName() != null ? ",name=" + raw.getSzName() : "")
                + (raw.getOpenRuleType() != null ? ",ruleType=" + raw.getOpenRuleType() : "")
                + (raw.getRealEventType() != null ? ",realEventType=" + raw.getRealEventType() : ""));
        // 返回当前处理结果：raw
        return raw;
    }

    /**
     * 深拷贝大华动检扩展事件结构体快照。
     * @param pStuEvent 参数（Pointer）
     * @return 处理结果（static DahuaRawAlarm）
     */
    public static DahuaRawAlarm copyMotionDetect(Pointer pStuEvent) {
        // 计算并更新局部变量/状态 raw
        DahuaRawAlarm raw = new DahuaRawAlarm();
        // 调用 raw.setDwAlarmType 执行当前步骤处理
        raw.setDwAlarmType(DahuaNetSdkLib.NET_EVENT_MOTIONDETECT);
        // 调用 raw.setSourceType 执行当前步骤处理
        raw.setSourceType("NORMAL_ALARM");
        // 调用 raw.setSzName 执行当前步骤处理
        raw.setSzName("VideoMotion");
        // 条件分支判断：满足 pStuEvent != null 时执行对应业务处理
        if (pStuEvent != null) {
            // 计算并更新局部变量/状态 info
            DahuaNetSdkLib.ALARM_MOTIONDETECT_INFO info =
                    // 调用 readStruct 执行当前步骤处理
                    readStruct(DahuaNetSdkLib.ALARM_MOTIONDETECT_INFO.class, pStuEvent);
            // 调用 raw.setEventId 执行当前步骤处理
            raw.setEventId(info.nEventID);
            // 调用 raw.setChannel 执行当前步骤处理
            raw.setChannel(Math.max(0, info.nChannelID));
            // 调用 raw.setAction 执行当前步骤处理
            raw.setAction(info.nEventAction);
            // 调用 raw.setEventTime 执行当前步骤处理
            raw.setEventTime(formatTime(info.UTC));
        // 默认/回退分支：前述条件均未命中时执行
        } else {
            // 调用 raw.setEventTime 执行当前步骤处理
            raw.setEventTime(OffsetDateTime.now(DEFAULT_OFFSET).format(ISO_SEC));
        }
        // 调用 raw.setRawSummary 执行当前步骤处理
        raw.setRawSummary("lCommand=0x218F,ch=" + raw.getChannel() + ",action=" + raw.getAction());
        // 返回当前处理结果：raw
        return raw;
    }

    /**
     * 按大华 dwAlarmType 分支读取对应原生结构体并提取抓拍图像缓冲。
     * @param raw 参数（DahuaRawAlarm）
     * @param dwAlarmType 参数（int）
     * @param pAlarmInfo 参数（Pointer）
     * @param allBuf 参数（byte[]）
     * @return 处理结果（static byte[]）
     */
    private static byte[] extractByAlarmType(DahuaRawAlarm raw, int dwAlarmType, Pointer pAlarmInfo, byte[] allBuf) {
        // 按枚举、事件码或指令类型分派到对应处理分支
        switch (dwAlarmType) {
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_CROSSLINEDETECTION,
            case DahuaNetSdkLib.EVENT_IVS_CROSSLINEDETECTION,
                 DahuaNetSdkLib.EVENT_IVS_CROSSLINEDETECTION_EX -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_CROSSLINE_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_CROSSLINE_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 条件分支判断：满足 s.nConfidence > 0 && s.nConfidence <= 100 时执行对应业务处理
                if (s.nConfidence > 0 && s.nConfidence <= 100) {
                    // 调用 raw.setEventConfidence 执行当前步骤处理
                    raw.setEventConfidence(s.nConfidence);
                }
                // 调用 addMsgObject 执行当前步骤处理
                addMsgObject(raw, s.stuObject, "OBJECT");
                // 计算并更新局部变量/状态 img
                byte[] img = sliceSceneEx(s.stuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Ptr(s.pImag
                return img != null ? img : sliceImageEx2Ptr(s.pImageArray, s.nImageNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_CROSSREGIONDETECTION
            case DahuaNetSdkLib.EVENT_IVS_CROSSREGIONDETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_CROSSREGION_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_CROSSREGION_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setRealEventType 执行当前步骤处理
                raw.setRealEventType(DahuaNetSdkLib.str(s.szRealEventType));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObject 执行当前步骤处理
                addMsgObject(raw, s.stuObject, "OBJECT");
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjectIDs, s.nObjectNum, "OBJECT");
                // 返回当前处理结果：sliceSceneEx(s.stuSceneImage, allBuf)
                return sliceSceneEx(s.stuSceneImage, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_LEFTDETECTION
            case DahuaNetSdkLib.EVENT_IVS_LEFTDETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_LEFT_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_LEFT_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObject 执行当前步骤处理
                addMsgObject(raw, s.stuObject, "OBJECT");
                // 计算并更新局部变量/状态 img
                byte[] img = sliceSceneEx(s.stuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Array(s.stu
                return img != null ? img : sliceImageEx2Array(s.stuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_TAKENAWAYDETECTION
            case DahuaNetSdkLib.EVENT_IVS_TAKENAWAYDETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_TAKENAWAYDETECTION_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_TAKENAWAYDETECTION_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObject 执行当前步骤处理
                addMsgObject(raw, s.stuObject, "OBJECT");
                // 返回当前处理结果：sliceImageEx2Array(s.stuImageInfo, s.nImageI
                return sliceImageEx2Array(s.stuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_STAYDETECTION
            case DahuaNetSdkLib.EVENT_IVS_STAYDETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_STAY_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_STAY_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addDhMsgObject 执行当前步骤处理
                addDhMsgObject(raw, s.stuObject, "OBJECT");
                // 计算并更新局部变量/状态 count
                int count = Math.min(Math.max(0, s.nObjectNum), s.stuObjectIDs.length);
                // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
                for (int i = 0; i < count; i++) {
                    // 调用 addDhMsgObject 执行当前步骤处理
                    addDhMsgObject(raw, s.stuObjectIDs[i], "OBJECT");
                }
                // 返回当前处理结果：null
                return null;
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_WANDERDETECTION
            case DahuaNetSdkLib.EVENT_IVS_WANDERDETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_WANDER_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_WANDER_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjectIDs, s.nObjectNum, "PERSON");
                // 计算并更新局部变量/状态 img
                byte[] img = s.bSceneImage != 0 ? sliceSceneExPtr(s.pstuSceneImage, allBuf) : null;
                // 返回当前处理结果：img != null ? img : sliceImageEx2Array(s.stu
                return img != null ? img : sliceImageEx2Array(s.stuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_RIOTERDETECTION
            case DahuaNetSdkLib.EVENT_IVS_RIOTERDETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_RIOTERL_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_RIOTERL_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjectIDs, s.nObjectNum, "PERSON");
                // 计算并更新局部变量/状态 img
                byte[] img = s.bSceneImage != 0 ? sliceSceneExPtr(s.pstuSceneImage, allBuf) : null;
                // 返回当前处理结果：img != null ? img : sliceImageEx2Array(s.stu
                return img != null ? img : sliceImageEx2Array(s.stuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_FIREDETECTION
            case DahuaNetSdkLib.EVENT_IVS_FIREDETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_FIRE_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_FIRE_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObject 执行当前步骤处理
                addMsgObject(raw, s.stuObject, "OBJECT");
                // 返回当前处理结果：s.bSceneImage != 0 ? sliceSceneEx(s.stuScene
                return s.bSceneImage != 0 ? sliceSceneEx(s.stuSceneImage, allBuf) : null;
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_SMOKEDETECTION
            case DahuaNetSdkLib.EVENT_IVS_SMOKEDETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_SMOKE_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_SMOKE_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObject 执行当前步骤处理
                addMsgObject(raw, s.stuObject, "OBJECT");
                // 返回当前处理结果：s.bSceneImage != 0 ? sliceSceneEx(s.stuScene
                return s.bSceneImage != 0 ? sliceSceneEx(s.stuSceneImage, allBuf) : null;
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_FIREWARNING
            case DahuaNetSdkLib.EVENT_IVS_FIREWARNING -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_FIREWARNING_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_FIREWARNING_INFO.class, pAlarmInfo);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.stuFileInfo.stuFileTime));
                // 返回当前处理结果：sliceImageEx2Ptr(s.pstuImageInfo, s.nImageIn
                return sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_FIGHTDETECTION
            case DahuaNetSdkLib.EVENT_IVS_FIGHTDETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_FIGHT_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_FIGHT_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjectIDs, s.nObjectNum, "PERSON");
                // 计算并更新局部变量/状态 img
                byte[] img = sliceScene(s.stuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Ptr(s.pstuI
                return img != null ? img : sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_PARKINGDETECTION
            case DahuaNetSdkLib.EVENT_IVS_PARKINGDETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_PARKINGDETECTION_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_PARKINGDETECTION_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObject 执行当前步骤处理
                addMsgObject(raw, s.stuObject, "VEHICLE");
                // 计算并更新局部变量/状态 img
                byte[] img = sliceSceneEx(s.stuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Array(s.stu
                return img != null ? img : sliceImageEx2Array(s.stuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_TRAFFIC_PARKING
            case DahuaNetSdkLib.EVENT_IVS_TRAFFIC_PARKING -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_TRAFFIC_PARKING_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_TRAFFIC_PARKING_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setPreAlarm 执行当前步骤处理
                raw.setPreAlarm(s.byPreAlarm == 1);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObject 执行当前步骤处理
                addMsgObject(raw, s.stuVehicle, "VEHICLE");
                // 调用 addMsgObject 执行当前步骤处理
                addMsgObject(raw, s.stuObject, "VEHICLE");
                // 计算并更新局部变量/状态 img
                byte[] img = sliceSceneExPtr(s.pstuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Ptr(s.pstuI
                return img != null ? img : sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_TRAFFICJUNCTION,
            case DahuaNetSdkLib.EVENT_IVS_TRAFFICJUNCTION,
                 DahuaNetSdkLib.EVENT_IVS_TRAFFIC_TOLLGATE -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_TRAFFICJUNCTION_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_TRAFFICJUNCTION_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 计算并更新局部变量/状态 plate
                String plate = DahuaNetSdkLib.str(s.stuObject.szText);
                // 空值/缺失保护校验：当 !plate.isEmpty() 时提前返回或走兜底分支
                if (!plate.isEmpty()) {
                    // 调用 raw.setPlateText 执行当前步骤处理
                    raw.setPlateText(plate);
                }
                // 调用 addMsgObject 执行当前步骤处理
                addMsgObject(raw, s.stuVehicle, "VEHICLE");
                // 调用 addMsgObject 执行当前步骤处理
                addMsgObject(raw, s.stuObject, "VEHICLE");
                // 返回当前处理结果：null
                return null;
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_ABNORMALRUNDETECTION
            case DahuaNetSdkLib.EVENT_IVS_ABNORMALRUNDETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_ABNORMALRUNDETECTION_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_ABNORMALRUNDETECTION_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObject 执行当前步骤处理
                addMsgObject(raw, s.stuObject, "PERSON");
                // 计算并更新局部变量/状态 img
                byte[] img = sliceSceneExPtr(s.pstuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Ptr(s.pstuI
                return img != null ? img : sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_AUDIO_ABNORMALDETECTION
            case DahuaNetSdkLib.EVENT_IVS_AUDIO_ABNORMALDETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_IVS_AUDIO_ABNORMALDETECTION_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_IVS_AUDIO_ABNORMALDETECTION_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 返回当前处理结果：null
                return null;
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_SHOPPRESENCE
            case DahuaNetSdkLib.EVENT_IVS_SHOPPRESENCE -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_SHOPPRESENCE_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_SHOPPRESENCE_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjects, s.nObjectNum, "OBJECT");
                // 空值/缺失保护校验：当 raw.getTargets().isEmpty() 时提前返回或走兜底分支
                if (raw.getTargets().isEmpty()) {
                    // 调用 addMsgObject 执行当前步骤处理
                    addMsgObject(raw, s.stuObject, "OBJECT");
                }
                // 计算并更新局部变量/状态 img
                byte[] img = sliceSceneEx(s.stuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Ptr(s.pstuI
                return img != null ? img : sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_FACEDETECT
            case DahuaNetSdkLib.EVENT_IVS_FACEDETECT -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_FACEDETECT_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_FACEDETECT_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.bEventAction & 0xff);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObject 执行当前步骤处理
                addMsgObject(raw, s.stuObject, "FACE");
                // 计算并更新局部变量/状态 faces
                int faces = Math.min(Math.max(0, s.nFacesNum), s.stuFaces.length);
                // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
                for (int i = 0; i < faces; i++) {
                    /** 字段 f（类型：DahuaNetSdkLib.NET_FACE_INFO） */
                    DahuaNetSdkLib.NET_FACE_INFO f = s.stuFaces[i];
                    addBoxTarget(raw, "FACE", f.nObjectID, f.BoundingBox.left.longValue(),
                            f.BoundingBox.top.longValue(), f.BoundingBox.right.longValue(),
                            // 调用 f.BoundingBox.bottom.longValue 执行当前步骤处理
                            f.BoundingBox.bottom.longValue(), null, 255, null);
                }
                // 返回当前处理结果：null
                return null;
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_GARBAGE_EXPOSURE
            case DahuaNetSdkLib.EVENT_IVS_GARBAGE_EXPOSURE -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_GARBAGE_EXPOSURE_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_GARBAGE_EXPOSURE_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjects, s.nObjectNum, "OBJECT");
                // 计算并更新局部变量/状态 img
                byte[] img = sliceSceneEx(s.stuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Ptr(s.pstuI
                return img != null ? img : sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_DUSTBIN_OVER_FLOW
            case DahuaNetSdkLib.EVENT_IVS_DUSTBIN_OVER_FLOW -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_DUSTBIN_OVER_FLOW_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_DUSTBIN_OVER_FLOW_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjects, s.nObjectNum, "OBJECT");
                // 计算并更新局部变量/状态 img
                byte[] img = sliceSceneEx(s.stuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Ptr(s.pstuI
                return img != null ? img : sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_DOOR_FRONT_DIRTY
            case DahuaNetSdkLib.EVENT_IVS_DOOR_FRONT_DIRTY -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_DOOR_FRONT_DIRTY_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_DOOR_FRONT_DIRTY_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjects, s.nObjectNum, "OBJECT");
                // 返回当前处理结果：null
                return null;
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_STREET_SUNCURE
            case DahuaNetSdkLib.EVENT_IVS_STREET_SUNCURE -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_STREET_SUNCURE_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_STREET_SUNCURE_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjects, s.nObjectNum, "OBJECT");
                // 计算并更新局部变量/状态 img
                byte[] img = sliceSceneEx(s.stuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Ptr(s.pstuI
                return img != null ? img : sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_OUTDOOR_ADVERTISEMENT
            case DahuaNetSdkLib.EVENT_IVS_OUTDOOR_ADVERTISEMENT -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_OUTDOOR_ADVERTISEMENT_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_OUTDOOR_ADVERTISEMENT_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjects, s.nObjectNum, "OBJECT");
                // 返回当前处理结果：null
                return null;
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_HUDDLE_MATERIAL
            case DahuaNetSdkLib.EVENT_IVS_HUDDLE_MATERIAL -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_HUDDLE_MATERIAL_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_HUDDLE_MATERIAL_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjects, s.nObjectNum, "OBJECT");
                // 计算并更新局部变量/状态 img
                byte[] img = sliceSceneEx(s.stuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Ptr(s.pstuI
                return img != null ? img : sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_FLOWBUSINESS
            case DahuaNetSdkLib.EVENT_IVS_FLOWBUSINESS -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_FLOWBUSINESS_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_FLOWBUSINESS_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjects, s.nObjectNum, "OBJECT");
                // 返回当前处理结果：sliceImageEx2Ptr(s.pstuImageInfo, s.nImageIn
                return sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_CITY_MOTORPARKING
            case DahuaNetSdkLib.EVENT_IVS_CITY_MOTORPARKING -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_CITY_MOTORPARKING_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_CITY_MOTORPARKING_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setPreAlarm 执行当前步骤处理
                raw.setPreAlarm(s.emPreAlarm == 1);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjects, s.nObjectNum, "VEHICLE");
                // 计算并更新局部变量/状态 img
                byte[] img = sliceScene(s.stuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Ptr(s.pstuI
                return img != null ? img : sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_CITY_NONMOTORPARKING
            case DahuaNetSdkLib.EVENT_IVS_CITY_NONMOTORPARKING -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_CITY_NONMOTORPARKING_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_CITY_NONMOTORPARKING_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjects, s.nObjectNum, "VEHICLE");
                // 计算并更新局部变量/状态 img
                byte[] img = sliceScene(s.stuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Ptr(s.pstuI
                return img != null ? img : sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_ALARM_SMARTMOTION_HUMAN
            case DahuaNetSdkLib.EVENT_ALARM_SMARTMOTION_HUMAN -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_SMARTMOTION_HUMAN_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_SMARTMOTION_HUMAN_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 计算并更新局部变量/状态 count
                int count = Math.min(Math.max(0, s.nHumanObjectNum), s.stuHumanObject.length);
                // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
                for (int i = 0; i < count; i++) {
                    /** 字段 h（类型：DahuaNetSdkLib.NET_SMARTDETECT_HUMAN_OBJECT） */
                    DahuaNetSdkLib.NET_SMARTDETECT_HUMAN_OBJECT h = s.stuHumanObject[i];
                    addBoxTarget(raw, "PERSON", h.nHumanID, h.stuRect.left, h.stuRect.top,
                            h.stuRect.right, h.stuRect.bottom, null, 100, null);
                }
                // 返回当前处理结果：null
                return null;
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_ALARM_SMARTMOTION_VEHICLE
            case DahuaNetSdkLib.EVENT_ALARM_SMARTMOTION_VEHICLE -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_SMARTMOTION_VEHICLE_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_SMARTMOTION_VEHICLE_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 计算并更新局部变量/状态 count
                int count = Math.min(Math.max(0, s.nVehicleObjectNum), s.stuVehicleObject.length);
                // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
                for (int i = 0; i < count; i++) {
                    /** 字段 v（类型：DahuaNetSdkLib.NET_SMARTDETECT_VEHICLE_OBJECT） */
                    DahuaNetSdkLib.NET_SMARTDETECT_VEHICLE_OBJECT v = s.stuVehicleObject[i];
                    addBoxTarget(raw, "VEHICLE", v.nVehicleID, v.stuRect.left, v.stuRect.top,
                            v.stuRect.right, v.stuRect.bottom, null, 100, null);
                }
                // 返回当前处理结果：null
                return null;
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_DREGS_UNCOVERED
            case DahuaNetSdkLib.EVENT_IVS_DREGS_UNCOVERED -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_DREGS_UNCOVERED_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_DREGS_UNCOVERED_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 计算并更新局部变量/状态 plate
                String plate = DahuaNetSdkLib.str(s.stuVehicleInfo.szPlateNumber);
                addBoxTarget(raw, "VEHICLE", 0, s.stuVehicleInfo.stuBoundingBox.left,
                        s.stuVehicleInfo.stuBoundingBox.top, s.stuVehicleInfo.stuBoundingBox.right,
                        s.stuVehicleInfo.stuBoundingBox.bottom, null, 100, plate.isEmpty() ? null : plate);
                // 返回当前处理结果：null
                return null;
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_OPEN_INTELLI
            case DahuaNetSdkLib.EVENT_IVS_OPEN_INTELLI -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_OPEN_INTELLI_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_OPEN_INTELLI_INFO.class, pAlarmInfo);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setOpenCode 执行当前步骤处理
                raw.setOpenCode(DahuaNetSdkLib.str(s.szOpenCode));
                // 调用 raw.setOpenName 执行当前步骤处理
                raw.setOpenName(DahuaNetSdkLib.str(s.szOpenName));
                // 调用 raw.setOpenRuleType 执行当前步骤处理
                raw.setOpenRuleType(DahuaNetSdkLib.str(s.szRuleType));
                // 计算并更新局部变量/状态 count
                int count = Math.min(Math.max(0, s.nObjectNums), s.stuObjects.length);
                // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
                for (int i = 0; i < count; i++) {
                    /** 字段 o（类型：DahuaNetSdkLib.NET_OPEN_INTELLI_OBJECT_INFO） */
                    DahuaNetSdkLib.NET_OPEN_INTELLI_OBJECT_INFO o = s.stuObjects[i];
                    // 计算并更新局部变量/状态 ot
                    String ot = DahuaNetSdkLib.str(o.szObjectTypeName);
                    addBoxTarget(raw, normalizeTargetType(ot, "OBJECT"), o.nObjectId,
                            o.stuBoundingBox.left, o.stuBoundingBox.top,
                            o.stuBoundingBox.right, o.stuBoundingBox.bottom, null, 100, null);
                }
                // 返回当前处理结果：null
                return null;
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_BANNER_DETECTION
            case DahuaNetSdkLib.EVENT_IVS_BANNER_DETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_BANNER_DETECTION_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_BANNER_DETECTION_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjects, s.nObjectNum, "OBJECT");
                // 计算并更新局部变量/状态 img
                byte[] img = s.bSceneImage != 0 ? sliceSceneExPtr(s.pstuSceneImage, allBuf) : null;
                // 返回当前处理结果：img != null ? img : sliceImageEx3Ptr(s.pstuI
                return img != null ? img : sliceImageEx3Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_TUMBLE_DETECTION
            case DahuaNetSdkLib.EVENT_IVS_TUMBLE_DETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_TUMBLE_DETECTION_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_TUMBLE_DETECTION_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                addBoxTarget(raw, normalizeTargetType(DahuaNetSdkLib.str(s.szObjectType), "PERSON"), s.nObjectID,
                        s.stuBoundingBox.left, s.stuBoundingBox.top, s.stuBoundingBox.right,
                        s.stuBoundingBox.bottom, null, 100, null);
                // 计算并更新局部变量/状态 img
                byte[] img = sliceScene(s.stuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Ptr(s.pstuI
                return img != null ? img : sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_WASTE_MIXED_INVEST
            case DahuaNetSdkLib.EVENT_IVS_WASTE_MIXED_INVEST -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.NET_DEV_EVENT_WASTE_MIXED_INVEST_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.NET_DEV_EVENT_WASTE_MIXED_INVEST_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.stuUTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjects, s.nObjectsNum, "OBJECT");
                // 返回当前处理结果：sliceImageEx2Ptr(s.pstuImageInfo, s.nImageIn
                return sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_TRASH_WITHOUT_COVER_DETECTION
            case DahuaNetSdkLib.EVENT_IVS_TRASH_WITHOUT_COVER_DETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_TRASH_WITHOUT_COVER_DETECTION_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_TRASH_WITHOUT_COVER_DETECTION_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.UTC));
                // 计算并更新局部变量/状态 count
                int count = Math.min(Math.max(0, s.nObjectNum), s.stuObjects.length);
                // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
                for (int i = 0; i < count; i++) {
                    // 调用 addDhMsgObject 执行当前步骤处理
                    addDhMsgObject(raw, s.stuObjects[i], "OBJECT");
                }
                // 计算并更新局部变量/状态 img
                byte[] img = sliceSceneEx(s.stuSceneImage, allBuf);
                // 返回当前处理结果：img != null ? img : sliceImageEx2Array(s.stu
                return img != null ? img : sliceImageEx2Array(s.stuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_ROAD_DAMAGE
            case DahuaNetSdkLib.EVENT_IVS_ROAD_DAMAGE -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_ROAD_DAMAGE_ALARM_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_ROAD_DAMAGE_ALARM_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.stuUTC));
                // 调用 addMsgObjectEx2Ptr 执行当前步骤处理
                addMsgObjectEx2Ptr(raw, s.pstuObjects, s.nObjectsNum, "OBJECT");
                // 返回当前处理结果：sliceImageEx2Ptr(s.pstuImageInfo, s.nImageIn
                return sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_WATER_LOGGED_DETECTION
            case DahuaNetSdkLib.EVENT_IVS_WATER_LOGGED_DETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.NET_DEV_EVENT_WATER_LOGGED_DETECTION_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.NET_DEV_EVENT_WATER_LOGGED_DETECTION_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.stuUTC));
                // 调用 addMsgObjects 执行当前步骤处理
                addMsgObjects(raw, s.stuObjects, s.nObjectNum, "OBJECT");
                // 返回当前处理结果：null
                return null;
            }
            // 处理分支 case DahuaNetSdkLib.EVENT_IVS_DUSTBIN_DETECTION
            case DahuaNetSdkLib.EVENT_IVS_DUSTBIN_DETECTION -> {
                // 计算并更新局部变量/状态 s
                DahuaNetSdkLib.DEV_EVENT_DUSTBIN_DETECTION_INFO s =
                        // 调用 readStruct 执行当前步骤处理
                        readStruct(DahuaNetSdkLib.DEV_EVENT_DUSTBIN_DETECTION_INFO.class, pAlarmInfo);
                // 调用 raw.setEventId 执行当前步骤处理
                raw.setEventId(s.nEventID);
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(s.nChannelID);
                // 调用 raw.setAction 执行当前步骤处理
                raw.setAction(s.nAction);
                // 调用 raw.setSzName 执行当前步骤处理
                raw.setSzName(DahuaNetSdkLib.str(s.szName));
                // 调用 raw.setEventTime 执行当前步骤处理
                raw.setEventTime(formatTime(s.stuUTC));
                // 计算并更新局部变量/状态 count
                int count = Math.min(Math.max(0, s.nObjectNum), s.stuObjects.length);
                // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
                for (int i = 0; i < count; i++) {
                    // 调用 addMsgObjectEx2 执行当前步骤处理
                    addMsgObjectEx2(raw, s.stuObjects[i], "OBJECT");
                }
                // 返回当前处理结果：sliceImageEx2Ptr(s.pstuImageInfo, s.nImageIn
                return sliceImageEx2Ptr(s.pstuImageInfo, s.nImageInfoNum, allBuf);
            }
            // 无 Java 结构体的事件 (0x247, 0x175, 0x202, 0x33B) 及其他未显式解析结构体：只安全读取首字段 nChannelID，绝不强转结构体
            default -> {
                // 调用 raw.setChannel 执行当前步骤处理
                raw.setChannel(safeChannelPrefix(pAlarmInfo));
                // 返回当前处理结果：null
                return null;
            }
        }
    }

    /**
     * 安全读取原生指针首部通道号并捕获无效内存访问。
     * @param pAlarmInfo 参数（Pointer）
     * @return 处理结果（static int）
     */
    private static int safeChannelPrefix(Pointer pAlarmInfo) {
        // 空值/缺失保护校验：当 pAlarmInfo == null 时提前返回或走兜底分支
        if (pAlarmInfo == null) {
            // 返回当前处理结果：0
            return 0;
        }
        // 计算并更新局部变量/状态 ch
        int ch = pAlarmInfo.getInt(0);
        // 返回当前处理结果：(ch >= 0 && ch < 1024) ? ch : 0
        return (ch >= 0 && ch < 1024) ? ch : 0;
    }

    /**
     * 通过 JNA 将原生 Pointer 映射并读入指定结构体实例。
     * @param cls 参数（Class<T>）
     * @param ptr 参数（Pointer）
     * @return 处理结果（static <T extends Structure> T）
     */
    private static <T extends Structure> T readStruct(Class<T> cls, Pointer ptr) {
        // 计算并更新局部变量/状态 s
        T s = Structure.newInstance(cls, ptr);
        // 调用 s.read 执行当前步骤处理
        s.read();
        // 返回当前处理结果：s
        return s;
    }

    /**
     * 批量解析并追加大华目标检测对象数组到原始告警模型。
     * @param raw 参数（DahuaRawAlarm）
     * @param objs 参数（DahuaNetSdkLib.NET_MSG_OBJECT[]）
     * @param count 参数（int）
     * @param fallbackType 参数（String）
     * @return 处理结果（static void）
     */
    private static void addMsgObjects(DahuaRawAlarm raw, DahuaNetSdkLib.NET_MSG_OBJECT[] objs, int count, String fallbackType) {
        // 空值/缺失保护校验：当 objs == null || count <= 0 时提前返回或走兜底分支
        if (objs == null || count <= 0) {
            return;
        }
        // 计算并更新局部变量/状态 n
        int n = Math.min(count, objs.length);
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (int i = 0; i < n; i++) {
            // 调用 addMsgObject 执行当前步骤处理
            addMsgObject(raw, objs[i], fallbackType);
        }
    }

    /**
     * 解析单条 NET_MSG_OBJECT 检测目标的类别、置信度与矩形框。
     * @param raw 参数（DahuaRawAlarm）
     * @param o 参数（DahuaNetSdkLib.NET_MSG_OBJECT）
     * @param fallbackType 参数（String）
     * @return 处理结果（static void）
     */
    private static void addMsgObject(DahuaRawAlarm raw, DahuaNetSdkLib.NET_MSG_OBJECT o, String fallbackType) {
        // 空值/缺失保护校验：当 o == null 时提前返回或走兜底分支
        if (o == null) {
            return;
        }
        // 计算并更新局部变量/状态 objType
        String objType = DahuaNetSdkLib.str(o.szObjectType);
        // 计算并更新局部变量/状态 text
        String text = DahuaNetSdkLib.str(o.szText);
        addBoxTarget(raw, normalizeTargetType(objType, fallbackType), o.nObjectID,
                o.BoundingBox.left.longValue(), o.BoundingBox.top.longValue(),
                o.BoundingBox.right.longValue(), o.BoundingBox.bottom.longValue(),
                o.nConfidence > 0 ? o.nConfidence : null, 255, text.isEmpty() ? null : text);
    }

    /**
     * 解析单条旧版 DH_MSG_OBJECT 检测目标信息。
     * @param raw 参数（DahuaRawAlarm）
     * @param o 参数（DahuaNetSdkLib.DH_MSG_OBJECT）
     * @param fallbackType 参数（String）
     * @return 处理结果（static void）
     */
    private static void addDhMsgObject(DahuaRawAlarm raw, DahuaNetSdkLib.DH_MSG_OBJECT o, String fallbackType) {
        // 空值/缺失保护校验：当 o == null 时提前返回或走兜底分支
        if (o == null) {
            return;
        }
        // 计算并更新局部变量/状态 objType
        String objType = DahuaNetSdkLib.str(o.szObjectType);
        // 计算并更新局部变量/状态 text
        String text = DahuaNetSdkLib.str(o.szText);
        addBoxTarget(raw, normalizeTargetType(objType, fallbackType), o.nObjectID,
                o.BoundingBox.left.longValue(), o.BoundingBox.top.longValue(),
                o.BoundingBox.right.longValue(), o.BoundingBox.bottom.longValue(),
                o.nConfidence > 0 ? o.nConfidence : null, 255, text.isEmpty() ? null : text);
    }

    /**
     * 执行 addMsgObjectEx2 对应的业务逻辑与数据转换。
     * @param raw 参数（DahuaRawAlarm）
     * @param o 参数（DahuaNetSdkLib.NET_MSG_OBJECT_EX2）
     * @param fallbackType 参数（String）
     * @return 处理结果（static void）
     */
    private static void addMsgObjectEx2(DahuaRawAlarm raw, DahuaNetSdkLib.NET_MSG_OBJECT_EX2 o, String fallbackType) {
        // 空值/缺失保护校验：当 o == null 时提前返回或走兜底分支
        if (o == null) {
            return;
        }
        // 计算并更新局部变量/状态 objType
        String objType = DahuaNetSdkLib.str(o.szObjectType);
        // 计算并更新局部变量/状态 text
        String text = DahuaNetSdkLib.str(o.szText);
        addBoxTarget(raw, normalizeTargetType(objType, fallbackType), o.nObjectID,
                o.BoundingBox.left, o.BoundingBox.top, o.BoundingBox.right, o.BoundingBox.bottom,
                o.nConfidence > 0 ? o.nConfidence : null, 255, text.isEmpty() ? null : text);
    }

    /**
     * 执行 addMsgObjectEx2Ptr 对应的业务逻辑与数据转换。
     * @param raw 参数（DahuaRawAlarm）
     * @param pObjs 参数（Pointer）
     * @param count 参数（int）
     * @param fallbackType 参数（String）
     * @return 处理结果（static void）
     */
    private static void addMsgObjectEx2Ptr(DahuaRawAlarm raw, Pointer pObjs, int count, String fallbackType) {
        // 空值/缺失保护校验：当 pObjs == null || count <= 0 时提前返回或走兜底分支
        if (pObjs == null || count <= 0) {
            return;
        }
        // 计算并更新局部变量/状态 n
        int n = Math.min(count, 64);
        // 计算并更新局部变量/状态 first
        DahuaNetSdkLib.NET_MSG_OBJECT_EX2 first = readStruct(DahuaNetSdkLib.NET_MSG_OBJECT_EX2.class, pObjs);
        // 计算并更新局部变量/状态 arr
        Structure[] arr = first.toArray(n);
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (Structure st : arr) {
            // 调用 addMsgObjectEx2 执行当前步骤处理
            addMsgObjectEx2(raw, (DahuaNetSdkLib.NET_MSG_OBJECT_EX2) st, fallbackType);
        }
    }

    private static void addBoxTarget(DahuaRawAlarm raw, String type, int objectId,
                                     long left, long top, long right, long bottom,
                                     Integer confidence, int scale, String text) {
        // 条件分支判断：满足 right <= left || bottom <= top 时执行对应业务处理
        if (right <= left || bottom <= top) {
            return;
        }
        // 计算并更新局部变量/状态 t
        RawTarget t = new RawTarget();
        // 调用 t.setTargetType 执行当前步骤处理
        t.setTargetType(type);
        // 条件分支判断：满足 objectId > 0 时执行对应业务处理
        if (objectId > 0) {
            // 调用 t.setTargetId 执行当前步骤处理
            t.setTargetId(String.valueOf(objectId));
        }
        // 调用 t.setLeft 执行当前步骤处理
        t.setLeft(left);
        // 调用 t.setTop 执行当前步骤处理
        t.setTop(top);
        // 调用 t.setRight 执行当前步骤处理
        t.setRight(right);
        // 调用 t.setBottom 执行当前步骤处理
        t.setBottom(bottom);
        // 调用 t.setConfidence 执行当前步骤处理
        t.setConfidence(confidence);
        // 调用 t.setConfidenceScale 执行当前步骤处理
        t.setConfidenceScale(scale);
        // 调用 t.setText 执行当前步骤处理
        t.setText(text);
        // 向结果列表或集合追加当前处理条目
        raw.getTargets().add(t);
    }

    static String normalizeTargetType(String raw, String fallback) {
        // 空值/缺失保护校验：当 raw == null || raw.isBlank() 时提前返回或走兜底分支
        if (raw == null || raw.isBlank()) {
            // 返回当前处理结果：fallback
            return fallback;
        }
        // 计算并更新局部变量/状态 s
        String s = raw.trim().toLowerCase();
        // 条件分支判断：满足 s.contains("face") 时执行对应业务处理
        if (s.contains("face")) {
            // 返回当前处理结果："FACE"
            return "FACE";
        }
        // 条件分支判断：满足 s.contains("human") || s.contains("person") || s... 时执行对应业务处理
        if (s.contains("human") || s.contains("person") || s.contains("pedestrian")) {
            // 返回当前处理结果："PERSON"
            return "PERSON";
        }
        // 条件分支判断：满足 s.contains("vehicle") || s.contains("car") || s.... 时执行对应业务处理
        if (s.contains("vehicle") || s.contains("car") || s.contains("truck")
                || s.contains("bus") || s.contains("motor") || s.contains("plate")) {
            // 返回当前处理结果："VEHICLE"
            return "VEHICLE";
        }
        // 返回当前处理结果：fallback
        return fallback;
    }

    /**
     * 执行 readBuffer 对应的业务逻辑与数据转换。
     * @param pBuffer 参数（Pointer）
     * @param dwBufSize 参数（int）
     * @param maxBytes 参数（int）
     * @return 处理结果（static byte[]）
     */
    private static byte[] readBuffer(Pointer pBuffer, int dwBufSize, int maxBytes) {
        // 空值/缺失保护校验：当 pBuffer == null || dwBufSize <= 0 时提前返回或走兜底分支
        if (pBuffer == null || dwBufSize <= 0) {
            // 返回当前处理结果：null
            return null;
        }
        // 计算并更新局部变量/状态 limit
        int limit = maxBytes > 0 ? Math.min(dwBufSize, maxBytes) : dwBufSize;
        // 返回当前处理结果：pBuffer.getByteArray(0, limit)
        return pBuffer.getByteArray(0, limit);
    }

    /**
     * 执行 sliceSceneExPtr 对应的业务逻辑与数据转换。
     * @param ptr 参数（Pointer）
     * @param buf 参数（byte[]）
     * @return 处理结果（static byte[]）
     */
    private static byte[] sliceSceneExPtr(Pointer ptr, byte[] buf) {
        // 空值/缺失保护校验：当 ptr == null || buf == null 时提前返回或走兜底分支
        if (ptr == null || buf == null) {
            // 返回当前处理结果：null
            return null;
        }
        // 返回当前处理结果：sliceSceneEx(readStruct(DahuaNetSdkLib.SCENE
        return sliceSceneEx(readStruct(DahuaNetSdkLib.SCENE_IMAGE_INFO_EX.class, ptr), buf);
    }

    /**
     * 执行 sliceSceneEx 对应的业务逻辑与数据转换。
     * @param img 参数（DahuaNetSdkLib.SCENE_IMAGE_INFO_EX）
     * @param buf 参数（byte[]）
     * @return 处理结果（static byte[]）
     */
    private static byte[] sliceSceneEx(DahuaNetSdkLib.SCENE_IMAGE_INFO_EX img, byte[] buf) {
        // 空值/缺失保护校验：当 img == null || buf == null || img.nLength <= 0 |... 时提前返回或走兜底分支
        if (img == null || buf == null || img.nLength <= 0 || img.nOffSet < 0) {
            // 返回当前处理结果：null
            return null;
        }
        // 计算并更新局部变量/状态 end
        long end = (long) img.nOffSet + img.nLength;
        // 条件分支判断：满足 end > buf.length 时执行对应业务处理
        if (end > buf.length) {
            // 返回当前处理结果：null
            return null;
        }
        // 返回当前处理结果：Arrays.copyOfRange(buf, img.nOffSet, (int) e
        return Arrays.copyOfRange(buf, img.nOffSet, (int) end);
    }

    /**
     * 执行 sliceScene 对应的业务逻辑与数据转换。
     * @param img 参数（DahuaNetSdkLib.SCENE_IMAGE_INFO）
     * @param buf 参数（byte[]）
     * @return 处理结果（static byte[]）
     */
    private static byte[] sliceScene(DahuaNetSdkLib.SCENE_IMAGE_INFO img, byte[] buf) {
        // 空值/缺失保护校验：当 img == null || buf == null || img.nLength <= 0 |... 时提前返回或走兜底分支
        if (img == null || buf == null || img.nLength <= 0 || img.nOffSet < 0) {
            // 返回当前处理结果：null
            return null;
        }
        // 计算并更新局部变量/状态 end
        long end = (long) img.nOffSet + img.nLength;
        // 条件分支判断：满足 end > buf.length 时执行对应业务处理
        if (end > buf.length) {
            // 返回当前处理结果：null
            return null;
        }
        // 返回当前处理结果：Arrays.copyOfRange(buf, img.nOffSet, (int) e
        return Arrays.copyOfRange(buf, img.nOffSet, (int) end);
    }

    /**
     * 执行 sliceImageEx2Ptr 对应的业务逻辑与数据转换。
     * @param ptr 参数（Pointer）
     * @param count 参数（int）
     * @param buf 参数（byte[]）
     * @return 处理结果（static byte[]）
     */
    private static byte[] sliceImageEx2Ptr(Pointer ptr, int count, byte[] buf) {
        // 空值/缺失保护校验：当 ptr == null || count <= 0 || buf == null 时提前返回或走兜底分支
        if (ptr == null || count <= 0 || buf == null) {
            // 返回当前处理结果：null
            return null;
        }
        // 计算并更新局部变量/状态 n
        int n = Math.min(count, 32);
        // 计算并更新局部变量/状态 first
        DahuaNetSdkLib.NET_IMAGE_INFO_EX2 first = readStruct(DahuaNetSdkLib.NET_IMAGE_INFO_EX2.class, ptr);
        // 计算并更新局部变量/状态 arr
        Structure[] arr = first.toArray(n);
        /** 以毫秒为单位的时间参数（字段：items，类型：DahuaNetSdkLib.NET_IMAGE_INFO_EX2[]） */
        DahuaNetSdkLib.NET_IMAGE_INFO_EX2[] items = new DahuaNetSdkLib.NET_IMAGE_INFO_EX2[n];
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (int i = 0; i < n; i++) {
            items[i] = (DahuaNetSdkLib.NET_IMAGE_INFO_EX2) arr[i];
        }
        // 返回当前处理结果：sliceImageEx2Array(items, n, buf)
        return sliceImageEx2Array(items, n, buf);
    }

    /**
     * 执行 sliceImageEx2Array 对应的业务逻辑与数据转换。
     * @param arr 参数（DahuaNetSdkLib.NET_IMAGE_INFO_EX2[]）
     * @param count 参数（int）
     * @param buf 参数（byte[]）
     * @return 处理结果（static byte[]）
     */
    private static byte[] sliceImageEx2Array(DahuaNetSdkLib.NET_IMAGE_INFO_EX2[] arr, int count, byte[] buf) {
        // 空值/缺失保护校验：当 arr == null || count <= 0 || buf == null 时提前返回或走兜底分支
        if (arr == null || count <= 0 || buf == null) {
            // 返回当前处理结果：null
            return null;
        }
        // 计算并更新局部变量/状态 n
        int n = Math.min(count, arr.length);
        /** 字段 best（类型：DahuaNetSdkLib.NET_IMAGE_INFO_EX2） */
        DahuaNetSdkLib.NET_IMAGE_INFO_EX2 best = null;
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (int i = 0; i < n; i++) {
            /** 字段 item（类型：DahuaNetSdkLib.NET_IMAGE_INFO_EX2） */
            DahuaNetSdkLib.NET_IMAGE_INFO_EX2 item = arr[i];
            // 空值/缺失保护校验：当 item == null || item.nLength <= 0 || item.nOffse... 时提前返回或走兜底分支
            if (item == null || item.nLength <= 0 || item.nOffset < 0) {
                continue;
            }
            // 条件分支判断：满足 (long) item.nOffset + item.nLength > buf.length 时执行对应业务处理
            if ((long) item.nOffset + item.nLength > buf.length) {
                continue;
            }
            // emType == 7 为 SCENE 全景图，优先级最高；否则取体积最大的图
            if (item.emType == 7) {
                // 计算并更新局部变量/状态 best
                best = item;
                break;
            }
            // 空值/缺失保护校验：当 best == null || item.nLength > best.nLength 时提前返回或走兜底分支
            if (best == null || item.nLength > best.nLength) {
                // 计算并更新局部变量/状态 best
                best = item;
            }
        }
        // 空值/缺失保护校验：当 best == null 时提前返回或走兜底分支
        if (best == null) {
            // 返回当前处理结果：null
            return null;
        }
        // 返回当前处理结果：Arrays.copyOfRange(buf, best.nOffset, best.n
        return Arrays.copyOfRange(buf, best.nOffset, best.nOffset + best.nLength);
    }

    /**
     * 执行 sliceImageEx3Ptr 对应的业务逻辑与数据转换。
     * @param ptr 参数（Pointer）
     * @param count 参数（int）
     * @param buf 参数（byte[]）
     * @return 处理结果（static byte[]）
     */
    private static byte[] sliceImageEx3Ptr(Pointer ptr, int count, byte[] buf) {
        // 空值/缺失保护校验：当 ptr == null || count <= 0 || buf == null 时提前返回或走兜底分支
        if (ptr == null || count <= 0 || buf == null) {
            // 返回当前处理结果：null
            return null;
        }
        // 计算并更新局部变量/状态 n
        int n = Math.min(count, 32);
        // 计算并更新局部变量/状态 first
        DahuaNetSdkLib.NET_IMAGE_INFO_EX3 first = readStruct(DahuaNetSdkLib.NET_IMAGE_INFO_EX3.class, ptr);
        // 计算并更新局部变量/状态 arr
        Structure[] arr = first.toArray(n);
        /** 以毫秒为单位的时间参数（字段：items，类型：DahuaNetSdkLib.NET_IMAGE_INFO_EX3[]） */
        DahuaNetSdkLib.NET_IMAGE_INFO_EX3[] items = new DahuaNetSdkLib.NET_IMAGE_INFO_EX3[n];
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (int i = 0; i < n; i++) {
            items[i] = (DahuaNetSdkLib.NET_IMAGE_INFO_EX3) arr[i];
        }
        // 返回当前处理结果：sliceImageEx3Array(items, n, buf)
        return sliceImageEx3Array(items, n, buf);
    }

    /**
     * 执行 sliceImageEx3Array 对应的业务逻辑与数据转换。
     * @param arr 参数（DahuaNetSdkLib.NET_IMAGE_INFO_EX3[]）
     * @param count 参数（int）
     * @param buf 参数（byte[]）
     * @return 处理结果（static byte[]）
     */
    private static byte[] sliceImageEx3Array(DahuaNetSdkLib.NET_IMAGE_INFO_EX3[] arr, int count, byte[] buf) {
        // 空值/缺失保护校验：当 arr == null || count <= 0 || buf == null 时提前返回或走兜底分支
        if (arr == null || count <= 0 || buf == null) {
            // 返回当前处理结果：null
            return null;
        }
        // 计算并更新局部变量/状态 n
        int n = Math.min(count, arr.length);
        /** 字段 best（类型：DahuaNetSdkLib.NET_IMAGE_INFO_EX3） */
        DahuaNetSdkLib.NET_IMAGE_INFO_EX3 best = null;
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (int i = 0; i < n; i++) {
            /** 字段 item（类型：DahuaNetSdkLib.NET_IMAGE_INFO_EX3） */
            DahuaNetSdkLib.NET_IMAGE_INFO_EX3 item = arr[i];
            // 空值/缺失保护校验：当 item == null || item.nLength <= 0 || item.nOffse... 时提前返回或走兜底分支
            if (item == null || item.nLength <= 0 || item.nOffset < 0) {
                continue;
            }
            // 条件分支判断：满足 (long) item.nOffset + item.nLength > buf.length 时执行对应业务处理
            if ((long) item.nOffset + item.nLength > buf.length) {
                continue;
            }
            // emType == 7 为 SCENE 全景图，优先级最高；否则取体积最大的图
            if (item.emType == 7) {
                // 计算并更新局部变量/状态 best
                best = item;
                break;
            }
            // 空值/缺失保护校验：当 best == null || item.nLength > best.nLength 时提前返回或走兜底分支
            if (best == null || item.nLength > best.nLength) {
                // 计算并更新局部变量/状态 best
                best = item;
            }
        }
        // 空值/缺失保护校验：当 best == null 时提前返回或走兜底分支
        if (best == null) {
            // 返回当前处理结果：null
            return null;
        }
        // 返回当前处理结果：Arrays.copyOfRange(buf, best.nOffset, best.n
        return Arrays.copyOfRange(buf, best.nOffset, best.nOffset + best.nLength);
    }

    static String formatTime(DahuaNetSdkLib.NET_TIME_EX utc) {
        // 条件分支判断：满足 (utc != null && utc.dwYear > 1970 && utc.dwMonth... 时执行对应业务处理
        if (utc != null && utc.dwYear > 1970 && utc.dwMonth >= 1 && utc.dwMonth <= 12
                && utc.dwDay >= 1 && utc.dwDay <= 31) {
            // 执行外部调用、原生 SDK 访问或解析逻辑，并配套异常保护
            try {
                // 返回当前处理结果：LocalDateTime.of(utc.dwYear, utc.dwMonth, ut
                return LocalDateTime.of(utc.dwYear, utc.dwMonth, utc.dwDay,
                        Math.max(0, Math.min(23, utc.dwHour)),
                        Math.max(0, Math.min(59, utc.dwMinute)),
                        Math.max(0, Math.min(59, utc.dwSecond)))
                        // 调用 .atOffset 执行当前步骤处理
                        .atOffset(DEFAULT_OFFSET).format(ISO_SEC);
            // 捕获 Exception 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
            } catch (Exception ignored) {
                // fallback to now
            }
        }
        // 返回当前处理结果：OffsetDateTime.now(DEFAULT_OFFSET).format(IS
        return OffsetDateTime.now(DEFAULT_OFFSET).format(ISO_SEC);
    }
}
