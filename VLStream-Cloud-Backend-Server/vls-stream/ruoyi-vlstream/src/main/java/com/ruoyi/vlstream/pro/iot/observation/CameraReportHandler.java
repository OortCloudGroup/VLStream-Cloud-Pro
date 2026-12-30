package com.ruoyi.vlstream.pro.iot.observation;

import cn.hutool.json.JSONObject;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.test.vlstream.service.VlsMqttMessageHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

/** MQTT transport acknowledgement is independent from this committed business reply. */
@Slf4j
@Component
@RequiredArgsConstructor
public class CameraReportHandler implements VlsMqttMessageHandler {
    private final ObservationBindings bindings;
    private final ObservationService service;

    @Override
    public boolean supports(String main, String sub) {
        return CameraReport.kind(main, sub) != null;
    }

    @Override
    public JSONObject handle(JSONObject envelope, String raw) {
        String device = envelope.getStr("deviceId");
        ObservationBindings.Camera binding = bindings.find(device);
        if (binding == null || !"dev2platform".equals(envelope.getStr("msgDir"))) return null;
        String previous = TenantContextHolder.getTenantId();
        try {
            TenantContextHolder.setTenantId(binding.getTenantId());
            ObjectNode validated = CameraReport.envelope(raw, device);
            return service.accept(binding, validated, reply(envelope, 200, "accepted"));
        } catch (IllegalArgumentException ex) {
            return reply(envelope, 400, "invalid angle".equals(ex.getMessage()) ? "invalid angle" : "invalid report");
        } catch (ServiceException ex) {
            if (Integer.valueOf(409).equals(ex.getCode())) return reply(envelope, 409, "record conflict");
            if (Integer.valueOf(400).equals(ex.getCode())) return reply(envelope, 400, "invalid mapping");
            if (Integer.valueOf(403).equals(ex.getCode()) || Integer.valueOf(404).equals(ex.getCode())) return null;
            return reply(envelope, 503, "temporarily unavailable");
        } catch (RuntimeException ex) {
            log.warn("Observation persistence failed for {} ({})", device, ex.getClass().getSimpleName());
            return reply(envelope, 503, "temporarily unavailable");
        } finally {
            if (StringUtils.isBlank(previous)) TenantContextHolder.clear();
            else TenantContextHolder.setTenantId(previous);
        }
    }

    private static JSONObject reply(JSONObject source, int code, String message) {
        String id = source.getStr("messageId");
        if (id == null || !id.matches("[0-9a-fA-F-]{36}")) return null;
        JSONObject p = new JSONObject().set("sourceMsgId", id).set("code", code).set("msg", message)
            .set("errCode", code == 200 ? 0 : code * 10 + 1);
        if ("invalid angle".equals(message)) p.set("errDetail", "doa_angle must be in [0,360)");
        return new JSONObject().set("protocolVersion", "2.2").set("messageId", UUID.randomUUID().toString())
            .set("deviceId", source.getStr("deviceId")).set("sentAt", Instant.now().toString())
            .set("msgDir", "platform2dev").set("mainBizType", source.getStr("mainBizType"))
            .set("subBizType", source.getStr("subBizType")).set("payload", p);
    }
}
