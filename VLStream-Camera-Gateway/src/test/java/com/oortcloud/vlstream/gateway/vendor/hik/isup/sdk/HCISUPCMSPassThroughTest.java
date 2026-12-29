package com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk;

import com.oortcloud.vlstream.gateway.vendor.hik.isup.HikIsupAdapter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * ISUP ISAPI 透传：结构体与 HCISUPCMS.h 的 NET_EHOME_PTXML_PARAM 一致（x64 96 字节），请求行为“方法 + 空格 + /ISAPI 路径”
 */
class HCISUPCMSPassThroughTest {

    @Test
    void ptxmlParam_matchesHeaderLayout() {
        assertEquals(96, new HCISUPCMS.NET_EHOME_PTXML_PARAM().size());
    }

    @Test
    void requestLine_normalizesMethodAndRequiresIsapiPath() {
        assertEquals("GET /ISAPI/System/deviceInfo", HikIsupAdapter.requestLine("get", "/ISAPI/System/deviceInfo"));
        assertEquals("PUT /ISAPI/System/Network/EZVIZ", HikIsupAdapter.requestLine("PUT", "/ISAPI/System/Network/EZVIZ"));
        assertThrows(IllegalArgumentException.class, () -> HikIsupAdapter.requestLine("GET", "/SDK/whatever"));
        assertThrows(IllegalArgumentException.class, () -> HikIsupAdapter.requestLine("PATCH", "/ISAPI/System/deviceInfo"));
    }
}
