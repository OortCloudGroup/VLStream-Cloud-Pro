package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.test.vlstream.config.ModelHubProperties;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;

@Component
public class IotDeploymentCatalogClient {
    private final ModelHubProperties properties;
    private final RestTemplate rest;

    @Autowired
    public IotDeploymentCatalogClient(ModelHubProperties properties) {
        this(properties, new RestTemplate(factory()));
    }

    IotDeploymentCatalogClient(ModelHubProperties properties, RestTemplate rest) {
        this.properties = properties;
        this.rest = rest;
    }

    private static SimpleClientHttpRequestFactory factory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String method) throws IOException {
                super.prepareConnection(connection, method);
                connection.setInstanceFollowRedirects(false);
            }
        };
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(20000);
        return factory;
    }

    private JSONObject page(String keyword, int pageNum, int pageSize) {
        return new JSONObject().set("keyword", StringUtils.trimToEmpty(keyword)).set("sort", "comprehensive")
            .set("page", Math.max(1, pageNum)).set("pagesize", Math.max(1, Math.min(200, pageSize)));
    }

    public JSONObject listPublicThingModels(String keyword, String category, String protocolType, boolean mappedOnly,
                                            String nodeScope, int pageNum, int pageSize) {
        return post("/thingModel/v1/publicList", page(keyword, pageNum, pageSize)
            .set("category", StringUtils.trimToEmpty(category)).set("protocol_type", StringUtils.trimToEmpty(protocolType))
            .set("mapped_only", mappedOnly).set("node_scope", StringUtils.defaultIfBlank(nodeScope, "MAIN")), null);
    }

    public JSONObject getPublicThingModelDetail(String uid) {
        return post("/thingModel/v1/publicDetail", new JSONObject(), StringUtils.defaultString(uid));
    }

    public JSONObject listPublicParsers(String keyword, String protocol, String codecType, String language,
                                        String direction, String preferThingModelUid, String parserKind, String verifyStatus,
                                        int pageNum, int pageSize) {
        return post("/parser/v1/publicList", page(keyword, pageNum, pageSize)
            .set("parser_kind", StringUtils.trimToEmpty(parserKind)).set("verify_status", StringUtils.trimToEmpty(verifyStatus))
            .set("protocol", StringUtils.trimToEmpty(protocol)).set("codec_type", StringUtils.trimToEmpty(codecType))
            .set("language", StringUtils.trimToEmpty(language)).set("direction", StringUtils.trimToEmpty(direction))
            .set("prefer_thing_model_uid", StringUtils.trimToEmpty(preferThingModelUid)), null);
    }

    public JSONObject getPublicParserDetail(String uid) {
        return post("/parser/v1/publicDetail", new JSONObject(), StringUtils.defaultString(uid));
    }

    static ServiceException unavailable() {
        return new ServiceException("开发广场服务暂不可用，请稍后重试", 502);
    }

    private JSONObject post(String path, JSONObject body, String uid) {
        if (uid != null) {
            if (StringUtils.isBlank(uid) || uid.length() > 64) throw new ServiceException("开发广场标识无效", 400);
            body.set("uid", uid);
        }
        try {
            String token = properties.getGuestToken();
            if (StringUtils.isAnyBlank(properties.getBaseUrl(), token, properties.getAppId(), properties.getSecretKey())) {
                throw unavailable();
            }
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("accesstoken", token);
            headers.set("appid", properties.getAppId());
            headers.set("secretkey", properties.getSecretKey());
            headers.set("requesttype", "app");
            byte[] json = body.set("accessToken", token).toString().getBytes(StandardCharsets.UTF_8);
            ResponseEntity<byte[]> response = rest.postForEntity(properties.getBaseUrl().replaceAll("/+$", "") + path,
                new HttpEntity<>(json, headers), byte[].class);
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) throw unavailable();
            JSONObject envelope = JSONUtil.parseObj(new String(response.getBody(), StandardCharsets.UTF_8));
            int code = envelope.getInt("code", -1);
            if (uid != null && code == 4009) throw new ServiceException("开发广场资源不存在或已下架", 404);
            if (code != 200 || !(envelope.get("data") instanceof JSONObject)) throw unavailable();
            JSONObject data = envelope.getJSONObject("data");
            if (uid == null ? data.getLong("count") == null || data.getJSONArray("list") == null
                : !uid.equals(data.getStr("uid")) || data.getInt("status", 1) != 1) throw unavailable();
            return data;
        } catch (ServiceException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw unavailable();
        }
    }
}
