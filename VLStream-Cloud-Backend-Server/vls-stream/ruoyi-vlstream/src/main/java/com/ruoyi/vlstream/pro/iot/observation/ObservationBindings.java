package com.ruoyi.vlstream.pro.iot.observation;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.test.vlstream.config.VlsMqttProperties;
import lombok.Data;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Deployment-owned allowlist mirrors the MQTT identity ACL. Never trust a tenant from an envelope. */
@Component
@ConfigurationProperties(prefix = "vlstream.observations")
@RequiredArgsConstructor
public class ObservationBindings {
    private final VlsMqttProperties mqtt;
    @Getter @Setter private List<Camera> cameras = Collections.emptyList();

    @Data
    public static class Camera {
        private String deviceId;
        private String tenantId;
        private String wvpRowId;
        private boolean dataOnly = true;
        private List<String> flowRules = new ArrayList<>();
        private boolean snapshotOnly;
        private int flowTimeoutSeconds = 120;
        private int pollSeconds = 60;
    }

    @PostConstruct
    void check() {
        if (!cameras.isEmpty() && !mqtt.isBusTls()) {
            throw new IllegalStateException("Observation ingestion requires the authenticated TLS bus");
        }
        Set<String> ids = new HashSet<>();
        Set<String> rows = new HashSet<>();
        for (Camera camera : cameras) {
            if (StringUtils.isAnyBlank(camera.deviceId, camera.tenantId, camera.wvpRowId)
                    || !ids.add(camera.deviceId) || !rows.add(camera.wvpRowId) || camera.flowTimeoutSeconds < 1
                    || !camera.wvpRowId.matches("[1-9][0-9]{0,18}") || camera.flowRules == null
                    || camera.snapshotOnly && (camera.flowRules.isEmpty() || camera.pollSeconds < 5
                        || camera.pollSeconds >= camera.flowTimeoutSeconds)
                    || new HashSet<>(camera.flowRules).size() != camera.flowRules.size()
                    || camera.flowRules.stream().anyMatch(r -> r == null || !r.matches("[a-zA-Z0-9_.:-]{1,64}"))
                    || !camera.deviceId.matches("[a-zA-Z0-9_.:-]{1,64}")) {
                throw new IllegalStateException("Invalid or duplicate observation camera binding");
            }
        }
    }

    public Camera find(String deviceId) {
        for (Camera camera : cameras) if (camera.deviceId.equals(deviceId)) return camera;
        return null;
    }

    /** A gateway may also have unrelated children. Only the published measurement model is an array. */
    public static boolean hasAudioModel(JSONObject tsl) {
        if (tsl == null) return false;
        for (String key : new String[]{"properties", "events"}) {
            if (!(tsl.get(key) instanceof JSONArray)) continue;
            for (Object item : tsl.getJSONArray(key)) {
                if (!(item instanceof JSONObject)) continue;
                String id = ((JSONObject) item).getStr("identifier");
                if ("events".equals(key) ? "sound_classification".equals(id)
                    : "mic1_status".equals(id) || "doa_valid".equals(id)) return true;
            }
        }
        return false;
    }

    public boolean dataOnly(String id) {
        for (Camera camera : cameras) {
            if (camera.dataOnly && camera.deviceId.equals(id)) return true;
        }
        return false;
    }

    public boolean dataOnlyRow(String rowId) {
        for (Camera camera : cameras) {
            if (camera.dataOnly && camera.wvpRowId.equals(rowId)) return true;
        }
        return false;
    }

    public void requireMediaRow(String rowId) {
        if (dataOnlyRow(rowId)) throw mediaDenied();
    }

    private static ServiceException mediaDenied() {
        return new ServiceException("该设备仅允许统计数据，禁止媒体操作", 403);
    }

    public void requireMedia(String... ids) {
        for (String id : ids) {
            if (dataOnly(id)) throw mediaDenied();
        }
    }
}
