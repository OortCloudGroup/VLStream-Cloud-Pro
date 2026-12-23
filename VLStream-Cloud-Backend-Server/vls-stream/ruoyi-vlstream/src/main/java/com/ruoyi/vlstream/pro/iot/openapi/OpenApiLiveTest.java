package com.ruoyi.vlstream.pro.iot.openapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.iot.service.IotRouteSecretCipher;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;
import javax.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;

@Component
@RequiredArgsConstructor
public class OpenApiLiveTest {
    private final OpenApiGuard guard;
    private final IotRouteSecretCipher cipher;
    private final IotOpenApiV1Controller endpoints;
    private final ObjectMapper json;
    private final HttpServletRequest adminRequest;

    Map<String, Object> execute(IotOpenApiApp app, IotOpenApiService.LiveTestRequest request) {
        String method = request.method == null ? "" : request.method.toUpperCase(Locale.ROOT);
        UriComponents uri;
        try { uri = UriComponentsBuilder.fromUriString(request.path).build(true); }
        catch (IllegalArgumentException ex) { throw new ServiceException("Invalid Open API path", 400); }
        String path = uri.getPath();
        OpenApiGuard.Route route = path == null ? null : OpenApiGuard.Route.find(method, path);
        if (route == null || uri.getScheme() != null || uri.getHost() != null || uri.getFragment() != null)
            throw new ServiceException("Unsupported Open API endpoint", 400);
        byte[] body = "GET".equals(method) || request.body == null ? OpenApiSignature.EMPTY : request.body.getBytes(StandardCharsets.UTF_8);
        if (body.length > IotOpenApiBodyCachingFilter.MAX_BYTES) throw new ServiceException("Body too large", 413);
        String timestamp = Long.toString(System.currentTimeMillis() / 1000);
        String nonce = OpenApiSignature.randomHex(16);
        String signature = OpenApiSignature.sign(cipher.decryptSecret(app.getAppSecretEncrypted()), method, path, timestamp, nonce, body);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(OpenApiSignature.KEY, app.getAppKey()); headers.put(OpenApiSignature.TIME, timestamp);
        headers.put(OpenApiSignature.NONCE, nonce); headers.put(OpenApiSignature.SIGN, signature);
        OpenApiGuard.Call call = new OpenApiGuard.Call(method, path, adminRequest.getRemoteAddr(), app.getAppKey(), nonce);
        int status = 500;
        String error = "Gateway failure";
        Object payload;
        try {
            guard.authorize(call, timestamp, signature, body);
            adminRequest.setAttribute(IotOpenApiAuthInterceptor.APP_ATTR, call.app);
            Matcher match = route.path.matcher(path);
            String device = match.matches() && match.groupCount() > 0 ? decode(match.group(1)) : null;
            Map<String, String> query = new LinkedHashMap<>();
            uri.getQueryParams().toSingleValueMap().forEach((key, value) -> query.put(decode(key), value == null ? "" : decode(value)));
            switch (route) {
                case PRODUCTS: payload = endpoints.products(adminRequest); break;
                case DEVICES: payload = endpoints.devices(query, adminRequest); break;
                case SHADOW: payload = endpoints.shadow(device, adminRequest); break;
                case TELEMETRY: payload = endpoints.telemetry(device, query, adminRequest); break;
                case TELEMETRY_INGEST:
                    @SuppressWarnings("unchecked")
                    Map<String, Object> bodyMap = json.readValue(body, Map.class);
                    payload = endpoints.ingestTelemetry(device, bodyMap, adminRequest);
                    break;
                case COMMAND:
                    IotOpenApiV1Controller.CommandRequest command = json.readValue(body, IotOpenApiV1Controller.CommandRequest.class);
                    if (command == null) throw new ServiceException("Missing command body", 400);
                    payload = endpoints.command(device, command, adminRequest);
                    break;
                default: throw new IllegalStateException("Unknown route");
            }
            status = 200;
            error = null;
        } catch (OpenApiGuard.Denied ex) {
            status = ex.status; error = ex.getMessage(); payload = Collections.singletonMap("error", error);
        } catch (ServiceException ex) {
            ResponseEntity<?> response = endpoints.businessError(ex);
            status = response.getStatusCodeValue(); error = "Request failed"; payload = response.getBody();
        } catch (java.io.IOException ex) {
            status = 400; error = "Invalid JSON"; payload = Collections.singletonMap("error", error);
        } catch (RuntimeException ex) {
            payload = Collections.singletonMap("error", error);
        } finally {
            adminRequest.removeAttribute(IotOpenApiAuthInterceptor.APP_ATTR);
            guard.finish(call, status, error);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("headers", headers); result.put("statusCode", status); result.put("response", payload);
        result.put("latencyMs", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - call.start));
        return result;
    }

    private static String decode(String value) { return UriUtils.decode(value, StandardCharsets.UTF_8); }
}
