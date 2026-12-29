package com.oortcloud.vlstream.gateway.vendor.dahua;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.core.AiEventDispatcher;
import com.oortcloud.vlstream.gateway.core.DeviceSession;
import com.oortcloud.vlstream.gateway.core.media.PsRtpPusher;
import com.oortcloud.vlstream.gateway.model.AiEvent;
import com.oortcloud.vlstream.gateway.model.StandardEventType;
import com.sun.jna.Memory;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.io.InputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DahuaNetSdkLiveAndAdapterTest {

    @Test
    void verifiesLinux64JnaStructAbiAndAlignment() {
        // 1. 4-byte alignment override on NET_MSG_OBJECT, DH_MSG_OBJECT, NET_MSG_OBJECT_EX2, NET_GPS_INFO
        DahuaNetSdkLib.NET_MSG_OBJECT obj = new DahuaNetSdkLib.NET_MSG_OBJECT();
        assertEquals(4, obj.getNativeAlignment(long.class, 0L, false));
        assertEquals(4, new DahuaNetSdkLib.DH_MSG_OBJECT().getNativeAlignment(long.class, 0L, false));
        assertEquals(4, new DahuaNetSdkLib.NET_MSG_OBJECT_EX2().getNativeAlignment(long.class, 0L, false));
        assertEquals(4, new DahuaNetSdkLib.NET_GPS_INFO().getNativeAlignment(double.class, 0.0, false));

        // 2. DH_RECT (NativeLong * 4) vs NET_RECT (int * 4)
        assertEquals(4 * NativeLong.SIZE, new DahuaNetSdkLib.DH_RECT().size());
        assertEquals(16, new DahuaNetSdkLib.NET_RECT().size());

        // 3. NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY has byReserved[4] aligning pCapParam at offset 208
        DahuaNetSdkLib.NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY loginIn =
                new DahuaNetSdkLib.NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY();
        assertEquals(4, loginIn.fieldOffset("pCapParam") - loginIn.fieldOffset("byReserved"));
        assertEquals(208, loginIn.fieldOffset("pCapParam"));

        // 4. NET_CONFIG_OPENSSL_INFO exact 1024-byte layout
        DahuaNetSdkLib.NET_CONFIG_OPENSSL_INFO sslCfg = new DahuaNetSdkLib.NET_CONFIG_OPENSSL_INFO();
        assertEquals(1024, sslCfg.size());
        assertEquals(0, sslCfg.fieldOffset("szSsleay"));
        assertEquals(260, sslCfg.fieldOffset("szLibeay"));
        assertEquals(520, sslCfg.fieldOffset("bReserved"));

        // 5. PTZ_SPACE_UNIT exact 44-byte layout & DEV_EVENT_SMOKE_INFO stuSceneImage offset
        DahuaNetSdkLib.PTZ_SPACE_UNIT ptzUnit = new DahuaNetSdkLib.PTZ_SPACE_UNIT();
        assertEquals(44, ptzUnit.size());
        assertEquals(0, ptzUnit.fieldOffset("nPositionX"));
        assertEquals(4, ptzUnit.fieldOffset("nPositionY"));
        assertEquals(8, ptzUnit.fieldOffset("nZoom"));
        assertEquals(12, ptzUnit.fieldOffset("szReserve"));

        DahuaNetSdkLib.DEV_EVENT_SMOKE_INFO smokeInfo = new DahuaNetSdkLib.DEV_EVENT_SMOKE_INFO();
        assertEquals(44, smokeInfo.fieldOffset("bSceneImage") - smokeInfo.fieldOffset("stuPtzPosition"));
        assertEquals(smokeInfo.fieldOffset("bSceneImage") + 4, smokeInfo.fieldOffset("stuSceneImage"));

        // 6. NET_IMAGE_INFO_EX3 exact 1424-byte layout
        assertEquals(1424, new DahuaNetSdkLib.NET_IMAGE_INFO_EX3().size());
    }

    @Test
    void smokeEventExtractsSceneImageAfter44BytePtzSpaceUnit() {
        DahuaNetSdkLib.DEV_EVENT_SMOKE_INFO smoke = new DahuaNetSdkLib.DEV_EVENT_SMOKE_INFO();
        smoke.nChannelID = 0;
        smoke.bEventAction = 1;
        smoke.nEventID = 707;
        smoke.stuPtzPosition.nPositionX = 120;
        smoke.stuPtzPosition.nPositionY = -30;
        smoke.stuPtzPosition.nZoom = 8;
        smoke.bSceneImage = 1;
        smoke.stuSceneImage.nOffSet = 3;
        smoke.stuSceneImage.nLength = 5;
        smoke.write();

        byte[] buf = new byte[]{0x01, 0x02, 0x03, (byte) 0xFF, (byte) 0xD8, 0x55, (byte) 0xFF, (byte) 0xD9};
        Memory picMem = new Memory(buf.length);
        picMem.write(0, buf, 0, buf.length);

        DahuaRawAlarm raw = DahuaRawAlarm.copyFromNetSdk(
                DahuaNetSdkLib.EVENT_IVS_SMOKEDETECTION, smoke.getPointer(), picMem, buf.length, 5 * 1024 * 1024);
        assertEquals(707, raw.getEventId());
        assertArrayEquals(new byte[]{(byte) 0xFF, (byte) 0xD8, 0x55, (byte) 0xFF, (byte) 0xD9}, raw.getPictureBytes());
    }

    @Test
    void adapterConfiguresOpenSslBeforeInitAndHandlesActiveRegistrationAndAlarms() throws Exception {
        CameraGatewayProperties props = new CameraGatewayProperties();
        props.getDahua().setMode("real");
        props.getDahua().setLibDir("/opt/dahua-lib");
        props.getDahua().setRegisterPort(9500);
        props.getDahua().setDefaultUsername("admin");
        props.getDahua().setDefaultPassword("test-pass");
        props.getDahua().setLiveEnabled(false);

        DahuaNetSdkLib mockSdk = mock(DahuaNetSdkLib.class);
        when(mockSdk.CLIENT_SetSDKLocalCfg(anyInt(), any())).thenReturn(true);
        when(mockSdk.CLIENT_Init(any(), any())).thenReturn(true);
        when(mockSdk.CLIENT_ListenServer(eq("0.0.0.0"), eq(9500), anyInt(), any(), any()))
                .thenReturn(new DahuaNetSdkLib.LLong(1001L));

        // 模拟 64 位非 32-bit 安全范围的登录句柄（验证不截断为 Integer）
        long bigLoginHandle = 0x1_2345_6789L;
        when(mockSdk.CLIENT_LoginWithHighLevelSecurity(any(), any())).thenAnswer(inv -> {
            DahuaNetSdkLib.NET_IN_LOGIN_WITH_HIGHLEVEL_SECURITY in = inv.getArgument(0);
            DahuaNetSdkLib.NET_OUT_LOGIN_WITH_HIGHLEVEL_SECURITY out = inv.getArgument(1);
            assertEquals(DahuaNetSdkLib.EM_LOGIN_SPEC_CAP_SERVER_CONN, in.emSpecCap);
            assertNotNull(in.pCapParam);
            assertEquals("DH-CAM-99", in.pCapParam.getString(0, StandardCharsets.UTF_8.name()));
            DahuaNetSdkLib.put(out.stuDeviceInfo.sSerialNumber, "SN-DH-CAM-99");
            out.write();
            return new DahuaNetSdkLib.LLong(bigLoginHandle);
        });
        when(mockSdk.CLIENT_RealLoadPictureEx(
                argThat(l -> l != null && l.longValue() == bigLoginHandle),
                eq(-1), eq(DahuaNetSdkLib.EVENT_IVS_ALL), eq(1), any(), any(), any()))
                .thenReturn(new DahuaNetSdkLib.LLong(88001L));
        when(mockSdk.CLIENT_StartListenEx(argThat(l -> l != null && l.longValue() == bigLoginHandle)))
                .thenReturn(true);

        AiEventDispatcher dispatcher = mock(AiEventDispatcher.class);
        DahuaNetSdkAdapter adapter = new DahuaNetSdkAdapter(props, mockSdk);
        assertTrue(adapter.enabled());
        adapter.start(dispatcher);

        // 验证 CLIENT_SetSDKLocalCfg(0/1/2) 严格在 CLIENT_Init 之前调用
        InOrder inOrder = inOrder(mockSdk);
        inOrder.verify(mockSdk).CLIENT_SetSDKLocalCfg(eq(DahuaNetSdkLib.NET_SDK_LOCAL_CFG_TYPE_OPENSSL), any());
        inOrder.verify(mockSdk).CLIENT_SetSDKLocalCfg(eq(DahuaNetSdkLib.NET_SDK_LOCAL_CFG_TYPE_STREAMCONVERTOR), any());
        inOrder.verify(mockSdk).CLIENT_SetSDKLocalCfg(eq(DahuaNetSdkLib.NET_SDK_LOCAL_CFG_TYPE_AVNETSDK), any());
        inOrder.verify(mockSdk).CLIENT_Init(any(), isNull());
        inOrder.verify(mockSdk).CLIENT_ListenServer(eq("0.0.0.0"), eq(9500), anyInt(), any(), isNull());

        // lCommand=2 不崩溃，返回 0
        assertEquals(0, adapter.getServiceCallback().invoke(
                new DahuaNetSdkLib.LLong(1001L), "10.0.0.5", 37777,
                DahuaNetSdkLib.NET_DEV_AUTOREGISTER_RETURN, Pointer.NULL, 0, Pointer.NULL));

        // lCommand=1 触发异步登录与全量订阅，并上报 DEVICE_ONLINE
        byte[] snBytes = "DH-CAM-99\0".getBytes(StandardCharsets.UTF_8);
        Memory snMem = new Memory(snBytes.length);
        snMem.write(0, snBytes, 0, snBytes.length);
        assertEquals(1, adapter.getServiceCallback().invoke(
                new DahuaNetSdkLib.LLong(1001L), "10.0.0.5", 37777,
                DahuaNetSdkLib.NET_DVR_SERIAL_RETURN, snMem, snBytes.length, Pointer.NULL));

        long deadline = System.currentTimeMillis() + 3000;
        while (!adapter.ownsDevice("DH-CAM-99") && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertTrue(adapter.ownsDevice("DH-CAM-99"));
        assertEquals(bigLoginHandle, adapter.resolveLoginHandle("DH-CAM-99"));

        // HTTP 设备心跳不会声明 NetSDK ownsDevice
        adapter.touchHttpDevice("CH0A440PHAFD73F", "CH0A440PHAFD73F", "10.0.0.8");
        assertFalse(adapter.ownsDevice("CH0A440PHAFD73F"));
        assertEquals(2, adapter.onlineDevices().size());

        // 模拟 fAnalyzerDataCallBack 投递垃圾满溢事件到 dahua-alarm-worker
        DahuaNetSdkLib.DEV_EVENT_DUSTBIN_OVER_FLOW_INFO info = new DahuaNetSdkLib.DEV_EVENT_DUSTBIN_OVER_FLOW_INFO();
        info.nChannelID = 0;
        info.nAction = 1;
        info.nObjectNum = 1;
        info.stuObjects[0].nConfidence = 255;
        info.stuObjects[0].BoundingBox.left = new NativeLong(1000);
        info.stuObjects[0].BoundingBox.top = new NativeLong(1000);
        info.stuObjects[0].BoundingBox.right = new NativeLong(3000);
        info.stuObjects[0].BoundingBox.bottom = new NativeLong(3000);
        info.write();

        byte[] jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, 0x05, 0x06, (byte) 0xFF, (byte) 0xD9};
        Memory picMem = new Memory(jpeg.length);
        picMem.write(0, jpeg, 0, jpeg.length);
        adapter.getAnalyzerCallback().invoke(
                new DahuaNetSdkLib.LLong(88001L), DahuaNetSdkLib.EVENT_IVS_DUSTBIN_OVER_FLOW,
                info.getPointer(), picMem, jpeg.length, Pointer.NULL, 2, Pointer.NULL);

        ArgumentCaptor<AiEvent> captor = ArgumentCaptor.forClass(AiEvent.class);
        verify(dispatcher, timeout(3000).atLeast(2)).submit(captor.capture());
        List<AiEvent> emitted = captor.getAllValues();
        assertTrue(emitted.stream().anyMatch(e -> StandardEventType.DEVICE_ONLINE.equals(e.getEventType())));
        assertTrue(emitted.stream().anyMatch(e -> StandardEventType.GARBAGE_OVERFLOW.equals(e.getEventType())));

        // 断线回调触发 DEVICE_OFFLINE
        adapter.getDisConnectCallback().invoke(new DahuaNetSdkLib.LLong(bigLoginHandle), "10.0.0.5", 37777, Pointer.NULL);
        assertFalse(adapter.ownsDevice("DH-CAM-99"));
        verify(dispatcher, timeout(1000).atLeast(3)).submit(captor.capture());
        assertTrue(captor.getAllValues().stream().anyMatch(e -> StandardEventType.DEVICE_OFFLINE.equals(e.getEventType())));

        adapter.stop();
        verify(mockSdk).CLIENT_StopListenServer(argThat(l -> l != null && l.longValue() == 1001L));
        verify(mockSdk).CLIENT_Cleanup();
    }

    @Test
    void liveFiltersDwDataType1001UsesCorrectRTypeAndReapsIdle() throws Exception {
        try (ServerSocket zlmMock = new ServerSocket(0)) {
            int port = zlmMock.getLocalPort();
            CountDownLatch receivedLatch = new CountDownLatch(1);
            byte[] captured = new byte[64];
            int[] capturedLen = new int[1];
            Thread serverThread = new Thread(() -> {
                try (Socket client = zlmMock.accept();
                     InputStream is = client.getInputStream()) {
                    capturedLen[0] = is.read(captured);
                    receivedLatch.countDown();
                } catch (Exception ignored) {
                }
            });
            serverThread.setDaemon(true);
            serverThread.start();

            CameraGatewayProperties.Dahua cfg = new CameraGatewayProperties.Dahua();
            cfg.setZlmRtpHost("127.0.0.1");
            cfg.setZlmRtpPort(port);
            cfg.setLiveStreamType(1); // 辅码流 -> rType=3
            cfg.setLiveIdleSeconds(0);

            DahuaNetSdkLib mockSdk = mock(DahuaNetSdkLib.class);
            when(mockSdk.CLIENT_RealPlayByDataType(any(), any(), any(), eq(3000))).thenAnswer(inv -> {
                DahuaNetSdkLib.NET_IN_REALPLAY_BY_DATA_TYPE in = inv.getArgument(1);
                assertEquals(DahuaNetSdkLib.EM_REAL_DATA_TYPE_GBPS, in.emDataType);
                assertEquals(DahuaNetSdkLib.NET_RType_Realplay_1, in.rType);
                assertNull(in.hWnd);
                assertNotNull(in.cbRealDataEx);
                return new DahuaNetSdkLib.LLong(55001L);
            });
            when(mockSdk.CLIENT_StopRealPlayEx(any())).thenReturn(true);

            DahuaNetSdkLive live = new DahuaNetSdkLive(mockSdk, cfg, id -> "DH-LIVE-1".equals(id) ? 777L : null);
            Map<String, Object> resp = live.open("DH-LIVE-1");
            assertEquals("DH-LIVE-1", resp.get("deviceId"));
            assertEquals("rtp", resp.get("app"));
            assertEquals(PsRtpPusher.streamId(("DH-LIVE-1".hashCode() & 0x7fffffff) | 0x20000000), resp.get("stream"));

            // dwDataType == 0 (私有码流) 必须被忽略
            byte[] psBytes = new byte[]{0x00, 0x00, 0x01, (byte) 0xBA, 0x44, 0x00};
            Memory psMem = new Memory(psBytes.length);
            psMem.write(0, psBytes, 0, psBytes.length);
            live.onRealData(new DahuaNetSdkLib.LLong(55001L), 0, psMem, psBytes.length, new DahuaNetSdkLib.LLong(0L), Pointer.NULL);

            // dwDataType == 1001 (GBPS) 推送 RFC4571 RTP 包至 ZLM
            live.onRealData(new DahuaNetSdkLib.LLong(55001L), DahuaNetSdkLib.GBPS_CALLBACK_DATA_TYPE,
                    psMem, psBytes.length, new DahuaNetSdkLib.LLong(0L), Pointer.NULL);

            assertTrue(receivedLatch.await(3, TimeUnit.SECONDS));
            // 2 字节 RFC4571 长度 + 12 字节 RTP 头 + 6 字节 PS 载荷 = 20 字节
            assertEquals(20, capturedLen[0]);
            assertEquals(18, ((captured[0] & 0xff) << 8) | (captured[1] & 0xff));
            assertEquals(96, captured[3] & 0x7f);

            // 空闲超时清理
            Thread.sleep(20);
            live.reapIdle();
            verify(mockSdk).CLIENT_StopRealPlayEx(argThat(l -> l != null && l.longValue() == 55001L));
            live.shutdown();
        }
    }

    @Test
    void openLiveCanonicalizesDeviceCodeMappingStopsActiveStreamOnReregisterAndRestoresOnReconnect() throws Exception {
        try (ServerSocket zlmMock = new ServerSocket(0)) {
            int zlmPort = zlmMock.getLocalPort();
            CameraGatewayProperties props = new CameraGatewayProperties();
            props.getDahua().setMode("real");
            props.getDahua().setLibDir("/opt/dahua-lib");
            props.getDahua().setRegisterPort(9500);
            props.getDahua().setLiveEnabled(true);
            props.getDahua().setZlmRtpHost("127.0.0.1");
            props.getDahua().setZlmRtpPort(zlmPort);
            props.getDahua().setLiveIdleSeconds(300);
            props.getDahua().getDeviceCodeMapping().put("DH-MAP-1", "DEV_CODE_001");

            DahuaNetSdkLib mockSdk = mock(DahuaNetSdkLib.class);
            when(mockSdk.CLIENT_SetSDKLocalCfg(anyInt(), any())).thenReturn(true);
            when(mockSdk.CLIENT_Init(any(), any())).thenReturn(true);
            when(mockSdk.CLIENT_ListenServer(anyString(), anyInt(), anyInt(), any(), any()))
                    .thenReturn(new DahuaNetSdkLib.LLong(1001L));
            when(mockSdk.CLIENT_StopRealPlayEx(any())).thenReturn(true);
            when(mockSdk.CLIENT_Logout(any())).thenReturn(true);
            when(mockSdk.CLIENT_StopListen(any())).thenReturn(true);
            when(mockSdk.CLIENT_StopLoadPic(any())).thenReturn(true);
            when(mockSdk.CLIENT_StartListenEx(any())).thenReturn(true);

            AtomicLong nextLogin = new AtomicLong(200L);
            AtomicLong nextAnalyzer = new AtomicLong(300L);
            AtomicLong nextRealPlay = new AtomicLong(400L);
            when(mockSdk.CLIENT_LoginWithHighLevelSecurity(any(), any()))
                    .thenAnswer(inv -> new DahuaNetSdkLib.LLong(nextLogin.incrementAndGet()));
            when(mockSdk.CLIENT_RealLoadPictureEx(any(), anyInt(), anyInt(), anyInt(), any(), any(), any()))
                    .thenAnswer(inv -> new DahuaNetSdkLib.LLong(nextAnalyzer.incrementAndGet()));
            when(mockSdk.CLIENT_RealPlayByDataType(any(), any(), any(), anyInt()))
                    .thenAnswer(inv -> new DahuaNetSdkLib.LLong(nextRealPlay.incrementAndGet()));

            AiEventDispatcher dispatcher = mock(AiEventDispatcher.class);
            DahuaNetSdkAdapter adapter = new DahuaNetSdkAdapter(props, mockSdk);
            adapter.start(dispatcher);

            // 1. 首次主动注册登录
            adapter.loginAndSubscribe("DH-MAP-1", "10.0.0.10", 37777);
            assertTrue(adapter.ownsDevice("DH-MAP-1"));
            assertTrue(adapter.ownsDevice("DEV_CODE_001"));

            // 通过 deviceCodeMapping 和原始 deviceId 分别 openLive，必须复用同一条流（只调用 1 次 RealPlay）
            Map<String, Object> liveByCode = adapter.openLive("DEV_CODE_001");
            Map<String, Object> liveById = adapter.openLive("DH-MAP-1");
            assertEquals(liveByCode.get("sessionId"), liveById.get("sessionId"));
            assertEquals("DH-MAP-1", liveByCode.get("deviceId"));
            verify(mockSdk, times(1)).CLIENT_RealPlayByDataType(any(), any(), any(), anyInt());

            // 2. 未触发 onDisConnect 直接重新注册（loginAndSubscribe）：必须先停掉旧流，再 Logout 旧句柄
            adapter.loginAndSubscribe("DH-MAP-1", "10.0.0.10", 37777);
            InOrder order = inOrder(mockSdk);
            order.verify(mockSdk).CLIENT_StopRealPlayEx(argThat(l -> l != null && l.longValue() == 401L));
            order.verify(mockSdk).CLIENT_Logout(argThat(l -> l != null && l.longValue() == 201L));

            Map<String, Object> liveAfterRereg = adapter.openLive("DEV_CODE_001");
            assertEquals(402L, liveAfterRereg.get("sessionId"));
            verify(mockSdk, times(2)).CLIENT_RealPlayByDataType(any(), any(), any(), anyInt());

            // 3. onDisConnect 停掉流且 ownsDevice=false，但保留 byLoginHandle；随后 onHaveReConnect 恢复在线与 ownsDevice
            adapter.onDisConnect(new DahuaNetSdkLib.LLong(202L), "10.0.0.10", 37777, Pointer.NULL);
            verify(mockSdk, times(1)).CLIENT_StopRealPlayEx(argThat(l -> l != null && l.longValue() == 402L));
            assertFalse(adapter.ownsDevice("DH-MAP-1"));
            assertFalse(adapter.ownsDevice("DEV_CODE_001"));
            assertEquals(0, adapter.onlineDevices().size());

            adapter.onHaveReConnect(new DahuaNetSdkLib.LLong(202L), "10.0.0.11", 37778, Pointer.NULL);
            assertTrue(adapter.ownsDevice("DH-MAP-1"));
            assertTrue(adapter.ownsDevice("DEV_CODE_001"));
            Collection<DeviceSession> online = adapter.onlineDevices();
            assertEquals(1, online.size());
            assertEquals("10.0.0.11", online.iterator().next().getIp());

            // 断线重连后 DEVICE_ONLINE 再次发出，且能正常开新流
            ArgumentCaptor<AiEvent> captor = ArgumentCaptor.forClass(AiEvent.class);
            verify(dispatcher, atLeast(4)).submit(captor.capture());
            long onlineEvents = captor.getAllValues().stream()
                    .filter(e -> StandardEventType.DEVICE_ONLINE.equals(e.getEventType()))
                    .count();
            assertTrue(onlineEvents >= 3);

            Map<String, Object> liveAfterReconnect = adapter.openLive("DEV_CODE_001");
            assertEquals(403L, liveAfterReconnect.get("sessionId"));

            adapter.stop();
        }
    }

    @Test
    void reapIdleSkipsSessionRefreshedInsideIdleWindow() {
        CameraGatewayProperties.Dahua cfg = new CameraGatewayProperties.Dahua();
        cfg.setZlmRtpHost("127.0.0.1");
        cfg.setZlmRtpPort(10000);
        cfg.setLiveIdleSeconds(10);

        DahuaNetSdkLib mockSdk = mock(DahuaNetSdkLib.class);
        when(mockSdk.CLIENT_RealPlayByDataType(any(), any(), any(), eq(3000)))
                .thenReturn(new DahuaNetSdkLib.LLong(66001L));
        when(mockSdk.CLIENT_StopRealPlayEx(any())).thenReturn(true);

        DahuaNetSdkLive live = new DahuaNetSdkLive(mockSdk, cfg, id -> 888L);
        live.open("DH-KEEP-ALIVE");
        live.reapIdle();
        verify(mockSdk, never()).CLIENT_StopRealPlayEx(any());
        live.shutdown();
    }

    @Test
    void concurrentLoginAndSubscribeForSameDeviceLeavesSingleActiveHandle() throws Exception {
        CameraGatewayProperties props = new CameraGatewayProperties();
        props.getDahua().setMode("real");
        props.getDahua().setLibDir("/opt/dahua-lib");
        props.getDahua().setRegisterPort(9500);
        props.getDahua().setLiveEnabled(false);

        DahuaNetSdkLib mockSdk = mock(DahuaNetSdkLib.class);
        when(mockSdk.CLIENT_SetSDKLocalCfg(anyInt(), any())).thenReturn(true);
        when(mockSdk.CLIENT_Init(any(), any())).thenReturn(true);
        when(mockSdk.CLIENT_ListenServer(anyString(), anyInt(), anyInt(), any(), any()))
                .thenReturn(new DahuaNetSdkLib.LLong(1001L));
        when(mockSdk.CLIENT_StartListenEx(any())).thenReturn(true);
        when(mockSdk.CLIENT_StopListen(any())).thenReturn(true);

        Set<Long> activeLogins = ConcurrentHashMap.newKeySet();
        Set<Long> activeAnalyzers = ConcurrentHashMap.newKeySet();
        AtomicLong nextLogin = new AtomicLong(100L);
        AtomicLong nextAnalyzer = new AtomicLong(500L);

        when(mockSdk.CLIENT_LoginWithHighLevelSecurity(any(), any())).thenAnswer(inv -> {
            Thread.sleep(5);
            long h = nextLogin.incrementAndGet();
            activeLogins.add(h);
            return new DahuaNetSdkLib.LLong(h);
        });
        when(mockSdk.CLIENT_RealLoadPictureEx(any(), anyInt(), anyInt(), anyInt(), any(), any(), any()))
                .thenAnswer(inv -> {
                    long h = nextAnalyzer.incrementAndGet();
                    activeAnalyzers.add(h);
                    return new DahuaNetSdkLib.LLong(h);
                });
        when(mockSdk.CLIENT_Logout(any())).thenAnswer(inv -> {
            DahuaNetSdkLib.LLong l = inv.getArgument(0);
            if (l != null) {
                activeLogins.remove(l.longValue());
            }
            return true;
        });
        when(mockSdk.CLIENT_StopLoadPic(any())).thenAnswer(inv -> {
            DahuaNetSdkLib.LLong l = inv.getArgument(0);
            if (l != null) {
                activeAnalyzers.remove(l.longValue());
            }
            return true;
        });

        AiEventDispatcher dispatcher = mock(AiEventDispatcher.class);
        DahuaNetSdkAdapter adapter = new DahuaNetSdkAdapter(props, mockSdk);
        adapter.start(dispatcher);

        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (int round = 0; round < 5; round++) {
                CyclicBarrier barrier = new CyclicBarrier(threads);
                List<Future<?>> futures = new ArrayList<>();
                for (int t = 0; t < threads; t++) {
                    final int idx = t;
                    futures.add(pool.submit(() -> {
                        barrier.await(3, TimeUnit.SECONDS);
                        adapter.loginAndSubscribe("DH-RACE", "10.0.0." + (10 + idx), 37777);
                        return null;
                    }));
                }
                for (Future<?> f : futures) {
                    f.get(5, TimeUnit.SECONDS);
                }
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, adapter.getNetSdkSessions().size());
        assertEquals(1, adapter.getByLoginHandle().size());
        assertEquals(1, adapter.getByAnalyzerHandle().size());
        assertEquals(1, activeLogins.size());
        assertEquals(1, activeAnalyzers.size());
        assertEquals(adapter.resolveLoginHandle("DH-RACE"), activeLogins.iterator().next());

        adapter.stop();
        assertTrue(activeLogins.isEmpty(), () -> "activeLogins=" + activeLogins + ", activeAnalyzers=" + activeAnalyzers);
        assertTrue(activeAnalyzers.isEmpty(), () -> "activeAnalyzers=" + activeAnalyzers);
    }

    @Test
    void loginAndSubscribeRacingWithStopLogsOutNewHandleWithoutLeakingSession() throws Exception {
        CameraGatewayProperties props = new CameraGatewayProperties();
        props.getDahua().setMode("real");
        props.getDahua().setLibDir("/opt/dahua-lib");
        props.getDahua().setRegisterPort(9500);
        props.getDahua().setLiveEnabled(false);

        DahuaNetSdkLib mockSdk = mock(DahuaNetSdkLib.class);
        when(mockSdk.CLIENT_SetSDKLocalCfg(anyInt(), any())).thenReturn(true);
        when(mockSdk.CLIENT_Init(any(), any())).thenReturn(true);
        when(mockSdk.CLIENT_ListenServer(anyString(), anyInt(), anyInt(), any(), any()))
                .thenReturn(new DahuaNetSdkLib.LLong(1001L));
        when(mockSdk.CLIENT_StartListenEx(any())).thenReturn(true);
        when(mockSdk.CLIENT_StopListen(any())).thenReturn(true);

        Set<Long> activeLogins = ConcurrentHashMap.newKeySet();
        Set<Long> activeAnalyzers = ConcurrentHashMap.newKeySet();
        when(mockSdk.CLIENT_Logout(any())).thenAnswer(inv -> {
            DahuaNetSdkLib.LLong l = inv.getArgument(0);
            if (l != null) {
                activeLogins.remove(l.longValue());
            }
            return true;
        });
        when(mockSdk.CLIENT_StopLoadPic(any())).thenAnswer(inv -> {
            DahuaNetSdkLib.LLong l = inv.getArgument(0);
            if (l != null) {
                activeAnalyzers.remove(l.longValue());
            }
            return true;
        });

        AiEventDispatcher dispatcher = mock(AiEventDispatcher.class);

        // Case A: stop() completes while CLIENT_LoginWithHighLevelSecurity is blocking
        CountDownLatch loginEntered = new CountDownLatch(1);
        CountDownLatch releaseLogin = new CountDownLatch(1);
        when(mockSdk.CLIENT_LoginWithHighLevelSecurity(any(), any())).thenAnswer(inv -> {
            loginEntered.countDown();
            assertTrue(releaseLogin.await(3, TimeUnit.SECONDS));
            activeLogins.add(901L);
            return new DahuaNetSdkLib.LLong(901L);
        });

        DahuaNetSdkAdapter adapterA = new DahuaNetSdkAdapter(props, mockSdk);
        adapterA.start(dispatcher);
        Thread tA = new Thread(() -> adapterA.loginAndSubscribe("DH-STOP-A", "10.0.0.20", 37777));
        tA.start();
        assertTrue(loginEntered.await(3, TimeUnit.SECONDS));
        adapterA.stop();
        releaseLogin.countDown();
        tA.join(3000);
        assertFalse(tA.isAlive());

        assertTrue(activeLogins.isEmpty(), () -> "activeLogins=" + activeLogins + ", activeAnalyzers=" + activeAnalyzers);
        assertTrue(activeAnalyzers.isEmpty(), () -> "activeAnalyzers=" + activeAnalyzers);
        assertTrue(adapterA.getNetSdkSessions().isEmpty());
        assertTrue(adapterA.getByLoginHandle().isEmpty());
        assertTrue(adapterA.getByAnalyzerHandle().isEmpty());
        assertFalse(adapterA.ownsDevice("DH-STOP-A"));
        verify(mockSdk, never()).CLIENT_RealLoadPictureEx(any(), anyInt(), anyInt(), anyInt(), any(), any(), any());

        // Case B: stop() completes while CLIENT_RealLoadPictureEx is blocking after login
        doAnswer(inv -> {
            activeLogins.add(902L);
            return new DahuaNetSdkLib.LLong(902L);
        }).when(mockSdk).CLIENT_LoginWithHighLevelSecurity(any(), any());
        CountDownLatch subscribeEntered = new CountDownLatch(1);
        CountDownLatch releaseSubscribe = new CountDownLatch(1);
        when(mockSdk.CLIENT_RealLoadPictureEx(any(), anyInt(), anyInt(), anyInt(), any(), any(), any()))
                .thenAnswer(inv -> {
                    subscribeEntered.countDown();
                    assertTrue(releaseSubscribe.await(3, TimeUnit.SECONDS));
                    activeAnalyzers.add(952L);
                    return new DahuaNetSdkLib.LLong(952L);
                });

        DahuaNetSdkAdapter adapterB = new DahuaNetSdkAdapter(props, mockSdk);
        adapterB.start(dispatcher);
        Thread tB = new Thread(() -> adapterB.loginAndSubscribe("DH-STOP-B", "10.0.0.21", 37777));
        tB.start();
        assertTrue(subscribeEntered.await(3, TimeUnit.SECONDS));
        adapterB.stop();
        releaseSubscribe.countDown();
        tB.join(3000);
        assertFalse(tB.isAlive());

        assertTrue(activeLogins.isEmpty(), () -> "activeLogins=" + activeLogins + ", activeAnalyzers=" + activeAnalyzers);
        assertTrue(activeAnalyzers.isEmpty(), () -> "activeAnalyzers=" + activeAnalyzers);
        assertTrue(adapterB.getNetSdkSessions().isEmpty());
        assertTrue(adapterB.getByLoginHandle().isEmpty());
        assertTrue(adapterB.getByAnalyzerHandle().isEmpty());
        assertFalse(adapterB.ownsDevice("DH-STOP-B"));
    }

    @Test
    void concurrentOnDisConnectAndOnHaveReConnectMaintainOnlineOwnershipInvariant() throws Exception {
        CameraGatewayProperties props = new CameraGatewayProperties();
        props.getDahua().setMode("real");
        props.getDahua().setLibDir("/opt/dahua-lib");
        props.getDahua().setRegisterPort(9500);
        props.getDahua().setLiveEnabled(false);

        DahuaNetSdkLib mockSdk = mock(DahuaNetSdkLib.class);
        when(mockSdk.CLIENT_SetSDKLocalCfg(anyInt(), any())).thenReturn(true);
        when(mockSdk.CLIENT_Init(any(), any())).thenReturn(true);
        when(mockSdk.CLIENT_ListenServer(anyString(), anyInt(), anyInt(), any(), any()))
                .thenReturn(new DahuaNetSdkLib.LLong(1001L));
        when(mockSdk.CLIENT_LoginWithHighLevelSecurity(any(), any()))
                .thenReturn(new DahuaNetSdkLib.LLong(201L));
        when(mockSdk.CLIENT_RealLoadPictureEx(any(), anyInt(), anyInt(), anyInt(), any(), any(), any()))
                .thenReturn(new DahuaNetSdkLib.LLong(301L));
        when(mockSdk.CLIENT_StartListenEx(any())).thenReturn(true);

        AiEventDispatcher dispatcher = mock(AiEventDispatcher.class);
        DahuaNetSdkAdapter adapter = new DahuaNetSdkAdapter(props, mockSdk);
        adapter.start(dispatcher);

        adapter.loginAndSubscribe("DH-FLAP", "10.0.0.30", 37777);
        DahuaNetSdkAdapter.NetSdkSession ns = adapter.getByLoginHandle().get(201L);
        assertNotNull(ns);

        int mismatches = 0;
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            DahuaNetSdkLib.LLong handle = new DahuaNetSdkLib.LLong(201L);
            for (int i = 0; i < 500; i++) {
                CyclicBarrier barrier = new CyclicBarrier(2);
                Future<?> f1 = pool.submit(() -> {
                    barrier.await(3, TimeUnit.SECONDS);
                    adapter.onDisConnect(handle, "10.0.0.30", 37777, Pointer.NULL);
                    return null;
                });
                Future<?> f2 = pool.submit(() -> {
                    barrier.await(3, TimeUnit.SECONDS);
                    adapter.onHaveReConnect(handle, "10.0.0.31", 37778, Pointer.NULL);
                    return null;
                });
                f1.get(5, TimeUnit.SECONDS);
                f2.get(5, TimeUnit.SECONDS);
                boolean owns = adapter.ownsDevice("DH-FLAP");
                boolean analyzerMapped = adapter.getByAnalyzerHandle().containsKey(301L);
                if (ns.online != owns || ns.online != analyzerMapped) {
                    mismatches++;
                }
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(0, mismatches);

        adapter.stop();
    }

    @Test
    void openLiveRacingWithStopNeverLeaksLiveSessionOrOpensAfterShutdown() throws Exception {
        CameraGatewayProperties.Dahua directCfg = new CameraGatewayProperties.Dahua();
        directCfg.setZlmRtpHost("127.0.0.1");
        directCfg.setZlmRtpPort(10000);
        DahuaNetSdkLib directMock = mock(DahuaNetSdkLib.class);
        DahuaNetSdkLive directLive = new DahuaNetSdkLive(directMock, directCfg, id -> 777L);
        directLive.shutdown();
        assertThrows(IllegalStateException.class, () -> directLive.open("DH-CLOSED"));
        verify(directMock, never()).CLIENT_RealPlayByDataType(any(), any(), any(), anyInt());
        assertEquals(0, directLive.activeSessionCount());

        try (ServerSocket zlmMock = new ServerSocket(0)) {
            int zlmPort = zlmMock.getLocalPort();
            Thread acceptLoop = new Thread(() -> {
                while (!zlmMock.isClosed()) {
                    try (Socket ignored = zlmMock.accept()) {
                        // accept and close
                    } catch (Exception ignored) {
                        break;
                    }
                }
            });
            acceptLoop.setDaemon(true);
            acceptLoop.start();

            CameraGatewayProperties props = new CameraGatewayProperties();
            props.getDahua().setMode("real");
            props.getDahua().setLibDir("/opt/dahua-lib");
            props.getDahua().setRegisterPort(9500);
            props.getDahua().setLiveEnabled(true);
            props.getDahua().setZlmRtpHost("127.0.0.1");
            props.getDahua().setZlmRtpPort(zlmPort);
            props.getDahua().setLiveIdleSeconds(300);

            DahuaNetSdkLib mockSdk = mock(DahuaNetSdkLib.class);
            when(mockSdk.CLIENT_SetSDKLocalCfg(anyInt(), any())).thenReturn(true);
            when(mockSdk.CLIENT_Init(any(), any())).thenReturn(true);
            when(mockSdk.CLIENT_ListenServer(anyString(), anyInt(), anyInt(), any(), any()))
                    .thenReturn(new DahuaNetSdkLib.LLong(1001L));
            when(mockSdk.CLIENT_LoginWithHighLevelSecurity(any(), any()))
                    .thenReturn(new DahuaNetSdkLib.LLong(201L));
            when(mockSdk.CLIENT_RealLoadPictureEx(any(), anyInt(), anyInt(), anyInt(), any(), any(), any()))
                    .thenReturn(new DahuaNetSdkLib.LLong(301L));
            when(mockSdk.CLIENT_StartListenEx(any())).thenReturn(true);
            when(mockSdk.CLIENT_StopListen(any())).thenReturn(true);
            when(mockSdk.CLIENT_Logout(any())).thenReturn(true);
            when(mockSdk.CLIENT_StopLoadPic(any())).thenReturn(true);

            Set<Long> activeRealPlays = ConcurrentHashMap.newKeySet();
            AtomicLong nextRealPlay = new AtomicLong(800L);
            when(mockSdk.CLIENT_RealPlayByDataType(any(), any(), any(), anyInt())).thenAnswer(inv -> {
                long h = nextRealPlay.incrementAndGet();
                activeRealPlays.add(h);
                return new DahuaNetSdkLib.LLong(h);
            });
            when(mockSdk.CLIENT_StopRealPlayEx(any())).thenAnswer(inv -> {
                DahuaNetSdkLib.LLong l = inv.getArgument(0);
                if (l != null) {
                    activeRealPlays.remove(l.longValue());
                }
                return true;
            });

            AiEventDispatcher dispatcher = mock(AiEventDispatcher.class);
            DahuaNetSdkAdapter adapter = new DahuaNetSdkAdapter(props, mockSdk);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                for (int round = 0; round < 50; round++) {
                    adapter.start(dispatcher);
                    adapter.loginAndSubscribe("DH-LIVE-STOP", "10.0.0.40", 37777);
                    DahuaNetSdkLive liveRef = adapter.getLive();
                    assertNotNull(liveRef);

                    CyclicBarrier barrier = new CyclicBarrier(2);
                    Future<?> fOpen = pool.submit(() -> {
                        barrier.await(3, TimeUnit.SECONDS);
                        try {
                            adapter.openLive("DH-LIVE-STOP");
                        } catch (IllegalStateException | IllegalArgumentException expected) {
                            // Expected when stop() wins before openLive()
                        }
                        return null;
                    });
                    Future<?> fStop = pool.submit(() -> {
                        barrier.await(3, TimeUnit.SECONDS);
                        adapter.stop();
                        return null;
                    });
                    fOpen.get(5, TimeUnit.SECONDS);
                    fStop.get(5, TimeUnit.SECONDS);

                    assertTrue(activeRealPlays.isEmpty(),
                            () -> "Leaked realHandles=" + activeRealPlays);
                    assertEquals(0, liveRef.activeSessionCount());
                    assertFalse(adapter.ownsDevice("DH-LIVE-STOP"));
                    assertThrows(IllegalStateException.class, () -> liveRef.open("DH-LIVE-STOP"));
                }
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test
    void loginAndSubscribeBlockedDuringStopAndRestartWithSameSdkNeverExposesEpoch1Handles() throws Exception {
        CameraGatewayProperties props = new CameraGatewayProperties();
        props.getDahua().setMode("real");
        props.getDahua().setLibDir("/opt/dahua-lib");
        props.getDahua().setRegisterPort(9500);
        props.getDahua().setLiveEnabled(false);

        DahuaNetSdkLib mockSdk = mock(DahuaNetSdkLib.class);
        when(mockSdk.CLIENT_SetSDKLocalCfg(anyInt(), any())).thenReturn(true);

        AtomicInteger epoch = new AtomicInteger(0);
        Map<Long, Integer> handleEpoch = new ConcurrentHashMap<>();
        Set<Long> activeLogins = ConcurrentHashMap.newKeySet();
        Set<Long> activeAnalyzers = ConcurrentHashMap.newKeySet();
        AtomicInteger callsOnInvalidated = new AtomicInteger(0);

        when(mockSdk.CLIENT_Init(any(), any())).thenAnswer(inv -> {
            epoch.incrementAndGet();
            return true;
        });
        when(mockSdk.CLIENT_ListenServer(anyString(), anyInt(), anyInt(), any(), any()))
                .thenReturn(new DahuaNetSdkLib.LLong(1001L));
        when(mockSdk.CLIENT_StopListen(any())).thenReturn(true);
        when(mockSdk.CLIENT_Logout(any())).thenAnswer(inv -> {
            DahuaNetSdkLib.LLong l = inv.getArgument(0);
            if (l != null) {
                activeLogins.remove(l.longValue());
            }
            return true;
        });
        when(mockSdk.CLIENT_StopLoadPic(any())).thenAnswer(inv -> {
            DahuaNetSdkLib.LLong l = inv.getArgument(0);
            if (l != null) {
                activeAnalyzers.remove(l.longValue());
            }
            return true;
        });

        // Case A: blocked inside CLIENT_LoginWithHighLevelSecurity while stop(); start() executes with same mockSdk
        CountDownLatch loginEntered = new CountDownLatch(1);
        CountDownLatch releaseLogin = new CountDownLatch(1);
        when(mockSdk.CLIENT_LoginWithHighLevelSecurity(any(), any())).thenAnswer(inv -> {
            int capturedEpoch = epoch.get();
            loginEntered.countDown();
            assertTrue(releaseLogin.await(3, TimeUnit.SECONDS));
            long h = 911L;
            handleEpoch.put(h, capturedEpoch);
            activeLogins.add(h);
            return new DahuaNetSdkLib.LLong(h);
        });
        when(mockSdk.CLIENT_RealLoadPictureEx(any(), anyInt(), anyInt(), anyInt(), any(), any(), any()))
                .thenAnswer(inv -> {
                    DahuaNetSdkLib.LLong login = inv.getArgument(0);
                    if (login != null && !Integer.valueOf(epoch.get()).equals(handleEpoch.get(login.longValue()))) {
                        callsOnInvalidated.incrementAndGet();
                    }
                    activeAnalyzers.add(961L);
                    return new DahuaNetSdkLib.LLong(961L);
                });
        when(mockSdk.CLIENT_StartListenEx(any())).thenAnswer(inv -> {
            DahuaNetSdkLib.LLong login = inv.getArgument(0);
            if (login != null && !Integer.valueOf(epoch.get()).equals(handleEpoch.get(login.longValue()))) {
                callsOnInvalidated.incrementAndGet();
            }
            return true;
        });

        AiEventDispatcher dispatcher = mock(AiEventDispatcher.class);
        DahuaNetSdkAdapter adapter = new DahuaNetSdkAdapter(props, mockSdk);
        adapter.start(dispatcher);
        assertEquals(1, epoch.get());

        Thread tA = new Thread(() -> adapter.loginAndSubscribe("DH-EPOCH-A", "10.0.0.50", 37777));
        tA.start();
        assertTrue(loginEntered.await(3, TimeUnit.SECONDS));
        adapter.stop();
        adapter.start(dispatcher);
        assertEquals(2, epoch.get());
        releaseLogin.countDown();
        tA.join(3000);
        assertFalse(tA.isAlive());

        assertFalse(adapter.ownsDevice("DH-EPOCH-A"));
        assertTrue(adapter.getNetSdkSessions().isEmpty());
        assertTrue(adapter.getByLoginHandle().isEmpty());
        assertTrue(adapter.getByAnalyzerHandle().isEmpty());
        assertTrue(activeLogins.isEmpty(), () -> "activeLogins=" + activeLogins);
        assertTrue(activeAnalyzers.isEmpty(), () -> "activeAnalyzers=" + activeAnalyzers);
        assertEquals(0, callsOnInvalidated.get());
        adapter.stop();

        // Case B: blocked inside CLIENT_RealLoadPictureEx while stop(); start() executes with same mockSdk
        doAnswer(inv -> {
            long h = 912L;
            handleEpoch.put(h, epoch.get());
            activeLogins.add(h);
            return new DahuaNetSdkLib.LLong(h);
        }).when(mockSdk).CLIENT_LoginWithHighLevelSecurity(any(), any());
        CountDownLatch subscribeEntered = new CountDownLatch(1);
        CountDownLatch releaseSubscribe = new CountDownLatch(1);
        doAnswer(inv -> {
            DahuaNetSdkLib.LLong login = inv.getArgument(0);
            if (login != null && !Integer.valueOf(epoch.get()).equals(handleEpoch.get(login.longValue()))) {
                callsOnInvalidated.incrementAndGet();
            }
            subscribeEntered.countDown();
            assertTrue(releaseSubscribe.await(3, TimeUnit.SECONDS));
            activeAnalyzers.add(962L);
            return new DahuaNetSdkLib.LLong(962L);
        }).when(mockSdk).CLIENT_RealLoadPictureEx(any(), anyInt(), anyInt(), anyInt(), any(), any(), any());

        adapter.start(dispatcher);
        assertEquals(3, epoch.get());
        Thread tB = new Thread(() -> adapter.loginAndSubscribe("DH-EPOCH-B", "10.0.0.51", 37777));
        tB.start();
        assertTrue(subscribeEntered.await(3, TimeUnit.SECONDS));
        adapter.stop();
        adapter.start(dispatcher);
        assertEquals(4, epoch.get());
        releaseSubscribe.countDown();
        tB.join(3000);
        assertFalse(tB.isAlive());

        assertFalse(adapter.ownsDevice("DH-EPOCH-B"));
        assertTrue(adapter.getNetSdkSessions().isEmpty());
        assertTrue(adapter.getByLoginHandle().isEmpty());
        assertTrue(adapter.getByAnalyzerHandle().isEmpty());
        assertTrue(activeLogins.isEmpty(), () -> "activeLogins=" + activeLogins);
        assertTrue(activeAnalyzers.isEmpty(), () -> "activeAnalyzers=" + activeAnalyzers);
        assertEquals(0, callsOnInvalidated.get());
        adapter.stop();
    }
}
