package com.ruoyi.vlstream.pro.iot.observation;

import com.ruoyi.vlstream.pro.iot.service.IotRuleEngineService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;

/** Existing routes and explicitly configured telemetry triggers only run for committed new results. */
@Component
@RequiredArgsConstructor
public class ObservationDelivery {
    private final IotRuleEngineService rules;

    @RequiredArgsConstructor
    static class Result {
        final ObservationScope scope;
        final String event;
        final Map<String, Object> data;
        final boolean interrupted;
    }

    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deliver(Result result) {
        ObservationScope s = result.scope;
        if (result.event == null) rules.evaluateTelemetry(s.tenant(), s.product(), s.device(), result.data, 0, result.interrupted);
        else rules.evaluateEvent(s.tenant(), s.product(), s.device(), result.event, result.data);
    }
}
