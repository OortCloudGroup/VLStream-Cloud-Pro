package com.ruoyi.vlstream.pro.iot.linkage;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Aspect
@Component
@Slf4j
@RequiredArgsConstructor
public class SceneIngressContext {
    private final IotSceneLinkageService scenes;
    private static final ThreadLocal<Integer> V3_DEPTH = new ThreadLocal<>();
    private static final Pattern CORRELATION = Pattern.compile("(?:scene|linkage)-.+-d([0-9]+)");

    public static int depth() { return V3_DEPTH.get() == null ? 0 : V3_DEPTH.get(); }
    public static int from(JSONObject envelope) {
        int depth = Math.max(0, envelope.getInt("depth", 0));
        for (String field : new String[]{"sourceMsgId", "correlationId", "messageId"}) {
            Matcher match = CORRELATION.matcher(envelope.getStr(field, ""));
            if (match.matches()) {
                String value = match.group(1);
                depth = Math.max(depth, value.length() > 8 ? Integer.MAX_VALUE : Integer.parseInt(value));
            }
        }
        return depth;
    }

    @Around(value = "execution(* com.ruoyi.vlstream.pro.iot.mqtt.VlsMqttV3Dispatcher.dispatch(..)) && args(topic,raw)", argNames = "invocation,topic,raw")
    public Object dispatch(ProceedingJoinPoint invocation, String topic, String raw) throws Throwable {
        Integer previous = V3_DEPTH.get();
        int depth = 0;
        try { depth = from(JSONUtil.parseObj(raw)); } catch (RuntimeException ignored) { }
        V3_DEPTH.set(depth);
        try { return invocation.proceed(); }
        finally { if (previous == null) V3_DEPTH.remove(); else V3_DEPTH.set(previous); }
    }

    @AfterReturning(value = "execution(* com.ruoyi.vlstream.pro.iot.store.DelegatingIotTelemetryStore.writeEvent(..)) && args(tenant,device,product,identifier,payload,time)",
            argNames = "tenant,device,product,identifier,payload,time")
    public void stored(String tenant, String device, String product, String identifier, Map<String, Object> payload, Instant time) {
        if (V3_DEPTH.get() == null) return;
        try { scenes.evaluateAiEvent(tenant, product, device, identifier, payload, depth()); }
        catch (RuntimeException ex) { log.warn("Scene event evaluation failed for {}", device, ex); }
    }
}
