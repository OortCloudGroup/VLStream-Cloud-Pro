package com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk;

import com.sun.jna.Callback;
import com.sun.jna.Library;
import com.sun.jna.Pointer;

/**
 * HCISUPSS（图片存储服务 SS）JNA 映射 —— 仅保留网关需要的接口与结构体。
 * 结构体布局来源：官方 ISUPSDK_JAVA_DEMO SdkService/SsService/HCISUPSS.java。
 */
public interface HCISUPSS extends Library {

    int MAX_KMS_USER_LEN = 512;
    int MAX_KMS_PWD_LEN = 512;
    int MAX_CLOUD_AK_SK_LEN = 64;

    /** NET_ESS_SetSDKInitCfg：3-SS 对外（公网）地址 4-libcrypto 5-libssl 6-libsqlite3 */
    int INIT_CFG_SDK_PATH = 1;
    int INIT_CFG_PUBLIC_ADDRESS = 3;
    int INIT_CFG_LIBEAY_PATH = 4;
    int INIT_CFG_SSLEAY_PATH = 5;
    int INIT_CFG_SQLITE3_PATH = 6;

    interface EHomeSSMsgCallBack extends Callback {
        boolean invoke(int iHandle, int enumType, Pointer pOutBuffer, int dwOutLen, Pointer pInBuffer, int dwInLen, Pointer pUser);
    }

    /**
     * 存储回调：设备上传图片后由平台落盘，并把文件路径写回 pFilePath；SS 自行维护 URL → 文件 映射并提供下载
     */
    interface EHomeSSStorageCallBack extends Callback {
        boolean invoke(int iHandle, String pFileName, Pointer pFileBuf, int dwFileLen, Pointer pFilePath, Pointer pUser);
    }

    class NET_EHOME_SS_LOCAL_SDK_PATH extends HikStructure {
        public byte[] sPath = new byte[260];
        public byte[] byRes = new byte[128];
    }

    class NET_EHOME_SS_LISTEN_PARAM extends HikStructure {
        public HCISUPCMS.NET_EHOME_IPADDRESS struAddress = new HCISUPCMS.NET_EHOME_IPADDRESS();
        public byte[] szKMS_UserName = new byte[MAX_KMS_USER_LEN];
        public byte[] szKMS_Password = new byte[MAX_KMS_PWD_LEN];
        public EHomeSSStorageCallBack fnSStorageCb;
        public EHomeSSMsgCallBack fnSSMsgCb;
        public byte[] szAccessKey = new byte[MAX_CLOUD_AK_SK_LEN];
        public byte[] szSecretKey = new byte[MAX_CLOUD_AK_SK_LEN];
        public Pointer pUserData;
        public byte byHttps;
        public byte[] byRes1 = new byte[3];
        /** EHomeSSRWCallBack（未使用，按指针占位） */
        public Pointer fnSSRWCb;
        /** EHomeSSRWCallBackEx（未使用，按指针占位） */
        public Pointer fnSSRWCbEx;
        public byte bySecurityMode;
        public byte[] byRes = new byte[51];
    }

    boolean NET_ESS_Init();

    boolean NET_ESS_Fini();

    int NET_ESS_GetLastError();

    boolean NET_ESS_SetLogToFile(int iLogLevel, String strLogDir, boolean bAutoDel);

    boolean NET_ESS_SetSDKInitCfg(int enumType, Pointer lpInBuff);

    int NET_ESS_StartListen(NET_EHOME_SS_LISTEN_PARAM pSSListenParam);

    boolean NET_ESS_StopListen(int lListenHandle);
}
