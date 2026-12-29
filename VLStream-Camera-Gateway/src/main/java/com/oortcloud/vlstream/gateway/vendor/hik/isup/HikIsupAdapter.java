package com.oortcloud.vlstream.gateway.vendor.hik.isup;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.core.AiEventDispatcher;
import com.oortcloud.vlstream.gateway.core.CameraVendorAdapter;
import com.oortcloud.vlstream.gateway.core.DeviceRegistry;
import com.oortcloud.vlstream.gateway.core.DeviceSession;
import com.oortcloud.vlstream.gateway.core.LiveStreamCapable;
import com.oortcloud.vlstream.gateway.core.PtzCapable;
import com.oortcloud.vlstream.gateway.core.SnapshotCapable;
import com.oortcloud.vlstream.gateway.core.media.ZlmMediaHelper;
import com.oortcloud.vlstream.gateway.model.AiEvent;
import com.oortcloud.vlstream.gateway.model.StandardEventType;
import com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk.*;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 海康 ISUP 5.0 接入适配器
 *
 * <pre>
 * 摄像头 ──ISUP注册──▶ CMS(7660)  ── 上线时回填 报警服务器 / 图片服务器（穿透后的公网地址）
 *        ──事件(MQTT)─▶ AMS(7663)  ── EHomeMsgCallBack：只拷贝内存后入队
 *        ──抓拍图────▶ SS(6011)   ── 存储回调落盘，事件中的图片 URL 回本机 SS 取图
 *                                    ▼
 *                   HikAlarmConverter → 统一 AI 事件 → AiEventDispatcher → person-server
 * </pre>
 *
 * 多设备：DeviceRegistry 按 lUserID / 设备ID / 序列号 / IP 管理（修正 Demo 单设备问题）。
 */
@Slf4j
@Component
public class HikIsupAdapter implements CameraVendorAdapter, LiveStreamCapable, PtzCapable, SnapshotCapable {

    public static final String NAME = "HIK_ISUP";

    private final CameraGatewayProperties properties;
    private final DeviceRegistry registry = new DeviceRegistry();
    private volatile HikIsupLive live;

    private volatile AiEventDispatcher dispatcher;
    private HikSdkLoader sdk;
    private int cmsHandle = -1;
    private int alarmHandle = -1;
    private final List<Structure> nativeArgs = new ArrayList<>();
    private int ssHandle = -1;
    private boolean cmsInited;
    private boolean alarmInited;
    private boolean ssInited;

    /** JNA 回调与监听参数必须保持强引用，防止被 GC 后 native 回调崩溃 */
    private RegisterCallback registerCallback;
    private AlarmCallback alarmCallback;
    private StorageCallback storageCallback;
    private SsMsgCallback ssMsgCallback;
    private HCISUPCMS.NET_EHOME_CMS_LISTEN_PARAM cmsListenParam;
    private HCISUPAlarm.NET_EHOME_ALARM_LISTEN_PARAM alarmListenParam;
    private HCISUPSS.NET_EHOME_SS_LISTEN_PARAM ssListenParam;

    private ThreadPoolExecutor worker;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public HikIsupAdapter(CameraGatewayProperties properties) {
        this.properties = properties;
    }

    private CameraGatewayProperties.Isup cfg() {
        return properties.getIsup();
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean enabled() {
        return cfg().isEnabled();
    }

    // ======================== 生命周期 ========================

    @Override
    public synchronized void start(AiEventDispatcher dispatcher) {
        this.dispatcher = dispatcher;
        CameraGatewayProperties.Isup c = cfg();
        if (isBlank(c.getIsupKey())) {
            throw new IllegalStateException("未配置 ai-camera.isup.isup-key（ISUP_KEY），须与摄像头 ISUP 登录密钥一致");
        }
        if (isBlank(c.getPublicHost())) {
            throw new IllegalStateException("未配置 ai-camera.isup.public-host（ISUP_PUBLIC_HOST）：摄像头在另一局域网，须填内网穿透后的地址");
        }
        worker = new ThreadPoolExecutor(2, 2, 60, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1000),
                r -> {
                    Thread t = new Thread(r, "isup-alarm-worker");
                    t.setDaemon(true);
                    return t;
                }, new ThreadPoolExecutor.DiscardOldestPolicy());

        sdk = new HikSdkLoader(c);
        sdk.load();
        mkdirs(c.getSdkLogDir());
        mkdirs(c.getPicDir());

        initSs();
        if (c.isAlarmUseCmsPort()) {
            initCms();
            initAlarm();
        } else {
            initAlarm();
            initCms();
        }
        log.info("[ISUP] 已启动：CMS {}:{}，AMS {}:{}（type={}），SS {}:{}；下发设备地址 {} CMS:{} AMS:{} SS:{}",
                c.getListenIp(), c.getCmsPort(), c.getListenIp(), c.getAlarmPort(), c.getAlarmServerType(), c.getListenIp(), c.getPicPort(),
                c.getPublicHost(), c.getPublicCmsPort(), c.getPublicAlarmPort(), c.getPublicPicPort());
        if (c.isLiveEnabled()) {
            try {
                HikIsupLive l = new HikIsupLive(sdk, c, registry);
                l.start(sdkLogDir());
                live = l;
            } catch (Throwable ex) {
                log.error("[ISUP取流] SMS 启动失败，实时预览不可用：{}", ex.getMessage());
            }
        }
    }

    @Override
    public boolean ownsDevice(String deviceId) {
        return resolveSession(deviceId).isPresent();
    }

    Optional<DeviceSession> resolveSession(String key) {
        if (isBlank(key)) {
            return Optional.empty();
        }
        Optional<DeviceSession> byId = registry.byDeviceId(key);
        if (byId.isPresent()) {
            return byId;
        }
        Optional<DeviceSession> bySerial = registry.bySerial(key);
        if (bySerial.isPresent()) {
            return bySerial;
        }
        for (DeviceSession session : registry.all()) {
            if (key.equals(session.getDeviceCode())) {
                return Optional.of(session);
            }
        }
        for (Map.Entry<String, String> entry : cfg().getDeviceCodeMapping().entrySet()) {
            if (key.equals(entry.getValue())) {
                Optional<DeviceSession> mapped = registry.byDeviceId(entry.getKey());
                if (mapped.isPresent()) {
                    return mapped;
                }
            }
        }
        return Optional.empty();
    }

    DeviceRegistry registry() {
        return registry;
    }

    void setLiveForTest(HikIsupLive live) {
        this.live = live;
    }

    @Override
    public Map<String, Object> openLive(String deviceId) {
        HikIsupLive l = live;
        if (l == null) {
            throw new IllegalStateException("ISUP 实时预览未启用或 SMS 启动失败");
        }
        String resolvedId = resolveSession(deviceId)
                .map(DeviceSession::getDeviceId)
                .orElse(deviceId);
        return l.open(resolvedId);
    }

    @Override
    public void stopLive(String deviceId) {
        HikIsupLive l = live;
        if (l == null) {
            return;
        }
        String resolvedId = resolveSession(deviceId)
                .map(DeviceSession::getDeviceId)
                .orElse(deviceId);
        l.stopDevice(resolvedId);
    }

    @Override
    public void ptzControl(String deviceId, int channel, String action, int speed, boolean stop) {
        int ch = Math.max(1, channel);
        String act = action == null ? "stop" : action.trim().toLowerCase(Locale.ROOT);
        int clamped = Math.max(1, Math.min(100, speed));
        int pan = 0;
        int tilt = 0;
        int zoom = 0;
        int focus = 0;
        boolean isFocus = false;
        if (!stop && !"stop".equals(act)) {
            switch (act) {
                case "up": tilt = clamped; break;
                case "down": tilt = -clamped; break;
                case "left": pan = -clamped; break;
                case "right": pan = clamped; break;
                case "upleft": pan = -clamped; tilt = clamped; break;
                case "upright": pan = clamped; tilt = clamped; break;
                case "downleft": pan = -clamped; tilt = -clamped; break;
                case "downright": pan = clamped; tilt = -clamped; break;
                case "zoomin": zoom = clamped; break;
                case "zoomout": zoom = -clamped; break;
                case "focusin": focus = clamped; isFocus = true; break;
                case "focusout": focus = -clamped; isFocus = true; break;
                default:
                    throw new IllegalArgumentException("不支持的 PTZ 动作：" + action);
            }
        }
        if (isFocus) {
            String xml = "<FocusData><focus>" + focus + "</focus></FocusData>";
            isapi(deviceId, "PUT", "/ISAPI/Image/channels/" + ch + "/focus", xml.getBytes(StandardCharsets.UTF_8), 6000);
        } else {
            String xml = "<PTZData><pan>" + pan + "</pan><tilt>" + tilt + "</tilt><zoom>" + zoom + "</zoom></PTZData>";
            isapi(deviceId, "PUT", "/ISAPI/PTZCtrl/channels/" + ch + "/continuous", xml.getBytes(StandardCharsets.UTF_8), 6000);
        }
    }

    @Override
    public byte[] captureSnapshot(String deviceId, int channel) {
        int ch = Math.max(1, channel);
        try {
            byte[] data = isapi(deviceId, "GET", "/ISAPI/Streaming/channels/" + (ch * 100 + 1) + "/picture", null, 8000);
            if (isJpeg(data)) {
                return data;
            }
        } catch (Exception ex) {
            log.warn("[ISUP抓图] ISAPI 抓拍失败，尝试回退 ZLM getSnap device={} err={}", deviceId, ex.getMessage());
        }
        Map<String, Object> streamInfo = openLive(deviceId);
        String flvUrl = String.valueOf(streamInfo.getOrDefault("flvUrl", ""));
        byte[] snap = ZlmMediaHelper.getSnap(cfg().getZlmHttpBase(), cfg().getZlmRtpHost(), flvUrl, 8, cfg().getZlmSecret());
        if (isJpeg(snap)) {
            return snap;
        }
        throw new IllegalStateException("ISUP 抓图失败：设备未返回有效 JPEG 且 ZLM 抓拍兜底失败");
    }

    @Override
    public synchronized void stop() {
        if (sdk == null) {
            return;
        }
        if (live != null) {
            try {
                live.shutdown();
            } catch (Throwable ex) {
                log.warn("[ISUP取流] 停止 SMS 异常：{}", ex.getMessage());
            }
            live = null;
        }
        try {
            if (cmsHandle >= 0) {
                sdk.getCms().NET_ECMS_StopListen(cmsHandle);
            }
            if (cmsInited) {
                sdk.getCms().NET_ECMS_Fini();
            }
        } catch (Throwable e) {
            log.warn("[ISUP] 停止 CMS 异常：{}", e.getMessage());
        }
        try {
            if (alarmHandle >= 0) {
                sdk.getAlarm().NET_EALARM_StopListen(alarmHandle);
            }
            if (alarmInited) {
                sdk.getAlarm().NET_EALARM_Fini();
            }
        } catch (Throwable e) {
            log.warn("[ISUP] 停止 AMS 异常：{}", e.getMessage());
        }
        try {
            if (ssHandle >= 0) {
                sdk.getSs().NET_ESS_StopListen(ssHandle);
            }
            if (ssInited) {
                sdk.getSs().NET_ESS_Fini();
            }
        } catch (Throwable e) {
            log.warn("[ISUP] 停止 SS 异常：{}", e.getMessage());
        }
        cmsHandle = alarmHandle = ssHandle = -1;
        cmsInited = alarmInited = ssInited = false;
        nativeArgs.clear();
        registry.clear();
        if (worker != null) {
            worker.shutdownNow();
        }
        log.info("[ISUP] 已停止");
    }

    @Override
    public Collection<DeviceSession> onlineDevices() {
        return registry.all();
    }

    // ======================== 初始化 ========================

    private void initCms() {
        HCISUPCMS cms = sdk.getCms();
        cms.NET_ECMS_SetSDKInitCfg(HCISUPCMS.INIT_CFG_LIBEAY_PATH, keep(HikSdkLoader.pathArg(sdk.cryptoPath())));
        cms.NET_ECMS_SetSDKInitCfg(HCISUPCMS.INIT_CFG_SSLEAY_PATH, keep(HikSdkLoader.pathArg(sdk.sslPath())));
        if (!cms.NET_ECMS_Init()) {
            throw new IllegalStateException("NET_ECMS_Init 失败，错误码 " + cms.NET_ECMS_GetLastError());
        }
        cmsInited = true;
        cms.NET_ECMS_SetSDKLocalCfg(HCISUPCMS.LOCAL_CFG_COM_PATH, keep(HikSdkLoader.pathArg(sdk.comPath())));
        cms.NET_ECMS_SetLogToFile(cfg().getSdkLogLevel(), sdkLogDir(), true);

        registerCallback = new RegisterCallback();
        cmsListenParam = new HCISUPCMS.NET_EHOME_CMS_LISTEN_PARAM();
        HikStructure.put(cmsListenParam.struAddress.szIP, cfg().getListenIp());
        cmsListenParam.struAddress.wPort = (short) cfg().getCmsPort();
        cmsListenParam.fnCB = registerCallback;
        cmsListenParam.write();
        cmsHandle = cms.NET_ECMS_StartListen(cmsListenParam);
        if (cmsHandle < 0) {
            throw new IllegalStateException("CMS 注册服务监听失败 " + cfg().getListenIp() + ":" + cfg().getCmsPort()
                    + "，错误码 " + cms.NET_ECMS_GetLastError());
        }
    }

    private void initAlarm() {
        HCISUPAlarm alarm = sdk.getAlarm();
        alarm.NET_EALARM_SetSDKInitCfg(0, keep(HikSdkLoader.pathArg(sdk.cryptoPath())));
        alarm.NET_EALARM_SetSDKInitCfg(1, keep(HikSdkLoader.pathArg(sdk.sslPath())));
        if (!alarm.NET_EALARM_Init()) {
            throw new IllegalStateException("NET_EALARM_Init 失败，错误码 " + alarm.NET_EALARM_GetLastError());
        }
        alarmInited = true;
        alarm.NET_EALARM_SetSDKLocalCfg(5, keep(HikSdkLoader.pathArg(sdk.comPath())));
        alarm.NET_EALARM_SetLogToFile(cfg().getSdkLogLevel(), sdkLogDir(), true);

        alarmCallback = new AlarmCallback();
        alarmListenParam = new HCISUPAlarm.NET_EHOME_ALARM_LISTEN_PARAM();
        HikStructure.put(alarmListenParam.struAddress.szIP, cfg().getListenIp());
        if (cfg().getAlarmServerType() == 2) {
            // ISUP5.0 MQTT，复用 TCP 端口
            alarmListenParam.struAddress.wPort = (short) cfg().getAlarmPort();
            alarmListenParam.byProtocolType = 2;
        } else {
            alarmListenParam.struAddress.wPort = (short) cfg().getAlarmUdpPort();
            alarmListenParam.byProtocolType = 1;
        }
        alarmListenParam.fnMsgCb = alarmCallback;
        alarmListenParam.byUseCmsPort = 0;
        if (cfg().isAlarmUseCmsPort()) {
            HikStructure.put(alarmListenParam.struAddress.szIP, "127.0.0.1");
            alarmListenParam.struAddress.wPort = (short) cfg().getCmsPort();
            alarmListenParam.byUseCmsPort = 1;
        }
        alarmListenParam.write();
        alarmHandle = alarm.NET_EALARM_StartListen(alarmListenParam);
        if (alarmHandle < 0) {
            throw new IllegalStateException("AMS 报警服务监听失败 " + cfg().getListenIp() + ":" + alarmListenParam.struAddress.wPort
                    + "，错误码 " + alarm.NET_EALARM_GetLastError());
        }
    }

    /**
     * SS 图片服务：失败不熔断整体（事件仍可建单，只是没有抓拍图）
     */
    private void initSs() {
        try {
            HCISUPSS ss = sdk.getSs();
            ss.NET_ESS_SetLogToFile(cfg().getSdkLogLevel(), sdkLogDir(), true);
            HCISUPSS.NET_EHOME_SS_LOCAL_SDK_PATH sdkPath = new HCISUPSS.NET_EHOME_SS_LOCAL_SDK_PATH();
            File ssDir = new File(cfg().getSsDataDir()).getAbsoluteFile();
            if (!ssDir.isDirectory() && !ssDir.mkdirs()) {
                log.warn("[ISUP] SS 数据目录创建失败：{}", ssDir);
            }
            HikStructure.put(sdkPath.sPath, ssDir.getAbsolutePath() + File.separator);
            sdkPath.write();
            if (!ss.NET_ESS_SetSDKInitCfg(HCISUPSS.INIT_CFG_SDK_PATH, keep(sdkPath))) {
                log.warn("[ISUP] 设置 SS 组件加载路径失败，错误码 {}", ss.NET_ESS_GetLastError());
            }
            ss.NET_ESS_SetSDKInitCfg(HCISUPSS.INIT_CFG_LIBEAY_PATH, keep(HikSdkLoader.pathArg(sdk.cryptoPath())));
            ss.NET_ESS_SetSDKInitCfg(HCISUPSS.INIT_CFG_SSLEAY_PATH, keep(HikSdkLoader.pathArg(sdk.sslPath())));
            ss.NET_ESS_SetSDKInitCfg(HCISUPSS.INIT_CFG_SQLITE3_PATH, keep(HikSdkLoader.pathArg(sdk.sqlitePath())));
            if (!ss.NET_ESS_Init()) {
                log.error("[ISUP] NET_ESS_Init 失败，错误码 {}，抓拍图不可用", ss.NET_ESS_GetLastError());
                return;
            }
            ssInited = true;
            // 图片服务器对外地址（穿透地址）
            HCISUPCMS.NET_EHOME_IPADDRESS pub = new HCISUPCMS.NET_EHOME_IPADDRESS();
            HikStructure.put(pub.szIP, cfg().getPublicHost());
            pub.wPort = (short) cfg().getPublicPicPort();
            pub.write();
            if (!ss.NET_ESS_SetSDKInitCfg(HCISUPSS.INIT_CFG_PUBLIC_ADDRESS, keep(pub))) {
                log.warn("[ISUP] 设置 SS 对外地址失败，错误码 {}", ss.NET_ESS_GetLastError());
            }

            storageCallback = new StorageCallback();
            ssMsgCallback = new SsMsgCallback();
            ssListenParam = new HCISUPSS.NET_EHOME_SS_LISTEN_PARAM();
            HikStructure.put(ssListenParam.struAddress.szIP, cfg().getListenIp());
            ssListenParam.struAddress.wPort = (short) cfg().getPicPort();
            HikStructure.put(ssListenParam.szAccessKey, cfg().getCloudAk());
            HikStructure.put(ssListenParam.szSecretKey, cfg().getCloudSk());
            HikStructure.put(ssListenParam.szKMS_UserName, "test");
            HikStructure.put(ssListenParam.szKMS_Password, "12345");
            ssListenParam.byHttps = 0;
            ssListenParam.fnSStorageCb = storageCallback;
            ssListenParam.fnSSMsgCb = ssMsgCallback;
            ssListenParam.bySecurityMode = 1;
            ssListenParam.write();
            ssHandle = ss.NET_ESS_StartListen(ssListenParam);
            if (ssHandle < 0) {
                log.error("[ISUP] SS 图片服务监听失败 {}:{}，错误码 {}，抓拍图不可用", cfg().getListenIp(), cfg().getPicPort(), ss.NET_ESS_GetLastError());
            }
        } catch (Throwable e) {
            log.error("[ISUP] SS 图片服务初始化异常，抓拍图不可用：{}", e.getMessage(), e);
        }
    }

    // ======================== CMS 注册回调 ========================

    class RegisterCallback implements HCISUPCMS.DEVICE_REGISTER_CB {
        @Override
        public boolean invoke(int lUserID, int dwDataType, Pointer pOutBuffer, int dwOutLen, Pointer pInBuffer, int dwInLen, Pointer pUser) {
            try {
                switch (dwDataType) {
                    case HCISUPCMS.ENUM_DEV_ON:
                        return onDeviceOnline(lUserID, pOutBuffer, dwOutLen, pInBuffer, dwInLen);
                    case HCISUPCMS.ENUM_DEV_AUTH:
                        writeString(pInBuffer, cfg().getIsupKey(), dwInLen);
                        break;
                    case HCISUPCMS.ENUM_DEV_SESSIONKEY:
                        onSessionKey(pOutBuffer, dwOutLen);
                        break;
                    case HCISUPCMS.ENUM_DEV_DAS_REQ:
                        String das = "{\"Type\":\"DAS\",\"DasInfo\":{\"Address\":\"" + cfg().getPublicHost() + "\",\"Domain\":\"\",\"ServerID\":\"\",\"Port\":"
                                + cfg().getPublicCmsPort() + ",\"UdpPort\":0}}";
                        writeString(pInBuffer, das, dwInLen);
                        break;
                    case HCISUPCMS.ENUM_DEV_OFF:
                        onDeviceOffline(lUserID);
                        break;
                    case HCISUPCMS.ENUM_DEV_DAS_EHOMEKEY_ERROR:
                        log.error("[ISUP] 设备 lUserID={} ISUP 密钥校验失败，请核对摄像头 ISUP 登录密钥与 ISUP_KEY 一致", lUserID);
                        break;
                    default:
                        log.debug("[ISUP] 注册回调 type={} lUserID={}", dwDataType, lUserID);
                        break;
                }
            } catch (Throwable e) {
                log.error("[ISUP] 注册回调异常 type={} lUserID={}", dwDataType, lUserID, e);
            }
            return true;
        }
    }

    private boolean onDeviceOnline(int lUserID, Pointer pOutBuffer, int dwOutLen, Pointer pInBuffer, int dwInLen) {
        HCISUPCMS.NET_EHOME_DEV_REG_INFO_V12 reg = HikStructure.copyFrom(new HCISUPCMS.NET_EHOME_DEV_REG_INFO_V12(), pOutBuffer, dwOutLen);

        // 回填服务器信息：报警服务器、图片服务器（必须是设备可达的穿透地址）
        CameraGatewayProperties.Isup c = cfg();
        HCISUPCMS.NET_EHOME_SERVER_INFO_V50 server = new HCISUPCMS.NET_EHOME_SERVER_INFO_V50();
        server.dwSize = server.size();
        HikStructure.put(server.struTCPAlarmSever.szIP, c.getPublicHost());
        HikStructure.put(server.struUDPAlarmSever.szIP, c.getPublicHost());
        server.struTCPAlarmSever.wPort = (short) c.getPublicAlarmPort();
        server.struUDPAlarmSever.wPort = (short) c.getPublicAlarmUdpPort();
        server.dwAlarmServerType = c.getAlarmServerType();
        HikStructure.put(server.struPictureSever.szIP, c.getPublicHost());
        server.struPictureSever.wPort = (short) c.getPublicPicPort();
        server.dwPicServerType = c.getPicServerType();
        HikStructure.put(server.byClouldAccessKey, c.getCloudAk());
        HikStructure.put(server.byClouldSecretKey, c.getCloudSk());
        server.dwClouldPoolId = 1;
        server.write();
        int len = dwInLen > 0 ? Math.min(server.size(), dwInLen) : server.size();
        pInBuffer.write(0, server.getPointer().getByteArray(0, len), 0, len);

        DeviceSession s = new DeviceSession();
        s.setAdapter(NAME);
        s.setDeviceId(HikStructure.str(reg.struRegInfo.byDeviceID));
        s.setDeviceCode(c.getDeviceCodeMapping().getOrDefault(s.getDeviceId(), s.getDeviceId()));
        s.setSerial(HikStructure.str(reg.struRegInfo.sDeviceSerial));
        s.setLoginId(lUserID);
        s.setIp(HikStructure.str(reg.struRegInfo.struDevAdd.szIP));
        s.setPort(reg.struRegInfo.struDevAdd.wPort & 0xffff);
        s.setFirmware(HikStructure.str(reg.struRegInfo.byFirmwareVersion));
        s.setProtocolVersion(HikStructure.str(reg.struRegInfo.byDevProtocolVersion));
        s.setOnlineTime(OffsetDateTime.now(ZoneOffset.ofHours(8)));
        registry.online(s);
        log.info("[ISUP] 设备上线 deviceId={} code={} serial={} ip={}:{} fw={} lUserID={}", s.getDeviceId(), s.getDeviceCode(),
                s.getSerial(), s.getIp(), s.getPort(), s.getFirmware(), lUserID);
        submitStatus(s, StandardEventType.DEVICE_ONLINE);
        return true;
    }

    private String sdkLogDir() {
        File dir = new File(cfg().getSdkLogDir()).getAbsoluteFile();
        if (!dir.isDirectory() && !dir.mkdirs()) {
            log.warn("[ISUP] SDK 日志目录创建失败：{}", dir);
        }
        return dir.getAbsolutePath();
    }

    private Pointer keep(Structure arg) {
        nativeArgs.add(arg);
        return arg.getPointer();
    }

    private void onSessionKey(Pointer pOutBuffer, int dwOutLen) {
        HCISUPCMS.NET_EHOME_DEV_REG_INFO_V12 reg = HikStructure.copyFrom(new HCISUPCMS.NET_EHOME_DEV_REG_INFO_V12(), pOutBuffer, dwOutLen);
        HCISUPCMS.NET_EHOME_DEV_SESSIONKEY key = new HCISUPCMS.NET_EHOME_DEV_SESSIONKEY();
        System.arraycopy(reg.struRegInfo.byDeviceID, 0, key.sDeviceID, 0, Math.min(key.sDeviceID.length, reg.struRegInfo.byDeviceID.length));
        System.arraycopy(reg.struRegInfo.bySessionKey, 0, key.sSessionKey, 0, Math.min(key.sSessionKey.length, reg.struRegInfo.bySessionKey.length));
        key.write();
        sdk.getCms().NET_ECMS_SetDeviceSessionKey(key.getPointer());
        sdk.getAlarm().NET_EALARM_SetDeviceSessionKey(key.getPointer());
    }

    private void onDeviceOffline(int lUserID) {
        registry.offlineByLogin(lUserID).ifPresentOrElse(s -> {
            log.info("[ISUP] 设备离线 deviceId={} lUserID={}", s.getDeviceId(), lUserID);
            submitStatus(s, StandardEventType.DEVICE_OFFLINE);
        }, () -> log.info("[ISUP] 设备离线 lUserID={}（未登记会话）", lUserID));
    }

    private void submitStatus(DeviceSession s, String type) {
        AiEvent e = new AiEvent();
        e.setVendor(HikAlarmConverter.VENDOR);
        e.setAccessProtocol(HikAlarmConverter.PROTOCOL);
        e.setDeviceCode(s.getDeviceCode());
        e.setDeviceSerial(s.getSerial());
        e.setChannel(1);
        e.setEventType(type);
        e.setVendorEventType(type);
        e.setSourceType("DEVICE_STATUS");
        String now = OffsetDateTime.now(ZoneOffset.ofHours(8)).toString();
        e.setEventTime(now);
        e.setCreateTime(now);
        e.getAttributes().put("ip", s.getIp());
        e.getAttributes().put("firmware", s.getFirmware());
        e.setEventId("HIK-" + type + "-" + s.getDeviceId() + "-" + System.currentTimeMillis());
        AiEventDispatcher d = dispatcher;
        if (d != null) {
            d.submit(e);
        }
    }

    // ======================== AMS 报警回调 ========================

    class AlarmCallback implements HCISUPAlarm.EHomeMsgCallBack {
        @Override
        public boolean invoke(int iHandle, HCISUPAlarm.NET_EHOME_ALARM_MSG pAlarmMsg, Pointer pUser) {
            try {
                if (pAlarmMsg == null) {
                    return true;
                }
                // 回调线程只拷贝内存，耗时处理交给后台线程
                HikRawAlarm raw = HikRawAlarm.copy(pAlarmMsg, cfg().getPictureMaxBytes());
                ThreadPoolExecutor w = worker;
                if (w != null) {
                    w.execute(() -> handleAlarm(raw));
                }
            } catch (Throwable e) {
                log.error("[ISUP] 报警回调异常", e);
            }
            return true;
        }
    }

    void handleAlarm(HikRawAlarm raw) {
        try {
            HikAlarmConverter.Draft draft = HikAlarmConverter.convert(raw, lower(cfg().getIgnoreVendorEventTypes()));
            if (draft == null) {
                log.debug("[ISUP] 忽略报警 alarmType={} serial={}", raw.alarmType, raw.serial);
                return;
            }
            AiEvent e = draft.event;
            // 设备：报文设备ID → 序列号 → IP
            Optional<DeviceSession> session = registry.byDeviceId(draft.payloadDeviceId);
            if (session.isEmpty()) {
                session = registry.bySerial(raw.serial);
            }
            if (session.isEmpty()) {
                session = registry.byIp(draft.payloadIp);
            }
            String deviceId = session.map(DeviceSession::getDeviceId)
                    .orElse(!isBlank(draft.payloadDeviceId) ? draft.payloadDeviceId : raw.serial);
            e.setDeviceCode(cfg().getDeviceCodeMapping().getOrDefault(deviceId, deviceId));
            e.setDeviceSerial(session.map(DeviceSession::getSerial).orElse(raw.serial));
            draft.applyTrafficRules(cfg().getTrafficEventDevices());
            session.ifPresent(s -> s.setLastEventTime(OffsetDateTime.now(ZoneOffset.ofHours(8))));
            e.setEventId(HikAlarmConverter.eventId(e));

            attachPicture(draft, raw, session.map(DeviceSession::getDeviceId).orElse(null));
            log.info("[ISUP] 报警 alarmType={} → {}", raw.alarmType, e.brief());
            dispatcher.submit(e);
        } catch (Throwable ex) {
            log.error("[ISUP] 报警处理异常 alarmType={}", raw.alarmType, ex);
        }
    }

    /**
     * 抓拍图：优先使用报警内携带的图片数据；否则按 URL 回本机 SS 下载（图片可能晚于报警到达，带重试）
     */
    void attachPicture(HikAlarmConverter.Draft draft, HikRawAlarm raw, String deviceId) {
        AiEvent e = draft.event;
        List<String> urls = draft.pictureUrls;
        if (!raw.pictures.isEmpty()) {
            HikRawAlarm.Picture p = raw.pictures.get(0);
            e.setImageBase64(Base64.getEncoder().encodeToString(p.data));
            e.setImageFileName(fileName(p.fileName, e));
            e.getAttributes().put("imageSource", "ALARM_ATTACHMENT");
            return;
        }
        for (String url : urls) {
            byte[] data = fetch(url);
            if (data != null) {
                e.setImageBase64(Base64.getEncoder().encodeToString(data));
                e.setImageFileName(fileName(null, e));
                e.getAttributes().put("imageSource", "ALARM_URL");
                return;
            }
        }
        if (deviceId != null && cfg().isSnapshotOnNoPicture() && e.getEventType() != null && !e.getEventType().startsWith("DEVICE_")) {
            boolean parking = StandardEventType.ILLEGAL_PARKING.equals(e.getEventType())
                    && (cfg().getTrafficEventDevices().contains(deviceId)
                    || (e.getDeviceSerial() != null && cfg().getTrafficEventDevices().contains(e.getDeviceSerial()))
                    || (e.getDeviceCode() != null && cfg().getTrafficEventDevices().contains(e.getDeviceCode())));
            byte[] snap = null;
            boolean liveTried = false;
            if (parking) {
                snap = captureParkingFrame(deviceId, draft);
            } else if (StandardEventType.PERSON_DETECT.equals(e.getEventType())
                    || StandardEventType.VEHICLE_DETECT.equals(e.getEventType())) {
                liveTried = true;
                snap = captureLiveFrame(deviceId, e);
                if (snap != null) {
                    e.getAttributes().put("imageSource", "LIVE_STREAM");
                    e.getAttributes().put("imageCaptureTime", OffsetDateTime.now().toString());
                }
            }
            if (!parking && snap == null) {
                snap = captureSnapshot(deviceId);
                if (snap != null) {
                    e.getAttributes().put("imageSource", "DEVICE_SNAPSHOT");
                    e.getAttributes().put("imageCaptureTime", OffsetDateTime.now().toString());
                }
            }
            if (!parking && !liveTried && snap == null && draft.hasCaptureContext) {
                snap = captureLiveFrame(deviceId, e);
                if (snap != null) {
                    e.getAttributes().put("imageSource", "LIVE_STREAM");
                    e.getAttributes().put("imageCaptureTime", OffsetDateTime.now().toString());
                }
            }
            if (snap != null) {
                e.setImageBase64(Base64.getEncoder().encodeToString(snap));
                e.setImageFileName(fileName(null, e));
                return;
            }
        }
        if (!urls.isEmpty()) {
            // 取不到图时保留原始 URL 供追溯
            e.setImageUrl(urls.get(0));
            log.warn("[ISUP] 抓拍图下载失败，保留原始地址 {}", urls.get(0));
        }
    }

    byte[] captureSnapshot(String deviceId) {
        try {
            byte[] data = isapi(deviceId, "GET", "/ISAPI/Streaming/channels/101/picture", null, 5000);
            if (isJpeg(data)) {
                return data;
            }
            byte[] resp = isapi(deviceId, "GET", "/ISAPI/Streaming/channels/101/picture/async?format=json&imageType=JPEG&URLType=cloudURL", null, 8000);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("https?://[^\"\\s<]+").matcher(new String(resp, StandardCharsets.UTF_8));
            if (m.find()) {
                byte[] pic = fetch(m.group());
                if (isJpeg(pic)) {
                    return pic;
                }
            }
            String text = new String(resp, StandardCharsets.UTF_8).replaceAll("\\s+", " ");
            log.warn("[ISUP] 透传抓图无图片 device={} resp={}", deviceId, text.substring(0, Math.min(200, text.length())));
        } catch (Exception ex) {
            log.warn("[ISUP] 透传抓图失败 device={}: {}", deviceId, ex.getMessage());
        }
        return null;
    }

    // Live video is channel 1. Keep evidence from different patrol positions or delayed alarms out of the order.
    private byte[] captureParkingFrame(String deviceId, HikAlarmConverter.Draft draft) {
        AiEvent event = draft.event;
        if (!draft.hasCaptureContext || !isFresh(event)) return null;
        try {
            var before = readPtzPosition(deviceId);
            if (before == null) return null;
            byte[] picture = captureLiveFrame(deviceId, event);
            String source = "LIVE_STREAM";
            if (picture == null && isFresh(event)) {
                picture = captureSnapshot(deviceId);
                source = "DEVICE_SNAPSHOT";
            }
            if (picture != null && before.equals(readPtzPosition(deviceId)) && isFresh(event)) {
                event.getAttributes().put("imageSource", source);
                event.getAttributes().put("imageCaptureTime", OffsetDateTime.now().toString());
                return picture;
            }
        } catch (Exception ex) {
            log.warn("[ISUP] 违停现场补图失败 device={}: {}", deviceId, ex.getMessage());
        }
        return null;
    }

    HikIsapiPayloadParser.PtzPosition readPtzPosition(String deviceId) throws Exception {
        byte[] status = isapi(deviceId, "GET", "/ISAPI/PTZCtrl/channels/1/status", null, 2500);
        return HikIsapiPayloadParser.ptzPosition(new String(status, StandardCharsets.UTF_8));
    }

    private static boolean isFresh(AiEvent event) {
        Duration age = Duration.between(OffsetDateTime.parse(event.getEventTime()), OffsetDateTime.now());
        return age.abs().compareTo(Duration.ofSeconds(20)) <= 0;
    }

    byte[] captureLiveFrame(String deviceId, AiEvent event) {
        if (isBlank(cfg().getSnapshotFfmpeg()) || isBlank(cfg().getZlmHttpBase()) || live == null
                || !Integer.valueOf(1).equals(event.getChannel())) {
            return null;
        }
        Path temp = null;
        Process process = null;
        try {
            if (!isFresh(event)) return null;
            String stream = (String) openLive(deviceId).get("stream");
            String url = URI.create(cfg().getZlmHttpBase()).resolve("/rtp/" + stream + ".live.ts").toString();
            temp = Files.createTempFile("isup-motion-", ".jpg");
            process = new ProcessBuilder(cfg().getSnapshotFfmpeg(), "-nostdin", "-loglevel", "error",
                    "-y", "-threads", "1", "-i", url, "-an", "-frames:v", "1", "-threads", "1",
                    "-fs", String.valueOf(cfg().getPictureMaxBytes()), temp.toString())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (!process.waitFor(12, TimeUnit.SECONDS) || process.exitValue() != 0
                    || Files.size(temp) > cfg().getPictureMaxBytes()) {
                log.warn("[ISUP] 实时流补图未成功 device={}", deviceId);
                return null;
            }
            byte[] data = Files.readAllBytes(temp);
            if (!isJpeg(data) || data[data.length - 2] != (byte) 0xff || data[data.length - 1] != (byte) 0xd9) {
                return null;
            }
            return data;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (Exception ex) {
            log.warn("[ISUP] 实时流补图失败 device={}: {}", deviceId, ex.getMessage());
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (java.io.IOException ex) {
                    log.warn("[ISUP] 无法清理临时图片 {}", temp);
                }
            }
        }
        return null;
    }

    public static boolean isJpeg(byte[] data) {
        return data != null && data.length > 3 && (data[0] & 0xff) == 0xFF && (data[1] & 0xff) == 0xD8;
    }

    public static String requestLine(String method, String path) {
        String m = method == null ? "GET" : method.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("GET", "PUT", "POST", "DELETE").contains(m)) {
            throw new IllegalArgumentException("不支持的方法：" + method);
        }
        if (path == null || !path.startsWith("/ISAPI/")) {
            throw new IllegalArgumentException("路径必须以 /ISAPI/ 开头");
        }
        return m + " " + path;
    }

    public byte[] isapi(String deviceId, String method, String path, byte[] body, int timeoutMs) {
        DeviceSession s = resolveSession(deviceId).orElseThrow(() -> new IllegalArgumentException("设备不在线：" + deviceId));
        if (s.getLoginId() == null) {
            throw new IllegalStateException("设备无登录句柄：" + deviceId);
        }
        byte[] line = requestLine(method, path).getBytes(StandardCharsets.UTF_8);
        com.sun.jna.Memory url = new com.sun.jna.Memory(line.length + 1);
        url.clear();
        url.write(0, line, 0, line.length);
        com.sun.jna.Memory out = new com.sun.jna.Memory(Math.max(2 << 20, cfg().getPictureMaxBytes()));
        out.clear();
        com.sun.jna.Memory in = null;
        HCISUPCMS.NET_EHOME_PTXML_PARAM p = new HCISUPCMS.NET_EHOME_PTXML_PARAM();
        p.pRequestUrl = url;
        p.dwRequestUrlLen = line.length;
        if (body != null && body.length > 0) {
            in = new com.sun.jna.Memory(body.length);
            in.write(0, body, 0, body.length);
            p.pInBuffer = in;
            p.dwInSize = body.length;
        }
        p.pOutBuffer = out;
        p.dwOutSize = (int) out.size();
        p.dwRecvTimeOut = timeoutMs <= 0 ? 5000 : timeoutMs;
        p.write();
        if (!sdk.getCms().NET_ECMS_ISAPIPassThrough(s.getLoginId(), p)) {
            throw new IllegalStateException("ISAPI 透传失败，错误码 " + sdk.getCms().NET_ECMS_GetLastError());
        }
        p.read();
        int len = Math.max(0, Math.min(p.dwReturnedXMLLen, (int) out.size()));
        if (len == 0) {
            int limit = (int) out.size();
            while (len < limit && out.getByte(len) != 0) {
                len++;
            }
        }
        log.info("[ISUP] ISAPI 透传 {} {} → {} 字节（返回长度 {}）", deviceId, path, len, p.dwReturnedXMLLen);
        byte[] result = out.getByteArray(0, len);
        if (in != null) {
            in.clear();
        }
        return result;
    }

    private byte[] fetch(String url) {
        String local = toLocalUrl(url);
        if (local == null) {
            return null;
        }
        int retries = Math.max(1, cfg().getPictureFetchRetries());
        for (int i = 0; i < retries; i++) {
            try {
                HttpResponse<byte[]> resp = http.send(HttpRequest.newBuilder(URI.create(local)).timeout(Duration.ofSeconds(5)).GET().build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                if (resp.statusCode() == 200 && resp.body() != null && resp.body().length > 0 && resp.body().length <= cfg().getPictureMaxBytes()) {
                    return resp.body();
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return null;
            } catch (Exception ex) {
                log.debug("[ISUP] 取图失败({}/{}) {}: {}", i + 1, retries, local, ex.getMessage());
            }
            try {
                Thread.sleep(cfg().getPictureFetchIntervalMs());
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    /**
     * 报警里的图片 URL 指向穿透地址 / 相对路径，网关与 SS 同进程同机，改为本机地址下载
     */
    String toLocalUrl(String url) {
        if (isBlank(url)) {
            return null;
        }
        String u = url.trim();
        String localBase = "http://127.0.0.1:" + cfg().getPicPort();
        if (u.startsWith("/")) {
            return localBase + u;
        }
        try {
            URI uri = URI.create(u);
            if (uri.getScheme() == null || !uri.getScheme().startsWith("http")) {
                return null;
            }
            String host = uri.getHost();
            int port = uri.getPort();
            boolean isSs = (host != null && host.equalsIgnoreCase(cfg().getPublicHost()) && (port == cfg().getPublicPicPort() || port == -1))
                    || port == cfg().getPicPort() || port == cfg().getPublicPicPort();
            if (isSs) {
                String pathQuery = uri.getRawPath() + (uri.getRawQuery() != null ? "?" + uri.getRawQuery() : "");
                return localBase + pathQuery;
            }
            return u;
        } catch (Exception ex) {
            return null;
        }
    }

    // ======================== SS 回调 ========================

    class StorageCallback implements HCISUPSS.EHomeSSStorageCallBack {
        @Override
        public boolean invoke(int iHandle, String pFileName, Pointer pFileBuf, int dwFileLen, Pointer pFilePath, Pointer pUser) {
            try {
                Path dir = new File(cfg().getPicDir()).getAbsoluteFile().toPath().resolve(LocalDate.now().toString());
                Files.createDirectories(dir);
                String safe = (pFileName == null ? "pic_" + System.nanoTime() + ".jpg" : pFileName).replaceAll("[\\\\/:*?\"<>|\\s]", "_");
                if (safe.length() > 100) {
                    safe = safe.substring(safe.length() - 100);
                }
                Path file = dir.resolve(safe);
                if (pFileBuf != null && dwFileLen > 0) {
                    Files.write(file, pFileBuf.getByteArray(0, dwFileLen));
                }
                byte[] path = file.toString().getBytes(StandardCharsets.UTF_8);
                pFilePath.write(0, path, 0, path.length);
                pFilePath.setByte(path.length, (byte) 0);
            } catch (Throwable e) {
                log.error("[ISUP] SS 存储回调异常 {}", pFileName, e);
            }
            return true;
        }
    }

    static class SsMsgCallback implements HCISUPSS.EHomeSSMsgCallBack {
        @Override
        public boolean invoke(int iHandle, int enumType, Pointer pOutBuffer, int dwOutLen, Pointer pInBuffer, int dwInLen, Pointer pUser) {
            return true;
        }
    }

    // ======================== util ========================

    private static void writeString(Pointer target, String value, int maxLen) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        int len = maxLen > 0 ? Math.min(bytes.length, maxLen - 1) : bytes.length;
        target.write(0, bytes, 0, len);
        target.setByte(len, (byte) 0);
    }

    private static String fileName(String original, AiEvent e) {
        if (!isBlank(original)) {
            String n = new File(original).getName();
            if (!n.isBlank()) {
                return n;
            }
        }
        return e.getDeviceCode() + "_" + e.getEventType() + "_" + System.currentTimeMillis() + ".jpg";
    }

    private static Set<String> lower(Set<String> set) {
        Set<String> r = new HashSet<>();
        if (set != null) {
            set.forEach(s -> r.add(s.trim().toLowerCase(Locale.ROOT)));
        }
        return r;
    }

    private static void mkdirs(String dir) {
        try {
            Files.createDirectories(new File(dir).getAbsoluteFile().toPath());
        } catch (Exception e) {
            log.warn("[ISUP] 创建目录失败 {}：{}", dir, e.getMessage());
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
