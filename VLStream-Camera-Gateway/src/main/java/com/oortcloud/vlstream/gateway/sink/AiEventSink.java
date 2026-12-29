package com.oortcloud.vlstream.gateway.sink;

import com.oortcloud.vlstream.gateway.model.AiEvent;

/**
 * 事件下游（业务系统）。一期 HTTP 推送 person-server；后续可增加 RocketMQ 实现（Topic sanitation-ai-event）
 */
public interface AiEventSink {

    /**
     * 同步发送；失败抛出异常（由 Dispatcher 重试 / 熔断）
     */
    SendResult send(AiEvent event) throws Exception;

    record SendResult(boolean success, String processStatus, String message) {
    }

    class InvalidEventException extends Exception {
        public InvalidEventException(String reason) {
            super(reason);
        }
    }
}
