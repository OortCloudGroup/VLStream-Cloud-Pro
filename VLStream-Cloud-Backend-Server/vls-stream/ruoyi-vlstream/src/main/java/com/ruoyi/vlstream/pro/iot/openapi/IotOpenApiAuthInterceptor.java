package com.ruoyi.vlstream.pro.iot.openapi;

import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;

@Component
@RequiredArgsConstructor
public class IotOpenApiAuthInterceptor implements HandlerInterceptor {
    private static final String CALL = IotOpenApiAuthInterceptor.class.getName();
    static final String APP_ATTR = IotOpenApiAuthInterceptor.class.getName() + ".APP";
    private final OpenApiGuard guard;

    public static IotOpenApiApp currentApp(HttpServletRequest request) {
        if (request == null) return null;
        Object val = request.getAttribute(APP_ATTR);
        return val instanceof IotOpenApiApp ? (IotOpenApiApp) val : null;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        OpenApiGuard.Call call = new OpenApiGuard.Call(request.getMethod(), path, request.getRemoteAddr(),
            request.getHeader(OpenApiSignature.KEY), request.getHeader(OpenApiSignature.NONCE));
        try {
            byte[] body = "GET".equals(request.getMethod()) ? OpenApiSignature.EMPTY :
                (byte[]) request.getAttribute(IotOpenApiBodyCachingFilter.BODY);
            guard.authorize(call, request.getHeader(OpenApiSignature.TIME), request.getHeader(OpenApiSignature.SIGN), body);
            request.setAttribute(CALL, call);
            request.setAttribute(APP_ATTR, call.app);
            return true;
        } catch (OpenApiGuard.Denied ex) {
            guard.finish(call, ex.status, ex.getMessage());
            response.setStatus(ex.status);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(JSONUtil.toJsonStr(Collections.singletonMap("error", ex.getMessage())));
            return false;
        } catch (RuntimeException ex) {
            guard.finish(call, 500, "Gateway failure");
            throw ex;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        int status = ex == null ? response.getStatus() : 500;
        guard.finish((OpenApiGuard.Call) request.getAttribute(CALL), status, status >= 400 ? "Request failed" : null);
    }
}
