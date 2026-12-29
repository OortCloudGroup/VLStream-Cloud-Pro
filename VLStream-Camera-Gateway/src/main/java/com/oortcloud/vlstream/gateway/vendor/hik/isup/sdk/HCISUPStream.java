package com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk;

import com.sun.jna.Callback;
import com.sun.jna.Library;
import com.sun.jna.Pointer;

/**
 * HCISUPStream.h（流媒体服务 SMS，预览取流）JNA 映射，仅包含预览所需接口
 */
public interface HCISUPStream extends Library {

    int INIT_CFG_LIBEAY_PATH = 0;
    int INIT_CFG_SSLEAY_PATH = 1;
    int DATA_TYPE_HEAD = 1;
    int DATA_TYPE_STREAM = 2;

    class NET_EHOME_PREVIEW_CB_MSG extends HikStructure {
        public byte byDataType;
        public byte[] byRes1 = new byte[3];
        public Pointer pRecvdata;
        public int dwDataLen;
        public byte[] byRes2 = new byte[128];
    }

    interface PREVIEW_DATA_CB extends Callback {
        void invoke(int iPreviewHandle, NET_EHOME_PREVIEW_CB_MSG pPreviewCBMsg, Pointer pUserData);
    }

    class NET_EHOME_NEWLINK_CB_MSG extends HikStructure {
        public byte[] szDeviceID = new byte[HCISUPCMS.MAX_DEVICE_ID_LEN];
        public int iSessionID;
        public int dwChannelNo;
        public byte byStreamType;
        public byte[] byRes1 = new byte[2];
        public byte byStreamFormat;
        public byte[] sDeviceSerial = new byte[HCISUPCMS.NET_EHOME_SERIAL_LEN];
        public Pointer fnPreviewDataCB;
        public Pointer pUserData;
        public byte[] byRes = new byte[96];
    }

    interface PREVIEW_NEWLINK_CB extends Callback {
        boolean invoke(int lLinkHandle, NET_EHOME_NEWLINK_CB_MSG pNewLinkCBMsg, Pointer pUserData);
    }

    class NET_EHOME_LISTEN_PREVIEW_CFG extends HikStructure {
        public HCISUPCMS.NET_EHOME_IPADDRESS struIPAdress = new HCISUPCMS.NET_EHOME_IPADDRESS();
        public PREVIEW_NEWLINK_CB fnNewLinkCB;
        public Pointer pUser;
        public byte byLinkMode;
        public byte byLinkEncrypt;
        public byte[] byRes = new byte[126];
    }

    class NET_EHOME_PREVIEW_DATA_CB_PARAM extends HikStructure {
        public PREVIEW_DATA_CB fnPreviewDataCB;
        public Pointer pUserData;
        public byte byStreamFormat;
        public byte[] byRes = new byte[127];
    }

    boolean NET_ESTREAM_Init();

    boolean NET_ESTREAM_Fini();

    boolean NET_ESTREAM_SetSDKInitCfg(int enumType, Pointer lpInBuff);

    boolean NET_ESTREAM_SetSDKLocalCfg(int enumType, Pointer lpInBuff);

    int NET_ESTREAM_GetLastError();

    boolean NET_ESTREAM_SetLogToFile(int iLogLevel, String strLogDir, boolean bAutoDel);

    int NET_ESTREAM_StartListenPreview(NET_EHOME_LISTEN_PREVIEW_CFG pListenParam);

    boolean NET_ESTREAM_StopListenPreview(int iListenHandle);

    boolean NET_ESTREAM_StopPreview(int iPreviewHandle);

    boolean NET_ESTREAM_SetPreviewDataCB(int iHandle, NET_EHOME_PREVIEW_DATA_CB_PARAM pStruCBParam);
}
