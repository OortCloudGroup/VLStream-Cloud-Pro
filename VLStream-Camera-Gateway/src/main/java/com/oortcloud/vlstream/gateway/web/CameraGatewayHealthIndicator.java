package com.oortcloud.vlstream.gateway.web;

import com.oortcloud.vlstream.gateway.core.AdapterManager;
import com.oortcloud.vlstream.gateway.core.AiEventDispatcher;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * /actuator/health 附带适配器与推送状态。
 *
 * 进程存活即 UP（避免 ISUP 熔断时 K8s 反复重启有状态 SDK 进程）；接入是否可用看 details.adapters。
 */
@Component("aiCamera")
public class CameraGatewayHealthIndicator implements HealthIndicator {

    private final AdapterManager adapterManager;
    private final AiEventDispatcher dispatcher;

    public CameraGatewayHealthIndicator(AdapterManager adapterManager, AiEventDispatcher dispatcher) {
        this.adapterManager = adapterManager;
        this.dispatcher = dispatcher;
    }

    @Override
    public Health health() {
        return Health.up()
                .withDetail("anyAdapterUp", adapterManager.anyUp())
                .withDetail("adapters", adapterManager.status())
                .withDetail("sinkCircuit", dispatcher.circuitState())
                .build();
    }
}
