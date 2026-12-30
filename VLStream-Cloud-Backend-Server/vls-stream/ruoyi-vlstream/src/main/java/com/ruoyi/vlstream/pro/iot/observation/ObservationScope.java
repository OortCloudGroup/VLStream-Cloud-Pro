package com.ruoyi.vlstream.pro.iot.observation;

import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import lombok.RequiredArgsConstructor;

/** The scope is resolved only from the deployment and the server's current registration. */
@RequiredArgsConstructor
final class ObservationScope {
    final ObservationBindings.Camera binding;
    final IotDevice camera;
    final IotDevice target;
    final String tsl;
    final boolean cameraOnline;

    String tenant() { return binding.getTenantId(); }
    String device() { return target.getDeviceId(); }
    String product() { return target.getProductId(); }
    String parent() { return camera.getId(); }
    String instance() { return target.getId(); }
    boolean online() { return cameraOnline && (parent().equals(instance()) || "ONLINE".equals(target.getOnlineStatus())); }
}
