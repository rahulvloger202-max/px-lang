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
import com.primx.px.bytecode.*;
import com.primx.px.dex.*;
import com.primx.px.codegen.*;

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

    public static String safeJavaId(String raw) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            sb.append((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' ? c : '_');
        }
        return sb.length() == 0 ? "x" : sb.toString();
    }

    private static String generatePxRtJava(String pkg) {
        return com.primx.px.codegen.rt.PxRtGenerator.generate(pkg);
    }

    public static String escJava(String s) {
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

    private static void writeBytes(File f, byte[] d) throws IOException { File p = f.getParentFile(); if (p != null && !p.exists()) p.mkdirs(); try (FileOutputStream fos = new FileOutputStream(f)) { fos.write(d); } }
}