package com.oortcloud.vlstream.gateway.core;

/**
 * 基础云台控制能力 SPI（由支持 PTZ 的厂商适配器实现）
 */
public interface PtzCapable {

    boolean ownsDevice(String deviceId);

    /**
     * 控制云台方向或变倍/聚焦
     *
     * @param deviceId 设备 ID
     * @param channel  通道号（从 1 开始）
     * @param action   up/down/left/right/upleft/upright/downleft/downright/zoomin/zoomout/focusin/focusout/stop
     * @param speed    速度（1-100，适配器按厂商范围缩放）
     * @param stop     是否停止动作
     */
    void ptzControl(String deviceId, int channel, String action, int speed, boolean stop);
}
