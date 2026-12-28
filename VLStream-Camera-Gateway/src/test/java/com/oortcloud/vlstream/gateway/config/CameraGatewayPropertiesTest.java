package com.oortcloud.vlstream.gateway.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * SS 需要在组件路径下创建 sqlite 库 PictrueStorageServer.db，默认放在可写的数据目录而不是只读的 SDK 目录
 */
class CameraGatewayPropertiesTest {

    @Test
    void ssDataDir_defaultsToWritableDataDirectory() {
        assertEquals("./data/ss", new CameraGatewayProperties().getIsup().getSsDataDir());
    }
}
