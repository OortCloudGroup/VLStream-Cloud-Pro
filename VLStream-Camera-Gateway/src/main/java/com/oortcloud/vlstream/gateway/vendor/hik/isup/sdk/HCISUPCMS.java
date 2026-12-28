package com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk;

import com.sun.jna.Callback;
import com.sun.jna.Library;
import com.sun.jna.Pointer;

/**
 * HCISUPCMS（注册服务 CMS）JNA 映射 —— 仅保留网关需要的接口与结构体。
 * 结构体布局来源：HCISUPSDK V2.5.1.35 incCn/HCISUPCMS.h、官方 ISUPSDK_JAVA_DEMO。
 */
public interface HCISUPCMS extends Library {

    int MAX_DEVICE_ID_LEN = 256;
    int NET_EHOME_SERIAL_LEN = 12;
    int MAX_MASTER_KEY_LEN = 16;
    int MAX_DEVNAME_LEN_EX = 64;
    int MAX_FULL_SERIAL_NUM_LEN = 64;

    /** 注册回调类型 EHOME_REGISTER_TYPE */
    int ENUM_DEV_ON = 0;
    int ENUM_DEV_OFF = 1;
    int ENUM_DEV_ADDRESS_CHANGED = 2;
    int ENUM_DEV_AUTH = 3;
    int ENUM_DEV_SESSIONKEY = 4;
    int ENUM_DEV_DAS_REQ = 5;
    int ENUM_DEV_SESSIONKEY_REQ = 6;
    int ENUM_DEV_DAS_REREGISTER = 7;
    int ENUM_DEV_DAS_PINGREO = 8;
    int ENUM_DEV_DAS_EHOMEKEY_ERROR = 9;
    int ENUM_DEV_SESSIONKEY_ERROR = 10;
    int ENUM_DEV_SLEEP = 11;

    /** NET_ECMS_SetSDKInitCfg：0-libcrypto 路径 1-libssl 路径 */
    int INIT_CFG_LIBEAY_PATH = 0;
    int INIT_CFG_SSLEAY_PATH = 1;
    /** NET_ECMS_SetSDKLocalCfg：5-HCAapSDKCom 组件目录 */
    int LOCAL_CFG_COM_PATH = 5;

    class NET_EHOME_IPADDRESS extends HikStructure {
        public byte[] szIP = new byte[128];
        public short wPort;
        public byte[] byRes = new byte[2];
    }

    class NET_EHOME_DEV_REG_INFO extends HikStructure {
        public int dwSize;
        public int dwNetUnitType;
        public byte[] byDeviceID = new byte[MAX_DEVICE_ID_LEN];
        public byte[] byFirmwareVersion = new byte[24];
        public NET_EHOME_IPADDRESS struDevAdd = new NET_EHOME_IPADDRESS();
        public int dwDevType;
        public int dwManufacture;
        public byte[] byPassWord = new byte[32];
        public byte[] sDeviceSerial = new byte[NET_EHOME_SERIAL_LEN];
        public byte byReliableTransmission;
        public byte byWebSocketTransmission;
        public byte bySupportRedirect;
        public byte[] byDevProtocolVersion = new byte[6];
        public byte[] bySessionKey = new byte[16];
        public byte byMarketType;
        public byte[] byRes = new byte[26];
    }

    class NET_EHOME_DEV_REG_INFO_V12 extends HikStructure {
        public NET_EHOME_DEV_REG_INFO struRegInfo = new NET_EHOME_DEV_REG_INFO();
        public NET_EHOME_IPADDRESS struRegAddr = new NET_EHOME_IPADDRESS();
        public byte[] sDevName = new byte[MAX_DEVNAME_LEN_EX];
        public byte[] byDeviceFullSerial = new byte[MAX_FULL_SERIAL_NUM_LEN];
        public byte[] byRes = new byte[128];
    }

    class NET_EHOME_BLACKLIST_SEVER extends HikStructure {
        public NET_EHOME_IPADDRESS struAdd = new NET_EHOME_IPADDRESS();
        public byte[] byServerName = new byte[32];
        public byte[] byUserName = new byte[32];
        public byte[] byPassWord = new byte[32];
        public byte[] byRes = new byte[64];
    }

    /**
     * 设备上线时回填给设备的服务器信息（报警服务器、图片服务器等）
     */
    class NET_EHOME_SERVER_INFO_V50 extends HikStructure {
        public int dwSize;
        public int dwKeepAliveSec;
        public int dwTimeOutCount;
        public NET_EHOME_IPADDRESS struTCPAlarmSever = new NET_EHOME_IPADDRESS();
        public NET_EHOME_IPADDRESS struUDPAlarmSever = new NET_EHOME_IPADDRESS();
        public int dwAlarmServerType;
        public NET_EHOME_IPADDRESS struNTPSever = new NET_EHOME_IPADDRESS();
        public int dwNTPInterval;
        public NET_EHOME_IPADDRESS struPictureSever = new NET_EHOME_IPADDRESS();
        public int dwPicServerType;
        public NET_EHOME_BLACKLIST_SEVER struBlackListServer = new NET_EHOME_BLACKLIST_SEVER();
        public NET_EHOME_IPADDRESS struRedirectSever = new NET_EHOME_IPADDRESS();
        public byte[] byClouldAccessKey = new byte[64];
        public byte[] byClouldSecretKey = new byte[64];
        public byte byClouldHttps;
        public byte[] byRes1 = new byte[3];
        public int dwAlarmKeepAliveSec;
        public int dwAlarmTimeOutCount;
        public int dwClouldPoolId;
        public byte[] byRes = new byte[368];
    }

    class NET_EHOME_DEV_SESSIONKEY extends HikStructure {
        public byte[] sDeviceID = new byte[MAX_DEVICE_ID_LEN];
        public byte[] sSessionKey = new byte[MAX_MASTER_KEY_LEN];
    }

    interface DEVICE_REGISTER_CB extends Callback {
        boolean invoke(int lUserID, int dwDataType, Pointer pOutBuffer, int dwOutLen, Pointer pInBuffer, int dwInLen, Pointer pUser);
    }

    class NET_EHOME_CMS_LISTEN_PARAM extends HikStructure {
        public NET_EHOME_IPADDRESS struAddress = new NET_EHOME_IPADDRESS();
        public DEVICE_REGISTER_CB fnCB;
        public Pointer pUserData;
        public byte[] byRes = new byte[32];
    }

    /** 以 \0 结尾的路径参数 */
    class BYTE_ARRAY extends HikStructure {
        public byte[] byValue;

        public BYTE_ARRAY() {
            this(256);
        }

        public BYTE_ARRAY(int len) {
            byValue = new byte[len];
        }
    }

    boolean NET_ECMS_Init();

    boolean NET_ECMS_Fini();

    boolean NET_ECMS_SetSDKInitCfg(int enumType, Pointer lpInBuff);

    boolean NET_ECMS_SetSDKLocalCfg(int enumType, Pointer lpInBuff);

    int NET_ECMS_GetLastError();

    int NET_ECMS_GetBuildVersion();

    boolean NET_ECMS_SetDeviceSessionKey(Pointer pDeviceKey);

    boolean NET_ECMS_ISAPIPassThrough(int lUserID, NET_EHOME_PTXML_PARAM lpParam);

    boolean NET_ECMS_StartGetRealStreamV11(int lUserID, NET_EHOME_PREVIEWINFO_IN_V11 pPreviewInfoIn, NET_EHOME_PREVIEWINFO_OUT pPreviewInfoOut);

    boolean NET_ECMS_StopGetRealStream(int lUserID, int lSessionID);

    boolean NET_ECMS_StartPushRealStream(int lUserID, NET_EHOME_PUSHSTREAM_IN pPushInfoIn, NET_EHOME_PUSHSTREAM_OUT pPushInfoOut);

    class NET_EHOME_PREVIEWINFO_IN_V11 extends HikStructure {
        public int iChannel;
        public int dwStreamType;
        public int dwLinkMode;
        public NET_EHOME_IPADDRESS struStreamSever = new NET_EHOME_IPADDRESS();
        public byte byDelayPreview;
        public byte byEncrypt;
        public byte[] byRes = new byte[30];
    }

    class NET_EHOME_PREVIEWINFO_OUT extends HikStructure {
        public int lSessionID;
        public int lHandle;
        public byte[] byRes = new byte[124];
    }

    class NET_EHOME_PUSHSTREAM_IN extends HikStructure {
        public int dwSize;
        public int lSessionID;
        public byte[] byRes = new byte[128];
    }

    class NET_EHOME_PUSHSTREAM_OUT extends HikStructure {
        public int dwSize;
        public int lHandle;
        public byte[] byRes = new byte[124];
    }

    class NET_EHOME_PTXML_PARAM extends HikStructure {
        public Pointer pRequestUrl;
        public int dwRequestUrlLen;
        public Pointer pCondBuffer;
        public int dwCondSize;
        public Pointer pInBuffer;
        public int dwInSize;
        public Pointer pOutBuffer;
        public int dwOutSize;
        public int dwReturnedXMLLen;
        public int dwRecvTimeOut;
        public int dwHandle;
        public byte[] byRes = new byte[24];
    }

    int NET_ECMS_StartListen(NET_EHOME_CMS_LISTEN_PARAM lpCMSListenPara);

    boolean NET_ECMS_StopListen(int iHandle);

    boolean NET_ECMS_ForceLogout(int lUserID);

    boolean NET_ECMS_SetLogToFile(int iLogLevel, String strLogDir, boolean bAutoDel);
}
