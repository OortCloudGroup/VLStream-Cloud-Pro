package com.ruoyi.vlstream.test.vlstream.service;
import cn.hutool.json.JSONObject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
@Tag("dev")
class ModelDeployReplyMqttMessageHandlerTest {
    @Test void hardwareProcessingIsNotTerminalEvenWhenFirmwareSetsItsGenericError() {
        ModelDispatchTaskService tasks = mock(ModelDispatchTaskService.class);
        ModelDeployReplyMqttMessageHandler handler = new ModelDeployReplyMqttMessageHandler(tasks);
        JSONObject data = new JSONObject().set("requestId", "request-1");
        JSONObject reply = new JSONObject().set("code", 102).set("errCode", 50003)
            .set("sourceMsgId", "message-1").set("bizData", data).set("msg", "已收到模型部署指令");
        JSONObject envelope = new JSONObject().set("deviceId", "CAM-A").set("payload", reply);
        for (String phase : new String[]{"RECEIVED", "DOWNLOADING", "DOWNLOADED", "VERIFYING", "DEPLOYING"}) {
            data.set("status", phase);
            handler.handle(envelope, "{}");
            verify(tasks).applyHardwareReply("message-1", "request-1", "CAM-A", phase, null, null, "已收到模型部署指令", "{}");
        }
        data.set("status", "SUCCESS");
        handler.handle(envelope, "{}");
        verify(tasks).applyHardwareReply(any(), any(), any(), eq("FAILED"), any(), any(), any(), any());
        data.set("status", "RECEIVED");
        reply.set("errCode", 403);
        handler.handle(envelope, "{}");
        verify(tasks, times(2)).applyHardwareReply(any(), any(), any(), eq("FAILED"), any(), any(), any(), any());
    }

    @Test void errorEnvelopeCannotClaimSuccessfulDeployment() {
        ModelDispatchTaskService tasks = mock(ModelDispatchTaskService.class);
        ModelDeployReplyMqttMessageHandler handler = new ModelDeployReplyMqttMessageHandler(tasks);
        for (Integer code : new Integer[]{null, 500, 200}) {
            JSONObject envelope = new JSONObject().set("deviceId", "CAM-A").set("payload", new JSONObject()
                .set("sourceMsgId", "message-1").set("code", code).set("errCode", 0).set("msg", "fixture")
                .set("bizData", new JSONObject().set("requestId", "request-1").set("status", "SUCCESS").set("fileSha256", "a").set("classFileSha256", "b")));
            handler.handle(envelope, "{}");
            verify(tasks).applyHardwareReply(eq("message-1"), eq("request-1"), eq("CAM-A"), eq(Integer.valueOf(200).equals(code) ? "SUCCESS" : "FAILED"), eq("a"), eq("b"), eq("fixture"), eq("{}"));
            clearInvocations(tasks);
            if (Integer.valueOf(200).equals(code)) {
                envelope.getJSONObject("payload").set("errCode", 123); handler.handle(envelope, "{}");
                verify(tasks).applyHardwareReply(any(), any(), any(), eq("FAILED"), any(), any(), any(), any());
            }
        }
    }

    @Test void progressRepliesAdvanceWithoutFailingOnCode102Or202() {
        ModelDispatchTaskService tasks = mock(ModelDispatchTaskService.class);
        ModelDeployReplyMqttMessageHandler handler = new ModelDeployReplyMqttMessageHandler(tasks);
        for (String progress : new String[]{"RECEIVED", "DOWNLOADING", "DOWNLOADED", "VERIFYING", "DEPLOYING"}) {
            handler.handle(envelope(102, 50003, progress), "{}");
            verify(tasks).applyHardwareReply(eq("message-1"), eq("request-1"), eq("CAM-A"), eq(progress), eq("a"), eq("b"), eq("fixture"), eq("{}"));
            clearInvocations(tasks);
        }
        handler.handle(envelope(202, 0, "RECEIVED"), "{}");
        verify(tasks).applyHardwareReply(eq("message-1"), eq("request-1"), eq("CAM-A"), eq("RECEIVED"), eq("a"), eq("b"), eq("fixture"), eq("{}"));
        clearInvocations(tasks);

        handler.handle(envelope(200, 0, "DOWNLOADING"), "{}");
        verify(tasks).applyHardwareReply(eq("message-1"), eq("request-1"), eq("CAM-A"), eq("DOWNLOADING"), eq("a"), eq("b"), eq("fixture"), eq("{}"));
        clearInvocations(tasks);

        for (Object[] invalid : new Object[][]{{200, 123, "DOWNLOADING"}, {102, 0, "SUCCESS"}, {400, 0, "DOWNLOADING"}, {500, 0, "DOWNLOADING"}, {400, 0, "FAILED"}, {500, 50003, "FAILED"}}) {
            handler.handle(envelope((Integer) invalid[0], (Integer) invalid[1], (String) invalid[2]), "{}");
            verify(tasks).applyHardwareReply(eq("message-1"), eq("request-1"), eq("CAM-A"), eq("FAILED"), eq("a"), eq("b"), eq("fixture"), eq("{}"));
            clearInvocations(tasks);
        }
    }

    @Test void acceptsCompatErrCode50003OnSuccessOnlyWhenCode200AndErrDetailBlank() {
        ModelDispatchTaskService tasks = mock(ModelDispatchTaskService.class);
        ModelDeployReplyMqttMessageHandler handler = new ModelDeployReplyMqttMessageHandler(tasks);

        JSONObject ok = envelope(200, 50003, "SUCCESS");
        ok.getJSONObject("payload").set("errDetail", "");
        handler.handle(ok, "{}");
        verify(tasks).applyHardwareReply(eq("message-1"), eq("request-1"), eq("CAM-A"), eq("SUCCESS"), eq("a"), eq("b"), eq("fixture"), eq("{}"));
        clearInvocations(tasks);

        JSONObject withDetail = envelope(200, 50003, "SUCCESS");
        withDetail.getJSONObject("payload").set("errDetail", "load failed");
        handler.handle(withDetail, "{}");
        verify(tasks).applyHardwareReply(eq("message-1"), eq("request-1"), eq("CAM-A"), eq("FAILED"), eq("a"), eq("b"), eq("fixture: load failed"), eq("{}"));
        clearInvocations(tasks);

        for (Object[] bad : new Object[][]{{102, 50003, "SUCCESS"}, {500, 50003, "SUCCESS"}, {200, 123, "SUCCESS"}}) {
            JSONObject invalid = envelope((Integer) bad[0], (Integer) bad[1], (String) bad[2]);
            invalid.getJSONObject("payload").set("errDetail", "");
            handler.handle(invalid, "{}");
            verify(tasks).applyHardwareReply(eq("message-1"), eq("request-1"), eq("CAM-A"), eq("FAILED"), eq("a"), eq("b"), eq("fixture"), eq("{}"));
            clearInvocations(tasks);
        }
    }

    private JSONObject envelope(Integer code, Integer errCode, String status) {
        return new JSONObject().set("deviceId", "CAM-A").set("payload", new JSONObject()
            .set("sourceMsgId", "message-1").set("code", code).set("errCode", errCode).set("msg", "fixture")
            .set("bizData", new JSONObject().set("requestId", "request-1").set("status", status).set("fileSha256", "a").set("classFileSha256", "b")));
    }
}
