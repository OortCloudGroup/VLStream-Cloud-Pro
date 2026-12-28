package com.oortcloud.vlstream.gateway.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Data
@ConfigurationProperties(prefix = "ai-camera")
public class CameraGatewayProperties {

    private Sink sink = new Sink();
    private Isup isup = new Isup();
    private Dahua dahua = new Dahua();

    @Data
    public static class Sink {
        private String url;
        private String token;
        /**
         * 可选：推送时携带的 tenant-id 请求头。person-server 已把 /ai-event/receive 配为忽略租户 URL，
         * 若测试环境外部配置覆盖了 ignore-urls，可配置此项（如 212）作为兜底
         */
        private String tenantId;
        private int timeoutMs = 8000;
        private int queueCapacity = 2000;
        private int maxRetries = 3;
        private int circuitFailureThreshold = 5;
        private int circuitOpenSeconds = 60;
        private String spoolDir = "./data/spool";
    }

    @Data
    public static class Isup {
        private boolean enabled = true;
        private String libDir = "./lib";
        private String listenIp = "0.0.0.0";
        private int cmsPort = 7660;
        private int alarmPort = 7663;
        private int alarmUdpPort = 7662;
        private int alarmServerType = 2;
        private boolean alarmUseCmsPort = false;
        private int picPort = 6011;
        private int picServerType = 2;
        private String publicHost;
        private int publicCmsPort = 7660;
        private int publicAlarmPort = 7663;
        private int publicAlarmUdpPort = 7662;
        private int publicPicPort = 6011;
        private String isupKey;
        private String cloudAk = "test";
        private String cloudSk = "12345";
        private String picDir = "./data/isup-pic";
        private String sdkLogDir = "./data/sdklog";
        private String ssDataDir = "./data/ss";
        private boolean snapshotOnNoPicture = true;
        private String snapshotFfmpeg;
        private String zlmHttpBase;
        private boolean liveEnabled = true;
        private int smsPort = 7665;
        private int publicSmsPort = 0;
        private int liveStreamType = 1;
        private String zlmRtpHost = "127.0.0.1";
        private int zlmRtpPort = 10000;
        private String zlmSecret = "";
        private int liveIdleSeconds = 300;
        private int sdkLogLevel = 3;
        private int pictureFetchRetries = 4;
        private int pictureFetchIntervalMs = 800;
        private int pictureMaxBytes = 5 * 1024 * 1024;
        private Set<String> ignoreVendorEventTypes = Set.of("vmd", "motiondetection", "heartbeat", "videomotion", "gisinfo");
        private Map<String, String> deviceCodeMapping = new HashMap<>();
        private Set<String> trafficEventDevices = Set.of();

        /**
         * Linux / Windows 动态库文件名（可覆盖）
         */
        private String cmsLib;
        private String alarmLib;
        private String ssLib;
        private String cryptoLib;
        private String sslLib;
        private String sqliteLib;
    }

    /**
     * 大华接入（二期 S07 + Phase B）：mode = off / real
     */
    @Data
    public static class Dahua {
        private String mode = "off";
        /** 大华事件编码 → 标准事件类型（优先于内置映射表） */
        private Map<String, String> eventMapping = new HashMap<>();

        /** Linux64 NetSDK 动态库目录（包含 libdhnetsdk.so 等 7 个 .so，路径不要带中文） */
        private String libDir = "/opt/dahua-lib";
        /** NetSDK 主动注册监听 IP 与端口 */
        private String listenIp = "0.0.0.0";
        private int registerPort = 9500;
        /** 主动注册登录默认用户名/密码，及按设备 ID 覆盖的凭据 */
        private String defaultUsername = "admin";
        private String defaultPassword = "";
        private Map<String, Credential> deviceCredentials = new HashMap<>();

        /** HTTP 主动上传事件接收开关与鉴权令牌（留空则回退 ai-camera.sink.token） */
        private boolean httpPushEnabled = true;
        private String httpPushToken = "";

        /** NetSDK 无界面实时取流（GBPS -> RTP/TCP -> ZLMediaKit） */
        private boolean liveEnabled = true;
        /** 0=主码流(NET_RType_Realplay_0), 1=辅码流1(NET_RType_Realplay_1) */
        private int liveStreamType = 1;
        private String zlmRtpHost = "127.0.0.1";
        private int zlmRtpPort = 10000;
        private String zlmHttpBase = "";
        private String zlmSecret = "";
        private int liveIdleSeconds = 300;
        private int pictureMaxBytes = 5 * 1024 * 1024;
        /** 忽略的厂商事件类型（小写；保留 smartmotionhuman / smartmotionvehicle） */
        private Set<String> ignoreVendorEventTypes = Set.of("videomotion", "motiondetection", "vmd", "heartbeat");
        /** 大华设备注册 ID / 序列号 → 业务设备编码映射 */
        private Map<String, String> deviceCodeMapping = new HashMap<>();

        @Data
        public static class Credential {
            private String username;
            private String password;
        }
    }
}
