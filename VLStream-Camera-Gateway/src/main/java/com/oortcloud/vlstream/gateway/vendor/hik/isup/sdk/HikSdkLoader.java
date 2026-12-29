package com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.nio.charset.StandardCharsets;

/**
 * 按操作系统加载 HCISUP 动态库（Windows .dll / Linux .so）
 *
 * Linux 运行时需同时把 lib-dir 与 lib-dir/HCAapSDKCom 加入 LD_LIBRARY_PATH（Deployment 已配置）。
 */
@Slf4j
@Getter
public class HikSdkLoader {

    private final CameraGatewayProperties.Isup cfg;
    private final File libDir;
    private final boolean windows;

    private HCISUPCMS cms;
    private HCISUPAlarm alarm;
    private HCISUPSS ss;
    private HCISUPStream stream;

    public HikSdkLoader(CameraGatewayProperties.Isup cfg) {
        this.cfg = cfg;
        this.libDir = new File(cfg.getLibDir()).getAbsoluteFile();
        this.windows = Platform.isWindows();
    }

    public void load() {
        if (!libDir.isDirectory()) {
            throw new IllegalStateException("ISUP SDK 目录不存在：" + libDir + "（请放入海康 HCISUP SDK " + (windows ? "Win64 dll" : "Linux64 so") + "）");
        }
        if (libDir.getAbsolutePath().chars().anyMatch(c -> c > 127)) {
            throw new IllegalStateException("ISUP SDK 路径不能包含中文：" + libDir);
        }
        // 依赖库（hpr、HCNetUtils 等）从同目录解析
        String jnaPath = libDir.getAbsolutePath() + File.pathSeparator + comDir().getAbsolutePath();
        String old = System.getProperty("jna.library.path");
        System.setProperty("jna.library.path", old == null || old.isBlank() ? jnaPath : jnaPath + File.pathSeparator + old);

        cms = Native.load(require(nameOr(cfg.getCmsLib(), windows ? "HCISUPCMS.dll" : "libHCISUPCMS.so")).getAbsolutePath(), HCISUPCMS.class);
        alarm = Native.load(require(nameOr(cfg.getAlarmLib(), windows ? "HCISUPAlarm.dll" : "libHCISUPAlarm.so")).getAbsolutePath(), HCISUPAlarm.class);
        ss = Native.load(require(nameOr(cfg.getSsLib(), windows ? "HCISUPSS.dll" : "libHCISUPSS.so")).getAbsolutePath(), HCISUPSS.class);
        stream = Native.load(require(windows ? "HCISUPStream.dll" : "libHCISUPStream.so").getAbsolutePath(), HCISUPStream.class);
        log.info("[ISUP] SDK 加载完成 dir={} os={}", libDir, windows ? "windows" : "linux");
    }

    public String cryptoPath() {
        return existingOrDefault(nameOr(cfg.getCryptoLib(), windows ? "libeay32.dll" : "libcrypto.so"));
    }

    public HCISUPStream getStream() {
        return stream;
    }

    public String sslPath() {
        return existingOrDefault(nameOr(cfg.getSslLib(), windows ? "ssleay32.dll" : "libssl.so"));
    }

    public String sqlitePath() {
        return existingOrDefault(nameOr(cfg.getSqliteLib(), windows ? "sqlite3.dll" : "libsqlite3.so"));
    }

    public File comDir() {
        return new File(libDir, "HCAapSDKCom");
    }

    public String comPath() {
        String p = comDir().getAbsolutePath();
        return windows ? p : p + "/";
    }

    /**
     * 以 \0 结尾的路径参数（SDK 只支持绝对路径）
     */
    public static HCISUPCMS.BYTE_ARRAY pathArg(String path) {
        byte[] bytes = path.getBytes(StandardCharsets.UTF_8);
        HCISUPCMS.BYTE_ARRAY arr = new HCISUPCMS.BYTE_ARRAY(Math.max(256, bytes.length + 1));
        System.arraycopy(bytes, 0, arr.byValue, 0, bytes.length);
        arr.write();
        return arr;
    }

    private File require(String name) {
        File f = new File(libDir, name);
        if (!f.isFile()) {
            throw new IllegalStateException("缺少 ISUP SDK 库文件：" + f);
        }
        return f;
    }

    private String existingOrDefault(String name) {
        File f = new File(libDir, name);
        if (!f.isFile()) {
            log.warn("[ISUP] 未找到 {}，SDK 将尝试使用系统库", f);
        }
        return f.getAbsolutePath();
    }

    private static String nameOr(String configured, String def) {
        return configured == null || configured.isBlank() ? def : configured;
    }
}
