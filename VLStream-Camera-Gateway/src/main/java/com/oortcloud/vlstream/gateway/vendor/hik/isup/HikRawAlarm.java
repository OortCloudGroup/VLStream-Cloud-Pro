package com.oortcloud.vlstream.gateway.vendor.hik.isup;

import com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk.HCISUPAlarm;
import com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk.HikStructure;
import com.sun.jna.Pointer;

import java.util.ArrayList;
import java.util.List;

/**
 * SDK 报警回调数据的安全拷贝。
 *
 * 回调返回后 SDK 会释放 pAlarmInfo / pXmlBuf / 图片内存，因此在回调线程里只做内存拷贝，
 * 解析、取图、推送放到后台线程。
 */
public class HikRawAlarm {

    public int alarmType;
    public String serial;
    public byte[] xml;
    public String httpUrl;
    public long receivedAt = System.currentTimeMillis();

    /** EHOME_ISAPI_ALARM */
    public byte[] isapiData;
    public int isapiDataType;
    public final List<Picture> pictures = new ArrayList<>();

    /** EHOME_ALARM_FACESNAP_REPORT */
    public HCISUPAlarm.NET_EHOME_FACESNAP_REPORT faceSnap;

    /** EHOME_ALARM */
    public HCISUPAlarm.NET_EHOME_ALARM_INFO basicAlarm;

    public static class Picture {
        public String fileName;
        public byte[] data;
    }

    public static HikRawAlarm copy(HCISUPAlarm.NET_EHOME_ALARM_MSG msg, int maxPictureBytes) {
        HikRawAlarm raw = new HikRawAlarm();
        raw.alarmType = msg.dwAlarmType;
        raw.serial = HikStructure.str(msg.sSerialNumber);
        if (msg.pXmlBuf != null && msg.dwXmlBufLen > 0) {
            raw.xml = msg.pXmlBuf.getByteArray(0, msg.dwXmlBufLen);
        }
        if (msg.pHttpUrl != null && msg.dwHttpUrlLen > 0) {
            raw.httpUrl = new String(msg.pHttpUrl.getByteArray(0, msg.dwHttpUrlLen), HikStructure.GBK).trim();
        }
        Pointer info = msg.pAlarmInfo;
        if (info == null) {
            return raw;
        }
        switch (msg.dwAlarmType) {
            case HCISUPAlarm.EHOME_ISAPI_ALARM: {
                HCISUPAlarm.NET_EHOME_ALARM_ISAPI_INFO isapi = HikStructure.copyFrom(new HCISUPAlarm.NET_EHOME_ALARM_ISAPI_INFO(), info, msg.dwAlarmInfoLen);
                raw.isapiDataType = isapi.byDataType;
                if (isapi.pAlarmData != null && isapi.dwAlarmDataLen > 0) {
                    raw.isapiData = isapi.pAlarmData.getByteArray(0, isapi.dwAlarmDataLen);
                }
                int picNum = isapi.byPicturesNumber & 0xff;
                if (picNum > 0 && isapi.pPicPackData != null) {
                    int size = new HCISUPAlarm.NET_EHOME_ALARM_ISAPI_PICDATA().size();
                    for (int i = 0; i < picNum && i < 8; i++) {
                        HCISUPAlarm.NET_EHOME_ALARM_ISAPI_PICDATA pic = new HCISUPAlarm.NET_EHOME_ALARM_ISAPI_PICDATA(isapi.pPicPackData.share((long) i * size));
                        pic.read();
                        if (pic.pPicData != null && pic.dwPicLen > 0 && pic.dwPicLen <= maxPictureBytes) {
                            Picture p = new Picture();
                            p.fileName = HikStructure.str(pic.szFilename);
                            p.data = pic.pPicData.getByteArray(0, pic.dwPicLen);
                            raw.pictures.add(p);
                        }
                    }
                }
                break;
            }
            case HCISUPAlarm.EHOME_ALARM_FACESNAP_REPORT:
                raw.faceSnap = HikStructure.copyFrom(new HCISUPAlarm.NET_EHOME_FACESNAP_REPORT(), info, msg.dwAlarmInfoLen);
                break;
            case HCISUPAlarm.EHOME_ALARM:
                raw.basicAlarm = HikStructure.copyFrom(new HCISUPAlarm.NET_EHOME_ALARM_INFO(), info, msg.dwAlarmInfoLen);
                break;
            default:
                break;
        }
        return raw;
    }
}
