package com.oortcloud.vlstream.gateway.vendor.dahua;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.core.media.PsRtpPusher;
import com.sun.jna.Pointer;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 大华 NetSDK 无界面实时取流：CLIENT_RealPlayByDataType(GBPS, rType=2/3) → 共享 PsRtpPusher → ZLMediaKit；空闲超时自动停流
 */
@Slf4j
public class DahuaNetSdkLive {

    /** 承载 DahuaNetSdkLive 内部子结构 LoginHandleResolver 的数据或回调契约（接口）。 */
    @FunctionalInterface
    public interface LoginHandleResolver {
        /**
         * 查找或推导目标对象（resolveLoginHandle）。
         * @param deviceId 参数（String）
         * @return 处理结果（Long）
         */
        Long resolveLoginHandle(String deviceId);
    }

    /** 字段 sdk（类型：DahuaNetSdkLib） */
    private final DahuaNetSdkLib sdk;
    /** 字段 cfg（类型：CameraGatewayProperties.Dahua） */
    private final CameraGatewayProperties.Dahua cfg;
    /** 底层 SDK 原生句柄（64 位 long）（字段：loginHandleResolver，类型：LoginHandleResolver） */
    private final LoginHandleResolver loginHandleResolver;
    private final Map<String, LiveSession> byDevice = new ConcurrentHashMap<>();
    private final Map<Long, LiveSession> byRealHandle = new ConcurrentHashMap<>();
    /** 保持 JNA 回调强引用，防止被 GC 回收导致 native 回调崩溃 */
    private final DahuaNetSdkLib.fRealDataCallBackEx2 dataCallback = this::onRealData;
    private final ScheduledExecutorService reaper = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "dahua-live-reaper");
        t.setDaemon(true);
        return t;
    });
    /** 字段 closed（类型：boolean） */
    private volatile boolean closed;

    /** 承载 DahuaNetSdkLive 内部子结构 LiveSession 的数据或回调契约（类）。 */
    static class LiveSession {
        /** 设备编码、描述符或句柄信息（字段：deviceId，类型：String） */
        final String deviceId;
        /** 底层 SDK 原生句柄（64 位 long）（字段：loginHandle，类型：long） */
        final long loginHandle;
        /** 字段 ssrc（类型：int） */
        final int ssrc;
        /** 字段 pusher（类型：PsRtpPusher） */
        final PsRtpPusher pusher;
        /** 底层 SDK 原生句柄（64 位 long）（字段：realHandle，类型：long） */
        volatile long realHandle;
        volatile long lastAccess = System.currentTimeMillis();
        /** 原始二进制字节缓冲（字段：bytes，类型：long） */
        volatile long bytes;

        LiveSession(String deviceId, long loginHandle, int ssrc, PsRtpPusher pusher) {
            this.deviceId = deviceId;
            this.loginHandle = loginHandle;
            this.ssrc = ssrc;
            this.pusher = pusher;
        }
    }

    /**
     * 构造 DahuaNetSdkLive 实例并注入依赖或初始化状态。
     * @param sdk 参数（DahuaNetSdkLib）
     * @param cfg 参数（CameraGatewayProperties.Dahua）
     * @param loginHandleResolver 参数（LoginHandleResolver）
     */
    public DahuaNetSdkLive(DahuaNetSdkLib sdk, CameraGatewayProperties.Dahua cfg, LoginHandleResolver loginHandleResolver) {
        this.sdk = sdk;
        this.cfg = cfg;
        this.loginHandleResolver = loginHandleResolver;
    }

    /**
     * 启动组件或建立底层连接与后台调度任务。
     */
    public void start() {
        reaper.scheduleWithFixedDelay(this::reapIdle, 30, 30, TimeUnit.SECONDS);
    }

    /**
     * 打开实时流拉流代理或会话并返回可访问流地址。
     * @param deviceId 参数（String）
     * @return 处理结果（synchronized Map<String, Object>）
     */
    public synchronized Map<String, Object> open(String deviceId) {
        // 条件分支判断：满足 closed 时执行对应业务处理
        if (closed) {
            // 校验未通过或运行条件不满足时抛出 IllegalStateException 快速失败
            throw new IllegalStateException("大华实时流已关闭");
        }
        LiveSession s = byDevice.get(deviceId);
        // 空值/缺失保护校验：当 s == null 时提前返回或走兜底分支
        if (s == null) {
            Long loginHandle = loginHandleResolver.resolveLoginHandle(deviceId);
            // 空值/缺失保护校验：当 loginHandle == null || loginHandle == 0L 时提前返回或走兜底分支
            if (loginHandle == null || loginHandle == 0L) {
                // 校验未通过或运行条件不满足时抛出 IllegalArgumentException 快速失败
                throw new IllegalArgumentException("大华设备不在线或未通过 NetSDK 注册：" + deviceId);
            }
            int ssrc = (deviceId.hashCode() & 0x7fffffff) | 0x20000000;
            PsRtpPusher pusher = new PsRtpPusher(cfg.getZlmRtpHost(), cfg.getZlmRtpPort(), ssrc);
            DahuaNetSdkLib.NET_IN_REALPLAY_BY_DATA_TYPE in = new DahuaNetSdkLib.NET_IN_REALPLAY_BY_DATA_TYPE();
            in.nChannelID = 0;
            in.hWnd = null;
            // 2=主码流(NET_RType_Realplay_0), 3=辅码流1(NET_RType_Realplay_1)；绝不使用 1(Multiplay)
            in.rType = cfg.getLiveStreamType() == 0
                    ? DahuaNetSdkLib.NET_RType_Realplay_0
                    : DahuaNetSdkLib.NET_RType_Realplay_1;
            in.emDataType = DahuaNetSdkLib.EM_REAL_DATA_TYPE_GBPS;
            in.cbRealDataEx = dataCallback;
            in.write();
            DahuaNetSdkLib.NET_OUT_REALPLAY_BY_DATA_TYPE out = new DahuaNetSdkLib.NET_OUT_REALPLAY_BY_DATA_TYPE();
            out.write();

            DahuaNetSdkLib.LLong realHandle = sdk.CLIENT_RealPlayByDataType(
                    new DahuaNetSdkLib.LLong(loginHandle), in, out, 3000);
            // 空值/缺失保护校验：当 realHandle == null || realHandle.longValue() == ... 时提前返回或走兜底分支
            if (realHandle == null || realHandle.longValue() == 0L) {
                pusher.close();
                // 校验未通过或运行条件不满足时抛出 IllegalStateException 快速失败
                throw new IllegalStateException("CLIENT_RealPlayByDataType 失败，错误码 " + sdk.CLIENT_GetLastError());
            }
            s = new LiveSession(deviceId, loginHandle, ssrc, pusher);
            s.realHandle = realHandle.longValue();
            byDevice.put(deviceId, s);
            byRealHandle.put(s.realHandle, s);
            // 记录关键生命周期或业务流转审计日志
            log.info("[大华取流] 开始 GBPS 预览 device={} rType={} realHandle={} stream={}",
                    deviceId, in.rType, s.realHandle, PsRtpPusher.streamId(ssrc));
        }
        s.lastAccess = System.currentTimeMillis();
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("deviceId", deviceId);
        resp.put("stream", PsRtpPusher.streamId(s.ssrc));
        resp.put("app", "rtp");
        resp.put("sessionId", s.realHandle);
        resp.put("receivedBytes", s.bytes);
        return com.oortcloud.vlstream.gateway.core.media.ZlmMediaHelper.enrichPlayUrls(resp, cfg.getZlmHttpBase(), cfg.getZlmRtpHost());
    }

    void onRealData(DahuaNetSdkLib.LLong lRealHandle, int dwDataType, Pointer pBuffer, int dwBufSize,
                    DahuaNetSdkLib.LLong param, Pointer dwUser) {
        // 仅推送 EM_REAL_DATA_TYPE_GBPS (dwDataType == 1001)，忽略 dwDataType == 0 等私有流
        if (lRealHandle == null || dwDataType != DahuaNetSdkLib.GBPS_CALLBACK_DATA_TYPE
                || pBuffer == null || dwBufSize <= 0) {
            return;
        }
        LiveSession s = byRealHandle.get(lRealHandle.longValue());
        // 空值/缺失保护校验：当 s == null 时提前返回或走兜底分支
        if (s == null) {
            return;
        }
        byte[] data = pBuffer.getByteArray(0, dwBufSize);
        s.bytes += data.length;
        s.pusher.send(data);
    }

    void reapIdle() {
        long idleMs = cfg.getLiveIdleSeconds() * 1000L;
        long now = System.currentTimeMillis();
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (LiveSession s : byDevice.values().toArray(new LiveSession[0])) {
            // 条件分支判断：满足 now - s.lastAccess > idleMs 时执行对应业务处理
            if (now - s.lastAccess > idleMs) {
                // 加锁保护共享状态、句柄或缓存一致性，防范多线程并发竞态
                synchronized (this) {
                    // 条件分支判断：满足 byDevice.get(s.deviceId) == s && System.currentT... 时执行对应业务处理
                    if (byDevice.get(s.deviceId) == s && System.currentTimeMillis() - s.lastAccess > idleMs) {
                        // 记录关键生命周期或业务流转审计日志
                        log.info("[大华取流] 空闲停流 device={}", s.deviceId);
                        stop(s);
                    }
                }
            }
        }
    }

    /**
     * 停止并清理指定设备的全部活动视频会话。
     * @param deviceId 参数（String）
     * @return 处理结果（synchronized void）
     */
    public synchronized void stopDevice(String deviceId) {
        LiveSession s = byDevice.get(deviceId);
        // 条件分支判断：满足 s != null 时执行对应业务处理
        if (s != null) {
            stop(s);
        }
    }

    /**
     * 停止组件运行，释放网络句柄、取消定时任务并清理缓存。
     * @param s 参数（LiveSession）
     */
    private void stop(LiveSession s) {
        try {
            // 条件分支判断：满足 s.realHandle != 0L 时执行对应业务处理
            if (s.realHandle != 0L) {
                sdk.CLIENT_StopRealPlayEx(new DahuaNetSdkLib.LLong(s.realHandle));
            }
        // 捕获 Throwable 异常并执行容错降级、状态回退或日志记录，避免中断主调度链路
        } catch (Throwable ex) {
            // 记录告警日志，提示限流、降级、重试或非法请求事件
            log.warn("[大华取流] 停流异常 device={}: {}", s.deviceId, ex.getMessage());
        }
        s.pusher.close();
        byDevice.remove(s.deviceId, s);
        byRealHandle.remove(s.realHandle);
    }

    /**
     * 关闭调度线程池并释放后台线程资源。
     * @return 处理结果（synchronized void）
     */
    public synchronized void shutdown() {
        closed = true;
        reaper.shutdownNow();
        // 遍历集合/数组条目执行批量解析、转换、过滤或状态同步
        for (LiveSession s : byDevice.values().toArray(new LiveSession[0])) {
            stop(s);
        }
    }

    int activeSessionCount() {
        return byDevice.size();
    }

    DahuaNetSdkLib.fRealDataCallBackEx2 getDataCallback() {
        return dataCallback;
    }
}
