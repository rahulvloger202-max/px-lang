package com.primx.px;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class PxProjectCompiler {

    public static final class GeneratedProject {
        public final String appName;
        public final String packageName;
        public final Map<String, String> files;

        public GeneratedProject(String appName, String packageName, Map<String, String> files) {
            this.appName = appName;
            this.packageName = packageName;
            this.files = files;
        }
    }

    public static final class PackConfig {
        public String packageName = "com.primx.app";
        public String appName = "PrimX App";
        public String mainActivity = ".PxShellActivity";
        public int versionCode = 1;
        public String versionName = "1.0";
        public int minSdk = 24;
        public int targetSdk = 33;
        public boolean hasBackgroundService = false;
        public final List<String> permissions = new ArrayList<String>();
        public byte[] classesDex;
        public byte[] pxBytecode;
        public String pxSource;
        public byte[] nativeArm64So;
        public byte[] appIconPng;
        public final Map<String, byte[]> extraEntries = new LinkedHashMap<String, byte[]>();
    }

    public static final class PackResult {
        public final boolean ok;
        public final String message;
        public final File apkFile;
        public final long elapsedMs;

        public PackResult(boolean ok, String message, File apkFile, long elapsedMs) {
            this.ok = ok;
            this.message = message;
            this.apkFile = apkFile;
            this.elapsedMs = elapsedMs;
        }
    }

    public static final class CompileResult {
        public final boolean success;
        public final String message;
        public final String appName;
        public final String packageName;
        public final File exportDir;
        public final boolean hasCppNative;
        public final List<String> writtenFiles;

        public CompileResult(boolean success,
        String message,
        String appName,
        String packageName,
        File exportDir,
        boolean hasCppNative,
        List<String> writtenFiles) {
            this.success = success;
            this.message = message;
            this.appName = appName;
            this.packageName = packageName;
            this.exportDir = exportDir;
            this.hasCppNative = hasCppNative;
            this.writtenFiles = writtenFiles;
        }
    }

    private PxProjectCompiler() {
    }

    public static PxAst.Program parseSource(String pxSource) {
        return parseSource(pxSource, null);
    }

    public static PxAst.Program parseSource(String pxSource, File baseDir) {
        PxAnalyzer.Result res = PxAnalyzer.analyze(pxSource, baseDir, "main.px");
        if (res.hasErrors() || res.program == null) {
            PxAnalyzer.Diagnostic first = res.diagnostics.isEmpty() ? null : res.diagnostics.get(0);
            throw new PxParser.PxParseException(
            res.formatReport(),
            first != null ? first.fileName : "main.px",
            first != null ? first.line : 1,
            first != null ? first.column : 1);
        }
        return res.program;
    }

    public static PxVm.RunResult runConsoleScript(Context ctx, String pxSource, PxVm.OutputListener listener) {
        return PxVm.runConsole(ctx, pxSource, null, listener);
    }

    public static PxVm.RunResult runConsoleScript(Context ctx, String pxSource, File baseDir, PxVm.OutputListener listener) {
        return PxVm.runConsole(ctx, pxSource, baseDir, listener);
    }

    public static byte[] compileToPxb(String pxSource, File baseDir) throws Exception {
        PxAnalyzer.Result analysis = PxAnalyzer.analyze(pxSource, baseDir, "main.px");
        if (analysis.hasErrors() || analysis.program == null) {
            throw new IllegalStateException(analysis.formatReport());
        }
        return PxBytecodeCompiler.compileToBytes(analysis);
    }

    public static PxVm.RunResult runPxbScript(Context ctx, byte[] pxbBytes, File baseDir, PxVm.OutputListener listener) {
        return PxBytecodeVm.runBytes(ctx, pxbBytes, baseDir, listener);
    }

    public static CompileResult exportNativeBinary(String pxSource, File baseExportDir) {
        List<String> written = new ArrayList<String>();
        try {
            PxAnalyzer.Result analysis = PxAnalyzer.analyze(pxSource, baseExportDir, "main.px");
            if (analysis.hasErrors() || analysis.program == null) {
                return new CompileResult(false, analysis.formatReport(), "", "", null, false, written);
            }
            PxAst.Program program = analysis.program;
            String appName = (program.appConfig != null && program.appConfig.name != null && !program.appConfig.name.trim().isEmpty())
            ? program.appConfig.name.trim() : "PrimX_Native";
            String folderName = sanitizeFolderName(appName);
            File projectDir = new File(baseExportDir, folderName + "_native");
            if (!projectDir.exists() && !projectDir.mkdirs()) {
                return new CompileResult(false, "Cannot create native dir: " + projectDir.getAbsolutePath(), appName, "", projectDir, true, written);
            }
            writeUtf8(new File(projectDir, "main.cpp"), PxCppCodeGen.generateStandaloneCpp(analysis));
            written.add("main.cpp");
            byte[] pxb = PxBytecodeCompiler.compileToBytes(analysis);
            writeBytes(new File(projectDir, "app.pxb"), pxb);
            written.add("app.pxb");
            String binName = folderName.toLowerCase(Locale.US);
            writeUtf8(new File(projectDir, "build_native.sh"),
            "#!/usr/bin/env sh\nCXX=$(command -v clang++ || command -v g++)\n"
            + "EXTRA_LIBS=\"\"\nif [ -d libs ]; then EXTRA_LIBS=\"-Llibs\"; fi\n"
            + "$CXX -std=c++17 -O3 -pthread main.cpp $EXTRA_LIBS -o " + binName + " && ./" + binName + "\n");
            written.add("build_native.sh");
            writeUtf8(new File(projectDir, "build_windows.bat"),
            "@echo off\r\ng++ -std=c++17 -O3 -pthread main.cpp -lws2_32 -o " + binName + ".exe && " + binName + ".exe\r\n");
            written.add("build_windows.bat");
            writeUtf8(new File(projectDir, "build_wasm.sh"),
            "#!/usr/bin/env sh\nem++ -std=c++17 -O3 main.cpp -o index.html\n");
            written.add("build_wasm.sh");
            writeUtf8(new File(projectDir, "main.px"), pxSource == null ? "" : pxSource);
            written.add("main.px");
            return new CompileResult(true, "Universal Native C++17 (Android/Linux/Windows/WASM) ready: " + projectDir.getAbsolutePath(), appName, "", projectDir, true, written);
        } catch (Throwable t) {
            String err = (t.getMessage() != null && !t.getMessage().isEmpty()) ? t.getMessage() : t.getClass().getSimpleName();
            return new CompileResult(false, err, "", "", null, false, written);
        }
    }

    public static PackResult packZeroToolApk(Context ctx, String pxSource, File baseDir, File outApk) {
        try {
            PxAnalyzer.Result analysis = PxAnalyzer.analyze(pxSource, baseDir, "main.px");
            if (analysis.hasErrors() || analysis.program == null) {
                return new PackResult(false, analysis.formatReport(), null, 0L);
            }
            PxAst.Program prog = analysis.program;
            byte[] shellDex = loadRuntimeShellDex(ctx);
            if (shellDex == null || shellDex.length == 0) {
                return new PackResult(false, "px_shell.dex runtime shell not found in assets/px_runtime", null, 0L);
            }
            PackConfig cfg = new PackConfig();
            if (prog.appConfig != null && prog.appConfig.name != null && !prog.appConfig.name.trim().isEmpty()) {
                cfg.appName = prog.appConfig.name.trim();
            }
            if (prog.appConfig != null && prog.appConfig.props.containsKey("package")) {
                PxAst.Expr pe = prog.appConfig.props.get("package");
                if (pe instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) pe).value instanceof String) {
                    cfg.packageName = ((String) ((PxAst.LiteralExpr) pe).value).trim();
                }
            }
            cfg.permissions.add("android.permission.INTERNET");
            cfg.permissions.add("android.permission.VIBRATE");
            for (String raw : analysis.allPermissions) {
                for (String resolved : PxCoreModules.resolveRuntimePermissions(raw)) {
                    if (!cfg.permissions.contains(resolved)) cfg.permissions.add(resolved);
                }
            }
            cfg.classesDex = shellDex;
            cfg.pxBytecode = PxBytecodeCompiler.compileToBytes(analysis);
            cfg.pxSource = pxSource;
            cfg.appIconPng = renderProjectIconPng(baseDir, cfg.appName, extractIconSpec(prog));
            if (baseDir != null) {
                File so = new File(baseDir, "src/main/jniLibs/arm64-v8a/libpx_native.so");
                if (so.isFile()) cfg.nativeArm64So = readBytes(so);
                bundleProjectAssets(baseDir, analysis, cfg.extraEntries);
            }
            return buildSignedApk(ctx, cfg, outApk);
        } catch (Throwable t) {
            String err = (t.getMessage() != null && !t.getMessage().isEmpty()) ? t.getMessage() : t.getClass().getSimpleName();
            return new PackResult(false, err, null, 0L);
        }
    }

    public static GeneratedProject generateAndroidProject(String pxSource, File baseDir) {
        PxAnalyzer.Result analysis = PxAnalyzer.analyze(pxSource, baseDir, "main.px");
        if (analysis.hasErrors() || analysis.program == null) {
            PxAnalyzer.Diagnostic first = analysis.diagnostics.isEmpty() ? null : analysis.diagnostics.get(0);
            throw new PxParser.PxParseException(
            analysis.formatReport(),
            first != null ? first.fileName : "main.px",
            first != null ? first.line : 1,
            first != null ? first.column : 1);
        }
        PxAst.Program prog = analysis.program;
        String appName = (prog.appConfig != null && prog.appConfig.name != null && !prog.appConfig.name.trim().isEmpty())
        ? prog.appConfig.name.trim() : "PrimX App";
        String pkg = "com.primx." + sanitizeFolderName(appName).toLowerCase(Locale.US);
        if (prog.appConfig != null && prog.appConfig.props.containsKey("package")) {
            PxAst.Expr pe = prog.appConfig.props.get("package");
            if (pe instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) pe).value instanceof String) {
                String p = ((String) ((PxAst.LiteralExpr) pe).value).trim();
                if (!p.isEmpty()) pkg = p;
            }
        }

        List<String> perms = new ArrayList<String>();
        perms.add("android.permission.INTERNET");
        perms.add("android.permission.VIBRATE");
        for (String raw : analysis.allPermissions) {
            for (String resolved : PxCoreModules.resolveRuntimePermissions(raw)) {
                if (!perms.contains(resolved)) perms.add(resolved);
            }
        }
        boolean hasBgService = PxCppCodeGen.hasBackgroundConfig(prog);
        if (hasBgService && !perms.contains("android.permission.FOREGROUND_SERVICE")) {
            perms.add("android.permission.FOREGROUND_SERVICE");
        }

        Map<String, String> files = new LinkedHashMap<String, String>();
        StringBuilder mf = new StringBuilder();
        mf.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
        mf.append("<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"").append(pkg).append("\">\n");
        for (String p : perms) {
            mf.append("    <uses-permission android:name=\"").append(p).append("\" />\n");
        }
        mf.append("    <application android:label=\"@string/app_name\" android:icon=\"@mipmap/ic_launcher\" android:theme=\"@style/AppTheme\" android:usesCleartextTraffic=\"true\">\n");
        mf.append("        <activity android:name=\".MainActivity\" android:exported=\"true\" android:windowSoftInputMode=\"adjustResize\" android:configChanges=\"orientation|screenSize|keyboardHidden\">\n");
        mf.append("            <intent-filter>\n");
        mf.append("                <action android:name=\"android.intent.action.MAIN\" />\n");
        mf.append("                <category android:name=\"android.intent.category.LAUNCHER\" />\n");
        mf.append("            </intent-filter>\n");
        mf.append("        </activity>\n");
        if (hasBgService) {
            mf.append("        <service android:name=\".PxService\" android:exported=\"false\" />\n");
        }
        mf.append("    </application>\n</manifest>\n");
        files.put("src/main/AndroidManifest.xml", mf.toString());

        files.put("src/main/res/values/strings.xml",
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n"
        + "    <string name=\"app_name\">" + PxWebFlutterGen.escHtml(appName) + "</string>\n"
        + "</resources>\n");
        files.put("src/main/res/values/styles.xml",
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n"
        + "    <style name=\"AppTheme\" parent=\"@android:style/Theme.Material.NoActionBar\" />\n"
        + "</resources>\n");
        files.put("src/main/assets/main.px", pxSource == null ? "" : pxSource);

        String pkgPath = pkg.replace('.', '/');
        files.put("src/main/java/" + pkgPath + "/PxRt.java", generatePxRtJava(pkg));
        files.put("src/main/java/" + pkgPath + "/MainActivity.java", new PxAotJavaEmitter(pkg, appName, perms, analysis).emit());
        if (hasBgService) {
            files.put("src/main/java/" + pkgPath + "/PxService.java", PxCppCodeGen.generatePxServiceJava(pkg, appName));
        }

        List<PxCppCodeGen.NativeFnSpec> nativeFns = PxCppCodeGen.collectNativeFns(analysis);
        if (!nativeFns.isEmpty()) {
            files.put("src/main/java/" + pkgPath + "/PxNative.java", PxCppCodeGen.generatePxNativeJava(pkg, nativeFns));
            files.put("src/main/cpp/px_native.cpp", PxCppCodeGen.generateJniCpp(pkg, nativeFns));
        }
        return new GeneratedProject(appName, pkg, files);
    }

    public static CompileResult exportProject(String pxSource, File baseExportDir) {
        List<String> written = new ArrayList<String>();
        try {
            PxAnalyzer.Result pre = PxAnalyzer.analyze(pxSource, baseExportDir, "main.px");
            if (!pre.hasErrors() && pre.program != null) {
                if ("universal".equals(pre.targetMode)) return exportUniversalBundle(pre, pxSource, baseExportDir);
                if ("web".equals(pre.targetMode)) return exportWebProject(pre, pxSource, baseExportDir);
                if ("flutter".equals(pre.targetMode)) return exportFlutterProject(pre, pxSource, baseExportDir);
                if ("native".equals(pre.targetMode) || "console".equals(pre.targetMode)
                        || "desktop".equals(pre.targetMode) || "wasm".equals(pre.targetMode)) {
                    return exportNativeBinary(pxSource, baseExportDir);
                }
            }
            GeneratedProject project = generateAndroidProject(pxSource, baseExportDir);

            String folderName = sanitizeFolderName(project.appName);
            File projectDir = new File(baseExportDir, folderName);
            if (!projectDir.exists() && !projectDir.mkdirs()) {
                return new CompileResult(false, "Export folder nahi ban paya: " + projectDir.getAbsolutePath(),
                project.appName, project.packageName, projectDir, false, written);
            }

            boolean hasCpp = false;
            for (Map.Entry<String, String> entry : project.files.entrySet()) {
                String relPath = entry.getKey();
                writeUtf8(new File(projectDir, relPath), entry.getValue());
                written.add(relPath);
                if (relPath.endsWith(".cpp")) hasCpp = true;
            }
            if (hasCpp) {
                writeUtf8(new File(projectDir, "src/main/cpp/build_native.sh"),
                "#!/system/bin/sh\n"
                + "mkdir -p ../jniLibs/arm64-v8a\n"
                + "JNI_INC=\"\"\n"
                + "if [ -n \"$JAVA_HOME\" ] && [ -d \"$JAVA_HOME/include\" ]; then JNI_INC=\"-I$JAVA_HOME/include -I$JAVA_HOME/include/linux\"; fi\n"
                + "if [ -d \"$PREFIX/include\" ]; then JNI_INC=\"$JNI_INC -I$PREFIX/include\"; fi\n"
                + "clang++ -std=c++17 -shared -fPIC -O3 $JNI_INC px_native.cpp -o ../jniLibs/arm64-v8a/libpx_native.so\n");
                written.add("src/main/cpp/build_native.sh");
            }
            writeUtf8(new File(projectDir, "main.px"), pxSource == null ? "" : pxSource);
            written.add("main.px");
            PxLibManager.copyToAndroidProject(baseExportDir, pre, projectDir, written);
            return new CompileResult(true, "Export safal! " + written.size() + " files bani: " + projectDir.getAbsolutePath(),
            project.appName, project.packageName, projectDir, hasCpp, written);
        } catch (Throwable t) {
            String err = (t.getMessage() != null && !t.getMessage().isEmpty()) ? t.getMessage() : t.getClass().getSimpleName();
            return new CompileResult(false, err, "", "", null, false, written);
        }
    }

    public static CompileResult exportWebProject(PxAnalyzer.Result analysis, String pxSource, File baseExportDir) throws IOException {
        List<String> written = new ArrayList<String>();
        String name = (analysis.program != null && analysis.program.appConfig != null && analysis.program.appConfig.name != null)
        ? analysis.program.appConfig.name.trim() : "PrimX_Web";
        File outDir = new File(baseExportDir, sanitizeFolderName(name) + "_web");
        if (!outDir.exists() && !outDir.mkdirs()) {
            return new CompileResult(false, "Web export folder nahi bana: " + outDir.getAbsolutePath(), name, "", outDir, false, written);
        }
        writeUtf8(new File(outDir, "index.html"), buildReactiveWebHtml(analysis));
        written.add("index.html");
        writeUtf8(new File(outDir, "manifest.json"),
                "{\n  \"name\": \"" + escJava(name) + "\",\n  \"short_name\": \"" + escJava(name)
                + "\",\n  \"start_url\": \"./index.html\",\n  \"display\": \"standalone\",\n"
                + "  \"background_color\": \"#0D1117\",\n  \"theme_color\": \"#2563EB\"\n}\n");
        written.add("manifest.json");
        writeUtf8(new File(outDir, "sw.js"),
                "const C='px-pwa-v1';self.addEventListener('install',e=>{e.waitUntil(caches.open(C).then(c=>c.addAll(['./','./index.html','./manifest.json'])));self.skipWaiting();});"
                + "self.addEventListener('fetch',e=>{e.respondWith(caches.match(e.request).then(r=>r||fetch(e.request).catch(()=>caches.match('./index.html'))));});\n");
        written.add("sw.js");
        writeUtf8(new File(outDir, "main.px"), pxSource == null ? "" : pxSource);
        written.add("main.px");
        File projDir = (analysis.entryModule != null) ? analysis.entryModule.dir : null;
        if (projDir != null) {
            Map<String, byte[]> webAssets = new LinkedHashMap<String, byte[]>();
            collectDirBytes(new File(projDir, "assets"), "assets/", webAssets);
            collectDirBytes(new File(projDir, "images"), "images/", webAssets);
            collectDirBytes(new File(projDir, "vector"), "vector/", webAssets);
            for (Map.Entry<String, byte[]> ae : webAssets.entrySet()) {
                File dst = new File(outDir, ae.getKey());
                if (dst.getParentFile() != null && !dst.getParentFile().exists()) dst.getParentFile().mkdirs();
                writeBytes(dst, ae.getValue());
                written.add(ae.getKey());
            }
        }
        return new CompileResult(true, "Website ready: " + new File(outDir, "index.html").getAbsolutePath(), name, "", outDir, false, written);
    }

    public static CompileResult exportFlutterProject(PxAnalyzer.Result analysis, String pxSource, File baseExportDir) throws IOException {
        List<String> written = new ArrayList<String>();
        String name = (analysis.program != null && analysis.program.appConfig != null && analysis.program.appConfig.name != null)
        ? analysis.program.appConfig.name.trim() : "PrimX_Flutter";
        String pkg = sanitizeFolderName(name).toLowerCase(Locale.US);
        File outDir = new File(baseExportDir, sanitizeFolderName(name) + "_flutter");
        if (!outDir.exists() && !outDir.mkdirs()) {
            return new CompileResult(false, "Flutter export folder nahi bana: " + outDir.getAbsolutePath(), name, pkg, outDir, false, written);
        }
        writeUtf8(new File(outDir, "pubspec.yaml"),
        "name: " + pkg + "\ndescription: Generated by PrimX .px\nversion: 1.0.0+1\nenvironment:\n  sdk: '>=3.0.0 <4.0.0'\ndependencies:\n  flutter:\n    sdk: flutter\n");
        written.add("pubspec.yaml");
        writeUtf8(new File(outDir, "lib/main.dart"), PxWebFlutterGen.buildFlutterMainDart(analysis, name));
        written.add("lib/main.dart");
        writeUtf8(new File(outDir, "main.px"), pxSource == null ? "" : pxSource);
        written.add("main.px");
        return new CompileResult(true, "Flutter project ready: " + outDir.getAbsolutePath(), name, pkg, outDir, false, written);
    }

    public static String buildReactiveWebHtml(PxAnalyzer.Result analysis) {
        return PxWebFlutterGen.buildReactiveWebHtml(analysis);
    }

    public static CompileResult exportUniversalBundle(PxAnalyzer.Result analysis, String pxSource, File baseExportDir) {
        List<String> written = new ArrayList<String>();
        try {
            String name = (analysis.program != null && analysis.program.appConfig != null && analysis.program.appConfig.name != null
                    && !analysis.program.appConfig.name.trim().isEmpty())
                    ? analysis.program.appConfig.name.trim() : "PrimX_Universal";
            File rootDir = new File(baseExportDir, sanitizeFolderName(name) + "_universal");
            if (!rootDir.exists() && !rootDir.mkdirs()) {
                return new CompileResult(false, "Universal folder nahi bana: " + rootDir.getAbsolutePath(), name, "", rootDir, false, written);
            }
            writeBytes(new File(rootDir, "bytecode/app.pxb"), PxBytecodeCompiler.compileToBytes(analysis));
            written.add("bytecode/app.pxb");
            writeUtf8(new File(rootDir, "web/index.html"), buildReactiveWebHtml(analysis));
            written.add("web/index.html");
            writeUtf8(new File(rootDir, "native/main.cpp"), PxCppCodeGen.generateStandaloneCpp(analysis));
            written.add("native/main.cpp");
            String binName = sanitizeFolderName(name).toLowerCase(Locale.US);
            writeUtf8(new File(rootDir, "native/build_native.sh"),
                    "#!/usr/bin/env sh\nCXX=$(command -v clang++ || command -v g++)\n$CXX -std=c++17 -O3 -pthread main.cpp -o " + binName + " && ./" + binName + "\n");
            written.add("native/build_native.sh");
            writeUtf8(new File(rootDir, "native/build_windows.bat"),
                    "@echo off\r\ng++ -std=c++17 -O3 -pthread main.cpp -lws2_32 -o " + binName + ".exe && " + binName + ".exe\r\n");
            written.add("native/build_windows.bat");
            writeUtf8(new File(rootDir, "native/build_wasm.sh"),
                    "#!/usr/bin/env sh\nem++ -std=c++17 -O3 main.cpp -o index.html\n");
            written.add("native/build_wasm.sh");
            writeUtf8(new File(rootDir, "web/manifest.json"),
                    "{\n  \"name\": \"" + escJava(name) + "\",\n  \"short_name\": \"" + escJava(name)
                    + "\",\n  \"start_url\": \"./index.html\",\n  \"display\": \"standalone\"\n}\n");
            written.add("web/manifest.json");
            writeUtf8(new File(rootDir, "flutter/pubspec.yaml"),
                    "name: " + binName + "\ndescription: Generated by PrimX .px\nversion: 1.0.0+1\nenvironment:\n  sdk: '>=3.0.0 <4.0.0'\ndependencies:\n  flutter:\n    sdk: flutter\n");
            written.add("flutter/pubspec.yaml");
            writeUtf8(new File(rootDir, "flutter/lib/main.dart"), PxWebFlutterGen.buildFlutterMainDart(analysis, name));
            written.add("flutter/lib/main.dart");
            GeneratedProject androidProj = generateAndroidProject(pxSource, baseExportDir);
            boolean hasCpp = false;
            for (Map.Entry<String, String> entry : androidProj.files.entrySet()) {
                writeUtf8(new File(rootDir, "android/" + entry.getKey()), entry.getValue());
                written.add("android/" + entry.getKey());
                if (entry.getKey().endsWith(".cpp")) hasCpp = true;
            }
            writeUtf8(new File(rootDir, "main.px"), pxSource == null ? "" : pxSource);
            written.add("main.px");
            return new CompileResult(true, "Universal Bundle ready (Android + Web + Native + PXB): " + rootDir.getAbsolutePath(),
                    androidProj.appName, androidProj.packageName, rootDir, hasCpp, written);
        } catch (Throwable t) {
            String err = (t.getMessage() != null && !t.getMessage().isEmpty()) ? t.getMessage() : t.getClass().getSimpleName();
            return new CompileResult(false, err, "", "", null, false, written);
        }
    }

    public static String createAppTemplate(String appName, String pkgName) {
        return PxWebFlutterGen.createAppTemplate(appName, pkgName);
    }

    public static String createConsoleTemplate(String scriptName) {
        return PxWebFlutterGen.createConsoleTemplate(scriptName);
    }

    private static byte[] readBytes(File f) throws IOException {
        FileInputStream fis = new FileInputStream(f);
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while ((n = fis.read(buf)) != -1) bos.write(buf, 0, n);
            return bos.toByteArray();
        } finally { fis.close(); }
    }

    private static void writeUtf8(File file, String content) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        FileOutputStream fos = new FileOutputStream(file);
        try {
            fos.write((content == null ? "" : content).getBytes("UTF-8"));
            fos.flush();
        } finally { fos.close(); }
    }

    private static String sanitizeFolderName(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "PrimX_PxApp";
        StringBuilder sb = new StringBuilder();
        String trimmed = raw.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '-') sb.append(c);
            else if (c == ' ') sb.append('_');
        }
        return sb.length() == 0 ? "PrimX_PxApp" : sb.toString();
    }

    // ==================== REAL AOT .PX -> ANDROID JAVA COMPILER ====================

    static String safeJavaId(String raw) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            sb.append((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' ? c : '_');
        }
        return sb.length() == 0 ? "x" : sb.toString();
    }

    private static String generatePxRtJava(String pkg) {
        StringBuilder s = new StringBuilder(28000);
        appendRtCore(s, pkg);
        appendRtUi(s);
        appendRtModules(s);
        appendRtDialogs(s);
        appendRtBridge(s);
        appendRtLang(s);
        s.append("}\n");
        return s.toString();
    }

    private static void appendRtCore(StringBuilder s, String pkg) {
        s.append("package ").append(pkg).append(";\n\n");
        s.append("import android.app.*;\nimport android.content.*;\nimport android.content.pm.PackageManager;\n");
        s.append("import android.database.Cursor;\nimport android.database.sqlite.*;\n");
        s.append("import android.graphics.*;\nimport android.graphics.drawable.*;\n");
        s.append("import android.hardware.*;\nimport android.hardware.camera2.*;\nimport android.location.*;\n");
        s.append("import android.media.*;\nimport android.net.*;\nimport android.os.*;\n");
        s.append("import android.provider.*;\nimport android.speech.tts.TextToSpeech;\n");
        s.append("import android.text.*;\nimport android.util.*;\n");
        s.append("import android.view.*;\nimport android.webkit.*;\nimport android.widget.*;\n");
        s.append("import org.json.*;\nimport java.io.*;\nimport java.lang.reflect.*;\n");
        s.append("import java.net.*;\nimport java.security.MessageDigest;\nimport java.text.*;\nimport java.util.*;\n");
        s.append("import java.util.concurrent.*;\nimport java.util.concurrent.atomic.*;\nimport java.util.regex.*;\nimport java.util.zip.*;\n\n");
        s.append("public final class PxRt {\n");
        s.append("    public interface Dispatcher { Object call(String fn, Object... args); boolean renderScreen(String name); Object callObjMethod(PxObj obj, String m, Object... args); Object callSuperMethod(PxSuperRef sup, String m, Object... args); }\n");
        s.append("    public interface PxFn { Object call(Object... args); }\n");
        s.append("    public interface ExprFn { Object eval(); }\n");
        s.append("    public interface Action { Object run(); }\n");
        s.append("    public interface IntAction { void run(long value); }\n");
        s.append("    public interface TabAction { void run(Object value, long index, String label); }\n");
        s.append("    public interface TouchAction { void run(long x, long y, boolean down); }\n");
        s.append("    public interface SlotRenderer { void render(ViewGroup parent); }\n");
        s.append("    public interface ItemRenderer { void render(ViewGroup parent, Object item); }\n");
        s.append("    public interface ListRowRenderer { void render(ViewGroup parent, Object item, int index); }\n");
        s.append("    public static final class PxSuperRef { public final PxObj instance; public final String superClassKey; public PxSuperRef(PxObj o, String sk) { this.instance = o; this.superClassKey = sk; } }\n");
        s.append("    private interface DlgLauncher<T> { void show(CountDownLatch l, AtomicReference<T> r); }\n");
        s.append("    private interface ObjTask { Object run(); }\n\n");
        s.append("    public static final class PxList extends ArrayList<Object> { private static final long serialVersionUID = 1L; public PxList() {} public PxList(int c) { super(Math.max(0, c)); } }\n");
        s.append("    public static final class PxMap extends LinkedHashMap<String, Object> { private static final long serialVersionUID = 1L; }\n");
        s.append("    public static final Object UNSET = new Object();\n");
        s.append("    public static final class PxObj {\n");
        s.append("        public final String className, classKey; public final String[] types; public final PxMap fields = new PxMap();\n");
        s.append("        public PxObj(String cn, String ck, String[] ts) { this.className = cn; this.classKey = ck; this.types = ts; }\n");
        s.append("        public boolean isA(String n) { for (String t : types) if (t.equals(n)) return true; return false; }\n");
        s.append("        @Override public String toString() { return className + fields.toString(); }\n");
        s.append("    }\n");
        s.append("    public static final class PxThrown extends RuntimeException {\n");
        s.append("        private static final long serialVersionUID = 1L; public final Object value;\n");
        s.append("        public PxThrown(Object v) { super(toStr(v)); this.value = v; }\n");
        s.append("        @Override public synchronized Throwable fillInStackTrace() { return this; }\n");
        s.append("    }\n");
        s.append("    public static Object unwrapError(Throwable t) { return (t instanceof PxThrown) ? ((PxThrown) t).value : rootMsg(t); }\n");
        s.append("    public static final class PxBytes {\n");
        s.append("        public final byte[] data;\n");
        s.append("        public PxBytes(int n) { this.data = new byte[Math.max(0, n)]; }\n");
        s.append("        public PxBytes(byte[] raw) { this.data = raw == null ? new byte[0] : raw; }\n");
        s.append("        public long get(long idx) { int i = (int) idx; return (i >= 0 && i < data.length) ? (long) (data[i] & 0xFF) : 0L; }\n");
        s.append("        public boolean set(long idx, long v) { int i = (int) idx; if (i >= 0 && i < data.length) { data[i] = (byte) (v & 0xFF); return true; } return false; }\n");
        s.append("    }\n");
        s.append("    public static final class Scope {\n");
        s.append("        public final Scope parent; public final boolean reactive;\n");
        s.append("        public final Map<String, Object> vars = Collections.synchronizedMap(new LinkedHashMap<String, Object>());\n");
        s.append("        public Scope(Scope p, boolean r) { this.parent = p; this.reactive = r; }\n");
        s.append("        public void def(String n, Object v) { vars.put(n, v); PxRt r = activeInstance; if (reactive && r != null) { r.trackCol(v, n); r.scheduleFlush(n); } }\n");
        s.append("        public Object get(String n) { PxRt r = activeInstance; for (Scope c = this; c != null; c = c.parent) if (c.vars.containsKey(n)) { if (c.reactive && r != null) r.recordRead(n); return c.vars.get(n); } return null; }\n");
        s.append("        public boolean has(String n) { for (Scope c = this; c != null; c = c.parent) if (c.vars.containsKey(n)) return true; return false; }\n");
        s.append("        public void set(String n, Object v) { PxRt r = activeInstance; for (Scope c = this; c != null; c = c.parent) if (c.vars.containsKey(n)) { c.vars.put(n, v); if (c.reactive && r != null) { r.trackCol(v, n); r.scheduleFlush(n); } return; } vars.put(n, v); if (reactive && r != null) { r.trackCol(v, n); r.scheduleFlush(n); } }\n");
        s.append("    }\n");
        s.append("    private static final class Binding { final Set<String> deps = new HashSet<String>(); final List<Binding> children = new ArrayList<Binding>(); final Runnable apply; boolean disposed = false; Binding(Runnable a) { this.apply = a; } }\n");
        s.append("    private static final class TimerEntry { volatile ScheduledFuture<?> future; final AtomicBoolean active = new AtomicBoolean(true), busy = new AtomicBoolean(false); }\n");
        s.append("    private static final class DbHelper extends SQLiteOpenHelper {\n");
        s.append("        DbHelper(Context ctx) { super(ctx.getApplicationContext(), \"primx_app.db\", null, 1); }\n");
        s.append("        @Override public void onConfigure(SQLiteDatabase db) { super.onConfigure(db); try { db.enableWriteAheadLogging(); } catch (Throwable ignored) {} }\n");
        s.append("        @Override public void onCreate(SQLiteDatabase db) { db.execSQL(\"CREATE TABLE IF NOT EXISTS px_kv (k TEXT PRIMARY KEY, v TEXT)\"); }\n");
        s.append("        @Override public void onUpgrade(SQLiteDatabase db, int o, int n) { onCreate(db); }\n");
        s.append("    }\n\n");
        s.append("    private static final Handler MAIN = new Handler(Looper.getMainLooper());\n");
        s.append("    private static final Random RNG = new Random();\n");
        s.append("    private static final Object NO_MATCH = new Object();\n");
        s.append("    private static final List<ClassLoader> extraDexLoaders = new ArrayList<ClassLoader>();\n");
        s.append("    private static volatile PxRt activeInstance;\n");
        s.append("    public final Scope rootScope = new Scope(null, true);\n");
        s.append("    private final Activity activity; private final Dispatcher dispatcher; private final DbHelper dbHelper;\n");
        s.append("    private final ExecutorService worker = Executors.newSingleThreadExecutor(), asyncPool = Executors.newCachedThreadPool();\n");
        s.append("    private final ScheduledExecutorService timerPool = Executors.newSingleThreadScheduledExecutor();\n");
        s.append("    private final LruCache<String, Bitmap> imgCache = new LruCache<String, Bitmap>(48);\n");
        s.append("    private final Map<String, View> widgetsById = new HashMap<String, View>();\n");
        s.append("    private final Map<String, TimerEntry> timers = new HashMap<String, TimerEntry>();\n");
        s.append("    private final List<Binding> bindings = new ArrayList<Binding>();\n");
        s.append("    private final Set<String> dirtyVars = new HashSet<String>();\n");
        s.append("    private final IdentityHashMap<Object, Set<String>> colOwners = new IdentityHashMap<Object, Set<String>>();\n");
        s.append("    private static final class NavEntry { final String screen; final Object payload; NavEntry(String s0, Object p) { this.screen = s0; this.payload = p; } }\n");
        s.append("    private final Deque<NavEntry> navStack = new ArrayDeque<NavEntry>();\n");
        s.append("    private volatile Object curNavArg = null;\n");
        s.append("    private FrameLayout rootHost; private LinearLayout topSlot, bottomSlot; private TextView bannerView;\n");
        s.append("    private Runnable hideBannerTask; private Scope curScreenScope; private String curScreen = \"\"; private boolean curHasBottom = false;\n");
        s.append("    private volatile boolean stopped = false, flushQueued = false, netCancelled = false, torchOn = false, audioReady = false, audioLoop = false;\n");
        s.append("    private volatile Set<String> readTracker = null; private Binding activeOwner = null;\n");
        s.append("    private volatile HttpURLConnection activeConn; private volatile Dialog activeDialog; private MediaPlayer audioPlayer;\n");
        s.append("    private volatile long lastStatus = 0L, lastExit = 0L; private volatile String lastError = \"\"; private int notifyId = 4100;\n\n");
        s.append("    private SensorManager sensorMgr; private SensorEventListener sensorLst; private TextToSpeech tts;\n");
        s.append("    private volatile boolean sensorsOn = false, ttsReady = false; private volatile String pendingTts = null;\n");
        s.append("    private volatile double ax, ay, az, gx, gy, gz, lux, prox;\n\n");
        s.append("    private volatile ServerSocket httpSrv; private volatile boolean httpSrvOn = false; private volatile int httpSrvPort = 0; private int appBgColor = 0xFF0D1117;\n");
        s.append("    private final Map<String, Socket> wsSocks = Collections.synchronizedMap(new HashMap<String, Socket>());\n");
        s.append("    private final Map<String, OutputStream> wsOuts = Collections.synchronizedMap(new HashMap<String, OutputStream>());\n");
        s.append("    private final Set<String> allowCaps = new HashSet<String>(), denyCaps = new HashSet<String>();\n");
        s.append("    private final List<String> reqPerms = new ArrayList<String>();\n");
        s.append("    private volatile boolean strictCap = false, permScreenOn = true;\n");
        s.append("    private volatile CountDownLatch pickLatch; private volatile AtomicReference<String> pickRes; private volatile int pickCode;\n\n");
        s.append("    public PxRt(Activity act, String[] perms, Dispatcher d) {\n");
        s.append("        this.activity = act; this.dispatcher = d; this.dbHelper = new DbHelper(act); activeInstance = this;\n");
        s.append("        if (Build.VERSION.SDK_INT >= 21 && act.getWindow() != null) try { act.getWindow().setStatusBarColor(0xFF161B22); act.getWindow().setNavigationBarColor(0xFF0D1117); } catch (Throwable ignored) {}\n");
        s.append("        if (perms != null) Collections.addAll(reqPerms, perms);\n    }\n");
        s.append("    public void configureSandbox(String[] al, String[] dn, boolean strict, boolean showSheet) {\n");
        s.append("        allowCaps.clear(); denyCaps.clear(); strictCap = strict; permScreenOn = showSheet;\n");
        s.append("        if (al != null) for (String x : al) addCapRule(x, allowCaps);\n");
        s.append("        if (dn != null) for (String x : dn) addCapRule(x, denyCaps);\n    }\n");
        s.append("    private void addCapRule(String raw, Set<String> dst) {\n");
        s.append("        if (raw == null || raw.trim().isEmpty()) return; String k = raw.trim().toLowerCase(Locale.US); int lp = k.indexOf('('); if (lp > 0) k = k.substring(0, lp).trim();\n");
        s.append("        if (\"internet\".equals(k) || \"jaal\".equals(k)) k = \"net\"; else if (\"storage\".equals(k) || \"faile\".equals(k)) k = \"files\";\n");
        s.append("        dst.add(k);\n    }\n");
        s.append("    private void checkCap(String cap) {\n");
        s.append("        if (denyCaps.contains(cap) || denyCaps.contains(\"all\") || denyCaps.contains(\"sab\")) throw new SecurityException(\"Permission denied by policy: \" + cap);\n");
        s.append("        if (strictCap && !allowCaps.contains(\"all\") && !allowCaps.contains(\"sab\") && !allowCaps.contains(cap)) throw new SecurityException(\"Strict sandbox blocked: \" + cap);\n    }\n");
        s.append("    public void onLifecycle(final String hook) { if (!stopped && !worker.isShutdown()) worker.execute(new Runnable() { @Override public void run() { try { dispatcher.call(hook); } catch (Throwable ignored) {} } }); }\n");
        s.append("    public void onActivityResult(int rq, int rs, Intent data) {\n");
        s.append("        if (pickLatch == null || rq != pickCode) return; String out = \"\";\n");
        s.append("        try { if (rs == Activity.RESULT_OK && data != null) {\n");
        s.append("            if (rq == 9203 && data.getExtras() != null && data.getExtras().get(\"data\") instanceof Bitmap) {\n");
        s.append("                File f = new File(activity.getCacheDir(), \"px_photo_\" + System.currentTimeMillis() + \".jpg\"); FileOutputStream fo = new FileOutputStream(f); ((Bitmap) data.getExtras().get(\"data\")).compress(Bitmap.CompressFormat.JPEG, 92, fo); fo.flush(); fo.close(); out = f.getAbsolutePath();\n");
        s.append("            } else if (data.getData() != null) {\n");
        s.append("                Uri u = data.getData(); File f = new File(activity.getCacheDir(), \"px_pick_\" + System.currentTimeMillis() + (rq == 9202 ? \".jpg\" : \".bin\"));\n");
        s.append("                InputStream is = activity.getContentResolver().openInputStream(u); if (is != null) { FileOutputStream fo = new FileOutputStream(f); byte[] b = new byte[8192]; int n; while ((n = is.read(b)) > 0) fo.write(b, 0, n); fo.flush(); fo.close(); is.close(); out = f.getAbsolutePath(); }\n");
        s.append("            } } } catch (Throwable ignored) {}\n");
        s.append("        if (pickRes != null) pickRes.set(out); CountDownLatch l = pickLatch; pickLatch = null; if (l != null) l.countDown();\n    }\n");
        s.append("    private String pickMedia(final String mode, final String mime) {\n");
        s.append("        if (Looper.myLooper() == Looper.getMainLooper()) return \"\";\n");
        s.append("        final CountDownLatch l = new CountDownLatch(1); final AtomicReference<String> r = new AtomicReference<String>(\"\");\n");
        s.append("        final int code = \"photo\".equals(mode) ? 9203 : (\"image\".equals(mode) ? 9202 : 9201);\n");
        s.append("        pickLatch = l; pickRes = r; pickCode = code;\n");
        s.append("        MAIN.post(new Runnable() { @Override public void run() { try { Intent it = \"photo\".equals(mode) ? new Intent(MediaStore.ACTION_IMAGE_CAPTURE) : new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(\"image\".equals(mode) ? \"image/*\" : (mime != null && !mime.isEmpty() ? mime : \"*/*\")); activity.startActivityForResult(it, code); } catch (Throwable t) { pickLatch = null; l.countDown(); } } });\n");
        s.append("        try { l.await(); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }\n");
        s.append("        return r.get();\n    }\n");
        s.append("    public void onPermResult(String[] ps, int[] gr) {\n");
        s.append("        if (ps == null || gr == null) return;\n");
        s.append("        for (int i = 0; i < ps.length && i < gr.length; i++) {\n");
        s.append("            final String p = ps[i]; final boolean ok = gr[i] == PackageManager.PERMISSION_GRANTED;\n");
        s.append("            worker.execute(new Runnable() { @Override public void run() { try { dispatcher.call(\"onPerm\", p, Boolean.valueOf(ok)); } catch (Throwable ignored) {} } });\n        }\n    }\n");
        s.append("    private boolean openAppSettings() { try { activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse(\"package:\" + activity.getPackageName()))); return true; } catch (Throwable t) { return false; } }\n");
        s.append("    private boolean openSpecialPerm(String raw) {\n");
        s.append("        if (Build.VERSION.SDK_INT < 23) return false;\n");
        s.append("        for (String p : resPerms(raw)) {\n");
        s.append("            if (\"android.permission.MANAGE_EXTERNAL_STORAGE\".equals(p) && Build.VERSION.SDK_INT >= 30) { try { activity.startActivity(new Intent(\"android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION\", Uri.parse(\"package:\" + activity.getPackageName()))); return true; } catch (Throwable t) { return openAppSettings(); } }\n");
        s.append("            if (\"android.permission.SYSTEM_ALERT_WINDOW\".equals(p)) { try { activity.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse(\"package:\" + activity.getPackageName()))); return true; } catch (Throwable t) { return openAppSettings(); } }\n");
        s.append("        } return false;\n    }\n");
        s.append("    private List<String> missingPermsList() {\n");
        s.append("        List<String> out = new ArrayList<String>(); if (Build.VERSION.SDK_INT < 23) return out;\n");
        s.append("        Set<String> seen = new LinkedHashSet<String>();\n");
        s.append("        for (String r : reqPerms) for (String p : resPerms(r)) {\n");
        s.append("            if (\"android.permission.INTERNET\".equals(p) || \"android.permission.VIBRATE\".equals(p) || \"android.permission.FOREGROUND_SERVICE\".equals(p)) continue;\n");
        s.append("            if (seen.add(p) && !hwHasPerm(p)) out.add(p);\n        } return out;\n    }\n");
        s.append("    private void reqMissingNow(List<String> miss) {\n");
        s.append("        if (Build.VERSION.SDK_INT < 23 || miss == null || miss.isEmpty()) return; List<String> rtMs = new ArrayList<String>();\n");
        s.append("        for (String p : miss) { if (\"android.permission.MANAGE_EXTERNAL_STORAGE\".equals(p) || \"android.permission.SYSTEM_ALERT_WINDOW\".equals(p)) openSpecialPerm(p); else rtMs.add(p); }\n");
        s.append("        if (!rtMs.isEmpty()) { final String[] arr = rtMs.toArray(new String[0]); MAIN.post(new Runnable() { @Override public void run() { try { activity.requestPermissions(arr, 9015); } catch (Throwable ignored) {} } }); }\n    }\n");
        s.append("    private void showPermSheet(final List<String> miss) {\n");
        s.append("        if (miss == null || miss.isEmpty()) return;\n");
        s.append("        MAIN.post(new Runnable() { @Override public void run() {\n");
        s.append("            dlgCloseNow(); final Dialog d = dlgBase(); LinearLayout c = dlgCard(true);\n");
        s.append("            View hd = new View(activity); hd.setBackground(roundBg(0xFF484F58, dp(3))); LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(40), dp(4)); hlp.gravity = Gravity.CENTER_HORIZONTAL; hlp.bottomMargin = dp(14); c.addView(hd, hlp);\n");
        s.append("            dlgHdr(c, \"Permissions Required\", \"Is app ko sahi se chalne ke liye ye permissions chahiye:\");\n");
        s.append("            ScrollView sv = new ScrollView(activity); LinearLayout lb = new LinearLayout(activity); lb.setOrientation(LinearLayout.VERTICAL);\n");
        s.append("            for (int i = 0; i < miss.size(); i++) { String p = miss.get(i); int dt = p.lastIndexOf('.'); String sn = (dt >= 0 ? p.substring(dt + 1) : p).replace('_', ' '); TextView rw = new TextView(activity); rw.setText(\"• \" + sn); rw.setTextColor(0xFFF0F6FC); rw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); rw.setPadding(dp(14), dp(11), dp(14), dp(11)); rw.setBackground(roundBorderBg(0xFF21262D, dp(12), dp(1), 0xFF30363D)); LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); rlp.bottomMargin = dp(8); lb.addView(rw, rlp); }\n");
        s.append("            sv.addView(lb, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); slp.bottomMargin = dp(14); c.addView(sv, slp);\n");
        s.append("            LinearLayout r = dlgRow(); TextView bL = dlgBtn(\"Later\", 0xFF21262D, 0xFFC9D1D9); bL.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });\n");
        s.append("            TextView bS = dlgBtn(\"Settings\", 0xFF30363D, 0xFFF0F6FC); ((LinearLayout.LayoutParams) bS.getLayoutParams()).leftMargin = dp(8); bS.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); openAppSettings(); } });\n");
        s.append("            TextView bA = dlgBtn(\"Allow\", 0xFF238636, Color.WHITE); ((LinearLayout.LayoutParams) bA.getLayoutParams()).leftMargin = dp(8); bA.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); reqMissingNow(miss); } });\n");
        s.append("            r.addView(bL); r.addView(bS); r.addView(bA); c.addView(r); dlgShow(d, c, true);\n        } });\n    }\n");
        s.append("    public Scope activeScope() { return curScreenScope != null ? curScreenScope : rootScope; }\n");
        s.append("    public void setAppBg(int col) { appBgColor = col; }\n");
        s.append("    public void setScreenBg(int col) { if (rootHost != null) rootHost.setBackgroundColor(col); }\n");
        s.append("    public Object runParallel(Object tasks) { if (tasks instanceof List) { List<?> ls = (List<?>) tasks; for (int i = 0; i < ls.size(); i++) runAsync(ls.get(i), null); } return Boolean.TRUE; }\n");
        s.append("    public void startApp(String first, String title) {\n");
        s.append("        rootHost = new FrameLayout(activity); rootHost.setBackgroundColor(appBgColor); activity.setContentView(rootHost);\n");
        s.append("        if (permScreenOn) { List<String> ms = missingPermsList(); if (!ms.isEmpty()) showPermSheet(ms); }\n");
        s.append("        if (first != null && !first.isEmpty() && dispatcher.renderScreen(first)) return;\n");
        s.append("        TextView tv = new TextView(activity); tv.setText(title != null ? title : \"PrimX\"); tv.setTextColor(Color.WHITE); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f); tv.setPadding(dp(20), dp(24), dp(20), dp(20));\n");
        s.append("        rootHost.addView(tv); attachBanner();\n    }\n");
        s.append("    public boolean goBack() { if (navStack.isEmpty()) return false; final NavEntry p = navStack.pop(); curNavArg = p.payload; MAIN.post(new Runnable() { @Override public void run() { dispatcher.renderScreen(p.screen); } }); return true; }\n");
        s.append("    public Object navigate(final String sc) { return navigate(sc, null); }\n");
        s.append("    public Object navigate(final String sc, final Object payload) { if (!curScreen.isEmpty() && !curScreen.equals(sc)) navStack.push(new NavEntry(curScreen, curNavArg)); curNavArg = payload; MAIN.post(new Runnable() { @Override public void run() { if (!dispatcher.renderScreen(sc)) showBanner(\"Screen not found: \" + sc); } }); return null; }\n");
        s.append("    public Object runAsync(final Object fn, final Object arg) {\n");
        s.append("        if (stopped || asyncPool.isShutdown()) return Boolean.FALSE;\n");
        s.append("        asyncPool.execute(new Runnable() { @Override public void run() { try { fireDirect(fn, arg); } catch (Throwable t) { if (!stopped) showBanner(\"Error: \" + rootMsg(t)); } } });\n");
        s.append("        return Boolean.TRUE;\n    }\n");
        s.append("    private Object fireDirect(Object fn, Object arg) { if (fn instanceof PxFn) return arg == null ? ((PxFn) fn).call() : ((PxFn) fn).call(arg); if (fn != null) return arg == null ? dispatcher.call(toStr(fn)) : dispatcher.call(toStr(fn), arg); return null; }\n");
        s.append("    public Object print(Object msg) { showBanner(toStr(msg)); return null; }\n");
    }

    private static void appendRtUi(StringBuilder s) {
        s.append("    public Scope beginScreenScope(String name) {\n");
        s.append("        curScreen = name; stopAllTimers(); releaseVideos();\n");
        s.append("        rootHost.removeAllViews(); widgetsById.clear(); bindings.clear();\n");
        s.append("        curScreenScope = new Scope(rootScope, true); return curScreenScope;\n    }\n");
        s.append("    public void defState(Scope sc, String n, Object v) { sc.def(n, v); }\n");
        s.append("    public ViewGroup beginScaffold(boolean hasTop, boolean hasBottom, boolean hasOwnScroll) {\n");
        s.append("        curHasBottom = hasBottom;\n");
        s.append("        LinearLayout scf = new LinearLayout(activity); scf.setOrientation(LinearLayout.VERTICAL);\n");
        s.append("        topSlot = new LinearLayout(activity); topSlot.setOrientation(LinearLayout.VERTICAL);\n");
        s.append("        scf.addView(topSlot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));\n");
        s.append("        ViewGroup bodyOut;\n");
        s.append("        if (hasOwnScroll) {\n");
        s.append("            LinearLayout bc = new LinearLayout(activity); bc.setOrientation(LinearLayout.VERTICAL);\n");
        s.append("            bc.setPadding(dp(12), hasTop ? dp(8) : dp(14), dp(12), dp(8));\n");
        s.append("            scf.addView(bc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)); bodyOut = bc;\n");
        s.append("        } else {\n");
        s.append("            ScrollView sv = new ScrollView(activity); sv.setFillViewport(true);\n");
        s.append("            LinearLayout ct = new LinearLayout(activity); ct.setOrientation(LinearLayout.VERTICAL);\n");
        s.append("            ct.setPadding(dp(16), hasTop ? dp(12) : dp(18), dp(16), hasBottom ? dp(16) : dp(72));\n");
        s.append("            sv.addView(ct, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));\n");
        s.append("            scf.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)); bodyOut = ct;\n");
        s.append("        }\n");
        s.append("        bottomSlot = new LinearLayout(activity); bottomSlot.setOrientation(LinearLayout.VERTICAL);\n");
        s.append("        scf.addView(bottomSlot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));\n");
        s.append("        rootHost.addView(scf, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));\n");
        s.append("        return bodyOut;\n    }\n");
        s.append("    public void addTopBar(View v) { if (topSlot != null && v != null) topSlot.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); }\n");
        s.append("    public void addBottomBar(View v) { if (bottomSlot != null && v != null) bottomSlot.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); }\n");
        s.append("    public void addFab(View v) { if (rootHost == null || v == null) return; FrameLayout.LayoutParams f = new FrameLayout.LayoutParams(dp(56), dp(56)); f.gravity = Gravity.BOTTOM | Gravity.END; f.rightMargin = dp(20); f.bottomMargin = curHasBottom ? dp(78) : dp(24); rootHost.addView(v, f); }\n");
        s.append("    public void finishScaffold() { attachBanner(); }\n");
        s.append("    public void mountIf(ViewGroup p, final boolean inRow, final SlotRenderer r) {\n");
        s.append("        final LinearLayout sl = new LinearLayout(activity); sl.setOrientation(inRow ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);\n");
        s.append("        p.addView(sl, new LinearLayout.LayoutParams(inRow ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));\n");
        s.append("        bindReactive(new Runnable() { @Override public void run() { sl.removeAllViews(); r.render(sl); if (inRow) for (int i = 0; i < sl.getChildCount(); i++) { ViewGroup.LayoutParams clp = sl.getChildAt(i).getLayoutParams(); if (clp instanceof LinearLayout.LayoutParams && clp.width == 0 && ((LinearLayout.LayoutParams) clp).weight > 0f) { clp.width = ViewGroup.LayoutParams.WRAP_CONTENT; ((LinearLayout.LayoutParams) clp).weight = 0f; } } } });\n    }\n");
        s.append("    public void mountFor(ViewGroup p, boolean inRow, final ExprFn itFn, final ItemRenderer r) {\n");
        s.append("        final LinearLayout sl = new LinearLayout(activity); sl.setOrientation(inRow ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);\n");
        s.append("        p.addView(sl, new LinearLayout.LayoutParams(inRow ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));\n");
        s.append("        bindReactive(new Runnable() { @Override public void run() { sl.removeAllViews(); List<Object> ls = toIter(itFn.eval()); for (int i = 0; i < ls.size(); i++) r.render(sl, ls.get(i)); } });\n    }\n");
        s.append("    private void bindReactive(Runnable a) { Binding b = new Binding(a); bindings.add(b); if (activeOwner != null) activeOwner.children.add(b); evalBinding(b); }\n");
        s.append("    private void disposeChildren(Binding b) { for (int i = 0; i < b.children.size(); i++) { Binding c = b.children.get(i); c.disposed = true; disposeChildren(c); bindings.remove(c); } b.children.clear(); }\n");
        s.append("    private void evalBinding(Binding b) {\n");
        s.append("        if (b.disposed) return; disposeChildren(b);\n");
        s.append("        Set<String> pt = readTracker; Binding po = activeOwner; Set<String> tr = new HashSet<String>();\n");
        s.append("        readTracker = tr; activeOwner = b;\n");
        s.append("        try { b.apply.run(); } finally { readTracker = pt; activeOwner = po; }\n");
        s.append("        b.deps.clear(); b.deps.addAll(tr);\n    }\n");
        s.append("    void recordRead(String n) { Set<String> t = readTracker; if (t != null) t.add(n); }\n");
        s.append("    void trackCol(Object v, String n) { if (v instanceof PxList || v instanceof PxMap || v instanceof PxObj) synchronized (colOwners) { Set<String> s0 = colOwners.get(v); if (s0 == null) { s0 = new HashSet<String>(); colOwners.put(v, s0); } s0.add(n); } }\n");
        s.append("    private void notifyCol(Object c) { List<String> ns = null; synchronized (colOwners) { Set<String> o = colOwners.get(c); if (o != null && !o.isEmpty()) ns = new ArrayList<String>(o); } if (ns != null) for (int i = 0; i < ns.size(); i++) scheduleFlush(ns.get(i)); }\n");
        s.append("    void scheduleFlush(String n) {\n");
        s.append("        if (stopped) return; synchronized (dirtyVars) { dirtyVars.add(n); if (flushQueued) return; flushQueued = true; }\n");
        s.append("        MAIN.post(new Runnable() { @Override public void run() {\n");
        s.append("            Set<String> b; synchronized (dirtyVars) { b = new HashSet<String>(dirtyVars); dirtyVars.clear(); flushQueued = false; }\n");
        s.append("            if (stopped || b.isEmpty()) return; List<Binding> sn = new ArrayList<Binding>(bindings);\n");
        s.append("            for (int i = 0; i < sn.size(); i++) { Binding x = sn.get(i); if (!x.disposed) for (String d : b) if (x.deps.contains(d)) { evalBinding(x); break; } }\n");
        s.append("        } });\n    }\n");
        s.append("    public LinearLayout wBar(boolean top, String bg) {\n");
        s.append("        LinearLayout b = new LinearLayout(activity); b.setOrientation(LinearLayout.HORIZONTAL); b.setGravity(Gravity.CENTER_VERTICAL);\n");
        s.append("        b.setBackgroundColor(parseColor(bg, 0xFF161B22)); b.setPadding(dp(12), dp(top ? 10 : 8), dp(12), dp(top ? 10 : 8));\n");
        s.append("        if (Build.VERSION.SDK_INT >= 21) b.setElevation(dp(top ? 4 : 8)); return b;\n    }\n");
        s.append("    public void addBarChild(LinearLayout bar, View ch, boolean top, String wt, boolean last) {\n");
        s.append("        if (bar == null || ch == null) return;\n");
        s.append("        if (ch.getLayoutParams() instanceof LinearLayout.LayoutParams) {\n");
        s.append("            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();\n");
        s.append("            boolean ic = \"icon\".equals(wt) || \"fab\".equals(wt), st = \"input\".equals(wt) || \"spacer\".equals(wt) || (top && \"text\".equals(wt));\n");
        s.append("            if (!ic) lp.width = st ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT;\n");
        s.append("            lp.weight = st ? 1f : 0f; lp.bottomMargin = 0; if (!last) lp.rightMargin = dp(8);\n");
        s.append("        } bar.addView(ch);\n    }\n");
        s.append("    public ScrollView wScroll() { ScrollView sv = new ScrollView(activity); sv.setFillViewport(true); LinearLayout in = new LinearLayout(activity); in.setOrientation(LinearLayout.VERTICAL); in.setPadding(0, dp(4), 0, dp(12)); sv.addView(in, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); return sv; }\n");
        s.append("    public LinearLayout scrollInner(ScrollView sv) { return (LinearLayout) sv.getChildAt(0); }\n");
        s.append("    public View wList(int gapDp, final ExprFn dataFn, final ListRowRenderer rowRenderer) {\n");
        s.append("        final ListView lv = new ListView(activity); lv.setDivider(new ColorDrawable(Color.TRANSPARENT)); lv.setDividerHeight(dp(gapDp)); lv.setCacheColorHint(Color.TRANSPARENT); lv.setSelector(new ColorDrawable(Color.TRANSPARENT));\n");
        s.append("        final List<Object> items = new ArrayList<Object>();\n");
        s.append("        final BaseAdapter ad = new BaseAdapter() {\n");
        s.append("            @Override public int getCount() { return items.size(); }\n");
        s.append("            @Override public Object getItem(int p) { return items.get(p); }\n");
        s.append("            @Override public long getItemId(int p) { return p; }\n");
        s.append("            @Override public View getView(int p, View cv, ViewGroup pr) {\n");
        s.append("                LinearLayout rr; if (cv instanceof LinearLayout) { rr = (LinearLayout) cv; if (rr.getTag() instanceof Binding) disposeChildren((Binding) rr.getTag()); rr.removeAllViews(); }\n");
        s.append("                else { rr = new LinearLayout(activity); rr.setOrientation(LinearLayout.VERTICAL); rr.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); }\n");
        s.append("                Binding rowOwn = new Binding(null); rr.setTag(rowOwn); Set<String> pt = readTracker; Binding po = activeOwner; readTracker = null; activeOwner = rowOwn;\n");
        s.append("                try { rowRenderer.render(rr, items.get(p), p); } finally { readTracker = pt; activeOwner = po; }\n");
        s.append("                return rr;\n");
        s.append("            }\n");
        s.append("        };\n");
        s.append("        lv.setAdapter(ad);\n");
        s.append("        bindReactive(new Runnable() { @Override public void run() { List<Object> nx = toIter(dataFn.eval()); items.clear(); items.addAll(nx); ad.notifyDataSetChanged(); } });\n");
        s.append("        return lv;\n    }\n");
        s.append("    public FrameLayout wStack() { return new FrameLayout(activity); }\n");
        s.append("    public LinearLayout wGridFor(final int cols, final int gapDp, final ExprFn itFn, final ItemRenderer r) {\n");
        s.append("        final LinearLayout g = new LinearLayout(activity); g.setOrientation(LinearLayout.VERTICAL);\n");
        s.append("        bindReactive(new Runnable() { @Override public void run() { g.removeAllViews(); List<Object> ls = toIter(itFn.eval()); for (int i = 0; i < ls.size(); i++) { LinearLayout cell = new LinearLayout(activity); cell.setOrientation(LinearLayout.VERTICAL); r.render(cell, ls.get(i)); g.addView(cell); } packGrid(g, cols, gapDp); } });\n");
        s.append("        return g;\n    }\n");
        s.append("    public void packGrid(LinearLayout g, int cols, int gapDp) {\n");
        s.append("        int c = Math.max(1, Math.min(6, cols)), gap = dp(gapDp), n = g.getChildCount(); if (n == 0) return;\n");
        s.append("        List<View> cells = new ArrayList<View>(n); for (int i = 0; i < n; i++) cells.add(g.getChildAt(i)); g.removeAllViews();\n");
        s.append("        for (int i = 0; i < cells.size(); i += c) {\n");
        s.append("            LinearLayout row = new LinearLayout(activity); row.setOrientation(LinearLayout.HORIZONTAL);\n");
        s.append("            for (int k = 0; k < c; k++) { LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); if (k < c - 1) lp.rightMargin = gap; row.addView((i + k < cells.size()) ? cells.get(i + k) : new View(activity), lp); }\n");
        s.append("            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); if (i + c < cells.size()) rlp.bottomMargin = gap; g.addView(row, rlp);\n");
        s.append("        }\n    }\n");
        s.append("    public View wInput(final Scope sc, final String bv, String hint, boolean multi, int lines) {\n");
        s.append("        View v = wInput(sc, bv, hint); if ((multi || lines > 1) && v instanceof EditText) { EditText et = (EditText) v; et.setSingleLine(false); et.setMinLines(Math.max(3, lines)); et.setGravity(Gravity.TOP | Gravity.START); et.setBackground(roundBorderBg(0xFF0D1117, dp(14), dp(1), 0xFF30363D)); } return v;\n    }\n");
        s.append("    public LinearLayout wBox(boolean row, boolean card, String bg, boolean hasBg, int rad) {\n");
        s.append("        LinearLayout b = new LinearLayout(activity); b.setOrientation(row ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL); if (row) b.setGravity(Gravity.CENTER_VERTICAL);\n");
        s.append("        int p = card ? dp(14) : 0; b.setPadding(p, p, p, p);\n");
        s.append("        if (card || hasBg) { int c = parseColor(bg, 0xFF161B22); b.setBackground(card ? roundBorderBg(c, dp(rad), dp(1), 0xFF30363D) : roundBg(c, dp(rad))); } return b;\n    }\n");
        s.append("    public void finishBoxGaps(LinearLayout b, boolean row, int gDp) { int g = dp(gDp); if (g <= 0) return; for (int i = 0; i < b.getChildCount() - 1; i++) { ViewGroup.LayoutParams lp = b.getChildAt(i).getLayoutParams(); if (lp instanceof LinearLayout.LayoutParams) { if (row) ((LinearLayout.LayoutParams) lp).rightMargin = g; else ((LinearLayout.LayoutParams) lp).bottomMargin = g; } } }\n");
        s.append("    public View wInput(final Scope sc, final String bv, String hint) {\n");
        s.append("        final EditText et = new EditText(activity); et.setSingleLine(true); et.setTextColor(Color.WHITE); et.setHintTextColor(0xFF8B949E); et.setHint(hint == null ? \"\" : hint);\n");
        s.append("        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); et.setMinHeight(dp(44)); et.setGravity(Gravity.CENTER_VERTICAL); et.setPadding(dp(14), dp(10), dp(14), dp(10)); et.setBackground(roundBorderBg(0xFF0D1117, dp(22), dp(1), 0xFF30363D));\n");
        s.append("        if (bv != null && !bv.isEmpty()) {\n");
        s.append("            final boolean[] sy = new boolean[1];\n");
        s.append("            bindReactive(new Runnable() { @Override public void run() { String v = toStr(sc.get(bv)); if (!et.getText().toString().equals(v)) { sy[0] = true; et.setText(v); et.setSelection(v.length()); sy[0] = false; } } });\n");
        s.append("            et.addTextChangedListener(new TextWatcher() { @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {} @Override public void onTextChanged(CharSequence s, int a, int b, int c) {} @Override public void afterTextChanged(Editable e) { if (!sy[0]) { sy[0] = true; sc.set(bv, e == null ? \"\" : e.toString()); sy[0] = false; } } });\n");
        s.append("        } return et;\n    }\n");
        s.append("    public View wButton(String bg, String col, int sp, int rad, final ExprFn lf) {\n");
        s.append("        final TextView b = new TextView(activity); b.setGravity(Gravity.CENTER); b.setTypeface(Typeface.DEFAULT_BOLD); b.setSingleLine(true); b.setEllipsize(TextUtils.TruncateAt.END);\n");
        s.append("        b.setTextColor(parseColor(col, Color.WHITE)); b.setTextSize(TypedValue.COMPLEX_UNIT_SP, (float) sp); b.setPadding(dp(18), dp(11), dp(18), dp(11)); b.setBackground(roundBg(parseColor(bg, 0xFF238636), dp(rad)));\n");
        s.append("        if (lf != null) bindReactive(new Runnable() { @Override public void run() { b.setText(toStr(lf.eval())); } }); else b.setText(\"Button\"); return b;\n    }\n");
        s.append("    public View wIcon(String n, String col, String bg, boolean hasBg, int sz, boolean fab) {\n");
        s.append("        PxIconView iv = new PxIconView(activity); iv.setIcon(n); iv.setIconColor(parseColor(col, Color.WHITE)); int p = dp(fab ? 15 : 7); iv.setPadding(p, p, p, p);\n");
        s.append("        if (fab || hasBg) { GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(parseColor(bg, 0xFF2962FF)); iv.setBackground(g); }\n");
        s.append("        iv.setTag(Integer.valueOf(dp(sz))); return iv;\n    }\n");
        s.append("    public View wImage(int h, final ExprFn sf) { final ImageView iv = new ImageView(activity); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); iv.setTag(Integer.valueOf(dp(h))); if (sf != null) bindReactive(new Runnable() { @Override public void run() { loadImg(iv, toStr(sf.eval())); } }); return iv; }\n");
        s.append("    public View wVideo(int h, final ExprFn sf) { final PxVideoView vv = new PxVideoView(activity); vv.setTag(Integer.valueOf(dp(h))); if (sf != null) bindReactive(new Runnable() { @Override public void run() { String u = toStr(sf.eval()); if (!u.isEmpty()) vv.play(u); } }); return vv; }\n");
        s.append("    public View wCanvas(String bg, int h, int rad, final TouchAction ta) {\n");
        s.append("        PxCanvasView cv = new PxCanvasView(activity); cv.setCanvasBackground(parseColor(bg, 0xFF0D1117)); cv.setCornerRadiusDp((float) rad); cv.setTag(Integer.valueOf(dp(h)));\n");
        s.append("        if (!widgetsById.containsKey(\"__default_canvas__\")) widgetsById.put(\"__default_canvas__\", cv);\n");
        s.append("        if (ta != null) cv.setOnCanvasTouchListener(new PxCanvasView.OnCanvasTouchListener() { @Override public void onTouch(final long x, final long y, final boolean d) { if (!stopped && !worker.isShutdown()) worker.execute(new Runnable() { @Override public void run() { try { if (!stopped) ta.run(x, y, d); } catch (Throwable t) { if (!stopped) showBanner(\"Error: \" + rootMsg(t)); } } }); } });\n");
        s.append("        return cv;\n    }\n");
        s.append("    public View wToggle(String l, boolean v, final Action oc) { Switch sw = new Switch(activity); sw.setTextColor(Color.WHITE); sw.setText(l == null ? \"\" : l); sw.setChecked(v); if (oc != null) sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { @Override public void onCheckedChanged(CompoundButton b, boolean c) { runAction(oc); } }); return sw; }\n");
        s.append("    public View wSlider(boolean sk, int mx, int v, final IntAction oc) {\n");
        s.append("        ProgressBar p = sk ? new SeekBar(activity) : new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal); p.setMax(Math.max(1, mx)); p.setProgress(v);\n");
        s.append("        if (sk && oc != null && p instanceof SeekBar) ((SeekBar) p).setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { @Override public void onProgressChanged(SeekBar s0, final int pr, boolean u) { if (u && !stopped && !worker.isShutdown()) worker.execute(new Runnable() { @Override public void run() { try { if (!stopped) oc.run(pr); } catch (Throwable t) { if (!stopped) showBanner(\"Error: \" + rootMsg(t)); } } }); } @Override public void onStartTrackingTouch(SeekBar s0) {} @Override public void onStopTrackingTouch(SeekBar s0) {} });\n");
        s.append("        return p;\n    }\n");
        s.append("    public View wWeb(int h, String u) { WebView w = new WebView(activity); WebSettings ws = w.getSettings(); ws.setJavaScriptEnabled(true); ws.setDomStorageEnabled(true); w.setWebViewClient(new WebViewClient()); w.setWebChromeClient(new WebChromeClient()); w.addJavascriptInterface(new Object() { @JavascriptInterface public void call(String fn, String arg) { runAsync(fn, arg); } @JavascriptInterface public void toast(String msg) { showBanner(msg); } }, \"px\"); w.setTag(Integer.valueOf(dp(h))); if (u != null && !u.trim().isEmpty()) { if (u.trim().startsWith(\"<\")) w.loadDataWithBaseURL(\"https://primx.local/\", u, \"text/html\", \"UTF-8\", null); else w.loadUrl(u); } return w; }\n");
        s.append("    public View wXml(final ExprFn xf) { final FrameLayout fl = new FrameLayout(activity); if (xf != null) bindReactive(new Runnable() { @Override public void run() { fl.removeAllViews(); View v = inflateXmlStr(toStr(xf.eval())); if (v != null) fl.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); } }); return fl; }\n");
        s.append("    private View inflateXmlStr(String raw) { String x = raw == null ? \"\" : raw.trim(); try { if (!x.startsWith(\"<\") && !x.isEmpty() && new File(x).isFile()) x = fsRead(new File(x)).trim(); if (!x.startsWith(\"<\")) return null; org.w3c.dom.Document dc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(x.getBytes(\"UTF-8\"))); return xmlView(dc.getDocumentElement()); } catch (Throwable t) { return null; } }\n");
        s.append("    private View xmlView(org.w3c.dom.Element el) { String tg = el.getTagName(), tx = el.getAttribute(\"android:text\"); if (tx.isEmpty()) tx = el.getAttribute(\"text\"); if (\"LinearLayout\".equals(tg) || \"col\".equals(tg) || \"row\".equals(tg)) { LinearLayout ll = new LinearLayout(activity); ll.setOrientation((\"horizontal\".equalsIgnoreCase(el.getAttribute(\"android:orientation\")) || \"row\".equals(tg)) ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL); org.w3c.dom.NodeList nl = el.getChildNodes(); for (int i = 0; i < nl.getLength(); i++) if (nl.item(i) instanceof org.w3c.dom.Element) ll.addView(xmlView((org.w3c.dom.Element) nl.item(i))); return ll; } if (\"Button\".equals(tg)) { TextView b = new TextView(activity); b.setText(tx.isEmpty() ? \"Button\" : tx); b.setTextColor(Color.WHITE); b.setPadding(dp(14), dp(10), dp(14), dp(10)); b.setBackground(roundBg(0xFF238636, dp(12))); return b; } TextView tv = new TextView(activity); tv.setText(tx); tv.setTextColor(0xFFF0F6FC); return tv; }\n");
        s.append("    public void styleView(final View v, int pad, int mgn, String align, String border, String bg, int rad, String font, final ExprFn opFn, final ExprFn visFn) {\n");
        s.append("        if (pad >= 0) { int p = dp(pad); v.setPadding(p, p, p, p); }\n");
        s.append("        if (mgn >= 0 && v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) { int mg = dp(mgn); ((ViewGroup.MarginLayoutParams) v.getLayoutParams()).setMargins(mg, mg, mg, mg); }\n");
        s.append("        if (align != null && !align.isEmpty()) { String al = align.toLowerCase(Locale.US); int gr = \"center\".equals(al) ? Gravity.CENTER : (\"right\".equals(al) || \"end\".equals(al)) ? (Gravity.END | Gravity.CENTER_VERTICAL) : (Gravity.START | Gravity.CENTER_VERTICAL); if (v instanceof TextView) ((TextView) v).setGravity(gr); else if (v instanceof LinearLayout) ((LinearLayout) v).setGravity(gr); }\n");
        s.append("        if (border != null && !border.isEmpty()) v.setBackground(roundBorderBg((bg != null && !bg.isEmpty()) ? parseColor(bg, Color.TRANSPARENT) : Color.TRANSPARENT, dp(rad), dp(1), parseColor(border, 0xFF30363D)));\n");
        s.append("        if (font != null && !font.isEmpty() && v instanceof TextView) { if (\"mono\".equalsIgnoreCase(font) || \"code\".equalsIgnoreCase(font)) ((TextView) v).setTypeface(Typeface.MONOSPACE); else if (\"serif\".equalsIgnoreCase(font)) ((TextView) v).setTypeface(Typeface.SERIF); }\n");
        s.append("        if (opFn != null) bindReactive(new Runnable() { @Override public void run() { v.setAlpha((float) Math.max(0.0, Math.min(1.0, toDouble(opFn.eval())))); } });\n");
        s.append("        if (visFn != null) bindReactive(new Runnable() { @Override public void run() { v.setVisibility(toBool(visFn.eval()) ? View.VISIBLE : View.GONE); } });\n    }\n");
        s.append("    public View wSpacer(boolean row, int sz) { View v = new View(activity); v.setTag(Integer.valueOf(row ? -1 : dp(sz))); return v; }\n");
        s.append("    public View wDivider(String col) { View v = new View(activity); v.setBackgroundColor(parseColor(col, 0xFF30363D)); return v; }\n");
        s.append("    public LinearLayout wHero(String grad, String bg, int rad, int shd, int pad, final ExprFn tf, final ExprFn sf) {\n");
        s.append("        LinearLayout h = new LinearLayout(activity); h.setOrientation(LinearLayout.VERTICAL); int p = dp(pad); h.setPadding(p, p, p, p);\n");
        s.append("        h.setBackground((grad != null && !grad.isEmpty()) ? gradBg(grad, dp(rad), 0, 0) : roundBg(parseColor(bg, 0xFF2563EB), dp(rad)));\n");
        s.append("        if (Build.VERSION.SDK_INT >= 21 && shd > 0) h.setElevation(dp(shd));\n");
        s.append("        if (tf != null) h.addView(wText(\"#FFFFFF\", 22, true, tf));\n");
        s.append("        if (sf != null) { View sv = wText(\"#E2E8F0\", 13, false, sf); sv.setPadding(0, dp(6), 0, dp(8)); h.addView(sv); }\n");
        s.append("        return h;\n    }\n");
        s.append("    public View wAvatar(final ExprFn sf, String bg, String col, int sz) {\n");
        s.append("        String raw = sf != null ? toStr(sf.eval()).trim() : \"P\";\n");
        s.append("        boolean isImg = raw.startsWith(\"http\") || raw.startsWith(\"content://\") || raw.contains(\"/\") || raw.endsWith(\".png\") || raw.endsWith(\".jpg\");\n");
        s.append("        GradientDrawable gd = new GradientDrawable(); gd.setShape(GradientDrawable.OVAL); gd.setColor(parseColor(bg, 0xFF2563EB));\n");
        s.append("        if (isImg) { final ImageView iv = new ImageView(activity); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); iv.setBackground(gd); if (Build.VERSION.SDK_INT >= 21) iv.setClipToOutline(true); iv.setTag(Integer.valueOf(dp(sz))); bindReactive(new Runnable() { @Override public void run() { loadImg(iv, toStr(sf.eval())); } }); return iv; }\n");
        s.append("        TextView tv = new TextView(activity); tv.setGravity(Gravity.CENTER); tv.setTypeface(Typeface.DEFAULT_BOLD); tv.setTextColor(parseColor(col, Color.WHITE)); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(12f, sz * 0.38f)); tv.setBackground(gd); tv.setText(raw.isEmpty() ? \"P\" : raw.substring(0, Math.min(2, raw.length())).toUpperCase(Locale.US)); tv.setTag(Integer.valueOf(dp(sz))); return tv;\n    }\n");
        s.append("    public View wTabs(final ExprFn itemsFn, final ExprFn activeFn, final String bg, final TabAction onChg) {\n");
        s.append("        HorizontalScrollView hsv = new HorizontalScrollView(activity); hsv.setHorizontalScrollBarEnabled(false);\n");
        s.append("        final LinearLayout row = new LinearLayout(activity); row.setOrientation(LinearLayout.HORIZONTAL); row.setPadding(dp(4), dp(4), dp(4), dp(4)); row.setBackground(roundBorderBg(0xFF161B22, dp(14), dp(1), 0xFF30363D));\n");
        s.append("        hsv.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));\n");
        s.append("        final int actCol = parseColor(bg, 0xFF2563EB);\n");
        s.append("        bindReactive(new Runnable() { @Override public void run() {\n");
        s.append("            row.removeAllViews(); List<Object> ls = itemsFn != null ? toIter(itemsFn.eval()) : Collections.<Object>emptyList();\n");
        s.append("            Object cur = activeFn != null ? activeFn.eval() : Long.valueOf(0L); final boolean numM = cur instanceof Number; long ci = numM ? toLong(cur) : -1L; String cs = numM ? \"\" : toStr(cur);\n");
        s.append("            for (int i = 0; i < ls.size(); i++) { final int idx = i; final String lbl = toStr(ls.get(i)); boolean sel = numM ? (ci == i) : cs.equals(lbl);\n");
        s.append("                TextView tv = new TextView(activity); tv.setText(lbl); tv.setSingleLine(true); tv.setTypeface(Typeface.DEFAULT_BOLD); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f); tv.setPadding(dp(16), dp(9), dp(16), dp(9)); tv.setTextColor(sel ? Color.WHITE : 0xFF94A3B8); if (sel) tv.setBackground(roundBg(actCol, dp(11)));\n");
        s.append("                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); if (i < ls.size() - 1) tlp.rightMargin = dp(4);\n");
        s.append("                if (onChg != null) tv.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { if (!stopped && !worker.isShutdown()) worker.execute(new Runnable() { @Override public void run() { try { if (!stopped) onChg.run(numM ? (Object) Long.valueOf(idx) : lbl, idx, lbl); } catch (Throwable t) { if (!stopped) showBanner(\"Error: \" + rootMsg(t)); } } }); } });\n");
        s.append("                row.addView(tv, tlp);\n            }\n        } }); return hsv;\n    }\n");
        s.append("    public void styleFx(View v, String grad, int rad, String brd, int shd) {\n");
        s.append("        if (grad != null && !grad.isEmpty()) v.setBackground(gradBg(grad, dp(rad), (brd != null && !brd.isEmpty()) ? dp(1) : 0, (brd != null && !brd.isEmpty()) ? parseColor(brd, 0xFF30363D) : 0));\n");
        s.append("        if (shd >= 0 && Build.VERSION.SDK_INT >= 21) v.setElevation(dp(shd));\n    }\n");
        s.append("    private GradientDrawable gradBg(String spec, int rad, int sw, int sc) {\n");
        s.append("        GradientDrawable.Orientation o = GradientDrawable.Orientation.TL_BR; String r = spec == null ? \"\" : spec.trim();\n");
        s.append("        if (r.startsWith(\"h:\") || r.startsWith(\"H:\")) { o = GradientDrawable.Orientation.LEFT_RIGHT; r = r.substring(2).trim(); }\n");
        s.append("        else if (r.startsWith(\"v:\") || r.startsWith(\"V:\")) { o = GradientDrawable.Orientation.TOP_BOTTOM; r = r.substring(2).trim(); }\n");
        s.append("        String[] ps = r.split(\",\"); int[] cs = new int[Math.max(2, ps.length)];\n");
        s.append("        for (int i = 0; i < ps.length; i++) cs[i] = parseColor(ps[i], 0xFF2563EB);\n");
        s.append("        if (ps.length < 2) cs[1] = cs[0];\n");
        s.append("        GradientDrawable g = new GradientDrawable(o, cs); g.setCornerRadius(rad); if (sw > 0) g.setStroke(sw, sc); return g;\n    }\n");
        s.append("    public View wChip(boolean bdg, String bg, String col, String brd, int sp, int rad, final ExprFn tf) {\n");
        s.append("        final TextView tv = new TextView(activity); tv.setTextColor(parseColor(col, bdg ? Color.WHITE : 0xFFC9D1D9)); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, (float) sp); tv.setTypeface(Typeface.DEFAULT_BOLD); tv.setGravity(Gravity.CENTER); tv.setSingleLine(true);\n");
        s.append("        int ph = dp(bdg ? 2 : 6), pv = dp(bdg ? 4 : 12); tv.setPadding(pv, ph, pv, ph);\n");
        s.append("        tv.setBackground(roundBorderBg(parseColor(bg, bdg ? 0xFFE74C3C : 0xFF21262D), dp(rad), bdg ? 0 : dp(1), parseColor(brd, 0xFF30363D)));\n");
        s.append("        if (tf != null) bindReactive(new Runnable() { @Override public void run() { tv.setText(toStr(tf.eval())); } }); else tv.setText(bdg ? \"1\" : \"Chip\");\n");
        s.append("        return tv;\n    }\n");
        s.append("    public View wText(String col, int sp, boolean bld, final ExprFn tf) {\n");
        s.append("        final TextView tv = new TextView(activity); tv.setTextColor(parseColor(col, 0xFFF0F6FC)); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, (float) sp); tv.setLineSpacing(dp(2), 1.05f);\n");
        s.append("        if (bld) tv.setTypeface(Typeface.DEFAULT_BOLD); if (tf != null) bindReactive(new Runnable() { @Override public void run() { tv.setText(toStr(tf.eval())); } }); return tv;\n    }\n");
        s.append("    public void attachWidget(ViewGroup p, View v, String wt, boolean row, boolean stk, String id, String wS, int hDp, final Action tap) {\n");
        s.append("        ViewGroup.MarginLayoutParams lp = (\"scroll\".equals(wt) || \"list\".equals(wt)) ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)\n");
        s.append("            : stk ? new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)\n");
        s.append("            : row ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);\n");
        s.append("        if (\"icon\".equals(wt) || \"fab\".equals(wt) || \"avatar\".equals(wt)) { int sz = (v.getTag() instanceof Integer) ? ((Integer) v.getTag()).intValue() : dp(36); lp.width = sz; lp.height = sz; if (lp instanceof LinearLayout.LayoutParams) ((LinearLayout.LayoutParams) lp).weight = 0f; }\n");
        s.append("        else if (\"image\".equals(wt) || \"img\".equals(wt) || \"video\".equals(wt) || \"canvas\".equals(wt) || \"web\".equals(wt) || \"webview\".equals(wt)) { if (v.getTag() instanceof Integer) lp.height = ((Integer) v.getTag()).intValue(); lp.bottomMargin = stk ? 0 : dp(10); }\n");
        s.append("        else if (\"divider\".equals(wt)) { lp.height = dp(1); lp.bottomMargin = dp(8); }\n");
        s.append("        else if (\"spacer\".equals(wt)) { if (row) lp.height = dp(1); else if (v.getTag() instanceof Integer) lp.height = ((Integer) v.getTag()).intValue(); }\n");
        s.append("        else if (\"text\".equals(wt)) lp.bottomMargin = (row || stk) ? 0 : dp(4);\n");
        s.append("        else if (!\"topbar\".equals(wt) && !\"appbar\".equals(wt) && !\"bottombar\".equals(wt) && !\"navbar\".equals(wt)) lp.bottomMargin = (row || stk) ? 0 : dp(10);\n");
        s.append("        if (wS != null && !wS.isEmpty()) { lp.width = \"wrap\".equals(wS) ? ViewGroup.LayoutParams.WRAP_CONTENT : (\"full\".equals(wS) ? ViewGroup.LayoutParams.MATCH_PARENT : dp(toInt(wS))); if (lp instanceof LinearLayout.LayoutParams) ((LinearLayout.LayoutParams) lp).weight = 0f; }\n");
        s.append("        if (hDp > 0) { lp.height = dp(hDp); if (lp instanceof LinearLayout.LayoutParams) ((LinearLayout.LayoutParams) lp).weight = 0f; }\n");
        s.append("        v.setLayoutParams(lp); if (id != null && !id.isEmpty()) widgetsById.put(id, v);\n");
        s.append("        if (tap != null) v.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { runAction(tap); } });\n");
        s.append("        if (p != null) p.addView(v);\n    }\n");
        s.append("    private void runAction(final Action a) { if (!stopped && !worker.isShutdown()) worker.execute(new Runnable() { @Override public void run() { try { if (!stopped) a.run(); } catch (Throwable t) { if (!stopped) showBanner(\"Error: \" + rootMsg(t)); } } }); }\n");
    }
    private static void appendRtModules(StringBuilder s) {
        s.append("    public Object mod(String mod, String m, Object... a) {\n");
        s.append("        if (\"net\".equals(mod) || \"http\".equals(mod) || \"jaal\".equals(mod)) return modNet(m, a);\n");
        s.append("        if (\"json\".equals(mod)) return modJson(m, a);\n");
        s.append("        if (\"db\".equals(mod) || \"khata\".equals(mod)) return modDb(m, a);\n");
        s.append("        if (\"file\".equals(mod) || \"fs\".equals(mod) || \"faile\".equals(mod)) return modFile(m, a);\n");
        s.append("        if (\"hw\".equals(mod) || \"yantra\".equals(mod)) return modHw(m, a);\n");
        s.append("        if (\"sys\".equals(mod) || \"sh\".equals(mod) || \"crypto\".equals(mod) || \"tantra\".equals(mod) || \"gupt\".equals(mod)) return modSys(m, a);\n");
        s.append("        if (\"media\".equals(mod) || \"awaz\".equals(mod)) return modMedia(m, a);\n");
        s.append("        if (\"dialog\".equals(mod) || \"sandesh\".equals(mod)) return modDialog(m, a);\n");
        s.append("        if (\"timer\".equals(mod) || \"samay\".equals(mod)) return modTimer(m, a);\n");
        s.append("        if (\"canvas\".equals(mod) || \"chitra\".equals(mod)) return modCanvas(m, a);\n");
        s.append("        if (\"server\".equals(mod) || \"seva\".equals(mod)) return modServer(m, a);\n");
        s.append("        if (\"regex\".equals(mod)) return modRegex(m, a);\n");
        s.append("        if (\"dt\".equals(mod)) return modDt(m, a);\n");
        s.append("        if (\"nav\".equals(mod) || \"disha\".equals(mod)) return modNav(m, a);\n");
        s.append("        if (\"sock\".equals(mod) || \"socket\".equals(mod) || \"taar\".equals(mod)) return modSock(m, a);\n");
        s.append("        if (\"data\".equals(mod) || \"stats\".equals(mod) || \"aankda\".equals(mod)) return modData(m, a);\n");
        s.append("        if (\"xml\".equals(mod)) return modXml(m, a);\n");
        s.append("        if (\"ml\".equals(mod) || \"vec\".equals(mod)) return modMl(m, a);\n");
        s.append("        if (\"game\".equals(mod) || \"khel\".equals(mod)) return modGame(m, a);\n");
        s.append("        if (\"ws\".equals(mod) || \"websocket\".equals(mod)) return modWs(m, a);\n");
        s.append("        if (\"android\".equals(mod) || \"java\".equals(mod)) return modAndroid(m, a);\n");
        s.append("        return null;\n    }\n");
        s.append("    private Object modNet(String m, Object[] a) {\n");
        s.append("        if ((\"get\".equals(m) || \"lao\".equals(m)) && a.length >= 1) return toStr(httpExec(\"GET\", toStr(a[0]), null, a.length >= 2 ? a[1] : null, 20000).get(\"body\"));\n");
        s.append("        if ((\"post\".equals(m) || \"bhejo\".equals(m)) && a.length >= 2) return toStr(httpExec(\"POST\", toStr(a[0]), a[1], a.length >= 3 ? a[2] : null, 30000).get(\"body\"));\n");
        s.append("        if ((\"fetch\".equals(m) || \"req\".equals(m)) && a.length >= 2) return httpExec(toStr(a[0]).toUpperCase(Locale.US), toStr(a[1]), a.length >= 3 ? a[2] : null, a.length >= 4 ? a[3] : null, a.length >= 5 ? (int) Math.max(2000L, toLong(a[4])) : 30000);\n");
        s.append("        if (\"cancel\".equals(m)) { cancelNet(); return Boolean.TRUE; }\n");
        s.append("        if (\"download\".equals(m) && a.length >= 2) return Boolean.valueOf(httpDownload(toStr(a[0]), toStr(a[1]), a.length >= 3 ? a[2] : null));\n");
        s.append("        if (\"status\".equals(m)) return Long.valueOf(lastStatus);\n");
        s.append("        if (\"error\".equals(m)) return lastError;\n");
        s.append("        if (\"online\".equals(m)) return Boolean.valueOf(isOnline());\n");
        s.append("        if (\"encode\".equals(m) && a.length >= 1) { try { return URLEncoder.encode(toStr(a[0]), \"UTF-8\"); } catch (Throwable t) { return \"\"; } }\n");
        s.append("        if (\"dns\".equals(m) && a.length >= 1) { try { return InetAddress.getByName(toStr(a[0]).trim()).getHostAddress(); } catch (Throwable t) { return \"\"; } }\n");
        s.append("        return null;\n    }\n");
        s.append("    private void cancelNet() { netCancelled = true; final HttpURLConnection c = activeConn; activeConn = null; if (c != null) new Thread(new Runnable() { @Override public void run() { try { c.disconnect(); } catch (Throwable ignored) {} } }).start(); }\n");
        s.append("    private PxMap httpExec(String meth, String urlStr, Object bodyObj, Object hdrObj, int readMs) {\n");
        s.append("        checkCap(\"net\");\n");
        s.append("        netCancelled = false; lastStatus = 0L; lastError = \"\";\n");
        s.append("        PxMap res = new PxMap(); res.put(\"ok\", Boolean.FALSE); res.put(\"status\", Long.valueOf(0L)); res.put(\"body\", \"\"); res.put(\"error\", \"\");\n");
        s.append("        HttpURLConnection conn = null; InputStream is = null;\n");
        s.append("        try {\n");
        s.append("            conn = (HttpURLConnection) new URL(urlStr.trim()).openConnection(); activeConn = conn;\n");
        s.append("            conn.setRequestMethod(meth); conn.setConnectTimeout(15000); conn.setReadTimeout(readMs); conn.setInstanceFollowRedirects(true);\n");
        s.append("            conn.setRequestProperty(\"User-Agent\", \"PrimX-App/2.0\"); conn.setRequestProperty(\"Accept\", \"*/*\");\n");
        s.append("            if (hdrObj instanceof Map) for (Map.Entry<?, ?> e : ((Map<?, ?>) hdrObj).entrySet()) if (e.getKey() != null && e.getValue() != null) conn.setRequestProperty(toStr(e.getKey()), toStr(e.getValue()));\n");
        s.append("            if (bodyObj != null && !\"GET\".equals(meth) && !\"HEAD\".equals(meth)) {\n");
        s.append("                String pay = (bodyObj instanceof String) ? (String) bodyObj : jsonStringify(bodyObj); byte[] bs = pay.getBytes(\"UTF-8\");\n");
        s.append("                if (conn.getRequestProperty(\"Content-Type\") == null) conn.setRequestProperty(\"Content-Type\", \"application/json; charset=UTF-8\");\n");
        s.append("                conn.setDoOutput(true); conn.setFixedLengthStreamingMode(bs.length);\n");
        s.append("                OutputStream os = conn.getOutputStream(); try { os.write(bs); os.flush(); } finally { os.close(); }\n");
        s.append("            }\n");
        s.append("            int code = conn.getResponseCode(); lastStatus = code; res.put(\"status\", Long.valueOf(code));\n");
        s.append("            is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();\n");
        s.append("            ByteArrayOutputStream bos = new ByteArrayOutputStream();\n");
        s.append("            if (is != null) { byte[] buf = new byte[8192]; int n, tot = 0; while (!netCancelled && (n = is.read(buf)) != -1) { if (tot + n > 1048576) { bos.write(buf, 0, 1048576 - tot); break; } bos.write(buf, 0, n); tot += n; } }\n");
        s.append("            String txt = new String(bos.toByteArray(), \"UTF-8\"); res.put(\"body\", txt); res.put(\"ok\", Boolean.valueOf(!netCancelled && code >= 200 && code < 300));\n");
        s.append("            if (netCancelled) { lastError = \"CANCELLED\"; res.put(\"error\", \"CANCELLED\"); }\n");
        s.append("            else if (code >= 400) { String sn = txt.length() > 220 ? txt.substring(0, 220) : txt; lastError = \"HTTP \" + code + (sn.isEmpty() ? \"\" : (\": \" + sn)); res.put(\"error\", lastError); }\n");
        s.append("        } catch (Throwable t) { lastStatus = -1L; lastError = netCancelled ? \"CANCELLED\" : rootMsg(t); res.put(\"error\", lastError); }\n");
        s.append("        finally { activeConn = null; if (is != null) try { is.close(); } catch (Throwable ignored) {} if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {} }\n");
        s.append("        return res;\n    }\n");
        s.append("    private boolean httpDownload(String urlStr, String destPath, Object hdrObj) {\n");
        s.append("        checkCap(\"net\"); checkCap(\"files\");\n");
        s.append("        netCancelled = false; HttpURLConnection conn = null; InputStream is = null; FileOutputStream fos = null;\n");
        s.append("        try { File out = resFile(destPath); if (out.getParentFile() != null) out.getParentFile().mkdirs();\n");
        s.append("            conn = (HttpURLConnection) new URL(urlStr.trim()).openConnection(); activeConn = conn; conn.setConnectTimeout(15000); conn.setReadTimeout(30000); conn.setInstanceFollowRedirects(true);\n");
        s.append("            if (hdrObj instanceof Map) for (Map.Entry<?, ?> e : ((Map<?, ?>) hdrObj).entrySet()) if (e.getKey() != null && e.getValue() != null) conn.setRequestProperty(toStr(e.getKey()), toStr(e.getValue()));\n");
        s.append("            int code = conn.getResponseCode(); lastStatus = code; if (code < 200 || code >= 300) return false;\n");
        s.append("            is = conn.getInputStream(); fos = new FileOutputStream(out); byte[] buf = new byte[8192]; int n;\n");
        s.append("            while (!netCancelled && (n = is.read(buf)) != -1) fos.write(buf, 0, n); fos.flush(); return !netCancelled;\n");
        s.append("        } catch (Throwable t) { lastError = rootMsg(t); return false; } finally { activeConn = null; if (fos != null) try { fos.close(); } catch (Throwable ignored) {} if (is != null) try { is.close(); } catch (Throwable ignored) {} if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {} }\n    }\n");
        s.append("    @SuppressWarnings(\"deprecation\") private boolean isOnline() {\n");
        s.append("        try { ConnectivityManager cm = (ConnectivityManager) activity.getSystemService(Context.CONNECTIVITY_SERVICE); if (cm == null) return false;\n");
        s.append("            if (Build.VERSION.SDK_INT >= 23) { Network n = cm.getActiveNetwork(); NetworkCapabilities c = n != null ? cm.getNetworkCapabilities(n) : null; return c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET); }\n");
        s.append("            NetworkInfo ni = cm.getActiveNetworkInfo(); return ni != null && ni.isConnected(); } catch (Throwable t) { return false; }\n    }\n");
        s.append("    private Object modJson(String m, Object[] a) { if ((\"parse\".equals(m) || \"padho\".equals(m)) && a.length >= 1) return jsonParse(toStr(a[0])); if ((\"stringify\".equals(m) || \"encode\".equals(m) || \"likho\".equals(m)) && a.length >= 1) return jsonStringify(a[0]); return null; }\n");
        s.append("    public static Object jsonParse(String raw) {\n");
        s.append("        if (raw == null || raw.trim().isEmpty()) return null; String t = raw.trim();\n");
        s.append("        try { if (t.startsWith(\"{\")) return fromJsonObj(new JSONObject(t)); if (t.startsWith(\"[\")) return fromJsonArr(new JSONArray(t));\n");
        s.append("            if (\"true\".equals(t)) return Boolean.TRUE; if (\"false\".equals(t)) return Boolean.FALSE; if (\"null\".equals(t)) return null;\n");
        s.append("            if (t.startsWith(\"\\\"\") && t.endsWith(\"\\\"\") && t.length() >= 2) return t.substring(1, t.length() - 1);\n");
        s.append("            return t.contains(\".\") ? (Object) Double.valueOf(Double.parseDouble(t)) : Long.valueOf(Long.parseLong(t)); } catch (Throwable e) { return null; }\n    }\n");
        s.append("    private static PxMap fromJsonObj(JSONObject o) throws Exception { PxMap m = new PxMap(); Iterator<String> it = o.keys(); while (it.hasNext()) { String k = it.next(); m.put(k, unwrapJson(o.get(k))); } return m; }\n");
        s.append("    private static PxList fromJsonArr(JSONArray a) throws Exception { PxList l = new PxList(a.length()); for (int i = 0; i < a.length(); i++) l.add(unwrapJson(a.get(i))); return l; }\n");
        s.append("    private static Object unwrapJson(Object v) throws Exception { if (v == null || v == JSONObject.NULL) return null; if (v instanceof JSONObject) return fromJsonObj((JSONObject) v); if (v instanceof JSONArray) return fromJsonArr((JSONArray) v); if (v instanceof Integer) return Long.valueOf(((Integer) v).longValue()); if (v instanceof Float) return Double.valueOf(((Float) v).doubleValue()); return v; }\n");
        s.append("    public static String jsonStringify(Object val) { try { Object w = toJsonVal(val); if (w instanceof JSONObject || w instanceof JSONArray) return w.toString(); if (w == null || w == JSONObject.NULL) return \"null\"; return (w instanceof String) ? JSONObject.quote((String) w) : String.valueOf(w); } catch (Throwable t) { return \"null\"; } }\n");
        s.append("    private static Object toJsonVal(Object v) throws Exception { if (v == null) return JSONObject.NULL; if (v instanceof PxObj) return toJsonVal(((PxObj) v).fields); if (v instanceof Map) { JSONObject o = new JSONObject(); for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) o.put(toStr(e.getKey()), toJsonVal(e.getValue())); return o; } if (v instanceof List) { JSONArray a = new JSONArray(); for (Object it : (List<?>) v) a.put(toJsonVal(it)); return a; } return (v instanceof Boolean || v instanceof Number || v instanceof String) ? v : toStr(v); }\n");
        s.append("    private Object modDb(String m, Object[] a) {\n");
        s.append("        if (\"set\".equals(m) && a.length >= 2) { try { dbHelper.getWritableDatabase().execSQL(\"INSERT OR REPLACE INTO px_kv(k, v) VALUES (?, ?)\", new Object[] { toStr(a[0]), toStr(a[1]) }); return Boolean.TRUE; } catch (Throwable t) { return Boolean.FALSE; } }\n");
        s.append("        if (\"get\".equals(m) && a.length >= 1) { String def = a.length >= 2 ? toStr(a[1]) : \"\"; Cursor c = null; try { c = dbHelper.getReadableDatabase().rawQuery(\"SELECT v FROM px_kv WHERE k = ?\", new String[] { toStr(a[0]) }); if (c != null && c.moveToFirst()) return c.getString(0); } catch (Throwable ignored) {} finally { if (c != null) c.close(); } return def; }\n");
        s.append("        if (\"has\".equals(m) && a.length >= 1) { Cursor c = null; try { c = dbHelper.getReadableDatabase().rawQuery(\"SELECT 1 FROM px_kv WHERE k = ? LIMIT 1\", new String[] { toStr(a[0]) }); return Boolean.valueOf(c != null && c.moveToFirst()); } catch (Throwable t) { return Boolean.FALSE; } finally { if (c != null) c.close(); } }\n");
        s.append("        if (\"del\".equals(m) && a.length >= 1) { try { dbHelper.getWritableDatabase().execSQL(\"DELETE FROM px_kv WHERE k = ?\", new Object[] { toStr(a[0]) }); return Boolean.TRUE; } catch (Throwable t) { return Boolean.FALSE; } }\n");
        s.append("        if (\"keys\".equals(m)) { PxList o = new PxList(); Cursor c = null; try { c = dbHelper.getReadableDatabase().rawQuery(\"SELECT k FROM px_kv ORDER BY k ASC\", null); while (c != null && c.moveToNext()) o.add(c.getString(0)); } catch (Throwable ignored) {} finally { if (c != null) c.close(); } return o; }\n");
        s.append("        if (\"sql\".equals(m) && a.length >= 1) { try { dbHelper.getWritableDatabase().execSQL(toStr(a[0])); return Boolean.TRUE; } catch (Throwable t) { return Boolean.FALSE; } }\n");
        s.append("        if (\"query\".equals(m) && a.length >= 1) { PxList rows = new PxList(); Cursor c = null; try { c = dbHelper.getReadableDatabase().rawQuery(toStr(a[0]), null); if (c != null) { String[] cols = c.getColumnNames(); while (c.moveToNext()) { PxMap r = new PxMap(); for (int i = 0; i < cols.length; i++) { int tp = c.getType(i); r.put(cols[i], tp == Cursor.FIELD_TYPE_INTEGER ? Long.valueOf(c.getLong(i)) : tp == Cursor.FIELD_TYPE_FLOAT ? Double.valueOf(c.getDouble(i)) : tp == Cursor.FIELD_TYPE_NULL ? null : c.getString(i)); } rows.add(r); } } } catch (Throwable ignored) {} finally { if (c != null) c.close(); } return rows; }\n");
        s.append("        return null;\n    }\n");
        s.append("    private File resFile(String p) { File f = new File(p == null ? \"\" : p.trim()); return f.isAbsolute() ? f : new File(activity.getFilesDir(), p == null ? \"\" : p.trim()); }\n");
        s.append("    private Object modFile(String m, Object[] a) {\n");
        s.append("        if (\"dir\".equals(m) || \"jagah\".equals(m)) return activity.getFilesDir().getAbsolutePath();\n");
        s.append("        if (\"asset\".equals(m) && a.length >= 1) { try { InputStream is = activity.getAssets().open(toStr(a[0]).trim().replaceAll(\"^/+\", \"\")); ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] bf = new byte[4096]; int n; while ((n = is.read(bf)) != -1) b.write(bf, 0, n); is.close(); return new String(b.toByteArray(), \"UTF-8\"); } catch (Throwable t) { return \"\"; } }\n");
        s.append("        if (a.length == 0) return null; File f = resFile(toStr(a[0]));\n");
        s.append("        checkCap(\"files\");\n");
        s.append("        if (\"exists\".equals(m) || \"hai\".equals(m)) return Boolean.valueOf(f.exists()); if (\"isDir\".equals(m) || \"folderHai\".equals(m)) return Boolean.valueOf(f.isDirectory()); if (\"size\".equals(m) || \"aakar\".equals(m)) return Long.valueOf(f.isFile() ? f.length() : 0L);\n");
        s.append("        if (\"mkdir\".equals(m) || \"folderBanao\".equals(m)) return Boolean.valueOf(f.exists() ? f.isDirectory() : f.mkdirs()); if (\"delete\".equals(m) || \"mitao\".equals(m)) return Boolean.valueOf(delRec(f)); if (\"read\".equals(m) || \"padho\".equals(m)) return fsRead(f);\n");
        s.append("        if ((\"write\".equals(m) || \"likho\".equals(m)) && a.length >= 2) return Boolean.valueOf(fsWrite(f, toStr(a[1]), false)); if ((\"append\".equals(m) || \"jodo\".equals(m)) && a.length >= 2) return Boolean.valueOf(fsWrite(f, toStr(a[1]), true));\n");
        s.append("        if (\"list\".equals(m) || \"soochi\".equals(m)) { PxList l = new PxList(); String[] ns = f.list(); if (ns != null) { Arrays.sort(ns); for (String n : ns) l.add(n); } return l; }\n");
        s.append("        if (\"readBytes\".equals(m) || \"bytesPadho\".equals(m)) return fsReadBytes(f);\n");
        s.append("        if ((\"writeBytes\".equals(m) || \"bytesLikho\".equals(m)) && a.length >= 2) return Boolean.valueOf(fsWriteBytes(f, a[1]));\n");
        s.append("        if ((\"copy\".equals(m) || \"nakal\".equals(m)) && a.length >= 2) return Boolean.valueOf(fsCopy(f, resFile(toStr(a[1]))));\n");
        s.append("        if ((\"move\".equals(m) || \"rename\".equals(m) || \"bhejo\".equals(m)) && a.length >= 2) { File dst = resFile(toStr(a[1])); if (dst.getParentFile() != null) dst.getParentFile().mkdirs(); return Boolean.valueOf(f.renameTo(dst)); }\n");
        s.append("        if (\"zip\".equals(m) && a.length >= 2) return Boolean.valueOf(zipPath(f, resFile(toStr(a[1]))));\n");
        s.append("        if (\"unzip\".equals(m) && a.length >= 2) return Boolean.valueOf(unzipPath(f, resFile(toStr(a[1]))));\n");
        s.append("        return null;\n    }\n");
        s.append("    private String fsRead(File f) { if (!f.isFile()) return \"\"; FileInputStream fis = null; try { fis = new FileInputStream(f); ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n; while ((n = fis.read(buf)) != -1) b.write(buf, 0, n); return new String(b.toByteArray(), \"UTF-8\"); } catch (Throwable t) { return \"\"; } finally { if (fis != null) try { fis.close(); } catch (Throwable ignored) {} } }\n");
        s.append("    private boolean fsWrite(File f, String c, boolean app) { FileOutputStream fos = null; try { if (f.getParentFile() != null) f.getParentFile().mkdirs(); fos = new FileOutputStream(f, app); fos.write((c == null ? \"\" : c).getBytes(\"UTF-8\")); fos.flush(); return true; } catch (Throwable t) { return false; } finally { if (fos != null) try { fos.close(); } catch (Throwable ignored) {} } }\n");
        s.append("    private boolean delRec(File f) { if (f == null || !f.exists()) return false; if (f.isDirectory()) { File[] ks = f.listFiles(); if (ks != null) for (File k : ks) delRec(k); } return f.delete(); }\n");
        s.append("    private PxBytes fsReadBytes(File f) { if (!f.isFile()) return new PxBytes(0); FileInputStream fi = null; try { fi = new FileInputStream(f); ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n, t = 0; while ((n = fi.read(buf)) != -1) { if (t + n > 16777216) { b.write(buf, 0, 16777216 - t); break; } b.write(buf, 0, n); t += n; } return new PxBytes(b.toByteArray()); } catch (Throwable e) { return new PxBytes(0); } finally { if (fi != null) try { fi.close(); } catch (Throwable ignored) {} } }\n");
        s.append("    private boolean fsWriteBytes(File f, Object d) { FileOutputStream fo = null; try { if (f.getParentFile() != null) f.getParentFile().mkdirs(); byte[] raw; if (d instanceof PxBytes) raw = ((PxBytes) d).data; else if (d instanceof List) { List<?> ls = (List<?>) d; raw = new byte[ls.size()]; for (int i = 0; i < ls.size(); i++) raw[i] = (byte) (toLong(ls.get(i)) & 0xFFL); } else raw = toStr(d).getBytes(\"UTF-8\"); fo = new FileOutputStream(f); fo.write(raw); fo.flush(); return true; } catch (Throwable e) { return false; } finally { if (fo != null) try { fo.close(); } catch (Throwable ignored) {} } }\n");
        s.append("    private boolean fsCopy(File src, File dst) { if (!src.exists()) return false; if (src.isDirectory()) { dst.mkdirs(); File[] ks = src.listFiles(); if (ks != null) for (File k : ks) if (!fsCopy(k, new File(dst, k.getName()))) return false; return true; } return fsWriteBytes(dst, fsReadBytes(src)); }\n");
        s.append("    private boolean zipPath(File src, File dz) { if (!src.exists()) return false; ZipOutputStream z = null; try { if (dz.getParentFile() != null) dz.getParentFile().mkdirs(); z = new ZipOutputStream(new FileOutputStream(dz)); zipRec(src.isDirectory() ? src : src.getParentFile(), src, z); return true; } catch (Throwable t) { return false; } finally { if (z != null) try { z.close(); } catch (Throwable ignored) {} } }\n");
        s.append("    private void zipRec(File r, File c, ZipOutputStream z) throws Exception { if (c.isDirectory()) { File[] ks = c.listFiles(); if (ks != null) for (File k : ks) zipRec(r, k, z); return; } String rc = r.getCanonicalPath(), cc = c.getCanonicalPath(); z.putNextEntry(new ZipEntry(cc.startsWith(rc) ? cc.substring(rc.length()).replaceAll(\"^/+\", \"\") : c.getName())); FileInputStream fi = new FileInputStream(c); try { byte[] b = new byte[8192]; int n; while ((n = fi.read(b)) > 0) z.write(b, 0, n); } finally { fi.close(); } z.closeEntry(); }\n");
        s.append("    private boolean unzipPath(File zf, File dd) { if (!zf.isFile()) return false; ZipInputStream zi = null; try { dd.mkdirs(); String dc = dd.getCanonicalPath() + File.separator; zi = new ZipInputStream(new FileInputStream(zf)); ZipEntry e; byte[] b = new byte[8192]; while ((e = zi.getNextEntry()) != null) { File o = new File(dd, e.getName()); if (!o.getCanonicalPath().startsWith(dc)) continue; if (e.isDirectory()) { o.mkdirs(); continue; } if (o.getParentFile() != null) o.getParentFile().mkdirs(); FileOutputStream fo = new FileOutputStream(o); try { int n; while ((n = zi.read(b)) > 0) fo.write(b, 0, n); } finally { fo.close(); } } return true; } catch (Throwable t) { return false; } finally { if (zi != null) try { zi.close(); } catch (Throwable ignored) {} } }\n");
        s.append("    @SuppressWarnings(\"deprecation\") private Object modHw(String m, Object[] a) {\n");
        s.append("        if (\"vibrate\".equals(m) || \"kampan\".equals(m)) { long d = Math.max(10L, Math.min(a.length > 0 ? toLong(a[0]) : 50L, 5000L)); try { Vibrator v = Build.VERSION.SDK_INT >= 31 ? ((VibratorManager) activity.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)).getDefaultVibrator() : (Vibrator) activity.getSystemService(Context.VIBRATOR_SERVICE); if (v != null && v.hasVibrator()) { if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(d, VibrationEffect.DEFAULT_AMPLITUDE)); else v.vibrate(d); } } catch (Throwable ignored) {} return null; }\n");
        s.append("        if ((\"copy\".equals(m) || \"nakal\".equals(m)) && a.length >= 1) { try { android.content.ClipboardManager cm = (android.content.ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE); if (cm != null) { cm.setPrimaryClip(ClipData.newPlainText(\"px\", toStr(a[0]))); return Boolean.TRUE; } } catch (Throwable ignored) {} return Boolean.FALSE; }\n");
        s.append("        if (\"paste\".equals(m) || \"chipkao\".equals(m)) { try { android.content.ClipboardManager cm = (android.content.ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE); if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) return String.valueOf(cm.getPrimaryClip().getItemAt(0).coerceToText(activity)); } catch (Throwable ignored) {} return \"\"; }\n");
        s.append("        if (\"battery\".equals(m)) { try { Intent st = activity.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); int l = st.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), sc = st.getIntExtra(BatteryManager.EXTRA_SCALE, 100); return Long.valueOf((l * 100L) / (sc <= 0 ? 100 : sc)); } catch (Throwable t) { return Long.valueOf(-1L); } }\n");
        s.append("        if (\"cpuCores\".equals(m)) return Long.valueOf(Runtime.getRuntime().availableProcessors());\n");
        s.append("        if (\"deviceName\".equals(m)) return Build.MANUFACTURER + \" \" + Build.MODEL;\n");
        s.append("        if ((\"share\".equals(m) || \"baanto\".equals(m)) && a.length >= 1) { try { activity.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType(\"text/plain\").putExtra(Intent.EXTRA_TEXT, toStr(a[0])), \"Share\")); return Boolean.TRUE; } catch (Throwable t) { return Boolean.FALSE; } }\n");
        s.append("        if ((\"openUrl\".equals(m) || \"kholo\".equals(m)) && a.length >= 1) { try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(toStr(a[0]).trim()))); return Boolean.TRUE; } catch (Throwable t) { return Boolean.FALSE; } }\n");
        s.append("        if (\"torch\".equals(m) && Build.VERSION.SDK_INT >= 23) { boolean on = a.length == 0 ? !torchOn : toBool(a[0]); try { CameraManager cm = (CameraManager) activity.getSystemService(Context.CAMERA_SERVICE); for (String id : cm.getCameraIdList()) if (Boolean.TRUE.equals(cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) { cm.setTorchMode(id, on); torchOn = on; return Boolean.TRUE; } } catch (Throwable ignored) {} return Boolean.FALSE; }\n");
        s.append("        if (\"notify\".equals(m) && a.length >= 1) { try { NotificationManager nm = (NotificationManager) activity.getSystemService(Context.NOTIFICATION_SERVICE); if (nm == null) return Boolean.FALSE; Notification.Builder b; if (Build.VERSION.SDK_INT >= 26) { nm.createNotificationChannel(new NotificationChannel(\"px\", \"App\", NotificationManager.IMPORTANCE_DEFAULT)); b = new Notification.Builder(activity, \"px\"); } else b = new Notification.Builder(activity); nm.notify(++notifyId, b.setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(a.length >= 2 ? toStr(a[0]) : \"Notice\").setContentText(a.length >= 2 ? toStr(a[1]) : toStr(a[0])).setAutoCancel(true).build()); return Boolean.TRUE; } catch (Throwable t) { return Boolean.FALSE; } }\n");
        s.append("        if (\"beep\".equals(m)) { hwBeep(a.length > 0 ? toLong(a[0]) : 880L, a.length >= 2 ? toLong(a[1]) : 150L); return null; }\n");
        s.append("        if (\"charging\".equals(m)) { try { Intent st = activity.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); return Boolean.valueOf(st != null && st.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0); } catch (Throwable t) { return Boolean.FALSE; } }\n");
        s.append("        if (\"ramFreeMb\".equals(m)) { try { ActivityManager am = (ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE); ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo(); if (am != null) { am.getMemoryInfo(mi); return Long.valueOf(mi.availMem / (1024L * 1024L)); } } catch (Throwable ignored) {} return Long.valueOf(0L); }\n");
        s.append("        if (\"cpuTempC\".equals(m)) { long v = toLong(fsRead(new File(\"/sys/class/thermal/thermal_zone0/temp\")).trim()); return Long.valueOf(v > 1000L ? v / 1000L : v); }\n");
        s.append("        if (\"hasPerm\".equals(m) && a.length >= 1) return Boolean.valueOf(hwHasPerm(toStr(a[0])));\n");
        s.append("        if (\"askPerm\".equals(m) && a.length >= 1) { String pm = toStr(a[0]); if (hwHasPerm(pm)) return Boolean.TRUE; if (!openSpecialPerm(pm)) reqMissingNow(Arrays.asList(pm)); return Boolean.valueOf(hwHasPerm(pm)); }\n");
        s.append("        if (\"openSettings\".equals(m)) return Boolean.valueOf(openAppSettings());\n");
        s.append("        if (\"pickFile\".equals(m)) return pickMedia(\"file\", a.length > 0 ? toStr(a[0]) : \"*/*\");\n");
        s.append("        if (\"pickImage\".equals(m)) return pickMedia(\"image\", \"image/*\");\n");
        s.append("        if (\"takePhoto\".equals(m)) return pickMedia(\"photo\", \"\");\n");
        s.append("        if (\"missingPerms\".equals(m)) { PxList o = new PxList(); o.addAll(missingPermsList()); return o; }\n");
        s.append("        if ((\"speak\".equals(m) || \"bolo\".equals(m)) && a.length >= 1) return Boolean.valueOf(hwSpeak(toStr(a[0])));\n");
        s.append("        if (\"keepAwake\".equals(m)) { final boolean on = a.length == 0 || toBool(a[0]); MAIN.post(new Runnable() { @Override public void run() { if (on) activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); } }); return Boolean.TRUE; }\n");
        s.append("        if (\"accelX\".equals(m) || \"accelY\".equals(m) || \"accelZ\".equals(m) || \"gyroX\".equals(m) || \"gyroY\".equals(m) || \"gyroZ\".equals(m) || \"light\".equals(m) || \"proximity\".equals(m)) { ensureSensors(); return Double.valueOf(\"accelX\".equals(m) ? ax : \"accelY\".equals(m) ? ay : \"accelZ\".equals(m) ? az : \"gyroX\".equals(m) ? gx : \"gyroY\".equals(m) ? gy : \"gyroZ\".equals(m) ? gz : \"light\".equals(m) ? lux : prox); }\n");
        s.append("        if (\"lat\".equals(m) || \"lon\".equals(m)) { Location l = lastLoc(); return Double.valueOf(l == null ? 0.0 : (\"lat\".equals(m) ? l.getLatitude() : l.getLongitude())); }\n");
        s.append("        if (\"videos\".equals(m)) return queryMedia(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true);\n");
        s.append("        if (\"audios\".equals(m) || \"music\".equals(m)) return queryMedia(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, false);\n");
        s.append("        if (\"images\".equals(m) || \"photos\".equals(m)) return queryMedia(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false);\n");
        s.append("        return null;\n    }\n");
        s.append("    @SuppressWarnings(\"deprecation\") private void hwBeep(long hz, long durMs) {\n");
        s.append("        final double f = Math.max(80.0, Math.min(hz <= 0L ? 880.0 : hz, 12000.0));\n");
        s.append("        final int n = Math.max(220, (int) ((22050L * Math.max(20L, Math.min(durMs <= 0L ? 150L : durMs, 3000L))) / 1000L));\n");
        s.append("        asyncPool.execute(new Runnable() { @Override public void run() { AudioTrack at = null; try { short[] pcm = new short[n]; double st = 2.0 * Math.PI * f / 22050.0; for (int i = 0; i < n; i++) pcm[i] = (short) (Math.sin(st * i) * 24000.0); at = new AudioTrack(AudioManager.STREAM_MUSIC, 22050, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, n * 2, AudioTrack.MODE_STATIC); at.write(pcm, 0, n); at.play(); Thread.sleep((n * 1000L) / 22050L + 30L); } catch (Throwable ignored) {} finally { if (at != null) try { at.stop(); at.release(); } catch (Throwable ignored) {} } } });\n    }\n");
        s.append("    private String[] resPerms(String raw) {\n");
        s.append("        String k = raw == null ? \"\" : raw.trim().toLowerCase(Locale.US); if (k.startsWith(\"android.permission.\")) return new String[] { raw.trim() };\n");
        s.append("        if (\"camera\".equals(k)) return new String[] { \"android.permission.CAMERA\" }; if (\"mic\".equals(k) || \"audio\".equals(k)) return new String[] { \"android.permission.RECORD_AUDIO\" };\n");
        s.append("        if (\"location\".equals(k) || \"gps\".equals(k)) return new String[] { \"android.permission.ACCESS_FINE_LOCATION\" };\n");
        s.append("        if (\"video\".equals(k) || \"videos\".equals(k)) return Build.VERSION.SDK_INT >= 33 ? new String[] { \"android.permission.READ_MEDIA_VIDEO\" } : new String[] { \"android.permission.READ_EXTERNAL_STORAGE\" };\n");
        s.append("        if (\"music\".equals(k) || \"songs\".equals(k)) return Build.VERSION.SDK_INT >= 33 ? new String[] { \"android.permission.READ_MEDIA_AUDIO\" } : new String[] { \"android.permission.READ_EXTERNAL_STORAGE\" };\n");
        s.append("        if (\"images\".equals(k) || \"photos\".equals(k) || \"gallery\".equals(k)) return Build.VERSION.SDK_INT >= 33 ? new String[] { \"android.permission.READ_MEDIA_IMAGES\" } : new String[] { \"android.permission.READ_EXTERNAL_STORAGE\" };\n");
        s.append("        if (\"media\".equals(k) || \"storage\".equals(k) || \"files\".equals(k)) return Build.VERSION.SDK_INT >= 33 ? new String[] { \"android.permission.READ_MEDIA_VIDEO\", \"android.permission.READ_MEDIA_AUDIO\", \"android.permission.READ_MEDIA_IMAGES\" } : new String[] { \"android.permission.READ_EXTERNAL_STORAGE\" };\n");
        s.append("        if (\"all_files\".equals(k)) return Build.VERSION.SDK_INT >= 30 ? new String[] { \"android.permission.MANAGE_EXTERNAL_STORAGE\" } : new String[] { \"android.permission.READ_EXTERNAL_STORAGE\", \"android.permission.WRITE_EXTERNAL_STORAGE\" };\n");
        s.append("        if (\"overlay\".equals(k) || \"float\".equals(k)) return new String[] { \"android.permission.SYSTEM_ALERT_WINDOW\" };\n");
        s.append("        return new String[] { \"android.permission.\" + k.toUpperCase(Locale.US) };\n    }\n");
        s.append("    private boolean hwHasPerm(String raw) { if (Build.VERSION.SDK_INT < 23) return true; for (String p : resPerms(raw)) { if (\"android.permission.MANAGE_EXTERNAL_STORAGE\".equals(p) && Build.VERSION.SDK_INT >= 30) { if (!Environment.isExternalStorageManager()) return false; } else if (\"android.permission.SYSTEM_ALERT_WINDOW\".equals(p)) { if (!Settings.canDrawOverlays(activity)) return false; } else try { if (activity.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false; } catch (Throwable t) { return false; } } return true; }\n");
        s.append("    @SuppressWarnings(\"deprecation\") private boolean hwSpeak(final String txt) { if (txt == null || txt.trim().isEmpty()) return false; try { if (tts == null) { pendingTts = txt; tts = new TextToSpeech(activity.getApplicationContext(), new TextToSpeech.OnInitListener() { @Override public void onInit(int st) { if (st == TextToSpeech.SUCCESS && tts != null) { ttsReady = true; if (pendingTts != null) { String p = pendingTts; pendingTts = null; tts.speak(p, TextToSpeech.QUEUE_FLUSH, null, \"px\"); } } } }); } else if (ttsReady) tts.speak(txt, TextToSpeech.QUEUE_FLUSH, null, \"px\"); else pendingTts = txt; return true; } catch (Throwable t) { return false; } }\n");
        s.append("    private synchronized void ensureSensors() { if (sensorsOn) return; sensorMgr = (SensorManager) activity.getSystemService(Context.SENSOR_SERVICE); if (sensorMgr == null) return; sensorLst = new SensorEventListener() { @Override public void onSensorChanged(SensorEvent e) { if (e == null || e.values == null) return; int t = e.sensor.getType(); if (t == Sensor.TYPE_ACCELEROMETER && e.values.length >= 3) { ax = e.values[0]; ay = e.values[1]; az = e.values[2]; } else if (t == Sensor.TYPE_GYROSCOPE && e.values.length >= 3) { gx = e.values[0]; gy = e.values[1]; gz = e.values[2]; } else if (t == Sensor.TYPE_LIGHT && e.values.length >= 1) lux = e.values[0]; else if (t == Sensor.TYPE_PROXIMITY && e.values.length >= 1) prox = e.values[0]; } @Override public void onAccuracyChanged(Sensor s0, int a) {} }; for (int ty : new int[] { Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_LIGHT, Sensor.TYPE_PROXIMITY }) { Sensor s0 = sensorMgr.getDefaultSensor(ty); if (s0 != null) sensorMgr.registerListener(sensorLst, s0, SensorManager.SENSOR_DELAY_UI); } sensorsOn = true; }\n");
        s.append("    private Location lastLoc() { try { LocationManager lm = (LocationManager) activity.getSystemService(Context.LOCATION_SERVICE); if (lm == null) return null; for (String p : new String[] { LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER }) try { Location l = lm.getLastKnownLocation(p); if (l != null) return l; } catch (Throwable ignored) {} } catch (Throwable ignored) {} return null; }\n");
        s.append("    @SuppressWarnings(\"deprecation\") private PxList queryMedia(Uri uri, boolean hasDur) { PxList list = new PxList(); Cursor c = null; try { String[] cols = hasDur ? new String[] { MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.SIZE, MediaStore.Video.Media.DURATION } : new String[] { MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.SIZE }; c = activity.getContentResolver().query(uri, cols, null, null, MediaStore.MediaColumns.DATE_MODIFIED + \" DESC\"); int n = 0; while (c != null && c.moveToNext() && n < 200) { long id = c.getLong(0); PxMap mp = new PxMap(); mp.put(\"name\", c.getString(1) != null ? c.getString(1) : String.valueOf(id)); String u = ContentUris.withAppendedId(uri, id).toString(); mp.put(\"uri\", u); mp.put(\"path\", c.getString(2) != null ? c.getString(2) : u); mp.put(\"size\", Long.valueOf(c.getLong(3))); if (hasDur) mp.put(\"duration\", Long.valueOf(c.getLong(4))); list.add(mp); n++; } } catch (Throwable ignored) {} finally { if (c != null) try { c.close(); } catch (Throwable ignored) {} } return list; }\n");
        s.append("    private Object modCanvas(String m, Object[] a) {\n");
        s.append("        PxCanvasView cv = null; int off = 0;\n");
        s.append("        if (a.length > 0 && a[0] instanceof String) { View v = widgetsById.get((String) a[0]); if (v instanceof PxCanvasView) { cv = (PxCanvasView) v; off = 1; } }\n");
        s.append("        if (cv == null) { View d = widgetsById.get(\"__default_canvas__\"); if (d instanceof PxCanvasView) cv = (PxCanvasView) d; else for (View v : widgetsById.values()) if (v instanceof PxCanvasView) { cv = (PxCanvasView) v; break; } }\n");
        s.append("        if (cv == null) return null; int n = a.length - off;\n");
        s.append("        if (\"clear\".equals(m)) { if (n >= 1) cv.clearCanvas(parseColor(toStr(a[off]), 0xFF0D1117)); else cv.clearCanvas(); return Boolean.TRUE; }\n");
        s.append("        if (\"rect\".equals(m) && n >= 4) { cv.drawRectDp((float) toDouble(a[off]), (float) toDouble(a[off + 1]), (float) toDouble(a[off + 2]), (float) toDouble(a[off + 3]), n >= 5 ? parseColor(toStr(a[off + 4]), Color.WHITE) : Color.WHITE); return Boolean.TRUE; }\n");
        s.append("        if (\"circle\".equals(m) && n >= 3) { cv.drawCircleDp((float) toDouble(a[off]), (float) toDouble(a[off + 1]), (float) toDouble(a[off + 2]), n >= 4 ? parseColor(toStr(a[off + 3]), Color.WHITE) : Color.WHITE); return Boolean.TRUE; }\n");
        s.append("        if (\"line\".equals(m) && n >= 4) { cv.drawLineDp((float) toDouble(a[off]), (float) toDouble(a[off + 1]), (float) toDouble(a[off + 2]), (float) toDouble(a[off + 3]), n >= 5 ? (float) toDouble(a[off + 4]) : 2f, n >= 6 ? parseColor(toStr(a[off + 5]), Color.WHITE) : Color.WHITE); return Boolean.TRUE; }\n");
        s.append("        if (\"text\".equals(m) && n >= 3) { cv.drawTextDp(toStr(a[off]), (float) toDouble(a[off + 1]), (float) toDouble(a[off + 2]), n >= 4 ? (float) toDouble(a[off + 3]) : 16f, n >= 5 ? parseColor(toStr(a[off + 4]), Color.WHITE) : Color.WHITE); return Boolean.TRUE; }\n");
        s.append("        if (\"width\".equals(m)) return Long.valueOf(cv.getWidthDp()); if (\"height\".equals(m)) return Long.valueOf(cv.getHeightDp());\n");
        s.append("        if (\"touchX\".equals(m)) return Long.valueOf(cv.getLastTouchXDp()); if (\"touchY\".equals(m)) return Long.valueOf(cv.getLastTouchYDp()); if (\"touching\".equals(m)) return Boolean.valueOf(cv.isTouching());\n");
        s.append("        if (\"onTouch\".equals(m) && n >= 1) { final Object fn = a[off]; cv.setOnCanvasTouchListener(new PxCanvasView.OnCanvasTouchListener() { @Override public void onTouch(long x, long y, boolean d) { PxMap ev = new PxMap(); ev.put(\"x\", Long.valueOf(x)); ev.put(\"y\", Long.valueOf(y)); ev.put(\"down\", Boolean.valueOf(d)); runAsync(fn, ev); } }); return Boolean.TRUE; }\n");
        s.append("        return null;\n    }\n");
        s.append("    private Object modSys(String m, Object[] a) {\n");
        s.append("        if ((\"run\".equals(m) || \"shell\".equals(m)) && a.length >= 1) { checkCap(\"shell\"); try { java.lang.Process p = new ProcessBuilder(\"/system/bin/sh\", \"-c\", toStr(a[0])).redirectErrorStream(true).start(); InputStream is = p.getInputStream(); ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n; while ((n = is.read(buf)) != -1) b.write(buf, 0, n); lastExit = p.waitFor(); return new String(b.toByteArray(), \"UTF-8\"); } catch (Throwable t) { lastExit = -1L; return rootMsg(t); } }\n");
        s.append("        if (\"exitCode\".equals(m)) return Long.valueOf(lastExit); if (\"time\".equals(m) || \"timeMs\".equals(m) || \"samay\".equals(m)) return Long.valueOf(System.currentTimeMillis()); if (\"uuid\".equals(m)) return UUID.randomUUID().toString();\n");
        s.append("        if (\"sha256\".equals(m) && a.length >= 1) return hash(\"SHA-256\", toStr(a[0])); if (\"md5\".equals(m) && a.length >= 1) return hash(\"MD5\", toStr(a[0]));\n");
        s.append("        if (\"b64Encode\".equals(m) && a.length >= 1) { try { return android.util.Base64.encodeToString(toStr(a[0]).getBytes(\"UTF-8\"), android.util.Base64.NO_WRAP); } catch (Throwable t) { return \"\"; } }\n");
        s.append("        if (\"b64Decode\".equals(m) && a.length >= 1) { try { return new String(android.util.Base64.decode(toStr(a[0]).trim(), android.util.Base64.DEFAULT), \"UTF-8\"); } catch (Throwable t) { return \"\"; } }\n");
        s.append("        if (\"sha512\".equals(m) && a.length >= 1) return hash(\"SHA-512\", toStr(a[0]));\n");
        s.append("        if (\"hmacSha256\".equals(m) && a.length >= 2) { try { javax.crypto.Mac mc = javax.crypto.Mac.getInstance(\"HmacSHA256\"); mc.init(new javax.crypto.spec.SecretKeySpec(toStr(a[1]).getBytes(\"UTF-8\"), \"HmacSHA256\")); byte[] d = mc.doFinal(toStr(a[0]).getBytes(\"UTF-8\")); char[] h = \"0123456789abcdef\".toCharArray(), o = new char[d.length * 2]; for (int i = 0; i < d.length; i++) { int v = d[i] & 0xFF; o[i * 2] = h[v >>> 4]; o[i * 2 + 1] = h[v & 0x0F]; } return new String(o); } catch (Throwable t) { return \"\"; } }\n");
        s.append("        if ((\"hex\".equals(m) || \"hexEncode\".equals(m)) && a.length >= 1) { try { byte[] b = toStr(a[0]).getBytes(\"UTF-8\"); char[] h = \"0123456789abcdef\".toCharArray(), o = new char[b.length * 2]; for (int i = 0; i < b.length; i++) { int v = b[i] & 0xFF; o[i * 2] = h[v >>> 4]; o[i * 2 + 1] = h[v & 0x0F]; } return new String(o); } catch (Throwable t) { return \"\"; } }\n");
        s.append("        if ((\"unhex\".equals(m) || \"hexDecode\".equals(m)) && a.length >= 1) { try { String c = toStr(a[0]).trim().replaceAll(\"\\\\s+\", \"\"); byte[] b = new byte[c.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(c.substring(i * 2, i * 2 + 2), 16); return new String(b, \"UTF-8\"); } catch (Throwable t) { return \"\"; } }\n");
        s.append("        if (\"xor\".equals(m) && a.length >= 2) { String tx = toStr(a[0]), ky = toStr(a[1]); if (ky.isEmpty()) return tx; StringBuilder sb = new StringBuilder(tx.length()); for (int i = 0; i < tx.length(); i++) sb.append((char) (tx.charAt(i) ^ ky.charAt(i % ky.length()))); return sb.toString(); }\n");
        s.append("        if ((\"aesEncrypt\".equals(m) || \"lock\".equals(m)) && a.length >= 2) return aesOp(toStr(a[0]), toStr(a[1]), true);\n");
        s.append("        if ((\"aesDecrypt\".equals(m) || \"unlock\".equals(m)) && a.length >= 2) return aesOp(toStr(a[0]), toStr(a[1]), false);\n");
        s.append("        if (\"os\".equals(m)) return \"android\";\n");
        s.append("        if (\"arch\".equals(m)) return System.getProperty(\"os.arch\", \"arm64\");\n");
        s.append("        return null;\n    }\n");
        s.append("    private Object modSock(String m, Object[] a) {\n");
        s.append("        checkCap(\"net\");\n");
        s.append("        if ((\"resolve\".equals(m) || \"ip\".equals(m)) && a.length >= 1) { try { return InetAddress.getByName(toStr(a[0]).trim()).getHostAddress(); } catch (Throwable t) { return \"\"; } }\n");
        s.append("        if ((\"ping\".equals(m) || \"janch\".equals(m)) && a.length >= 2) return Boolean.valueOf(tcpPing(toStr(a[0]), toInt(a[1]), a.length >= 3 ? toInt(a[2]) : 800));\n");
        s.append("        if ((\"scan\".equals(m) || \"khoj\".equals(m)) && a.length >= 3) { PxList o = new PxList(); int sp = Math.max(1, toInt(a[1])), ep = Math.min(65535, Math.min(sp + 1024, toInt(a[2]))), to = a.length >= 4 ? Math.max(50, toInt(a[3])) : 250; for (int p = sp; p <= ep; p++) if (tcpPing(toStr(a[0]), p, to)) o.add(Long.valueOf(p)); return o; }\n");
        s.append("        if ((\"tcp\".equals(m) || \"bhejo\".equals(m)) && a.length >= 2) { Socket sk = new Socket(); try { int to = Math.max(100, Math.min(a.length >= 4 ? toInt(a[3]) : 3000, 15000)); sk.connect(new InetSocketAddress(toStr(a[0]).trim(), toInt(a[1])), to); sk.setSoTimeout(to); String pay = a.length >= 3 ? toStr(a[2]) : \"\"; if (!pay.isEmpty()) { OutputStream os = sk.getOutputStream(); os.write(pay.getBytes(\"UTF-8\")); os.flush(); } InputStream is = sk.getInputStream(); ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n, tot = 0; try { while ((n = is.read(buf)) != -1) { if (tot + n > 65536) { b.write(buf, 0, 65536 - tot); break; } b.write(buf, 0, n); tot += n; } } catch (SocketTimeoutException ignored) {} return new String(b.toByteArray(), \"UTF-8\"); } catch (Throwable t) { return \"\"; } finally { try { sk.close(); } catch (Throwable ignored) {} } }\n");
        s.append("        if (\"udp\".equals(m) && a.length >= 3) { DatagramSocket ds = null; try { ds = new DatagramSocket(); byte[] bs = toStr(a[2]).getBytes(\"UTF-8\"); ds.send(new DatagramPacket(bs, bs.length, InetAddress.getByName(toStr(a[0]).trim()), toInt(a[1]))); return Boolean.TRUE; } catch (Throwable t) { return Boolean.FALSE; } finally { if (ds != null) try { ds.close(); } catch (Throwable ignored) {} } }\n");
        s.append("        return null;\n    }\n");
        s.append("    private boolean tcpPing(String h, int p, int to) { Socket s0 = new Socket(); try { s0.connect(new InetSocketAddress(h.trim(), p), Math.max(50, Math.min(to, 10000))); return true; } catch (Throwable t) { return false; } finally { try { s0.close(); } catch (Throwable ignored) {} } }\n");
        s.append("    private Object modData(String m, Object[] a) {\n");
        s.append("        if (a.length == 0) return null;\n");
        s.append("        if (\"csv\".equals(m) || \"parseCsv\".equals(m)) { PxList rs = new PxList(); String[] ls = toStr(a[0]).replace(\"\\r\\n\", \"\\n\").split(\"\\n\"); if (ls.length < 2) return rs; String[] hd = ls[0].split(\",\", -1); for (int i = 0; i < hd.length; i++) hd[i] = hd[i].trim().replaceAll(\"^\\\"|\\\"$\", \"\"); for (int r = 1; r < ls.length; r++) { if (ls[r].trim().isEmpty()) continue; String[] cs = ls[r].split(\",\", -1); PxMap mp = new PxMap(); for (int c = 0; c < hd.length; c++) mp.put(hd[c], c < cs.length ? cs[c].trim().replaceAll(\"^\\\"|\\\"$\", \"\") : \"\"); rs.add(mp); } return rs; }\n");
        s.append("        if ((\"groupBy\".equals(m) || \"samooh\".equals(m)) && a.length >= 2 && a[0] instanceof List) { String col = toStr(a[1]); PxMap gs = new PxMap(); for (Object rw : (List<?>) a[0]) { String k = (rw instanceof Map) ? toStr(((Map<?, ?>) rw).get(col)) : toStr(rw); PxList bk = (PxList) gs.get(k); if (bk == null) { bk = new PxList(); gs.put(k, bk); } bk.add(rw); } return gs; }\n");
        s.append("        if (!(a[0] instanceof List)) return null; List<Double> ns = new ArrayList<Double>(); String col = a.length >= 2 ? toStr(a[1]) : null;\n");
        s.append("        for (Object it : (List<?>) a[0]) { Object v = (col != null && it instanceof Map) ? ((Map<?, ?>) it).get(col) : it; if (v != null) ns.add(Double.valueOf(toDouble(v))); }\n");
        s.append("        if (\"count\".equals(m) || \"ginti\".equals(m)) return Long.valueOf(ns.size()); if (ns.isEmpty()) return Double.valueOf(0.0);\n");
        s.append("        double sm = 0.0, mn = ns.get(0).doubleValue(), mx = mn; for (int i = 0; i < ns.size(); i++) { double v = ns.get(i).doubleValue(); sm += v; if (v < mn) mn = v; if (v > mx) mx = v; }\n");
        s.append("        if (\"sum\".equals(m) || \"jod\".equals(m)) return Double.valueOf(sm); if (\"mean\".equals(m) || \"avg\".equals(m) || \"ausat\".equals(m)) return Double.valueOf(sm / ns.size());\n");
        s.append("        if (\"min\".equals(m) || \"kam\".equals(m)) return Double.valueOf(mn); if (\"max\".equals(m) || \"zyada\".equals(m)) return Double.valueOf(mx);\n");
        s.append("        if (\"median\".equals(m) || \"madhya\".equals(m)) { Collections.sort(ns); int mid = ns.size() / 2; return Double.valueOf(ns.size() % 2 == 1 ? ns.get(mid).doubleValue() : (ns.get(mid - 1).doubleValue() + ns.get(mid).doubleValue()) / 2.0); }\n");
        s.append("        if (\"std\".equals(m)) { double av = sm / ns.size(), vr = 0.0; for (int i = 0; i < ns.size(); i++) { double df = ns.get(i).doubleValue() - av; vr += df * df; } return Double.valueOf(Math.sqrt(vr / ns.size())); }\n");
        s.append("        return null;\n    }\n");
        s.append("    private Object modXml(String m, Object[] a) {\n");
        s.append("        if ((\"parse\".equals(m) || \"padho\".equals(m)) && a.length >= 1) { try { org.w3c.dom.Document dc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(toStr(a[0]).getBytes(\"UTF-8\"))); return xmlNode(dc.getDocumentElement()); } catch (Throwable t) { return null; } }\n");
        s.append("        if ((\"find\".equals(m) || \"khojo\".equals(m)) && a.length >= 2 && a[0] instanceof Map) { PxList o = new PxList(); xmlFind((Map<?, ?>) a[0], toStr(a[1]), o); return o; }\n");
        s.append("        return null;\n    }\n");
        s.append("    private PxMap xmlNode(org.w3c.dom.Element el) { PxMap nd = new PxMap(); nd.put(\"tag\", el.getTagName()); PxMap at = new PxMap(); org.w3c.dom.NamedNodeMap nm = el.getAttributes(); for (int i = 0; nm != null && i < nm.getLength(); i++) at.put(nm.item(i).getNodeName(), nm.item(i).getNodeValue()); nd.put(\"attrs\", at); PxList ks = new PxList(); StringBuilder tx = new StringBuilder(); org.w3c.dom.NodeList nl = el.getChildNodes(); for (int i = 0; i < nl.getLength(); i++) { org.w3c.dom.Node ch = nl.item(i); if (ch instanceof org.w3c.dom.Element) ks.add(xmlNode((org.w3c.dom.Element) ch)); else if (ch.getNodeValue() != null) tx.append(ch.getNodeValue().trim()); } nd.put(\"text\", tx.toString()); nd.put(\"children\", ks); return nd; }\n");
        s.append("    private void xmlFind(Map<?, ?> nd, String tg, PxList o) { if (tg.equals(toStr(nd.get(\"tag\")))) o.add(nd); Object ks = nd.get(\"children\"); if (ks instanceof List) for (Object k : (List<?>) ks) if (k instanceof Map) xmlFind((Map<?, ?>) k, tg, o); }\n");
        s.append("    private Object modMl(String m, Object[] a) {\n");
        s.append("        if (a.length == 0) return null;\n");
        s.append("        if (\"dot\".equals(m) && a.length >= 2 && a[0] instanceof List && a[1] instanceof List) { List<?> x = (List<?>) a[0], y = (List<?>) a[1]; int n = Math.min(x.size(), y.size()); double sm = 0.0; for (int i = 0; i < n; i++) sm += toDouble(x.get(i)) * toDouble(y.get(i)); return Double.valueOf(sm); }\n");
        s.append("        if (\"norm\".equals(m) && a[0] instanceof List) { List<?> x = (List<?>) a[0]; double sm = 0.0; for (int i = 0; i < x.size(); i++) { double v = toDouble(x.get(i)); sm += v * v; } return Double.valueOf(Math.sqrt(sm)); }\n");
        s.append("        if (\"normalize\".equals(m) && a[0] instanceof List) { List<?> x = (List<?>) a[0]; double sm = 0.0; for (int i = 0; i < x.size(); i++) { double v = toDouble(x.get(i)); sm += v * v; } double nr = Math.sqrt(sm); PxList o = new PxList(x.size()); for (int i = 0; i < x.size(); i++) o.add(Double.valueOf(nr == 0.0 ? 0.0 : toDouble(x.get(i)) / nr)); return o; }\n");
        s.append("        if (\"cosine\".equals(m) && a.length >= 2 && a[0] instanceof List && a[1] instanceof List) { List<?> x = (List<?>) a[0], y = (List<?>) a[1]; int n = Math.min(x.size(), y.size()); double dt = 0, nx = 0, ny = 0; for (int i = 0; i < n; i++) { double vx = toDouble(x.get(i)), vy = toDouble(y.get(i)); dt += vx * vy; nx += vx * vx; ny += vy * vy; } double dn = Math.sqrt(nx) * Math.sqrt(ny); return Double.valueOf(dn == 0.0 ? 0.0 : dt / dn); }\n");
        s.append("        if ((\"add\".equals(m) || \"sub\".equals(m)) && a.length >= 2 && a[0] instanceof List && a[1] instanceof List) { List<?> x = (List<?>) a[0], y = (List<?>) a[1]; int n = Math.min(x.size(), y.size()); boolean ad = \"add\".equals(m); PxList o = new PxList(n); for (int i = 0; i < n; i++) o.add(Double.valueOf(ad ? (toDouble(x.get(i)) + toDouble(y.get(i))) : (toDouble(x.get(i)) - toDouble(y.get(i))))); return o; }\n");
        s.append("        if (\"scale\".equals(m) && a.length >= 2 && a[0] instanceof List) { List<?> x = (List<?>) a[0]; double k = toDouble(a[1]); PxList o = new PxList(x.size()); for (int i = 0; i < x.size(); i++) o.add(Double.valueOf(toDouble(x.get(i)) * k)); return o; }\n");
        s.append("        if (\"relu\".equals(m) || \"sigmoid\".equals(m) || \"tanh\".equals(m)) { int t = \"relu\".equals(m) ? 0 : \"sigmoid\".equals(m) ? 1 : 2; if (a[0] instanceof List) { List<?> x = (List<?>) a[0]; PxList o = new PxList(x.size()); for (int i = 0; i < x.size(); i++) { double v = toDouble(x.get(i)); o.add(Double.valueOf(t == 0 ? Math.max(0.0, v) : t == 1 ? (1.0 / (1.0 + Math.exp(-v))) : Math.tanh(v))); } return o; } double v = toDouble(a[0]); return Double.valueOf(t == 0 ? Math.max(0.0, v) : t == 1 ? (1.0 / (1.0 + Math.exp(-v))) : Math.tanh(v)); }\n");
        s.append("        if (\"softmax\".equals(m) && a[0] instanceof List) { List<?> x = (List<?>) a[0]; PxList o = new PxList(x.size()); if (x.isEmpty()) return o; double mx = toDouble(x.get(0)), sm = 0; for (int i = 1; i < x.size(); i++) mx = Math.max(mx, toDouble(x.get(i))); double[] ex = new double[x.size()]; for (int i = 0; i < x.size(); i++) { ex[i] = Math.exp(toDouble(x.get(i)) - mx); sm += ex[i]; } for (int i = 0; i < ex.length; i++) o.add(Double.valueOf(sm == 0 ? 0 : ex[i] / sm)); return o; }\n");
        s.append("        if (\"argmax\".equals(m) && a[0] instanceof List) { List<?> x = (List<?>) a[0]; if (x.isEmpty()) return Long.valueOf(-1L); int bi = 0; double bv = toDouble(x.get(0)); for (int i = 1; i < x.size(); i++) { double v = toDouble(x.get(i)); if (v > bv) { bv = v; bi = i; } } return Long.valueOf(bi); }\n");
        s.append("        if (\"matmul\".equals(m) && a.length >= 2 && a[0] instanceof List && a[1] instanceof List) { List<?> A = (List<?>) a[0], B = (List<?>) a[1]; PxList o = new PxList(); if (A.isEmpty() || B.isEmpty() || !(A.get(0) instanceof List) || !(B.get(0) instanceof List)) return o; int rA = A.size(), cA = ((List<?>) A.get(0)).size(), cB = ((List<?>) B.get(0)).size(), inn = Math.min(cA, B.size()); for (int r = 0; r < rA; r++) { List<?> rw = (List<?>) A.get(r); PxList ro = new PxList(cB); for (int c = 0; c < cB; c++) { double ac = 0; for (int k = 0; k < inn; k++) ac += toDouble(rw.get(k)) * toDouble(((List<?>) B.get(k)).get(c)); ro.add(Double.valueOf(ac)); } o.add(ro); } return o; }\n");
        s.append("        if (\"zeros\".equals(m)) { int n = Math.max(0, Math.min(10000, toInt(a[0]))); PxList o = new PxList(n); for (int i = 0; i < n; i++) o.add(Double.valueOf(0.0)); return o; }\n");
        s.append("        if (\"mse\".equals(m) && a.length >= 2 && a[0] instanceof List && a[1] instanceof List) { List<?> p = (List<?>) a[0], t = (List<?>) a[1]; int n = Math.min(p.size(), t.size()); if (n == 0) return Double.valueOf(0.0); double sm = 0; for (int i = 0; i < n; i++) { double d = toDouble(p.get(i)) - toDouble(t.get(i)); sm += d * d; } return Double.valueOf(sm / n); }\n");
        s.append("        return null;\n    }\n");
        s.append("    private Object modGame(String m, Object[] a) {\n");
        s.append("        if ((\"hitRect\".equals(m) || \"takkar\".equals(m)) && a.length >= 8) { double x1 = toDouble(a[0]), y1 = toDouble(a[1]), w1 = toDouble(a[2]), h1 = toDouble(a[3]), x2 = toDouble(a[4]), y2 = toDouble(a[5]), w2 = toDouble(a[6]), h2 = toDouble(a[7]); return Boolean.valueOf(x1 < x2 + w2 && x1 + w1 > x2 && y1 < y2 + h2 && y1 + h1 > y2); }\n");
        s.append("        if ((\"hitCircle\".equals(m) || \"golTakkar\".equals(m)) && a.length >= 6) { double dx = toDouble(a[0]) - toDouble(a[3]), dy = toDouble(a[1]) - toDouble(a[4]), rs = toDouble(a[2]) + toDouble(a[5]); return Boolean.valueOf(dx * dx + dy * dy <= rs * rs); }\n");
        s.append("        if (\"pointInRect\".equals(m) && a.length >= 6) { double px = toDouble(a[0]), py = toDouble(a[1]), rx = toDouble(a[2]), ry = toDouble(a[3]), rw = toDouble(a[4]), rh = toDouble(a[5]); return Boolean.valueOf(px >= rx && px <= rx + rw && py >= ry && py <= ry + rh); }\n");
        s.append("        if ((\"dist\".equals(m) || \"doori\".equals(m)) && a.length >= 4) { double dx = toDouble(a[2]) - toDouble(a[0]), dy = toDouble(a[3]) - toDouble(a[1]); return Double.valueOf(Math.sqrt(dx * dx + dy * dy)); }\n");
        s.append("        if (\"lerp\".equals(m) && a.length >= 3) return Double.valueOf(toDouble(a[0]) + (toDouble(a[1]) - toDouble(a[0])) * toDouble(a[2]));\n");
        s.append("        if (\"clamp\".equals(m) && a.length >= 3) return Double.valueOf(Math.max(toDouble(a[1]), Math.min(toDouble(a[2]), toDouble(a[0]))));\n");
        s.append("        if (\"angle\".equals(m) && a.length >= 4) return Double.valueOf(Math.toDegrees(Math.atan2(toDouble(a[3]) - toDouble(a[1]), toDouble(a[2]) - toDouble(a[0]))));\n");
        s.append("        if (\"moveX\".equals(m) && a.length >= 3) return Double.valueOf(toDouble(a[0]) + Math.cos(Math.toRadians(toDouble(a[1]))) * toDouble(a[2]));\n");
        s.append("        if (\"moveY\".equals(m) && a.length >= 3) return Double.valueOf(toDouble(a[0]) + Math.sin(Math.toRadians(toDouble(a[1]))) * toDouble(a[2]));\n");
        s.append("        return null;\n    }\n");
        s.append("    private Object modWs(String m, Object[] a) {\n");
        s.append("        if ((\"connect\".equals(m) || \"jodo\".equals(m)) && a.length >= 1) {\n");
        s.append("            checkCap(\"net\"); boolean hi = a.length >= 3 && !toStr(a[0]).startsWith(\"ws\") && toStr(a[1]).startsWith(\"ws\");\n");
        s.append("            final String id = hi ? toStr(a[0]) : \"default\", url = hi ? toStr(a[1]) : toStr(a[0]);\n");
        s.append("            final Object onM = hi ? a[2] : (a.length >= 2 ? a[1] : null);\n");
        s.append("            try { URI u = new URI(url.trim()); boolean tls = \"wss\".equalsIgnoreCase(u.getScheme()); String host = u.getHost(); int port = u.getPort() > 0 ? u.getPort() : (tls ? 443 : 80); String path = (u.getRawPath() == null || u.getRawPath().isEmpty()) ? \"/\" : u.getRawPath();\n");
        s.append("                final Socket sk = tls ? javax.net.ssl.SSLSocketFactory.getDefault().createSocket() : new Socket(); sk.connect(new InetSocketAddress(host, port), 10000); if (tls) ((javax.net.ssl.SSLSocket) sk).startHandshake();\n");
        s.append("                byte[] kb = new byte[16]; new java.security.SecureRandom().nextBytes(kb); String wk = android.util.Base64.encodeToString(kb, android.util.Base64.NO_WRAP);\n");
        s.append("                OutputStream os = sk.getOutputStream(); os.write((\"GET \" + path + \" HTTP/1.1\\r\\nHost: \" + host + \"\\r\\nUpgrade: websocket\\r\\nConnection: Upgrade\\r\\nSec-WebSocket-Key: \" + wk + \"\\r\\nSec-WebSocket-Version: 13\\r\\n\\r\\n\").getBytes(\"UTF-8\")); os.flush();\n");
        s.append("                final InputStream is = sk.getInputStream(); ByteArrayOutputStream hb = new ByteArrayOutputStream(); int st = 0, b; while ((b = is.read()) >= 0) { hb.write(b); st = ((st == 0 || st == 2) && b == 13) || ((st == 1 || st == 3) && b == 10) ? st + 1 : 0; if (st == 4) break; }\n");
        s.append("                if (!new String(hb.toByteArray(), \"UTF-8\").contains(\" 101 \")) { sk.close(); return Boolean.FALSE; }\n");
        s.append("                wsSocks.put(id, sk); wsOuts.put(id, os);\n");
        s.append("                asyncPool.execute(new Runnable() { @Override public void run() { try { DataInputStream dis = new DataInputStream(is); while (!stopped && !sk.isClosed()) { int b0 = dis.read(); if (b0 < 0) break; int b1 = dis.read(); if (b1 < 0) break; int op = b0 & 15; boolean mk = (b1 & 128) != 0; long ln = b1 & 127; if (ln == 126) ln = dis.readUnsignedShort(); else if (ln == 127) ln = dis.readLong(); byte[] msk = mk ? new byte[4] : null; if (mk) dis.readFully(msk); byte[] py = new byte[(int) Math.min(ln, 2097152L)]; if (py.length > 0) dis.readFully(py); if (mk) for (int i = 0; i < py.length; i++) py[i] ^= msk[i & 3]; if (op == 8) break; if ((op == 1 || op == 2) && onM != null) runAsync(onM, new String(py, \"UTF-8\")); } } catch (Throwable ignored) {} finally { wsSocks.remove(id); wsOuts.remove(id); try { sk.close(); } catch (Throwable ignored) {} } } });\n");
        s.append("                return Boolean.TRUE; } catch (Throwable t) { return Boolean.FALSE; }\n        }\n");
        s.append("        if ((\"send\".equals(m) || \"bhejo\".equals(m)) && a.length >= 1) { String id = a.length >= 2 ? toStr(a[0]) : \"default\", msg = a.length >= 2 ? toStr(a[1]) : toStr(a[0]); OutputStream os = wsOuts.get(id); if (os == null) return Boolean.FALSE; try { byte[] py = msg.getBytes(\"UTF-8\"), msk = new byte[4]; RNG.nextBytes(msk); ByteArrayOutputStream fr = new ByteArrayOutputStream(); fr.write(0x81); if (py.length < 126) fr.write(0x80 | py.length); else { fr.write(0x80 | 126); fr.write((py.length >> 8) & 255); fr.write(py.length & 255); } fr.write(msk); for (int i = 0; i < py.length; i++) fr.write(py[i] ^ msk[i & 3]); synchronized (os) { os.write(fr.toByteArray()); os.flush(); } return Boolean.TRUE; } catch (Throwable t) { return Boolean.FALSE; } }\n");
        s.append("        if (\"close\".equals(m) || \"band\".equals(m)) { String id = a.length > 0 ? toStr(a[0]) : \"default\"; Socket sk = wsSocks.remove(id); wsOuts.remove(id); if (sk != null) try { sk.close(); } catch (Throwable ignored) {} return Boolean.TRUE; }\n");
        s.append("        if (\"connected\".equals(m) || \"juda\".equals(m)) { Socket sk = wsSocks.get(a.length > 0 ? toStr(a[0]) : \"default\"); return Boolean.valueOf(sk != null && !sk.isClosed()); }\n");
        s.append("        return null;\n    }\n");
        s.append("    private String hash(String alg, String t) { try { byte[] d = MessageDigest.getInstance(alg).digest(t.getBytes(\"UTF-8\")); char[] h = \"0123456789abcdef\".toCharArray(); char[] o = new char[d.length * 2]; for (int i = 0; i < d.length; i++) { int v = d[i] & 0xFF; o[i * 2] = h[v >>> 4]; o[i * 2 + 1] = h[v & 0x0F]; } return new String(o); } catch (Throwable e) { return \"\"; } }\n");
        s.append("    private String aesOp(String data, String key, boolean enc) { try { if (enc) { byte[] kb = MessageDigest.getInstance(\"SHA-256\").digest(key.getBytes(\"UTF-8\")); byte[] iv = new byte[12]; new java.security.SecureRandom().nextBytes(iv); javax.crypto.spec.SecretKeySpec sk = new javax.crypto.spec.SecretKeySpec(kb, \"AES\"); javax.crypto.Cipher cp = javax.crypto.Cipher.getInstance(\"AES/GCM/NoPadding\"); cp.init(javax.crypto.Cipher.ENCRYPT_MODE, sk, new javax.crypto.spec.GCMParameterSpec(128, iv)); byte[] ct = cp.doFinal(data.getBytes(\"UTF-8\")); byte[] o = new byte[iv.length + ct.length]; System.arraycopy(iv, 0, o, 0, iv.length); System.arraycopy(ct, 0, o, iv.length, ct.length); return \"GCM1:\" + android.util.Base64.encodeToString(o, android.util.Base64.NO_WRAP); } else if (data != null && data.startsWith(\"GCM1:\")) { byte[] rw = android.util.Base64.decode(data.substring(5), android.util.Base64.DEFAULT); if (rw.length < 13) return \"\"; byte[] iv = Arrays.copyOfRange(rw, 0, 12); byte[] ct = Arrays.copyOfRange(rw, 12, rw.length); byte[] kb = MessageDigest.getInstance(\"SHA-256\").digest(key.getBytes(\"UTF-8\")); javax.crypto.spec.SecretKeySpec sk = new javax.crypto.spec.SecretKeySpec(kb, \"AES\"); javax.crypto.Cipher cp = javax.crypto.Cipher.getInstance(\"AES/GCM/NoPadding\"); cp.init(javax.crypto.Cipher.DECRYPT_MODE, sk, new javax.crypto.spec.GCMParameterSpec(128, iv)); return new String(cp.doFinal(ct), \"UTF-8\"); } byte[] kb = Arrays.copyOf(key.getBytes(\"UTF-8\"), 16); javax.crypto.spec.SecretKeySpec sk = new javax.crypto.spec.SecretKeySpec(kb, \"AES\"); javax.crypto.Cipher cp = javax.crypto.Cipher.getInstance(\"AES/ECB/PKCS5Padding\"); cp.init(javax.crypto.Cipher.DECRYPT_MODE, sk); return new String(cp.doFinal(android.util.Base64.decode(data, android.util.Base64.DEFAULT)), \"UTF-8\"); } catch (Throwable t) { return \"\"; } }\n");
        s.append("    @SuppressWarnings(\"deprecation\") private Object modMedia(String m, Object[] a) {\n");
        s.append("        if (\"play\".equals(m) && a.length >= 1) { try { stopAudio(); audioPlayer = new MediaPlayer(); audioPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC); audioPlayer.setLooping(audioLoop); audioPlayer.setDataSource(toStr(a[0]).trim()); audioPlayer.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { @Override public void onPrepared(MediaPlayer p) { audioReady = true; p.start(); } }); audioPlayer.prepareAsync(); return Boolean.TRUE; } catch (Throwable t) { return Boolean.FALSE; } }\n");
        s.append("        if (\"pause\".equals(m)) { if (audioPlayer != null && audioReady && audioPlayer.isPlaying()) { audioPlayer.pause(); return Boolean.TRUE; } return Boolean.FALSE; }\n");
        s.append("        if (\"resume\".equals(m)) { if (audioPlayer != null && audioReady && !audioPlayer.isPlaying()) { audioPlayer.start(); return Boolean.TRUE; } return Boolean.FALSE; }\n");
        s.append("        if (\"stop\".equals(m)) return Boolean.valueOf(stopAudio());\n");
        s.append("        if (\"seek\".equals(m) && a.length >= 1) { try { if (audioPlayer != null && audioReady) { audioPlayer.seekTo((int) Math.max(0L, toLong(a[0]))); return Boolean.TRUE; } } catch (Throwable ignored) {} return Boolean.FALSE; }\n");
        s.append("        if (\"loop\".equals(m) && a.length >= 1) { audioLoop = toBool(a[0]); if (audioPlayer != null) audioPlayer.setLooping(audioLoop); return Boolean.TRUE; }\n");
        s.append("        if (\"playing\".equals(m)) { try { return Boolean.valueOf(audioPlayer != null && audioReady && audioPlayer.isPlaying()); } catch (Throwable t) { return Boolean.FALSE; } }\n");
        s.append("        if (\"pos\".equals(m)) { try { return Long.valueOf((audioPlayer != null && audioReady) ? (long) audioPlayer.getCurrentPosition() : 0L); } catch (Throwable t) { return Long.valueOf(0L); } }\n");
        s.append("        if (\"duration\".equals(m)) { try { return Long.valueOf((audioPlayer != null && audioReady) ? (long) audioPlayer.getDuration() : 0L); } catch (Throwable t) { return Long.valueOf(0L); } }\n");
        s.append("        return null;\n    }\n");
        s.append("    private boolean stopAudio() { audioReady = false; if (audioPlayer != null) { try { audioPlayer.stop(); } catch (Throwable ignored) {} try { audioPlayer.release(); } catch (Throwable ignored) {} audioPlayer = null; return true; } return false; }\n");
    }
    private static void appendRtDialogs(StringBuilder s) {
        s.append("    private Object modDialog(String m, Object[] a) {\n");
        s.append("        if (\"alert\".equals(m) && a.length >= 1) return Boolean.valueOf(dlgAlert(a.length >= 2 ? toStr(a[0]) : \"Notice\", a.length >= 2 ? toStr(a[1]) : toStr(a[0]), a.length >= 3 ? toStr(a[2]) : \"OK\"));\n");
        s.append("        if (\"confirm\".equals(m) && a.length >= 1) return Boolean.valueOf(dlgConfirm(a.length >= 2 ? toStr(a[0]) : \"Confirm\", a.length >= 2 ? toStr(a[1]) : toStr(a[0]), a.length >= 3 ? toStr(a[2]) : \"OK\", a.length >= 4 ? toStr(a[3]) : \"Cancel\"));\n");
        s.append("        if (\"prompt\".equals(m) && a.length >= 1) return dlgPrompt(toStr(a[0]), a.length >= 2 ? toStr(a[1]) : \"\", a.length >= 3 ? toStr(a[2]) : \"\");\n");
        s.append("        if ((\"menu\".equals(m) || \"sheet\".equals(m)) && a.length >= 2 && a[1] instanceof List) { @SuppressWarnings(\"unchecked\") List<Object> ls = (List<Object>) a[1]; return dlgMenu(toStr(a[0]), ls, \"sheet\".equals(m)); }\n");
        s.append("        if (\"loading\".equals(m)) { dlgLoading(a.length > 0 ? toStr(a[0]) : \"Loading...\"); return Boolean.TRUE; }\n");
        s.append("        if (\"close\".equals(m)) { MAIN.post(new Runnable() { @Override public void run() { dlgCloseNow(); } }); return Boolean.TRUE; }\n");
        s.append("        return null;\n    }\n");
        s.append("    private boolean dlgAlert(final String title, final String msg, final String okLbl) {\n");
        s.append("        return dlgBlock(Boolean.FALSE, new DlgLauncher<Boolean>() { @Override public void show(final CountDownLatch l, final AtomicReference<Boolean> r) {\n");
        s.append("            final Dialog d = dlgBase(); LinearLayout c = dlgCard(false); dlgHdr(c, title, msg); LinearLayout rw = dlgRow();\n");
        s.append("            TextView ok = dlgBtn(okLbl, 0xFF238636, Color.WHITE); ok.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.set(Boolean.TRUE); d.dismiss(); } });\n");
        s.append("            rw.addView(ok); c.addView(rw); d.setOnDismissListener(new DialogInterface.OnDismissListener() { @Override public void onDismiss(DialogInterface di) { l.countDown(); } }); dlgShow(d, c, false);\n");
        s.append("        } });\n    }\n");
        s.append("    private boolean dlgConfirm(final String title, final String msg, final String okLbl, final String cnLbl) {\n");
        s.append("        return dlgBlock(Boolean.FALSE, new DlgLauncher<Boolean>() { @Override public void show(final CountDownLatch l, final AtomicReference<Boolean> r) {\n");
        s.append("            final Dialog d = dlgBase(); LinearLayout c = dlgCard(false); dlgHdr(c, title, msg); LinearLayout rw = dlgRow();\n");
        s.append("            TextView cn = dlgBtn(cnLbl, 0xFF21262D, 0xFFC9D1D9); cn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.set(Boolean.FALSE); d.dismiss(); } });\n");
        s.append("            TextView ok = dlgBtn(okLbl, 0xFF1F6FEB, Color.WHITE); ((LinearLayout.LayoutParams) ok.getLayoutParams()).leftMargin = dp(10);\n");
        s.append("            ok.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.set(Boolean.TRUE); d.dismiss(); } });\n");
        s.append("            rw.addView(cn); rw.addView(ok); c.addView(rw); d.setOnDismissListener(new DialogInterface.OnDismissListener() { @Override public void onDismiss(DialogInterface di) { l.countDown(); } }); dlgShow(d, c, false);\n");
        s.append("        } });\n    }\n");
        s.append("    private String dlgPrompt(final String title, final String hint, final String def) {\n");
        s.append("        return dlgBlock(\"\", new DlgLauncher<String>() { @Override public void show(final CountDownLatch l, final AtomicReference<String> r) {\n");
        s.append("            final Dialog d = dlgBase(); LinearLayout c = dlgCard(false); dlgHdr(c, title, null);\n");
        s.append("            final EditText in = new EditText(activity); in.setHint(hint); in.setText(def); in.setSelection(in.getText().length()); in.setSingleLine(true);\n");
        s.append("            in.setTextColor(Color.WHITE); in.setHintTextColor(0xFF8B949E); in.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); in.setPadding(dp(14), dp(12), dp(14), dp(12));\n");
        s.append("            in.setBackground(roundBorderBg(0xFF0D1117, dp(12), dp(1), 0xFF30363D));\n");
        s.append("            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.bottomMargin = dp(16); c.addView(in, lp);\n");
        s.append("            LinearLayout rw = dlgRow();\n");
        s.append("            TextView cn = dlgBtn(\"Cancel\", 0xFF21262D, 0xFFC9D1D9); cn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.set(\"\"); d.dismiss(); } });\n");
        s.append("            TextView ok = dlgBtn(\"OK\", 0xFF238636, Color.WHITE); ((LinearLayout.LayoutParams) ok.getLayoutParams()).leftMargin = dp(10);\n");
        s.append("            ok.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.set(in.getText().toString()); d.dismiss(); } });\n");
        s.append("            rw.addView(cn); rw.addView(ok); c.addView(rw); d.setOnDismissListener(new DialogInterface.OnDismissListener() { @Override public void onDismiss(DialogInterface di) { l.countDown(); } }); dlgShow(d, c, false);\n");
        s.append("        } });\n    }\n");
        s.append("    private String dlgMenu(final String title, final List<Object> items, final boolean sheet) {\n");
        s.append("        if (items == null || items.isEmpty()) return \"\";\n");
        s.append("        return dlgBlock(\"\", new DlgLauncher<String>() { @Override public void show(final CountDownLatch l, final AtomicReference<String> r) {\n");
        s.append("            final Dialog d = dlgBase(); LinearLayout c = dlgCard(sheet);\n");
        s.append("            if (sheet) { View h = new View(activity); h.setBackground(roundBg(0xFF484F58, dp(3))); LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(40), dp(4)); hlp.gravity = Gravity.CENTER_HORIZONTAL; hlp.bottomMargin = dp(14); c.addView(h, hlp); }\n");
        s.append("            dlgHdr(c, title, null); ScrollView sv = new ScrollView(activity); LinearLayout lb = new LinearLayout(activity); lb.setOrientation(LinearLayout.VERTICAL);\n");
        s.append("            for (int i = 0; i < items.size(); i++) {\n");
        s.append("                final String lbl = toStr(items.get(i)); TextView rw = new TextView(activity); rw.setText(lbl); rw.setTextColor(0xFFF0F6FC); rw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);\n");
        s.append("                rw.setSingleLine(true); rw.setEllipsize(TextUtils.TruncateAt.END); rw.setPadding(dp(14), dp(13), dp(14), dp(13)); rw.setBackground(roundBorderBg(0xFF21262D, dp(12), dp(1), 0xFF30363D));\n");
        s.append("                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); rlp.bottomMargin = dp(8);\n");
        s.append("                rw.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.set(lbl); d.dismiss(); } }); lb.addView(rw, rlp);\n");
        s.append("            }\n");
        s.append("            sv.addView(lb, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));\n");
        s.append("            c.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));\n");
        s.append("            d.setOnDismissListener(new DialogInterface.OnDismissListener() { @Override public void onDismiss(DialogInterface di) { l.countDown(); } }); dlgShow(d, c, sheet);\n");
        s.append("        } });\n    }\n");
        s.append("    private void dlgLoading(final String msg) {\n");
        s.append("        MAIN.post(new Runnable() { @Override public void run() {\n");
        s.append("            dlgCloseNow(); Dialog d = dlgBase(); d.setCancelable(false); LinearLayout c = dlgCard(false);\n");
        s.append("            LinearLayout rw = new LinearLayout(activity); rw.setOrientation(LinearLayout.HORIZONTAL); rw.setGravity(Gravity.CENTER_VERTICAL);\n");
        s.append("            ProgressBar pb = new ProgressBar(activity); LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(28), dp(28)); plp.rightMargin = dp(14); rw.addView(pb, plp);\n");
        s.append("            TextView tv = new TextView(activity); tv.setText(msg); tv.setTextColor(0xFFF0F6FC); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); rw.addView(tv); c.addView(rw); dlgShow(d, c, false);\n");
        s.append("        } });\n    }\n");
        s.append("    private void dlgCloseNow() { Dialog d = activeDialog; activeDialog = null; if (d != null) try { if (d.isShowing()) d.dismiss(); } catch (Throwable ignored) {} }\n");
        s.append("    private <T> T dlgBlock(T fb, final DlgLauncher<T> ln) {\n");
        s.append("        if (Looper.myLooper() == Looper.getMainLooper()) return fb;\n");
        s.append("        final CountDownLatch l = new CountDownLatch(1); final AtomicReference<T> r = new AtomicReference<T>(fb);\n");
        s.append("        MAIN.post(new Runnable() { @Override public void run() { dlgCloseNow(); try { ln.show(l, r); } catch (Throwable t) { l.countDown(); } } });\n");
        s.append("        try { l.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }\n");
        s.append("        return r.get();\n    }\n");
        s.append("    private Dialog dlgBase() { Dialog d = new Dialog(activity); d.requestWindowFeature(Window.FEATURE_NO_TITLE); d.setCancelable(true); d.setCanceledOnTouchOutside(true); return d; }\n");
        s.append("    private void dlgShow(Dialog d, LinearLayout c, boolean sheet) {\n");
        s.append("        d.setContentView(c); Window w = d.getWindow();\n");
        s.append("        if (w != null) { w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT)); w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);\n");
        s.append("            WindowManager.LayoutParams lp = w.getAttributes(); lp.width = sheet ? ViewGroup.LayoutParams.MATCH_PARENT : (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.88f);\n");
        s.append("            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT; lp.gravity = sheet ? Gravity.BOTTOM : Gravity.CENTER; lp.dimAmount = 0.65f; w.setAttributes(lp); w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); }\n");
        s.append("        activeDialog = d; d.show();\n    }\n");
        s.append("    private LinearLayout dlgCard(boolean sheet) {\n");
        s.append("        LinearLayout c = new LinearLayout(activity); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(dp(18), dp(18), dp(18), dp(16));\n");
        s.append("        GradientDrawable bg = new GradientDrawable(); bg.setColor(0xFF161B22); bg.setStroke(dp(1), 0xFF30363D);\n");
        s.append("        if (sheet) { float r = dp(20); bg.setCornerRadii(new float[] { r, r, r, r, 0f, 0f, 0f, 0f }); } else bg.setCornerRadius(dp(18));\n");
        s.append("        c.setBackground(bg); return c;\n    }\n");
        s.append("    private void dlgHdr(LinearLayout c, String title, String msg) {\n");
        s.append("        if (title != null && !title.trim().isEmpty()) { TextView tv = new TextView(activity); tv.setText(title.trim()); tv.setTextColor(Color.WHITE); tv.setTypeface(Typeface.DEFAULT_BOLD); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.bottomMargin = dp(msg != null && !msg.isEmpty() ? 8 : 14); c.addView(tv, lp); }\n");
        s.append("        if (msg != null && !msg.isEmpty()) { TextView tv = new TextView(activity); tv.setText(msg); tv.setTextColor(0xFF8B949E); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.bottomMargin = dp(18); c.addView(tv, lp); }\n");
        s.append("    }\n");
        s.append("    private LinearLayout dlgRow() { LinearLayout r = new LinearLayout(activity); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.END); return r; }\n");
        s.append("    private TextView dlgBtn(String t, int bg, int fg) { TextView tv = new TextView(activity); tv.setText(t); tv.setTextColor(fg); tv.setTypeface(Typeface.DEFAULT_BOLD); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); tv.setPadding(dp(18), dp(10), dp(18), dp(10)); tv.setBackground(roundBg(bg, dp(12))); tv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)); return tv; }\n");
    }
    private static void appendRtBridge(StringBuilder s) {
        s.append("    private Object modTimer(String m, Object[] a) {\n");
        s.append("        if (\"start\".equals(m) && a.length >= 2) {\n");
        s.append("            final String id = a.length >= 3 ? toStr(a[0]) : \"default\"; long ms = Math.max(50L, a.length >= 3 ? toLong(a[1]) : toLong(a[0])); final Object fn = a.length >= 3 ? a[2] : a[1];\n");
        s.append("            synchronized (timers) { stopTimerLocked(id); final TimerEntry e = new TimerEntry(); timers.put(id, e); e.future = timerPool.scheduleAtFixedRate(new Runnable() { @Override public void run() { if (!stopped && e.active.get() && e.busy.compareAndSet(false, true)) worker.execute(new Runnable() { @Override public void run() { try { fireDirect(fn, null); } catch (Throwable ignored) {} finally { e.busy.set(false); } } }); } }, ms, ms, TimeUnit.MILLISECONDS); }\n");
        s.append("            return Boolean.TRUE;\n        }\n");
        s.append("        if ((\"after\".equals(m) || \"baad\".equals(m)) && a.length >= 2) {\n");
        s.append("            long ms = Math.max(10L, toLong(a[0])); final Object fn = a[1];\n");
        s.append("            timerPool.schedule(new Runnable() { @Override public void run() { if (!stopped) runAsync(fn, null); } }, ms, TimeUnit.MILLISECONDS); return Boolean.TRUE;\n        }\n");
        s.append("        if (\"stop\".equals(m)) { synchronized (timers) { return Boolean.valueOf(stopTimerLocked(a.length > 0 ? toStr(a[0]) : \"default\")); } }\n");
        s.append("        if (\"stopAll\".equals(m)) { stopAllTimers(); return Boolean.TRUE; }\n");
        s.append("        if (\"running\".equals(m)) { synchronized (timers) { TimerEntry e = timers.get(a.length > 0 ? toStr(a[0]) : \"default\"); return Boolean.valueOf(e != null && e.active.get() && (e.future == null || !e.future.isCancelled())); } }\n");
        s.append("        return null;\n    }\n");
        s.append("    private boolean stopTimerLocked(String k) { TimerEntry e = timers.remove(k); if (e == null) return false; e.active.set(false); if (e.future != null) e.future.cancel(false); return true; }\n");
        s.append("    private void stopAllTimers() { synchronized (timers) { for (TimerEntry e : timers.values()) { e.active.set(false); if (e.future != null) e.future.cancel(false); } timers.clear(); } }\n");
        s.append("    private Object modServer(String m, Object[] a) {\n");
        s.append("        if (\"start\".equals(m) && a.length >= 2) return Boolean.valueOf(startHttpSrv(toInt(a[0]), a[1]));\n");
        s.append("        if (\"stop\".equals(m)) { stopHttpSrv(); return Boolean.TRUE; }\n");
        s.append("        if (\"running\".equals(m)) return Boolean.valueOf(httpSrvOn);\n");
        s.append("        if (\"port\".equals(m)) return Long.valueOf(httpSrvPort);\n");
        s.append("        if (\"ip\".equals(m)) return localIp();\n");
        s.append("        return null;\n    }\n");
        s.append("    private synchronized boolean startHttpSrv(int port, final Object handler) {\n");
        s.append("        stopHttpSrv(); int sp = (port <= 0 || port > 65535) ? 8080 : port;\n");
        s.append("        try { final ServerSocket sv = new ServerSocket(sp); httpSrv = sv; httpSrvPort = sp; httpSrvOn = true;\n");
        s.append("            Thread t = new Thread(new Runnable() { @Override public void run() { while (httpSrvOn && !sv.isClosed()) { try { final Socket c = sv.accept(); asyncPool.execute(new Runnable() { @Override public void run() { handleHttp(c, handler); } }); } catch (Throwable ignored) { if (!httpSrvOn) break; } } } });\n");
        s.append("            t.setDaemon(true); t.start(); return true; } catch (Throwable e) { httpSrvOn = false; return false; }\n    }\n");
        s.append("    private void handleHttp(Socket sk, Object handler) {\n");
        s.append("        try { sk.setSoTimeout(10000); BufferedReader br = new BufferedReader(new InputStreamReader(sk.getInputStream(), \"UTF-8\"));\n");
        s.append("            String rl = br.readLine(); if (rl == null || rl.trim().isEmpty()) return; String[] ps = rl.split(\" \");\n");
        s.append("            String meth = ps.length > 0 ? ps[0] : \"GET\", rawP = ps.length > 1 ? ps[1] : \"/\", path = rawP; PxMap q = new PxMap(); int qi = rawP.indexOf('?');\n");
        s.append("            if (qi >= 0) { path = rawP.substring(0, qi); for (String pr : rawP.substring(qi + 1).split(\"&\")) { int eq = pr.indexOf('='); if (eq > 0) q.put(pr.substring(0, eq), pr.substring(eq + 1)); else if (!pr.isEmpty()) q.put(pr, \"\"); } }\n");
        s.append("            PxMap hdr = new PxMap(); int cl = 0; String ln;\n");
        s.append("            while ((ln = br.readLine()) != null && !ln.isEmpty()) { int ci = ln.indexOf(':'); if (ci > 0) { String hk = ln.substring(0, ci).trim().toLowerCase(Locale.US), hv = ln.substring(ci + 1).trim(); hdr.put(hk, hv); if (\"content-length\".equals(hk)) try { cl = Integer.parseInt(hv); } catch (Throwable ignored) {} } }\n");
        s.append("            StringBuilder bb = new StringBuilder(); if (cl > 0) { int rem = Math.min(cl, 524288); char[] cb = new char[Math.min(4096, rem)]; while (rem > 0) { int n = br.read(cb, 0, Math.min(cb.length, rem)); if (n < 0) break; bb.append(cb, 0, n); rem -= n; } }\n");
        s.append("            PxMap req = new PxMap(); req.put(\"method\", meth); req.put(\"path\", path); req.put(\"rawPath\", rawP); req.put(\"query\", q); req.put(\"headers\", hdr); req.put(\"body\", bb.toString()); req.put(\"ip\", sk.getInetAddress() != null ? sk.getInetAddress().getHostAddress() : \"\");\n");
        s.append("            Object res = fireDirect(handler, req); int st = 200; String ct = \"text/plain; charset=UTF-8\", rb;\n");
        s.append("            if (res instanceof Map && (((Map<?, ?>) res).containsKey(\"status\") || ((Map<?, ?>) res).containsKey(\"body\"))) {\n");
        s.append("                Map<?, ?> rm = (Map<?, ?>) res; if (rm.containsKey(\"status\")) st = toInt(rm.get(\"status\")); if (rm.containsKey(\"type\")) ct = toStr(rm.get(\"type\"));\n");
        s.append("                Object b0 = rm.get(\"body\"); if (b0 instanceof Map || b0 instanceof List) { rb = jsonStringify(b0); if (!rm.containsKey(\"type\")) ct = \"application/json; charset=UTF-8\"; } else { rb = toStr(b0); if (!rm.containsKey(\"type\") && rb.trim().startsWith(\"<\")) ct = \"text/html; charset=UTF-8\"; }\n");
        s.append("            } else if (res instanceof Map || res instanceof List) { rb = jsonStringify(res); ct = \"application/json; charset=UTF-8\"; }\n");
        s.append("            else { rb = toStr(res); if (rb.trim().startsWith(\"<\")) ct = \"text/html; charset=UTF-8\"; }\n");
        s.append("            byte[] ob = rb.getBytes(\"UTF-8\"); String hd = \"HTTP/1.1 \" + st + \" OK\\r\\nContent-Type: \" + ct + \"\\r\\nContent-Length: \" + ob.length + \"\\r\\nAccess-Control-Allow-Origin: *\\r\\nConnection: close\\r\\n\\r\\n\";\n");
        s.append("            OutputStream os = sk.getOutputStream(); os.write(hd.getBytes(\"UTF-8\")); os.write(ob); os.flush();\n");
        s.append("        } catch (Throwable ignored) {} finally { try { sk.close(); } catch (Throwable ignored) {} }\n    }\n");
        s.append("    private synchronized void stopHttpSrv() { httpSrvOn = false; httpSrvPort = 0; ServerSocket s0 = httpSrv; httpSrv = null; if (s0 != null) try { s0.close(); } catch (Throwable ignored) {} }\n");
        s.append("    private String localIp() { try { Enumeration<NetworkInterface> ns = NetworkInterface.getNetworkInterfaces(); while (ns != null && ns.hasMoreElements()) { NetworkInterface ni = ns.nextElement(); if (!ni.isUp() || ni.isLoopback()) continue; Enumeration<InetAddress> as = ni.getInetAddresses(); while (as.hasMoreElements()) { InetAddress a = as.nextElement(); if (a instanceof Inet4Address && !a.isLoopbackAddress()) return a.getHostAddress(); } } } catch (Throwable ignored) {} return \"127.0.0.1\"; }\n");
        s.append("    private Object modRegex(String m, Object[] a) {\n");
        s.append("        if (a.length < 2) return null; String tx = toStr(a[0]), pt = toStr(a[1]);\n");
        s.append("        try { if (\"match\".equals(m)) return Boolean.valueOf(Pattern.compile(pt).matcher(tx).find());\n");
        s.append("            if (\"exact\".equals(m)) return Boolean.valueOf(Pattern.compile(pt).matcher(tx).matches());\n");
        s.append("            if (\"find\".equals(m)) { Matcher mt = Pattern.compile(pt).matcher(tx); return mt.find() ? mt.group() : \"\"; }\n");
        s.append("            if (\"findAll\".equals(m)) { PxList o = new PxList(); Matcher mt = Pattern.compile(pt).matcher(tx); while (mt.find()) o.add(mt.group()); return o; }\n");
        s.append("            if (\"groups\".equals(m)) { PxList o = new PxList(); Matcher mt = Pattern.compile(pt).matcher(tx); if (mt.find()) for (int i = 1; i <= mt.groupCount(); i++) o.add(mt.group(i)); return o; }\n");
        s.append("            if (\"replace\".equals(m) && a.length >= 3) return Pattern.compile(pt).matcher(tx).replaceAll(toStr(a[2]));\n");
        s.append("            if (\"split\".equals(m)) { PxList o = new PxList(); for (String p : Pattern.compile(pt).split(tx, -1)) o.add(p); return o; }\n");
        s.append("        } catch (Throwable t) { return (\"match\".equals(m) || \"exact\".equals(m)) ? Boolean.FALSE : null; } return null;\n    }\n");
        s.append("    private Object modDt(String m, Object[] a) {\n");
        s.append("        if (\"now\".equals(m)) return Long.valueOf(System.currentTimeMillis());\n");
        s.append("        if (\"format\".equals(m)) { long ms = a.length >= 2 ? toLong(a[0]) : System.currentTimeMillis(); String f = a.length >= 2 ? toStr(a[1]) : (a.length == 1 ? toStr(a[0]) : \"yyyy-MM-dd HH:mm:ss\"); try { return new SimpleDateFormat(f, Locale.US).format(new Date(ms)); } catch (Throwable t) { return \"\"; } }\n");
        s.append("        if (\"parse\".equals(m) && a.length >= 2) { try { Date d = new SimpleDateFormat(toStr(a[1]), Locale.US).parse(toStr(a[0])); return Long.valueOf(d != null ? d.getTime() : 0L); } catch (Throwable t) { return Long.valueOf(0L); } }\n");
        s.append("        if (\"iso\".equals(m)) return new SimpleDateFormat(\"yyyy-MM-dd'T'HH:mm:ss\", Locale.US).format(new Date(a.length > 0 ? toLong(a[0]) : System.currentTimeMillis()));\n");
        s.append("        if (\"addDays\".equals(m) && a.length >= 2) return Long.valueOf(toLong(a[0]) + toLong(a[1]) * 86400000L);\n");
        s.append("        Calendar c = Calendar.getInstance(); c.setTimeInMillis(a.length > 0 ? toLong(a[0]) : System.currentTimeMillis());\n");
        s.append("        if (\"year\".equals(m)) return Long.valueOf(c.get(Calendar.YEAR)); if (\"month\".equals(m)) return Long.valueOf(c.get(Calendar.MONTH) + 1); if (\"day\".equals(m)) return Long.valueOf(c.get(Calendar.DAY_OF_MONTH));\n");
        s.append("        if (\"weekday\".equals(m)) return Long.valueOf(c.get(Calendar.DAY_OF_WEEK)); if (\"hour\".equals(m)) return Long.valueOf(c.get(Calendar.HOUR_OF_DAY)); if (\"minute\".equals(m)) return Long.valueOf(c.get(Calendar.MINUTE)); if (\"second\".equals(m)) return Long.valueOf(c.get(Calendar.SECOND));\n");
        s.append("        return null;\n    }\n");
        s.append("    private Object modNav(String m, Object[] a) {\n");
        s.append("        if ((\"go\".equals(m) || \"jao\".equals(m)) && a.length >= 1) { navigate(toStr(a[0]), a.length >= 2 ? a[1] : null); return Boolean.TRUE; }\n");
        s.append("        if (\"back\".equals(m)) return Boolean.valueOf(goBack());\n");
        s.append("        if (\"arg\".equals(m)) return curNavArg;\n");
        s.append("        if (\"current\".equals(m)) return curScreen;\n");
        s.append("        if (\"canBack\".equals(m)) return Boolean.valueOf(!navStack.isEmpty());\n");
        s.append("        return null;\n    }\n");
        s.append("    private Object modAndroid(String m, Object[] a) {\n");
        s.append("        if (\"context\".equals(m) || \"ctx\".equals(m) || \"activity\".equals(m) || \"act\".equals(m)) return activity;\n");
        s.append("        if (\"view\".equals(m) && a.length >= 1) return widgetsById.get(toStr(a[0]));\n");
        s.append("        if (\"animate\".equals(m) && a.length >= 4) { final View v = widgetsById.get(toStr(a[0])); if (v == null) return Boolean.FALSE; final String pr = toStr(a[1]); final float vl = (float) toDouble(a[2]); final long dr = toLong(a[3]); MAIN.post(new Runnable() { @Override public void run() { if (\"alpha\".equals(pr) || \"dhundhla\".equals(pr)) v.animate().alpha(vl).setDuration(dr).start(); else if (\"scale\".equals(pr) || \"aakar\".equals(pr)) v.animate().scaleX(vl).scaleY(vl).setDuration(dr).start(); else if (\"moveX\".equals(pr) || \"khiskaX\".equals(pr)) v.animate().translationX(vl).setDuration(dr).start(); else if (\"moveY\".equals(pr) || \"khiskaY\".equals(pr)) v.animate().translationY(vl).setDuration(dr).start(); else if (\"rotate\".equals(pr) || \"ghuma\".equals(pr)) v.animate().rotation(vl).setDuration(dr).start(); } }); return Boolean.TRUE; }\n");
        s.append("        if ((\"new\".equals(m) || \"create\".equals(m)) && a.length >= 1) return javaNew(toStr(a[0]), slice(a, 1));\n");
        s.append("        if (\"static\".equals(m) && a.length >= 2) return javaStatic(toStr(a[0]), toStr(a[1]), slice(a, 2));\n");
        s.append("        if (\"field\".equals(m) && a.length >= 2) return javaStaticField(toStr(a[0]), toStr(a[1]));\n");
        s.append("        if (\"call\".equals(m) && a.length >= 2) return javaCall(a[0], toStr(a[1]), slice(a, 2));\n");
        s.append("        if (\"get\".equals(m) && a.length >= 2) return getProp(a[0], toStr(a[1]));\n");
        s.append("        if (\"set\".equals(m) && a.length >= 3) { setProp(a[0], toStr(a[1]), a[2]); return Boolean.TRUE; }\n");
        s.append("        if (\"onClick\".equals(m) && a.length >= 2 && a[0] instanceof View) {\n");
        s.append("            final View vw = (View) a[0]; final Object fn = a[1]; final Object py = a.length >= 3 ? a[2] : null;\n");
        s.append("            runUiSync(new ObjTask() { @Override public Object run() { vw.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { runAsync(fn, py); } }); return Boolean.TRUE; } }); return Boolean.TRUE;\n        }\n");
        s.append("        if (\"addView\".equals(m) && a.length >= 2 && a[0] instanceof ViewGroup && a[1] instanceof View) {\n");
        s.append("            final ViewGroup p = (ViewGroup) a[0]; final View c = (View) a[1];\n");
        s.append("            runUiSync(new ObjTask() { @Override public Object run() { p.addView(c); return Boolean.TRUE; } }); return Boolean.TRUE;\n        }\n");
        s.append("        if (\"ui\".equals(m) && a.length >= 1) { final Object fn = a[0]; final Object py = a.length >= 2 ? a[1] : null; MAIN.post(new Runnable() { @Override public void run() { fireDirect(fn, py); } }); return Boolean.TRUE; }\n");
        s.append("        if (\"loadDex\".equals(m) && a.length >= 1) return Boolean.valueOf(loadExtDex(resFile(toStr(a[0]))));\n");
        s.append("        if (\"loadClass\".equals(m) && a.length >= 1) { try { return resCls(toStr(a[0])); } catch (Throwable t) { return null; } }\n");
        s.append("        if ((\"proxy\".equals(m) || \"impl\".equals(m)) && a.length >= 2) { try { final Class<?> ic = resCls(toStr(a[0])); final Object fn = a[1]; return java.lang.reflect.Proxy.newProxyInstance(ic.getClassLoader(), new Class<?>[] { ic }, new InvocationHandler() { @Override public Object invoke(Object px, Method md, Object[] ma) { PxMap ev = new PxMap(); ev.put(\"method\", md.getName()); PxList al = new PxList(); if (ma != null) Collections.addAll(al, ma); ev.put(\"args\", al); Object r = fireDirect(fn, ev); Class<?> rt = md.getReturnType(); if (rt == void.class) return null; Object cv = coerceOne(rt, r); return cv != NO_MATCH ? cv : (rt == boolean.class ? Boolean.FALSE : rt == int.class ? Integer.valueOf(0) : rt == long.class ? Long.valueOf(0L) : null); } }); } catch (Throwable t) { return null; } }\n");
        s.append("        return null;\n    }\n");
        s.append("    private static Object[] slice(Object[] a, int st) { int n = Math.max(0, a.length - st); Object[] o = new Object[n]; System.arraycopy(a, st, o, 0, n); return o; }\n");
        s.append("    private boolean loadExtDex(File f) { if (f == null || !f.isFile()) return false; try { File opt = new File(activity.getCacheDir(), \"px_dex_opt\"); if (!opt.exists()) opt.mkdirs(); synchronized (extraDexLoaders) { ClassLoader par = extraDexLoaders.isEmpty() ? activity.getClassLoader() : extraDexLoaders.get(extraDexLoaders.size() - 1); extraDexLoaders.add(new dalvik.system.DexClassLoader(f.getAbsolutePath(), opt.getAbsolutePath(), null, par)); } return true; } catch (Throwable t) { return false; } }\n");
        s.append("    private static Class<?> resCls(String n) throws ClassNotFoundException {\n");
        s.append("        synchronized (extraDexLoaders) { for (int i = extraDexLoaders.size() - 1; i >= 0; i--) try { return extraDexLoaders.get(i).loadClass(n); } catch (Throwable ignored) {} }\n");
        s.append("        if (n.indexOf('.') < 0) { String[] ps = { \"android.widget.\", \"android.view.\", \"android.app.\", \"android.graphics.\", \"android.content.\", \"java.lang.\", \"java.util.\" }; for (String p : ps) try { return Class.forName(p + n); } catch (ClassNotFoundException ignored) {} }\n");
        s.append("        return Class.forName(n);\n    }\n");
        s.append("    private static Object javaNew(String cls, final Object[] args) {\n");
        s.append("        try { final Class<?> c = resCls(cls); boolean ui = View.class.isAssignableFrom(c) || Dialog.class.isAssignableFrom(c) || AlertDialog.Builder.class.isAssignableFrom(c) || PopupWindow.class.isAssignableFrom(c) || Toast.class.isAssignableFrom(c);\n");
        s.append("            ObjTask t = new ObjTask() { @Override public Object run() { try { for (Constructor<?> k : c.getConstructors()) { Object[] cv = coerce(k.getParameterTypes(), args); if (cv != null) { k.setAccessible(true); return k.newInstance(cv); } } throw new NoSuchMethodException(c.getName()); } catch (Throwable e) { throw new RuntimeException(rootMsg(e)); } } };\n");
        s.append("            return (ui && Looper.myLooper() != Looper.getMainLooper()) ? runUiSync(t) : t.run(); } catch (Throwable e) { throw new RuntimeException(rootMsg(e)); }\n    }\n");
        s.append("    private static Object javaStatic(String cls, String m, Object[] args) { try { return invokeDir(resCls(cls), null, m, args); } catch (Throwable e) { throw new RuntimeException(rootMsg(e)); } }\n");
        s.append("    private static Object javaStaticField(String cls, String f) { try { Field fd = resCls(cls).getField(f); fd.setAccessible(true); Object v = fd.get(null); return v instanceof Integer ? Long.valueOf(((Integer) v).longValue()) : v; } catch (Throwable e) { return null; } }\n");
        s.append("    private static Object javaCall(final Object target, final String m, final Object[] args) {\n");
        s.append("        if (target == null) return null;\n");
        s.append("        boolean ui = target instanceof View || target instanceof Dialog || target instanceof Window || target instanceof AlertDialog.Builder || target instanceof PopupWindow || target instanceof Toast;\n");
        s.append("        ObjTask t = new ObjTask() { @Override public Object run() { return invokeDir(target.getClass(), target, m, args); } };\n");
        s.append("        return (ui && Looper.myLooper() != Looper.getMainLooper()) ? runUiSync(t) : t.run();\n    }\n");
        s.append("    private static Object invokeDir(Class<?> c, Object t, String m, Object[] args) {\n");
        s.append("        try { for (Method md : c.getMethods()) { if (!md.getName().equals(m)) continue; Object[] cv = coerce(md.getParameterTypes(), args); if (cv != null) { md.setAccessible(true); Object r = md.invoke(t, cv); if (r instanceof Integer || r instanceof Short || r instanceof Byte) return Long.valueOf(((Number) r).longValue()); if (r instanceof Float) return Double.valueOf(((Float) r).doubleValue()); return r; } }\n");
        s.append("            throw new NoSuchMethodException(c.getSimpleName() + \".\" + m); } catch (Throwable e) { throw new RuntimeException(rootMsg(e)); }\n    }\n");
        s.append("    private static Object[] coerce(Class<?>[] pt, Object[] a) { if (pt.length != a.length) return null; Object[] o = new Object[pt.length]; for (int i = 0; i < pt.length; i++) { Object v = coerceOne(pt[i], a[i]); if (v == NO_MATCH) return null; o[i] = v; } return o; }\n");
        s.append("    private static Object coerceOne(Class<?> t, Object v) {\n");
        s.append("        if (v == null) return t.isPrimitive() ? NO_MATCH : null; if (t.isInstance(v)) return v; if (t == CharSequence.class && v instanceof String) return v; if (t == String.class) return toStr(v);\n");
        s.append("        if ((t == int.class || t == Integer.class) && v instanceof Number) return Integer.valueOf(((Number) v).intValue());\n");
        s.append("        if ((t == long.class || t == Long.class) && v instanceof Number) return Long.valueOf(((Number) v).longValue());\n");
        s.append("        if ((t == float.class || t == Float.class) && v instanceof Number) return Float.valueOf(((Number) v).floatValue());\n");
        s.append("        if ((t == double.class || t == Double.class) && v instanceof Number) return Double.valueOf(((Number) v).doubleValue());\n");
        s.append("        if ((t == boolean.class || t == Boolean.class) && v instanceof Boolean) return v;\n");
        s.append("        return NO_MATCH;\n    }\n");
        s.append("    private static Object runUiSync(final ObjTask task) {\n");
        s.append("        if (Looper.myLooper() == Looper.getMainLooper()) return task.run();\n");
        s.append("        final AtomicReference<Object> o = new AtomicReference<Object>(); final AtomicReference<Throwable> er = new AtomicReference<Throwable>(); final CountDownLatch l = new CountDownLatch(1);\n");
        s.append("        MAIN.post(new Runnable() { @Override public void run() { try { o.set(task.run()); } catch (Throwable t) { er.set(t); } finally { l.countDown(); } } });\n");
        s.append("        try { l.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }\n");
        s.append("        if (er.get() != null) throw new RuntimeException(rootMsg(er.get()));\n");
        s.append("        return o.get();\n    }\n");
    }
    private static void appendRtLang(StringBuilder s) {
        s.append("    public Object getProp(Object obj, String p) {\n");
        s.append("        if (obj instanceof PxObj) return ((PxObj) obj).fields.get(p);\n");
        s.append("        if (obj instanceof PxList) { PxList l = (PxList) obj; if (\"len\".equals(p) || \"size\".equals(p) || \"lambai\".equals(p) || \"ginti\".equals(p)) return Long.valueOf(l.size()); if (\"empty\".equals(p) || \"khali\".equals(p)) return Boolean.valueOf(l.isEmpty()); if (\"first\".equals(p) || \"pehla\".equals(p)) return l.isEmpty() ? null : l.get(0); if (\"last\".equals(p) || \"aakhiri\".equals(p)) return l.isEmpty() ? null : l.get(l.size() - 1); }\n");
        s.append("        if (obj instanceof PxMap) { PxMap mp = (PxMap) obj; if (mp.containsKey(p)) return mp.get(p); if (\"len\".equals(p) || \"size\".equals(p) || \"lambai\".equals(p) || \"ginti\".equals(p)) return Long.valueOf(mp.size()); if (\"empty\".equals(p) || \"khali\".equals(p)) return Boolean.valueOf(mp.isEmpty()); return null; }\n");
        s.append("        if (obj instanceof PxBytes && (\"len\".equals(p) || \"lambai\".equals(p))) return Long.valueOf(((PxBytes) obj).data.length);\n");
        s.append("        if (obj instanceof String) { String st = (String) obj; if (\"len\".equals(p) || \"size\".equals(p) || \"lambai\".equals(p)) return Long.valueOf(st.length()); if (\"empty\".equals(p) || \"khali\".equals(p)) return Boolean.valueOf(st.isEmpty()); }\n");
        s.append("        if (obj != null) try { Field f = obj.getClass().getField(p); f.setAccessible(true); Object v = f.get(obj); return v instanceof Integer ? Long.valueOf(((Integer) v).longValue()) : v; } catch (Throwable ignored) {}\n");
        s.append("        return null;\n    }\n");
        s.append("    public static Object execIfFn(Object v) { return (v instanceof PxFn) ? ((PxFn) v).call() : v; }\n");
        s.append("    public void setProp(Object obj, String p, Object val) {\n");
        s.append("        if (obj instanceof PxObj) { ((PxObj) obj).fields.put(p, val); notifyCol(obj); return; }\n");
        s.append("        if (obj instanceof PxMap) { ((PxMap) obj).put(p, val); notifyCol(obj); return; }\n");
        s.append("        if (obj != null) try { Field f = obj.getClass().getField(p); f.setAccessible(true); Object cv = coerceOne(f.getType(), val); if (cv != NO_MATCH) f.set(obj, cv); } catch (Throwable ignored) {}\n    }\n");
        s.append("    public void setIndex(Object obj, Object key, Object val) {\n");
        s.append("        if (obj instanceof PxList) { PxList l = (PxList) obj; int i = toInt(key); if (i < 0) i += l.size(); if (i >= 0 && i < l.size()) l.set(i, val); else if (i == l.size()) l.add(val); notifyCol(obj); }\n");
        s.append("        else if (obj instanceof PxMap) { ((PxMap) obj).put(toStr(key), val); notifyCol(obj); }\n");
        s.append("        else if (obj instanceof PxBytes) ((PxBytes) obj).set(toLong(key), toLong(val));\n    }\n");
        s.append("    public Object callMethod(Object target, String m, Object... a) {\n");
        s.append("        if (target == null) return null;\n");
        s.append("        if (target instanceof PxSuperRef) return dispatcher.callSuperMethod((PxSuperRef) target, m, a);\n");
        s.append("        if (target instanceof PxObj) { Object fv = ((PxObj) target).fields.get(m); if (fv instanceof PxFn) return ((PxFn) fv).call(a); return dispatcher.callObjMethod((PxObj) target, m, a); }\n");
        s.append("        if (target instanceof PxList) {\n");
        s.append("            if (\"jodo\".equals(m)) m = \"add\"; else if (\"nikalo\".equals(m)) m = \"pop\"; else if (\"lo\".equals(m)) m = \"get\"; else if (\"rakho\".equals(m)) m = \"set\"; else if (\"hatao\".equals(m)) m = \"remove\"; else if (\"saaf\".equals(m)) m = \"clear\"; else if (\"lambai\".equals(m)) m = \"len\"; else if (\"milao\".equals(m)) m = \"join\"; else if (\"kram\".equals(m)) m = \"sort\"; else if (\"ulto\".equals(m)) m = \"reverse\";\n");
        s.append("            PxList l = (PxList) target;\n");
        s.append("            if (\"map\".equals(m) && a.length > 0 && a[0] instanceof PxFn) { PxFn f = (PxFn) a[0]; PxList o = new PxList(l.size()); for (int i = 0; i < l.size(); i++) o.add(f.call(l.get(i), Long.valueOf(i))); return o; }\n");
        s.append("            if (\"filter\".equals(m) && a.length > 0 && a[0] instanceof PxFn) { PxFn f = (PxFn) a[0]; PxList o = new PxList(); for (int i = 0; i < l.size(); i++) if (toBool(f.call(l.get(i), Long.valueOf(i)))) o.add(l.get(i)); return o; }\n");
        s.append("            if (\"reduce\".equals(m) && a.length > 0) { PxFn f = (a.length >= 2 && a[1] instanceof PxFn) ? (PxFn) a[1] : (a[0] instanceof PxFn ? (PxFn) a[0] : null); if (f == null) return null; int st = a.length >= 2 ? 0 : 1; Object ac = a.length >= 2 ? a[0] : (l.isEmpty() ? null : l.get(0)); for (int i = st; i < l.size(); i++) ac = f.call(ac, l.get(i), Long.valueOf(i)); return ac; }\n");
        s.append("            if (\"find\".equals(m) && a.length > 0 && a[0] instanceof PxFn) { PxFn f = (PxFn) a[0]; for (int i = 0; i < l.size(); i++) if (toBool(f.call(l.get(i), Long.valueOf(i)))) return l.get(i); return null; }\n");
        s.append("            if (\"any\".equals(m) && a.length > 0 && a[0] instanceof PxFn) { PxFn f = (PxFn) a[0]; for (int i = 0; i < l.size(); i++) if (toBool(f.call(l.get(i), Long.valueOf(i)))) return Boolean.TRUE; return Boolean.FALSE; }\n");
        s.append("            if (\"all\".equals(m) && a.length > 0 && a[0] instanceof PxFn) { PxFn f = (PxFn) a[0]; for (int i = 0; i < l.size(); i++) if (!toBool(f.call(l.get(i), Long.valueOf(i)))) return Boolean.FALSE; return Boolean.TRUE; }\n");
        s.append("            if (\"forEach\".equals(m) && a.length > 0 && a[0] instanceof PxFn) { PxFn f = (PxFn) a[0]; for (int i = 0; i < l.size(); i++) f.call(l.get(i), Long.valueOf(i)); return null; }\n");
        s.append("            if (\"sortBy\".equals(m) && a.length > 0 && a[0] instanceof PxFn) { final PxFn f = (PxFn) a[0]; Collections.sort(l, new Comparator<Object>() { @Override public int compare(Object x, Object y) { Object kx = f.call(x), ky = f.call(y); if (kx instanceof Number && ky instanceof Number) return Double.compare(((Number) kx).doubleValue(), ((Number) ky).doubleValue()); return toStr(kx).compareTo(toStr(ky)); } }); notifyCol(l); return l; }\n");
        s.append("            if (\"add\".equals(m) || \"push\".equals(m)) { if (a.length > 0) l.add(a[0]); notifyCol(l); return Boolean.TRUE; }\n");
        s.append("            if (\"pop\".equals(m)) { Object r = l.isEmpty() ? null : l.remove(l.size() - 1); notifyCol(l); return r; }\n");
        s.append("            if (\"get\".equals(m)) { int i = a.length > 0 ? toInt(a[0]) : 0; if (i < 0) i += l.size(); return (i >= 0 && i < l.size()) ? l.get(i) : null; }\n");
        s.append("            if (\"set\".equals(m) && a.length >= 2) { int i = toInt(a[0]); if (i < 0) i += l.size(); if (i >= 0 && i < l.size()) { l.set(i, a[1]); notifyCol(l); return Boolean.TRUE; } return Boolean.FALSE; }\n");
        s.append("            if (\"removeAt\".equals(m) && a.length >= 1) { int i = toInt(a[0]); Object r = (i >= 0 && i < l.size()) ? l.remove(i) : null; notifyCol(l); return r; }\n");
        s.append("            if (\"remove\".equals(m) && a.length >= 1) { boolean r = l.remove(a[0]); notifyCol(l); return Boolean.valueOf(r); }\n");
        s.append("            if (\"contains\".equals(m) && a.length >= 1) return Boolean.valueOf(l.contains(a[0]));\n");
        s.append("            if (\"clear\".equals(m)) { l.clear(); notifyCol(l); return Boolean.TRUE; }\n");
        s.append("            if (\"len\".equals(m) || \"size\".equals(m)) return Long.valueOf(l.size());\n");
        s.append("            if (\"slice\".equals(m) && a.length >= 2) { int st = Math.max(0, Math.min(l.size(), toInt(a[0]))), en = Math.max(st, Math.min(l.size(), toInt(a[1]))); PxList o = new PxList(en - st); for (int i = st; i < en; i++) o.add(l.get(i)); return o; }\n");
        s.append("            if (\"join\".equals(m)) { String sep = a.length > 0 ? toStr(a[0]) : \", \"; StringBuilder sb = new StringBuilder(); for (int i = 0; i < l.size(); i++) { if (i > 0) sb.append(sep); sb.append(toStr(l.get(i))); } return sb.toString(); }\n");
        s.append("            if (\"sort\".equals(m)) { Collections.sort(l, new Comparator<Object>() { @Override public int compare(Object x, Object y) { if (x instanceof Number && y instanceof Number) return Double.compare(((Number) x).doubleValue(), ((Number) y).doubleValue()); return toStr(x).compareTo(toStr(y)); } }); notifyCol(l); return l; }\n");
        s.append("            if (\"reverse\".equals(m)) { Collections.reverse(l); notifyCol(l); return l; }\n");
        s.append("            return null;\n        }\n");
        s.append("        if (target instanceof PxMap) {\n");
        s.append("            if (\"lo\".equals(m)) m = \"get\"; else if (\"rakho\".equals(m)) m = \"set\"; else if (\"hai\".equals(m)) m = \"has\"; else if (\"hatao\".equals(m)) m = \"remove\"; else if (\"kunji\".equals(m)) m = \"keys\"; else if (\"maan\".equals(m)) m = \"values\"; else if (\"lambai\".equals(m)) m = \"len\"; else if (\"saaf\".equals(m)) m = \"clear\";\n");
        s.append("            PxMap mp = (PxMap) target;\n");
        s.append("            Object mv = mp.get(m); if (mv instanceof PxFn) return ((PxFn) mv).call(a);\n");
        s.append("            if (\"get\".equals(m) && a.length >= 1) { String k = toStr(a[0]); return mp.containsKey(k) ? mp.get(k) : (a.length >= 2 ? a[1] : null); }\n");
        s.append("            if (\"set\".equals(m) && a.length >= 2) { mp.put(toStr(a[0]), a[1]); notifyCol(mp); return Boolean.TRUE; }\n");
        s.append("            if (\"has\".equals(m) && a.length >= 1) return Boolean.valueOf(mp.containsKey(toStr(a[0])));\n");
        s.append("            if (\"remove\".equals(m) && a.length >= 1) { Object r = mp.remove(toStr(a[0])); notifyCol(mp); return r; }\n");
        s.append("            if (\"keys\".equals(m)) { PxList ks = new PxList(mp.size()); ks.addAll(mp.keySet()); return ks; }\n");
        s.append("            if (\"values\".equals(m)) { PxList vs = new PxList(mp.size()); vs.addAll(mp.values()); return vs; }\n");
        s.append("            if (\"len\".equals(m) || \"size\".equals(m)) return Long.valueOf(mp.size());\n");
        s.append("            if (\"clear\".equals(m)) { mp.clear(); notifyCol(mp); return Boolean.TRUE; }\n");
        s.append("            return null;\n        }\n");
        s.append("        if (target instanceof String) { Object[] sa = new Object[a.length + 1]; sa[0] = target; System.arraycopy(a, 0, sa, 1, a.length); return builtin(m, sa); }\n");
        s.append("        if (target instanceof PxBytes) { PxBytes b = (PxBytes) target; if (\"len\".equals(m)) return Long.valueOf(b.data.length); if (\"get\".equals(m) && a.length > 0) return Long.valueOf(b.get(toLong(a[0]))); if (\"set\".equals(m) && a.length >= 2) return Boolean.valueOf(b.set(toLong(a[0]), toLong(a[1]))); if (\"toText\".equals(m)) { try { return new String(b.data, \"UTF-8\"); } catch (Throwable t) { return \"\"; } } if (\"toHex\".equals(m)) { char[] h = \"0123456789abcdef\".toCharArray(), o = new char[b.data.length * 2]; for (int i = 0; i < b.data.length; i++) { int v = b.data[i] & 0xFF; o[i * 2] = h[v >>> 4]; o[i * 2 + 1] = h[v & 0x0F]; } return new String(o); } return null; }\n");
        s.append("        return javaCall(target, m, a);\n    }\n");
        s.append("    public static Object builtin(String n, Object... a) {\n");
        s.append("        if (\"ank\".equals(n)) n = \"toNum\"; else if (\"dashamlav\".equals(n)) n = \"toDec\"; else if (\"shabd\".equals(n)) n = \"toText\"; else if (\"lambai\".equals(n) || \"ginti\".equals(n)) n = \"len\"; else if (\"bada\".equals(n)) n = \"upper\"; else if (\"chhota\".equals(n)) n = \"lower\"; else if (\"saaf\".equals(n)) n = \"trim\"; else if (\"shaamil\".equals(n)) n = \"contains\"; else if (\"badlo\".equals(n)) n = \"replace\"; else if (\"tukde\".equals(n)) n = \"split\"; else if (\"kunji\".equals(n)) n = \"keys\"; else if (\"maan\".equals(n)) n = \"values\"; else if (\"seema\".equals(n)) n = \"range\"; else if (\"prakar\".equals(n)) n = \"type\"; else if (\"vargmool\".equals(n)) n = \"sqrt\"; else if (\"andaza\".equals(n)) n = \"random\";\n");
        s.append("        if (\"ord\".equals(n)) { String t = a.length > 0 ? toStr(a[0]) : \"\"; return Long.valueOf(t.isEmpty() ? 0L : (long) t.charAt(0)); }\n");
        s.append("        if (\"chr\".equals(n)) return String.valueOf((char) (a.length > 0 ? toInt(a[0]) : 0));\n");
        s.append("        if (\"bytes\".equals(n) && a.length > 0) { if (a[0] instanceof String) { try { return new PxBytes(((String) a[0]).getBytes(\"UTF-8\")); } catch (Throwable t) { return new PxBytes(0); } } return new PxBytes((int) Math.min(1048576L, Math.max(0L, toLong(a[0])))); }\n");
        s.append("        if (\"len\".equals(n)) { if (a.length == 0 || a[0] == null) return Long.valueOf(0L); Object v = a[0]; if (v instanceof List) return Long.valueOf(((List<?>) v).size()); if (v instanceof Map) return Long.valueOf(((Map<?, ?>) v).size()); if (v instanceof PxBytes) return Long.valueOf(((PxBytes) v).data.length); return Long.valueOf(toStr(v).length()); }\n");
        s.append("        if (\"trim\".equals(n)) return a.length == 0 ? \"\" : toStr(a[0]).trim();\n");
        s.append("        if (\"lower\".equals(n)) return a.length == 0 ? \"\" : toStr(a[0]).toLowerCase(Locale.US);\n");
        s.append("        if (\"upper\".equals(n)) return a.length == 0 ? \"\" : toStr(a[0]).toUpperCase(Locale.US);\n");
        s.append("        if (\"contains\".equals(n) && a.length >= 2) { if (a[0] instanceof List) return Boolean.valueOf(((List<?>) a[0]).contains(a[1])); if (a[0] instanceof Map) return Boolean.valueOf(((Map<?, ?>) a[0]).containsKey(toStr(a[1]))); return Boolean.valueOf(toStr(a[0]).contains(toStr(a[1]))); }\n");
        s.append("        if (\"startsWith\".equals(n) && a.length >= 2) return Boolean.valueOf(toStr(a[0]).startsWith(toStr(a[1])));\n");
        s.append("        if (\"endsWith\".equals(n) && a.length >= 2) return Boolean.valueOf(toStr(a[0]).endsWith(toStr(a[1])));\n");
        s.append("        if (\"replace\".equals(n) && a.length >= 3) return toStr(a[0]).replace(toStr(a[1]), toStr(a[2]));\n");
        s.append("        if (\"indexOf\".equals(n) && a.length >= 2) return Long.valueOf(toStr(a[0]).indexOf(toStr(a[1])));\n");
        s.append("        if (\"substr\".equals(n) && a.length >= 2) { String t = toStr(a[0]); int st = Math.max(0, Math.min(t.length(), toInt(a[1]))); int en = a.length >= 3 ? Math.max(st, Math.min(t.length(), toInt(a[2]))) : t.length(); return t.substring(st, en); }\n");
        s.append("        if (\"split\".equals(n) && a.length >= 1) { String t = toStr(a[0]), sp = a.length >= 2 ? toStr(a[1]) : \" \"; PxList o = new PxList(); if (sp.isEmpty()) { for (int i = 0; i < t.length(); i++) o.add(String.valueOf(t.charAt(i))); return o; } int st = 0, idx; while ((idx = t.indexOf(sp, st)) != -1) { o.add(t.substring(st, idx)); st = idx + sp.length(); } o.add(t.substring(st)); return o; }\n");
        s.append("        if (\"toNum\".equals(n)) return Long.valueOf(a.length > 0 ? toLong(a[0]) : 0L);\n");
        s.append("        if (\"toDec\".equals(n)) return Double.valueOf(a.length > 0 ? toDouble(a[0]) : 0.0);\n");
        s.append("        if (\"toText\".equals(n)) return a.length > 0 ? toStr(a[0]) : \"\";\n");
        s.append("        if (\"toFlag\".equals(n)) return Boolean.valueOf(a.length > 0 && toBool(a[0]));\n");
        s.append("        if (\"abs\".equals(n)) return a.length == 0 ? Long.valueOf(0L) : (a[0] instanceof Double ? (Object) Double.valueOf(Math.abs(toDouble(a[0]))) : Long.valueOf(Math.abs(toLong(a[0]))));\n");
        s.append("        if (\"sqrt\".equals(n)) return Double.valueOf(Math.sqrt(Math.max(0.0, a.length > 0 ? toDouble(a[0]) : 0.0)));\n");
        s.append("        if (\"pow\".equals(n)) return Double.valueOf(Math.pow(a.length > 0 ? toDouble(a[0]) : 0.0, a.length >= 2 ? toDouble(a[1]) : 1.0));\n");
        s.append("        if (\"min\".equals(n)) return Long.valueOf(Math.min(a.length > 0 ? toLong(a[0]) : 0L, a.length >= 2 ? toLong(a[1]) : 0L));\n");
        s.append("        if (\"max\".equals(n)) return Long.valueOf(Math.max(a.length > 0 ? toLong(a[0]) : 0L, a.length >= 2 ? toLong(a[1]) : 0L));\n");
        s.append("        if (\"round\".equals(n)) return Long.valueOf(Math.round(a.length > 0 ? toDouble(a[0]) : 0.0));\n");
        s.append("        if (\"floor\".equals(n)) return Long.valueOf((long) Math.floor(a.length > 0 ? toDouble(a[0]) : 0.0));\n");
        s.append("        if (\"ceil\".equals(n)) return Long.valueOf((long) Math.ceil(a.length > 0 ? toDouble(a[0]) : 0.0));\n");
        s.append("        if (\"sin\".equals(n)) return Double.valueOf(Math.sin(a.length > 0 ? toDouble(a[0]) : 0.0));\n");
        s.append("        if (\"cos\".equals(n)) return Double.valueOf(Math.cos(a.length > 0 ? toDouble(a[0]) : 0.0));\n");
        s.append("        if (\"tan\".equals(n)) return Double.valueOf(Math.tan(a.length > 0 ? toDouble(a[0]) : 0.0));\n");
        s.append("        if (\"atan2\".equals(n)) return Double.valueOf(Math.atan2(a.length > 0 ? toDouble(a[0]) : 0.0, a.length >= 2 ? toDouble(a[1]) : 0.0));\n");
        s.append("        if (\"log\".equals(n)) return Double.valueOf(Math.log(Math.max(1e-12, a.length > 0 ? toDouble(a[0]) : 1.0)));\n");
        s.append("        if (\"exp\".equals(n)) return Double.valueOf(Math.exp(a.length > 0 ? toDouble(a[0]) : 0.0));\n");
        s.append("        if (\"isInstance\".equals(n) && a.length >= 2) return Boolean.valueOf(a[0] instanceof PxObj && ((PxObj) a[0]).isA(toStr(a[1])));\n");
        s.append("        if (\"random\".equals(n)) { long lo = a.length >= 2 ? toLong(a[0]) : 0L, hi = a.length >= 2 ? toLong(a[1]) : (a.length == 1 ? toLong(a[0]) : 100L); long mn = Math.min(lo, hi), sp = Math.max(lo, hi) - mn + 1L; return Long.valueOf(sp <= 1L ? mn : mn + (Math.abs(RNG.nextLong()) % sp)); }\n");
        s.append("        if (\"keys\".equals(n) && a.length > 0 && a[0] instanceof Map) { PxList l = new PxList(); l.addAll(((Map<?, ?>) a[0]).keySet()); return l; }\n");
        s.append("        if (\"values\".equals(n) && a.length > 0 && a[0] instanceof Map) { PxList l = new PxList(); l.addAll(((Map<?, ?>) a[0]).values()); return l; }\n");
        s.append("        if (\"range\".equals(n) && a.length >= 1) { long st = a.length >= 2 ? toLong(a[0]) : 0L, en = a.length >= 2 ? toLong(a[1]) : toLong(a[0]); PxList o = new PxList(); for (long i = st; i < Math.min(en, st + 100000L); i++) o.add(Long.valueOf(i)); return o; }\n");
        s.append("        if ((\"clone\".equals(n) || \"nakal\".equals(n)) && a.length > 0) return cloneVal(a[0]);\n");
        s.append("        if ((\"merge\".equals(n) || \"milana\".equals(n)) && a.length >= 2) { if (a[0] instanceof PxMap && a[1] instanceof PxMap) { PxMap o = new PxMap(); o.putAll((PxMap) a[0]); o.putAll((PxMap) a[1]); return o; } if (a[0] instanceof List && a[1] instanceof List) { PxList o = new PxList(); o.addAll((List<?>) a[0]); o.addAll((List<?>) a[1]); return o; } }\n");
        s.append("        if ((\"unique\".equals(n) || \"anokha\".equals(n)) && a.length > 0 && a[0] instanceof List) { PxList o = new PxList(); o.addAll(new LinkedHashSet<Object>((List<?>) a[0])); return o; }\n");
        s.append("        if ((\"flatten\".equals(n) || \"seedha\".equals(n)) && a.length > 0 && a[0] instanceof List) { PxList o = new PxList(); for (Object it : (List<?>) a[0]) { if (it instanceof List) o.addAll((List<?>) it); else o.add(it); } return o; }\n");
        s.append("        if (\"type\".equals(n)) { if (a.length == 0 || a[0] == null) return \"null\"; Object v = a[0]; return v instanceof PxObj ? ((PxObj) v).className : v instanceof PxFn ? \"fn\" : v instanceof Long ? \"num\" : v instanceof Double ? \"dec\" : v instanceof Boolean ? \"flag\" : v instanceof String ? \"text\" : v instanceof List ? \"list\" : v instanceof Map ? \"map\" : v.getClass().getSimpleName(); }\n");
        s.append("        return null;\n    }\n");
        s.append("    public static Object callOrBuiltin(Scope sc, String name, Object... a) { if (sc != null && sc.has(name)) { Object v = sc.get(name); if (v instanceof PxFn) return ((PxFn) v).call(a); } return builtin(name, a); }\n");
        s.append("    public static Object callFn(Object target, Object... a) { return (target instanceof PxFn) ? ((PxFn) target).call(a) : null; }\n");
        s.append("    public static Object coalesce(Object left, ExprFn right) { return left != null ? left : (right != null ? right.eval() : null); }\n");
        s.append("    public static boolean eqVal(Object a, Object b) { return eq(a, b); }\n");
        s.append("    private static Object cloneVal(Object v) { if (v instanceof PxList) { PxList o = new PxList(((PxList) v).size()); o.addAll((PxList) v); return o; } if (v instanceof PxMap) { PxMap o = new PxMap(); o.putAll((PxMap) v); return o; } return v; }\n");
        s.append("    public static Object sliceRange(Object obj, Object s0, Object e0) {\n");
        s.append("        long stVal = toLong(s0), enVal = toLong(e0);\n");
        s.append("        if (obj instanceof List) { List<?> l = (List<?>) obj; int sz = l.size(); int st = (int) stVal; int en = enVal == Long.MAX_VALUE ? sz : (int) enVal; if (st < 0) st += sz; if (en < 0) en += sz; st = Math.max(0, Math.min(sz, st)); en = Math.max(st, Math.min(sz, en)); PxList o = new PxList(Math.max(0, en - st)); for (int i = st; i < en; i++) o.add(l.get(i)); return o; }\n");
        s.append("        if (obj instanceof String) { String t = (String) obj; int sz = t.length(); int st = (int) stVal; int en = enVal == Long.MAX_VALUE ? sz : (int) enVal; if (st < 0) st += sz; if (en < 0) en += sz; st = Math.max(0, Math.min(sz, st)); en = Math.max(st, Math.min(sz, en)); return t.substring(st, en); }\n");
        s.append("        return null;\n    }\n");
        s.append("    public static Object getIndex(Object obj, Object k) {\n");
        s.append("        if (obj instanceof List) { List<?> l = (List<?>) obj; int i = toInt(k); if (i < 0) i += l.size(); return (i >= 0 && i < l.size()) ? l.get(i) : null; }\n");
        s.append("        if (obj instanceof Map) return ((Map<?, ?>) obj).get(toStr(k));\n");
        s.append("        if (obj instanceof PxBytes) return Long.valueOf(((PxBytes) obj).get(toLong(k)));\n");
        s.append("        if (obj instanceof String) { String t = (String) obj; int i = toInt(k); if (i < 0) i += t.length(); return (i >= 0 && i < t.length()) ? String.valueOf(t.charAt(i)) : \"\"; }\n");
        s.append("        return null;\n    }\n");
        s.append("    public static PxList listOf(Object... items) { PxList l = new PxList(items.length); Collections.addAll(l, items); return l; }\n");
        s.append("    public static PxMap mapOf(Object... kv) { PxMap m = new PxMap(); for (int i = 0; i + 1 < kv.length; i += 2) m.put(toStr(kv[i]), kv[i + 1]); return m; }\n");
        s.append("    public static PxList range(Object s0, Object e0) { long a = toLong(s0), b = Math.min(toLong(e0), a + 200000L); PxList l = new PxList(); for (long i = a; i <= b; i++) l.add(Long.valueOf(i)); return l; }\n");
        s.append("    public static Object sleep(Object ms) { try { Thread.sleep(Math.min(60000L, Math.max(0L, toLong(ms)))); } catch (InterruptedException ignored) {} return null; }\n");
        s.append("    public static Boolean not(Object v) { return Boolean.valueOf(!toBool(v)); }\n");
        s.append("    public static Long bnot(Object v) { return Long.valueOf(~toLong(v)); }\n");
        s.append("    public static Object neg(Object v) { return (v instanceof Double) ? (Object) Double.valueOf(-((Double) v).doubleValue()) : Long.valueOf(-toLong(v)); }\n");
        s.append("    public static Object bin(String op, Object l, Object r) {\n");
        s.append("        if (\"KW_IN\".equals(op)) { if (r instanceof List) return Boolean.valueOf(((List<?>) r).contains(l)); if (r instanceof Map) return Boolean.valueOf(((Map<?, ?>) r).containsKey(toStr(l))); return Boolean.valueOf(toStr(r).contains(toStr(l))); }\n");
        s.append("        if (\"PLUS\".equals(op) && l instanceof PxList && r instanceof PxList) { PxList o = new PxList(); o.addAll((PxList) l); o.addAll((PxList) r); return o; }\n");
        s.append("        if (\"PLUS\".equals(op) && (l instanceof String || r instanceof String)) return toStr(l) + toStr(r);\n");
        s.append("        if (\"STAR\".equals(op) && ((l instanceof String && r instanceof Number) || (r instanceof String && l instanceof Number))) { String bs = (l instanceof String) ? (String) l : (String) r; long cnt = Math.max(0L, Math.min(10000L, toLong(l instanceof String ? r : l))); StringBuilder sb = new StringBuilder(); for (long i = 0; i < cnt && sb.length() < 100000; i++) sb.append(bs); return sb.toString(); }\n");
        s.append("        if (\"EQ\".equals(op)) return Boolean.valueOf(eq(l, r)); if (\"NEQ\".equals(op)) return Boolean.valueOf(!eq(l, r));\n");
        s.append("        if (l instanceof Double || r instanceof Double) { double a = toDouble(l), b = toDouble(r); if (\"PLUS\".equals(op)) return Double.valueOf(a + b); if (\"MINUS\".equals(op)) return Double.valueOf(a - b); if (\"STAR\".equals(op)) return Double.valueOf(a * b); if (\"SLASH\".equals(op)) return Double.valueOf(b == 0.0 ? 0.0 : a / b); if (\"PERCENT\".equals(op)) return Double.valueOf(b == 0.0 ? 0.0 : a % b); if (\"LT\".equals(op)) return Boolean.valueOf(a < b); if (\"LTE\".equals(op)) return Boolean.valueOf(a <= b); if (\"GT\".equals(op)) return Boolean.valueOf(a > b); return Boolean.valueOf(a >= b); }\n");
        s.append("        long a = toLong(l), b = toLong(r); if (\"PLUS\".equals(op)) return Long.valueOf(a + b); if (\"MINUS\".equals(op)) return Long.valueOf(a - b); if (\"STAR\".equals(op)) return Long.valueOf(a * b); if (\"SLASH\".equals(op)) return Long.valueOf(b == 0L ? 0L : a / b); if (\"PERCENT\".equals(op)) return Long.valueOf(b == 0L ? 0L : a % b); if (\"BIT_AND\".equals(op)) return Long.valueOf(a & b); if (\"BIT_OR\".equals(op)) return Long.valueOf(a | b); if (\"BIT_XOR\".equals(op)) return Long.valueOf(a ^ b); if (\"SHL\".equals(op)) return Long.valueOf(a << b); if (\"SHR\".equals(op)) return Long.valueOf(a >> b); if (\"LT\".equals(op)) return Boolean.valueOf(a < b); if (\"LTE\".equals(op)) return Boolean.valueOf(a <= b); if (\"GT\".equals(op)) return Boolean.valueOf(a > b); return Boolean.valueOf(a >= b);\n    }\n");
        s.append("    private static boolean eq(Object a, Object b) { if (a == b) return true; if (a == null || b == null) return false; if (a instanceof Number && b instanceof Number) return ((Number) a).doubleValue() == ((Number) b).doubleValue(); return a.equals(b); }\n");
        s.append("    public static boolean toBool(Object v) { if (v == null) return false; if (v instanceof Boolean) return ((Boolean) v).booleanValue(); if (v instanceof Number) return ((Number) v).doubleValue() != 0.0; if (v instanceof String) { String t = ((String) v).trim().toLowerCase(Locale.US); return !t.isEmpty() && !\"false\".equals(t) && !\"nahi\".equals(t) && !\"0\".equals(t); } if (v instanceof List) return !((List<?>) v).isEmpty(); if (v instanceof Map) return !((Map<?, ?>) v).isEmpty(); return true; }\n");
        s.append("    public static long toLong(Object v) { if (v instanceof Number) return ((Number) v).longValue(); if (v instanceof Boolean) return ((Boolean) v).booleanValue() ? 1L : 0L; if (v instanceof String) { String t = ((String) v).trim(); if (t.isEmpty()) return 0L; try { return Long.parseLong(t); } catch (Throwable e) { try { return (long) Double.parseDouble(t); } catch (Throwable e2) { return 0L; } } } return 0L; }\n");
        s.append("    public static int toInt(Object v) { return (int) toLong(v); }\n");
        s.append("    public static double toDouble(Object v) { if (v instanceof Number) return ((Number) v).doubleValue(); if (v instanceof Boolean) return ((Boolean) v).booleanValue() ? 1.0 : 0.0; if (v instanceof String) { try { return Double.parseDouble(((String) v).trim()); } catch (Throwable e) { return 0.0; } } return 0.0; }\n");
        s.append("    public static String toStr(Object v) { return v == null ? \"\" : String.valueOf(v); }\n");
        s.append("    public static List<Object> toIter(Object col) { List<Object> o = new ArrayList<Object>(); if (col instanceof List) o.addAll((List<?>) col); else if (col instanceof Map) o.addAll(((Map<?, ?>) col).keySet()); else if (col instanceof PxBytes) { PxBytes b = (PxBytes) col; for (int i = 0; i < b.data.length; i++) o.add(Long.valueOf(b.get(i))); } else if (col instanceof String) { String t = (String) col; for (int i = 0; i < t.length(); i++) o.add(String.valueOf(t.charAt(i))); } return o; }\n");
        s.append("    private static String rootMsg(Throwable t) { Throwable c = t; while (c.getCause() != null) c = c.getCause(); return (c.getMessage() != null && !c.getMessage().isEmpty()) ? c.getMessage() : c.getClass().getSimpleName(); }\n");
        s.append("    private void loadImg(final ImageView iv, final String src) {\n");
        s.append("        if (src == null || src.trim().isEmpty()) return; final String k = src.trim(); iv.setTag(k);\n");
        s.append("        Bitmap c = imgCache.get(k); if (c != null && !c.isRecycled()) { iv.setImageBitmap(c); return; }\n");
        s.append("        asyncPool.execute(new Runnable() { @Override public void run() { Bitmap b = null; try { if (k.endsWith(\".mp4\") || k.endsWith(\".mkv\") || k.contains(\"/video/media\")) { MediaMetadataRetriever mr = new MediaMetadataRetriever(); try { if (k.startsWith(\"content://\")) mr.setDataSource(activity, Uri.parse(k)); else mr.setDataSource(k); b = mr.getFrameAtTime(1000000L); } finally { try { if (Build.VERSION.SDK_INT >= 29) mr.close(); else mr.release(); } catch (Throwable ignored) {} } } else if (k.startsWith(\"http://\") || k.startsWith(\"https://\")) { InputStream is = new URL(k).openStream(); b = BitmapFactory.decodeStream(is); is.close(); } else if (k.startsWith(\"content://\")) { InputStream is = activity.getContentResolver().openInputStream(Uri.parse(k)); if (is != null) { b = BitmapFactory.decodeStream(is); is.close(); } } else if (new File(k).isFile()) { b = BitmapFactory.decodeFile(k); } else { String[] as = { k, \"images/\" + k, \"vector/\" + k }; for (String an : as) { try { InputStream is = activity.getAssets().open(an); b = BitmapFactory.decodeStream(is); is.close(); if (b != null) break; } catch (Throwable ignored) {} } } } catch (Throwable ignored) {} if (b != null) { imgCache.put(k, b); final Bitmap fb = b; MAIN.post(new Runnable() { @Override public void run() { if (k.equals(iv.getTag())) iv.setImageBitmap(fb); } }); } } });\n    }\n");
        s.append("    private void attachBanner() { bannerView = new TextView(activity); bannerView.setTextColor(Color.WHITE); bannerView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); bannerView.setTypeface(Typeface.DEFAULT_BOLD); bannerView.setPadding(dp(20), dp(12), dp(20), dp(12)); bannerView.setBackground(roundBg(0xFF1F6FEB, dp(24))); bannerView.setVisibility(View.GONE); FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); bp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL; bp.topMargin = dp(18); rootHost.addView(bannerView, bp); }\n");
        s.append("    private void showBanner(final String msg) { MAIN.post(new Runnable() { @Override public void run() { if (bannerView == null) return; bannerView.setText(msg == null ? \"\" : msg); bannerView.setVisibility(View.VISIBLE); if (hideBannerTask != null) MAIN.removeCallbacks(hideBannerTask); hideBannerTask = new Runnable() { @Override public void run() { if (bannerView != null) bannerView.setVisibility(View.GONE); } }; MAIN.postDelayed(hideBannerTask, 2400L); } }); }\n");
        s.append("    private void releaseVideos() { for (View v : widgetsById.values()) if (v instanceof PxVideoView) try { ((PxVideoView) v).release(); } catch (Throwable ignored) {} }\n");
        s.append("    public void shutdown() { stopped = true; cancelNet(); stopHttpSrv(); for (Socket s0 : wsSocks.values()) try { s0.close(); } catch (Throwable ignored) {} wsSocks.clear(); wsOuts.clear(); stopAllTimers(); stopAudio(); releaseVideos(); dlgCloseNow(); imgCache.evictAll(); if (sensorsOn && sensorMgr != null && sensorLst != null) try { sensorMgr.unregisterListener(sensorLst); } catch (Throwable ignored) {} if (tts != null) try { tts.stop(); tts.shutdown(); } catch (Throwable ignored) {} try { dbHelper.close(); } catch (Throwable ignored) {} timerPool.shutdownNow(); asyncPool.shutdownNow(); worker.shutdownNow(); }\n");
        s.append("    private int dp(int v) { return Math.round(v * activity.getResources().getDisplayMetrics().density); }\n");
        s.append("    private int parseColor(String h, int d) { if (h == null) return d; String s0 = h.trim(); if (s0.isEmpty()) return d; String lo = s0.toLowerCase(Locale.US); if (\"white\".equals(lo) || \"safed\".equals(lo)) return 0xFFFFFFFF; if (\"light\".equals(lo)) return 0xFFF8FAFC; if (\"dark\".equals(lo)) return 0xFF0D1117; if (\"black\".equals(lo) || \"kala\".equals(lo) || \"amoled\".equals(lo)) return 0xFF000000; if (\"red\".equals(lo) || \"laal\".equals(lo)) return 0xFFEF4444; if (\"green\".equals(lo) || \"hara\".equals(lo)) return 0xFF10B981; if (\"blue\".equals(lo) || \"neela\".equals(lo)) return 0xFF2962FF; if (\"yellow\".equals(lo) || \"peela\".equals(lo)) return 0xFFFACC15; if (\"orange\".equals(lo)) return 0xFFF97316; if (\"purple\".equals(lo)) return 0xFF8B5CF6; if (\"pink\".equals(lo)) return 0xFFEC4899; if (\"cyan\".equals(lo)) return 0xFF06B6D4; if (\"gray\".equals(lo) || \"grey\".equals(lo)) return 0xFF64748B; if (\"transparent\".equals(lo)) return Color.TRANSPARENT; if (s0.startsWith(\"#\") && s0.length() == 4) s0 = \"#\" + s0.charAt(1) + s0.charAt(1) + s0.charAt(2) + s0.charAt(2) + s0.charAt(3) + s0.charAt(3); else if (!s0.startsWith(\"#\") && (s0.length() == 6 || s0.length() == 8) && s0.matches(\"[0-9a-fA-F]+\")) s0 = \"#\" + s0; try { return Color.parseColor(s0); } catch (Throwable t) { return d; } }\n");
        s.append("    private GradientDrawable roundBg(int col, int r) { GradientDrawable g = new GradientDrawable(); g.setColor(col); g.setCornerRadius(r); return g; }\n");
        s.append("    private GradientDrawable roundBorderBg(int col, int r, int sw, int sc) { GradientDrawable g = roundBg(col, r); g.setStroke(sw, sc); return g; }\n");
        s.append("    private static final class PxIconView extends View {\n");
        s.append("        private final float den; private final Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG), fp = new Paint(Paint.ANTI_ALIAS_FLAG); private final Path p = new Path(); private final RectF rf = new RectF();\n");
        s.append("        private volatile String name = \"star\"; private volatile int col = Color.WHITE;\n");
        s.append("        PxIconView(Context ctx) { super(ctx); den = ctx.getResources().getDisplayMetrics().density; sp.setStyle(Paint.Style.STROKE); sp.setStrokeCap(Paint.Cap.ROUND); sp.setStrokeJoin(Paint.Join.ROUND); sp.setStrokeWidth(2.0f); fp.setStyle(Paint.Style.FILL); }\n");
        s.append("        void setIcon(String n) { name = (n == null || n.trim().isEmpty()) ? \"star\" : n.trim(); postInvalidate(); }\n");
        s.append("        void setIconColor(int c) { col = c; postInvalidate(); }\n");
        s.append("        @Override protected void onMeasure(int w, int h) { int d = Math.round(40f * den); setMeasuredDimension(resolveSize(d, w), resolveSize(d, h)); }\n");
        s.append("        @Override protected void onDraw(Canvas c) {\n");
        s.append("            super.onDraw(c); int aw = getWidth() - getPaddingLeft() - getPaddingRight(), ah = getHeight() - getPaddingTop() - getPaddingBottom();\n");
        s.append("            if (aw <= 0 || ah <= 0) return; float sz = Math.min(aw, ah); sp.setColor(col); fp.setColor(col);\n");
        s.append("            c.save(); c.translate(getPaddingLeft() + (aw - sz) * 0.5f, getPaddingTop() + (ah - sz) * 0.5f); c.scale(sz / 24f, sz / 24f);\n");
        s.append("            String k = name.toLowerCase(Locale.US); p.reset();\n");
        s.append("            if (\"play\".equals(k)) { p.moveTo(7f, 4.5f); p.lineTo(19.5f, 12f); p.lineTo(7f, 19.5f); p.close(); c.drawPath(p, fp); }\n");
        s.append("            else if (\"pause\".equals(k)) { rf.set(6f, 4.5f, 10.2f, 19.5f); c.drawRoundRect(rf, 1.2f, 1.2f, fp); rf.set(13.8f, 4.5f, 18f, 19.5f); c.drawRoundRect(rf, 1.2f, 1.2f, fp); }\n");
        s.append("            else if (\"stop\".equals(k)) { rf.set(5.5f, 5.5f, 18.5f, 18.5f); c.drawRoundRect(rf, 2f, 2f, fp); }\n");
        s.append("            else if (\"add\".equals(k) || \"plus\".equals(k) || \"fab\".equals(k)) { c.drawLine(12f, 5f, 12f, 19f, sp); c.drawLine(5f, 12f, 19f, 12f, sp); }\n");
        s.append("            else if (\"close\".equals(k) || \"x\".equals(k)) { c.drawLine(6f, 6f, 18f, 18f, sp); c.drawLine(18f, 6f, 6f, 18f, sp); }\n");
        s.append("            else if (\"back\".equals(k)) { c.drawLine(19f, 12f, 5.5f, 12f, sp); p.moveTo(11.5f, 6f); p.lineTo(5.5f, 12f); p.lineTo(11.5f, 18f); c.drawPath(p, sp); }\n");
        s.append("            else if (\"menu\".equals(k)) { c.drawLine(4f, 6.5f, 20f, 6.5f, sp); c.drawLine(4f, 12f, 20f, 12f, sp); c.drawLine(4f, 17.5f, 20f, 17.5f, sp); }\n");
        s.append("            else if (\"search\".equals(k)) { c.drawCircle(10.5f, 10.5f, 6.2f, sp); c.drawLine(15.2f, 15.2f, 20f, 20f, sp); }\n");
        s.append("            else if (\"check\".equals(k) || \"done\".equals(k)) { p.moveTo(4.5f, 12.5f); p.lineTo(9.8f, 17.8f); p.lineTo(19.5f, 6.8f); c.drawPath(p, sp); }\n");
        s.append("            else if (\"home\".equals(k)) { p.moveTo(3.5f, 11.2f); p.lineTo(12f, 4f); p.lineTo(20.5f, 11.2f); c.drawPath(p, sp); p.reset(); p.moveTo(6f, 10f); p.lineTo(6f, 19.5f); p.lineTo(18f, 19.5f); p.lineTo(18f, 10f); c.drawPath(p, sp); }\n");
        s.append("            else if (\"settings\".equals(k) || \"gear\".equals(k)) { c.drawCircle(12f, 12f, 3.2f, sp); c.drawCircle(12f, 12f, 7.2f, sp); for (int i = 0; i < 8; i++) { double ag = (Math.PI / 4.0) * i; c.drawLine(12f + (float) (Math.cos(ag) * 7.2), 12f + (float) (Math.sin(ag) * 7.2), 12f + (float) (Math.cos(ag) * 9.8), 12f + (float) (Math.sin(ag) * 9.8), sp); } }\n");
        s.append("            else if (\"send\".equals(k) || \"share\".equals(k)) { p.moveTo(3.5f, 11.5f); p.lineTo(20.5f, 4.5f); p.lineTo(13.5f, 20.5f); p.lineTo(11f, 13.5f); p.close(); c.drawPath(p, sp); }\n");
        s.append("            else if (\"heart\".equals(k) || \"heart_filled\".equals(k)) { p.moveTo(12f, 20.2f); p.cubicTo(4.5f, 15.2f, 3f, 9.8f, 5.5f, 6.5f); p.cubicTo(7.4f, 4.2f, 10.6f, 4.6f, 12f, 7.2f); p.cubicTo(13.4f, 4.6f, 16.6f, 4.2f, 18.5f, 6.5f); p.cubicTo(21f, 9.8f, 19.5f, 15.2f, 12f, 20.2f); p.close(); c.drawPath(p, \"heart_filled\".equals(k) ? fp : sp); }\n");
        s.append("            else if (\"comment\".equals(k) || \"chat\".equals(k)) { p.moveTo(4.5f, 5.5f); p.lineTo(19.5f, 5.5f); p.lineTo(19.5f, 16f); p.lineTo(10f, 16f); p.lineTo(5.5f, 20f); p.lineTo(5.5f, 16f); p.lineTo(4.5f, 16f); p.close(); c.drawPath(p, sp); }\n");
        s.append("            else if (\"bookmark\".equals(k) || \"bookmark_filled\".equals(k)) { p.moveTo(6f, 4f); p.lineTo(18f, 4f); p.lineTo(18f, 20f); p.lineTo(12f, 15.5f); p.lineTo(6f, 20f); p.close(); c.drawPath(p, \"bookmark_filled\".equals(k) ? fp : sp); }\n");
        s.append("            else if (\"user\".equals(k) || \"profile\".equals(k)) { c.drawCircle(12f, 8f, 3.8f, sp); p.moveTo(5f, 19.5f); p.quadTo(12f, 13.5f, 19f, 19.5f); c.drawPath(p, sp); }\n");
        s.append("            else if (\"bell\".equals(k) || \"notify\".equals(k)) { p.moveTo(12f, 21f); p.quadTo(14f, 21f, 14f, 19f); p.lineTo(10f, 19f); p.quadTo(10f, 21f, 12f, 21f); c.drawPath(p, fp); p.reset(); p.moveTo(12f, 4f); p.cubicTo(8f, 4f, 7f, 7f, 7f, 10f); p.lineTo(5f, 17f); p.lineTo(19f, 17f); p.lineTo(17f, 10f); p.cubicTo(17f, 7f, 16f, 4f, 12f, 4f); p.close(); c.drawPath(p, sp); }\n");
        s.append("            else if (\"mic\".equals(k)) { rf.set(9f, 3f, 15f, 13f); c.drawRoundRect(rf, 3f, 3f, sp); p.moveTo(6f, 12f); p.quadTo(6f, 18f, 12f, 18f); p.quadTo(18f, 18f, 18f, 12f); c.drawPath(p, sp); c.drawLine(12f, 18f, 12f, 21f, sp); c.drawLine(9f, 21f, 15f, 21f, sp); }\n");
        s.append("            else if (\"camera\".equals(k)) { rf.set(4f, 7f, 20f, 19f); c.drawRoundRect(rf, 2f, 2f, sp); p.moveTo(8f, 7f); p.lineTo(10f, 4f); p.lineTo(14f, 4f); p.lineTo(16f, 7f); c.drawPath(p, sp); c.drawCircle(12f, 13f, 3f, sp); }\n");
        s.append("            else if (\"lock\".equals(k)) { rf.set(6f, 10f, 18f, 20f); c.drawRoundRect(rf, 2f, 2f, sp); p.moveTo(8f, 10f); p.lineTo(8f, 7f); p.quadTo(12f, 2f, 16f, 7f); p.lineTo(16f, 10f); c.drawPath(p, sp); c.drawCircle(12f, 15f, 1f, fp); }\n");
        s.append("            else if (\"trash\".equals(k) || \"delete\".equals(k)) { c.drawLine(4f, 6f, 20f, 6f, sp); p.moveTo(8f, 6f); p.lineTo(8f, 4f); p.lineTo(16f, 4f); p.lineTo(16f, 6f); c.drawPath(p, sp); p.reset(); p.moveTo(6f, 6f); p.lineTo(7f, 19f); p.quadTo(7.5f, 21f, 12f, 21f); p.quadTo(16.5f, 21f, 17f, 19f); p.lineTo(18f, 6f); c.drawPath(p, sp); }\n");
        s.append("            else if (\"edit\".equals(k) || \"pencil\".equals(k)) { p.moveTo(14f, 4f); p.lineTo(20f, 10f); p.lineTo(9f, 21f); p.lineTo(3f, 21f); p.lineTo(3f, 15f); p.close(); c.drawPath(p, sp); c.drawLine(12f, 6f, 18f, 12f, sp); }\n");
        s.append("            else { p.moveTo(12f, 3.5f); p.lineTo(14.6f, 9f); p.lineTo(20.5f, 9.8f); p.lineTo(16.2f, 14f); p.lineTo(17.2f, 20f); p.lineTo(12f, 17f); p.lineTo(6.8f, 20f); p.lineTo(7.8f, 14f); p.lineTo(3.5f, 9.8f); p.lineTo(9.4f, 9f); p.close(); c.drawPath(p, sp); }\n");
        s.append("            c.restore();\n        }\n    }\n");
        s.append("    public static final class PxVideoView extends FrameLayout {\n");
        s.append("        private final android.widget.VideoView vv; private volatile MediaPlayer mp; private volatile boolean prep = false, loop = false, mute = false; private volatile float spd = 1f; private volatile long dur = 0L;\n");
        s.append("        public PxVideoView(Context ctx) { super(ctx); setBackgroundColor(Color.BLACK); vv = new android.widget.VideoView(ctx); LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); lp.gravity = Gravity.CENTER; addView(vv, lp);\n");
        s.append("            vv.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { @Override public void onPrepared(MediaPlayer p) { mp = p; prep = true; try { dur = p.getDuration(); p.setLooping(loop); p.setVolume(mute ? 0f : 1f, mute ? 0f : 1f); } catch (Throwable ignored) {} vv.start(); applySpd(p, spd); } });\n");
        s.append("            vv.setOnErrorListener(new MediaPlayer.OnErrorListener() { @Override public boolean onError(MediaPlayer p, int w, int e) { prep = false; return true; } }); }\n");
        s.append("        public void play(final String src) { if (src == null || src.trim().isEmpty()) return; final String s0 = src.trim(); post(new Runnable() { @Override public void run() { prep = false; mp = null; dur = 0L; try { vv.stopPlayback(); if (s0.startsWith(\"content://\") || s0.startsWith(\"http://\") || s0.startsWith(\"https://\") || s0.startsWith(\"file://\")) vv.setVideoURI(Uri.parse(s0)); else vv.setVideoPath(s0); vv.requestFocus(); vv.start(); } catch (Throwable ignored) {} } }); }\n");
        s.append("        public boolean pauseVideo() { post(new Runnable() { @Override public void run() { try { if (vv.isPlaying()) vv.pause(); } catch (Throwable ignored) {} } }); return true; }\n");
        s.append("        public boolean resumeVideo() { post(new Runnable() { @Override public void run() { try { vv.start(); if (mp != null && prep) applySpd(mp, spd); } catch (Throwable ignored) {} } }); return true; }\n");
        s.append("        public boolean stopVideo() { prep = false; mp = null; post(new Runnable() { @Override public void run() { try { vv.stopPlayback(); } catch (Throwable ignored) {} } }); return true; }\n");
        s.append("        public boolean seekToMs(final long ms) { post(new Runnable() { @Override public void run() { try { if (prep) vv.seekTo((int) Math.max(0L, ms)); } catch (Throwable ignored) {} } }); return true; }\n");
        s.append("        public boolean setSpeed(double r) { final float c = (float) Math.max(0.25, Math.min(4.0, r)); spd = c; post(new Runnable() { @Override public void run() { if (mp != null && prep) applySpd(mp, c); } }); return Build.VERSION.SDK_INT >= 23; }\n");
        s.append("        public boolean setLooping(final boolean on) { loop = on; post(new Runnable() { @Override public void run() { if (mp != null && prep) try { mp.setLooping(on); } catch (Throwable ignored) {} } }); return true; }\n");
        s.append("        public boolean setMuted(final boolean on) { mute = on; post(new Runnable() { @Override public void run() { if (mp != null && prep) try { mp.setVolume(on ? 0f : 1f, on ? 0f : 1f); } catch (Throwable ignored) {} } }); return true; }\n");
        s.append("        public boolean isPlayingNow() { try { return prep && vv.isPlaying(); } catch (Throwable t) { return false; } }\n");
        s.append("        public long getPosMs() { try { return prep ? (long) vv.getCurrentPosition() : 0L; } catch (Throwable t) { return 0L; } }\n");
        s.append("        public long getDurationMs() { try { if (prep) { int d = vv.getDuration(); if (d > 0) dur = d; } } catch (Throwable ignored) {} return dur; }\n");
        s.append("        public void release() { stopVideo(); }\n");
        s.append("        private void applySpd(MediaPlayer p, float s0) { if (Build.VERSION.SDK_INT >= 23 && p != null) try { if (Math.abs(s0 - 1f) >= 0.01f || p.isPlaying()) p.setPlaybackParams(p.getPlaybackParams().setSpeed(s0)); } catch (Throwable ignored) {} }\n    }\n");
        s.append("    public static final class PxCanvasView extends View {\n");
        s.append("        public interface OnCanvasTouchListener { void onTouch(long xDp, long yDp, boolean down); }\n");
        s.append("        private static final class Cmd { final int t; final float a, b, c, d, sw; final int col; final String txt; Cmd(int t, float a, float b, float c, float d, float sw, int col, String txt) { this.t = t; this.a = a; this.b = b; this.c = c; this.d = d; this.sw = sw; this.col = col; this.txt = txt; } }\n");
        s.append("        private final float den; private final Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG), sp = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG); private final RectF rf = new RectF(); private final Path clip = new Path(); private final List<Cmd> cmds = new ArrayList<Cmd>();\n");
        s.append("        private volatile int bg = 0xFF0D1117; private volatile float rad = 16f; private volatile long lx = 0L, ly = 0L; private volatile boolean down = false; private OnCanvasTouchListener lst;\n");
        s.append("        public PxCanvasView(Context ctx) { super(ctx); den = ctx.getResources().getDisplayMetrics().density; fp.setStyle(Paint.Style.FILL); sp.setStyle(Paint.Style.STROKE); sp.setStrokeCap(Paint.Cap.ROUND); sp.setStrokeJoin(Paint.Join.ROUND); tp.setStyle(Paint.Style.FILL); tp.setTypeface(Typeface.DEFAULT_BOLD); }\n");
        s.append("        public void setCanvasBackground(int c) { bg = c; postInvalidate(); }\n");
        s.append("        public void setCornerRadiusDp(float r) { rad = Math.max(0f, r); postInvalidate(); }\n");
        s.append("        public void setOnCanvasTouchListener(OnCanvasTouchListener l) { lst = l; }\n");
        s.append("        public void clearCanvas() { synchronized (cmds) { cmds.clear(); } postInvalidate(); }\n");
        s.append("        public void clearCanvas(int c) { bg = c; clearCanvas(); }\n");
        s.append("        public void drawRectDp(float x, float y, float w, float h, int c) { add(new Cmd(1, x, y, w, h, 0f, c, null)); }\n");
        s.append("        public void drawCircleDp(float x, float y, float r, int c) { add(new Cmd(2, x, y, r, 0f, 0f, c, null)); }\n");
        s.append("        public void drawLineDp(float x1, float y1, float x2, float y2, float w, int c) { add(new Cmd(3, x1, y1, x2, y2, Math.max(1f, w), c, null)); }\n");
        s.append("        public void drawTextDp(String s0, float x, float y, float sz, int c) { add(new Cmd(4, x, y, Math.max(8f, sz), 0f, 0f, c, s0 == null ? \"\" : s0)); }\n");
        s.append("        public long getWidthDp() { return Math.round(getWidth() / den); } public long getHeightDp() { return Math.round(getHeight() / den); }\n");
        s.append("        public long getLastTouchXDp() { return lx; } public long getLastTouchYDp() { return ly; } public boolean isTouching() { return down; }\n");
        s.append("        private void add(Cmd c) { synchronized (cmds) { if (cmds.size() >= 3000) cmds.remove(0); cmds.add(c); } postInvalidate(); }\n");
        s.append("        @Override protected void onDraw(Canvas cv) {\n");
        s.append("            super.onDraw(cv); float w = getWidth(), h = getHeight(); if (w <= 0f || h <= 0f) return; rf.set(0f, 0f, w, h); cv.save();\n");
        s.append("            if (rad > 0f) { clip.reset(); clip.addRoundRect(rf, rad * den, rad * den, Path.Direction.CW); cv.clipPath(clip); }\n");
        s.append("            fp.setColor(bg); cv.drawRect(rf, fp);\n");
        s.append("            synchronized (cmds) { for (int i = 0; i < cmds.size(); i++) { Cmd m = cmds.get(i); if (m.t == 1) { fp.setColor(m.col); cv.drawRect(m.a * den, m.b * den, (m.a + m.c) * den, (m.b + m.d) * den, fp); } else if (m.t == 2) { fp.setColor(m.col); cv.drawCircle(m.a * den, m.b * den, m.c * den, fp); } else if (m.t == 3) { sp.setColor(m.col); sp.setStrokeWidth(m.sw * den); cv.drawLine(m.a * den, m.b * den, m.c * den, m.d * den, sp); } else if (m.t == 4) { tp.setColor(m.col); tp.setTextSize(m.c * den); cv.drawText(m.txt, m.a * den, m.b * den, tp); } } }\n");
        s.append("            cv.restore();\n        }\n");
        s.append("        @Override public boolean performClick() { return super.performClick(); }\n");
        s.append("        @Override public boolean onTouchEvent(MotionEvent e) {\n");
        s.append("            int a = e.getActionMasked(); lx = Math.round(e.getX() / den); ly = Math.round(e.getY() / den);\n");
        s.append("            if (a == MotionEvent.ACTION_DOWN) { down = true; ViewParent p = getParent(); if (p != null) p.requestDisallowInterceptTouchEvent(true); if (lst != null) lst.onTouch(lx, ly, true); performClick(); return true; }\n");
        s.append("            if (a == MotionEvent.ACTION_MOVE) { down = true; if (lst != null) lst.onTouch(lx, ly, true); return true; }\n");
        s.append("            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { down = false; ViewParent p = getParent(); if (p != null) p.requestDisallowInterceptTouchEvent(false); if (lst != null) lst.onTouch(lx, ly, false); return true; }\n");
        s.append("            return super.onTouchEvent(e);\n        }\n    }\n");
    }

    static String escJava(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }

    public static byte[] loadRuntimeShellDex(Context ctx) {
        return PxApkPacker.loadRuntimeShellDex(ctx);
    }

    public static PackResult buildSignedApk(Context ctx, PackConfig cfg, File outApk) {
        return PxApkPacker.buildSignedApk(ctx, cfg, outApk);
    }

    public static final class DirectDexResult {
        public final String packageName;
        public final String appName;
        public final List<String> permissions;
        public final byte[] classesDex;
        public final Map<String, byte[]> extraEntries;
        public final boolean hasBackgroundService;
        public final long compileTimeMs;

        public DirectDexResult(String packageName, String appName, List<String> permissions,
        byte[] classesDex, Map<String, byte[]> extraEntries, boolean hasBackgroundService, long compileTimeMs) {
            this.packageName = packageName;
            this.appName = appName;
            this.permissions = permissions;
            this.classesDex = classesDex;
            this.extraEntries = extraEntries;
            this.hasBackgroundService = hasBackgroundService;
            this.compileTimeMs = compileTimeMs;
        }
    }

    public static DirectDexResult compileDirectDex(File pxFile) throws Exception {
        long t0 = System.currentTimeMillis();
        if (pxFile == null || !pxFile.isFile()) {
            throw new IOException("PX entry file nahi mili: " + pxFile);
        }
        PxAnalyzer.Result analysis = PxAnalyzer.analyzeFile(pxFile);
        if (analysis.hasErrors()) {
            throw new IllegalStateException("PX syntax/analysis error: " + analysis.formatReport());
        }

        String appName = "PrimX App";
        String pkg = "com.primx.app";
        if (analysis.program != null && analysis.program.appConfig != null) {
            if (analysis.program.appConfig.name != null && !analysis.program.appConfig.name.trim().isEmpty()) {
                appName = analysis.program.appConfig.name.trim();
            }
            PxAst.Expr pkgExpr = analysis.program.appConfig.props.get("package");
            if (pkgExpr instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) pkgExpr).value instanceof String) {
                String pv = ((String) ((PxAst.LiteralExpr) pkgExpr).value).trim();
                if (!pv.isEmpty()) pkg = pv;
            }
        }

        List<String> perms = new ArrayList<String>();
        for (String raw : analysis.allPermissions) {
            for (String resolved : PxCoreModules.resolveRuntimePermissions(raw)) {
                if (!perms.contains(resolved)) perms.add(resolved);
            }
        }

        boolean hasBg = PxCppCodeGen.hasBackgroundConfig(analysis.program);
        if (hasBg && !perms.contains("android.permission.FOREGROUND_SERVICE")) {
            perms.add("android.permission.FOREGROUND_SERVICE");
        }
        byte[] mainDex = new PxDexCompiler(pkg, appName, analysis, hasBg).compile();
        Map<String, byte[]> extra = new LinkedHashMap<String, byte[]>();

        // Auto-bundle assets/, images/, vector/, libs/* (.dex/.jar/.aar/.so), jniLibs/<abi>/*.so
        File parentDir = pxFile.getParentFile();
        if (parentDir != null) {
            bundleProjectAssets(parentDir, analysis, extra);
        }

        long elapsed = System.currentTimeMillis() - t0;
        return new DirectDexResult(pkg, appName, perms, mainDex, extra, hasBg, elapsed);
    }

    public static DirectDexResult emitDirectDexFile(File pxFile, File outDex) throws Exception {
        DirectDexResult res = compileDirectDex(pxFile);
        if (outDex != null) {
            File p = outDex.getParentFile();
            if (p != null && !p.exists()) p.mkdirs();
            writeBytes(outDex, res.classesDex);
        }
        return res;
    }

    public static PackResult packDirectDexApk(Context ctx, File pxFile, File outApk) {
        try {
            DirectDexResult dex = compileDirectDex(pxFile);
            PackConfig cfg = new PackConfig();
            cfg.packageName = dex.packageName;
            cfg.appName = dex.appName;
            cfg.mainActivity = ".MainActivity";
            cfg.permissions.addAll(dex.permissions);
            cfg.classesDex = dex.classesDex;
            cfg.hasBackgroundService = dex.hasBackgroundService;
            PxAnalyzer.Result pre = PxAnalyzer.analyzeFile(pxFile);
            cfg.appIconPng = renderProjectIconPng(pxFile.getParentFile(), dex.appName, extractIconSpec(pre.program));
            cfg.extraEntries.putAll(dex.extraEntries);
            return buildSignedApk(ctx, cfg, outApk);
        } catch (Throwable t) {
            String err = (t.getMessage() != null && !t.getMessage().isEmpty())
            ? t.getMessage() : t.getClass().getSimpleName();
            return new PackResult(false, err, null, 0L);
        }
    }

    public static String extractIconSpec(PxAst.Program prog) {
        if (prog == null || prog.appConfig == null || !prog.appConfig.props.containsKey("icon")) return null;
        PxAst.Expr e = prog.appConfig.props.get("icon");
        return (e instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) e).value instanceof String)
                ? ((String) ((PxAst.LiteralExpr) e).value).trim() : null;
    }

    public static byte[] renderProjectIconPng(File projectDir, String appName, String iconSpec) {
        return PxApkPacker.renderIconPng(projectDir, appName, iconSpec);
    }

    public static void bundleProjectAssets(File projectDir, Map<String, byte[]> out) throws IOException {
        bundleProjectAssets(projectDir, null, out);
    }

    public static void bundleProjectAssets(File projectDir, PxAnalyzer.Result analysis, Map<String, byte[]> out) throws IOException {
        if (projectDir == null || out == null) return;
        collectDirBytes(new File(projectDir, "assets"), "assets/", out);
        collectDirBytes(new File(projectDir, "images"), "assets/images/", out);
        collectDirBytes(new File(projectDir, "vector"), "assets/vector/", out);
        PxLibManager.packIntoApkEntries(projectDir, analysis, out);
    }

    private static void collectDirBytes(File dir, String prefix, Map<String, byte[]> out) throws IOException {
        if (dir == null || !dir.isDirectory()) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        Arrays.sort(kids);
        for (File k : kids) {
            if (k.isHidden()) continue;
            if (k.isDirectory()) collectDirBytes(k, prefix + k.getName() + "/", out);
            else out.put(prefix + k.getName(), readFileBytes(k));
        }
    }

    private static byte[] readFileBytes(File f) throws IOException {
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

    private static void writeBytes(File f, byte[] d) throws IOException { try (FileOutputStream fos = new FileOutputStream(f)) { fos.write(d); } }
}