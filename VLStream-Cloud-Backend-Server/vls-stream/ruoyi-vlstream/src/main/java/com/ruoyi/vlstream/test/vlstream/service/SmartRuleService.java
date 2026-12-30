package com.ruoyi.vlstream.test.vlstream.service;

import com.ruoyi.vlstream.pro.iot.observation.ObservationBindings;
import com.ruoyi.vlstream.pro.iot.observation.FlowSnapshots;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Bidirectional MQTT bridge for VLS-Protocol 1.14 / §4.11 aiBiz/smartRule operations.
 */
@Service
public class SmartRuleService {
    @Autowired
    private ObservationBindings observations;
    @Autowired
    private FlowSnapshots snapshots;

    private static final long REPLY_TIMEOUT_SECONDS = 15L;

    private final ModelDispatchAccess access;
    private final VlsMqttBusService bus;
    private final SmartRuleReplyHandler replies;
    private final ModelDispatchLocks locks;

    SmartRuleService(ModelDispatchAccess access, VlsMqttBusService bus, SmartRuleReplyHandler replies) {
        this(access, bus, replies, null);
    }

    @Autowired
    public SmartRuleService(ModelDispatchAccess access, VlsMqttBusService bus, SmartRuleReplyHandler replies,
                            @Autowired(required = false) ModelDispatchLocks locks) {
        this.access = access;
        this.bus = bus;
        this.replies = replies;
        this.locks = locks;
    }

    public JSONObject getCapabilities(String deviceId) {
        return execute(deviceId, "getCapabilities", new JSONObject().set("operate", "getCapabilities"));
    }

    public JSONObject getConfig(String deviceId) {
        return execute(deviceId, "getConfig", new JSONObject().set("operate", "getConfig"));
    }

    public JSONObject setConfig(String deviceId, Integer revision, JSONArray rules) {
        SmartRuleValidator.validateSetConfig(revision, rules);
        if (observations != null && observations.dataOnly(deviceId)) {
            for (int i = 0; i < rules.size(); i++) {
                JSONObject links = rules.getJSONObject(i).getJSONObject("linkage_mode");
                if (links != null && (links.getBool("recording", false) || links.getBool("upload_center", false)
                        || links.getBool("email_linkage", false) || links.getBool("storage", false))) {
                    throw SmartRuleProtocolException.validation(400, 4006, "纯统计设备禁止媒体联动和外发");
                }
            }
        }
        JSONObject payload = new JSONObject()
            .set("operate", "setConfig")
            .set("revision", revision)
            .set("rules", rules);
        return withDeviceLock(deviceId, () -> {
            JSONObject data = execute(deviceId, "setConfig", payload);
            if (!Boolean.TRUE.equals(data.getBool("saved"))) {
                throw new SmartRuleProtocolException(502, 0,
                    "设备未确认 Smart 规则保存完成（saved!=true），请重新读取核实", "", "", "setConfig");
            }
            return data;
        });
    }

    public JSONObject captureReference(String deviceId, String ruleId, Integer revision) {
        SmartRuleValidator.validateCaptureReference(ruleId, revision);
        JSONObject payload = new JSONObject()
            .set("operate", "captureReference")
            .set("rule_id", ruleId)
            .set("revision", revision);
        return withDeviceLock(deviceId, () -> execute(deviceId, "captureReference", payload));
    }

    public JSONObject listFaces(String deviceId, String ruleId) {
        SmartRuleValidator.validateListFaces(ruleId);
        JSONObject data = execute(deviceId, "listFaces", new JSONObject()
            .set("operate", "listFaces")
            .set("rule_id", ruleId));
        if (!(data.get("faces") instanceof JSONArray)) {
            throw new SmartRuleProtocolException(502, 0,
                "设备回执缺少 faces 数组，请刷新或升级固件", "", "", "listFaces");
        }
        return data;
    }

    public JSONObject labelFace(String deviceId, String ruleId, String faceId,
                                String previous, String name, Boolean enroll, Boolean previousEnrolled) {
        SmartRuleValidator.validateLabelFace(ruleId, faceId, previous, name, enroll, previousEnrolled);
        JSONObject payload = new JSONObject()
            .set("operate", "labelFace")
            .set("rule_id", ruleId)
            .set("id", faceId)
            .set("previous", previous)
            .set("name", name);
        if (enroll != null && previousEnrolled != null) {
            payload.set("enroll", enroll);
            payload.set("previous_enrolled", previousEnrolled);
        }
        return withDeviceLock(deviceId, () -> {
            JSONObject data = execute(deviceId, "labelFace", payload);
            if (!Boolean.TRUE.equals(data.getBool("saved"))) {
                throw new SmartRuleProtocolException(502, 0,
                    "设备未确认人脸标记保存完成（saved!=true），请刷新核实", "", "", "labelFace");
            }
            return data;
        });
    }

    private JSONObject withDeviceLock(String deviceId, Supplier<JSONObject> action) {
        access.requireOwnedOnlineDevice(deviceId);
        if (locks == null) {
            return action.get();
        }
        return locks.run("smart-rule:" + access.tenant() + ":" + deviceId, action);
    }

    private JSONObject execute(String deviceId, String operate, JSONObject payload) {
        if (StringUtils.isBlank(deviceId)) {
            throw SmartRuleProtocolException.validation(400, 4001, "deviceId 不能为空");
        }
        if (observations != null && ("captureReference".equals(operate) || "listFaces".equals(operate)
                || "labelFace".equals(operate))) observations.requireMedia(deviceId);
        access.requireOwnedOnlineDevice(deviceId);
        ObservationBindings.Camera camera = observations == null ? null : observations.find(deviceId);
        if (camera != null && !camera.getTenantId().equals(access.tenant())) {
            throw SmartRuleProtocolException.validation(403, 4031, "设备归属不一致");
        }
        return exchange(deviceId, operate, payload, camera);
    }

    /** A deployment can opt in to read-only polling without a browser session. */
    public void collectFlowSnapshot(ObservationBindings.Camera camera) {
        if (camera == null || observations.find(camera.getDeviceId()) != camera || !snapshots.canCollect(camera)) return;
        exchange(camera.getDeviceId(), "getConfig", new JSONObject().set("operate", "getConfig"), camera);
    }

    private JSONObject exchange(String deviceId, String operate, JSONObject payload, ObservationBindings.Camera camera) {
        String topic = VlsMqttProtocol.deviceBusTopic(deviceId);
        String messageId = UUID.randomUUID().toString();
        JSONObject envelope = new JSONObject()
            .set("protocolVersion", VlsMqttProtocol.VERSION)
            .set("messageId", messageId)
            .set("deviceId", deviceId)
            .set("sentAt", Instant.now().truncatedTo(ChronoUnit.SECONDS).toString())
            .set("msgDir", VlsMqttProtocol.PLATFORM_TO_DEVICE)
            .set("mainBizType", VlsMqttProtocol.AI_BIZ)
            .set("subBizType", VlsMqttProtocol.SMART_RULE)
            .set("payload", payload)
            .set("extend", new JSONObject());
        SmartRuleValidator.validateEnvelopeSize(envelope);

        CompletableFuture<JSONObject> future = replies.register(messageId, deviceId);
        try {
            bus.publish(topic, envelope);
            JSONObject reply = future.get(REPLY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            Integer code = reply.getInt("code");
            Integer errCode = reply.getInt("errCode");
            if (!Integer.valueOf(200).equals(code) || (errCode != null && errCode != 0)) {
                throw SmartRuleProtocolException.fromDeviceReply(operate, reply);
            }
            JSONObject bizData = reply.getJSONObject("bizData");
            if (bizData == null) {
                throw new SmartRuleProtocolException(502, 0,
                    "设备回执缺少 bizData，请刷新后重试", "", "", operate);
            }
            if ("getConfig".equals(operate) && camera != null && camera.isSnapshotOnly()) {
                snapshots.capture(camera, replies.sentAt(messageId), messageId, bizData.toString());
            }
            return bizData;
        } catch (TimeoutException ex) {
            throw SmartRuleProtocolException.timeout(operate);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new SmartRuleProtocolException(500, 0,
                "等待设备回执被中断，请刷新核实", "", "", operate);
        } catch (SmartRuleProtocolException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new SmartRuleProtocolException(502, 0,
                "Smart 协议 MQTT 通信失败，请检查设备与 Broker 连接", "", StringUtils.defaultString(ex.getMessage()), operate);
        } finally {
            replies.remove(messageId);
        }
    }
}
