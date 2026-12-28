package com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk;

import com.sun.jna.Callback;
import com.sun.jna.Library;
import com.sun.jna.Pointer;

/**
 * HCISUPAlarm（报警服务 AMS）JNA 映射 —— 仅保留网关需要的接口与结构体。
 * 结构体布局来源：HCISUPSDK V2.5.1.35 incCn/HCISUPAlarm.h、官方 ISUPSDK_JAVA_DEMO。
 */
public interface HCISUPAlarm extends Library {

    int MAX_DEVICE_ID_LEN = 256;
    int NET_EHOME_SERIAL_LEN = 12;
    int MAX_TIME_LEN = 32;
    int MAX_REMARK_LEN = 64;
    int MAX_URL_LEN = 512;
    int MAX_FILE_PATH_LEN = 256;

    /** dwAlarmType */
    int EHOME_ALARM_UNKNOWN = 0;
    int EHOME_ALARM = 1;
    int EHOME_ALARM_HEATMAP_REPORT = 2;
    int EHOME_ALARM_FACESNAP_REPORT = 3;
    int EHOME_ALARM_GPS = 4;
    int EHOME_ALARM_CID_REPORT = 5;
    int EHOME_ALARM_NOTICE_PICURL = 6;
    int EHOME_ALARM_NOTIFY_FAIL = 7;
    int EHOME_ALARM_SELFDEFINE = 9;
    int EHOME_ALARM_DEVICE_NETSWITCH_REPORT = 10;
    int EHOME_ALARM_ACS = 11;
    int EHOME_ALARM_WIRELESS_INFO = 12;
    int EHOME_ISAPI_ALARM = 13;
    int EHOME_ALARM_MPDCDATA = 15;
    int EHOME_ALARM_QRCODE = 20;
    int EHOME_ALARM_FACETEMP = 21;

    class NET_EHOME_ALARM_MSG extends HikStructure {
        public int dwAlarmType;
        public Pointer pAlarmInfo;
        public int dwAlarmInfoLen;
        public Pointer pXmlBuf;
        public int dwXmlBufLen;
        public byte[] sSerialNumber = new byte[NET_EHOME_SERIAL_LEN];
        public Pointer pHttpUrl;
        public int dwHttpUrlLen;
        public byte[] byRes = new byte[12];

        public NET_EHOME_ALARM_MSG() {
            super();
        }

        public NET_EHOME_ALARM_MSG(Pointer p) {
            super(p);
        }
    }

    class NET_EHOME_ALARM_ISAPI_INFO extends HikStructure {
        public Pointer pAlarmData;
        public int dwAlarmDataLen;
        /** 0-invalid 1-xml 2-json */
        public byte byDataType;
        public byte byPicturesNumber;
        public byte[] byRes = new byte[2];
        /** byPicturesNumber 个 NET_EHOME_ALARM_ISAPI_PICDATA */
        public Pointer pPicPackData;
        public byte[] byRes1 = new byte[32];
    }

    class NET_EHOME_ALARM_ISAPI_PICDATA extends HikStructure {
        public int dwPicLen;
        public byte[] byRes = new byte[4];
        public byte[] szFilename = new byte[MAX_FILE_PATH_LEN];
        public Pointer pPicData;

        public NET_EHOME_ALARM_ISAPI_PICDATA() {
            super();
        }

        public NET_EHOME_ALARM_ISAPI_PICDATA(Pointer p) {
            super(p);
        }
    }

    class NET_EHOME_ZONE extends HikStructure {
        public int dwX;
        public int dwY;
        public int dwWidth;
        public int dwHeight;
    }

    class NET_EHOME_HUMAN_FEATURE extends HikStructure {
        public byte byAgeGroup;
        public byte bySex;
        public byte byEyeGlass;
        public byte byMask;
        public byte[] byRes = new byte[12];
    }

    class NET_EHOME_FACESNAP_REPORT extends HikStructure {
        public int dwSize;
        public byte[] byDeviceID = new byte[MAX_DEVICE_ID_LEN];
        public int dwVideoChannel;
        public byte[] byAlarmTime = new byte[MAX_TIME_LEN];
        public int dwFacePicID;
        public int dwFaceScore;
        public int dwTargetID;
        public NET_EHOME_ZONE struTarketZone = new NET_EHOME_ZONE();
        public NET_EHOME_ZONE struFacePicZone = new NET_EHOME_ZONE();
        public NET_EHOME_HUMAN_FEATURE struHumanFeature = new NET_EHOME_HUMAN_FEATURE();
        public int dwStayDuration;
        public int dwFacePicLen;
        public byte[] byFacePicUrl = new byte[MAX_URL_LEN];
        public int dwBackgroudPicLen;
        public byte[] byBackgroudPicUrl = new byte[MAX_URL_LEN];
        public byte byRetransFlag;
        public byte byTimeDiffH;
        public byte byTimeDiffM;
        public byte[] byRes = new byte[61];
    }

    /**
     * EHome 基本报警。uStatusUnion 为 12 字节联合体，此处按字节数组映射，保证结构体大小正确。
     */
    class NET_EHOME_ALARM_INFO extends HikStructure {
        public int dwSize;
        public byte[] szAlarmTime = new byte[MAX_TIME_LEN];
        public byte[] szDeviceID = new byte[MAX_DEVICE_ID_LEN];
        /** 报警类型：0-报警输入 1-移动侦测 ... 见 EN_ALARM_TYPE */
        public int dwAlarmType;
        /** 0-开始 1-停止 */
        public int dwAlarmAction;
        public int dwVideoChannel;
        public int dwAlarmInChannel;
        public int dwDiskNumber;
        public byte[] byRemark = new byte[MAX_REMARK_LEN];
        public byte byRetransFlag;
        public byte byTimeDiffH;
        public byte byTimeDiffM;
        public byte byRes1;
        public byte[] szAlarmUploadTime = new byte[MAX_TIME_LEN];
        public byte[] uStatusUnion = new byte[12];
        public byte[] byRes2 = new byte[16];
    }

    interface EHomeMsgCallBack extends Callback {
        boolean invoke(int iHandle, NET_EHOME_ALARM_MSG pAlarmMsg, Pointer pUser);
    }

    class NET_EHOME_ALARM_LISTEN_PARAM extends HikStructure {
        public HCISUPCMS.NET_EHOME_IPADDRESS struAddress = new HCISUPCMS.NET_EHOME_IPADDRESS();
        public EHomeMsgCallBack fnMsgCb;
        public Pointer pUserData;
        /** 0-TCP 1-UDP 2-MQTT */
        public byte byProtocolType;
        public byte byUseCmsPort;
        public byte byUseThreadPool;
        public byte[] byRes = new byte[29];
    }

    boolean NET_EALARM_Init();

    boolean NET_EALARM_Fini();

    boolean NET_EALARM_SetSDKInitCfg(int enumType, Pointer lpInBuff);

    boolean NET_EALARM_SetSDKLocalCfg(int enumType, Pointer lpInbuffer);

    int NET_EALARM_StartListen(NET_EHOME_ALARM_LISTEN_PARAM pAlarmListenParam);

    boolean NET_EALARM_StopListen(int iListenHandle);

    int NET_EALARM_GetLastError();

    boolean NET_EALARM_SetDeviceSessionKey(Pointer pDeviceKey);

    boolean NET_EALARM_SetLogToFile(int iLogLevel, String strLogDir, boolean bAutoDel);
}
