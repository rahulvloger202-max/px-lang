package com.primx.px.dex;

import com.primx.px.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import java.io.ByteArrayInputStream;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

public final class PxApkPacker {

    private static final int ATTR_THEME = 0x01010000, ATTR_LABEL = 0x01010001, ATTR_ICON = 0x01010002, ATTR_NAME = 0x01010003;
    private static final int ATTR_EXPORTED = 0x01010010, ATTR_MIN_SDK = 0x0101020c;
    private static final int ATTR_VERSION_CODE = 0x0101021b, ATTR_VERSION_NAME = 0x0101021c, ATTR_TARGET_SDK = 0x01010270;
    private static final int SIG_ALG_RSA_PKCS1_SHA256 = 0x0103, APK_SIG_V2_BLOCK_ID = 0x7109871a;
    private static final byte[] APK_SIG_MAGIC = "APK Sig Block 42".getBytes(StandardCharsets.US_ASCII);

    private static final class AxmlAttr implements Comparable<AxmlAttr> {
        final int nsIdx, nameIdx, rawValIdx, type, data, resId;
        AxmlAttr(int nsIdx, int nameIdx, int rawValIdx, int type, int data, int resId) {
            this.nsIdx = nsIdx; this.nameIdx = nameIdx; this.rawValIdx = rawValIdx;
            this.type = type; this.data = data; this.resId = resId;
        }
        @Override public int compareTo(AxmlAttr o) {
            return Integer.compare(resId == 0 ? Integer.MAX_VALUE : resId, o.resId == 0 ? Integer.MAX_VALUE : o.resId);
        }
    }

    private static final class ZipBuild {
        final byte[] beforeCd, cdBytes; final int entryCount;
        ZipBuild(byte[] beforeCd, byte[] cdBytes, int entryCount) {
            this.beforeCd = beforeCd; this.cdBytes = cdBytes; this.entryCount = entryCount;
        }
    }

    private static final class SigningMaterial {
        final PrivateKey privateKey; final PublicKey publicKey; final byte[] certDer;
        SigningMaterial(PrivateKey priv, PublicKey pub, byte[] certDer) {
            this.privateKey = priv; this.publicKey = pub; this.certDer = certDer;
        }
    }

    private PxApkPacker() {
    }

    public static byte[] loadRuntimeShellDex(Context ctx) {
        if (ctx == null) return null;
        File local = new File(new File(ctx.getFilesDir(), "px_runtime"), "px_shell.dex");
        if (local.isFile()) { try { return readBytes(local); } catch (Throwable ignored) {} }
        try (InputStream is = ctx.getAssets().open("px_shell.dex"); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096]; int n;
            while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
            return bos.toByteArray();
        } catch (Throwable ignored) { return null; }
    }

    public static PxProjectCompiler.PackResult buildSignedApk(Context ctx, PxProjectCompiler.PackConfig cfg, File outApk) {
        long t0 = System.currentTimeMillis();
        try {
            if (cfg == null || outApk == null) return new PxProjectCompiler.PackResult(false, "Invalid pack config", null, 0L);
            if (cfg.classesDex == null || cfg.classesDex.length == 0) return new PxProjectCompiler.PackResult(false, "Missing runtime shell classes.dex", null, 0L);
            Map<String, byte[]> entries = new LinkedHashMap<String, byte[]>();
            entries.put("AndroidManifest.xml", buildBinaryManifest(cfg));
            if (cfg.appIconPng != null && cfg.appIconPng.length > 0) {
                entries.put("resources.arsc", buildMinimalArsc(cfg.packageName));
                entries.put("res/mipmap-xxhdpi/ic_launcher.png", cfg.appIconPng);
            }
            entries.put("classes.dex", cfg.classesDex);
            if (cfg.pxBytecode != null && cfg.pxBytecode.length > 0) entries.put("assets/app.pxb", cfg.pxBytecode);
            if (cfg.pxSource != null && !cfg.pxSource.isEmpty()) entries.put("assets/main.px", cfg.pxSource.getBytes(StandardCharsets.UTF_8));
            if (cfg.nativeArm64So != null && cfg.nativeArm64So.length > 0) entries.put("lib/arm64-v8a/libpx_native.so", cfg.nativeArm64So);
            for (Map.Entry<String, byte[]> e : cfg.extraEntries.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) entries.put(e.getKey(), e.getValue());
            }
            byte[] signedApk = signApkV2(buildZipAligned(entries), loadOrCreateDebugKey(ctx));
            if (outApk.getParentFile() != null && !outApk.getParentFile().exists()) outApk.getParentFile().mkdirs();
            writeBytes(outApk, signedApk);
            long ms = System.currentTimeMillis() - t0;
            return new PxProjectCompiler.PackResult(true, "APK packed & v2-signed in " + ms + " ms (" + signedApk.length + " bytes)", outApk, ms);
        } catch (Throwable t) {
            String err = (t.getMessage() != null && !t.getMessage().isEmpty()) ? t.getMessage() : t.getClass().getSimpleName();
            return new PxProjectCompiler.PackResult(false, "APK Pack Error: " + err, null, System.currentTimeMillis() - t0);
        }
    }

    private static byte[] buildBinaryManifest(PxProjectCompiler.PackConfig cfg) throws IOException {
        List<String> pool = new ArrayList<String>(Arrays.asList("theme", "label", "name", "exported", "minSdkVersion", "versionCode", "versionName", "targetSdkVersion", "icon"));
        int[] resIds = new int[] { ATTR_THEME, ATTR_LABEL, ATTR_NAME, ATTR_EXPORTED, ATTR_MIN_SDK, ATTR_VERSION_CODE, ATTR_VERSION_NAME, ATTR_TARGET_SDK, ATTR_ICON };
        int iAnd = internStr(pool, "android"), iUri = internStr(pool, "http://schemas.android.com/apk/res/android");
        int iMan = internStr(pool, "manifest"), iPkgA = internStr(pool, "package"), iPkgV = internStr(pool, cfg.packageName);
        int iVerV = internStr(pool, cfg.versionName), iSdk = internStr(pool, "uses-sdk"), iPerm = internStr(pool, "uses-permission");
        int iApp = internStr(pool, "application"), iLbl = internStr(pool, cfg.appName), iAct = internStr(pool, "activity");
        int iActN = internStr(pool, cfg.mainActivity), iIf = internStr(pool, "intent-filter"), iAction = internStr(pool, "action");
        int iMain = internStr(pool, "android.intent.action.MAIN"), iCat = internStr(pool, "category"), iLch = internStr(pool, "android.intent.category.LAUNCHER");
        int iSvc = cfg.hasBackgroundService ? internStr(pool, "service") : -1;
        int iSvcN = cfg.hasBackgroundService ? internStr(pool, ".PxService") : -1;
        List<Integer> pIdx = new ArrayList<Integer>();
        for (String p : cfg.permissions) if (p != null && !p.trim().isEmpty()) pIdx.add(Integer.valueOf(internStr(pool, p.trim())));
        ByteArrayOutputStream xml = new ByteArrayOutputStream();
        writeNs(xml, 0x0100, iAnd, iUri);
        writeStartTag(xml, iMan, Arrays.asList(new AxmlAttr(iUri, 5, -1, 0x10, cfg.versionCode, ATTR_VERSION_CODE),
                new AxmlAttr(iUri, 6, iVerV, 0x03, iVerV, ATTR_VERSION_NAME), new AxmlAttr(-1, iPkgA, iPkgV, 0x03, iPkgV, 0)));
        writeStartTag(xml, iSdk, Arrays.asList(new AxmlAttr(iUri, 4, -1, 0x10, cfg.minSdk, ATTR_MIN_SDK), new AxmlAttr(iUri, 7, -1, 0x10, cfg.targetSdk, ATTR_TARGET_SDK)));
        writeEndTag(xml, iSdk);
        for (Integer pi : pIdx) { writeStartTag(xml, iPerm, Collections.singletonList(new AxmlAttr(iUri, 2, pi.intValue(), 0x03, pi.intValue(), ATTR_NAME))); writeEndTag(xml, iPerm); }
        List<AxmlAttr> appAttrs = new ArrayList<AxmlAttr>();
        appAttrs.add(new AxmlAttr(iUri, 0, -1, 0x01, 0x01030224, ATTR_THEME));
        appAttrs.add(new AxmlAttr(iUri, 1, iLbl, 0x03, iLbl, ATTR_LABEL));
        if (cfg.appIconPng != null && cfg.appIconPng.length > 0) {
            appAttrs.add(new AxmlAttr(iUri, 8, -1, 0x01, 0x7f010000, ATTR_ICON));
        }
        writeStartTag(xml, iApp, appAttrs);
        writeStartTag(xml, iAct, Arrays.asList(new AxmlAttr(iUri, 2, iActN, 0x03, iActN, ATTR_NAME), new AxmlAttr(iUri, 3, -1, 0x12, -1, ATTR_EXPORTED)));
        writeStartTag(xml, iIf, Collections.<AxmlAttr>emptyList());
        writeStartTag(xml, iAction, Collections.singletonList(new AxmlAttr(iUri, 2, iMain, 0x03, iMain, ATTR_NAME))); writeEndTag(xml, iAction);
        writeStartTag(xml, iCat, Collections.singletonList(new AxmlAttr(iUri, 2, iLch, 0x03, iLch, ATTR_NAME))); writeEndTag(xml, iCat);
        writeEndTag(xml, iIf); writeEndTag(xml, iAct);
        if (cfg.hasBackgroundService) {
            writeStartTag(xml, iSvc, Arrays.asList(new AxmlAttr(iUri, 2, iSvcN, 0x03, iSvcN, ATTR_NAME), new AxmlAttr(iUri, 3, -1, 0x12, 0, ATTR_EXPORTED)));
            writeEndTag(xml, iSvc);
        }
        writeEndTag(xml, iApp); writeEndTag(xml, iMan);
        writeNs(xml, 0x0101, iAnd, iUri);
        byte[] sp = buildStringPoolChunk(pool), rm = buildResMapChunk(resIds), body = xml.toByteArray();
        int tot = 8 + sp.length + rm.length + body.length;
        return ByteBuffer.allocate(tot).order(ByteOrder.LITTLE_ENDIAN).putShort((short) 0x0003).putShort((short) 8).putInt(tot).put(sp).put(rm).put(body).array();
    }

    private static int internStr(List<String> p, String s) { int i = p.indexOf(s); if (i >= 0) return i; p.add(s); return p.size() - 1; }

    private static byte[] buildStringPoolChunk(List<String> pool) {
        int n = pool.size(); int[] offs = new int[n]; ByteArrayOutputStream data = new ByteArrayOutputStream();
        for (int i = 0; i < n; i++) {
            offs[i] = data.size(); String s = pool.get(i); writeU16Le(data, s.length());
            for (int c = 0; c < s.length(); c++) writeU16Le(data, s.charAt(c)); writeU16Le(data, 0);
        }
        while ((data.size() % 4) != 0) data.write(0);
        byte[] sd = data.toByteArray(); int ss = 28 + n * 4, cs = ss + sd.length;
        ByteBuffer bb = ByteBuffer.allocate(cs).order(ByteOrder.LITTLE_ENDIAN).putShort((short) 1).putShort((short) 28).putInt(cs).putInt(n).putInt(0).putInt(0).putInt(ss).putInt(0);
        for (int o : offs) bb.putInt(o);
        return bb.put(sd).array();
    }

    private static byte[] buildResMapChunk(int[] ids) {
        int sz = 8 + ids.length * 4;
        ByteBuffer bb = ByteBuffer.allocate(sz).order(ByteOrder.LITTLE_ENDIAN).putShort((short) 0x0180).putShort((short) 8).putInt(sz);
        for (int id : ids) bb.putInt(id);
        return bb.array();
    }

    private static void writeNs(ByteArrayOutputStream o, int type, int p, int u) throws IOException {
        o.write(ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).putShort((short) type).putShort((short) 16).putInt(24).putInt(1).putInt(-1).putInt(p).putInt(u).array());
    }

    private static void writeStartTag(ByteArrayOutputStream o, int nameIdx, List<AxmlAttr> raw) throws IOException {
        List<AxmlAttr> as = new ArrayList<AxmlAttr>(raw); Collections.sort(as);
        int sz = 36 + as.size() * 20;
        ByteBuffer bb = ByteBuffer.allocate(sz).order(ByteOrder.LITTLE_ENDIAN).putShort((short) 0x0102).putShort((short) 16).putInt(sz).putInt(1).putInt(-1).putInt(-1).putInt(nameIdx)
                .putShort((short) 20).putShort((short) 20).putShort((short) as.size()).putShort((short) 0).putShort((short) 0).putShort((short) 0);
        for (AxmlAttr a : as) bb.putInt(a.nsIdx).putInt(a.nameIdx).putInt(a.rawValIdx).putShort((short) 8).put((byte) 0).put((byte) a.type).putInt(a.data);
        o.write(bb.array());
    }

    private static void writeEndTag(ByteArrayOutputStream o, int nameIdx) throws IOException {
        o.write(ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).putShort((short) 0x0103).putShort((short) 16).putInt(24).putInt(1).putInt(-1).putInt(-1).putInt(nameIdx).array());
    }

    private static ZipBuild buildZipAligned(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream(), cd = new ByteArrayOutputStream();
        int count = 0;
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            String name = e.getKey(); byte[] raw = e.getValue(), nb = name.getBytes(StandardCharsets.UTF_8);
            CRC32 c32 = new CRC32(); c32.update(raw); int crc = (int) c32.getValue();
            boolean store = name.endsWith(".so") || name.endsWith(".arsc");
            int meth = store ? 0 : 8; byte[] pay = store ? raw : deflateRaw(raw);
            int loc = body.size(), extra = 0;
            if (store) { int al = name.endsWith(".so") ? 16384 : 4; extra = (al - ((loc + 30 + nb.length) % al)) % al; }
            body.write(ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN).putInt(0x04034b50).putShort((short) 20).putShort((short) 0).putShort((short) meth)
                    .putShort((short) 0).putShort((short) 0x5421).putInt(crc).putInt(pay.length).putInt(raw.length).putShort((short) nb.length).putShort((short) extra).array());
            body.write(nb); if (extra > 0) body.write(new byte[extra]); body.write(pay);
            cd.write(ByteBuffer.allocate(46).order(ByteOrder.LITTLE_ENDIAN).putInt(0x02014b50).putShort((short) 20).putShort((short) 20).putShort((short) 0).putShort((short) meth)
                    .putShort((short) 0).putShort((short) 0x5421).putInt(crc).putInt(pay.length).putInt(raw.length).putShort((short) nb.length)
                    .putShort((short) 0).putShort((short) 0).putShort((short) 0).putShort((short) 0).putInt(0).putInt(loc).array());
            cd.write(nb); count++;
        }
        return new ZipBuild(body.toByteArray(), cd.toByteArray(), count);
    }

    private static byte[] deflateRaw(byte[] in) {
        Deflater d = new Deflater(Deflater.DEFAULT_COMPRESSION, true); d.setInput(in); d.finish();
        ByteArrayOutputStream o = new ByteArrayOutputStream(Math.max(64, in.length / 2)); byte[] b = new byte[4096];
        while (!d.finished()) { int n = d.deflate(b); if (n > 0) o.write(b, 0, n); else break; }
        d.end(); return o.toByteArray();
    }

    private static byte[] buildEocd(int cnt, int cdSz, int cdOff) {
        return ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN).putInt(0x06054b50).putShort((short) 0).putShort((short) 0)
                .putShort((short) cnt).putShort((short) cnt).putInt(cdSz).putInt(cdOff).putShort((short) 0).array();
    }

    private static byte[] signApkV2(ZipBuild zip, SigningMaterial key) throws Exception {
        byte[] digest = computeChunkedSha256(zip.beforeCd, zip.cdBytes, buildEocd(zip.entryCount, zip.cdBytes.length, zip.beforeCd.length));
        ByteArrayOutputStream di = new ByteArrayOutputStream(); writeU32Le(di, SIG_ALG_RSA_PKCS1_SHA256); writeLenPrefixed(di, digest);
        ByteArrayOutputStream sd = new ByteArrayOutputStream(); writeLenPrefixed(sd, wrapLenPrefixed(di.toByteArray())); writeLenPrefixed(sd, wrapLenPrefixed(key.certDer)); writeU32Le(sd, 0);
        byte[] signedData = sd.toByteArray();
        Signature sig = Signature.getInstance("SHA256withRSA"); sig.initSign(key.privateKey); sig.update(signedData);
        ByteArrayOutputStream si = new ByteArrayOutputStream(); writeU32Le(si, SIG_ALG_RSA_PKCS1_SHA256); writeLenPrefixed(si, sig.sign());
        ByteArrayOutputStream sn = new ByteArrayOutputStream(); writeLenPrefixed(sn, signedData); writeLenPrefixed(sn, wrapLenPrefixed(si.toByteArray())); writeLenPrefixed(sn, key.publicKey.getEncoded());
        byte[] v2 = wrapLenPrefixed(wrapLenPrefixed(sn.toByteArray()));
        long pairLen = 4L + v2.length, blkSz = 8L + pairLen + 24L;
        byte[] sb = ByteBuffer.allocate((int) (8L + blkSz)).order(ByteOrder.LITTLE_ENDIAN).putLong(blkSz).putLong(pairLen).putInt(APK_SIG_V2_BLOCK_ID).put(v2).putLong(blkSz).put(APK_SIG_MAGIC).array();
        byte[] eocd = buildEocd(zip.entryCount, zip.cdBytes.length, zip.beforeCd.length + sb.length);
        ByteArrayOutputStream out = new ByteArrayOutputStream(zip.beforeCd.length + sb.length + zip.cdBytes.length + eocd.length);
        out.write(zip.beforeCd); out.write(sb); out.write(zip.cdBytes); out.write(eocd);
        return out.toByteArray();
    }

    private static byte[] computeChunkedSha256(byte[] s1, byte[] s2, byte[] s3) throws Exception {
        List<byte[]> ds = new ArrayList<byte[]>();
        hashChunks(s1, ds); hashChunks(s2, ds); hashChunks(s3, ds);
        MessageDigest top = MessageDigest.getInstance("SHA-256");
        top.update(ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN).put((byte) 0x5a).putInt(ds.size()).array());
        for (byte[] d : ds) top.update(d);
        return top.digest();
    }

    private static void hashChunks(byte[] data, List<byte[]> out) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        ByteBuffer hdr = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN);
        for (int off = 0; off < data.length; off += 1048576) {
            int len = Math.min(1048576, data.length - off);
            md.reset(); hdr.clear(); hdr.put((byte) 0xa5).putInt(len);
            md.update(hdr.array()); md.update(data, off, len); out.add(md.digest());
        }
    }

    private static SigningMaterial loadOrCreateDebugKey(Context ctx) throws Exception {
        File dir = ctx != null ? new File(ctx.getFilesDir(), "px_signing") : null;
        File pf = dir != null ? new File(dir, "debug_priv.pk8") : null;
        File uf = dir != null ? new File(dir, "debug_pub.x509") : null;
        File cf = dir != null ? new File(dir, "debug_cert.der") : null;
        if (pf != null && pf.isFile() && uf.isFile() && cf.isFile()) {
            try {
                KeyFactory kf = KeyFactory.getInstance("RSA");
                return new SigningMaterial(kf.generatePrivate(new PKCS8EncodedKeySpec(readBytes(pf))),
                        kf.generatePublic(new X509EncodedKeySpec(readBytes(uf))), readBytes(cf));
            } catch (Throwable ignored) {}
        }
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA"); kpg.initialize(2048); KeyPair kp = kpg.generateKeyPair();
        byte[] algId = derTag(0x30, concatBytes(new byte[] { 0x06, 0x09, 0x2A, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xF7, 0x0D, 0x01, 0x01, 0x0B }, new byte[] { 0x05, 0x00 }));
        byte[] name = derTag(0x30, derTag(0x31, derTag(0x30, concatBytes(new byte[] { 0x06, 0x03, 0x55, 0x04, 0x03 }, derTag(0x0C, "PrimX Debug".getBytes(StandardCharsets.UTF_8))))));
        byte[] val = derTag(0x30, concatBytes(derTag(0x17, "250101000000Z".getBytes(StandardCharsets.US_ASCII)), derTag(0x17, "491231235959Z".getBytes(StandardCharsets.US_ASCII))));
        byte[] tbs = derTag(0x30, concatBytes(derTag(0xA0, derTag(0x02, new byte[] { 2 })), derTag(0x02, new byte[] { 1 }), algId, name, val, name, kp.getPublic().getEncoded()));
        Signature sig = Signature.getInstance("SHA256withRSA"); sig.initSign(kp.getPrivate()); sig.update(tbs);
        byte[] cert = derTag(0x30, concatBytes(tbs, algId, derTag(0x03, concatBytes(new byte[] { 0 }, sig.sign()))));
        if (dir != null) { if (!dir.exists()) dir.mkdirs(); writeBytes(pf, kp.getPrivate().getEncoded()); writeBytes(uf, kp.getPublic().getEncoded()); writeBytes(cf, cert); }
        return new SigningMaterial(kp.getPrivate(), kp.getPublic(), cert);
    }

    private static byte[] derTag(int tag, byte[] content) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(content.length + 5); o.write(tag); int l = content.length;
        if (l < 128) o.write(l); else if (l < 256) { o.write(0x81); o.write(l); } else { o.write(0x82); o.write((l >> 8) & 0xFF); o.write(l & 0xFF); }
        o.write(content, 0, l); return o.toByteArray();
    }

    private static byte[] concatBytes(byte[]... arr) {
        int t = 0; for (byte[] a : arr) t += a.length; byte[] o = new byte[t]; int p = 0;
        for (byte[] a : arr) { System.arraycopy(a, 0, o, p, a.length); p += a.length; } return o;
    }

    static void writeU16Le(ByteArrayOutputStream o, int v) { o.write(v & 0xFF); o.write((v >> 8) & 0xFF); }
    static void writeU32Le(ByteArrayOutputStream o, int v) { o.write(v & 0xFF); o.write((v >> 8) & 0xFF); o.write((v >> 16) & 0xFF); o.write((v >> 24) & 0xFF); }
    private static void writeLenPrefixed(ByteArrayOutputStream o, byte[] d) throws IOException { writeU32Le(o, d.length); o.write(d); }
    private static byte[] wrapLenPrefixed(byte[] d) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(d.length + 4); writeLenPrefixed(o, d); return o.toByteArray(); }

    public static byte[] readBytes(File f) throws IOException {
        FileInputStream fis = new FileInputStream(f);
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while ((n = fis.read(buf)) != -1) bos.write(buf, 0, n);
            return bos.toByteArray();
        } finally { fis.close(); }
    }

    private static byte[] buildMinimalArsc(String pkgName) {
        String pName = (pkgName == null || pkgName.trim().isEmpty()) ? "com.primx.app" : pkgName.trim();
        byte[] globalPool = buildStringPoolChunk(Collections.singletonList("res/mipmap-xxhdpi/ic_launcher.png"));
        byte[] typePool = buildStringPoolChunk(Collections.singletonList("mipmap"));
        byte[] keyPool = buildStringPoolChunk(Collections.singletonList("ic_launcher"));

        byte[] typeSpec = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) 0x0202).putShort((short) 16).putInt(20)
                .put((byte) 1).put((byte) 0).putShort((short) 0)
                .putInt(1).putInt(0).array();

        ByteBuffer tc = ByteBuffer.allocate(104).order(ByteOrder.LITTLE_ENDIAN);
        tc.putShort((short) 0x0201).putShort((short) 84).putInt(104);
        tc.put((byte) 1).put((byte) 0).putShort((short) 0);
        tc.putInt(1).putInt(88);
        tc.putInt(64);
        tc.put(new byte[60]);
        tc.putInt(0);
        tc.putShort((short) 8).putShort((short) 0).putInt(0);
        tc.putShort((short) 8).put((byte) 0).put((byte) 3).putInt(0);
        byte[] typeChunk = tc.array();

        int pkgSize = 288 + typePool.length + keyPool.length + typeSpec.length + typeChunk.length;
        ByteBuffer pkg = ByteBuffer.allocate(pkgSize).order(ByteOrder.LITTLE_ENDIAN);
        pkg.putShort((short) 0x0200).putShort((short) 288).putInt(pkgSize).putInt(0x7f);
        int nameLen = Math.min(127, pName.length());
        for (int i = 0; i < 128; i++) pkg.putShort((short) (i < nameLen ? pName.charAt(i) : 0));
        pkg.putInt(288).putInt(1).putInt(288 + typePool.length).putInt(1).putInt(0);
        pkg.put(typePool).put(keyPool).put(typeSpec).put(typeChunk);
        byte[] pkgBytes = pkg.array();

        int tot = 12 + globalPool.length + pkgBytes.length;
        return ByteBuffer.allocate(tot).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) 0x0002).putShort((short) 12).putInt(tot).putInt(1)
                .put(globalPool).put(pkgBytes).array();
    }

    public static byte[] renderIconPng(File projectDir, String appName, String iconSpec) {
        try {
            File iconFile = resolveIconFile(projectDir, iconSpec);
            Bitmap bmp = null;
            if (iconFile != null && iconFile.isFile()) {
                String n = iconFile.getName().toLowerCase(Locale.US);
                if (n.endsWith(".xml")) {
                    bmp = renderVectorXmlToBitmap(new String(readBytes(iconFile), StandardCharsets.UTF_8), 144);
                } else {
                    Bitmap raw = BitmapFactory.decodeFile(iconFile.getAbsolutePath());
                    if (raw != null) {
                        bmp = Bitmap.createScaledBitmap(raw, 144, 144, true);
                        if (bmp != raw) raw.recycle();
                    }
                }
            }
            if (bmp == null) bmp = renderDefaultBadgeIcon(appName, 144);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.PNG, 100, bos);
            bmp.recycle();
            return bos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    private static File resolveIconFile(File projectDir, String iconSpec) {
        if (projectDir == null) return null;
        if (iconSpec != null && !iconSpec.trim().isEmpty()) {
            String sp = iconSpec.trim();
            File[] direct = { new File(projectDir, sp), new File(projectDir, "assets/" + sp),
                    new File(projectDir, "images/" + sp), new File(projectDir, "vector/" + sp) };
            for (File f : direct) if (f.isFile()) return f;
        }
        String[] candidates = {
            "assets/icon.png", "assets/ic_launcher.png", "assets/ic_launcher.xml", "assets/icon.xml",
            "res/mipmap-xxhdpi/ic_launcher.png", "images/icon.png", "vector/ic_launcher.xml", "icon.png"
        };
        for (String c : candidates) {
            File f = new File(projectDir, c);
            if (f.isFile()) return f;
        }
        return null;
    }

    private static Bitmap renderDefaultBadgeIcon(String appName, int size) {
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, size, size, 0xFF2563EB, 0xFF06B6D4, Shader.TileMode.CLAMP));
        c.drawRoundRect(new RectF(8, 8, size - 8, size - 8), size * 0.24f, size * 0.24f, bg);
        Paint tx = new Paint(Paint.ANTI_ALIAS_FLAG);
        tx.setColor(Color.WHITE);
        tx.setTypeface(Typeface.DEFAULT_BOLD);
        tx.setTextAlign(Paint.Align.CENTER);
        tx.setTextSize(size * 0.48f);
        String letter = (appName != null && !appName.trim().isEmpty()) ? appName.trim().substring(0, 1).toUpperCase(Locale.US) : "P";
        Paint.FontMetrics fm = tx.getFontMetrics();
        c.drawText(letter, size * 0.5f, size * 0.5f - (fm.ascent + fm.descent) * 0.5f, tx);
        return bmp;
    }

    public static Bitmap renderVectorXmlToBitmap(String xml, int size) {
        try {
            org.w3c.dom.Document doc = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            org.w3c.dom.Element root = doc.getDocumentElement();
            if (root == null) return null;
            float vw = parseFloatAttr(root, "android:viewportWidth", 24f);
            float vh = parseFloatAttr(root, "android:viewportHeight", 24f);
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            boolean isSmallGlyph = vw <= 32f && vh <= 32f;
            float pad = isSmallGlyph ? size * 0.18f : 0f;
            if (isSmallGlyph) {
                Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                bg.setColor(0xFF161B22);
                c.drawRoundRect(new RectF(6, 6, size - 6, size - 6), size * 0.22f, size * 0.22f, bg);
            }
            float sx = (size - pad * 2f) / Math.max(1f, vw), sy = (size - pad * 2f) / Math.max(1f, vh);
            Matrix mx = new Matrix();
            mx.setScale(sx, sy);
            mx.postTranslate(pad, pad);
            org.w3c.dom.NodeList paths = root.getElementsByTagName("path");
            for (int i = 0; i < paths.getLength(); i++) {
                org.w3c.dom.Element pe = (org.w3c.dom.Element) paths.item(i);
                String d = pe.getAttribute("android:pathData");
                if (d == null || d.trim().isEmpty()) d = pe.getAttribute("pathData");
                if (d == null || d.trim().isEmpty()) continue;
                Path path = parseSvgPathData(d);
                path.transform(mx);
                String fc = pe.getAttribute("android:fillColor");
                if (fc != null && !fc.trim().isEmpty() && !"#00000000".equals(fc.trim())) {
                    Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
                    fp.setStyle(Paint.Style.FILL);
                    fp.setColor(PxLiveWidgets.parseColor(fc, Color.WHITE));
                    c.drawPath(path, fp);
                }
                String sc = pe.getAttribute("android:strokeColor");
                if (sc != null && !sc.trim().isEmpty()) {
                    Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
                    sp.setStyle(Paint.Style.STROKE);
                    sp.setStrokeCap(Paint.Cap.ROUND);
                    sp.setStrokeJoin(Paint.Join.ROUND);
                    sp.setColor(PxLiveWidgets.parseColor(sc, Color.WHITE));
                    sp.setStrokeWidth(parseFloatAttr(pe, "android:strokeWidth", 1.5f) * Math.min(sx, sy));
                    c.drawPath(path, sp);
                }
            }
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    private static float parseFloatAttr(org.w3c.dom.Element el, String key, float def) {
        try {
            String v = el.getAttribute(key);
            if (v == null || v.isEmpty()) return def;
            return Float.parseFloat(v.replaceAll("[^0-9.\\-]", ""));
        } catch (Throwable t) { return def; }
    }

    static Path parseSvgPathData(String d) {
        Path p = new Path();
        Matcher m = Pattern.compile("[a-zA-Z]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?").matcher(d);
        List<String> tks = new ArrayList<String>();
        while (m.find()) tks.add(m.group());
        float cx = 0, cy = 0, sx = 0, sy = 0, lx = 0, ly = 0;
        char cmd = 0; int i = 0;
        while (i < tks.size()) {
            String t = tks.get(i);
            if (t.length() == 1 && Character.isLetter(t.charAt(0))) { cmd = t.charAt(0); i++; }
            if (cmd == 'Z' || cmd == 'z') { p.close(); cx = sx; cy = sy; cmd = 0; continue; }
            boolean rel = Character.isLowerCase(cmd);
            char uc = Character.toUpperCase(cmd);
            if (uc == 'M' && i + 1 < tks.size()) {
                float x = Float.parseFloat(tks.get(i++)), y = Float.parseFloat(tks.get(i++));
                cx = rel ? cx + x : x; cy = rel ? cy + y : y;
                p.moveTo(cx, cy); sx = cx; sy = cy; lx = cx; ly = cy;
                cmd = rel ? 'l' : 'L';
            } else if (uc == 'L' && i + 1 < tks.size()) {
                float x = Float.parseFloat(tks.get(i++)), y = Float.parseFloat(tks.get(i++));
                cx = rel ? cx + x : x; cy = rel ? cy + y : y;
                p.lineTo(cx, cy); lx = cx; ly = cy;
            } else if (uc == 'H' && i < tks.size()) {
                float x = Float.parseFloat(tks.get(i++));
                cx = rel ? cx + x : x; p.lineTo(cx, cy); lx = cx; ly = cy;
            } else if (uc == 'V' && i < tks.size()) {
                float y = Float.parseFloat(tks.get(i++));
                cy = rel ? cy + y : y; p.lineTo(cx, cy); lx = cx; ly = cy;
            } else if (uc == 'C' && i + 5 < tks.size()) {
                float x1 = Float.parseFloat(tks.get(i++)), y1 = Float.parseFloat(tks.get(i++));
                float x2 = Float.parseFloat(tks.get(i++)), y2 = Float.parseFloat(tks.get(i++));
                float x = Float.parseFloat(tks.get(i++)), y = Float.parseFloat(tks.get(i++));
                if (rel) { x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy; }
                p.cubicTo(x1, y1, x2, y2, x, y); lx = x2; ly = y2; cx = x; cy = y;
            } else if (uc == 'S' && i + 3 < tks.size()) {
                float x1 = 2 * cx - lx, y1 = 2 * cy - ly;
                float x2 = Float.parseFloat(tks.get(i++)), y2 = Float.parseFloat(tks.get(i++));
                float x = Float.parseFloat(tks.get(i++)), y = Float.parseFloat(tks.get(i++));
                if (rel) { x2 += cx; y2 += cy; x += cx; y += cy; }
                p.cubicTo(x1, y1, x2, y2, x, y); lx = x2; ly = y2; cx = x; cy = y;
            } else if (uc == 'Q' && i + 3 < tks.size()) {
                float x1 = Float.parseFloat(tks.get(i++)), y1 = Float.parseFloat(tks.get(i++));
                float x = Float.parseFloat(tks.get(i++)), y = Float.parseFloat(tks.get(i++));
                if (rel) { x1 += cx; y1 += cy; x += cx; y += cy; }
                p.quadTo(x1, y1, x, y); lx = x1; ly = y1; cx = x; cy = y;
            } else { i++; }
        }
        return p;
    }

    static void writeBytes(File f, byte[] d) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(f)) { fos.write(d); }
    }
}