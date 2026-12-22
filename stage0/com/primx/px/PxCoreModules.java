package com.primx.px;
import android.content.Context;
import java.io.*;
import java.net.*;
import java.util.*;
public final class PxCoreModules {
    public interface CallbackInvoker { void invoke(String fnName, Object arg); }
    public interface TickDispatcher { void dispatch(Runnable task); }
    public interface SyncInvoker { Object call(String fnName, Object arg); }
    public interface NavBridge { void go(String s, Object p); boolean back(); Object arg(); String current(); boolean canBack(); }
    public static volatile List<String> cliArgs = Collections.emptyList();
    private final Map<String, String> memDb = new LinkedHashMap<String, String>();
    private final PxPowerModules.WsClient wsClient;
    private volatile File projectDir;
    private volatile long lastExit = 0L;
    public PxCoreModules(Context ctx, Map<?, ?> widgets, TickDispatcher td, final CallbackInvoker cb) {
        this.wsClient = new PxPowerModules.WsClient(new PxPowerModules.WsCallback() {
            @Override public void onEvent(Object fn, Object pay) {
                if (cb != null && fn != null) cb.invoke(PxVm.toStr(fn), pay);
            }
        });
    }
    public void setProjectDir(File d) { this.projectDir = d; }
    public void setNavBridge(NavBridge b) {}
    public void setSyncInvoker(SyncInvoker s) {}
    public void configurePermissions(List<String> a, List<String> d, boolean s) {}
    public static String[] resolveRuntimePermissions(String raw) {
        if (raw == null || raw.trim().isEmpty()) return new String[0];
        String k = raw.trim().toLowerCase(Locale.US);
        if (k.startsWith("android.permission.")) return new String[]{raw.trim()};
        if ("net".equals(k) || "internet".equals(k) || "jaal".equals(k)) return new String[]{"android.permission.INTERNET"};
        if ("vibrate".equals(k)) return new String[]{"android.permission.VIBRATE"};
        if ("camera".equals(k)) return new String[]{"android.permission.CAMERA"};
        if ("mic".equals(k) || "audio".equals(k)) return new String[]{"android.permission.RECORD_AUDIO"};
        if ("location".equals(k) || "gps".equals(k)) return new String[]{"android.permission.ACCESS_FINE_LOCATION"};
        return new String[]{"android.permission." + raw.trim().toUpperCase(Locale.US)};
    }
    public static Object javaInvokeMethod(Object t, String m, Object[] a) { return PxCoreUiBridge.javaInvokeMethod(t, m, a); }
    public static Object javaGetField(Object t, String f) { return PxCoreUiBridge.javaGetField(t, f); }
    public static boolean javaSetField(Object t, String f, Object v) { return PxCoreUiBridge.javaSetField(t, f, v); }
    public Object dispatch(String mod, String m, List<Object> a) {
        if ("json".equals(mod)) return PxCoreExtras.dispatchJson(m, a);
        if ("regex".equals(mod)) return PxCoreExtras.dispatchRegex(m, a);
        if ("dt".equals(mod)) return PxCoreExtras.dispatchDt(m, a);
        if ("sock".equals(mod) || "socket".equals(mod) || "taar".equals(mod)) return PxCoreExtras.dispatchSock(m, a);
        if ("data".equals(mod) || "stats".equals(mod) || "aankda".equals(mod)) return PxCoreExtras.dispatchData(m, a);
        if ("xml".equals(mod)) return PxCoreExtras.dispatchXml(m, a);
        if ("ml".equals(mod) || "vec".equals(mod)) return PxPowerModules.dispatchMl(m, a);
        if ("game".equals(mod) || "khel".equals(mod)) return PxPowerModules.dispatchGame(m, a);
        if ("ws".equals(mod) || "websocket".equals(mod)) return wsClient.dispatch(m, a);
        if ("file".equals(mod) || "fs".equals(mod) || "faile".equals(mod)) return doFile(m, a);
        if ("sys".equals(mod) || "sh".equals(mod) || "crypto".equals(mod) || "tantra".equals(mod) || "gupt".equals(mod)) return doSys(m, a);
        if ("db".equals(mod) || "khata".equals(mod)) return doDb(m, a);
        if ("net".equals(mod) || "http".equals(mod) || "jaal".equals(mod)) return doNet(m, a);
        if ("hw".equals(mod) || "yantra".equals(mod) || "dialog".equals(mod) || "media".equals(mod) || "canvas".equals(mod) || "timer".equals(mod) || "nav".equals(mod)) return null;
        return PxVm.NOT_HANDLED;
    }
    private Object doFile(String m, List<Object> a) {
        if ("cwd".equals(m) || "dir".equals(m) || "jagah".equals(m)) return System.getProperty("user.dir", ".");
        if (a.isEmpty()) return null;
        File f = new File(PxVm.toStr(a.get(0)).trim());
        if ("exists".equals(m) || "hai".equals(m)) return Boolean.valueOf(f.exists());
        if ("isDir".equals(m) || "folderHai".equals(m)) return Boolean.valueOf(f.isDirectory());
        if ("size".equals(m) || "aakar".equals(m)) return Long.valueOf(f.isFile() ? f.length() : 0L);
        if ("mkdir".equals(m) || "folderBanao".equals(m)) return Boolean.valueOf(f.exists() ? f.isDirectory() : f.mkdirs());
        if ("delete".equals(m) || "mitao".equals(m)) return Boolean.valueOf(f.delete());
        if ("list".equals(m) || "soochi".equals(m)) { PxVm.PxList o = new PxVm.PxList(); String[] ns = f.list(); if (ns != null) { Arrays.sort(ns); Collections.addAll(o, ns); } return o; }
        if ("read".equals(m) || "padho".equals(m)) {
            try (FileInputStream fi = new FileInputStream(f)) {
                ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
                while ((n = fi.read(buf)) > 0) b.write(buf, 0, n);
                return new String(b.toByteArray(), "UTF-8");
            } catch (Throwable t) { return ""; }
        }
        if ("readBytes".equals(m) || "bytesPadho".equals(m)) {
            try (FileInputStream fi = new FileInputStream(f)) {
                ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
                while ((n = fi.read(buf)) > 0) b.write(buf, 0, n);
                return new PxVm.PxBytes(b.toByteArray());
            } catch (Throwable t) { return new PxVm.PxBytes(0); }
        }
        if (("write".equals(m) || "likho".equals(m) || "append".equals(m) || "jodo".equals(m)) && a.size() >= 2) {
            try {
                if (f.getParentFile() != null) f.getParentFile().mkdirs();
                try (FileOutputStream fo = new FileOutputStream(f, "append".equals(m) || "jodo".equals(m))) {
                    fo.write(PxVm.toStr(a.get(1)).getBytes("UTF-8"));
                }
                return Boolean.TRUE;
            } catch (Throwable t) { return Boolean.FALSE; }
        }
        if (("writeBytes".equals(m) || "bytesLikho".equals(m)) && a.size() >= 2) {
            try {
                if (f.getParentFile() != null) f.getParentFile().mkdirs();
                Object d = a.get(1);
                byte[] raw;
                if (d instanceof PxVm.PxBytes) raw = ((PxVm.PxBytes) d).data;
                else if (d instanceof List) {
                    List<?> ls = (List<?>) d; raw = new byte[ls.size()];
                    for (int i = 0; i < ls.size(); i++) raw[i] = (byte) (PxVm.toLong(ls.get(i)) & 0xFFL);
                } else raw = PxVm.toStr(d).getBytes("UTF-8");
                try (FileOutputStream fo = new FileOutputStream(f)) { fo.write(raw); }
                return Boolean.TRUE;
            } catch (Throwable t) { return Boolean.FALSE; }
        }
        return null;
    }
    private Object doSys(String m, List<Object> a) {
        if ("args".equals(m)) { PxVm.PxList l = new PxVm.PxList(); l.addAll(cliArgs); return l; }
        if ("cwd".equals(m)) return System.getProperty("user.dir", ".");
        if ("exit".equals(m)) { System.exit(a.isEmpty() ? 0 : (int) PxVm.toLong(a.get(0))); return null; }
        if ("exitCode".equals(m)) return Long.valueOf(lastExit);
        if ("env".equals(m) && !a.isEmpty()) { String v = System.getenv(PxVm.toStr(a.get(0))); return v == null ? "" : v; }
        if ("time".equals(m) || "timeMs".equals(m) || "samay".equals(m)) return Long.valueOf(System.currentTimeMillis());
        if ("uuid".equals(m)) return UUID.randomUUID().toString();
        if ("sha256".equals(m) && !a.isEmpty()) return PxCoreExtras.cryptoHash("SHA-256", PxVm.toStr(a.get(0)));
        if ("md5".equals(m) && !a.isEmpty()) return PxCoreExtras.cryptoHash("MD5", PxVm.toStr(a.get(0)));
        if ("b64Encode".equals(m) && !a.isEmpty()) return PxCoreExtras.b64EncodeStr(PxVm.toStr(a.get(0)));
        if ("b64Decode".equals(m) && !a.isEmpty()) return PxCoreExtras.b64DecodeStr(PxVm.toStr(a.get(0)));
        if (("hex".equals(m) || "hexEncode".equals(m)) && !a.isEmpty()) return PxCoreExtras.toHexStr(PxVm.toStr(a.get(0)));
        if (("unhex".equals(m) || "hexDecode".equals(m)) && !a.isEmpty()) return PxCoreExtras.fromHexStr(PxVm.toStr(a.get(0)));
        if ("os".equals(m)) return System.getProperty("os.name", "linux").toLowerCase(Locale.US);
        if ("arch".equals(m)) return System.getProperty("os.arch", "x64");
        if (("run".equals(m) || "shell".equals(m)) && !a.isEmpty()) {
            try {
                Process p = new ProcessBuilder("/bin/sh", "-c", PxVm.toStr(a.get(0))).redirectErrorStream(true).start();
                ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
                try (InputStream is = p.getInputStream()) { while ((n = is.read(buf)) > 0) b.write(buf, 0, n); }
                lastExit = p.waitFor();
                return new String(b.toByteArray(), "UTF-8");
            } catch (Throwable t) { lastExit = -1L; return ""; }
        }
        return null;
    }
    private Object doDb(String m, List<Object> a) {
        if ("set".equals(m) && a.size() >= 2) { memDb.put(PxVm.toStr(a.get(0)), PxVm.toStr(a.get(1))); return Boolean.TRUE; }
        if ("get".equals(m) && !a.isEmpty()) return memDb.containsKey(PxVm.toStr(a.get(0))) ? memDb.get(PxVm.toStr(a.get(0))) : (a.size() >= 2 ? PxVm.toStr(a.get(1)) : "");
        if ("has".equals(m) && !a.isEmpty()) return Boolean.valueOf(memDb.containsKey(PxVm.toStr(a.get(0))));
        if ("del".equals(m) && !a.isEmpty()) { memDb.remove(PxVm.toStr(a.get(0))); return Boolean.TRUE; }
        if ("keys".equals(m)) { PxVm.PxList l = new PxVm.PxList(); l.addAll(memDb.keySet()); return l; }
        return null;
    }
    private Object doNet(String m, List<Object> a) {
        if ("encode".equals(m) && !a.isEmpty()) { try { return URLEncoder.encode(PxVm.toStr(a.get(0)), "UTF-8"); } catch (Throwable t) { return ""; } }
        if (("get".equals(m) || "lao".equals(m)) && !a.isEmpty()) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(PxVm.toStr(a.get(0)).trim()).openConnection();
                c.setConnectTimeout(15000); c.setReadTimeout(20000);
                ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
                try (InputStream is = c.getInputStream()) { while ((n = is.read(buf)) > 0) b.write(buf, 0, n); }
                return new String(b.toByteArray(), "UTF-8");
            } catch (Throwable t) { return ""; }
        }
        return null;
    }
    public void shutdown() { wsClient.closeAll(); }
}
