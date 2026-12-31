package com.ruoyi.vlstream.test.vlstream.cloudai;

import com.ruoyi.vlstream.pro.iot.observation.ObservationBindings;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.LoginHelper;
import com.ruoyi.vlstream.test.vlstream.compute.ComputeCredentialCipher;
import com.ruoyi.vlstream.test.vlstream.config.WvpVlStreamDeviceProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import java.util.*;

@Service
@RequiredArgsConstructor
public class CloudAiSources {
    @org.springframework.beans.factory.annotation.Autowired
    private ObservationBindings observations;

    private final WvpVlStreamDeviceProperties properties;
    private final ComputeCredentialCipher cipher;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.ruoyi.vlstream.test.vlstream.gateway.VlsGatewayCameraService gatewayCameras;

    public JsonNode bind(String token) {
        if (token != null && token.startsWith("gw:")) {
            return bindGateway(token);
        }
        JsonNode value = call("resolve", token, null);
        verify(value, CloudAiService.tenant(), CloudAiService.actor());
        String id = value.path("grantId").asText();
        if (!id.matches("[a-f0-9-]{36}")) throw new ServiceException("设备授权返回无效标识");
        ObjectNode safe = safe(value);
        jdbc.update("INSERT IGNORE INTO vls_cloud_ai_grant(id,tenant_id,actor_id,token_cipher,source_json) VALUES(?,?,?,?,?)",
            id, CloudAiService.tenant(), CloudAiService.actor(), cipher.encrypt(token), safe.toString());
        return safe;
    }

    public JsonNode owned(String id) {
        return owned(id, CloudAiService.tenant(), CloudAiService.actor());
    }

    /** Only pass the owner from a checked, persistent rule. Never bind the actor from the request. */
    public JsonNode owned(String id, String tenant, String actor) {
        if (!CloudAiService.tenant().equals(tenant)) throw new ServiceException("摄像机租户不一致", 403);
        List<Map<String,Object>> rows = jdbc.queryForList("SELECT source_json FROM vls_cloud_ai_grant WHERE id=? AND tenant_id=? AND actor_id=?",
            id, tenant, actor);
        if (rows.isEmpty()) throw new ServiceException("摄像机未授权给当前用户，请重新选择", 403);
        return permitted(read(String.valueOf(rows.get(0).get("source_json"))));
    }

    // A teammate may re-enable a saved flow without replacing its WVP authorization.
    // This value is set only on snapshots loaded from storage, never on an incoming grant.
    static String grantOwner(JsonNode camera, Object operator) {
        return camera.path("_grantOwner").asText(String.valueOf(operator));
    }

    public JsonNode resolve(String id, String tenant, String actor) {
        return resolve(id,tenant,actor,null);
    }
    public JsonNode resolve(String id,String tenant,String actor,String runId) {
        if (id != null && id.startsWith("gw-") && gatewayCameras != null) {
            List<String> granted = jdbc.queryForList("SELECT id FROM vls_cloud_ai_grant WHERE id=? AND tenant_id=? AND actor_id=?", String.class, id, tenant, actor);
            if (granted.isEmpty()) throw new ServiceException("摄像机取流授权不存在", 403);
            String[] parts = id.split("-", 3);
            if (parts.length == 3) {
                Map<String, Object> resolved = gatewayCameras.resolveStreamForInternal(parts[1].toUpperCase(Locale.ROOT), parts[2], tenant);
                return json.valueToTree(resolved);
            }
            throw new ServiceException("摄像机取流授权标识无效", 403);
        }
        List<String> rows = jdbc.queryForList("SELECT token_cipher FROM vls_cloud_ai_grant WHERE id=? AND tenant_id=? AND actor_id=?", String.class, id, tenant, actor);
        if (rows.isEmpty()) throw new ServiceException("摄像机取流授权不存在", 403);
        if (observations != null && !observations.getCameras().isEmpty()) {
            String saved = jdbc.queryForObject("SELECT source_json FROM vls_cloud_ai_grant WHERE id=? AND tenant_id=? AND actor_id=?",
                String.class, id, tenant, actor);
            permitted(read(saved));
        }
        JsonNode source = call("resolve", cipher.decrypt(rows.get(0)),runId);
        verify(source, tenant, actor); return source;
    }
    public void release(String id,String tenant,String actor,String runId) {
        if (id != null && id.startsWith("gw-")) return;
        List<String> rows=jdbc.queryForList("SELECT token_cipher FROM vls_cloud_ai_grant WHERE id=? AND tenant_id=? AND actor_id=?",String.class,id,tenant,actor);
        if(!rows.isEmpty())call("release",cipher.decrypt(rows.get(0)),runId);
    }

    private JsonNode bindGateway(String token) {
        if (gatewayCameras == null) throw new ServiceException("协议网关服务未就绪", 503);
        String[] parts = token.split(":", 3);
        if (parts.length != 3) throw new ServiceException("网关授权标识无效", 400);
        String protocol = parts[1].toUpperCase(Locale.ROOT);
        String rowId = parts[2];
        Map<String, Object> info = gatewayCameras.resolveStreamForInternal(protocol, rowId, CloudAiService.tenant());
        ObjectNode node = json.valueToTree(info);
        String id = node.path("grantId").asText();
        ObjectNode safe = safe(node);
        jdbc.update("INSERT IGNORE INTO vls_cloud_ai_grant(id,tenant_id,actor_id,token_cipher,source_json) VALUES(?,?,?,?,?)",
            id, CloudAiService.tenant(), CloudAiService.actor(), cipher.encrypt(token), safe.toString());
        return safe;
    }

    private JsonNode permitted(JsonNode source) {
        if (observations != null && "VLSTREAM".equalsIgnoreCase(source.path("protocol").asText())) {
            observations.requireMedia(source.path("deviceId").asText(), source.path("cameraId").asText());
            observations.requireMediaRow(source.path("deviceRowId").asText());
            observations.requireMediaRow(source.path("rowId").asText());
        }
        return source;
    }

    private void verify(JsonNode source, String tenant, String actor) {
        permitted(source);
        if (!tenant.equals(source.path("tenantId").asText()) || !actor.equals(source.path("actorId").asText()))
            throw new ServiceException("摄像机取流授权与当前用户或租户不一致", 403);
    }
    public static ObjectNode safe(JsonNode value) {
        ObjectNode safe = ((ObjectNode) value).deepCopy();
        safe.remove(Arrays.asList("url", "socketUrl", "cameraId", "actorId", "tenantId", "_grantOwner")); return safe;
    }
    private JsonNode call(String action, String token,String runId) {
        try {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(5000); factory.setReadTimeout(runId==null?10000:35000);
            String base = properties.getBaseUrl().replaceAll("/+$", "");
            Map<String,String> request=new LinkedHashMap<>();request.put("token",token);if(runId!=null)request.put("runId",runId);
            JsonNode response = new RestTemplate(factory).postForObject(base + "/video/cloud-ai/grants/" + action,request, JsonNode.class);
            if (response == null || response.path("code").asInt() != 200 || !response.path("data").isObject())
                throw new ServiceException(response == null ? "设备服务未返回取流授权" : response.path("msg").asText("取流授权失败"), response == null ? 503 : response.path("code").asInt(503));
            return response.path("data");
        } catch (org.springframework.web.client.RestClientException error) {
            // Exception text can include request credentials or a raw camera URL.
            throw new ServiceException("无法核验后台取流授权，请检查设备服务连接");
        }
    }
    private JsonNode read(String value) { try { return json.readTree(value); } catch (Exception error) { throw new ServiceException("摄像机授权记录损坏"); } }
}
