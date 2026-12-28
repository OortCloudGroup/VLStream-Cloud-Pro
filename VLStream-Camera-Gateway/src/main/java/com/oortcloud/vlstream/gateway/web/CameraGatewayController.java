package com.oortcloud.vlstream.gateway.web;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.core.AdapterManager;
import com.oortcloud.vlstream.gateway.core.AiEventDispatcher;
import com.oortcloud.vlstream.gateway.core.CameraVendorAdapter;
import com.oortcloud.vlstream.gateway.core.DeviceSession;
import com.oortcloud.vlstream.gateway.core.LiveStreamCapable;
import com.oortcloud.vlstream.gateway.core.PtzCapable;
import com.oortcloud.vlstream.gateway.core.SnapshotCapable;
import com.oortcloud.vlstream.gateway.vendor.dahua.DahuaNetSdkAdapter;
import com.oortcloud.vlstream.gateway.vendor.hik.isup.HikIsupAdapter;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 网关控制面接口（兼容 /gateway 与 /ai-camera 两个前缀）。
 */
@RestController
@RequestMapping({"/gateway", "/ai-camera"})
public class CameraGatewayController {

    private final AdapterManager adapterManager;
    private final AiEventDispatcher dispatcher;
    private final CameraGatewayProperties properties;
    private final List<CameraVendorAdapter> adapters;

    public CameraGatewayController(AdapterManager adapterManager, AiEventDispatcher dispatcher,
                                   CameraGatewayProperties properties, List<CameraVendorAdapter> adapters) {
        this.adapterManager = adapterManager;
        this.dispatcher = dispatcher;
        this.properties = properties;
        this.adapters = adapters;
    }

    private boolean isAuthorized(String token) {
        String expected = properties.getSink().getToken();
        if (expected == null || expected.isBlank() || token == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8));
    }

    private ResponseEntity<?> unauthorized() {
        return ResponseEntity.status(401).body(Map.of("msg", "令牌无效"));
    }

    @PostMapping("/devices/{deviceId}/live")
    public ResponseEntity<?> live(@PathVariable String deviceId,
                                  @RequestHeader(value = "X-VLS-Gateway-Token", required = false) String token) {
        if (!isAuthorized(token)) {
            return unauthorized();
        }
        LiveStreamCapable liveAdapter = adapters.stream()
                .filter(LiveStreamCapable.class::isInstance)
                .map(LiveStreamCapable.class::cast)
                .filter(a -> a.ownsDevice(deviceId))
                .findFirst()
                .orElse(null);
        if (liveAdapter == null) {
            return ResponseEntity.status(404).body(Map.of("msg", "设备不在线或未启用实时流适配器：" + deviceId));
        }
        try {
            return ResponseEntity.ok(liveAdapter.openLive(deviceId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(404).body(Map.of("msg", ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.status(502).body(Map.of("msg", String.valueOf(ex.getMessage())));
        }
    }

    @PostMapping("/devices/{deviceId}/stop")
    public ResponseEntity<?> stop(@PathVariable String deviceId,
                                  @RequestHeader(value = "X-VLS-Gateway-Token", required = false) String token) {
        if (!isAuthorized(token)) {
            return unauthorized();
        }
        LiveStreamCapable liveAdapter = adapters.stream()
                .filter(LiveStreamCapable.class::isInstance)
                .map(LiveStreamCapable.class::cast)
                .filter(a -> a.ownsDevice(deviceId))
                .findFirst()
                .orElse(null);
        if (liveAdapter == null) {
            return ResponseEntity.ok(Map.of("deviceId", deviceId, "stopped", false));
        }
        liveAdapter.stopLive(deviceId);
        return ResponseEntity.ok(Map.of("deviceId", deviceId, "stopped", true));
    }

    @PostMapping("/devices/{deviceId}/ptz")
    public ResponseEntity<?> ptz(@PathVariable String deviceId,
                                 @RequestHeader(value = "X-VLS-Gateway-Token", required = false) String token,
                                 @RequestBody Map<String, Object> req) {
        if (!isAuthorized(token)) {
            return unauthorized();
        }
        PtzCapable ptzAdapter = adapters.stream()
                .filter(PtzCapable.class::isInstance)
                .map(PtzCapable.class::cast)
                .filter(a -> a.ownsDevice(deviceId))
                .findFirst()
                .orElse(null);
        if (ptzAdapter == null) {
            return ResponseEntity.status(404).body(Map.of("msg", "设备不在线或不支持 PTZ：" + deviceId));
        }
        try {
            int channel = req.get("channel") instanceof Number ? ((Number) req.get("channel")).intValue() : 1;
            String action = req.get("action") == null ? "stop" : String.valueOf(req.get("action"));
            int speed = req.get("speed") instanceof Number ? ((Number) req.get("speed")).intValue() : 40;
            boolean stop = Boolean.TRUE.equals(req.get("stop"));
            ptzAdapter.ptzControl(deviceId, channel, action, speed, stop);
            return ResponseEntity.ok(Map.of("deviceId", deviceId, "channel", channel, "action", action, "ok", true));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("msg", ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.status(502).body(Map.of("msg", String.valueOf(ex.getMessage())));
        }
    }

    @PostMapping("/devices/{deviceId}/snapshot")
    public ResponseEntity<?> snapshot(@PathVariable String deviceId,
                                      @RequestHeader(value = "X-VLS-Gateway-Token", required = false) String token,
                                      @RequestBody(required = false) Map<String, Object> req) {
        if (!isAuthorized(token)) {
            return unauthorized();
        }
        SnapshotCapable snapAdapter = adapters.stream()
                .filter(SnapshotCapable.class::isInstance)
                .map(SnapshotCapable.class::cast)
                .filter(a -> a.ownsDevice(deviceId))
                .findFirst()
                .orElse(null);
        if (snapAdapter == null) {
            return ResponseEntity.status(404).body(Map.of("msg", "设备不在线或不支持抓图：" + deviceId));
        }
        try {
            int channel = (req != null && req.get("channel") instanceof Number) ? ((Number) req.get("channel")).intValue() : 1;
            byte[] jpeg = snapAdapter.captureSnapshot(deviceId, channel);
            return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).body(jpeg);
        } catch (Exception ex) {
            return ResponseEntity.status(502).body(Map.of("msg", String.valueOf(ex.getMessage())));
        }
    }

    @PostMapping("/dahua/devices/connect")
    public ResponseEntity<?> connectDahua(@RequestHeader(value = "X-VLS-Gateway-Token", required = false) String token,
                                          @RequestBody Map<String, Object> req) {
        if (!isAuthorized(token)) {
            return unauthorized();
        }
        DahuaNetSdkAdapter dahua = adapters.stream()
                .filter(DahuaNetSdkAdapter.class::isInstance)
                .map(DahuaNetSdkAdapter.class::cast)
                .findFirst()
                .orElse(null);
        if (dahua == null) {
            return ResponseEntity.status(404).body(Map.of("msg", "未启用大华 NetSDK 适配器"));
        }
        try {
            String deviceId = String.valueOf(req.getOrDefault("deviceId", "")).trim();
            String ip = String.valueOf(req.getOrDefault("ip", "")).trim();
            int port = req.get("port") instanceof Number ? ((Number) req.get("port")).intValue() : 37777;
            String username = req.get("username") == null ? null : String.valueOf(req.get("username"));
            String password = req.get("password") == null ? null : String.valueOf(req.get("password"));
            return ResponseEntity.ok(dahua.connectDevice(deviceId, ip, port, username, password));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("msg", ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.status(502).body(Map.of("msg", String.valueOf(ex.getMessage())));
        }
    }

    @DeleteMapping("/dahua/devices/{deviceId}")
    public ResponseEntity<?> disconnectDahua(@PathVariable String deviceId,
                                             @RequestHeader(value = "X-VLS-Gateway-Token", required = false) String token) {
        if (!isAuthorized(token)) {
            return unauthorized();
        }
        DahuaNetSdkAdapter dahua = adapters.stream()
                .filter(DahuaNetSdkAdapter.class::isInstance)
                .map(DahuaNetSdkAdapter.class::cast)
                .findFirst()
                .orElse(null);
        if (dahua == null) {
            return ResponseEntity.ok(Map.of("deviceId", deviceId, "removed", false));
        }
        return ResponseEntity.ok(Map.of("deviceId", deviceId, "removed", dahua.disconnectDevice(deviceId)));
    }

    @PostMapping("/devices/{deviceId}/isapi")
    public ResponseEntity<?> isapi(@PathVariable String deviceId,
                                   @RequestHeader(value = "X-VLS-Gateway-Token", required = false) String token,
                                   @RequestBody Map<String, String> req) {
        if (!isAuthorized(token)) {
            return unauthorized();
        }
        HikIsupAdapter hik = adapters.stream()
                .filter(HikIsupAdapter.class::isInstance)
                .map(HikIsupAdapter.class::cast)
                .findFirst()
                .orElse(null);
        if (hik == null) {
            return ResponseEntity.status(404).body(Map.of("msg", "未启用海康 ISUP 适配器"));
        }
        try {
            String body = req.get("body");
            byte[] data = hik.isapi(deviceId, req.get("method"), req.get("path"),
                    body == null ? null : body.getBytes(StandardCharsets.UTF_8), 8000);
            if (HikIsupAdapter.isJpeg(data)) {
                return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).body(data);
            }
            return ResponseEntity.ok().contentType(new MediaType("text", "plain", StandardCharsets.UTF_8))
                    .body(new String(data, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("msg", ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.status(502).body(Map.of("msg", String.valueOf(ex.getMessage())));
        }
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("adapters", adapterManager.status());
        m.put("dispatcher", dispatcher.status());
        Map<String, Object> isup = new LinkedHashMap<>();
        CameraGatewayProperties.Isup c = properties.getIsup();
        isup.put("listen", c.getListenIp() + " CMS:" + c.getCmsPort() + " AMS:" + c.getAlarmPort() + " SS:" + c.getPicPort());
        isup.put("publicAddress", c.getPublicHost() + " CMS:" + c.getPublicCmsPort() + " AMS:" + c.getPublicAlarmPort() + " SS:" + c.getPublicPicPort());
        isup.put("libDir", c.getLibDir());
        m.put("isup", isup);
        Map<String, Object> dahua = new LinkedHashMap<>();
        CameraGatewayProperties.Dahua d = properties.getDahua();
        dahua.put("mode", d.getMode());
        dahua.put("listenIp", d.getListenIp());
        dahua.put("listenPort", d.getRegisterPort());
        dahua.put("httpPushEnabled", d.isHttpPushEnabled());
        dahua.put("libDir", d.getLibDir());
        m.put("dahua", dahua);
        return m;
    }

    @GetMapping("/devices")
    public ResponseEntity<?> devices(@RequestHeader(value = "X-VLS-Gateway-Token", required = false) String token) {
        if (!isAuthorized(token)) {
            return unauthorized();
        }
        return ResponseEntity.ok(adapterManager.onlineDevices());
    }

    @PostMapping("/adapters/{name}/restart")
    public ResponseEntity<?> restart(@PathVariable("name") String name,
                                     @RequestHeader(value = "X-VLS-Gateway-Token", required = false) String token) {
        if (!isAuthorized(token)) {
            return unauthorized();
        }
        return ResponseEntity.ok(adapterManager.restart(name));
    }
}
