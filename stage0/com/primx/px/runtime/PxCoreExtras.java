package com.primx.px.runtime;

import com.primx.px.*;



import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PxCoreExtras {

    private static final char[] B64_ENC = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
    private static final int[] B64_DEC = new int[128];
    static {
        Arrays.fill(B64_DEC, -1);
        for (int i = 0; i < B64_ENC.length; i++) B64_DEC[B64_ENC[i]] = i;
    }

    private PxCoreExtras() {
    }

    public static String b64EncodeBytes(byte[] data) {
        if (data == null || data.length == 0) return "";
        StringBuilder sb = new StringBuilder(((data.length + 2) / 3) * 4);
        int i = 0, len = data.length;
        while (i < len) {
            int b0 = data[i++] & 0xFF;
            int has1 = (i < len) ? 1 : 0;
            int b1 = (has1 == 1) ? (data[i++] & 0xFF) : 0;
            int has2 = (i < len) ? 1 : 0;
            int b2 = (has2 == 1) ? (data[i++] & 0xFF) : 0;
            int trip = (b0 << 16) | (b1 << 8) | b2;
            sb.append(B64_ENC[(trip >>> 18) & 0x3F]);
            sb.append(B64_ENC[(trip >>> 12) & 0x3F]);
            sb.append(has1 == 1 ? B64_ENC[(trip >>> 6) & 0x3F] : '=');
            sb.append(has2 == 1 ? B64_ENC[trip & 0x3F] : '=');
        }
        return sb.toString();
    }

    public static byte[] b64DecodeBytes(String raw) {
        if (raw == null || raw.isEmpty()) return new byte[0];
        ByteArrayOutputStream out = new ByteArrayOutputStream((raw.length() * 3) / 4);
        int buf = 0, bits = 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '=') break;
            if (c >= 128) continue;
            int v = B64_DEC[c];
            if (v < 0) continue;
            buf = (buf << 6) | v;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out.write((buf >>> bits) & 0xFF);
            }
        }
        return out.toByteArray();
    }

    public static String b64EncodeStr(String text) {
        try { return b64EncodeBytes((text == null ? "" : text).getBytes("UTF-8")); } catch (Throwable t) { return ""; }
    }

    public static String b64DecodeStr(String text) {
        try { return new String(b64DecodeBytes(text), "UTF-8"); } catch (Throwable t) { return ""; }
    }

    // ==================== JSON ====================

    public static Object dispatchJson(String m, List<Object> a) {
        if (("parse".equals(m) || "padho".equals(m)) && !a.isEmpty()) return jsonParse(PxVm.toStr(a.get(0)));
        if (("stringify".equals(m) || "encode".equals(m) || "likho".equals(m)) && !a.isEmpty()) return jsonStringify(a.get(0));
        return null;
    }

    public static Object jsonParse(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String s = raw.trim();
        try {
            if (s.startsWith("{")) return fromJsonObj(new JSONObject(s));
            if (s.startsWith("[")) return fromJsonArr(new JSONArray(s));
            if ("true".equals(s)) return Boolean.TRUE;
            if ("false".equals(s)) return Boolean.FALSE;
            if ("null".equals(s)) return null;
            if (s.startsWith("\"") && s.endsWith("\"") && s.length() >= 2) return s.substring(1, s.length() - 1);
            return s.contains(".") ? (Object) Double.valueOf(Double.parseDouble(s)) : Long.valueOf(Long.parseLong(s));
        } catch (Throwable t) { return null; }
    }

    private static PxVm.PxMap fromJsonObj(JSONObject o) throws Exception {
        PxVm.PxMap m = new PxVm.PxMap();
        Iterator<String> it = o.keys();
        while (it.hasNext()) { String k = it.next(); m.put(k, unwrapJson(o.get(k))); }
        return m;
    }

    private static PxVm.PxList fromJsonArr(JSONArray a) throws Exception {
        PxVm.PxList l = new PxVm.PxList(a.length());
        for (int i = 0; i < a.length(); i++) l.add(unwrapJson(a.get(i)));
        return l;
    }

    private static Object unwrapJson(Object v) throws Exception {
        if (v == null || v == JSONObject.NULL) return null;
        if (v instanceof JSONObject) return fromJsonObj((JSONObject) v);
        if (v instanceof JSONArray) return fromJsonArr((JSONArray) v);
        if (v instanceof Integer) return Long.valueOf(((Integer) v).longValue());
        if (v instanceof Float) return Double.valueOf(((Float) v).doubleValue());
        return v;
    }

    public static String jsonStringify(Object val) {
        try {
            Object w = toJsonVal(val);
            if (w instanceof JSONObject || w instanceof JSONArray) return w.toString();
            if (w == null || w == JSONObject.NULL) return "null";
            return (w instanceof String) ? JSONObject.quote((String) w) : String.valueOf(w);
        } catch (Throwable t) { return "null"; }
    }

    private static Object toJsonVal(Object v) throws Exception {
        if (v == null) return JSONObject.NULL;
        if (v instanceof PxVm.PxInstance) return toJsonVal(((PxVm.PxInstance) v).fields);
        if (v instanceof Map) {
            JSONObject o = new JSONObject();
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) o.put(PxVm.toStr(e.getKey()), toJsonVal(e.getValue()));
            return o;
        }
        if (v instanceof List) {
            JSONArray a = new JSONArray();
            for (Object item : (List<?>) v) a.put(toJsonVal(item));
            return a;
        }
        return (v instanceof Boolean || v instanceof Number || v instanceof String) ? v : PxVm.toStr(v);
    }

    // ==================== CRYPTO & NETWORK UTIL ====================

    public static String cryptoHash(String alg, String text) {
        try {
            byte[] d = MessageDigest.getInstance(alg).digest((text == null ? "" : text).getBytes("UTF-8"));
            char[] hx = "0123456789abcdef".toCharArray();
            char[] out = new char[d.length * 2];
            for (int i = 0; i < d.length; i++) { int v = d[i] & 0xFF; out[i * 2] = hx[v >>> 4]; out[i * 2 + 1] = hx[v & 0x0F]; }
            return new String(out);
        } catch (Throwable t) { return ""; }
    }

    public static String hmacSha256(String data, String key) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(key.getBytes("UTF-8"), "HmacSHA256"));
            byte[] d = mac.doFinal(data.getBytes("UTF-8"));
            char[] hx = "0123456789abcdef".toCharArray();
            char[] out = new char[d.length * 2];
            for (int i = 0; i < d.length; i++) { int v = d[i] & 0xFF; out[i * 2] = hx[v >>> 4]; out[i * 2 + 1] = hx[v & 0x0F]; }
            return new String(out);
        } catch (Throwable t) { return ""; }
    }

    public static String toHexStr(String s) {
        try {
            byte[] b = s.getBytes("UTF-8");
            char[] hx = "0123456789abcdef".toCharArray();
            char[] o = new char[b.length * 2];
            for (int i = 0; i < b.length; i++) { int v = b[i] & 0xFF; o[i * 2] = hx[v >>> 4]; o[i * 2 + 1] = hx[v & 0x0F]; }
            return new String(o);
        } catch (Throwable t) { return ""; }
    }

    public static String fromHexStr(String h) {
        try {
            String c = h.trim().replaceAll("\\s+", "");
            byte[] b = new byte[c.length() / 2];
            for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(c.substring(i * 2, i * 2 + 2), 16);
            return new String(b, "UTF-8");
        } catch (Throwable t) { return ""; }
    }

    public static String xorStr(String s, String key) {
        if (key == null || key.isEmpty()) return s;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) sb.append((char) (s.charAt(i) ^ key.charAt(i % key.length())));
        return sb.toString();
    }

    public static String aes(String data, String key, boolean encrypt) {
        try {
            if (encrypt) {
                byte[] keyBytes = MessageDigest.getInstance("SHA-256").digest(key.getBytes("UTF-8"));
                byte[] iv = new byte[12];
                new java.security.SecureRandom().nextBytes(iv);
                javax.crypto.spec.SecretKeySpec sk = new javax.crypto.spec.SecretKeySpec(keyBytes, "AES");
                javax.crypto.Cipher cp = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
                cp.init(javax.crypto.Cipher.ENCRYPT_MODE, sk, new javax.crypto.spec.GCMParameterSpec(128, iv));
                byte[] ct = cp.doFinal(data.getBytes("UTF-8"));
                byte[] out = new byte[iv.length + ct.length];
                System.arraycopy(iv, 0, out, 0, iv.length);
                System.arraycopy(ct, 0, out, iv.length, ct.length);
                return "GCM1:" + b64EncodeBytes(out);
            } else if (data != null && data.startsWith("GCM1:")) {
                byte[] raw = b64DecodeBytes(data.substring(5));
                if (raw.length < 13) return "";
                byte[] iv = Arrays.copyOfRange(raw, 0, 12);
                byte[] ct = Arrays.copyOfRange(raw, 12, raw.length);
                byte[] keyBytes = MessageDigest.getInstance("SHA-256").digest(key.getBytes("UTF-8"));
                javax.crypto.spec.SecretKeySpec sk = new javax.crypto.spec.SecretKeySpec(keyBytes, "AES");
                javax.crypto.Cipher cp = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
                cp.init(javax.crypto.Cipher.DECRYPT_MODE, sk, new javax.crypto.spec.GCMParameterSpec(128, iv));
                return new String(cp.doFinal(ct), "UTF-8");
            } else {
                byte[] keyBytes = Arrays.copyOf(key.getBytes("UTF-8"), 16);
                javax.crypto.spec.SecretKeySpec secretKey = new javax.crypto.spec.SecretKeySpec(keyBytes, "AES");
                javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance("AES/ECB/PKCS5Padding");
                cipher.init(javax.crypto.Cipher.DECRYPT_MODE, secretKey);
                return new String(cipher.doFinal(b64DecodeBytes(data)), "UTF-8");
            }
        } catch (Throwable t) {
            return "";
        }
    }

    public static String getLocalIpv4() {
        try {
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            while (nics != null && nics.hasMoreElements()) {
                NetworkInterface nic = nics.nextElement();
                if (!nic.isUp() || nic.isLoopback()) continue;
                Enumeration<InetAddress> addrs = nic.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return "127.0.0.1";
    }

    // ==================== REGEX & DATE/TIME ====================

    public static Object dispatchRegex(String m, List<Object> a) {
        if (a.size() < 2) return null;
        String text = PxVm.toStr(a.get(0));
        String pat = PxVm.toStr(a.get(1));
        try {
            if ("match".equals(m)) return Boolean.valueOf(Pattern.compile(pat).matcher(text).find());
            if ("exact".equals(m)) return Boolean.valueOf(Pattern.compile(pat).matcher(text).matches());
            if ("find".equals(m)) {
                Matcher mt = Pattern.compile(pat).matcher(text);
                return mt.find() ? mt.group() : "";
            }
            if ("findAll".equals(m)) {
                PxVm.PxList out = new PxVm.PxList();
                Matcher mt = Pattern.compile(pat).matcher(text);
                while (mt.find()) out.add(mt.group());
                return out;
            }
            if ("groups".equals(m)) {
                PxVm.PxList out = new PxVm.PxList();
                Matcher mt = Pattern.compile(pat).matcher(text);
                if (mt.find()) {
                    for (int i = 1; i <= mt.groupCount(); i++) out.add(mt.group(i));
                }
                return out;
            }
            if ("replace".equals(m) && a.size() >= 3) {
                return Pattern.compile(pat).matcher(text).replaceAll(PxVm.toStr(a.get(2)));
            }
            if ("split".equals(m)) {
                PxVm.PxList out = new PxVm.PxList();
                String[] parts = Pattern.compile(pat).split(text, -1);
                for (String p : parts) out.add(p);
                return out;
            }
        } catch (Throwable t) {
            return "match".equals(m) || "exact".equals(m) ? Boolean.FALSE : null;
        }
        return null;
    }

    public static Object dispatchDt(String m, List<Object> a) {
        if ("now".equals(m)) return Long.valueOf(System.currentTimeMillis());
        if ("format".equals(m)) {
            long ms = a.size() >= 2 ? PxVm.toLong(a.get(0)) : System.currentTimeMillis();
            String fmt = a.size() >= 2 ? PxVm.toStr(a.get(1)) : (a.size() == 1 ? PxVm.toStr(a.get(0)) : "yyyy-MM-dd HH:mm:ss");
            try { return new SimpleDateFormat(fmt, Locale.US).format(new Date(ms)); } catch (Throwable t) { return ""; }
        }
        if ("parse".equals(m) && a.size() >= 2) {
            try {
                Date d = new SimpleDateFormat(PxVm.toStr(a.get(1)), Locale.US).parse(PxVm.toStr(a.get(0)));
                return Long.valueOf(d != null ? d.getTime() : 0L);
            } catch (Throwable t) { return Long.valueOf(0L); }
        }
        if ("iso".equals(m)) {
            long ms = a.isEmpty() ? System.currentTimeMillis() : PxVm.toLong(a.get(0));
            return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(new Date(ms));
        }
        if ("addDays".equals(m) && a.size() >= 2) {
            return Long.valueOf(PxVm.toLong(a.get(0)) + PxVm.toLong(a.get(1)) * 86400000L);
        }
        long ms = a.isEmpty() ? System.currentTimeMillis() : PxVm.toLong(a.get(0));
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(ms);
        if ("year".equals(m)) return Long.valueOf(cal.get(Calendar.YEAR));
        if ("month".equals(m)) return Long.valueOf(cal.get(Calendar.MONTH) + 1);
        if ("day".equals(m)) return Long.valueOf(cal.get(Calendar.DAY_OF_MONTH));
        if ("weekday".equals(m)) return Long.valueOf(cal.get(Calendar.DAY_OF_WEEK));
        if ("hour".equals(m)) return Long.valueOf(cal.get(Calendar.HOUR_OF_DAY));
        if ("minute".equals(m)) return Long.valueOf(cal.get(Calendar.MINUTE));
        if ("second".equals(m)) return Long.valueOf(cal.get(Calendar.SECOND));
        return null;
    }

    // ==================== SOCKETS, DATA ANALYSIS & XML ====================

    public static Object dispatchSock(String m, List<Object> a) {
        if (("resolve".equals(m) || "ip".equals(m)) && !a.isEmpty()) {
            try { return InetAddress.getByName(PxVm.toStr(a.get(0)).trim()).getHostAddress(); } catch (Throwable t) { return ""; }
        }
        if (("ping".equals(m) || "janch".equals(m)) && a.size() >= 2) {
            return Boolean.valueOf(tcpPing(PxVm.toStr(a.get(0)), (int) PxVm.toLong(a.get(1)), a.size() >= 3 ? (int) PxVm.toLong(a.get(2)) : 800));
        }
        if (("scan".equals(m) || "khoj".equals(m)) && a.size() >= 3) {
            String host = PxVm.toStr(a.get(0));
            int sP = (int) Math.max(1L, PxVm.toLong(a.get(1)));
            int eP = (int) Math.min(65535L, Math.min((long) sP + 1024L, PxVm.toLong(a.get(2))));
            int to = a.size() >= 4 ? (int) Math.max(50L, PxVm.toLong(a.get(3))) : 250;
            PxVm.PxList open = new PxVm.PxList();
            for (int p = sP; p <= eP; p++) if (tcpPing(host, p, to)) open.add(Long.valueOf(p));
            return open;
        }
        if (("tcp".equals(m) || "bhejo".equals(m)) && a.size() >= 2) {
            return tcpExchange(PxVm.toStr(a.get(0)), (int) PxVm.toLong(a.get(1)),
                    a.size() >= 3 ? PxVm.toStr(a.get(2)) : "", a.size() >= 4 ? (int) PxVm.toLong(a.get(3)) : 3000, false);
        }
        if (("tls".equals(m) || "ssl".equals(m) || "surakshit".equals(m)) && a.size() >= 2) {
            return tcpExchange(PxVm.toStr(a.get(0)), (int) PxVm.toLong(a.get(1)),
                    a.size() >= 3 ? PxVm.toStr(a.get(2)) : "", a.size() >= 4 ? (int) PxVm.toLong(a.get(3)) : 4000, true);
        }
        if ("udp".equals(m) && a.size() >= 3) {
            java.net.DatagramSocket ds = null;
            try {
                ds = new java.net.DatagramSocket();
                byte[] bs = PxVm.toStr(a.get(2)).getBytes("UTF-8");
                ds.send(new java.net.DatagramPacket(bs, bs.length, InetAddress.getByName(PxVm.toStr(a.get(0)).trim()), (int) PxVm.toLong(a.get(1))));
                return Boolean.TRUE;
            } catch (Throwable t) { return Boolean.FALSE; }
            finally { if (ds != null) try { ds.close(); } catch (Throwable ignored) {} }
        }
        return null;
    }

    private static boolean tcpPing(String host, int port, int timeoutMs) {
        Socket s = new Socket();
        try {
            s.connect(new java.net.InetSocketAddress(host.trim(), port), Math.max(50, Math.min(timeoutMs, 10000)));
            return true;
        } catch (Throwable t) { return false; }
        finally { try { s.close(); } catch (Throwable ignored) {} }
    }

    private static String tcpExchange(String host, int port, String payload, int timeoutMs, boolean useTls) {
        Socket s = null;
        try {
            int to = Math.max(100, Math.min(timeoutMs, 15000));
            if (useTls) {
                s = javax.net.ssl.SSLSocketFactory.getDefault().createSocket();
                s.connect(new java.net.InetSocketAddress(host.trim(), port), to);
                ((javax.net.ssl.SSLSocket) s).startHandshake();
            } else {
                s = new Socket();
                s.connect(new java.net.InetSocketAddress(host.trim(), port), to);
            }
            s.setSoTimeout(to);
            if (payload != null && !payload.isEmpty()) {
                OutputStream os = s.getOutputStream();
                os.write(payload.getBytes("UTF-8"));
                os.flush();
            }
            InputStream is = s.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n, tot = 0;
            try {
                while ((n = is.read(buf)) != -1) {
                    if (tot + n > 65536) { bos.write(buf, 0, 65536 - tot); break; }
                    bos.write(buf, 0, n); tot += n;
                }
            } catch (java.net.SocketTimeoutException ignored) {}
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable t) { return ""; }
        finally { if (s != null) try { s.close(); } catch (Throwable ignored) {} }
    }

    public static Object dispatchData(String m, List<Object> a) {
        if (a.isEmpty()) return null;
        if ("csv".equals(m) || "parseCsv".equals(m)) return parseCsv(PxVm.toStr(a.get(0)));
        if ("toCsv".equals(m) && a.get(0) instanceof List) return toCsv((List<?>) a.get(0));
        if (("table".equals(m) || "talika".equals(m)) && a.get(0) instanceof List) return formatAsciiTable((List<?>) a.get(0));
        if (("groupBy".equals(m) || "samooh".equals(m)) && a.size() >= 2 && a.get(0) instanceof List) {
            String col = PxVm.toStr(a.get(1));
            PxVm.PxMap groups = new PxVm.PxMap();
            for (Object row : (List<?>) a.get(0)) {
                String k = (row instanceof Map) ? PxVm.toStr(((Map<?, ?>) row).get(col)) : PxVm.toStr(row);
                PxVm.PxList bucket = (PxVm.PxList) groups.get(k);
                if (bucket == null) { bucket = new PxVm.PxList(); groups.put(k, bucket); }
                bucket.add(row);
            }
            return groups;
        }
        List<Double> ns = extractNums(a);
        if ("count".equals(m) || "ginti".equals(m)) return Long.valueOf(ns.size());
        if (ns.isEmpty()) return Double.valueOf(0.0);
        double sum = 0.0, mn = ns.get(0).doubleValue(), mx = mn;
        for (int i = 0; i < ns.size(); i++) {
            double v = ns.get(i).doubleValue();
            sum += v; if (v < mn) mn = v; if (v > mx) mx = v;
        }
        if ("sum".equals(m) || "jod".equals(m)) return Double.valueOf(sum);
        if ("mean".equals(m) || "avg".equals(m) || "ausat".equals(m)) return Double.valueOf(sum / ns.size());
        if ("min".equals(m) || "kam".equals(m)) return Double.valueOf(mn);
        if ("max".equals(m) || "zyada".equals(m)) return Double.valueOf(mx);
        if ("median".equals(m) || "madhya".equals(m)) {
            Collections.sort(ns); int mid = ns.size() / 2;
            return Double.valueOf((ns.size() % 2 == 1) ? ns.get(mid).doubleValue() : (ns.get(mid - 1).doubleValue() + ns.get(mid).doubleValue()) / 2.0);
        }
        if ("std".equals(m)) {
            double avg = sum / ns.size(), var = 0.0;
            for (int i = 0; i < ns.size(); i++) { double d = ns.get(i).doubleValue() - avg; var += d * d; }
            return Double.valueOf(Math.sqrt(var / ns.size()));
        }
        return null;
    }

    private static List<Double> extractNums(List<Object> a) {
        List<Double> out = new ArrayList<Double>();
        if (!(a.get(0) instanceof List)) return out;
        String col = a.size() >= 2 ? PxVm.toStr(a.get(1)) : null;
        for (Object item : (List<?>) a.get(0)) {
            Object v = (col != null && item instanceof Map) ? ((Map<?, ?>) item).get(col) : item;
            if (v != null) out.add(Double.valueOf(PxVm.toDouble(v)));
        }
        return out;
    }

    private static PxVm.PxList parseCsv(String raw) {
        PxVm.PxList rows = new PxVm.PxList();
        String[] lines = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        if (lines.length < 2) return rows;
        String[] hdr = lines[0].split(",", -1);
        for (int i = 0; i < hdr.length; i++) hdr[i] = hdr[i].trim().replaceAll("^\"|\"$", "");
        for (int r = 1; r < lines.length; r++) {
            if (lines[r].trim().isEmpty()) continue;
            String[] cols = lines[r].split(",", -1);
            PxVm.PxMap row = new PxVm.PxMap();
            for (int c = 0; c < hdr.length; c++) {
                String v = c < cols.length ? cols[c].trim().replaceAll("^\"|\"$", "") : "";
                row.put(hdr[c], v);
            }
            rows.add(row);
        }
        return rows;
    }

    private static String toCsv(List<?> rows) {
        if (rows.isEmpty() || !(rows.get(0) instanceof Map)) return "";
        List<String> cols = new ArrayList<String>();
        for (Object k : ((Map<?, ?>) rows.get(0)).keySet()) cols.add(PxVm.toStr(k));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cols.size(); i++) { if (i > 0) sb.append(','); sb.append(cols.get(i)); }
        for (Object r : rows) {
            if (!(r instanceof Map)) continue;
            sb.append('\n');
            for (int i = 0; i < cols.size(); i++) {
                if (i > 0) sb.append(',');
                String v = PxVm.toStr(((Map<?, ?>) r).get(cols.get(i)));
                sb.append(v.contains(",") ? ("\"" + v.replace("\"", "\"\"") + "\"") : v);
            }
        }
        return sb.toString();
    }

    private static String formatAsciiTable(List<?> rows) {
        if (rows.isEmpty() || !(rows.get(0) instanceof Map)) return "";
        List<String> cols = new ArrayList<String>();
        for (Object k : ((Map<?, ?>) rows.get(0)).keySet()) cols.add(PxVm.toStr(k));
        int[] w = new int[cols.size()];
        for (int i = 0; i < cols.size(); i++) w[i] = cols.get(i).length();
        for (Object r : rows) if (r instanceof Map) for (int i = 0; i < cols.size(); i++) w[i] = Math.max(w[i], PxVm.toStr(((Map<?, ?>) r).get(cols.get(i))).length());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cols.size(); i++) sb.append(String.format(Locale.US, "%-" + (w[i] + 2) + "s", cols.get(i)));
        sb.append('\n');
        for (int i = 0; i < cols.size(); i++) for (int j = 0; j < w[i] + 2; j++) sb.append('-');
        for (Object r : rows) {
            if (!(r instanceof Map)) continue;
            sb.append('\n');
            for (int i = 0; i < cols.size(); i++) sb.append(String.format(Locale.US, "%-" + (w[i] + 2) + "s", PxVm.toStr(((Map<?, ?>) r).get(cols.get(i)))));
        }
        return sb.toString();
    }

    public static Object dispatchXml(String m, List<Object> a) {
        if (("parse".equals(m) || "padho".equals(m)) && !a.isEmpty()) {
            try {
                org.w3c.dom.Document doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
                        .parse(new java.io.ByteArrayInputStream(PxVm.toStr(a.get(0)).getBytes("UTF-8")));
                return domToMap(doc.getDocumentElement());
            } catch (Throwable t) { return null; }
        }
        if (("find".equals(m) || "khojo".equals(m)) && a.size() >= 2 && a.get(0) instanceof Map) {
            PxVm.PxList out = new PxVm.PxList();
            findXmlTag((Map<?, ?>) a.get(0), PxVm.toStr(a.get(1)), out);
            return out;
        }
        return null;
    }

    private static PxVm.PxMap domToMap(org.w3c.dom.Element el) {
        PxVm.PxMap node = new PxVm.PxMap();
        node.put("tag", el.getTagName());
        PxVm.PxMap attrs = new PxVm.PxMap();
        org.w3c.dom.NamedNodeMap nm = el.getAttributes();
        for (int i = 0; nm != null && i < nm.getLength(); i++) attrs.put(nm.item(i).getNodeName(), nm.item(i).getNodeValue());
        node.put("attrs", attrs);
        PxVm.PxList kids = new PxVm.PxList();
        StringBuilder txt = new StringBuilder();
        org.w3c.dom.NodeList nl = el.getChildNodes();
        for (int i = 0; i < nl.getLength(); i++) {
            org.w3c.dom.Node ch = nl.item(i);
            if (ch instanceof org.w3c.dom.Element) kids.add(domToMap((org.w3c.dom.Element) ch));
            else if (ch.getNodeValue() != null) txt.append(ch.getNodeValue().trim());
        }
        node.put("text", txt.toString());
        node.put("children", kids);
        return node;
    }

    private static void findXmlTag(Map<?, ?> node, String tag, PxVm.PxList out) {
        if (tag.equals(PxVm.toStr(node.get("tag")))) out.add(node);
        Object kids = node.get("children");
        if (kids instanceof List) for (Object k : (List<?>) kids) if (k instanceof Map) findXmlTag((Map<?, ?>) k, tag, out);
    }
}