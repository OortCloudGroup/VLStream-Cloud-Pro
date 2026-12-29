package com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * SS 组件路径结构体与 HCISUPSS.h 一致：char sPath[MAX_PATH=260] + BYTE byRes[128]
 */
class HCISUPSSStructureTest {

    @Test
    void localSdkPath_matchesHeaderLayout() {
        HCISUPSS.NET_EHOME_SS_LOCAL_SDK_PATH path = new HCISUPSS.NET_EHOME_SS_LOCAL_SDK_PATH();
        assertEquals(388, path.size());
        assertEquals(1, HCISUPSS.INIT_CFG_SDK_PATH);
    }
}
