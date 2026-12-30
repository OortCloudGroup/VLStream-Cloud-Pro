package com.ruoyi.vlstream.test.vlstream.service;

import cn.hutool.json.JSONObject;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Correlates short-lived VLS-Protocol 4.11 smartRule request/reply envelopes.
 */
@Component
public class SmartRuleReplyHandler implements VlsMqttMessageHandler {
    private final ConcurrentHashMap<String, Pending> pending = new ConcurrentHashMap<>();

    public CompletableFuture<JSONObject> register(String messageId, String deviceId) {
        Pending item = new Pending(deviceId);
        pending.put(messageId, item);
        return item.result;
    }

    public void remove(String messageId) {
        if (messageId != null) {
            pending.remove(messageId);
        }
    }

    @Override
    public boolean supports(String mainBizType, String subBizType) {
        return VlsMqttProtocol.AI_BIZ.equals(mainBizType)
            && VlsMqttProtocol.SMART_RULE.equals(subBizType);
    }

    @Override
    public JSONObject handle(JSONObject envelope, String rawPayload) {
        if (envelope == null) {
            return null;
        }
        JSONObject reply = envelope.getJSONObject("payload");
        String sourceMsgId = reply == null ? null : reply.getStr("sourceMsgId");
        if (sourceMsgId == null) {
            return null;
        }
        Pending item = pending.get(sourceMsgId);
        if (item != null
            && item.deviceId.equals(envelope.getStr("deviceId"))
            && VlsMqttProtocol.SMART_RULE.equals(envelope.getStr("subBizType"))) {
            synchronized (item) {
                if (!item.result.isDone()) {
                    item.sentAt = envelope.getStr("sentAt");
                    item.result.complete(reply);
                }
            }
        }
        return null;
    }

    String sentAt(String sourceId) {
        Pending item = pending.get(sourceId);
        return item == null ? null : item.sentAt;
    }

    private static final class Pending {
        volatile String sentAt;
        final String deviceId;
        final CompletableFuture<JSONObject> result = new CompletableFuture<>();

        Pending(String deviceId) {
            this.deviceId = deviceId;
        }
    }
}
