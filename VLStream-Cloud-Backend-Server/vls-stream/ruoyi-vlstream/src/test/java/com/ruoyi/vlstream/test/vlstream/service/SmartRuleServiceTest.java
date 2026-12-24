package com.ruoyi.vlstream.test.vlstream.service;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import com.ruoyi.common.exception.ServiceException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class SmartRuleServiceTest {
    private final ModelDispatchAccess access = mock(ModelDispatchAccess.class);
    private final VlsMqttBusService bus = mock(VlsMqttBusService.class);
    private final SmartRuleReplyHandler replies = new SmartRuleReplyHandler();
    private final SmartRuleService service = new SmartRuleService(access, bus, replies);

    private AtomicReference<JSONObject> stubReply(int code, int errCode, String msg, String errDetail, JSONObject bizData) {
        AtomicReference<JSONObject> captured = new AtomicReference<>();
        doAnswer(call -> {
            assertEquals("vlstream/v2.2/dev/CAM-1/bus", call.getArgument(0));
            JSONObject request = call.getArgument(1);
            assertEquals("2.2", request.getStr("protocolVersion"));
            assertEquals("platform2dev", request.getStr("msgDir"));
            assertEquals("aiBiz", request.getStr("mainBizType"));
            assertEquals("smartRule", request.getStr("subBizType"));
            captured.set(request);

            JSONObject replyPayload = new JSONObject()
                .set("sourceMsgId", request.getStr("messageId"))
                .set("code", code)
                .set("errCode", errCode)
                .set("msg", msg)
                .set("errDetail", errDetail);
            if (bizData != null) {
                replyPayload.set("bizData", bizData);
            }
            JSONObject envelope = new JSONObject()
                .set("deviceId", "CAM-1")
                .set("mainBizType", "aiBiz")
                .set("subBizType", "smartRule")
                .set("payload", replyPayload);
            replies.handle(envelope, envelope.toString());
            return null;
        }).when(bus).publish(anyString(), any());
        return captured;
    }

    @Test
    void supportsAllSixOperationsWithExactSnakeCasePayloads() {
        AtomicReference<JSONObject> capReq = stubReply(200, 0, "ok", "", new JSONObject().set("max_rules", 24));
        assertEquals(24, service.getCapabilities("CAM-1").getInt("max_rules"));
        assertEquals(Collections.singleton("operate"), capReq.get().getJSONObject("payload").keySet());

        AtomicReference<JSONObject> cfgReq = stubReply(200, 0, "ok", "",
            new JSONObject().set("revision", 42).set("rules", new JSONArray()).set("saved", false));
        assertEquals(42, service.getConfig("CAM-1").getInt("revision"));
        assertEquals(Collections.singleton("operate"), cfgReq.get().getJSONObject("payload").keySet());

        AtomicReference<JSONObject> setReq = stubReply(200, 0, "saved", "",
            new JSONObject().set("revision", 43).set("rules", new JSONArray()).set("saved", true));
        JSONObject saved = service.setConfig("CAM-1", 42, new JSONArray());
        assertEquals(43, saved.getInt("revision"));
        assertEquals(new HashSet<>(Arrays.asList("operate", "revision", "rules")),
            setReq.get().getJSONObject("payload").keySet());

        AtomicReference<JSONObject> refReq = stubReply(200, 0, "warming", "",
            new JSONObject().set("revision", 43).set("saved", false));
        assertFalse(service.captureReference("CAM-1", "rule-obj-01", 43).getBool("saved"));
        assertEquals(new HashSet<>(Arrays.asList("operate", "rule_id", "revision")),
            refReq.get().getJSONObject("payload").keySet());

        AtomicReference<JSONObject> listReq = stubReply(200, 0, "ok", "",
            new JSONObject().set("rule_id", "rule-face-01").set("faces", new JSONArray()));
        assertTrue(service.listFaces("CAM-1", "rule-face-01").getJSONArray("faces").isEmpty());
        assertEquals(new HashSet<>(Arrays.asList("operate", "rule_id")),
            listReq.get().getJSONObject("payload").keySet());

        AtomicReference<JSONObject> labelReq = stubReply(200, 0, "saved", "",
            new JSONObject().set("rule_id", "rule-face-01").set("id", "face-1").set("saved", true));
        assertTrue(service.labelFace("CAM-1", "rule-face-01", "face-1", "", "张三", true, false).getBool("saved"));
        assertEquals(new HashSet<>(Arrays.asList("operate", "rule_id", "id", "previous", "name", "enroll", "previous_enrolled")),
            labelReq.get().getJSONObject("payload").keySet());

        AtomicReference<JSONObject> labelNoEnroll = stubReply(200, 0, "saved", "",
            new JSONObject().set("rule_id", "rule-face-01").set("id", "face-1").set("saved", true));
        service.labelFace("CAM-1", "rule-face-01", "face-1", "张三", "李四", null, null);
        assertFalse(labelNoEnroll.get().getJSONObject("payload").containsKey("enroll"));
        assertFalse(labelNoEnroll.get().getJSONObject("payload").containsKey("previous_enrolled"));
    }

    @Test
    void mapsProtocolErrorCodesAccurately() {
        int[][] cases = {
            {409, 4091}, {409, 4092}, {409, 4093},
            {413, 4131}, {422, 4221}, {429, 4291}
        };
        for (int[] pair : cases) {
            stubReply(pair[0], pair[1], "device error", "detail", null);
            SmartRuleProtocolException ex = assertThrows(
                SmartRuleProtocolException.class, () -> service.listFaces("CAM-1", "rule-face-01"));
            assertEquals(pair[0], ex.getProtocolCode());
            assertEquals(pair[1], ex.getErrCode());
            assertTrue(ex.getMessage().contains("detail"));
        }
    }

    @Test
    void ignoresWrongDeviceWrongSubTypeAndLateReplies() {
        CompletableFuture<JSONObject> future = replies.register("req-1", "CAM-1");
        replies.handle(new JSONObject().set("deviceId", "CAM-2").set("subBizType", "smartRule")
            .set("payload", new JSONObject().set("sourceMsgId", "req-1")), "");
        assertFalse(future.isDone());
        replies.handle(new JSONObject().set("deviceId", "CAM-1").set("subBizType", "modelQuery")
            .set("payload", new JSONObject().set("sourceMsgId", "req-1")), "");
        assertFalse(future.isDone());
        replies.remove("req-1");
        replies.handle(new JSONObject().set("deviceId", "CAM-1").set("subBizType", "smartRule")
            .set("payload", new JSONObject().set("sourceMsgId", "req-1")), "");
        assertFalse(future.isDone());
    }

    @Test
    void timeoutCleansUpAndOwnershipDenialNeverPublishes() throws Exception {
        SmartRuleReplyHandler mockReplies = mock(SmartRuleReplyHandler.class);
        CompletableFuture<JSONObject> future = mock(CompletableFuture.class);
        when(mockReplies.register(anyString(), eq("CAM-1"))).thenReturn(future);
        when(future.get(15, TimeUnit.SECONDS)).thenThrow(new TimeoutException());
        SmartRuleService timeoutService = new SmartRuleService(access, bus, mockReplies);
        SmartRuleProtocolException ex = assertThrows(
            SmartRuleProtocolException.class, () -> timeoutService.getCapabilities("CAM-1"));
        assertEquals(504, ex.getProtocolCode());
        verify(mockReplies).remove(anyString());

        reset(bus);
        when(access.requireOwnedOnlineDevice("CAM-1")).thenThrow(new ServiceException("无权访问设备"));
        assertThrows(ServiceException.class, () -> service.getConfig("CAM-1"));
        verifyNoInteractions(bus);
    }

    @Test
    void usesPerDeviceLockOnWriteOperations() {
        ModelDispatchLocks locks = mock(ModelDispatchLocks.class);
        when(access.tenant()).thenReturn("000000");
        when(locks.run(eq("smart-rule:000000:CAM-1"), any()))
            .thenAnswer(call -> ((java.util.function.Supplier<?>) call.getArgument(1)).get());
        SmartRuleService lockedService = new SmartRuleService(access, bus, replies, locks);
        stubReply(200, 0, "saved", "", new JSONObject().set("revision", 1).set("rules", new JSONArray()).set("saved", true));
        lockedService.setConfig("CAM-1", 0, new JSONArray());
        verify(locks).run(eq("smart-rule:000000:CAM-1"), any());
    }
}
