package com.oortcloud.vlstream.gateway.core;

import java.util.Map;

/**
 * 实时视频取流能力 SPI（由支持推流至 ZLMediaKit 的设备适配器实现）
 */
public interface LiveStreamCapable {

    boolean ownsDevice(String deviceId);

    Map<String, Object> openLive(String deviceId);

    default void stopLive(String deviceId) {
        // 默认空实现，由具体适配器覆写
    }
}
