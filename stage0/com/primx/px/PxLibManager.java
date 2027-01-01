package com.primx.px;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import com.primx.px.codegen.PxWebFlutterGen;

public final class PxLibManager {

    public static final class JavaClassHandle implements PxVm.PxCallable {
        public final String className;

        public JavaClassHandle(String className) {
            this.className = className == null ? "" : className.trim();
        }

        @Override
        public Object call(List<Object> args) {
            Object[] arr = args == null ? new Object[0] : args.toArray(new Object[0]);
            return PxCoreUiBridge.javaCreate(className, arr);
        }

        public Object callStatic(String method, List<Object> args) {
            Object[] arr = args == null ? new Object[0] : args.toArray(new Object[0]);
            return PxCoreUiBridge.javaCallStatic(className, method, arr);
        }

        public Object getStaticField(String field) {
            return PxCoreUiBridge.javaStaticField(className, field);
        }

        @Override
        public String toString() {
            return "<JavaClass " + className + ">";
        }
    }

    public static final class LibBundle {
        public final List<File> dexFiles = new ArrayList<File>();
        public final List<File> jarFiles = new ArrayList<File>();
        public final Map<String, List<File>> nativeSosByAbi = new LinkedHashMap<String, List<File>>();
        public final Map<String, byte[]> extraAssets = new LinkedHashMap<String, byte[]>();
        public final List<String> webScripts = new ArrayList<String>();
        public final List<String> webStyles = new ArrayList<String>();
        public final Map<String, String> javaImports = new LinkedHashMap<String, String>();
        public final List<String> nativeHeaders = new ArrayList<String>();
        public final List<String> warnings = new ArrayList<String>();
        private final Set<String> seenFiles = new HashSet<String>();
    }

    private PxLibManager() {
    }

    public static LibBundle scanProject(File projectDir, PxAnalyzer.Result analysis) {
        LibBundle b = new LibBundle();
        if (analysis != null && analysis.topoOrder != null) {
            for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                if (mu == null || mu.program == null) continue;
                for (PxAst.UseDecl u : mu.program.uses) {
                    if ("java".equals(u.kind)) {
                        b.javaImports.put(u.alias, u.modulePath);
                    } else if ("native".equals(u.kind) || u.isNativeHeader) {
                        if (!b.nativeHeaders.contains(u.modulePath)) b.nativeHeaders.add(u.modulePath);
                    } else if ("web".equals(u.kind)) {
                        String lp = u.modulePath.toLowerCase(Locale.US);
                        if (lp.endsWith(".css")) {
                            if (!b.webStyles.contains(u.modulePath)) b.webStyles.add(u.modulePath);
                        } else {
                            if (!b.webScripts.contains(u.modulePath)) b.webScripts.add(u.modulePath);
                        }
                    } else if ("lib".equals(u.kind)) {
                        File lf = resolveLibFile(projectDir, mu.dir, u.modulePath);
                        if (lf != null && lf.isFile()) registerBinaryLib(projectDir, lf, b);
                        else b.warnings.add("Library file nahi mili: " + u.modulePath);
                    }
                }
            }
        }
        if (projectDir != null && projectDir.isDirectory()) {
            File libsDir = new File(projectDir, "libs");
            if (libsDir.isDirectory()) {
                File[] files = libsDir.listFiles();
                if (files != null) {
                    Arrays.sort(files);
                    for (File f : files) {
                        if (f.isFile()) registerBinaryLib(projectDir, f, b);
                    }
                }
            }
            File jniDir = new File(projectDir, "jniLibs");
            if (jniDir.isDirectory()) {
                File[] abis = jniDir.listFiles();
                if (abis != null) {
                    Arrays.sort(abis);
                    for (File abi : abis) {
                        if (!abi.isDirectory()) continue;
                        File[] sos = abi.listFiles();
                        if (sos == null) continue;
                        Arrays.sort(sos);
                        for (File so : sos) {
                            if (so.isFile() && so.getName().toLowerCase(Locale.US).endsWith(".so")) {
                                addNativeSo(abi.getName(), so, b);
                            }
                        }
                    }
                }
            }
        }
        return b;
    }

    public static LibBundle loadRuntimeLibs(Context ctx, File projectDir, PxAnalyzer.Result analysis) {
        LibBundle b = scanProject(projectDir, analysis);
        if (ctx != null) {
            for (int i = 0; i < b.dexFiles.size(); i++) {
                PxCoreUiBridge.loadExternalDex(ctx, b.dexFiles.get(i));
            }
        }
        return b;
    }

    public static void packIntoApkEntries(File projectDir, PxAnalyzer.Result analysis, Map<String, byte[]> out) throws IOException {
        if (out == null) return;
        LibBundle b = scanProject(projectDir, analysis);
        int dexNum = 2;
        while (out.containsKey("classes" + dexNum + ".dex")) dexNum++;
        Set<String> packedDex = new HashSet<String>();
        for (File df : b.dexFiles) {
            String key = safeKey(df);
            if (packedDex.add(key)) {
                out.put("classes" + (dexNum++) + ".dex", readBytes(df));
            }
        }
        for (Map.Entry<String, List<File>> en : b.nativeSosByAbi.entrySet()) {
            String abi = en.getKey();
            for (File so : en.getValue()) {
                String path = "lib/" + abi + "/" + so.getName();
                if (!out.containsKey(path)) out.put(path, readBytes(so));
            }
        }
        for (Map.Entry<String, byte[]> ae : b.extraAssets.entrySet()) {
            if (!out.containsKey(ae.getKey())) out.put(ae.getKey(), ae.getValue());
        }
    }

    public static void copyToAndroidProject(File projectDir, PxAnalyzer.Result analysis, File exportDir, List<String> written) throws IOException {
        if (exportDir == null) return;
        LibBundle b = scanProject(projectDir, analysis);
        for (File jf : b.jarFiles) {
            String rel = "libs/" + jf.getName();
            writeBytes(new File(exportDir, rel), readBytes(jf));
            if (written != null) written.add(rel);
        }
        for (File df : b.dexFiles) {
            if (df.getName().toLowerCase(Locale.US).endsWith(".dex")) {
                String rel = "libs/" + df.getName();
                writeBytes(new File(exportDir, rel), readBytes(df));
                if (written != null) written.add(rel);
            }
        }
        for (Map.Entry<String, List<File>> en : b.nativeSosByAbi.entrySet()) {
            for (File so : en.getValue()) {
                String rel = "src/main/jniLibs/" + en.getKey() + "/" + so.getName();
                writeBytes(new File(exportDir, rel), readBytes(so));
                if (written != null) written.add(rel);
            }
        }
        for (Map.Entry<String, byte[]> ae : b.extraAssets.entrySet()) {
            String rel = "src/main/" + ae.getKey();
            writeBytes(new File(exportDir, rel), ae.getValue());
            if (written != null) written.add(rel);
        }
    }

    public static String buildWebHeadTags(File projectDir, PxAnalyzer.Result analysis) {
        LibBundle b = scanProject(projectDir, analysis);
        StringBuilder sb = new StringBuilder();
        for (String css : b.webStyles) {
            if (css.startsWith("http://") || css.startsWith("https://")) {
                sb.append("<link rel=\"stylesheet\" href=\"").append(PxWebFlutterGen.escHtml(css)).append("\">");
            } else {
                File f = resolveLibFile(projectDir, projectDir, css);
                if (f != null && f.isFile()) {
                    try {
                        sb.append("<style>").append(new String(readBytes(f), StandardCharsets.UTF_8)).append("</style>");
                    } catch (Throwable ignored) {}
                } else {
                    sb.append("<link rel=\"stylesheet\" href=\"").append(PxWebFlutterGen.escHtml(css)).append("\">");
                }
            }
        }
        for (String js : b.webScripts) {
            if (js.startsWith("http://") || js.startsWith("https://")) {
                sb.append("<script src=\"").append(PxWebFlutterGen.escHtml(js)).append("\"></script>");
            } else {
                File f = resolveLibFile(projectDir, projectDir, js);
                if (f != null && f.isFile()) {
                    try {
                        String code = new String(readBytes(f), StandardCharsets.UTF_8).replace("</script>", "<\\/script>");
                        sb.append("<script>").append(code).append("</script>");
                    } catch (Throwable ignored) {}
                } else {
                    sb.append("<script src=\"").append(PxWebFlutterGen.escHtml(js)).append("\"></script>");
                }
            }
        }
        return sb.toString();
    }

    private static File resolveLibFile(File projectDir, File curDir, String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String clean = raw.trim();
        File abs = new File(clean);
        if (abs.isAbsolute() && abs.isFile()) return abs;
        File[] bases = {
                curDir, projectDir,
                projectDir != null ? new File(projectDir, "libs") : null,
                projectDir != null ? new File(projectDir, "assets") : null
        };
        for (File base : bases) {
            if (base == null) continue;
            File f = new File(base, clean);
            if (f.isFile()) return f;
        }
        return null;
    }

    private static void registerBinaryLib(File projectDir, File f, LibBundle b) {
        if (f == null || !f.isFile()) return;
        String key = safeKey(f);
        if (!b.seenFiles.add(key)) return;
        String n = f.getName().toLowerCase(Locale.US);
        if (n.endsWith(".dex")) {
            b.dexFiles.add(f);
        } else if (n.endsWith(".so")) {
            addNativeSo("arm64-v8a", f, b);
        } else if (n.endsWith(".jar")) {
            b.jarFiles.add(f);
            if (zipContainsEntry(f, "classes.dex")) {
                b.dexFiles.add(f);
            } else {
                File cachedDex = findCachedDexForJar(projectDir, f);
                if (cachedDex != null) b.dexFiles.add(cachedDex);
            }
        } else if (n.endsWith(".aar")) {
            unpackAar(projectDir, f, b);
        } else if (n.endsWith(".js")) {
            b.webScripts.add(f.getAbsolutePath());
        } else if (n.endsWith(".css")) {
            b.webStyles.add(f.getAbsolutePath());
        }
    }

    private static void unpackAar(File projectDir, File aarFile, LibBundle b) {
        File cacheRoot = projectDir != null ? new File(projectDir, ".px_cache/libs") : aarFile.getParentFile();
        String safe = aarFile.getName().replaceAll("[^a-zA-Z0-9._-]", "_") + "_" + aarFile.length();
        File outDir = new File(cacheRoot, safe);
        File marker = new File(outDir, ".ok");
        if (!marker.isFile()) {
            ZipInputStream zis = null;
            try {
                if (!outDir.exists()) outDir.mkdirs();
                String canonRoot = outDir.getCanonicalPath() + File.separator;
                zis = new ZipInputStream(new FileInputStream(aarFile));
                ZipEntry e;
                byte[] buf = new byte[8192];
                while ((e = zis.getNextEntry()) != null) {
                    if (e.isDirectory()) continue;
                    String en = e.getName();
                    if (!"classes.jar".equals(en) && !"classes.dex".equals(en)
                            && !en.startsWith("libs/") && !en.startsWith("jni/") && !en.startsWith("assets/")) {
                        continue;
                    }
                    File out = new File(outDir, en);
                    if (!out.getCanonicalPath().startsWith(canonRoot)) continue;
                    if (out.getParentFile() != null && !out.getParentFile().exists()) out.getParentFile().mkdirs();
                    FileOutputStream fos = new FileOutputStream(out);
                    try {
                        int r;
                        while ((r = zis.read(buf)) > 0) fos.write(buf, 0, r);
                    } finally {
                        fos.close();
                    }
                }
                writeBytes(marker, "1".getBytes(StandardCharsets.UTF_8));
            } catch (Throwable t) {
                b.warnings.add("AAR unpack fail (" + aarFile.getName() + "): " + t.getMessage());
                return;
            } finally {
                if (zis != null) try { zis.close(); } catch (Throwable ignored) {}
            }
        }

        File cDex = new File(outDir, "classes.dex");
        if (cDex.isFile()) b.dexFiles.add(cDex);
        File cJar = new File(outDir, "classes.jar");
        if (cJar.isFile()) {
            b.jarFiles.add(cJar);
            File cachedDex = findCachedDexForJar(projectDir, aarFile);
            if (cachedDex != null) b.dexFiles.add(cachedDex);
        }
        File nestedLibs = new File(outDir, "libs");
        if (nestedLibs.isDirectory()) {
            File[] kids = nestedLibs.listFiles();
            if (kids != null) for (File k : kids) if (k.isFile()) registerBinaryLib(projectDir, k, b);
        }
        File jni = new File(outDir, "jni");
        if (jni.isDirectory()) {
            File[] abis = jni.listFiles();
            if (abis != null) {
                for (File abi : abis) {
                    if (!abi.isDirectory()) continue;
                    File[] sos = abi.listFiles();
                    if (sos != null) {
                        for (File so : sos) {
                            if (so.isFile() && so.getName().toLowerCase(Locale.US).endsWith(".so")) {
                                addNativeSo(abi.getName(), so, b);
                            }
                        }
                    }
                }
            }
        }
        File assets = new File(outDir, "assets");
        if (assets.isDirectory()) {
            try { collectAssetsRec(assets, "assets/", b.extraAssets); } catch (Throwable ignored) {}
        }
    }

    private static File findCachedDexForJar(File projectDir, File jarOrAar) {
        String base = jarOrAar.getName();
        int dot = base.lastIndexOf('.');
        String stem = dot > 0 ? base.substring(0, dot) : base;
        File sibling = new File(jarOrAar.getParentFile(), stem + ".dex");
        if (sibling.isFile()) return sibling;
        if (projectDir != null) {
            File c = new File(projectDir, ".px_cache/dex/" + stem + ".dex");
            if (c.isFile()) return c;
        }
        return null;
    }

    private static boolean zipContainsEntry(File f, String entryName) {
        ZipFile zf = null;
        try {
            zf = new ZipFile(f);
            return zf.getEntry(entryName) != null;
        } catch (Throwable t) {
            return false;
        } finally {
            if (zf != null) try { zf.close(); } catch (Throwable ignored) {}
        }
    }

    private static void addNativeSo(String abi, File so, LibBundle b) {
        List<File> list = b.nativeSosByAbi.get(abi);
        if (list == null) {
            list = new ArrayList<File>();
            b.nativeSosByAbi.put(abi, list);
        }
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getName().equals(so.getName())) return;
        }
        list.add(so);
    }

    private static void collectAssetsRec(File dir, String prefix, Map<String, byte[]> out) throws IOException {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (k.isHidden()) continue;
            if (k.isDirectory()) collectAssetsRec(k, prefix + k.getName() + "/", out);
            else out.put(prefix + k.getName(), readBytes(k));
        }
    }

    private static String safeKey(File f) {
        try { return f.getCanonicalPath(); } catch (Throwable t) { return f.getAbsolutePath(); }
    }

    private static byte[] readBytes(File f) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream((int) Math.min(f.length(), 1048576L));
        FileInputStream fis = new FileInputStream(f);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) >= 0) bos.write(buf, 0, n);
        } finally {
            fis.close();
        }
        return bos.toByteArray();
    }

    private static void writeBytes(File f, byte[] data) throws IOException {
        if (f.getParentFile() != null && !f.getParentFile().exists()) f.getParentFile().mkdirs();
        FileOutputStream fos = new FileOutputStream(f);
        try {
            fos.write(data);
            fos.flush();
        } finally {
            fos.close();
        }
    }
}