package com.ruoyi.framework.interceptor;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class GatewayRequestLogTest {
    @Test
    void skipsGatewayBodyForContextPathAndResolvedSpringRoute() {
        assertTrue(PlusWebInvokeTimeInterceptor.isSensitiveRequest("/api/vls/iot/gateways", null));
        assertTrue(PlusWebInvokeTimeInterceptor.isSensitiveRequest("/vls/iot/gateways/id/simulate", null));
        assertTrue(PlusWebInvokeTimeInterceptor.isSensitiveRequest("/vls/iot/%67ateways", "/vls/iot/gateways"));
        assertFalse(PlusWebInvokeTimeInterceptor.isSensitiveRequest("/ordinary", null));
    }
}
