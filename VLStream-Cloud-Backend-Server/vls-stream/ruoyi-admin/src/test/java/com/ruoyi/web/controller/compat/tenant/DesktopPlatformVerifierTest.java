package com.ruoyi.web.controller.compat.tenant;

import com.ruoyi.framework.config.properties.TokenProperties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
class DesktopPlatformVerifierTest {
    private static final String FLAG = "vlstream.cms.desktop";

    @Test void publicVerificationIsLimitedToSingleTenantDesktopAssistantOnTheOfficialEndpoint() {
        String previous = System.getProperty(FLAG);
        try {
            TokenProperties settings = new TokenProperties();
            settings.setTenantType("single");
            settings.setMultiTenantVerifyTokenAddress("https://workup.oortcloudsmart.com:2443/bus/apaas-sso/sso/v1/verifyToken");
            PlatformTenantClient client = new PlatformTenantClient(settings);
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/vls/assistant/access");
            request.addHeader("X-VLS-Assistant-Platform", "test-proof");
            System.clearProperty(FLAG);
            assertThrows(IllegalArgumentException.class, () -> client.resolveGatewayHeaders(request));
            System.setProperty(FLAG, "true");
            PlatformGatewayHeaders publicHeaders = client.resolveGatewayHeaders(request);
            assertNull(publicHeaders.getSecretKey());
            assertThrows(PlatformTenantCallException.class, () -> client.verifyToken("", publicHeaders));
            settings.setTenantType("multi");
            assertThrows(IllegalArgumentException.class, () -> client.resolveGatewayHeaders(request));
            settings.setTenantType("single");
            request.setRequestURI("/vls/compute");
            assertThrows(IllegalArgumentException.class, () -> client.resolveGatewayHeaders(request));
            request.setRequestURI("/vls/assistant/access");
            request.addHeader("appid", "explicit");
            assertThrows(IllegalArgumentException.class, () -> client.resolveGatewayHeaders(request));
            request.addHeader("secretkey", "configured");
            assertEquals("explicit", client.resolveGatewayHeaders(request).getAppId());
            request.removeHeader("appid");
            request.removeHeader("secretkey");
            settings.setMultiTenantVerifyTokenAddress("https://other.invalid/verify");
            assertThrows(IllegalArgumentException.class, () -> client.resolveGatewayHeaders(request));
            assertThrows(PlatformTenantCallException.class, () -> client.verifyToken("test-proof", publicHeaders));
        } finally {
            if (previous == null) System.clearProperty(FLAG);
            else System.setProperty(FLAG, previous);
        }
    }
}
