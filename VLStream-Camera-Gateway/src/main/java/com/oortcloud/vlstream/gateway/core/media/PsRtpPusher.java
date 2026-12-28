package com.oortcloud.vlstream.gateway.core.media;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

/**
 * 把实时预览的 PS 数据封装为 RTP over TCP（RFC4571）推送到 ZLMediaKit 的 RTP 端口，ZLM 以 SSRC 作为流 ID
 */
@Slf4j
public class PsRtpPusher implements AutoCloseable {

    private static final int PAYLOAD_TYPE = 96;
    private static final int MTU = 1400;

    private final String host;
    private final int port;
    private final int ssrc;
    private final long startNanos = System.nanoTime();
    private int seq;
    private Socket socket;
    private OutputStream out;

    public PsRtpPusher(String host, int port, int ssrc) {
        this.host = host;
        this.port = port;
        this.ssrc = ssrc;
    }

    public static String streamId(int ssrc) {
        return String.format("%08X", ssrc);
    }

    public static List<byte[]> packetize(byte[] payload, int seqStart, long timestamp, int ssrc, int mtu) {
        List<byte[]> packets = new ArrayList<>();
        int seq = seqStart;
        for (int off = 0; off < payload.length; off += mtu) {
            int len = Math.min(mtu, payload.length - off);
            boolean last = off + len >= payload.length;
            int rtpLen = 12 + len;
            byte[] p = new byte[2 + rtpLen];
            p[0] = (byte) (rtpLen >> 8);
            p[1] = (byte) rtpLen;
            p[2] = (byte) 0x80;
            p[3] = (byte) ((last ? 0x80 : 0) | PAYLOAD_TYPE);
            p[4] = (byte) (seq >> 8);
            p[5] = (byte) seq;
            p[6] = (byte) (timestamp >> 24);
            p[7] = (byte) (timestamp >> 16);
            p[8] = (byte) (timestamp >> 8);
            p[9] = (byte) timestamp;
            p[10] = (byte) (ssrc >> 24);
            p[11] = (byte) (ssrc >> 16);
            p[12] = (byte) (ssrc >> 8);
            p[13] = (byte) ssrc;
            System.arraycopy(payload, off, p, 14, len);
            packets.add(p);
            seq = (seq + 1) & 0xffff;
        }
        return packets;
    }

    public synchronized void send(byte[] ps) {
        if (ps == null || ps.length == 0) {
            return;
        }
        long ts = ((System.nanoTime() - startNanos) / 1_000_000L * 90L) & 0xffffffffL;
        List<byte[]> packets = packetize(ps, seq, ts, ssrc, MTU);
        seq = (seq + packets.size()) & 0xffff;
        try {
            ensureConnected();
            for (byte[] p : packets) {
                out.write(p);
            }
            out.flush();
        } catch (IOException ex) {
            log.warn("[RTP推流] 推送 ZLM 失败 {}:{} ssrc={}: {}", host, port, streamId(ssrc), ex.getMessage());
            closeQuietly();
        }
    }

    private void ensureConnected() throws IOException {
        if (socket != null && socket.isConnected() && !socket.isClosed()) {
            return;
        }
        Socket s = new Socket();
        s.setTcpNoDelay(true);
        s.connect(new InetSocketAddress(host, port), 3000);
        socket = s;
        out = s.getOutputStream();
    }

    private void closeQuietly() {
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
        socket = null;
        out = null;
    }

    @Override
    public synchronized void close() {
        closeQuietly();
    }
}
