package com.primx.px.runtime;

import com.primx.px.*;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public final class PxPowerModules {

    public interface WsCallback {
        void onEvent(Object fn, Object payload);
    }

    private PxPowerModules() {
    }

    // ==================== 1. ML / VECTOR & MATRIX ENGINE ====================

    public static Object dispatchMl(String m, List<Object> a) {
        if (a == null || a.isEmpty()) return null;
        if ("dot".equals(m) && a.size() >= 2 && a.get(0) instanceof List && a.get(1) instanceof List) {
            List<?> x = (List<?>) a.get(0), y = (List<?>) a.get(1);
            int n = Math.min(x.size(), y.size());
            double s = 0.0;
            for (int i = 0; i < n; i++) s += PxVm.toDouble(x.get(i)) * PxVm.toDouble(y.get(i));
            return Double.valueOf(s);
        }
        if ("norm".equals(m) && a.get(0) instanceof List) {
            return Double.valueOf(vecNorm((List<?>) a.get(0)));
        }
        if ("normalize".equals(m) && a.get(0) instanceof List) {
            List<?> x = (List<?>) a.get(0);
            double nrm = vecNorm(x);
            PxVm.PxList out = new PxVm.PxList(x.size());
            for (int i = 0; i < x.size(); i++) {
                double v = PxVm.toDouble(x.get(i));
                out.add(Double.valueOf(nrm == 0.0 ? 0.0 : (v / nrm)));
            }
            return out;
        }
        if ("cosine".equals(m) && a.size() >= 2 && a.get(0) instanceof List && a.get(1) instanceof List) {
            List<?> x = (List<?>) a.get(0), y = (List<?>) a.get(1);
            int n = Math.min(x.size(), y.size());
            double dot = 0.0, nx = 0.0, ny = 0.0;
            for (int i = 0; i < n; i++) {
                double vx = PxVm.toDouble(x.get(i)), vy = PxVm.toDouble(y.get(i));
                dot += vx * vy; nx += vx * vx; ny += vy * vy;
            }
            double den = Math.sqrt(nx) * Math.sqrt(ny);
            return Double.valueOf(den == 0.0 ? 0.0 : (dot / den));
        }
        if (("add".equals(m) || "sub".equals(m)) && a.size() >= 2 && a.get(0) instanceof List && a.get(1) instanceof List) {
            List<?> x = (List<?>) a.get(0), y = (List<?>) a.get(1);
            int n = Math.min(x.size(), y.size());
            boolean isAdd = "add".equals(m);
            PxVm.PxList out = new PxVm.PxList(n);
            for (int i = 0; i < n; i++) {
                double vx = PxVm.toDouble(x.get(i)), vy = PxVm.toDouble(y.get(i));
                out.add(Double.valueOf(isAdd ? (vx + vy) : (vx - vy)));
            }
            return out;
        }
        if ("scale".equals(m) && a.size() >= 2 && a.get(0) instanceof List) {
            List<?> x = (List<?>) a.get(0);
            double k = PxVm.toDouble(a.get(1));
            PxVm.PxList out = new PxVm.PxList(x.size());
            for (int i = 0; i < x.size(); i++) out.add(Double.valueOf(PxVm.toDouble(x.get(i)) * k));
            return out;
        }
        if ("relu".equals(m)) return applyUnary(a.get(0), 0);
        if ("sigmoid".equals(m)) return applyUnary(a.get(0), 1);
        if ("tanh".equals(m)) return applyUnary(a.get(0), 2);
        if ("softmax".equals(m) && a.get(0) instanceof List) {
            List<?> x = (List<?>) a.get(0);
            PxVm.PxList out = new PxVm.PxList(x.size());
            if (x.isEmpty()) return out;
            double mx = PxVm.toDouble(x.get(0));
            for (int i = 1; i < x.size(); i++) mx = Math.max(mx, PxVm.toDouble(x.get(i)));
            double[] ex = new double[x.size()];
            double sum = 0.0;
            for (int i = 0; i < x.size(); i++) {
                ex[i] = Math.exp(PxVm.toDouble(x.get(i)) - mx);
                sum += ex[i];
            }
            for (int i = 0; i < ex.length; i++) out.add(Double.valueOf(sum == 0.0 ? 0.0 : (ex[i] / sum)));
            return out;
        }
        if ("argmax".equals(m) && a.get(0) instanceof List) {
            List<?> x = (List<?>) a.get(0);
            if (x.isEmpty()) return Long.valueOf(-1L);
            int best = 0;
            double bv = PxVm.toDouble(x.get(0));
            for (int i = 1; i < x.size(); i++) {
                double v = PxVm.toDouble(x.get(i));
                if (v > bv) { bv = v; best = i; }
            }
            return Long.valueOf(best);
        }
        if ("matmul".equals(m) && a.size() >= 2 && a.get(0) instanceof List && a.get(1) instanceof List) {
            List<?> A = (List<?>) a.get(0), B = (List<?>) a.get(1);
            PxVm.PxList out = new PxVm.PxList(A.size());
            if (A.isEmpty() || B.isEmpty() || !(A.get(0) instanceof List) || !(B.get(0) instanceof List)) return out;
            int rowsA = A.size(), colsA = ((List<?>) A.get(0)).size(), colsB = ((List<?>) B.get(0)).size();
            int inner = Math.min(colsA, B.size());
            for (int r = 0; r < rowsA; r++) {
                List<?> rowA = (List<?>) A.get(r);
                PxVm.PxList rowOut = new PxVm.PxList(colsB);
                for (int c = 0; c < colsB; c++) {
                    double acc = 0.0;
                    for (int k = 0; k < inner; k++) {
                        List<?> rowB = (List<?>) B.get(k);
                        acc += PxVm.toDouble(rowA.get(k)) * PxVm.toDouble(rowB.get(c));
                    }
                    rowOut.add(Double.valueOf(acc));
                }
                out.add(rowOut);
            }
            return out;
        }
        if ("zeros".equals(m)) {
            int n = (int) Math.max(0L, Math.min(10000L, PxVm.toLong(a.get(0))));
            if (a.size() >= 2) {
                int cols = (int) Math.max(0L, Math.min(1000L, PxVm.toLong(a.get(1))));
                PxVm.PxList mat = new PxVm.PxList(n);
                for (int r = 0; r < n; r++) {
                    PxVm.PxList row = new PxVm.PxList(cols);
                    for (int c = 0; c < cols; c++) row.add(Double.valueOf(0.0));
                    mat.add(row);
                }
                return mat;
            }
            PxVm.PxList vec = new PxVm.PxList(n);
            for (int i = 0; i < n; i++) vec.add(Double.valueOf(0.0));
            return vec;
        }
        if ("mse".equals(m) && a.size() >= 2 && a.get(0) instanceof List && a.get(1) instanceof List) {
            List<?> p = (List<?>) a.get(0), t = (List<?>) a.get(1);
            int n = Math.min(p.size(), t.size());
            if (n == 0) return Double.valueOf(0.0);
            double s = 0.0;
            for (int i = 0; i < n; i++) {
                double d = PxVm.toDouble(p.get(i)) - PxVm.toDouble(t.get(i));
                s += d * d;
            }
            return Double.valueOf(s / n);
        }
        return null;
    }

    private static double vecNorm(List<?> x) {
        double s = 0.0;
        for (int i = 0; i < x.size(); i++) {
            double v = PxVm.toDouble(x.get(i));
            s += v * v;
        }
        return Math.sqrt(s);
    }

    private static Object applyUnary(Object v, int fn) {
        if (v instanceof List) {
            List<?> src = (List<?>) v;
            PxVm.PxList out = new PxVm.PxList(src.size());
            for (int i = 0; i < src.size(); i++) out.add(Double.valueOf(evalAct(PxVm.toDouble(src.get(i)), fn)));
            return out;
        }
        return Double.valueOf(evalAct(PxVm.toDouble(v), fn));
    }

    private static double evalAct(double x, int fn) {
        if (fn == 0) return x > 0.0 ? x : 0.0;
        if (fn == 1) return 1.0 / (1.0 + Math.exp(-x));
        return Math.tanh(x);
    }

    // ==================== 2. 2D GAME PHYSICS & COLLISION ====================

    public static Object dispatchGame(String m, List<Object> a) {
        if (a == null) return null;
        if (("hitRect".equals(m) || "takkar".equals(m)) && a.size() >= 8) {
            double x1 = PxVm.toDouble(a.get(0)), y1 = PxVm.toDouble(a.get(1)), w1 = PxVm.toDouble(a.get(2)), h1 = PxVm.toDouble(a.get(3));
            double x2 = PxVm.toDouble(a.get(4)), y2 = PxVm.toDouble(a.get(5)), w2 = PxVm.toDouble(a.get(6)), h2 = PxVm.toDouble(a.get(7));
            return Boolean.valueOf(x1 < x2 + w2 && x1 + w1 > x2 && y1 < y2 + h2 && y1 + h1 > y2);
        }
        if (("hitCircle".equals(m) || "golTakkar".equals(m)) && a.size() >= 6) {
            double dx = PxVm.toDouble(a.get(0)) - PxVm.toDouble(a.get(3));
            double dy = PxVm.toDouble(a.get(1)) - PxVm.toDouble(a.get(4));
            double rs = PxVm.toDouble(a.get(2)) + PxVm.toDouble(a.get(5));
            return Boolean.valueOf(dx * dx + dy * dy <= rs * rs);
        }
        if ("pointInRect".equals(m) && a.size() >= 6) {
            double px = PxVm.toDouble(a.get(0)), py = PxVm.toDouble(a.get(1));
            double rx = PxVm.toDouble(a.get(2)), ry = PxVm.toDouble(a.get(3)), rw = PxVm.toDouble(a.get(4)), rh = PxVm.toDouble(a.get(5));
            return Boolean.valueOf(px >= rx && px <= rx + rw && py >= ry && py <= ry + rh);
        }
        if (("dist".equals(m) || "doori".equals(m)) && a.size() >= 4) {
            double dx = PxVm.toDouble(a.get(2)) - PxVm.toDouble(a.get(0));
            double dy = PxVm.toDouble(a.get(3)) - PxVm.toDouble(a.get(1));
            return Double.valueOf(Math.sqrt(dx * dx + dy * dy));
        }
        if ("lerp".equals(m) && a.size() >= 3) {
            double v0 = PxVm.toDouble(a.get(0)), v1 = PxVm.toDouble(a.get(1)), t = PxVm.toDouble(a.get(2));
            return Double.valueOf(v0 + (v1 - v0) * t);
        }
        if ("clamp".equals(m) && a.size() >= 3) {
            double v = PxVm.toDouble(a.get(0)), lo = PxVm.toDouble(a.get(1)), hi = PxVm.toDouble(a.get(2));
            return Double.valueOf(Math.max(lo, Math.min(hi, v)));
        }
        if ("angle".equals(m) && a.size() >= 4) {
            double dx = PxVm.toDouble(a.get(2)) - PxVm.toDouble(a.get(0));
            double dy = PxVm.toDouble(a.get(3)) - PxVm.toDouble(a.get(1));
            return Double.valueOf(Math.toDegrees(Math.atan2(dy, dx)));
        }
        if ("moveX".equals(m) && a.size() >= 3) {
            return Double.valueOf(PxVm.toDouble(a.get(0)) + Math.cos(Math.toRadians(PxVm.toDouble(a.get(1)))) * PxVm.toDouble(a.get(2)));
        }
        if ("moveY".equals(m) && a.size() >= 3) {
            return Double.valueOf(PxVm.toDouble(a.get(0)) + Math.sin(Math.toRadians(PxVm.toDouble(a.get(1)))) * PxVm.toDouble(a.get(2)));
        }
        return null;
    }

    // ==================== 3. BUILT-IN RFC-6455 WEBSOCKET CLIENT ====================

    public static final class WsClient {
        private static final class Conn {
            volatile Socket socket;
            volatile OutputStream out;
            volatile boolean open = false;
            final Object writeLock = new Object();
        }

        private final WsCallback callback;
        private final Map<String, Conn> conns = new HashMap<String, Conn>();
        private final SecureRandom rng = new SecureRandom();

        public WsClient(WsCallback callback) {
            this.callback = callback;
        }

        public Object dispatch(String m, List<Object> a) {
            if (("connect".equals(m) || "jodo".equals(m)) && !a.isEmpty()) {
                boolean hasId = a.size() >= 3 && !isWsUrl(PxVm.toStr(a.get(0))) && isWsUrl(PxVm.toStr(a.get(1)));
                String id = hasId ? PxVm.toStr(a.get(0)) : "default";
                String url = hasId ? PxVm.toStr(a.get(1)) : PxVm.toStr(a.get(0));
                Object onMsg = hasId ? a.get(2) : (a.size() >= 2 ? a.get(1) : null);
                Object onClose = hasId ? (a.size() >= 4 ? a.get(3) : null) : (a.size() >= 3 ? a.get(2) : null);
                return Boolean.valueOf(connect(id, url, onMsg, onClose));
            }
            if (("send".equals(m) || "bhejo".equals(m)) && !a.isEmpty()) {
                String id = a.size() >= 2 ? PxVm.toStr(a.get(0)) : "default";
                String msg = a.size() >= 2 ? PxVm.toStr(a.get(1)) : PxVm.toStr(a.get(0));
                return Boolean.valueOf(send(id, msg));
            }
            if ("close".equals(m) || "band".equals(m)) {
                return Boolean.valueOf(close(a.isEmpty() ? "default" : PxVm.toStr(a.get(0))));
            }
            if ("connected".equals(m) || "juda".equals(m)) {
                String id = normId(a.isEmpty() ? "default" : PxVm.toStr(a.get(0)));
                synchronized (conns) {
                    Conn c = conns.get(id);
                    return Boolean.valueOf(c != null && c.open);
                }
            }
            return null;
        }

        private boolean isWsUrl(String s) {
            String l = s == null ? "" : s.trim().toLowerCase(Locale.US);
            return l.startsWith("ws://") || l.startsWith("wss://");
        }

        private String normId(String id) {
            return (id == null || id.trim().isEmpty()) ? "default" : id.trim();
        }

        private boolean connect(String rawId, String urlStr, final Object onMsg, final Object onClose) {
            final String id = normId(rawId);
            close(id);
            Socket sock = null;
            try {
                URI uri = new URI(urlStr.trim());
                boolean tls = "wss".equalsIgnoreCase(uri.getScheme());
                String host = uri.getHost();
                if (host == null || host.isEmpty()) return false;
                int port = uri.getPort() > 0 ? uri.getPort() : (tls ? 443 : 80);
                String path = (uri.getRawPath() == null || uri.getRawPath().isEmpty()) ? "/" : uri.getRawPath();
                if (uri.getRawQuery() != null && !uri.getRawQuery().isEmpty()) path += "?" + uri.getRawQuery();

                if (tls) {
                    sock = SSLSocketFactory.getDefault().createSocket();
                    sock.connect(new InetSocketAddress(host, port), 10000);
                    ((SSLSocket) sock).startHandshake();
                } else {
                    sock = new Socket();
                    sock.connect(new InetSocketAddress(host, port), 10000);
                }

                byte[] keyBytes = new byte[16];
                rng.nextBytes(keyBytes);
                String wsKey = PxCoreExtras.b64EncodeBytes(keyBytes);
                String req = "GET " + path + " HTTP/1.1\r\n"
                        + "Host: " + host + ((port == 80 || port == 443) ? "" : (":" + port)) + "\r\n"
                        + "Upgrade: websocket\r\n"
                        + "Connection: Upgrade\r\n"
                        + "Sec-WebSocket-Key: " + wsKey + "\r\n"
                        + "Sec-WebSocket-Version: 13\r\n\r\n";

                OutputStream os = sock.getOutputStream();
                os.write(req.getBytes("UTF-8"));
                os.flush();

                InputStream is = sock.getInputStream();
                String hdr = readHttpHeaders(is);
                if (!hdr.contains(" 101 ")) {
                    try { sock.close(); } catch (Throwable ignored) {}
                    return false;
                }

                final Conn conn = new Conn();
                conn.socket = sock;
                conn.out = os;
                conn.open = true;
                synchronized (conns) { conns.put(id, conn); }

                final DataInputStream dis = new DataInputStream(is);
                Thread reader = new Thread(new Runnable() {
                    @Override public void run() {
                        try {
                            while (conn.open) {
                                int b0 = dis.read();
                                if (b0 < 0) break;
                                int b1 = dis.read();
                                if (b1 < 0) break;
                                int opcode = b0 & 0x0F;
                                boolean masked = (b1 & 0x80) != 0;
                                long len = b1 & 0x7F;
                                if (len == 126) len = dis.readUnsignedShort();
                                else if (len == 127) len = dis.readLong();
                                if (len < 0 || len > 4194304L) break;
                                byte[] mask = masked ? new byte[4] : null;
                                if (masked) dis.readFully(mask);
                                byte[] pay = new byte[(int) len];
                                if (len > 0) dis.readFully(pay);
                                if (masked) {
                                    for (int i = 0; i < pay.length; i++) pay[i] = (byte) (pay[i] ^ mask[i & 3]);
                                }
                                if (opcode == 8) break;
                                if (opcode == 9) {
                                    writeFrame(conn, 0x0A, pay);
                                    continue;
                                }
                                if ((opcode == 1 || opcode == 2) && onMsg != null && callback != null) {
                                    callback.onEvent(onMsg, new String(pay, "UTF-8"));
                                }
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            conn.open = false;
                            synchronized (conns) {
                                if (conns.get(id) == conn) conns.remove(id);
                            }
                            try { if (conn.socket != null) conn.socket.close(); } catch (Throwable ignored) {}
                            if (onClose != null && callback != null) callback.onEvent(onClose, id);
                        }
                    }
                }, "PrimX-WS-" + id);
                reader.setDaemon(true);
                reader.start();
                return true;
            } catch (Throwable t) {
                if (sock != null) try { sock.close(); } catch (Throwable ignored) {}
                return false;
            }
        }

        private String readHttpHeaders(InputStream is) throws Exception {
            ByteArrayOutputStream bos = new ByteArrayOutputStream(256);
            int state = 0, b;
            while (bos.size() < 8192 && (b = is.read()) >= 0) {
                bos.write(b);
                if ((state == 0 || state == 2) && b == '\r') state++;
                else if ((state == 1 || state == 3) && b == '\n') {
                    state++;
                    if (state == 4) break;
                } else {
                    state = 0;
                }
            }
            return new String(bos.toByteArray(), "UTF-8");
        }

        private boolean send(String rawId, String msg) {
            Conn c;
            synchronized (conns) { c = conns.get(normId(rawId)); }
            if (c == null || !c.open) return false;
            try {
                writeFrame(c, 0x01, (msg == null ? "" : msg).getBytes("UTF-8"));
                return true;
            } catch (Throwable t) {
                return false;
            }
        }

        private void writeFrame(Conn c, int opcode, byte[] payload) throws Exception {
            byte[] mask = new byte[4];
            rng.nextBytes(mask);
            int len = payload.length;
            ByteArrayOutputStream frame = new ByteArrayOutputStream(len + 14);
            frame.write(0x80 | (opcode & 0x0F));
            if (len < 126) {
                frame.write(0x80 | len);
            } else if (len <= 65535) {
                frame.write(0x80 | 126);
                frame.write((len >>> 8) & 0xFF);
                frame.write(len & 0xFF);
            } else {
                frame.write(0x80 | 127);
                for (int s = 56; s >= 0; s -= 8) frame.write((int) (((long) len >>> s) & 0xFF));
            }
            frame.write(mask);
            for (int i = 0; i < len; i++) frame.write(payload[i] ^ mask[i & 3]);
            synchronized (c.writeLock) {
                if (c.out != null) {
                    c.out.write(frame.toByteArray());
                    c.out.flush();
                }
            }
        }

        public boolean close(String rawId) {
            Conn c;
            synchronized (conns) { c = conns.remove(normId(rawId)); }
            if (c == null) return false;
            c.open = false;
            try { writeFrame(c, 0x08, new byte[0]); } catch (Throwable ignored) {}
            try { if (c.socket != null) c.socket.close(); } catch (Throwable ignored) {}
            return true;
        }

        public void closeAll() {
            synchronized (conns) {
                for (Conn c : conns.values()) {
                    c.open = false;
                    try { if (c.socket != null) c.socket.close(); } catch (Throwable ignored) {}
                }
                conns.clear();
            }
        }
    }
}