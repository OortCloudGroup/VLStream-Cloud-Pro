package com.oortcloud.vlstream.gateway.core;

/**
 * 实时抓图能力 SPI（返回 JPEG 字节数组）
 */
public interface SnapshotCapable {

    boolean ownsDevice(String deviceId);

    byte[] captureSnapshot(String deviceId, int channel);
}
