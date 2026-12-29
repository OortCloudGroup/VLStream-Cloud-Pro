package com.oortcloud.vlstream.gateway.core;

import java.util.Collection;

/**
 * 厂商接入适配器（SPI）
 *
 * 每个厂商 / 协议实现一个适配器并注册为 Spring Bean：负责与设备 SDK 交互、把厂商事件归一化为
 * {@link com.oortcloud.vlstream.gateway.model.AiEvent} 并交给 {@link AiEventDispatcher}。业务侧只依赖统一事件模型。
 *
 * 一期：HikIsupAdapter（海康 ISUP5.0）；后续：DahuaNetSdkAdapter（大华主动注册）、Gb28181Adapter 等。
 */
public interface CameraVendorAdapter {

    /**
     * @return 适配器名称，例如 HIK_ISUP
     */
    String name();

    /**
     * @return 是否启用（配置开关）
     */
    boolean enabled();

    /**
     * 启动：加载 SDK、开启监听。失败时抛出异常，由 AdapterManager 熔断（标记 DOWN，不自动降级到其他通道）
     */
    void start(AiEventDispatcher dispatcher) throws Exception;

    /**
     * 停止并释放 SDK 资源
     */
    void stop();

    /**
     * @return 当前在线设备
     */
    Collection<DeviceSession> onlineDevices();
}
