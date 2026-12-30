package com.ruoyi.vlstream.test.vlstream.service;

import cn.dev33.satoken.stp.StpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.vlstream.pro.iot.observation.ObservationBindings;
import org.springframework.beans.factory.annotation.Autowired;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.test.vlstream.cloudai.CloudAiService;
import com.ruoyi.vlstream.test.vlstream.config.WvpVlStreamDeviceProperties;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.servlet.http.HttpServletRequest;

/** The same user-scoped WVP directory that supplies the video square. */
@Service
@RequiredArgsConstructor
public class AuthorizedVideoCatalog {
    @Autowired
    private ObservationBindings observations;
    private final WvpVlStreamDeviceProperties properties;
    public static final int PAGE_SIZE = 500;

    public JsonNode page(int page) {
        return page(page, PAGE_SIZE);
    }

    public JsonNode page(int page, int size) {
        String token = StpUtil.getTokenValue();
        if (StringUtils.isBlank(token)) throw new ServiceException("当前设备访问会话缺失", 403);
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-VLStream-Token", token);
        headers.set("X-WVP-Auth-Source", "vlstream");
        headers.set("tenantid", CloudAiService.tenant());
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes) {
            HttpServletRequest request = ((ServletRequestAttributes) attributes).getRequest();
            for (String name : new String[]{"accesstoken", "requesttype", "appid", "secretkey"}) {
                String value = request.getHeader(name);
                if (StringUtils.isNotBlank(value)) headers.set(name, value);
            }
        }
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(10000);
        String url = StringUtils.stripEnd(properties.getBaseUrl(), "/") + "/video/device/list?pageNum=" + page + "&pageSize=" + size;
        try {
            JsonNode body = new RestTemplate(factory).exchange(url, HttpMethod.GET, new HttpEntity<Void>(headers), JsonNode.class).getBody();
            if (body != null) checkAccess(body.path("code").asInt());
            if (body != null && body.path("code").asInt() == 200) {
                JsonNode data = body.path("data");
                if (data.path("rows").isArray() && data.path("total").asLong(-1) >= 0) return applyMediaPolicy(data);
            }
        } catch (HttpStatusCodeException failure) {
            checkAccess(failure.getRawStatusCode());
        } catch (RestClientException ignored) {
            // Do not return WVP's raw response or gateway authentication details to the browser.
        }
        throw new ServiceException("无法核对设备权限，请检查设备服务连接", 503);
    }

    // The assistant still needs ownership, name and connectivity. Preserve WVP pagination,
    // but do not grant the hosting, playback or recording paths any media source on this row.
    JsonNode applyMediaPolicy(JsonNode data) {
        if (observations == null || observations.getCameras().isEmpty()) return data;
        for (JsonNode row : data.path("rows")) {
            if (!row.isObject()) continue;
            boolean restricted = observations.dataOnly(row.path("deviceId").asText());
            for (JsonNode source : row.path("sources")) {
                if ("VLSTREAM".equalsIgnoreCase(source.path("protocol").asText())
                    && (observations.dataOnly(source.path("deviceId").asText())
                        || observations.dataOnlyRow(source.path("rowId").asText()))) {
                    restricted = true;
                    break;
                }
            }
            if (restricted) {
                ObjectNode safe = (ObjectNode) row;
                safe.put("dataOnly", true);
                safe.putArray("sources");
                safe.putArray("protocols");
            }
        }
        return data;
    }

    private static void checkAccess(int code) {
        if (code == 401 || code == 403) throw new ServiceException("当前账号无权读取设备目录或设备会话已失效", 403);
    }
}
