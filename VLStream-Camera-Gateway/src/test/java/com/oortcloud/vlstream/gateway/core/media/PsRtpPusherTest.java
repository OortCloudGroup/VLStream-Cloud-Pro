package com.oortcloud.vlstream.gateway.core.media;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 实时取流的 PS 数据按 RFC4571（2 字节长度前缀）封装为 RTP（PT=96）推给 ZLMediaKit
 */
class PsRtpPusherTest {

    @Test
    void packetize_splitsPayloadAndSetsRtpHeader() {
        byte[] ps = new byte[3000];
        List<byte[]> packets = PsRtpPusher.packetize(ps, 7, 90000L, 0x12AB34CD, 1400);
        assertEquals(3, packets.size());
        byte[] first = packets.get(0);
        assertEquals(1412, ((first[0] & 0xff) << 8) | (first[1] & 0xff));
        assertEquals(0x80, first[2] & 0xff);
        assertEquals(96, first[3] & 0x7f);
        assertEquals(0, first[3] & 0x80);
        assertEquals(7, ((first[4] & 0xff) << 8) | (first[5] & 0xff));
        assertEquals(90000L, ((long) (first[6] & 0xff) << 24) | ((first[7] & 0xff) << 16) | ((first[8] & 0xff) << 8) | (first[9] & 0xff));
        assertEquals(0x12AB34CD, ((first[10] & 0xff) << 24) | ((first[11] & 0xff) << 16) | ((first[12] & 0xff) << 8) | (first[13] & 0xff));
        byte[] last = packets.get(2);
        assertEquals(200 + 12, ((last[0] & 0xff) << 8) | (last[1] & 0xff));
        assertEquals(0x80, last[3] & 0x80);
        assertEquals(9, ((last[4] & 0xff) << 8) | (last[5] & 0xff));
    }

    @Test
    void streamId_isSsrcInUpperHex() {
        assertEquals("12AB34CD", PsRtpPusher.streamId(0x12AB34CD));
        assertEquals("0000000A", PsRtpPusher.streamId(10));
    }
}
