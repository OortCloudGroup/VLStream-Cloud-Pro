package com.oortcloud.vlstream.gateway.vendor.hik.isup;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.core.DeviceRegistry;
import com.oortcloud.vlstream.gateway.core.DeviceSession;
import com.oortcloud.vlstream.gateway.core.media.PsRtpPusher;
import com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk.HCISUPCMS;
import com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk.HCISUPStream;
import com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk.HikSdkLoader;
import com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk.HikStructure;
import com.sun.jna.Pointer;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * ISUP 实时预览：SMS 接收设备推流（PS），封装 RTP 推给 ZLMediaKit；空闲超时自动停流
 */
@Slf4j
public class HikIsupLive {

    private final HikSdkLoader sdk;
    private final CameraGatewayProperties.Isup cfg;
    private final DeviceRegistry registry;
    private final Map<String, LiveSession> byDevice = new ConcurrentHashMap<>();
    private final Map<Integer, LiveSession> bySession = new ConcurrentHashMap<>();
    private final Map<Integer, LiveSession> byPreview = new ConcurrentHashMap<>();
    private final HCISUPStream.PREVIEW_NEWLINK_CB newLinkCb = this::onNewLink;
    private final HCISUPStream.PREVIEW_DATA_CB dataCb = this::onData;
    private final ScheduledExecutorService reaper = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "isup-live-reaper");
        t.setDaemon(true);
        return t;
    });
    private int listenHandle = -1;
    private boolean inited;

    static class LiveSession {
        final String deviceId;
        final int loginId;
        final int ssrc;
        final PsRtpPusher pusher;
        volatile int sessionId = -1;
        volatile int previewHandle = -1;
        volatile long lastAccess = System.currentTimeMillis();
        volatile long bytes;

        LiveSession(String deviceId, int loginId, int ssrc, PsRtpPusher pusher) {
            this.deviceId = deviceId;
            this.loginId = loginId;
            this.ssrc = ssrc;
            this.pusher = pusher;
        }
    }

    public HikIsupLive(HikSdkLoader sdk, CameraGatewayProperties.Isup cfg, DeviceRegistry registry) {
        this.sdk = sdk;
        this.cfg = cfg;
        this.registry = registry;
    }

    public void start(String logDir) {
        HCISUPStream stream = sdk.getStream();
        java.nio.file.Path comLink = java.nio.file.Paths.get("HCAapSDKCom").toAbsolutePath();
        if (!java.nio.file.Files.exists(comLink)) {
            try {
                java.nio.file.Files.createSymbolicLink(comLink, sdk.comDir().toPath());
            } catch (Exception ex) {
                log.warn("[ISUP取流] 创建 HCAapSDKCom 链接失败：{}", ex.getMessage());
            }
        }
        stream.NET_ESTREAM_SetSDKInitCfg(HCISUPStream.INIT_CFG_LIBEAY_PATH, keepPath(sdk.cryptoPath()));
        stream.NET_ESTREAM_SetSDKInitCfg(HCISUPStream.INIT_CFG_SSLEAY_PATH, keepPath(sdk.sslPath()));
        if (!stream.NET_ESTREAM_SetSDKLocalCfg(HCISUPCMS.LOCAL_CFG_COM_PATH, keepPath(sdk.comPath()))) {
            log.warn("[ISUP取流] 设置 HCAapSDKCom 路径失败，错误码 {}", stream.NET_ESTREAM_GetLastError());
        }
        if (!stream.NET_ESTREAM_Init()) {
            throw new IllegalStateException("NET_ESTREAM_Init 失败，错误码 " + stream.NET_ESTREAM_GetLastError());
        }
        inited = true;
        stream.NET_ESTREAM_SetLogToFile(cfg.getSdkLogLevel(), new File(logDir).getAbsolutePath(), true);
        HCISUPStream.NET_EHOME_LISTEN_PREVIEW_CFG listen = new HCISUPStream.NET_EHOME_LISTEN_PREVIEW_CFG();
        HikStructure.put(listen.struIPAdress.szIP, cfg.getListenIp());
        listen.struIPAdress.wPort = (short) cfg.getSmsPort();
        listen.fnNewLinkCB = newLinkCb;
        listen.byLinkMode = 0;
        listen.write();
        listenHandle = stream.NET_ESTREAM_StartListenPreview(listen);
        if (listenHandle < 0) {
            throw new IllegalStateException("SMS 预览监听失败 " + cfg.getListenIp() + ":" + cfg.getSmsPort() + "，错误码 " + stream.NET_ESTREAM_GetLastError());
        }
        reaper.scheduleWithFixedDelay(this::reapIdle, 30, 30, TimeUnit.SECONDS);
        log.info("[ISUP取流] SMS 已监听 {}:{}，下发地址 {}:{}，ZLM {}:{}", cfg.getListenIp(), cfg.getSmsPort(),
                cfg.getPublicHost(), publicSmsPort(), cfg.getZlmRtpHost(), cfg.getZlmRtpPort());
    }

    private final java.util.List<Object> keep = new java.util.ArrayList<>();

    private Pointer keepPath(String path) {
        HCISUPCMS.BYTE_ARRAY arr = HikSdkLoader.pathArg(path);
        keep.add(arr);
        return arr.getPointer();
    }

    private int publicSmsPort() {
        return cfg.getPublicSmsPort() > 0 ? cfg.getPublicSmsPort() : cfg.getSmsPort();
    }

    public synchronized Map<String, Object> open(String deviceId) {
        LiveSession s = byDevice.get(deviceId);
        if (s == null) {
            DeviceSession ds = registry.byDeviceId(deviceId).orElseThrow(() -> new IllegalArgumentException("设备不在线：" + deviceId));
            if (ds.getLoginId() == null) {
                throw new IllegalStateException("设备无登录句柄：" + deviceId);
            }
            int ssrc = (deviceId.hashCode() & 0x7fffffff) | 0x10000000;
            s = new LiveSession(deviceId, ds.getLoginId(), ssrc, new PsRtpPusher(cfg.getZlmRtpHost(), cfg.getZlmRtpPort(), ssrc));
            HCISUPCMS.NET_EHOME_PREVIEWINFO_IN_V11 in = new HCISUPCMS.NET_EHOME_PREVIEWINFO_IN_V11();
            in.iChannel = 1;
            in.dwStreamType = cfg.getLiveStreamType();
            in.dwLinkMode = 0;
            HikStructure.put(in.struStreamSever.szIP, cfg.getPublicHost());
            in.struStreamSever.wPort = (short) publicSmsPort();
            in.write();
            HCISUPCMS.NET_EHOME_PREVIEWINFO_OUT out = new HCISUPCMS.NET_EHOME_PREVIEWINFO_OUT();
            out.write();
            if (!sdk.getCms().NET_ECMS_StartGetRealStreamV11(s.loginId, in, out)) {
                throw new IllegalStateException("请求设备推流失败，错误码 " + sdk.getCms().NET_ECMS_GetLastError());
            }
            out.read();
            s.sessionId = out.lSessionID;
            bySession.put(s.sessionId, s);
            byDevice.put(deviceId, s);
            HCISUPCMS.NET_EHOME_PUSHSTREAM_IN push = new HCISUPCMS.NET_EHOME_PUSHSTREAM_IN();
            push.dwSize = push.size();
            push.lSessionID = s.sessionId;
            push.write();
            HCISUPCMS.NET_EHOME_PUSHSTREAM_OUT pushOut = new HCISUPCMS.NET_EHOME_PUSHSTREAM_OUT();
            pushOut.dwSize = pushOut.size();
            pushOut.write();
            if (!sdk.getCms().NET_ECMS_StartPushRealStream(s.loginId, push, pushOut)) {
                int err = sdk.getCms().NET_ECMS_GetLastError();
                stop(s);
                throw new IllegalStateException("设备开始推流失败，错误码 " + err);
            }
            log.info("[ISUP取流] 开始预览 device={} session={} stream={}", deviceId, s.sessionId, PsRtpPusher.streamId(ssrc));
        }
        s.lastAccess = System.currentTimeMillis();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("deviceId", deviceId);
        r.put("stream", PsRtpPusher.streamId(s.ssrc));
        r.put("app", "rtp");
        r.put("sessionId", s.sessionId);
        r.put("receivedBytes", s.bytes);
        return com.oortcloud.vlstream.gateway.core.media.ZlmMediaHelper.enrichPlayUrls(r, cfg.getZlmHttpBase(), cfg.getZlmRtpHost());
    }

    public synchronized void stopDevice(String deviceId) {
        LiveSession s = byDevice.get(deviceId);
        if (s != null) {
            stop(s);
        }
    }

    private boolean onNewLink(int lLinkHandle, HCISUPStream.NET_EHOME_NEWLINK_CB_MSG msg, Pointer user) {
        LiveSession s = bySession.get(msg.iSessionID);
        if (s == null) {
            log.warn("[ISUP取流] 未知会话 session={} link={}", msg.iSessionID, lLinkHandle);
            return false;
        }
        s.previewHandle = lLinkHandle;
        byPreview.put(lLinkHandle, s);
        HCISUPStream.NET_EHOME_PREVIEW_DATA_CB_PARAM p = new HCISUPStream.NET_EHOME_PREVIEW_DATA_CB_PARAM();
        p.fnPreviewDataCB = dataCb;
        p.byStreamFormat = 0;
        p.write();
        if (!sdk.getStream().NET_ESTREAM_SetPreviewDataCB(lLinkHandle, p)) {
            log.warn("[ISUP取流] 设置数据回调失败 link={} 错误码 {}", lLinkHandle, sdk.getStream().NET_ESTREAM_GetLastError());
        }
        log.info("[ISUP取流] 设备已连接 SMS device={} session={} link={}", s.deviceId, msg.iSessionID, lLinkHandle);
        return true;
    }

    private void onData(int previewHandle, HCISUPStream.NET_EHOME_PREVIEW_CB_MSG msg, Pointer user) {
        if (msg == null || msg.byDataType != HCISUPStream.DATA_TYPE_STREAM || msg.pRecvdata == null || msg.dwDataLen <= 0) {
            return;
        }
        LiveSession s = byPreview.get(previewHandle);
        if (s == null) {
            return;
        }
        byte[] data = msg.pRecvdata.getByteArray(0, msg.dwDataLen);
        s.bytes += data.length;
        s.pusher.send(data);
    }

    private void reapIdle() {
        long idleMs = cfg.getLiveIdleSeconds() * 1000L;
        for (LiveSession s : byDevice.values().toArray(new LiveSession[0])) {
            if (System.currentTimeMillis() - s.lastAccess > idleMs) {
                log.info("[ISUP取流] 空闲停流 device={}", s.deviceId);
                synchronized (this) {
                    stop(s);
                }
            }
        }
    }

    private void stop(LiveSession s) {
        try {
            if (s.sessionId >= 0) {
                sdk.getCms().NET_ECMS_StopGetRealStream(s.loginId, s.sessionId);
            }
            if (s.previewHandle >= 0) {
                sdk.getStream().NET_ESTREAM_StopPreview(s.previewHandle);
            }
        } catch (Throwable ex) {
            log.warn("[ISUP取流] 停流异常 device={}: {}", s.deviceId, ex.getMessage());
        }
        s.pusher.close();
        byDevice.remove(s.deviceId, s);
        bySession.remove(s.sessionId);
        byPreview.remove(s.previewHandle);
    }

    public synchronized void shutdown() {
        reaper.shutdownNow();
        for (LiveSession s : byDevice.values().toArray(new LiveSession[0])) {
            stop(s);
        }
        if (listenHandle >= 0) {
            sdk.getStream().NET_ESTREAM_StopListenPreview(listenHandle);
            listenHandle = -1;
        }
        if (inited) {
            sdk.getStream().NET_ESTREAM_Fini();
            inited = false;
        }
        keep.clear();
    }
}
