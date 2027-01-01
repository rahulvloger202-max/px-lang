package com.primx.px;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Map;
import com.primx.px.bytecode.*;
import com.primx.px.dex.*;
import com.primx.px.codegen.*;

public final class PxCli {

    private PxCli() {}

    public static void main(String[] args) throws Exception {
        if (args == null || args.length == 0) {
            printUsage();
            return;
        }
        String cmd = args[0].trim().toLowerCase(Locale.US);
        if ("-h".equals(cmd) || "--help".equals(cmd) || "help".equals(cmd)) {
            printUsage();
            return;
        }
        if ("repl".equals(cmd)) {
            runRepl();
            return;
        }
        if ("init".equals(cmd)) {
            runInit(args);
            return;
        }
        if ("selfcheck".equals(cmd)) {
            runSelfCheck();
            return;
        }
        File directFile = new File(args[0]);
        if (directFile.isFile() && (cmd.endsWith(".px") || cmd.endsWith(".pxb"))) {
            List<String> extraArgs = new ArrayList<String>();
            for (int i = 1; i < args.length; i++) extraArgs.add(args[i]);
            PxCoreModules.cliArgs = extraArgs;
            if (cmd.endsWith(".pxb")) {
                PxVm.RunResult r = PxBytecodeVm.runBytes(null, readBytes(directFile), directFile.getParentFile(), stdOut());
                if (!r.ok) System.exit(1);
            } else {
                PxVm.RunResult r = PxVm.runConsole(null, readUtf8(directFile), directFile.getParentFile(), stdOut());
                if (!r.ok) System.exit(1);
            }
            return;
        }
        if (args.length < 2) {
            System.err.println("Missing input file for command: " + cmd);
            System.exit(1);
            return;
        }

        File inFile = new File(args[1]);
        if (!inFile.exists()) {
            System.err.println("File not found: " + inFile.getAbsolutePath());
            System.exit(1);
            return;
        }

        List<String> extraArgs = new ArrayList<String>();
        for (int i = 2; i < args.length; i++) extraArgs.add(args[i]);
        PxCoreModules.cliArgs = extraArgs;

        if ("run".equals(cmd)) {
            String src = readUtf8(inFile);
            PxVm.RunResult r = PxVm.runConsole(null, src, inFile.getParentFile(), stdOut());
            if (!r.ok) System.exit(1);
            return;
        }
        if ("runb".equals(cmd)) {
            byte[] raw = readBytes(inFile);
            PxVm.RunResult r = PxBytecodeVm.runBytes(null, raw, inFile.getParentFile(), stdOut());
            if (!r.ok) System.exit(1);
            return;
        }
        if ("check".equals(cmd)) {
            File dir = inFile.isDirectory() ? inFile : inFile.getParentFile();
            File active = inFile.isFile() ? inFile : null;
            List<PxRamProjectChecker.RamIssue> issues = PxRamProjectChecker.checkProjectInRam(dir, active, null);
            int errs = 0;
            for (PxRamProjectChecker.RamIssue it : issues) {
                if (!it.isWarning) errs++;
                System.out.println((it.isWarning ? "[WARN] " : "[ERROR] ") + it.filePath + ":" + it.line + ":" + (it.colStart + 1) + " -> " + it.message);
            }
            if (issues.isEmpty()) System.out.println("PX CLEAN: 0 errors");
            if (errs > 0) System.exit(1);
            return;
        }
        if ("pxb".equals(cmd)) {
            String src = readUtf8(inFile);
            File out = args.length >= 3 ? new File(args[2]) : replaceExt(inFile, ".pxb");
            byte[] pxb = PxProjectCompiler.compileToPxb(src, inFile.getParentFile());
            writeBytes(out, pxb);
            System.out.println("Compiled PXB: " + out.getAbsolutePath() + " (" + pxb.length + " bytes)");
            return;
        }
        if ("dex".equals(cmd)) {
            File out = args.length >= 3 ? new File(args[2]) : replaceExt(inFile, ".dex");
            PxProjectCompiler.DirectDexResult dr = PxProjectCompiler.emitDirectDexFile(inFile, out);
            System.out.println("Compiled DEX: " + out.getAbsolutePath() + " (" + dr.classesDex.length + " bytes, " + dr.compileTimeMs + " ms)");
            return;
        }
        if ("apk".equals(cmd)) {
            File out = args.length >= 3 ? new File(args[2]) : replaceExt(inFile, ".apk");
            PxProjectCompiler.PackResult pr = PxProjectCompiler.packDirectDexApk(null, inFile, out);
            System.out.println(pr.message);
            if (!pr.ok) System.exit(1);
            return;
        }
        if ("cpp".equals(cmd)) {
            String src = readUtf8(inFile);
            File outDir = args.length >= 3 ? new File(args[2]) : new File(inFile.getParentFile(), "build_native");
            PxProjectCompiler.CompileResult cr = PxProjectCompiler.exportNativeBinary(src, outDir);
            System.out.println(cr.message);
            if (!cr.success) System.exit(1);
            return;
        }
        if ("web".equals(cmd)) {
            String src = readUtf8(inFile);
            PxAnalyzer.Result an = PxAnalyzer.analyzeFile(inFile);
            if (an.hasErrors()) {
                System.err.println(an.formatReport());
                System.exit(1);
                return;
            }
            File outDir = args.length >= 3 ? new File(args[2]) : new File(inFile.getParentFile(), "build_web");
            PxProjectCompiler.CompileResult cr = PxProjectCompiler.exportWebProject(an, src, outDir);
            System.out.println(cr.message);
            if (!cr.success) System.exit(1);
            return;
        }
        if ("flutter".equals(cmd)) {
            String src = readUtf8(inFile);
            PxAnalyzer.Result an = PxAnalyzer.analyzeFile(inFile);
            if (an.hasErrors()) {
                System.err.println(an.formatReport());
                System.exit(1);
                return;
            }
            File outDir = args.length >= 3 ? new File(args[2]) : new File(inFile.getParentFile(), "build_flutter");
            PxProjectCompiler.CompileResult cr = PxProjectCompiler.exportFlutterProject(an, src, outDir);
            System.out.println(cr.message);
            if (!cr.success) System.exit(1);
            return;
        }
        if ("all".equals(cmd)) {
            String src = readUtf8(inFile);
            PxAnalyzer.Result an = PxAnalyzer.analyzeFile(inFile);
            if (an.hasErrors()) {
                System.err.println(an.formatReport());
                System.exit(1);
                return;
            }
            File outDir = args.length >= 3 ? new File(args[2]) : new File(inFile.getParentFile(), "build_universal");
            PxProjectCompiler.CompileResult cr = PxProjectCompiler.exportUniversalBundle(an, src, outDir);
            System.out.println(cr.message);
            if (cr.success && cr.exportDir != null) {
                File apkOut = new File(cr.exportDir, "apk/app.apk");
                if (apkOut.getParentFile() != null) apkOut.getParentFile().mkdirs();
                PxProjectCompiler.PackResult pr = PxProjectCompiler.packDirectDexApk(null, inFile, apkOut);
                System.out.println("[APK] " + pr.message);
            }
            if (!cr.success) System.exit(1);
            return;
        }
        if ("test".equals(cmd)) {
            runTests(inFile);
            return;
        }
        if ("build".equals(cmd)) {
            File outBin = args.length >= 3 ? new File(args[2]) : replaceExt(inFile, "");
            if (!compileNativeExecutable(inFile, outBin)) System.exit(1);
            return;
        }
        if ("runn".equals(cmd)) {
            File tmpBin = new File(System.getProperty("java.io.tmpdir", "."), "px_run_" + Math.abs(inFile.getAbsolutePath().hashCode()));
            if (!compileNativeExecutable(inFile, tmpBin)) {
                System.exit(1);
                return;
            }
            List<String> runCmd = new ArrayList<String>();
            runCmd.add(tmpBin.getAbsolutePath());
            runCmd.addAll(extraArgs);
            ProcessBuilder pb = new ProcessBuilder(runCmd);
            pb.inheritIO();
            int rc = pb.start().waitFor();
            if (rc != 0) System.exit(rc);
            return;
        }
        System.err.println("Unknown command: " + cmd);
        printUsage();
        System.exit(1);
    }

    private static PxVm.OutputListener stdOut() {
        return new PxVm.OutputListener() {
            @Override public void onPrint(String line) { System.out.println(line); }
            @Override public void onError(String err) { System.err.println("[ERROR] " + err); }
        };
    }

    private static File replaceExt(File f, String newExt) {
        String n = f.getName();
        int d = n.lastIndexOf('.');
        String stem = d > 0 ? n.substring(0, d) : n;
        return new File(f.getParentFile() != null ? f.getParentFile() : new File("."), stem + newExt);
    }

    private static byte[] readBytes(File f) throws Exception {
        FileInputStream fis = new FileInputStream(f);
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = fis.read(buf)) != -1) bos.write(buf, 0, n);
            return bos.toByteArray();
        } finally { fis.close(); }
    }

    private static String readUtf8(File f) throws Exception {
        return new String(readBytes(f), StandardCharsets.UTF_8);
    }

    private static void writeBytes(File f, byte[] data) throws Exception {
        if (f.getParentFile() != null && !f.getParentFile().exists()) f.getParentFile().mkdirs();
        FileOutputStream fos = new FileOutputStream(f);
        try { fos.write(data); fos.flush(); } finally { fos.close(); }
    }

    private static void runRepl() throws Exception {
        System.out.println("PrimX (.px) Interactive REPL — type :help, :vars, :clear, :exit");
        File cwd = new File(System.getProperty("user.dir", "."));
        PxAnalyzer.Result base = PxAnalyzer.analyze("", cwd, "<repl>");
        final PxVm[] vmRef = new PxVm[1];
        PxCoreModules mods = new PxCoreModules(null, null, null, new PxCoreModules.CallbackInvoker() {
            @Override public void invoke(String fnName, Object arg) {
                if (vmRef[0] == null) return;
                List<Object> a = new ArrayList<Object>();
                if (arg != null) a.add(arg);
                vmRef[0].invokeByName(fnName, a, vmRef[0].entryScope());
            }
        });
        mods.setProjectDir(cwd);
        PxVm vm = new PxVm(null, base, mods, new PxVm.HostBridge() {
            @Override public void onPrint(String msg) { System.out.println(msg); }
            @Override public void onNavigate(String screenName, Object payload) {}
        });
        vmRef[0] = vm;
        vm.initModules();

        BufferedReader br = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        StringBuilder block = new StringBuilder();
        try {
            while (true) {
                System.out.print(block.length() == 0 ? "px> " : "..> ");
                System.out.flush();
                String line = br.readLine();
                if (line == null) break;
                String tr = line.trim();
                if (block.length() == 0) {
                    if (":exit".equals(tr) || ":quit".equals(tr) || ":q".equals(tr)) break;
                    if (":clear".equals(tr)) { vm.entryScope().vars.clear(); System.out.println("Scope cleared"); continue; }
                    if (":vars".equals(tr)) {
                        for (Map.Entry<String, Object> en : vm.entryScope().vars.entrySet()) {
                            System.out.println("  " + en.getKey() + " = " + en.getValue());
                        }
                        continue;
                    }
                    if (":help".equals(tr)) {
                        System.out.println("  Enter .px line or multi-line block (empty line executes block)");
                        System.out.println("  :vars  show variables | :clear  reset scope | :exit  quit");
                        continue;
                    }
                    if (tr.isEmpty()) continue;
                    if (isBlockHeader(tr)) { block.append(line).append('\n'); continue; }
                } else {
                    if (!tr.isEmpty()) { block.append(line).append('\n'); continue; }
                    line = block.toString();
                    block.setLength(0);
                }
                try {
                    Object res = vm.evalSnippet(line, vm.entryScope());
                    if (res != null) System.out.println("=> " + res);
                } catch (Throwable t) {
                    System.err.println("[ERROR] " + (t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName()));
                }
            }
        } finally {
            vm.shutdown();
            mods.shutdown();
        }
    }

    private static boolean isBlockHeader(String tr) {
        return tr.endsWith(":") || tr.startsWith("fn ") || tr.startsWith("def ") || tr.startsWith("kaam ")
                || tr.startsWith("if ") || tr.startsWith("agar ")
                || tr.startsWith("for ") || tr.startsWith("har ")
                || tr.startsWith("while ") || tr.startsWith("jabtak ")
                || tr.startsWith("class ") || tr.startsWith("struct ") || tr.startsWith("try");
    }

    private static void runInit(String[] args) throws Exception {
        String kind = args.length >= 2 ? args[1].trim().toLowerCase(Locale.US) : "app";
        String name = args.length >= 3 ? args[2].trim() : "MyPxProject";
        File dir = new File(name);
        if (!dir.exists()) dir.mkdirs();
        String code;
        if ("console".equals(kind) || "cli".equals(kind)) {
            code = PxWebFlutterGen.createConsoleTemplate(name);
        } else if ("web".equals(kind)) {
            code = "web \"" + name + "\"\n  theme: dark\n\ncount = 0\n\nscreen Home\n  hero \"" + name + "\" subtitle=\"Built with PrimX .px\"\n  card\n    text \"Clicks: {count}\" size=18 bold=true\n    button \"Tap Me\" on tap: count += 1\n";
        } else if ("server".equals(kind) || "api".equals(kind)) {
            code = "server \"" + name + "\"\n\nallow net\n\nfn handle(req)\n  return [\"status\": 200, \"body\": [\"ok\": true, \"path\": req.path]]\n\nserver.start 8080, handle\nprint \"API running on http://127.0.0.1:8080\"\nwhile server.running()\n  sleep 1000\n";
        } else if ("compiler".equals(kind) || "pxc".equals(kind)) {
            code = buildSelfHostCompilerTemplate(name);
        } else {
            String pkg = "com.primx." + name.toLowerCase(Locale.US).replaceAll("[^a-z0-9]", "");
            code = PxWebFlutterGen.createAppTemplate(name, pkg);
        }
        File out = new File(dir, "main.px");
        writeBytes(out, code.getBytes(StandardCharsets.UTF_8));
        System.out.println("Created " + kind + " project: " + out.getAbsolutePath());
    }

    private static void runTests(File pxFile) throws Exception {
        PxAnalyzer.Result an = PxAnalyzer.analyzeFile(pxFile);
        if (an.hasErrors() || an.entryModule == null) {
            System.err.println(an.formatReport());
            System.exit(1);
            return;
        }
        final PxVm[] vmRef = new PxVm[1];
        PxCoreModules mods = new PxCoreModules(null, null, null, null);
        mods.setProjectDir(pxFile.getParentFile());
        mods.configurePermissions(an.allPermissions, an.deniedPermissions, an.strictMode);
        PxVm vm = new PxVm(null, an, mods, new PxVm.HostBridge() {
            @Override public void onPrint(String msg) { System.out.println("  " + msg); }
            @Override public void onNavigate(String s, Object p) {}
        });
        vmRef[0] = vm;
        int passed = 0, failed = 0;
        try {
            vm.initModules();
            for (String fnName : an.entryModule.functions.keySet()) {
                if (!fnName.startsWith("test_") && !fnName.startsWith("janch_")) continue;
                long t0 = System.currentTimeMillis();
                try {
                    vm.invokeByName(fnName, new ArrayList<Object>(), vm.entryScope());
                    passed++;
                    System.out.println("[PASS] " + fnName + " (" + (System.currentTimeMillis() - t0) + " ms)");
                } catch (Throwable t) {
                    failed++;
                    System.out.println("[FAIL] " + fnName + ": " + (t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName()));
                }
            }
        } finally {
            vm.shutdown();
            mods.shutdown();
        }
        System.out.println("Tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static boolean compileNativeExecutable(File pxFile, File outBin) throws Exception {
        long t0 = System.currentTimeMillis();
        PxAnalyzer.Result an = PxAnalyzer.analyzeFile(pxFile);
        if (an.hasErrors() || an.program == null) {
            System.err.println(an.formatReport());
            return false;
        }
        String cxx = findCppCompiler();
        if (cxx == null) {
            System.err.println("C++ compiler (clang++/g++) not found. In Termux run: pkg install clang");
            return false;
        }
        File cppTmp = new File(outBin.getParentFile() != null ? outBin.getParentFile() : new File("."),
                outBin.getName() + "_px_tmp.cpp");
        writeBytes(cppTmp, PxCppCodeGen.generateStandaloneCpp(an).getBytes(StandardCharsets.UTF_8));
        try {
            ProcessBuilder pb = new ProcessBuilder(cxx, "-std=c++17", "-O3", "-ffast-math", "-funroll-loops", "-pthread",
                    cppTmp.getAbsolutePath(), "-o", outBin.getAbsolutePath());
            pb.redirectErrorStream(true);
            Process p = pb.start();
            BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
            String ln;
            while ((ln = br.readLine()) != null) System.out.println(ln);
            int rc = p.waitFor();
            if (rc != 0) {
                System.err.println("Native C++ build failed (exit " + rc + ")");
                return false;
            }
            outBin.setExecutable(true, false);
            System.out.println("Built native binary: " + outBin.getAbsolutePath()
                    + " (" + outBin.length() + " bytes, " + (System.currentTimeMillis() - t0) + " ms)");
            return true;
        } finally {
            if (cppTmp.exists()) cppTmp.delete();
        }
    }

    private static String findCppCompiler() {
        String pref = System.getenv("PREFIX");
        String[] cands = new String[] {
            pref != null ? (pref + "/bin/clang++") : null,
            "/data/data/com.termux/files/usr/bin/clang++",
            pref != null ? (pref + "/bin/g++") : null,
            "/data/data/com.termux/files/usr/bin/g++",
            "/usr/bin/clang++",
            "/usr/bin/g++"
        };
        for (String c : cands) {
            if (c != null && new File(c).canExecute()) return c;
        }
        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(File.pathSeparator)) {
                File f1 = new File(dir, "clang++");
                if (f1.canExecute()) return f1.getAbsolutePath();
                File f2 = new File(dir, "g++");
                if (f2.canExecute()) return f2.getAbsolutePath();
            }
        }
        return null;
    }

    private static String buildSelfHostCompilerTemplate(String name) {
        return "# " + name + " — Self-Hosted .px -> .pxb Bytecode Compiler\n"
            + "console \"" + name + "\"\n\n"
            + "use bin\n"
            + "use str\n"
            + "use cli\n\n"
            + "consts = []\n"
            + "ops = []\n\n"
            + "fn addConst(tag, val)\n"
            + "  let idx = len(consts)\n"
            + "  consts.add([\"tag\": tag, \"val\": val])\n"
            + "  return idx\n\n"
            + "fn emit(op, a1 = 0, a2 = 0, a3 = 0, ln = 1)\n"
            + "  ops.add([\"op\": op, \"a1\": a1, \"a2\": a2, \"a3\": a3, \"ln\": ln])\n\n"
            + "fn appendAll(dst, src)\n"
            + "  for b in src\n"
            + "    dst.add(b)\n\n"
            + "fn writeStr(buf, s)\n"
            + "  let bs = bin.strBytes(s)\n"
            + "  appendAll(buf, bin.u32be(len(bs)))\n"
            + "  appendAll(buf, bs)\n\n"
            + "fn compileExpr(raw, ln)\n"
            + "  let t = trim(raw)\n"
            + "  if startsWith(t, \"\\\"\") and endsWith(t, \"\\\"\") and len(t) >= 2\n"
            + "    emit(0x01, addConst(4, substr(t, 1, len(t) - 1)), 0, 0, ln)\n"
            + "    return\n"
            + "  let pAdd = indexOf(t, \" + \")\n"
            + "  if pAdd > 0\n"
            + "    compileExpr(substr(t, 0, pAdd), ln)\n"
            + "    compileExpr(substr(t, pAdd + 3), ln)\n"
            + "    emit(0x10, 0, 0, 0, ln)\n"
            + "    return\n"
            + "  let pSub = indexOf(t, \" - \")\n"
            + "  if pSub > 0\n"
            + "    compileExpr(substr(t, 0, pSub), ln)\n"
            + "    compileExpr(substr(t, pSub + 3), ln)\n"
            + "    emit(0x11, 0, 0, 0, ln)\n"
            + "    return\n"
            + "  let pMul = indexOf(t, \" * \")\n"
            + "  if pMul > 0\n"
            + "    compileExpr(substr(t, 0, pMul), ln)\n"
            + "    compileExpr(substr(t, pMul + 3), ln)\n"
            + "    emit(0x12, 0, 0, 0, ln)\n"
            + "    return\n"
            + "  if len(t) > 0 and str.isDigit(t[0])\n"
            + "    emit(0x01, addConst(2, toNum(t)), 0, 0, ln)\n"
            + "    return\n"
            + "  emit(0x04, addConst(4, t), 0, 0, ln)\n\n"
            + "fn buildPxb(src)\n"
            + "  let ls = str.lines(src)\n"
            + "  let ln = 0\n"
            + "  for line in ls\n"
            + "    ln += 1\n"
            + "    let t = trim(line)\n"
            + "    if len(t) == 0 or startsWith(t, \"#\") or startsWith(t, \"console \")\n"
            + "      continue\n"
            + "    if startsWith(t, \"print \") or startsWith(t, \"dikhao \")\n"
            + "      let sp = indexOf(t, \" \")\n"
            + "      compileExpr(substr(t, sp + 1), ln)\n"
            + "      emit(0x51, addConst(4, \"print\"), 1, 0, ln)\n"
            + "      emit(0x02, 0, 0, 0, ln)\n"
            + "    else\n"
            + "      let eq = indexOf(t, \"=\")\n"
            + "      if eq > 0\n"
            + "        let lhs = trim(substr(t, 0, eq))\n"
            + "        if startsWith(lhs, \"let \"): lhs = trim(substr(lhs, 4))\n"
            + "        compileExpr(substr(t, eq + 1), ln)\n"
            + "        emit(0x05, addConst(4, lhs), 0, 0, ln)\n"
            + "  emit(0x7F, 0, 0, 0, ln)\n"
            + "  let out = []\n"
            + "  appendAll(out, bin.u32be(0x50584231))\n"
            + "  appendAll(out, bin.u32be(1))\n"
            + "  writeStr(out, \"CompiledByPx\")\n"
            + "  writeStr(out, \"console\")\n"
            + "  out.add(0)\n"
            + "  appendAll(out, bin.u32be(0))\n"
            + "  appendAll(out, bin.u32be(0))\n"
            + "  appendAll(out, bin.u32be(0))\n"
            + "  appendAll(out, bin.u32be(len(consts)))\n"
            + "  for c in consts\n"
            + "    let tg = c[\"tag\"]\n"
            + "    out.add(tg)\n"
            + "    if tg == 2\n"
            + "      let v = toNum(c[\"val\"])\n"
            + "      appendAll(out, bin.u32be((v >> 32) & 0xFFFFFFFF))\n"
            + "      appendAll(out, bin.u32be(v & 0xFFFFFFFF))\n"
            + "    elif tg == 4\n"
            + "      writeStr(out, c[\"val\"])\n"
            + "  appendAll(out, bin.u32be(len(ops)))\n"
            + "  for ins in ops\n"
            + "    out.add(ins[\"op\"])\n"
            + "    appendAll(out, bin.u32be(ins[\"a1\"]))\n"
            + "    appendAll(out, bin.u32be(ins[\"a2\"]))\n"
            + "    appendAll(out, bin.u32be(ins[\"a3\"]))\n"
            + "    appendAll(out, bin.u32be(ins[\"ln\"]))\n"
            + "  appendAll(out, bin.u32be(0))\n"
            + "  appendAll(out, bin.u32be(0))\n"
            + "  return out\n\n"
            + "let inPath = cli.arg(0, \"\")\n"
            + "let outPath = cli.arg(1, \"out.pxb\")\n"
            + "if inPath == \"\"\n"
            + "  print \"Usage: pxc run main.px <input.px> [out.pxb]\"\n"
            + "  sys.exit(1)\n"
            + "let bytesOut = buildPxb(file.read(inPath))\n"
            + "file.writeBytes(outPath, bytesOut)\n"
            + "print \"Compiled \" + inPath + \" -> \" + outPath + \" (\" + toText(len(bytesOut)) + \" bytes)\"\n";
    }

    private static void runSelfCheck() throws Exception {
        String sample = "console \"SelfCheck\"\n"
                + "use str\n"
                + "use bin\n"
                + "use test\n\n"
                + "x = 99\n"
                + "fn fact(n)\n"
                + "  let x = n\n"
                + "  if x <= 1: return 1\n"
                + "  return x * fact(x - 1)\n\n"
                + "class Counter\n"
                + "  val = 0\n"
                + "  fn inc(step = 1)\n"
                + "    this.val += step\n"
                + "    return this.val\n\n"
                + "let f5 = fact(5)\n"
                + "test.eq(f5, 120, \"recursion\")\n"
                + "test.eq(x, 99, \"let isolation\")\n"
                + "test.eq(str.reverse(\"px\"), \"xp\", \"stdlib str\")\n"
                + "test.eq(bin.hex(bin.u16le(0x1234)), \"3412\", \"stdlib bin\")\n"
                + "let c = Counter(10)\n"
                + "test.eq(c.inc(5), 15, \"class method\")\n"
                + "print \"SELFCHECK_OK:\" + toText(f5)\n";

        File cwd = new File(System.getProperty("user.dir", "."));
        int fail = 0;

        long t0 = System.currentTimeMillis();
        PxAnalyzer.Result an = PxAnalyzer.analyze(sample, cwd, "selfcheck.px");
        if (an.hasErrors()) { System.out.println("[FAIL] Analyzer: " + an.formatReport()); fail++; }
        else System.out.println("[PASS] 1/6 Analyzer (" + (System.currentTimeMillis() - t0) + " ms)");

        t0 = System.currentTimeMillis();
        PxVm.RunResult vr = PxVm.runConsole(null, sample, cwd, null);
        if (!vr.ok || !vr.output.contains("SELFCHECK_OK:120")) { System.out.println("[FAIL] AST VM: " + vr.error); fail++; }
        else System.out.println("[PASS] 2/6 AST VM (" + (System.currentTimeMillis() - t0) + " ms)");

        t0 = System.currentTimeMillis();
        byte[] pxb = PxProjectCompiler.compileToPxb(sample, cwd);
        PxVm.RunResult br = PxBytecodeVm.runBytes(null, pxb, cwd, null);
        if (!br.ok || !br.output.contains("SELFCHECK_OK:120")) { System.out.println("[FAIL] Bytecode PXB: " + br.error); fail++; }
        else System.out.println("[PASS] 3/6 Bytecode PXB (" + pxb.length + " B, " + (System.currentTimeMillis() - t0) + " ms)");

        t0 = System.currentTimeMillis();
        try {
            byte[] dex = new PxDexCompiler("com.primx.selfcheck", "SelfCheck", an, false).compile();
            if (dex == null || dex.length < 256) { System.out.println("[FAIL] Direct DEX: empty"); fail++; }
            else System.out.println("[PASS] 4/6 Direct DEX (" + dex.length + " B, " + (System.currentTimeMillis() - t0) + " ms)");
        } catch (Throwable t) {
            System.out.println("[FAIL] Direct DEX: " + t.getMessage()); fail++;
        }

        t0 = System.currentTimeMillis();
        String cpp = PxCppCodeGen.generateStandaloneCpp(an);
        if (!cpp.contains("int main(") || !cpp.contains("px_fn_fact")) { System.out.println("[FAIL] C++17 CodeGen"); fail++; }
        else System.out.println("[PASS] 5/6 Native C++17 (" + cpp.length() + " chars, " + (System.currentTimeMillis() - t0) + " ms)");

        t0 = System.currentTimeMillis();
        String web = PxWebFlutterGen.buildReactiveWebHtml(an);
        String dart = PxWebFlutterGen.buildFlutterMainDart(an, "SelfCheck");
        if (!web.contains("pxFn_fact") || !dart.contains("pxFn_fact")) { System.out.println("[FAIL] Web/Flutter CodeGen"); fail++; }
        else System.out.println("[PASS] 6/6 Web PWA + Flutter Dart (" + (System.currentTimeMillis() - t0) + " ms)");

        if (fail == 0) System.out.println("ALL 6 UNIVERSAL TARGETS VERIFIED!");
        else System.exit(1);
    }

    private static void printUsage() {
        System.out.println("PrimX (.px) Universal CLI");
        System.out.println("  pxc repl                          Interactive .px shell");
        System.out.println("  pxc init    <app|console|web|server|compiler> <Name>");
        System.out.println("  pxc run     <file.px> [args...]   Run .px script");
        System.out.println("  pxc runb    <file.pxb> [args...]  Run compiled .pxb bytecode");
        System.out.println("  pxc runn    <file.px> [args...]   Compile & run native C++17 binary");
        System.out.println("  pxc build   <file.px> [outBin]    Build native ARM64/x64 executable");
        System.out.println("  pxc test    <file.px>             Run all test_* functions");
        System.out.println("  pxc check   <file.px|dir>         Syntax & symbol check");
        System.out.println("  pxc pxb     <file.px> [out.pxb]   Compile to PXB bytecode");
        System.out.println("  pxc dex     <file.px> [out.dex]   Compile directly to DEX");
        System.out.println("  pxc apk     <file.px> [out.apk]   Build zero-tool signed APK");
        System.out.println("  pxc cpp     <file.px> [outDir]    Export standalone C++17 (Linux/Win/WASM)");
        System.out.println("  pxc web     <file.px> [outDir]    Export reactive PWA website");
        System.out.println("  pxc flutter <file.px> [outDir]    Export Flutter/Dart project");
        System.out.println("  pxc all     <file.px> [outDir]    Build ALL targets at once");
        System.out.println("  pxc selfcheck                     Verify all 6 backends (VM/PXB/DEX/C++/Web/Flutter)");
    }
}