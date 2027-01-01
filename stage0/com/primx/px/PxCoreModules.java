package com.primx.px;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;
import android.view.View;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.app.ActivityManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentUris;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.location.Location;
import android.location.LocationManager;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import java.util.LinkedHashSet;
import java.util.Set;
import android.app.Activity;
import android.view.WindowManager;


import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.net.URLEncoder;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Collections;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.HashSet;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import com.primx.px.runtime.*;

public final class PxCoreModules {

    public interface CallbackInvoker {
        void invoke(String fnName, Object arg);
    }
    public interface TickDispatcher {
        void dispatch(Runnable task);
    }
    public interface SyncInvoker {
        Object call(String fnName, Object arg);
    }
    public interface NavBridge {
        void go(String screenName, Object payload);
        boolean back();
        Object arg();
        String current();
        boolean canBack();
    }

    private static final class TimerEntry {
        volatile ScheduledFuture<?> future;
        final AtomicBoolean active = new AtomicBoolean(true);
        final AtomicBoolean busy = new AtomicBoolean(false);
    }

    private static final class WalDbHelper extends SQLiteOpenHelper {
        WalDbHelper(Context ctx) {
            super(ctx.getApplicationContext(), "primx_core.db", null, 1);
        }
        @Override public void onConfigure(SQLiteDatabase db) {
            super.onConfigure(db);
            try { db.enableWriteAheadLogging(); } catch (Throwable ignored) {}
        }
        @Override public void onOpen(SQLiteDatabase db) {
            super.onOpen(db);
            try {
                db.execSQL("PRAGMA synchronous=NORMAL");
                db.execSQL("PRAGMA busy_timeout=5000");
            } catch (Throwable ignored) {}
        }
        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS px_kv (k TEXT PRIMARY KEY, v TEXT)");
        }
        @Override public void onUpgrade(SQLiteDatabase db, int o, int n) { onCreate(db); }
    }

    private final Context context;
    private final Map<String, View> widgets;
    private final WalDbHelper dbHelper;
    private final PxCoreUiBridge uiBridge;
    private final PxPowerModules.WsClient wsClient;
 private final PxFastDbEngine fastDb = new PxFastDbEngine();
    private final CallbackInvoker callbackInvoker;
    private final TickDispatcher tickDispatcher;
    private final ScheduledExecutorService timerScheduler = Executors.newSingleThreadScheduledExecutor();
    private final Map<String, TimerEntry> timers = new HashMap<String, TimerEntry>();

    private MediaPlayer audioPlayer;
    private SensorManager sensorManager;
    private SensorEventListener sensorListener;
    private TextToSpeech ttsEngine;
    private volatile boolean audioReady = false, audioLooping = false, timersDisposed = false, torchOn = false, sensorsActive = false, ttsReady = false;
    private volatile String pendingSpeech = null;
    private volatile double ax, ay, az, gx, gy, gz, lux, prox;
    private volatile long lastExitCode = 0L, lastStatus = 0L;
    private volatile HttpURLConnection activeConn;
    private volatile boolean netCancelled = false;
    private volatile String lastError = "";
    private int notifyCounter = 4000;
    private volatile NavBridge navBridge;
    private volatile SyncInvoker syncInvoker;
    private volatile ServerSocket httpServer;
    private volatile boolean httpServerRunning = false;
    private volatile int httpServerPort = 0;
    private static final class RouteEntry {
        final String method;
        final String[] segs;
        final Object handler;
        RouteEntry(String method, String pattern, Object handler) {
            this.method = method;
            String clean = (pattern == null || pattern.trim().isEmpty()) ? "/" : pattern.trim();
            if (!clean.startsWith("/")) clean = "/" + clean;
            while (clean.length() > 1 && clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
            this.segs = "/".equals(clean) ? new String[0] : clean.substring(1).split("/");
            this.handler = handler;
        }
    }
    private final List<RouteEntry> httpRoutes = new ArrayList<RouteEntry>();
    private volatile String httpStaticPrefix = null;
    private volatile File httpStaticDir = null;

    public void setNavBridge(NavBridge bridge) { this.navBridge = bridge; }
    public void setSyncInvoker(SyncInvoker invoker) { this.syncInvoker = invoker; }
    private volatile File projectDir;
    public void setProjectDir(File dir) { this.projectDir = dir; }
    public static volatile List<String> cliArgs = Collections.emptyList();
    private final Set<String> allowedCaps = new HashSet<String>();
    private final Set<String> deniedCaps = new HashSet<String>();
    private final Map<String, List<String>> scopedCaps = new HashMap<String, List<String>>();
    private final List<String> declaredPerms = new ArrayList<String>();
    private volatile boolean strictSandbox = false;

    public void configurePermissions(List<String> allowed, List<String> denied, boolean strict) {
        allowedCaps.clear();
        deniedCaps.clear();
        scopedCaps.clear();
        declaredPerms.clear();
        strictSandbox = strict;
        if (allowed != null) {
            declaredPerms.addAll(allowed);
            for (String raw : allowed) parseCapRule(raw, allowedCaps, scopedCaps);
        }
        if (denied != null) {
            for (String raw : denied) parseCapRule(raw, deniedCaps, null);
        }
    }

    private void parseCapRule(String raw, Set<String> capSet, Map<String, List<String>> scopeMap) {
        if (raw == null || raw.trim().isEmpty()) return;
        String s = raw.trim().toLowerCase(Locale.US);
        String scope = null;
        int lp = s.indexOf('(');
        if (lp > 0 && s.endsWith(")")) {
            scope = s.substring(lp + 1, s.length() - 1).trim();
            s = s.substring(0, lp).trim();
        }
        if ("internet".equals(s) || "jaal".equals(s)) s = "net";
        else if ("storage".equals(s) || "faile".equals(s)) s = "files";
        capSet.add(s);
        if (scope != null && !scope.isEmpty() && scopeMap != null) {
            List<String> list = scopeMap.get(s);
            if (list == null) { list = new ArrayList<String>(); scopeMap.put(s, list); }
            list.add(scope);
        }
    }

    private void checkCapability(String cap, String target) {
        if (deniedCaps.contains(cap) || deniedCaps.contains("all") || deniedCaps.contains("sab")) {
            throw new SecurityException("Permission denied by policy: '" + cap + "'");
        }
        boolean hasAll = allowedCaps.contains("all") || allowedCaps.contains("sab");
        if (strictSandbox && !hasAll && !allowedCaps.contains(cap)) {
            throw new SecurityException("Strict sandbox blocked '" + cap + "' — top par 'allow " + cap + "' lagao");
        }
        List<String> scopes = scopedCaps.get(cap);
        if (scopes != null && !scopes.isEmpty() && target != null && !target.trim().isEmpty()) {
            String t = target.trim().toLowerCase(Locale.US);
            boolean matched = false;
            for (int i = 0; i < scopes.size(); i++) {
                String sc = scopes.get(i);
                if (t.contains(sc)) { matched = true; break; }
            }
            if (!matched) throw new SecurityException("Scope blocked for '" + cap + "': " + target);
        }
    }

    public PxCoreModules(Context context,
    Map<String, View> widgets,
    TickDispatcher tickDispatcher,
    final CallbackInvoker callbackInvoker) {
        this.context = context;
        this.widgets = widgets;
        this.callbackInvoker = callbackInvoker;
        this.tickDispatcher = tickDispatcher != null ? tickDispatcher : new TickDispatcher() {
            @Override public void dispatch(Runnable task) { task.run(); }
        };
        this.dbHelper = (context != null) ? new WalDbHelper(context) : null;
        this.uiBridge = new PxCoreUiBridge(context);
        this.wsClient = new PxPowerModules.WsClient(new PxPowerModules.WsCallback() {
            @Override public void onEvent(Object fn, Object payload) { fireAsyncCallback(fn, payload); }
        });
    }

    public boolean isTorchOn() { return torchOn; }
    public boolean torch(boolean enable) { return hwTorch(enable); }
    public void releaseHardware() {
        if (sensorsActive && sensorManager != null && sensorListener != null) {
            try { sensorManager.unregisterListener(sensorListener); } catch (Throwable ignored) {}
            sensorsActive = false;
        }
        if (ttsEngine != null) {
            try { ttsEngine.stop(); ttsEngine.shutdown(); } catch (Throwable ignored) {}
            ttsEngine = null; ttsReady = false;
        }
    }
    public static String[] resolveRuntimePermissions(String raw) {
        if (raw == null || raw.trim().isEmpty()) return new String[0];
        String k = raw.trim().toLowerCase(Locale.US);
        if (k.startsWith("android.permission.")) return new String[] { raw.trim() };
        if ("camera".equals(k)) return new String[] { "android.permission.CAMERA" };
        if ("mic".equals(k) || "audio".equals(k)) return new String[] { "android.permission.RECORD_AUDIO" };
        if ("location".equals(k) || "gps".equals(k)) return new String[] { "android.permission.ACCESS_FINE_LOCATION" };
        if ("notify".equals(k) || "notifications".equals(k)) return Build.VERSION.SDK_INT >= 33 ? new String[] { "android.permission.POST_NOTIFICATIONS" } : new String[0];
        if ("video".equals(k) || "videos".equals(k)) return Build.VERSION.SDK_INT >= 33 ? new String[] { "android.permission.READ_MEDIA_VIDEO" } : new String[] { "android.permission.READ_EXTERNAL_STORAGE" };
        if ("music".equals(k) || "songs".equals(k)) return Build.VERSION.SDK_INT >= 33 ? new String[] { "android.permission.READ_MEDIA_AUDIO" } : new String[] { "android.permission.READ_EXTERNAL_STORAGE" };
        if ("images".equals(k) || "photos".equals(k) || "gallery".equals(k)) return Build.VERSION.SDK_INT >= 33 ? new String[] { "android.permission.READ_MEDIA_IMAGES" } : new String[] { "android.permission.READ_EXTERNAL_STORAGE" };
        if ("bluetooth".equals(k) || "bt".equals(k)) return Build.VERSION.SDK_INT >= 31 ? new String[] { "android.permission.BLUETOOTH_CONNECT", "android.permission.BLUETOOTH_SCAN" } : new String[] { "android.permission.BLUETOOTH" };
        if ("all_files".equals(k)) return Build.VERSION.SDK_INT >= 30 ? new String[] { "android.permission.MANAGE_EXTERNAL_STORAGE" } : new String[] { "android.permission.READ_EXTERNAL_STORAGE", "android.permission.WRITE_EXTERNAL_STORAGE" };
        if ("overlay".equals(k) || "float".equals(k)) return new String[] { "android.permission.SYSTEM_ALERT_WINDOW" };
        if ("media".equals(k) || "storage".equals(k) || "files".equals(k)) return Build.VERSION.SDK_INT >= 33 ? new String[] { "android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_AUDIO", "android.permission.READ_MEDIA_IMAGES" } : new String[] { "android.permission.READ_EXTERNAL_STORAGE", "android.permission.WRITE_EXTERNAL_STORAGE" };
        return new String[] { "android.permission." + raw.trim().toUpperCase(Locale.US) };
    }
    public List<String> getMissingPermissions(List<String> rawNames) {
        List<String> out = new ArrayList<String>();
        if (context == null || Build.VERSION.SDK_INT < 23 || rawNames == null || rawNames.isEmpty()) return out;
        Set<String> seen = new LinkedHashSet<String>();
        for (String r : rawNames) {
            for (String p : resolveRuntimePermissions(r)) {
                if ("android.permission.INTERNET".equals(p) || "android.permission.VIBRATE".equals(p)
                        || "android.permission.FOREGROUND_SERVICE".equals(p)) continue;
                if (!seen.add(p)) continue;
                if (!hwHasPerm(p)) out.add(p);
            }
        }
        return out;
    }

    public boolean openAppSettings() {
        if (context == null) return false;
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.getPackageName()));
            if (!(context instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(i);
            return true;
        } catch (Throwable t) { return false; }
    }

    public boolean openSpecialPermission(String raw) {
        if (context == null || Build.VERSION.SDK_INT < 23) return false;
        for (String p : resolveRuntimePermissions(raw)) {
            if ("android.permission.MANAGE_EXTERNAL_STORAGE".equals(p) && Build.VERSION.SDK_INT >= 30) {
                try {
                    Intent i = new Intent("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION", Uri.parse("package:" + context.getPackageName()));
                    if (!(context instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(i);
                    return true;
                } catch (Throwable t) { return openAppSettings(); }
            }
            if ("android.permission.SYSTEM_ALERT_WINDOW".equals(p)) {
                try {
                    Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.getPackageName()));
                    if (!(context instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(i);
                    return true;
                } catch (Throwable t) { return openAppSettings(); }
            }
        }
        return false;
    }

    public void requestAllPermissions(List<String> rawNames) {
        if (context == null || !(context instanceof Activity) || Build.VERSION.SDK_INT < 23 || rawNames == null || rawNames.isEmpty()) return;
        List<String> miss = getMissingPermissions(rawNames);
        List<String> runtimeMiss = new ArrayList<String>();
        for (String p : miss) {
            if ("android.permission.MANAGE_EXTERNAL_STORAGE".equals(p) || "android.permission.SYSTEM_ALERT_WINDOW".equals(p)) {
                openSpecialPermission(p);
            } else {
                runtimeMiss.add(p);
            }
        }
        if (!runtimeMiss.isEmpty()) {
            final String[] arr = runtimeMiss.toArray(new String[0]);
            ((Activity) context).runOnUiThread(new Runnable() { @Override public void run() { try { ((Activity) context).requestPermissions(arr, 9013); } catch (Throwable ignored) {} } });
        }
    }

    public void showPermissionGateIfNeeded(final List<String> rawNames) {
        final List<String> miss = getMissingPermissions(rawNames);
        if (miss.isEmpty()) return;
        uiBridge.showPermissionSheet(miss,
                new Runnable() { @Override public void run() { requestAllPermissions(miss); } },
                new Runnable() { @Override public void run() { openAppSettings(); } });
    }

    public Object dispatch(String mod, String m, List<Object> a) {
        if ("cli".equals(mod)) return doCli(m, a);
        if ("str".equals(mod)) return doStr(m, a);
        if ("bin".equals(mod)) return doBin(m, a);
        if ("net".equals(mod) || "http".equals(mod) || "jaal".equals(mod)) return dispatchNet(m, a);
        if ("json".equals(mod)) return dispatchJson(m, a);
        if ("file".equals(mod) || "fs".equals(mod) || "faile".equals(mod)) return dispatchFile(m, a);
        if ("db".equals(mod) || "khata".equals(mod)) return dispatchDb(m, a);
        if ("hw".equals(mod) || "yantra".equals(mod)) return dispatchHw(m, a);
        if ("sys".equals(mod) || "sh".equals(mod) || "crypto".equals(mod) || "tantra".equals(mod) || "gupt".equals(mod)) return dispatchSys(m, a);
        if ("media".equals(mod) || "awaz".equals(mod)) return dispatchMedia(m, a);
        if ("dialog".equals(mod) || "sandesh".equals(mod)) return dispatchDialog(m, a);
        if ("timer".equals(mod) || "samay".equals(mod)) return dispatchTimer(m, a);
        if ("canvas".equals(mod) || "chitra".equals(mod)) return dispatchCanvas(m, a);
        if ("server".equals(mod) || "seva".equals(mod)) return dispatchServer(m, a);
        if ("regex".equals(mod)) return dispatchRegex(m, a);
        if ("dt".equals(mod)) return dispatchDt(m, a);
        if ("nav".equals(mod) || "disha".equals(mod)) return dispatchNav(m, a);
        if ("sock".equals(mod) || "socket".equals(mod) || "taar".equals(mod)) return dispatchSock(m, a);
        if ("data".equals(mod) || "stats".equals(mod) || "aankda".equals(mod)) return dispatchData(m, a);
        if ("xml".equals(mod)) return dispatchXml(m, a);
        if ("ai".equals(mod) || "dimag".equals(mod)) return PxAiEngine.dispatch(m, a);
 if ("ml".equals(mod) || "vec".equals(mod)) {
  Object aiRes = PxAiEngine.dispatch(m, a);
  if (aiRes != PxVm.NOT_HANDLED) return aiRes;
  return PxPowerModules.dispatchMl(m, a);
 }
        if ("game".equals(mod) || "khel".equals(mod)) return PxPowerModules.dispatchGame(m, a);
        if ("ws".equals(mod) || "websocket".equals(mod)) {
            if ("connect".equals(m) || "jodo".equals(m)) checkCapability("net", a.isEmpty() ? "" : PxVm.toStr(a.get(0)));
            return wsClient.dispatch(m, a);
        }
        if ("android".equals(mod) || "java".equals(mod)) return dispatchAndroid(m, a);
        return PxVm.NOT_HANDLED;
    }

    // ==================== 1. NET (HTTPS, STREAMING DOWNLOAD, CANCEL) ====================

    private Object dispatchNet(String m, List<Object> a) {
        if (("get".equals(m) || "lao".equals(m)) && !a.isEmpty()) {
            PxVm.PxMap r = httpExec("GET", PxVm.toStr(a.get(0)), null, a.size() >= 2 ? a.get(1) : null, 20000);
            return PxVm.toStr(r.get("body"));
        }
        if (("post".equals(m) || "bhejo".equals(m)) && a.size() >= 2) {
            PxVm.PxMap r = httpExec("POST", PxVm.toStr(a.get(0)), a.get(1), a.size() >= 3 ? a.get(2) : null, 30000);
            return PxVm.toStr(r.get("body"));
        }
        if (("fetch".equals(m) || "req".equals(m)) && a.size() >= 2) {
            String meth = PxVm.toStr(a.get(0)).toUpperCase(Locale.US);
            String url = PxVm.toStr(a.get(1));
            Object body = a.size() >= 3 ? a.get(2) : null;
            Object hdrs = a.size() >= 4 ? a.get(3) : null;
            int to = a.size() >= 5 ? (int) Math.max(2000L, PxVm.toLong(a.get(4))) : 30000;
            return httpExec(meth, url, body, hdrs, to);
        }
        if ("download".equals(m) && a.size() >= 2) {
            return Boolean.valueOf(httpDownload(PxVm.toStr(a.get(0)), PxVm.toStr(a.get(1)),
            a.size() >= 3 ? a.get(2) : null));
        }
        if ("cancel".equals(m)) { cancelNet(); return Boolean.TRUE; }
        if ("status".equals(m)) return Long.valueOf(lastStatus);
        if ("error".equals(m)) return lastError;
        if ("online".equals(m)) return Boolean.valueOf(isOnline());
        if ("encode".equals(m) && !a.isEmpty()) {
            try { return URLEncoder.encode(PxVm.toStr(a.get(0)), "UTF-8"); } catch (Throwable t) { return ""; }
        }
        if ("dns".equals(m) && !a.isEmpty()) {
            try { return InetAddress.getByName(PxVm.toStr(a.get(0)).trim()).getHostAddress(); } catch (Throwable t) { return ""; }
        }
        return null;
    }

    public void cancelNet() {
        netCancelled = true;
        final HttpURLConnection c = activeConn;
        activeConn = null;
        if (c != null) new Thread(new Runnable() {
            @Override public void run() { try { c.disconnect(); } catch (Throwable ignored) {} }
        }).start();
    }

    private PxVm.PxMap httpExec(String method, String urlStr, Object bodyObj, Object headersObj, int readTimeoutMs) {
        checkCapability("net", urlStr);
        netCancelled = false;
        lastStatus = 0L;
        lastError = "";
        PxVm.PxMap res = new PxVm.PxMap();
        res.put("ok", Boolean.FALSE);
        res.put("status", Long.valueOf(0L));
        res.put("body", "");
        res.put("error", "");

        HttpURLConnection conn = null;
        InputStream is = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr.trim()).openConnection();
            activeConn = conn;
            conn.setRequestMethod(method);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(readTimeoutMs);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "PrimX-PX/2.0");
            conn.setRequestProperty("Accept", "*/*");
            applyHeaders(conn, headersObj);

            if (bodyObj != null && !"GET".equals(method) && !"HEAD".equals(method)) {
                String payload = (bodyObj instanceof String) ? (String) bodyObj : jsonStringify(bodyObj);
                byte[] bytes = payload.getBytes("UTF-8");
                if (conn.getRequestProperty("Content-Type") == null) {
                    conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                }
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(bytes.length);
                OutputStream os = conn.getOutputStream();
                try { os.write(bytes); os.flush(); } finally { os.close(); }
            }

            int code = conn.getResponseCode();
            lastStatus = code;
            res.put("status", Long.valueOf(code));
            is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            if (is != null) {
                byte[] buf = new byte[8192];
                int n, tot = 0;
                while (!netCancelled && (n = is.read(buf)) != -1) {
                    if (tot + n > 10485760) { bos.write(buf, 0, 10485760 - tot); break; }
                    bos.write(buf, 0, n);
                    tot += n;
                }
            }
            String txt = new String(bos.toByteArray(), "UTF-8");
            res.put("body", txt);
            res.put("ok", Boolean.valueOf(!netCancelled && code >= 200 && code < 300));
            if (netCancelled) { lastError = "CANCELLED"; res.put("error", "CANCELLED"); }
            else if (code >= 400) { lastError = "HTTP " + code; res.put("error", lastError); }
        } catch (Throwable t) {
            lastStatus = -1L;
            lastError = netCancelled ? "CANCELLED" : (t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName());
            res.put("error", lastError);
        } finally {
            activeConn = null;
            if (is != null) try { is.close(); } catch (Throwable ignored) {}
            if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {}
        }
        return res;
    }

    private boolean httpDownload(String urlStr, String destPath, Object headersObj) {
        checkCapability("net", urlStr);
        checkCapability("files", destPath);
        netCancelled = false;
        HttpURLConnection conn = null;
        InputStream is = null;
        FileOutputStream fos = null;
        try {
            File out = resolveFile(destPath);
            if (out.getParentFile() != null && !out.getParentFile().exists()) out.getParentFile().mkdirs();
            conn = (HttpURLConnection) new URL(urlStr.trim()).openConnection();
            activeConn = conn;
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setInstanceFollowRedirects(true);
            applyHeaders(conn, headersObj);
            int code = conn.getResponseCode();
            lastStatus = code;
            if (code < 200 || code >= 300) return false;
            is = conn.getInputStream();
            fos = new FileOutputStream(out);
            byte[] buf = new byte[8192];
            int n;
            while (!netCancelled && (n = is.read(buf)) != -1) fos.write(buf, 0, n);
            fos.flush();
            return !netCancelled;
        } catch (Throwable t) {
            lastError = String.valueOf(t.getMessage());
            return false;
        } finally {
            activeConn = null;
            if (fos != null) try { fos.close(); } catch (Throwable ignored) {}
            if (is != null) try { is.close(); } catch (Throwable ignored) {}
            if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {}
        }
    }

    private void applyHeaders(HttpURLConnection conn, Object headersObj) {
        if (headersObj instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) headersObj).entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    conn.setRequestProperty(PxVm.toStr(e.getKey()), PxVm.toStr(e.getValue()));
                }
            }
        } else if (headersObj instanceof String) {
            String[] lines = ((String) headersObj).split("\n");
            for (int i = 0; i < lines.length; i++) {
                int c = lines[i].indexOf(':');
                if (c > 0) conn.setRequestProperty(lines[i].substring(0, c).trim(), lines[i].substring(c + 1).trim());
            }
        }
    }

    @SuppressWarnings("deprecation")
    private boolean isOnline() {
        if (context == null) return false;
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            if (Build.VERSION.SDK_INT >= 23) {
                Network n = cm.getActiveNetwork();
                NetworkCapabilities c = (n != null) ? cm.getNetworkCapabilities(n) : null;
                return c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
            }
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable t) { return false; }
    }

    // ==================== 2. JSON ====================

    private Object dispatchJson(String m, List<Object> a) { return PxCoreExtras.dispatchJson(m, a); }
    public static Object jsonParse(String raw) { return PxCoreExtras.jsonParse(raw); }
    public static String jsonStringify(Object val) { return PxCoreExtras.jsonStringify(val); }

    // ==================== 3. FILE & ZIP (SCOPED-STORAGE SAFE) ====================

    private File resolveFile(String raw) {
        File f = new File(raw == null ? "" : raw.trim());
        if (f.isAbsolute() || context == null) return f;
        return new File(context.getFilesDir(), raw.trim());
    }

    private Object dispatchFile(String m, List<Object> a) {
        if ("dir".equals(m) || "jagah".equals(m)) return context != null ? context.getFilesDir().getAbsolutePath() : "";
        if ("cwd".equals(m)) return System.getProperty("user.dir", ".");
        if ("asset".equals(m) && !a.isEmpty()) return readAssetText(PxVm.toStr(a.get(0)));
        if (a.isEmpty()) return null;
        String p = resolveFile(PxVm.toStr(a.get(0))).getAbsolutePath();
        checkCapability("files", p);
        if ("exists".equals(m) || "hai".equals(m)) return Boolean.valueOf(new File(p).exists());
        if ("isDir".equals(m) || "folderHai".equals(m)) return Boolean.valueOf(new File(p).isDirectory());
        if ("size".equals(m) || "aakar".equals(m)) { File f = new File(p); return Long.valueOf(f.isFile() ? f.length() : 0L); }
        if ("mkdir".equals(m) || "folderBanao".equals(m)) { File f = new File(p); return Boolean.valueOf(f.exists() ? f.isDirectory() : f.mkdirs()); }
        if ("delete".equals(m) || "mitao".equals(m)) return Boolean.valueOf(deleteRec(new File(p)));
        if ("read".equals(m) || "padho".equals(m)) return fsRead(p);
        if ("readBytes".equals(m) || "bytesPadho".equals(m)) return fsReadBytes(p);
        if (("write".equals(m) || "likho".equals(m)) && a.size() >= 2) return Boolean.valueOf(fsWrite(p, PxVm.toStr(a.get(1)), false));
        if (("writeBytes".equals(m) || "bytesLikho".equals(m)) && a.size() >= 2) return Boolean.valueOf(fsWriteBytes(p, a.get(1)));
        if (("append".equals(m) || "jodo".equals(m)) && a.size() >= 2) return Boolean.valueOf(fsWrite(p, PxVm.toStr(a.get(1)), true));
        if ("list".equals(m) || "soochi".equals(m)) return fsList(p);
        if ("walk".equals(m)) return fsWalk(new File(p));
        if (("copy".equals(m) || "nakal".equals(m)) && a.size() >= 2) return Boolean.valueOf(fsCopy(new File(p), resolveFile(PxVm.toStr(a.get(1)))));
        if (("move".equals(m) || "rename".equals(m) || "bhejo".equals(m)) && a.size() >= 2) {
            File dst = resolveFile(PxVm.toStr(a.get(1)));
            if (dst.getParentFile() != null) dst.getParentFile().mkdirs();
            return Boolean.valueOf(new File(p).renameTo(dst));
        }
        if ("zip".equals(m) && a.size() >= 2) return Boolean.valueOf(zipPath(new File(p), resolveFile(PxVm.toStr(a.get(1)))));
        if ("unzip".equals(m) && a.size() >= 2) return Boolean.valueOf(unzipPath(new File(p), resolveFile(PxVm.toStr(a.get(1)))));
        return null;
    }

    private String readAssetText(String rel) {
        if (rel == null || rel.trim().isEmpty()) return "";
        String clean = rel.trim().replaceAll("^/+", "");
        if (projectDir != null) {
            File[] cands = { new File(projectDir, "assets/" + clean), new File(projectDir, clean) };
            for (File f : cands) if (f.isFile()) return fsRead(f.getAbsolutePath());
        }
        if (context != null) {
            InputStream is = null;
            try {
                is = context.getAssets().open(clean);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096]; int n;
                while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
                return new String(bos.toByteArray(), "UTF-8");
            } catch (Throwable ignored) {
            } finally { if (is != null) try { is.close(); } catch (Throwable ignored) {} }
        }
        return "";
    }

    private PxVm.PxBytes fsReadBytes(String p) {
        File f = new File(p);
        if (!f.isFile()) return new PxVm.PxBytes(0);
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n, tot = 0;
            while ((n = fis.read(buf)) != -1) {
                if (tot + n > 16777216) { bos.write(buf, 0, 16777216 - tot); break; }
                bos.write(buf, 0, n); tot += n;
            }
            return new PxVm.PxBytes(bos.toByteArray());
        } catch (Throwable t) { return new PxVm.PxBytes(0); }
        finally { if (fis != null) try { fis.close(); } catch (Throwable ignored) {} }
    }

    private boolean fsWriteBytes(String p, Object data) {
        FileOutputStream fos = null;
        try {
            File f = new File(p);
            if (f.getParentFile() != null && !f.getParentFile().exists()) f.getParentFile().mkdirs();
            byte[] raw;
            if (data instanceof PxVm.PxBytes) {
                raw = ((PxVm.PxBytes) data).data;
            } else if (data instanceof List) {
                List<?> ls = (List<?>) data;
                raw = new byte[ls.size()];
                for (int i = 0; i < ls.size(); i++) raw[i] = (byte) (PxVm.toLong(ls.get(i)) & 0xFFL);
            } else {
                raw = PxVm.toStr(data).getBytes("UTF-8");
            }
            fos = new FileOutputStream(f);
            fos.write(raw);
            fos.flush();
            return true;
        } catch (Throwable t) { return false; }
        finally { if (fos != null) try { fos.close(); } catch (Throwable ignored) {} }
    }

    private boolean fsCopy(File src, File dst) {
        if (!src.exists()) return false;
        if (src.isDirectory()) {
            dst.mkdirs();
            File[] kids = src.listFiles();
            if (kids != null) for (File k : kids) if (!fsCopy(k, new File(dst, k.getName()))) return false;
            return true;
        }
        PxVm.PxBytes b = fsReadBytes(src.getAbsolutePath());
        return fsWriteBytes(dst.getAbsolutePath(), b);
    }

    private boolean zipPath(File src, File destZip) {
        if (!src.exists()) return false;
        ZipOutputStream zos = null;
        try {
            if (destZip.getParentFile() != null) destZip.getParentFile().mkdirs();
            zos = new ZipOutputStream(new FileOutputStream(destZip));
            zipRec(src.isDirectory() ? src : src.getParentFile(), src, zos);
            return true;
        } catch (Throwable t) { return false; }
        finally { if (zos != null) try { zos.close(); } catch (Throwable ignored) {} }
    }

    private void zipRec(File root, File cur, ZipOutputStream zos) throws Exception {
        if (cur.isDirectory()) {
            File[] kids = cur.listFiles();
            if (kids == null) return;
            for (File k : kids) {
                String n = k.getName();
                if (k.isDirectory() && (".git".equals(n) || "build".equals(n))) continue;
                zipRec(root, k, zos);
            }
            return;
        }
        String rCanon = root.getCanonicalPath();
        String cCanon = cur.getCanonicalPath();
        String rel = cCanon.startsWith(rCanon) ? cCanon.substring(rCanon.length()).replaceAll("^/+", "") : cur.getName();
        zos.putNextEntry(new ZipEntry(rel));
        FileInputStream fis = new FileInputStream(cur);
        try {
            byte[] buf = new byte[8192]; int n;
            while ((n = fis.read(buf)) > 0) zos.write(buf, 0, n);
        } finally { fis.close(); }
        zos.closeEntry();
    }

    private boolean unzipPath(File zipFile, File destDir) {
        if (!zipFile.isFile()) return false;
        ZipInputStream zis = null;
        try {
            if (!destDir.exists()) destDir.mkdirs();
            String destCanon = destDir.getCanonicalPath() + File.separator;
            zis = new ZipInputStream(new FileInputStream(zipFile));
            ZipEntry e;
            byte[] buf = new byte[8192];
            while ((e = zis.getNextEntry()) != null) {
                File out = new File(destDir, e.getName());
                if (!out.getCanonicalPath().startsWith(destCanon)) continue;
                if (e.isDirectory()) { out.mkdirs(); continue; }
                if (out.getParentFile() != null) out.getParentFile().mkdirs();
                FileOutputStream fos = new FileOutputStream(out);
                try { int n; while ((n = zis.read(buf)) > 0) fos.write(buf, 0, n); }
                finally { fos.close(); }
            }
            return true;
        } catch (Throwable t) { return false; }
        finally { if (zis != null) try { zis.close(); } catch (Throwable ignored) {} }
    }

    // ==================== 4. WAL SQLITE DB ====================

    private Object dispatchDb(String m, List<Object> a) {
        if (fastDb.isHybridMethod(m, a.size()) || dbHelper == null) return fastDb.dispatch(m, a, projectDir);
        if ("rakho".equals(m)) m = "set";
        else if ("lo".equals(m)) m = "get";
        else if ("hai".equals(m)) m = "has";
        else if ("mitao".equals(m)) m = "del";
        else if ("kunji".equals(m)) m = "keys";
        if ("set".equals(m) && a.size() >= 2) {
            try { dbHelper.getWritableDatabase().execSQL("INSERT OR REPLACE INTO px_kv(k, v) VALUES (?, ?)",
                new Object[] { PxVm.toStr(a.get(0)), PxVm.toStr(a.get(1)) }); return Boolean.TRUE; }
            catch (Throwable t) { return Boolean.FALSE; }
        }
        if ("get".equals(m) && !a.isEmpty()) {
            String def = a.size() >= 2 ? PxVm.toStr(a.get(1)) : "";
            Cursor c = null;
            try {
                c = dbHelper.getReadableDatabase().rawQuery("SELECT v FROM px_kv WHERE k = ?", new String[] { PxVm.toStr(a.get(0)) });
                if (c != null && c.moveToFirst()) return c.getString(0);
            } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
            return def;
        }
        if ("has".equals(m) && !a.isEmpty()) {
            Cursor c = null;
            try { c = dbHelper.getReadableDatabase().rawQuery("SELECT 1 FROM px_kv WHERE k = ? LIMIT 1",
                new String[] { PxVm.toStr(a.get(0)) }); return Boolean.valueOf(c != null && c.moveToFirst()); }
            catch (Throwable t) { return Boolean.FALSE; } finally { if (c != null) c.close(); }
        }
        if ("del".equals(m) && !a.isEmpty()) {
            try { dbHelper.getWritableDatabase().execSQL("DELETE FROM px_kv WHERE k = ?", new Object[] { PxVm.toStr(a.get(0)) }); return Boolean.TRUE; }
            catch (Throwable t) { return Boolean.FALSE; }
        }
        if ("keys".equals(m)) {
            PxVm.PxList out = new PxVm.PxList();
            Cursor c = null;
            try { c = dbHelper.getReadableDatabase().rawQuery("SELECT k FROM px_kv ORDER BY k ASC", null);
                while (c != null && c.moveToNext()) out.add(c.getString(0)); }
            catch (Throwable ignored) {} finally { if (c != null) c.close(); }
            return out;
        }
        if ("sql".equals(m) && !a.isEmpty()) {
            try { dbHelper.getWritableDatabase().execSQL(PxVm.toStr(a.get(0))); return Boolean.TRUE; }
            catch (Throwable t) { return Boolean.FALSE; }
        }
        if ("query".equals(m) && !a.isEmpty()) {
            PxVm.PxList rows = new PxVm.PxList();
            Cursor c = null;
            try {
                c = dbHelper.getReadableDatabase().rawQuery(PxVm.toStr(a.get(0)), null);
                if (c != null) {
                    String[] cols = c.getColumnNames();
                    while (c.moveToNext()) {
                        PxVm.PxMap row = new PxVm.PxMap();
                        for (int i = 0; i < cols.length; i++) {
                            int tp = c.getType(i);
                            if (tp == Cursor.FIELD_TYPE_INTEGER) row.put(cols[i], Long.valueOf(c.getLong(i)));
                            else if (tp == Cursor.FIELD_TYPE_FLOAT) row.put(cols[i], Double.valueOf(c.getDouble(i)));
                            else if (tp == Cursor.FIELD_TYPE_NULL) row.put(cols[i], null);
                            else row.put(cols[i], c.getString(i));
                        }
                        rows.add(row);
                    }
                }
            } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
            return rows;
        }
        return null;
    }

    // ==================== 5. HW, SYS, MEDIA, DIALOG, TIMER ====================

    private Object dispatchHw(String m, List<Object> a) {
        if (context == null) return null;
        if ("vibrate".equals(m) || "kampan".equals(m)) { hwVibrate(a.isEmpty() ? 60L : PxVm.toLong(a.get(0))); return null; }
        if ("torch".equals(m)) return Boolean.valueOf(a.isEmpty() ? hwTorch(!torchOn) : hwTorch(PxVm.toBool(a.get(0))));
        if ("beep".equals(m)) { hwBeep(a.isEmpty() ? 880L : PxVm.toLong(a.get(0)), a.size() >= 2 ? PxVm.toLong(a.get(1)) : 150L); return null; }
        if (("copy".equals(m) || "nakal".equals(m)) && !a.isEmpty()) return Boolean.valueOf(hwCopy(PxVm.toStr(a.get(0))));
        if ("paste".equals(m) || "chipkao".equals(m)) return hwPaste();
        if ("battery".equals(m)) return Long.valueOf(hwBattery());
        if ("charging".equals(m)) return Boolean.valueOf(hwCharging());
        if ("ramFreeMb".equals(m)) {
            try { ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE); ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo(); if (am != null) { am.getMemoryInfo(mi); return Long.valueOf(mi.availMem / (1024L * 1024L)); } } catch (Throwable ignored) {}
            return Long.valueOf(0L);
        }
        if ("cpuCores".equals(m)) return Long.valueOf(Runtime.getRuntime().availableProcessors());
        if ("cpuTempC".equals(m)) { long v = PxVm.toLong(fsRead("/sys/class/thermal/thermal_zone0/temp").trim()); return Long.valueOf(v > 1000L ? v / 1000L : v); }
        if ("deviceName".equals(m)) return android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL;
        if ("hasPerm".equals(m) && !a.isEmpty()) return Boolean.valueOf(hwHasPerm(PxVm.toStr(a.get(0))));
        if ("askPerm".equals(m) && !a.isEmpty()) {
            String pm = PxVm.toStr(a.get(0));
            if (hwHasPerm(pm)) return Boolean.TRUE;
            if (!openSpecialPermission(pm)) requestAllPermissions(Arrays.asList(pm));
            return Boolean.valueOf(hwHasPerm(pm));
        }
        if ("openSettings".equals(m)) return Boolean.valueOf(openAppSettings());
        if ("pickFile".equals(m)) return uiBridge.pickFromActivity("file", a.isEmpty() ? "*/*" : PxVm.toStr(a.get(0)));
        if ("pickImage".equals(m)) return uiBridge.pickFromActivity("image", "image/*");
        if ("takePhoto".equals(m)) return uiBridge.pickFromActivity("photo", "");
        if ("missingPerms".equals(m)) {
            PxVm.PxList out = new PxVm.PxList();
            out.addAll(getMissingPermissions(declaredPerms));
            return out;
        }
        if (("speak".equals(m) || "bolo".equals(m)) && !a.isEmpty()) return Boolean.valueOf(hwSpeak(PxVm.toStr(a.get(0))));
        if ("notify".equals(m) && !a.isEmpty()) return Boolean.valueOf(hwNotify(a.size() >= 2 ? PxVm.toStr(a.get(0)) : "PrimX", a.size() >= 2 ? PxVm.toStr(a.get(1)) : PxVm.toStr(a.get(0))));
        if (("share".equals(m) || "baanto".equals(m)) && !a.isEmpty()) return hwIntent(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, PxVm.toStr(a.get(0))), true);
        if (("openUrl".equals(m) || "kholo".equals(m)) && !a.isEmpty()) return hwIntent(new Intent(Intent.ACTION_VIEW, Uri.parse(PxVm.toStr(a.get(0)).trim())), false);
        if ("keepAwake".equals(m)) {
            if (!(context instanceof Activity)) return Boolean.FALSE;
            final boolean on = a.isEmpty() || PxVm.toBool(a.get(0));
            ((Activity) context).runOnUiThread(new Runnable() { @Override public void run() { if (on) ((Activity) context).getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else ((Activity) context).getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); } });
            return Boolean.TRUE;
        }
        if ("accelX".equals(m) || "accelY".equals(m) || "accelZ".equals(m) || "gyroX".equals(m) || "gyroY".equals(m) || "gyroZ".equals(m) || "light".equals(m) || "proximity".equals(m)) {
            ensureSensors();
            return Double.valueOf("accelX".equals(m) ? ax : "accelY".equals(m) ? ay : "accelZ".equals(m) ? az : "gyroX".equals(m) ? gx : "gyroY".equals(m) ? gy : "gyroZ".equals(m) ? gz : "light".equals(m) ? lux : prox);
        }
        if ("lat".equals(m) || "lon".equals(m)) { if (!hwHasPerm("location")) showPermissionGateIfNeeded(Arrays.asList("location")); Location l = lastLoc(); return Double.valueOf(l == null ? 0.0 : ("lat".equals(m) ? l.getLatitude() : l.getLongitude())); }
        if ("videos".equals(m)) { if (!hwHasPerm("video")) showPermissionGateIfNeeded(Arrays.asList("video")); return queryMedia(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true); }
        if ("audios".equals(m) || "music".equals(m)) { if (!hwHasPerm("music")) showPermissionGateIfNeeded(Arrays.asList("music")); return queryMedia(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, false); }
        if ("images".equals(m) || "photos".equals(m)) { if (!hwHasPerm("images")) showPermissionGateIfNeeded(Arrays.asList("images")); return queryMedia(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false); }
        return null;
    }

    @SuppressWarnings("deprecation")
    private void hwVibrate(long ms) {
        long d = Math.max(10L, Math.min(ms <= 0L ? 60L : ms, 5000L));
        try {
            Vibrator v = Build.VERSION.SDK_INT >= 31 ? ((VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)).getDefaultVibrator() : (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) { if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(d, VibrationEffect.DEFAULT_AMPLITUDE)); else v.vibrate(d); }
        } catch (Throwable ignored) {}
    }

    private boolean hwTorch(boolean enable) {
        if (Build.VERSION.SDK_INT < 23) return false;
        try {
            CameraManager cm = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return false;
            for (String id : cm.getCameraIdList()) {
                if (Boolean.TRUE.equals(cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                    cm.setTorchMode(id, enable); torchOn = enable; return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private void hwBeep(long hz, long durMs) {
        final double f = Math.max(80.0, Math.min(hz <= 0L ? 880.0 : hz, 12000.0));
        final int n = Math.max(220, (int) ((22050L * Math.max(20L, Math.min(durMs <= 0L ? 150L : durMs, 3000L))) / 1000L));
        new Thread(new Runnable() {
            @Override public void run() {
                AudioTrack at = null;
                try {
                    short[] pcm = new short[n];
                    double step = 2.0 * Math.PI * f / 22050.0;
                    for (int i = 0; i < n; i++) pcm[i] = (short) (Math.sin(step * i) * 24000.0);
                    at = new AudioTrack(AudioManager.STREAM_MUSIC, 22050, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, n * 2, AudioTrack.MODE_STATIC);
                    at.write(pcm, 0, n); at.play(); Thread.sleep((n * 1000L) / 22050L + 30L);
                } catch (Throwable ignored) {} finally { if (at != null) try { at.stop(); at.release(); } catch (Throwable ignored) {} }
            }
        }).start();
    }

    private boolean hwCopy(String t) { try { ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE); if (cm != null) { cm.setPrimaryClip(ClipData.newPlainText("px", t == null ? "" : t)); return true; } } catch (Throwable ignored) {} return false; }
    private String hwPaste() { try { ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE); if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) { CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(context); return cs == null ? "" : cs.toString(); } } catch (Throwable ignored) {} return ""; }
    private long hwBattery() { try { Intent st = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); if (st == null) return -1L; int l = st.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), s = st.getIntExtra(BatteryManager.EXTRA_SCALE, 100); return (l * 100L) / (s <= 0 ? 100 : s); } catch (Throwable t) { return -1L; } }
    private boolean hwCharging() { try { Intent st = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); int p = st != null ? st.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) : 0; return p != 0; } catch (Throwable t) { return false; } }
    private boolean hwHasPerm(String raw) { if (Build.VERSION.SDK_INT < 23) return true; for (String p : resolveRuntimePermissions(raw)) { if ("android.permission.MANAGE_EXTERNAL_STORAGE".equals(p) && Build.VERSION.SDK_INT >= 30) { if (!Environment.isExternalStorageManager()) return false; } else if ("android.permission.SYSTEM_ALERT_WINDOW".equals(p)) { if (!Settings.canDrawOverlays(context)) return false; } else { try { if (context.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false; } catch (Throwable t) { return false; } } } return true; }
    private boolean hwSpeak(final String txt) { if (txt == null || txt.trim().isEmpty()) return false; try { if (ttsEngine == null) { pendingSpeech = txt; ttsEngine = new TextToSpeech(context.getApplicationContext(), new TextToSpeech.OnInitListener() { @Override public void onInit(int st) { if (st == TextToSpeech.SUCCESS && ttsEngine != null) { ttsReady = true; if (pendingSpeech != null) { String p = pendingSpeech; pendingSpeech = null; ttsEngine.speak(p, TextToSpeech.QUEUE_FLUSH, null, "px"); } } } }); } else if (ttsReady) ttsEngine.speak(txt, TextToSpeech.QUEUE_FLUSH, null, "px"); else pendingSpeech = txt; return true; } catch (Throwable t) { return false; } }
    @SuppressWarnings("deprecation")
    private boolean hwNotify(String title, String body) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;
            android.app.Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new android.app.NotificationChannel("px_ch", "PrimX", android.app.NotificationManager.IMPORTANCE_DEFAULT));
                b = new android.app.Notification.Builder(context, "px_ch");
            } else {
                b = new android.app.Notification.Builder(context);
            }
            nm.notify(++notifyCounter, b.setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(body).setAutoCancel(true).build());
            return true;
        } catch (Throwable t) { return false; }
    }
    private Boolean hwIntent(Intent i, boolean chooser) { try { Intent out = chooser ? Intent.createChooser(i, "PrimX") : i; if (!(context instanceof Activity)) out.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); context.startActivity(out); return Boolean.TRUE; } catch (Throwable t) { return Boolean.FALSE; } }
    private synchronized void ensureSensors() { if (sensorsActive) return; sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE); if (sensorManager == null) return; sensorListener = new SensorEventListener() { @Override public void onSensorChanged(SensorEvent e) { if (e == null || e.values == null) return; int t = e.sensor.getType(); if (t == Sensor.TYPE_ACCELEROMETER && e.values.length >= 3) { ax = e.values[0]; ay = e.values[1]; az = e.values[2]; } else if (t == Sensor.TYPE_GYROSCOPE && e.values.length >= 3) { gx = e.values[0]; gy = e.values[1]; gz = e.values[2]; } else if (t == Sensor.TYPE_LIGHT && e.values.length >= 1) lux = e.values[0]; else if (t == Sensor.TYPE_PROXIMITY && e.values.length >= 1) prox = e.values[0]; } @Override public void onAccuracyChanged(Sensor s, int a) {} }; for (int ty : new int[]{Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_LIGHT, Sensor.TYPE_PROXIMITY}) { Sensor s = sensorManager.getDefaultSensor(ty); if (s != null) sensorManager.registerListener(sensorListener, s, SensorManager.SENSOR_DELAY_UI); } sensorsActive = true; }
    private Location lastLoc() { try { LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE); if (lm == null) return null; for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) { try { Location l = lm.getLastKnownLocation(p); if (l != null) return l; } catch (Throwable ignored) {} } } catch (Throwable ignored) {} return null; }
    private PxVm.PxList queryMedia(Uri uri, boolean hasDur) { PxVm.PxList list = new PxVm.PxList(); Cursor c = null; try { String[] cols = hasDur ? new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.SIZE, MediaStore.Video.Media.DURATION} : new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.SIZE}; c = context.getContentResolver().query(uri, cols, null, null, MediaStore.MediaColumns.DATE_MODIFIED + " DESC"); int n = 0; while (c != null && c.moveToNext() && n < 200) { long id = c.getLong(0); PxVm.PxMap m = new PxVm.PxMap(); m.put("name", c.getString(1) != null ? c.getString(1) : String.valueOf(id)); String u = ContentUris.withAppendedId(uri, id).toString(); m.put("uri", u); m.put("path", c.getString(2) != null ? c.getString(2) : u); m.put("size", Long.valueOf(c.getLong(3))); if (hasDur) m.put("duration", Long.valueOf(c.getLong(4))); list.add(m); n++; } } catch (Throwable ignored) {} finally { if (c != null) try { c.close(); } catch (Throwable ignored) {} } return list; }

    private Object dispatchSys(String m, List<Object> a) {
        if (("run".equals(m) || "shell".equals(m)) && !a.isEmpty()) return shRun(PxVm.toStr(a.get(0)), a.size() >= 2 ? PxVm.toStr(a.get(1)) : null);
        if ("exitCode".equals(m)) return Long.valueOf(lastExitCode);
        if ("cwd".equals(m)) return System.getProperty("user.dir", ".");
        if ("args".equals(m)) { PxVm.PxList al = new PxVm.PxList(); al.addAll(cliArgs); return al; }
        if ("exit".equals(m)) { int code = a.isEmpty() ? 0 : (int) PxVm.toLong(a.get(0)); System.exit(code); return null; }
        if ("env".equals(m) && !a.isEmpty()) { String v = System.getenv(PxVm.toStr(a.get(0)).trim()); return v == null ? "" : v; }
        if ("time".equals(m) || "timeMs".equals(m) || "samay".equals(m)) return Long.valueOf(System.currentTimeMillis());
        if ("uuid".equals(m)) return UUID.randomUUID().toString();
        if ("sha256".equals(m) && !a.isEmpty()) return PxCoreExtras.cryptoHash("SHA-256", PxVm.toStr(a.get(0)));
        if ("md5".equals(m) && !a.isEmpty()) return PxCoreExtras.cryptoHash("MD5", PxVm.toStr(a.get(0)));
        if ("b64Encode".equals(m) && !a.isEmpty()) return PxCoreExtras.b64EncodeStr(PxVm.toStr(a.get(0)));
        if ("b64Decode".equals(m) && !a.isEmpty()) return PxCoreExtras.b64DecodeStr(PxVm.toStr(a.get(0)).trim());
        if ("sha512".equals(m) && !a.isEmpty()) return PxCoreExtras.cryptoHash("SHA-512", PxVm.toStr(a.get(0)));
        if ("hmacSha256".equals(m) && a.size() >= 2) return PxCoreExtras.hmacSha256(PxVm.toStr(a.get(0)), PxVm.toStr(a.get(1)));
        if (("hex".equals(m) || "hexEncode".equals(m)) && !a.isEmpty()) return PxCoreExtras.toHexStr(PxVm.toStr(a.get(0)));
        if (("unhex".equals(m) || "hexDecode".equals(m)) && !a.isEmpty()) return PxCoreExtras.fromHexStr(PxVm.toStr(a.get(0)));
        if ("xor".equals(m) && a.size() >= 2) return PxCoreExtras.xorStr(PxVm.toStr(a.get(0)), PxVm.toStr(a.get(1)));
        if (("aesEncrypt".equals(m) || "lock".equals(m)) && a.size() >= 2) return PxCoreExtras.aes(PxVm.toStr(a.get(0)), PxVm.toStr(a.get(1)), true);
        if (("aesDecrypt".equals(m) || "unlock".equals(m)) && a.size() >= 2) return PxCoreExtras.aes(PxVm.toStr(a.get(0)), PxVm.toStr(a.get(1)), false);
        if ("os".equals(m)) return context != null ? "android" : System.getProperty("os.name", "linux").toLowerCase(Locale.US);
        if ("arch".equals(m)) return System.getProperty("os.arch", "arm64");
        return null;
    }

    private Object dispatchMedia(String m, List<Object> a) {
        if ("play".equals(m) && !a.isEmpty()) return Boolean.valueOf(mediaPlay(PxVm.toStr(a.get(0))));
        if ("pause".equals(m)) return Boolean.valueOf(mediaPause());
        if ("resume".equals(m)) return Boolean.valueOf(mediaResume());
        if ("stop".equals(m)) return Boolean.valueOf(mediaStop());
        if ("seek".equals(m) && !a.isEmpty()) return Boolean.valueOf(mediaSeek(PxVm.toLong(a.get(0))));
        if ("loop".equals(m) && !a.isEmpty()) return Boolean.valueOf(mediaLoop(PxVm.toBool(a.get(0))));
        if ("playing".equals(m)) return Boolean.valueOf(mediaPlaying());
        if ("pos".equals(m)) return Long.valueOf(mediaPos());
        if ("duration".equals(m)) return Long.valueOf(mediaDuration());
        return null;
    }

    private String shRun(String cmd, String wd) {
        checkCapability("shell", cmd);
        if (cmd == null || cmd.trim().isEmpty()) { lastExitCode = -1L; return ""; }
        Process p = null; InputStream is = null;
        try {
            String osName = System.getProperty("os.name", "").toLowerCase(Locale.US);
            ProcessBuilder pb;
            if (osName.contains("win")) {
                pb = new ProcessBuilder("cmd.exe", "/c", cmd);
            } else if (new File("/system/bin/sh").exists()) {
                pb = new ProcessBuilder("/system/bin/sh", "-c", cmd);
            } else {
                pb = new ProcessBuilder("/bin/sh", "-c", cmd);
            }
            if (wd != null && !wd.trim().isEmpty()) { File d = new File(wd.trim()); if (d.isDirectory()) pb.directory(d); }
            pb.redirectErrorStream(true);
            p = pb.start(); is = p.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n, tot = 0;
            while ((n = is.read(buf)) != -1) {
                if (tot + n > 131072) { bos.write(buf, 0, 131072 - tot); break; }
                bos.write(buf, 0, n); tot += n;
            }
            lastExitCode = (long) p.waitFor();
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            lastExitCode = -1L;
            return t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
        } finally {
            if (is != null) try { is.close(); } catch (Throwable ignored) {}
            if (p != null) try { p.destroy(); } catch (Throwable ignored) {}
        }
    }

    private String fsRead(String p) {
        File f = new File(p); if (!f.isFile()) return "";
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(f); ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n, tot = 0;
            while ((n = fis.read(buf)) != -1) {
                if (tot + n > 8388608) { bos.write(buf, 0, 8388608 - tot); break; }
                bos.write(buf, 0, n); tot += n;
            }
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable t) { return ""; }
        finally { if (fis != null) try { fis.close(); } catch (Throwable ignored) {} }
    }

    private boolean fsWrite(String p, String content, boolean append) {
        FileOutputStream fos = null;
        try {
            File f = new File(p);
            if (f.getParentFile() != null && !f.getParentFile().exists()) f.getParentFile().mkdirs();
            fos = new FileOutputStream(f, append);
            fos.write((content == null ? "" : content).getBytes("UTF-8"));
            fos.flush(); return true;
        } catch (Throwable t) { return false; }
        finally { if (fos != null) try { fos.close(); } catch (Throwable ignored) {} }
    }

    private PxVm.PxList fsWalk(File root) {
        PxVm.PxList out = new PxVm.PxList();
        if (root == null || !root.isDirectory()) return out;
        String base = root.getAbsolutePath();
        walkRec(root, base, out);
        return out;
    }

    private void walkRec(File cur, String base, PxVm.PxList out) {
        File[] kids = cur.listFiles();
        if (kids == null) return;
        Arrays.sort(kids);
        for (File k : kids) {
            if (k.isDirectory()) walkRec(k, base, out);
            else {
                String ap = k.getAbsolutePath();
                String rel = ap.startsWith(base) ? ap.substring(base.length()).replaceAll("^[/\\\\]+", "") : k.getName();
                out.add(rel);
            }
        }
    }

    private PxVm.PxList fsList(String p) {
        PxVm.PxList out = new PxVm.PxList();
        String[] names = new File(p).list();
        if (names != null) { Arrays.sort(names); for (int i = 0; i < names.length; i++) out.add(names[i]); }
        return out;
    }

    private boolean deleteRec(File f) {
        if (f == null || !f.exists()) return false;
        if (f.isDirectory()) { File[] kids = f.listFiles(); if (kids != null) for (File k : kids) deleteRec(k); }
        return f.delete();
    }

    @SuppressWarnings("deprecation")
    private synchronized boolean mediaPlay(String src) {
        if (src == null || src.trim().isEmpty()) return false;
        mediaStop();
        try {
            audioPlayer = new MediaPlayer();
            audioPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);
            audioPlayer.setLooping(audioLooping);
            audioPlayer.setDataSource(src.trim());
            audioPlayer.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer mp) { audioReady = true; try { mp.start(); } catch (Throwable ignored) {} }
            });
            audioPlayer.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer mp, int w, int e) { audioReady = false; return true; }
            });
            audioPlayer.prepareAsync();
            return true;
        } catch (Throwable t) { mediaStop(); return false; }
    }

    private synchronized boolean mediaPause() {
        try { if (audioPlayer != null && audioReady && audioPlayer.isPlaying()) { audioPlayer.pause(); return true; } } catch (Throwable ignored) {}
        return false;
    }

    private synchronized boolean mediaResume() {
        try { if (audioPlayer != null && audioReady && !audioPlayer.isPlaying()) { audioPlayer.start(); return true; } } catch (Throwable ignored) {}
        return false;
    }

    private synchronized boolean mediaStop() {
        audioReady = false;
        if (audioPlayer != null) {
            try { if (audioPlayer.isPlaying()) audioPlayer.stop(); } catch (Throwable ignored) {}
            try { audioPlayer.release(); } catch (Throwable ignored) {}
            audioPlayer = null; return true;
        }
        return false;
    }

    private synchronized boolean mediaSeek(long ms) {
        try { if (audioPlayer != null && audioReady) { audioPlayer.seekTo((int) Math.max(0L, ms)); return true; } } catch (Throwable ignored) {}
        return false;
    }

    private synchronized boolean mediaLoop(boolean on) {
        audioLooping = on;
        if (audioPlayer != null) try { audioPlayer.setLooping(on); } catch (Throwable ignored) {}
        return true;
    }

    private synchronized boolean mediaPlaying() {
        try { return audioPlayer != null && audioReady && audioPlayer.isPlaying(); } catch (Throwable t) { return false; }
    }

    private synchronized long mediaPos() {
        try { return (audioPlayer != null && audioReady) ? (long) audioPlayer.getCurrentPosition() : 0L; } catch (Throwable t) { return 0L; }
    }

    private synchronized long mediaDuration() {
        try { return (audioPlayer != null && audioReady) ? (long) audioPlayer.getDuration() : 0L; } catch (Throwable t) { return 0L; }
    }

    private final PxCoreUiBridge.CallbackBridge uiCb = new PxCoreUiBridge.CallbackBridge() {
        @Override public void fireDirect(Object fn, Object arg) { fireDirectCallback(fn, arg); }
        @Override public void fireAsync(Object fn, Object arg) { fireAsyncCallback(fn, arg); }
        @Override public Object invokeSync(String fnName, Object arg) { return syncInvoker != null ? syncInvoker.call(fnName, arg) : null; }
        @Override public File resolveFile(String raw) { return PxCoreModules.this.resolveFile(raw); }
    };

    private Object dispatchDialog(String m, List<Object> a) { return uiBridge.dispatchDialog(m, a); }
    private Object dispatchAndroid(String m, List<Object> a) { return uiBridge.dispatchAndroid(m, a, widgets, uiCb); }
    public static Object javaInvokeMethod(Object target, String mName, Object[] args) { return PxCoreUiBridge.javaInvokeMethod(target, mName, args); }
    public static Object javaGetField(Object target, String fName) { return PxCoreUiBridge.javaGetField(target, fName); }
    public static boolean javaSetField(Object target, String fName, Object val) { return PxCoreUiBridge.javaSetField(target, fName, val); }

    private Object dispatchTimer(String m, List<Object> a) {
        if ("start".equals(m) && a.size() >= 2) {
            final String id = a.size() >= 3 ? PxVm.toStr(a.get(0)) : "default";
            final long ms = a.size() >= 3 ? PxVm.toLong(a.get(1)) : PxVm.toLong(a.get(0));
            final Object fn = a.size() >= 3 ? a.get(2) : a.get(1);
            return Boolean.valueOf(timerStart(id, ms, new Runnable() {
                @Override public void run() { fireDirectCallback(fn, null); }
            }));
        }
        if (("after".equals(m) || "baad".equals(m)) && a.size() >= 2) {
            final Object fn = a.get(1);
            return Boolean.valueOf(timerAfter(PxVm.toLong(a.get(0)), new Runnable() {
                @Override public void run() { fireDirectCallback(fn, null); }
            }));
        }
        if ("stop".equals(m)) return Boolean.valueOf(timerStop(a.isEmpty() ? "default" : PxVm.toStr(a.get(0))));
        if ("stopAll".equals(m)) { stopAllTimers(); return Boolean.TRUE; }
        if ("running".equals(m)) {
            String k = normTimerId(a.isEmpty() ? "default" : PxVm.toStr(a.get(0)));
            synchronized (timers) {
                TimerEntry e = timers.get(k);
                return Boolean.valueOf(e != null && e.active.get() && (e.future == null || !e.future.isCancelled()));
            }
        }
        return null;
    }

    private boolean timerStart(String id, long ms, final Runnable action) {
        if (timersDisposed || action == null) return false;
        final String key = normTimerId(id);
        long safeMs = Math.max(50L, Math.min(ms, 3600000L));
        synchronized (timers) {
            timerStopLocked(key);
            final TimerEntry e = new TimerEntry();
            timers.put(key, e);
            e.future = timerScheduler.scheduleAtFixedRate(new Runnable() {
                @Override public void run() {
                    if (timersDisposed || !e.active.get() || !e.busy.compareAndSet(false, true)) return;
                    tickDispatcher.dispatch(new Runnable() {
                        @Override public void run() {
                            try { if (!timersDisposed && e.active.get()) action.run(); }
                            finally { e.busy.set(false); }
                        }
                    });
                }
            }, safeMs, safeMs, TimeUnit.MILLISECONDS);
        }
        return true;
    }

    private boolean timerAfter(long ms, final Runnable action) {
        if (timersDisposed || action == null) return false;
        long safeMs = Math.max(10L, Math.min(ms, 3600000L));
        final String key = "__once_" + System.nanoTime();
        synchronized (timers) {
            final TimerEntry e = new TimerEntry();
            timers.put(key, e);
            e.future = timerScheduler.schedule(new Runnable() {
                @Override public void run() {
                    synchronized (timers) { timers.remove(key); }
                    if (timersDisposed || !e.active.get()) return;
                    tickDispatcher.dispatch(new Runnable() {
                        @Override public void run() { if (!timersDisposed && e.active.get()) action.run(); }
                    });
                }
            }, safeMs, TimeUnit.MILLISECONDS);
        }
        return true;
    }

    private boolean timerStop(String id) {
        synchronized (timers) { return timerStopLocked(normTimerId(id)); }
    }

    private boolean timerStopLocked(String key) {
        TimerEntry e = timers.remove(key);
        if (e == null) return false;
        e.active.set(false);
        if (e.future != null) e.future.cancel(false);
        return true;
    }

    public void stopAllTimers() {
        synchronized (timers) {
            for (TimerEntry e : timers.values()) {
                e.active.set(false);
                if (e.future != null) e.future.cancel(false);
            }
            timers.clear();
        }
    }

    private String normTimerId(String id) {
        return (id == null || id.trim().isEmpty()) ? "default" : id.trim();
    }

    private Object dispatchCanvas(String m, List<Object> a) {
        return uiBridge.dispatchCanvas(m, a, widgets, uiCb);
    }

    private void fireDirectCallback(Object fn, Object arg) {
        if (fn instanceof PxVm.PxCallable) {
            ((PxVm.PxCallable) fn).call(arg == null ? Collections.<Object>emptyList() : Collections.<Object>singletonList(arg));
        } else if (callbackInvoker != null && fn != null) {
            callbackInvoker.invoke(PxVm.toStr(fn), arg);
        }
    }

    private void fireAsyncCallback(final Object fn, final Object arg) {
        if (fn instanceof PxVm.PxCallable) {
            tickDispatcher.dispatch(new Runnable() {
                @Override public void run() { fireDirectCallback(fn, arg); }
            });
        } else if (callbackInvoker != null && fn != null) {
            callbackInvoker.invoke(PxVm.toStr(fn), arg);
        }
    }

    // ==================== 7. BUILT-IN HTTP SERVER, REGEX, DT, NAV ====================

    private Object dispatchServer(String m, List<Object> a) {
        if (("start".equals(m) || "chalu".equals(m)) && !a.isEmpty()) {
            int port = (int) PxVm.toLong(a.get(0));
            Object handler = a.size() >= 2 ? a.get(1) : null;
            return Boolean.valueOf(startHttpServer(port, handler));
        }
        if (("route".equals(m) || "rasta".equals(m)) && a.size() >= 3) {
            addHttpRoute(PxVm.toStr(a.get(0)).trim().toUpperCase(Locale.US), PxVm.toStr(a.get(1)), a.get(2));
            return Boolean.TRUE;
        }
        if ("get".equals(m) && a.size() >= 2) { addHttpRoute("GET", PxVm.toStr(a.get(0)), a.get(1)); return Boolean.TRUE; }
        if ("post".equals(m) && a.size() >= 2) { addHttpRoute("POST", PxVm.toStr(a.get(0)), a.get(1)); return Boolean.TRUE; }
        if ("put".equals(m) && a.size() >= 2) { addHttpRoute("PUT", PxVm.toStr(a.get(0)), a.get(1)); return Boolean.TRUE; }
        if (("del".equals(m) || "delete".equals(m)) && a.size() >= 2) { addHttpRoute("DELETE", PxVm.toStr(a.get(0)), a.get(1)); return Boolean.TRUE; }
        if (("serveStatic".equals(m) || "files".equals(m)) && a.size() >= 2) {
            String pref = PxVm.toStr(a.get(0)).trim();
            if (!pref.startsWith("/")) pref = "/" + pref;
            while (pref.length() > 1 && pref.endsWith("/")) pref = pref.substring(0, pref.length() - 1);
            httpStaticPrefix = pref;
            httpStaticDir = resolveFile(PxVm.toStr(a.get(1)));
            return Boolean.TRUE;
        }
        if ("clearRoutes".equals(m)) {
            synchronized (httpRoutes) { httpRoutes.clear(); }
            httpStaticPrefix = null;
            httpStaticDir = null;
            return Boolean.TRUE;
        }
        if ("stop".equals(m) || "band".equals(m)) { stopHttpServer(); return Boolean.TRUE; }
        if ("running".equals(m) || "chaluHai".equals(m)) return Boolean.valueOf(httpServerRunning);
        if ("port".equals(m)) return Long.valueOf(httpServerPort);
        if ("ip".equals(m)) return getLocalIpv4();
        return null;
    }

    private void addHttpRoute(String method, String pattern, Object handler) {
        synchronized (httpRoutes) {
            httpRoutes.add(new RouteEntry(method, pattern, handler));
        }
    }

    private RouteEntry matchHttpRoute(String method, String path, PxVm.PxMap paramsOut) {
        String clean = (path == null || path.isEmpty()) ? "/" : path;
        while (clean.length() > 1 && clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        String[] pSegs = "/".equals(clean) ? new String[0] : clean.substring(1).split("/");
        synchronized (httpRoutes) {
            for (int i = 0; i < httpRoutes.size(); i++) {
                RouteEntry re = httpRoutes.get(i);
                if (!"*".equals(re.method) && !"ANY".equals(re.method) && !re.method.equalsIgnoreCase(method)) continue;
                if (re.segs.length != pSegs.length) continue;
                boolean ok = true;
                PxVm.PxMap captured = new PxVm.PxMap();
                for (int k = 0; k < re.segs.length; k++) {
                    String pat = re.segs[k];
                    if (pat.startsWith(":")) {
                        captured.put(pat.substring(1), pSegs[k]);
                    } else if (!pat.equals(pSegs[k])) {
                        ok = false;
                        break;
                    }
                }
                if (ok) {
                    paramsOut.putAll(captured);
                    return re;
                }
            }
        }
        return null;
    }

    private synchronized boolean startHttpServer(int port, final Object handler) {
        stopHttpServer();
        int safePort = (port <= 0 || port > 65535) ? 8080 : port;
        try {
            final ServerSocket srv = new ServerSocket(safePort);
            httpServer = srv;
            httpServerPort = safePort;
            httpServerRunning = true;
            Thread acceptThread = new Thread(new Runnable() {
                @Override public void run() {
                    while (httpServerRunning && !srv.isClosed()) {
                        try {
                            final Socket client = srv.accept();
                            new Thread(new Runnable() {
                                @Override public void run() { handleHttpClient(client, handler); }
                            }).start();
                        } catch (Throwable ignored) {
                            if (!httpServerRunning) break;
                        }
                    }
                }
            });
            acceptThread.setDaemon(true);
            acceptThread.start();
            return true;
        } catch (Throwable t) {
            httpServerRunning = false;
            return false;
        }
    }

    private void handleHttpClient(Socket sock, Object fallbackHandler) {
        try {
            sock.setSoTimeout(10000);
            InputStream is = sock.getInputStream();
            BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
            String reqLine = br.readLine();
            if (reqLine == null || reqLine.trim().isEmpty()) return;
            String[] parts = reqLine.split(" ");
            String method = parts.length > 0 ? parts[0].toUpperCase(Locale.US) : "GET";
            String rawPath = parts.length > 1 ? parts[1] : "/";
            String path = rawPath;
            PxVm.PxMap query = new PxVm.PxMap();
            int qIdx = rawPath.indexOf('?');
            if (qIdx >= 0) {
                path = rawPath.substring(0, qIdx);
                String[] pairs = rawPath.substring(qIdx + 1).split("&");
                for (String pair : pairs) {
                    int eq = pair.indexOf('=');
                    if (eq > 0) query.put(pair.substring(0, eq), pair.substring(eq + 1));
                    else if (!pair.isEmpty()) query.put(pair, "");
                }
            }
            PxVm.PxMap headers = new PxVm.PxMap();
            int contentLen = 0;
            String line;
            while ((line = br.readLine()) != null && !line.isEmpty()) {
                int col = line.indexOf(':');
                if (col > 0) {
                    String hk = line.substring(0, col).trim().toLowerCase(Locale.US);
                    String hv = line.substring(col + 1).trim();
                    headers.put(hk, hv);
                    if ("content-length".equals(hk)) {
                        try { contentLen = Integer.parseInt(hv); } catch (Throwable ignored) {}
                    }
                }
            }
            if ("OPTIONS".equals(method)) {
                String cors = "HTTP/1.1 204 No Content\r\n"
                        + "Access-Control-Allow-Origin: *\r\n"
                        + "Access-Control-Allow-Methods: GET, POST, PUT, PATCH, DELETE, OPTIONS\r\n"
                        + "Access-Control-Allow-Headers: Content-Type, Authorization\r\n"
                        + "Content-Length: 0\r\nConnection: close\r\n\r\n";
                OutputStream os = sock.getOutputStream();
                os.write(cors.getBytes("UTF-8"));
                os.flush();
                return;
            }
            StringBuilder bodyBuf = new StringBuilder();
            if (contentLen > 0) {
                int toRead = Math.min(contentLen, 1048576);
                char[] cb = new char[Math.min(4096, toRead)];
                int rem = toRead;
                while (rem > 0) {
                    int n = br.read(cb, 0, Math.min(cb.length, rem));
                    if (n < 0) break;
                    bodyBuf.append(cb, 0, n);
                    rem -= n;
                }
            }
            String bodyStr = bodyBuf.toString();
            String trimBody = bodyStr.trim();
            Object parsedJson = (trimBody.startsWith("{") || trimBody.startsWith("[")) ? jsonParse(trimBody) : null;

            PxVm.PxMap params = new PxVm.PxMap();
            RouteEntry matched = matchHttpRoute(method, path, params);

            // Serve static file if configured and no explicit API route matched
            if (matched == null && "GET".equals(method) && httpStaticPrefix != null && httpStaticDir != null
                    && (path.equals(httpStaticPrefix) || path.startsWith(httpStaticPrefix + "/"))) {
                String rel = path.substring(httpStaticPrefix.length()).replaceAll("^/+", "");
                if (rel.isEmpty()) rel = "index.html";
                if (!rel.contains("..")) {
                    File sf = new File(httpStaticDir, rel);
                    if (sf.isFile()) {
                        byte[] raw = fsReadBytes(sf.getAbsolutePath()).data;
                        String ct = guessMimeType(sf.getName());
                        String hdr = "HTTP/1.1 200 OK\r\nContent-Type: " + ct
                                + "\r\nContent-Length: " + raw.length
                                + "\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n";
                        OutputStream os = sock.getOutputStream();
                        os.write(hdr.getBytes("UTF-8"));
                        os.write(raw);
                        os.flush();
                        return;
                    }
                }
            }

            Object targetHandler = (matched != null) ? matched.handler : fallbackHandler;
            PxVm.PxMap req = new PxVm.PxMap();
            req.put("method", method);
            req.put("path", path);
            req.put("rawPath", rawPath);
            req.put("params", params);
            req.put("query", query);
            req.put("headers", headers);
            req.put("body", bodyStr);
            req.put("json", parsedJson);
            req.put("ip", sock.getInetAddress() != null ? sock.getInetAddress().getHostAddress() : "");

            Object res;
            if (targetHandler == null) {
                PxVm.PxMap nf = new PxVm.PxMap();
                nf.put("status", Long.valueOf(404L));
                PxVm.PxMap eb = new PxVm.PxMap();
                eb.put("error", "Route not found: " + method + " " + path);
                nf.put("body", eb);
                res = nf;
            } else if (targetHandler instanceof PxVm.PxCallable) {
                res = ((PxVm.PxCallable) targetHandler).call(Collections.<Object>singletonList(req));
            } else if (syncInvoker != null) {
                res = syncInvoker.call(PxVm.toStr(targetHandler), req);
            } else {
                res = "";
            }

            int status = 200;
            String contentType = "text/plain; charset=UTF-8";
            String resBody;
            if (res instanceof Map && (((Map<?, ?>) res).containsKey("status") || ((Map<?, ?>) res).containsKey("body"))) {
                Map<?, ?> rm = (Map<?, ?>) res;
                if (rm.containsKey("status")) status = (int) PxVm.toLong(rm.get("status"));
                if (rm.containsKey("type")) contentType = PxVm.toStr(rm.get("type"));
                Object rb = rm.get("body");
                if (rb instanceof Map || rb instanceof List) {
                    resBody = jsonStringify(rb);
                    if (!rm.containsKey("type")) contentType = "application/json; charset=UTF-8";
                } else {
                    resBody = PxVm.toStr(rb);
                    if (!rm.containsKey("type") && resBody.trim().startsWith("<")) contentType = "text/html; charset=UTF-8";
                }
            } else if (res instanceof Map || res instanceof List) {
                resBody = jsonStringify(res);
                contentType = "application/json; charset=UTF-8";
            } else {
                resBody = PxVm.toStr(res);
                if (resBody.trim().startsWith("<")) contentType = "text/html; charset=UTF-8";
            }

            byte[] outBytes = resBody.getBytes("UTF-8");
            String hdr = "HTTP/1.1 " + status + " OK\r\n"
                    + "Content-Type: " + contentType + "\r\n"
                    + "Content-Length: " + outBytes.length + "\r\n"
                    + "Access-Control-Allow-Origin: *\r\n"
                    + "Connection: close\r\n\r\n";
            OutputStream os = sock.getOutputStream();
            os.write(hdr.getBytes("UTF-8"));
            os.write(outBytes);
            os.flush();
        } catch (Throwable ignored) {
        } finally {
            try { sock.close(); } catch (Throwable ignored) {}
        }
    }

    private static String guessMimeType(String name) {
        String l = name == null ? "" : name.toLowerCase(Locale.US);
        if (l.endsWith(".html") || l.endsWith(".htm")) return "text/html; charset=UTF-8";
        if (l.endsWith(".css")) return "text/css; charset=UTF-8";
        if (l.endsWith(".js")) return "application/javascript; charset=UTF-8";
        if (l.endsWith(".json")) return "application/json; charset=UTF-8";
        if (l.endsWith(".svg")) return "image/svg+xml";
        if (l.endsWith(".png")) return "image/png";
        if (l.endsWith(".jpg") || l.endsWith(".jpeg")) return "image/jpeg";
        return "application/octet-stream";
    }

    private synchronized void stopHttpServer() {
        httpServerRunning = false;
        httpServerPort = 0;
        ServerSocket srv = httpServer;
        httpServer = null;
        if (srv != null) try { srv.close(); } catch (Throwable ignored) {}
    }

    private String getLocalIpv4() { return PxCoreExtras.getLocalIpv4(); }
    private Object dispatchRegex(String m, List<Object> a) { return PxCoreExtras.dispatchRegex(m, a); }
    private Object dispatchDt(String m, List<Object> a) { return PxCoreExtras.dispatchDt(m, a); }

    private Object dispatchNav(String m, List<Object> a) {
        NavBridge nb = navBridge;
        if (nb == null) return null;
        if (("go".equals(m) || "jao".equals(m)) && !a.isEmpty()) { nb.go(PxVm.toStr(a.get(0)), a.size() >= 2 ? a.get(1) : null); return Boolean.TRUE; }
        if ("back".equals(m)) return Boolean.valueOf(nb.back());
        if ("arg".equals(m)) return nb.arg();
        if ("current".equals(m)) return nb.current();
        if ("canBack".equals(m)) return Boolean.valueOf(nb.canBack());
        return null;
    }

    private Object dispatchSock(String m, List<Object> a) {
        checkCapability("net", a.isEmpty() ? "" : PxVm.toStr(a.get(0)));
        return PxCoreExtras.dispatchSock(m, a);
    }
    private Object dispatchData(String m, List<Object> a) { return PxCoreExtras.dispatchData(m, a); }
    private Object dispatchXml(String m, List<Object> a) { return PxCoreExtras.dispatchXml(m, a); }

    public void shutdown() {
        cancelNet();
        stopHttpServer();
        wsClient.closeAll();
        timersDisposed = true;
        stopAllTimers();
        timerScheduler.shutdownNow();
        mediaStop();
        uiBridge.dlgClose();
        fastDb.flushIfOpen();
 if (dbHelper != null) try { dbHelper.close(); } catch (Throwable ignored) {}
        if (torchOn) hwTorch(false);
        releaseHardware();
    }

    private Object doCli(String m, List<Object> a) {
        if ("args".equals(m)) { PxVm.PxList l = new PxVm.PxList(); l.addAll(cliArgs); return l; }
        if ("count".equals(m) || "len".equals(m)) return Long.valueOf(cliArgs.size());
        if ("arg".equals(m)) {
            int idx = a.isEmpty() ? 0 : (int) PxVm.toLong(a.get(0));
            String def = a.size() >= 2 ? PxVm.toStr(a.get(1)) : "";
            return (idx >= 0 && idx < cliArgs.size()) ? cliArgs.get(idx) : def;
        }
        if ("has".equals(m) && !a.isEmpty()) return Boolean.valueOf(cliArgs.contains(PxVm.toStr(a.get(0))));
        if ("flag".equals(m) && !a.isEmpty()) {
            String key = PxVm.toStr(a.get(0));
            String def = a.size() >= 2 ? PxVm.toStr(a.get(1)) : "";
            for (int i = 0; i < cliArgs.size(); i++) {
                String cur = cliArgs.get(i);
                if (cur.equals(key) && i + 1 < cliArgs.size()) return cliArgs.get(i + 1);
                if (cur.startsWith(key + "=")) return cur.substring(key.length() + 1);
            }
            return def;
        }
        return null;
    }

    private Object doStr(String m, List<Object> a) {
        String s = a.isEmpty() ? "" : PxVm.toStr(a.get(0));
        if ("lines".equals(m)) {
            PxVm.PxList o = new PxVm.PxList();
            String[] ps = s.replace("\r\n", "\n").replace("\r", "\n").split("\n", -1);
            Collections.addAll(o, ps);
            return o;
        }
        if ("isDigit".equals(m)) { if (s.isEmpty()) return Boolean.FALSE; char c = s.charAt(0); return Boolean.valueOf(c >= '0' && c <= '9'); }
        if ("isAlpha".equals(m)) { if (s.isEmpty()) return Boolean.FALSE; char c = s.charAt(0); return Boolean.valueOf((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_'); }
        if ("isAlnum".equals(m)) { if (s.isEmpty()) return Boolean.FALSE; char c = s.charAt(0); return Boolean.valueOf((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_'); }
        if ("isSpace".equals(m)) { if (s.isEmpty()) return Boolean.FALSE; char c = s.charAt(0); return Boolean.valueOf(c == ' ' || c == '\t' || c == '\r' || c == '\n'); }
        if ("reverse".equals(m)) return new StringBuilder(s).reverse().toString();
        if ("repeat".equals(m)) { int n = a.size() >= 2 ? Math.max(0, (int) PxVm.toLong(a.get(1))) : 1; StringBuilder sb = new StringBuilder(); for (int i = 0; i < n; i++) sb.append(s); return sb.toString(); }
        if ("join".equals(m) && !a.isEmpty() && a.get(0) instanceof List) {
            List<?> ls = (List<?>) a.get(0); String sep = a.size() >= 2 ? PxVm.toStr(a.get(1)) : "";
            StringBuilder sb = new StringBuilder(); for (int i = 0; i < ls.size(); i++) { if (i > 0) sb.append(sep); sb.append(PxVm.toStr(ls.get(i))); } return sb.toString();
        }
        if ("split".equals(m) && a.size() >= 2) { PxVm.PxList o = new PxVm.PxList(); Collections.addAll(o, s.split(java.util.regex.Pattern.quote(PxVm.toStr(a.get(1))), -1)); return o; }
        if ("replace".equals(m) && a.size() >= 3) return s.replace(PxVm.toStr(a.get(1)), PxVm.toStr(a.get(2)));
        if ("trim".equals(m)) return s.trim();
        if ("upper".equals(m)) return s.toUpperCase(Locale.US);
        if ("lower".equals(m)) return s.toLowerCase(Locale.US);
        if ("startsWith".equals(m) && a.size() >= 2) return Boolean.valueOf(s.startsWith(PxVm.toStr(a.get(1))));
        if ("endsWith".equals(m) && a.size() >= 2) return Boolean.valueOf(s.endsWith(PxVm.toStr(a.get(1))));
        if ("contains".equals(m) && a.size() >= 2) return Boolean.valueOf(s.contains(PxVm.toStr(a.get(1))));
        if ("indexOf".equals(m) && a.size() >= 2) return Long.valueOf(s.indexOf(PxVm.toStr(a.get(1))));
        if ("substr".equals(m) && a.size() >= 2) {
            int st = (int) Math.max(0L, Math.min((long) s.length(), PxVm.toLong(a.get(1))));
            int en = a.size() >= 3 ? (int) Math.max((long) st, Math.min((long) s.length(), PxVm.toLong(a.get(2)))) : s.length();
            return s.substring(st, en);
        }
        return null;
    }

    private static long binByteAt(Object src, int idx) {
        if (src instanceof PxVm.PxBytes) return ((PxVm.PxBytes) src).get(idx);
        if (src instanceof List) { List<?> l = (List<?>) src; return (idx >= 0 && idx < l.size()) ? (PxVm.toLong(l.get(idx)) & 0xFFL) : 0L; }
        return 0L;
    }

    private Object doBin(String m, List<Object> a) {
        if ("strBytes".equals(m)) {
            PxVm.PxList o = new PxVm.PxList();
            try { byte[] bs = (a.isEmpty() ? "" : PxVm.toStr(a.get(0))).getBytes("UTF-8"); for (byte b : bs) o.add(Long.valueOf(b & 0xFFL)); } catch (Throwable ignored) {}
            return o;
        }
        if ("bytesStr".equals(m) || "fromBytes".equals(m)) {
            if (a.isEmpty()) return "";
            Object d = a.get(0);
            if (d instanceof PxVm.PxBytes) return ((PxVm.PxBytes) d).toText();
            if (d instanceof List) {
                List<?> ls = (List<?>) d; byte[] raw = new byte[ls.size()];
                for (int i = 0; i < ls.size(); i++) raw[i] = (byte) (PxVm.toLong(ls.get(i)) & 0xFFL);
                try { return new String(raw, "UTF-8"); } catch (Throwable t) { return ""; }
            }
            return PxVm.toStr(d);
        }
        if ("u8".equals(m)) { PxVm.PxList o = new PxVm.PxList(); long v = a.isEmpty() ? 0L : PxVm.toLong(a.get(0)); o.add(Long.valueOf(v & 0xFFL)); return o; }
        if ("u16be".equals(m) || "u16le".equals(m)) {
            PxVm.PxList o = new PxVm.PxList(); long v = a.isEmpty() ? 0L : PxVm.toLong(a.get(0));
            if ("u16be".equals(m)) { o.add(Long.valueOf((v >> 8) & 0xFFL)); o.add(Long.valueOf(v & 0xFFL)); }
            else { o.add(Long.valueOf(v & 0xFFL)); o.add(Long.valueOf((v >> 8) & 0xFFL)); }
            return o;
        }
        if ("u32be".equals(m) || "u32le".equals(m)) {
            PxVm.PxList o = new PxVm.PxList(); long v = a.isEmpty() ? 0L : PxVm.toLong(a.get(0));
            if ("u32be".equals(m)) { o.add(Long.valueOf((v >> 24) & 0xFFL)); o.add(Long.valueOf((v >> 16) & 0xFFL)); o.add(Long.valueOf((v >> 8) & 0xFFL)); o.add(Long.valueOf(v & 0xFFL)); }
            else { o.add(Long.valueOf(v & 0xFFL)); o.add(Long.valueOf((v >> 8) & 0xFFL)); o.add(Long.valueOf((v >> 16) & 0xFFL)); o.add(Long.valueOf((v >> 24) & 0xFFL)); }
            return o;
        }
        if ("u64be".equals(m) || "u64le".equals(m) || "f64be".equals(m)) {
            PxVm.PxList o = new PxVm.PxList();
            long v = "f64be".equals(m) ? Double.doubleToRawLongBits(a.isEmpty() ? 0.0 : PxVm.toDouble(a.get(0))) : (a.isEmpty() ? 0L : PxVm.toLong(a.get(0)));
            if ("u64le".equals(m)) { for (int s = 0; s < 64; s += 8) o.add(Long.valueOf((v >>> s) & 0xFFL)); }
            else { for (int s = 56; s >= 0; s -= 8) o.add(Long.valueOf((v >>> s) & 0xFFL)); }
            return o;
        }
        if ("readU16be".equals(m) && a.size() >= 2) { int o = (int) PxVm.toLong(a.get(1)); return Long.valueOf((binByteAt(a.get(0), o) << 8) | binByteAt(a.get(0), o + 1)); }
        if ("readU16le".equals(m) && a.size() >= 2) { int o = (int) PxVm.toLong(a.get(1)); return Long.valueOf(binByteAt(a.get(0), o) | (binByteAt(a.get(0), o + 1) << 8)); }
        if ("readU32be".equals(m) && a.size() >= 2) { int o = (int) PxVm.toLong(a.get(1)); return Long.valueOf((binByteAt(a.get(0), o) << 24) | (binByteAt(a.get(0), o + 1) << 16) | (binByteAt(a.get(0), o + 2) << 8) | binByteAt(a.get(0), o + 3)); }
        if ("readU32le".equals(m) && a.size() >= 2) { int o = (int) PxVm.toLong(a.get(1)); return Long.valueOf(binByteAt(a.get(0), o) | (binByteAt(a.get(0), o + 1) << 8) | (binByteAt(a.get(0), o + 2) << 16) | (binByteAt(a.get(0), o + 3) << 24)); }
        if ("hex".equals(m) && !a.isEmpty()) {
            Object d = a.get(0); char[] hx = "0123456789abcdef".toCharArray(); StringBuilder sb = new StringBuilder();
            if (d instanceof PxVm.PxBytes) return ((PxVm.PxBytes) d).toHex();
            if (d instanceof List) { for (Object x : (List<?>) d) { int v = (int) (PxVm.toLong(x) & 0xFFL); sb.append(hx[v >>> 4]).append(hx[v & 0x0F]); } return sb.toString(); }
            return PxCoreExtras.toHexStr(PxVm.toStr(d));
        }
        return null;
    }

}
