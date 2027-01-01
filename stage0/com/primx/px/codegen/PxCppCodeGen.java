package com.primx.px.codegen;

import com.primx.px.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class PxCppCodeGen {

    public static final class NativeFnSpec {
        final String jniName;
        final PxAst.FunctionDecl decl;

        NativeFnSpec(PxAnalyzer.ModuleUnit mod, String jniName, PxAst.FunctionDecl decl) {
            this.jniName = jniName;
            this.decl = decl;
        }
    }

    private PxCppCodeGen() {
    }

    public static boolean hasBackgroundConfig(PxAst.Program prog) {
        if (prog == null || prog.appConfig == null || !prog.appConfig.props.containsKey("background")) return false;
        PxAst.Expr e = prog.appConfig.props.get("background");
        return e instanceof PxAst.LiteralExpr && Boolean.TRUE.equals(((PxAst.LiteralExpr) e).value);
    }

    public static String generatePxServiceJava(String pkg, String appName) {
        String safeName = PxProjectCompiler.escJava(appName);
        return "package " + pkg + ";\n\n"
                + "import android.app.*;\n"
                + "import android.content.*;\n"
                + "import android.os.*;\n\n"
                + "public class PxService extends Service {\n"
                + "    @Override public int onStartCommand(Intent intent, int flags, int startId) {\n"
                + "        try {\n"
                + "            Notification.Builder b;\n"
                + "            if (Build.VERSION.SDK_INT >= 26) {\n"
                + "                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);\n"
                + "                if (nm != null) nm.createNotificationChannel(new NotificationChannel(\"px_bg\", \"" + safeName + "\", NotificationManager.IMPORTANCE_LOW));\n"
                + "                b = new Notification.Builder(this, \"px_bg\");\n"
                + "            } else {\n"
                + "                b = new Notification.Builder(this);\n"
                + "            }\n"
                + "            startForeground(7001, b.setSmallIcon(android.R.drawable.ic_media_play)"
                + ".setContentTitle(\"" + safeName + "\").setContentText(\"Running in background\").setOngoing(true).build());\n"
                + "        } catch (Throwable ignored) {}\n"
                + "        return START_STICKY;\n"
                + "    }\n"
                + "    @Override public IBinder onBind(Intent intent) { return null; }\n"
                + "}\n";
    }

    public static List<NativeFnSpec> collectNativeFns(PxAnalyzer.Result analysis) {
        List<NativeFnSpec> out = new ArrayList<NativeFnSpec>();
        for (int i = 0; i < analysis.topoOrder.size(); i++) {
            PxAnalyzer.ModuleUnit u = analysis.topoOrder.get(i);
            String pfx = (u == analysis.entryModule) ? "" : ("m" + i + "_");
            for (PxAst.FunctionDecl f : u.program.functions) {
                if (f.isNative) {
                    out.add(new NativeFnSpec(u, pfx + PxProjectCompiler.safeJavaId(f.name), f));
                }
            }
        }
        return out;
    }

    public static String generatePxNativeJava(String pkg, List<NativeFnSpec> specs) {
        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(pkg).append(";\n\n");
        sb.append("public final class PxNative {\n");
        sb.append("    private static final boolean LOADED;\n");
        sb.append("    static {\n");
        sb.append("        boolean ok = false;\n");
        sb.append("        try { System.loadLibrary(\"px_native\"); ok = true; } catch (Throwable ignored) {}\n");
        sb.append("        LOADED = ok;\n");
        sb.append("    }\n");
        sb.append("    private PxNative() {}\n");
        sb.append("    public static boolean isLoaded() { return LOADED; }\n\n");
        for (NativeFnSpec sp : specs) {
            sb.append("    public static native ").append(javaNativeType(sp.decl.returnType)).append(" ").append(sp.jniName).append("(");
            for (int i = 0; i < sp.decl.params.size(); i++) {
                if (i > 0) sb.append(", ");
                PxAst.Param p = sp.decl.params.get(i);
                sb.append(javaNativeType(p.typeName)).append(" ").append(PxProjectCompiler.safeJavaId(p.name));
            }
            sb.append(");\n");
        }
        sb.append("}\n");
        return sb.toString();
    }

    public static String generateJniCpp(String pkg, List<NativeFnSpec> specs) {
        StringBuilder sb = new StringBuilder();
        sb.append("#include <jni.h>\n#include <cstdint>\n#include <cmath>\n#include <string>\n#include <vector>\n\n");
        for (NativeFnSpec sp : specs) {
            PxAst.FunctionDecl f = sp.decl;
            sb.append("static ").append(cppType(f.returnType)).append(" px_impl_").append(sp.jniName).append("(");
            Set<String> declared = new HashSet<String>();
            for (int i = 0; i < f.params.size(); i++) {
                if (i > 0) sb.append(", ");
                declared.add(f.params.get(i).name);
                sb.append(cppType(f.params.get(i).typeName)).append(" ").append(f.params.get(i).name);
            }
            sb.append(") {\n");
            emitCppStmts(f.body, sb, "    ", declared);
            if (!"void".equals(cppType(f.returnType))) {
                String defRet = ("text".equals(f.returnType) || "string".equals(f.returnType)) ? "\"\""
                        : (("flag".equals(f.returnType) || "bool".equals(f.returnType)) ? "false" : "0");
                sb.append("    return ").append(defRet).append(";\n");
            }
            sb.append("}\n\n");
        }
        String mangledPkg = mangleJni(pkg);
        for (NativeFnSpec sp : specs) {
            PxAst.FunctionDecl f = sp.decl;
            String jRet = jniCppType(f.returnType);
            sb.append("extern \"C\" JNIEXPORT ").append(jRet).append(" JNICALL Java_")
                    .append(mangledPkg).append("_PxNative_").append(mangleJni(sp.jniName))
                    .append("(JNIEnv* env, jclass");
            for (int i = 0; i < f.params.size(); i++) {
                sb.append(", ").append(jniCppType(f.params.get(i).typeName)).append(" _p").append(i);
            }
            sb.append(") {\n");
            StringBuilder callArgs = new StringBuilder();
            for (int i = 0; i < f.params.size(); i++) {
                if (i > 0) callArgs.append(", ");
                String pt = f.params.get(i).typeName;
                if ("text".equals(pt) || "string".equals(pt)) {
                    sb.append("    const char* _c").append(i).append(" = _p").append(i)
                            .append(" ? env->GetStringUTFChars(_p").append(i).append(", nullptr) : \"\";\n");
                    sb.append("    std::string _s").append(i).append("(_c").append(i).append(" ? _c").append(i).append(" : \"\");\n");
                    sb.append("    if (_p").append(i).append(" && _c").append(i).append(") env->ReleaseStringUTFChars(_p").append(i).append(", _c").append(i).append(");\n");
                    callArgs.append("_s").append(i);
                } else if ("flag".equals(pt) || "bool".equals(pt)) {
                    callArgs.append("(_p").append(i).append(" != JNI_FALSE)");
                } else {
                    callArgs.append("_p").append(i);
                }
            }
            if ("void".equals(cppType(f.returnType))) {
                sb.append("    px_impl_").append(sp.jniName).append("(").append(callArgs).append(");\n");
            } else if ("text".equals(f.returnType) || "string".equals(f.returnType)) {
                sb.append("    std::string _r = px_impl_").append(sp.jniName).append("(").append(callArgs).append(");\n");
                sb.append("    return env->NewStringUTF(_r.c_str());\n");
            } else if ("flag".equals(f.returnType) || "bool".equals(f.returnType)) {
                sb.append("    return px_impl_").append(sp.jniName).append("(").append(callArgs).append(") ? JNI_TRUE : JNI_FALSE;\n");
            } else {
                sb.append("    return (").append(jRet).append(") px_impl_").append(sp.jniName).append("(").append(callArgs).append(");\n");
            }
            sb.append("}\n\n");
        }
        return sb.toString();
    }

    private static String javaNativeType(String t) {
        if ("dec".equals(t) || "double".equals(t)) return "double";
        if ("flag".equals(t) || "bool".equals(t)) return "boolean";
        if ("text".equals(t) || "string".equals(t)) return "String";
        if ("void".equals(t)) return "void";
        return "long";
    }

    private static String jniCppType(String t) {
        if ("dec".equals(t) || "double".equals(t)) return "jdouble";
        if ("flag".equals(t) || "bool".equals(t)) return "jboolean";
        if ("text".equals(t) || "string".equals(t)) return "jstring";
        if ("void".equals(t)) return "void";
        return "jlong";
    }

    private static String mangleJni(String raw) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '.') sb.append('_');
            else if (c == '_') sb.append("_1");
            else sb.append(c);
        }
        return sb.toString();
    }

    private static final Set<String> CPP_KEYWORDS = new HashSet<String>(Arrays.asList(
            "auto", "bool", "char", "class", "const", "default", "delete", "double", "enum", "extern",
            "float", "friend", "goto", "inline", "int", "long", "main", "mutable", "namespace", "new",
            "operator", "private", "protected", "public", "register", "short", "signed", "sizeof",
            "static", "struct", "switch", "template", "this", "typedef", "typename", "union",
            "unsigned", "using", "virtual", "void", "volatile"
    ));

    private static final Set<String> CPP_MODULES = new HashSet<String>(Arrays.asList(
            "file", "fs", "faile", "sys", "sh", "crypto", "tantra", "gupt", "json", "db", "khata",
            "sock", "socket", "taar", "server", "seva", "data", "stats", "aankda", "regex", "dt", "net", "http", "jaal",
            "ml", "vec", "ai", "dimag", "game", "khel"
    ));

    private static final class CppModCtx {
        final PxAnalyzer.ModuleUnit entry;
        final Map<String, String> modPfx = new LinkedHashMap<String, String>();
        final Map<String, Set<String>> modGlobals = new LinkedHashMap<String, Set<String>>();
        PxAnalyzer.ModuleUnit cur;

        CppModCtx(PxAnalyzer.Result analysis) {
            this.entry = analysis != null ? analysis.entryModule : null;
            this.cur = this.entry;
            if (analysis != null && analysis.topoOrder != null) {
                for (int i = 0; i < analysis.topoOrder.size(); i++) {
                    PxAnalyzer.ModuleUnit mu = analysis.topoOrder.get(i);
                    if (mu == null) continue;
                    modPfx.put(mu.key, mu == entry ? "" : ("m" + i + "_"));
                }
            }
        }

        String pfx(PxAnalyzer.ModuleUnit mu) {
            if (mu == null || mu == entry) return "";
            String p = modPfx.get(mu.key);
            return p != null ? p : "";
        }

        PxAnalyzer.ModuleUnit importedMod(String alias) {
            return (cur != null && alias != null) ? cur.imports.get(alias) : null;
        }

        String resolveGlobal(String name, Set<String> allGlobals) {
            if (cur != null) {
                Set<String> mg = modGlobals.get(cur.key);
                if (mg != null && mg.contains(name)) return pfx(cur) + name;
            }
            return allGlobals.contains(name) ? name : null;
        }

        String resolveFn(String name, Map<String, PxAst.FunctionDecl> allFns) {
            String qp = pfx(cur) + name;
            if (allFns.containsKey(qp)) return qp;
            return allFns.containsKey(name) ? name : null;
        }

        String resolveCls(String name, Map<String, PxAst.ClassDecl> allCls) {
            String qp = pfx(cur) + name;
            if (allCls.containsKey(qp)) return qp;
            return allCls.containsKey(name) ? name : null;
        }

        String resolveSuper(PxAnalyzer.ModuleUnit owner, String rawSuper, Map<String, PxAst.ClassDecl> allCls) {
            if (rawSuper == null || rawSuper.isEmpty()) return null;
            int dot = rawSuper.indexOf('.');
            if (dot > 0 && owner != null) {
                PxAnalyzer.ModuleUnit dep = owner.imports.get(rawSuper.substring(0, dot));
                String cn = rawSuper.substring(dot + 1);
                if (dep != null && allCls.containsKey(pfx(dep) + cn)) return pfx(dep) + cn;
                return allCls.containsKey(cn) ? cn : null;
            }
            String qp = pfx(owner) + rawSuper;
            if (allCls.containsKey(qp)) return qp;
            return allCls.containsKey(rawSuper) ? rawSuper : null;
        }
    }

    private static final ThreadLocal<CppModCtx> TL_CTX = new ThreadLocal<CppModCtx>();

    private static String cppId(String raw) {
        String s = PxProjectCompiler.safeJavaId(raw);
        return CPP_KEYWORDS.contains(s) ? ("pxv_" + s) : s;
    }

    public static String generateStandaloneCpp(PxAst.Program prog) {
        PxAnalyzer.ModuleUnit u = new PxAnalyzer.ModuleUnit("__entry__", prog.fileName, null, prog);
        for (PxAst.FunctionDecl f : prog.functions) u.functions.put(f.name, f);
        for (PxAst.ClassDecl c : prog.classes) u.classes.put(c.name, c);
        return generateStandaloneCpp(new PxAnalyzer.Result(prog, u, Collections.singletonList(u),
                new LinkedHashMap<String, PxAst.ScreenDecl>(), prog.permissions,
                Collections.<PxAnalyzer.Diagnostic>emptyList()));
    }

    public static String generateStandaloneCpp(PxAnalyzer.Result analysis) {
        StringBuilder sb = new StringBuilder(8192);
        PxCppRuntime.appendRuntimeHeader(sb);
        if (analysis != null && analysis.topoOrder != null) {
            Set<String> incSeen = new HashSet<String>();
            for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                if (mu.program == null) continue;
                for (PxAst.UseDecl ud : mu.program.uses) {
                    if (ud.isNativeHeader && ud.modulePath != null && !ud.modulePath.isEmpty() && incSeen.add(ud.modulePath)) {
                        sb.append("#include <").append(ud.modulePath).append(">\n");
                    }
                }
            }
            if (!incSeen.isEmpty()) sb.append("\n");
        }

        CppModCtx ctx = new CppModCtx(analysis);
        TL_CTX.set(ctx);
        try {
            Map<String, PxAst.FunctionDecl> allFns = new LinkedHashMap<String, PxAst.FunctionDecl>();
            Map<String, PxAnalyzer.ModuleUnit> fnOwners = new LinkedHashMap<String, PxAnalyzer.ModuleUnit>();
            Map<String, PxAst.ClassDecl> allCls = new LinkedHashMap<String, PxAst.ClassDecl>();
            Map<String, PxAnalyzer.ModuleUnit> clsOwners = new LinkedHashMap<String, PxAnalyzer.ModuleUnit>();
            Set<String> modAliases = new HashSet<String>();
            Set<String> globals = new HashSet<String>();

            for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                if (mu.program == null) continue;
                String pfx = ctx.pfx(mu);
                for (PxAst.UseDecl ud : mu.program.uses) {
                    if (!ud.isNativeHeader && ud.alias != null) modAliases.add(ud.alias);
                }
                for (PxAst.FunctionDecl f : mu.program.functions) {
                    String qf = pfx + f.name;
                    allFns.put(qf, f);
                    fnOwners.put(qf, mu);
                }
                for (PxAst.ClassDecl c : mu.program.classes) {
                    String qc = pfx + c.name;
                    allCls.put(qc, c);
                    clsOwners.put(qc, mu);
                }
                Set<String> mTop = new HashSet<String>();
                collectAssignedTop(mu.program.topLevelStmts, mTop);
                ctx.modGlobals.put(mu.key, mTop);
                for (String g : mTop) globals.add(pfx + g);
            }

            for (String g : globals) {
                sb.append("static PxVal ").append(cppId(g)).append(";\n");
            }
            sb.append("\n");

            // Forward declarations
            for (String qf : allFns.keySet()) {
                sb.append("static PxVal px_fn_").append(PxProjectCompiler.safeJavaId(qf))
                        .append("(const std::vector<PxVal>& _a);\n");
            }
            for (Map.Entry<String, PxAst.ClassDecl> ce : allCls.entrySet()) {
                String cid = PxProjectCompiler.safeJavaId(ce.getKey());
                sb.append("static PxVal px_new_").append(cid).append("(const std::vector<PxVal>& _a);\n");
                for (PxAst.FunctionDecl m : ce.getValue().methods) {
                    sb.append("static PxVal px_m_").append(cid).append("_").append(PxProjectCompiler.safeJavaId(m.name))
                            .append("(PxVal _self, const std::vector<PxVal>& _a);\n");
                }
            }
            sb.append("static PxVal px_dispatch_obj(PxVal obj, const std::string& m, const std::vector<PxVal>& a);\n\n");

            // Class method & constructor definitions
            for (Map.Entry<String, PxAst.ClassDecl> ce : allCls.entrySet()) {
                String qKey = ce.getKey();
                PxAst.ClassDecl c = ce.getValue();
                PxAnalyzer.ModuleUnit cOwner = clsOwners.get(qKey);
                ctx.cur = cOwner;
                String cid = PxProjectCompiler.safeJavaId(qKey);
                String qSuper = ctx.resolveSuper(cOwner, c.superClass, allCls);
                for (PxAst.FunctionDecl m : c.methods) {
                    sb.append("static PxVal px_m_").append(cid).append("_").append(PxProjectCompiler.safeJavaId(m.name))
                            .append("(PxVal _self, const std::vector<PxVal>& _a) {\n");
                    Set<String> loc = new HashSet<String>();
                    for (int i = 0; i < m.params.size(); i++) {
                        PxAst.Param p = m.params.get(i);
                        loc.add(p.name);
                        String defE = p.defaultValue != null ? emitValExpr(p.defaultValue, allFns, allCls, modAliases, loc, globals, qSuper) : "PxVal()";
                        sb.append("    PxVal ").append(cppId(p.name)).append(" = (_a.size() > ").append(i)
                                .append(" ? _a[").append(i).append("] : ").append(defE).append(");\n");
                    }
                    Set<String> preLocs = new HashSet<String>();
                    collectFuncLocals(m.body, loc, Collections.<String>emptySet(), globals, preLocs);
                    for (String lv : preLocs) {
                        loc.add(lv);
                        sb.append("    PxVal ").append(cppId(lv)).append(";\n");
                    }
                    emitValStmts(m.body, sb, "    ", allFns, allCls, modAliases, loc, globals, qSuper);
                    sb.append("    return PxVal();\n}\n\n");
                }
                List<String> chainKeys = cppClassChainKeys(qKey, allCls, clsOwners, ctx);
                List<PxAst.FieldDecl> allFields = new ArrayList<PxAst.FieldDecl>();
                String initOwner = null;
                for (String ck : chainKeys) {
                    PxAst.ClassDecl cc = allCls.get(ck);
                    allFields.addAll(cc.fields);
                    for (PxAst.FunctionDecl m : cc.methods) if ("init".equals(m.name)) initOwner = PxProjectCompiler.safeJavaId(ck);
                }
                sb.append("static PxVal px_new_").append(cid).append("(const std::vector<PxVal>& _a) {\n");
                sb.append("    PxVal _o = PxVal::mkMap();\n");
                sb.append("    _o.setProp(\"__cls\", PxVal(\"").append(PxProjectCompiler.escJava(c.name)).append("\"));\n");
                sb.append("    _o.setProp(\"__ckey\", PxVal(\"").append(PxProjectCompiler.escJava(qKey)).append("\"));\n");
                for (PxAst.FieldDecl fd : allFields) {
                    String defE = fd.defaultValue != null ? emitValExpr(fd.defaultValue, allFns, allCls, modAliases, Collections.<String>emptySet(), globals, null) : "PxVal()";
                    sb.append("    _o.setProp(\"").append(PxProjectCompiler.escJava(fd.name)).append("\", ").append(defE).append(");\n");
                }
                if (initOwner != null) {
                    sb.append("    px_m_").append(initOwner).append("_init(_o, _a);\n");
                } else {
                    for (int i = 0; i < allFields.size(); i++) {
                        sb.append("    if (_a.size() > ").append(i).append(") _o.setProp(\"")
                                .append(PxProjectCompiler.escJava(allFields.get(i).name)).append("\", _a[").append(i).append("]);\n");
                    }
                }
                sb.append("    return _o;\n}\n\n");
            }

            // Dynamic object method dispatcher
            sb.append("static PxVal px_dispatch_obj(PxVal obj, const std::string& m, const std::vector<PxVal>& a) {\n");
            sb.append("    if (obj.k == PxVal::K_MAP && (obj.mv->count(\"__ckey\") || obj.mv->count(\"__cls\"))) {\n");
            sb.append("        if (m == \"toMap\") return obj;\n");
            sb.append("        std::string ck = obj.mv->count(\"__ckey\") ? (*obj.mv)[\"__ckey\"].toStr() : (*obj.mv)[\"__cls\"].toStr();\n");
            for (String qKey : allCls.keySet()) {
                sb.append("        if (ck == \"").append(PxProjectCompiler.escJava(qKey)).append("\") {\n");
                List<String> chainKeys = cppClassChainKeys(qKey, allCls, clsOwners, ctx);
                Set<String> seen = new HashSet<String>();
                for (int i = chainKeys.size() - 1; i >= 0; i--) {
                    String oKey = chainKeys.get(i);
                    String oid = PxProjectCompiler.safeJavaId(oKey);
                    for (PxAst.FunctionDecl m : allCls.get(oKey).methods) {
                        if (seen.add(m.name)) {
                            sb.append("            if (m == \"").append(PxProjectCompiler.escJava(m.name))
                                    .append("\") return px_m_").append(oid).append("_").append(PxProjectCompiler.safeJavaId(m.name))
                                    .append("(obj, a);\n");
                        }
                    }
                }
                sb.append("        }\n");
            }
            sb.append("    }\n");
            sb.append("    return px_call_method(obj, m, a);\n}\n\n");

            // Function definitions
            for (Map.Entry<String, PxAst.FunctionDecl> fe : allFns.entrySet()) {
                String qf = fe.getKey();
                PxAst.FunctionDecl f = fe.getValue();
                ctx.cur = fnOwners.get(qf);
            if (f.isNative) {
                String fid = PxProjectCompiler.safeJavaId(qf);
                String retT = cppType(f.returnType);
                sb.append("static ").append(retT).append(" px_raw_").append(fid).append("(");
                Set<String> ndec = new HashSet<String>();
                for (int i = 0; i < f.params.size(); i++) {
                    if (i > 0) sb.append(", ");
                    PxAst.Param p = f.params.get(i);
                    ndec.add(p.name);
                    sb.append(cppType(p.typeName)).append(" ").append(p.name);
                }
                sb.append(") {\n");
                emitCppStmts(f.body, sb, "  ", ndec);
                if (!"void".equals(cppType(f.returnType))) {
                    String dr = "std::string".equals(retT) ? "\"\"" : ("bool".equals(retT) ? "false" : ("PxVal".equals(retT) ? "PxVal()" : "0"));
                    sb.append("  return ").append(dr).append(";\n");
                }
                sb.append("}\n\n");
                sb.append("static PxVal px_fn_").append(fid).append("(const std::vector<PxVal>& _a) {\n");
                StringBuilder cArgs = new StringBuilder();
                for (int i = 0; i < f.params.size(); i++) {
                    if (i > 0) cArgs.append(", ");
                    PxAst.Param p = f.params.get(i);
                    String pt = p.typeName;
                    String defE = p.defaultValue != null ? emitValExpr(p.defaultValue, allFns, allCls, modAliases, Collections.<String>emptySet(), globals, null) : "PxVal()";
                    String ae = "(_a.size() > " + i + " ? _a[" + i + "] : " + defE + ")";
                    String ct = cppType(pt);
                    if ("float".equals(ct)) cArgs.append("(float)(").append(ae).append(").toDbl()");
                    else if ("double".equals(ct)) cArgs.append("(").append(ae).append(").toDbl()");
                    else if ("bool".equals(ct)) cArgs.append("(").append(ae).append(").toBool()");
                    else if ("std::string".equals(ct)) cArgs.append("(").append(ae).append(").toStr()");
                    else if ("PxVal".equals(ct)) cArgs.append(ae);
                    else cArgs.append("(").append(ae).append(").toInt()");
                }
                if ("void".equals(cppType(f.returnType))) {
                    sb.append("  px_raw_").append(fid).append("(").append(cArgs).append(");\n  return PxVal();\n}\n\n");
                } else {
                    sb.append("  return PxVal(px_raw_").append(fid).append("(").append(cArgs).append("));\n}\n\n");
                }
                continue;
            }
                sb.append("static PxVal px_fn_").append(PxProjectCompiler.safeJavaId(qf))
                        .append("(const std::vector<PxVal>& _a) {\n");
                Set<String> loc = new HashSet<String>();
                for (int i = 0; i < f.params.size(); i++) {
                    PxAst.Param p = f.params.get(i);
                    loc.add(p.name);
                    String defE = p.defaultValue != null ? emitValExpr(p.defaultValue, allFns, allCls, modAliases, loc, globals, null) : "PxVal()";
                    sb.append("    PxVal ").append(cppId(p.name)).append(" = (_a.size() > ").append(i)
                            .append(" ? _a[").append(i).append("] : ").append(defE).append(");\n");
                }
                Set<String> preLocs = new HashSet<String>();
                collectFuncLocals(f.body, loc, Collections.<String>emptySet(), globals, preLocs);
                for (String lv : preLocs) {
                    loc.add(lv);
                    sb.append("    PxVal ").append(cppId(lv)).append(";\n");
                }
                emitValStmts(f.body, sb, "    ", allFns, allCls, modAliases, loc, globals, null);
                sb.append("    return PxVal();\n}\n\n");
            }

            sb.append("int main(int argc, char** argv) {\n    for (int i = 1; i < argc; ++i) px_cli_args.lv->push_back(PxVal(std::string(argv[i])));\n    try {\n");
            Set<String> mainLoc = new HashSet<String>();
            for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                if (mu.program != null && mu.program.topLevelStmts != null) {
                    ctx.cur = mu;
                    emitValStmts(mu.program.topLevelStmts, sb, "        ", allFns, allCls, modAliases, mainLoc, globals, null);
                }
            }
            ctx.cur = ctx.entry;
            if (allFns.containsKey("main")) {
                sb.append("        px_fn_main({});\n");
            }
            if (analysis.allScreens != null && !analysis.allScreens.isEmpty()) {
                String html = PxWebFlutterGen.buildReactiveWebHtml(analysis).replace(")PXHTML\"", ")PXHTML_ESC\"");
                sb.append("#if !defined(__EMSCRIPTEN__)\n");
                sb.append("        px_launch_desktop_ui(R\"PXHTML(").append(html).append(")PXHTML\", 8765);\n");
                sb.append("#endif\n");
            }
            sb.append("    } catch (const PxThrow& e) {\n");
            sb.append("        std::cerr << \"[ERROR] \" << e.val.toStr() << std::endl;\n        return 1;\n");
            sb.append("    } catch (const std::exception& e) {\n");
            sb.append("        std::cerr << \"[ERROR] \" << e.what() << std::endl;\n        return 1;\n");
            sb.append("    }\n    return 0;\n}\n");
            return sb.toString();
        } finally {
            TL_CTX.remove();
        }
    }

    private static List<String> cppClassChainKeys(String startKey, Map<String, PxAst.ClassDecl> allCls,
                                                  Map<String, PxAnalyzer.ModuleUnit> clsOwners, CppModCtx ctx) {
        List<String> ch = new ArrayList<String>();
        Set<String> seen = new HashSet<String>();
        String curKey = startKey;
        while (curKey != null && allCls.containsKey(curKey) && seen.add(curKey)) {
            ch.add(0, curKey);
            PxAst.ClassDecl c = allCls.get(curKey);
            curKey = ctx.resolveSuper(clsOwners.get(curKey), c.superClass, allCls);
        }
        return ch;
    }

    private static void collectAssignedTop(List<PxAst.Stmt> stmts, Set<String> out) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt && ((PxAst.AssignStmt) s).target instanceof PxAst.IdentExpr) {
                out.add(((PxAst.IdentExpr) ((PxAst.AssignStmt) s).target).name);
            } else if (s instanceof PxAst.IfStmt) {
                for (PxAst.IfBranch b : ((PxAst.IfStmt) s).branches) collectAssignedTop(b.body, out);
                collectAssignedTop(((PxAst.IfStmt) s).elseBranch, out);
            } else if (s instanceof PxAst.ForStmt) {
                collectAssignedTop(((PxAst.ForStmt) s).body, out);
            } else if (s instanceof PxAst.WhileStmt) {
                collectAssignedTop(((PxAst.WhileStmt) s).body, out);
            } else if (s instanceof PxAst.MatchStmt) {
                PxAst.MatchStmt ms = (PxAst.MatchStmt) s;
                for (PxAst.MatchCase mc : ms.cases) collectAssignedTop(mc.body, out);
                collectAssignedTop(ms.defaultBody, out);
            } else if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                collectAssignedTop(ts.tryBody, out);
                collectAssignedTop(ts.catchBody, out);
                collectAssignedTop(ts.finallyBody, out);
            }
        }
    }

    private static void collectFuncLocals(List<PxAst.Stmt> stmts, Set<String> params,
                                          Set<String> outerLocals, Set<String> globals, Set<String> out) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt) {
                PxAst.AssignStmt a = (PxAst.AssignStmt) s;
                if (a.target instanceof PxAst.IdentExpr) {
                    String vn = ((PxAst.IdentExpr) a.target).name;
                    CppModCtx ctx = TL_CTX.get();
                    boolean isGlob = (ctx != null) ? (ctx.resolveGlobal(vn, globals) != null) : globals.contains(vn);
                    if (!params.contains(vn) && (a.isLocal || (!outerLocals.contains(vn) && !isGlob))) {
                        out.add(vn);
                    }
                }
            } else if (s instanceof PxAst.IfStmt) {
                for (PxAst.IfBranch b : ((PxAst.IfStmt) s).branches) collectFuncLocals(b.body, params, outerLocals, globals, out);
                collectFuncLocals(((PxAst.IfStmt) s).elseBranch, params, outerLocals, globals, out);
            } else if (s instanceof PxAst.ForStmt) {
                Set<String> p2 = new HashSet<String>(params);
                p2.add(((PxAst.ForStmt) s).varName);
                collectFuncLocals(((PxAst.ForStmt) s).body, p2, outerLocals, globals, out);
            } else if (s instanceof PxAst.WhileStmt) {
                collectFuncLocals(((PxAst.WhileStmt) s).body, params, outerLocals, globals, out);
            } else if (s instanceof PxAst.MatchStmt) {
                PxAst.MatchStmt ms = (PxAst.MatchStmt) s;
                for (PxAst.MatchCase mc : ms.cases) collectFuncLocals(mc.body, params, outerLocals, globals, out);
                collectFuncLocals(ms.defaultBody, params, outerLocals, globals, out);
            } else if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                collectFuncLocals(ts.tryBody, params, outerLocals, globals, out);
                Set<String> cp = new HashSet<String>(params);
                if (ts.catchVar != null && !ts.catchVar.isEmpty()) cp.add(ts.catchVar);
                collectFuncLocals(ts.catchBody, cp, outerLocals, globals, out);
                collectFuncLocals(ts.finallyBody, params, outerLocals, globals, out);
            }
        }
    }

    private static void emitValStmts(List<PxAst.Stmt> stmts, StringBuilder sb, String ind,
                                     Map<String, PxAst.FunctionDecl> allFns, Map<String, PxAst.ClassDecl> allCls,
                                     Set<String> modAliases, Set<String> locals, Set<String> globals, String superCls) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt) {
                PxAst.AssignStmt a = (PxAst.AssignStmt) s;
                String rhs = emitValExpr(a.value, allFns, allCls, modAliases, locals, globals, superCls);
                if (a.target instanceof PxAst.IdentExpr) {
                    String vn = ((PxAst.IdentExpr) a.target).name;
                    CppModCtx ctx = TL_CTX.get();
                    String gName = (!a.isLocal && !locals.contains(vn) && ctx != null) ? ctx.resolveGlobal(vn, globals) : null;
                    if (gName != null) {
                        sb.append(ind).append(cppId(gName)).append(" = ").append(rhs).append(";\n");
                    } else if (!locals.contains(vn) && (a.isLocal || !globals.contains(vn))) {
                        locals.add(vn);
                        sb.append(ind).append("PxVal ").append(cppId(vn)).append(" = ").append(rhs).append(";\n");
                    } else {
                        sb.append(ind).append(cppId(vn)).append(" = ").append(rhs).append(";\n");
                    }
                } else if (a.target instanceof PxAst.MemberExpr) {
                    PxAst.MemberExpr m = (PxAst.MemberExpr) a.target;
                    sb.append(ind).append(emitValExpr(m.object, allFns, allCls, modAliases, locals, globals, superCls))
                            .append(".setProp(\"").append(PxProjectCompiler.escJava(m.property)).append("\", ").append(rhs).append(");\n");
                } else if (a.target instanceof PxAst.IndexExpr) {
                    PxAst.IndexExpr ix = (PxAst.IndexExpr) a.target;
                    sb.append(ind).append(emitValExpr(ix.object, allFns, allCls, modAliases, locals, globals, superCls))
                            .append(".setIdx(").append(emitValExpr(ix.index, allFns, allCls, modAliases, locals, globals, superCls))
                            .append(", ").append(rhs).append(");\n");
                }
            } else if (s instanceof PxAst.ReturnStmt) {
                PxAst.ReturnStmt r = (PxAst.ReturnStmt) s;
                sb.append(ind).append("return ").append(r.value != null
                        ? emitValExpr(r.value, allFns, allCls, modAliases, locals, globals, superCls) : "PxVal()").append(";\n");
            } else if (s instanceof PxAst.IfStmt) {
                PxAst.IfStmt ifs = (PxAst.IfStmt) s;
                for (int i = 0; i < ifs.branches.size(); i++) {
                    PxAst.IfBranch b = ifs.branches.get(i);
                    sb.append(ind).append(i == 0 ? "if ((" : "else if ((")
                            .append(emitValExpr(b.condition, allFns, allCls, modAliases, locals, globals, superCls)).append(").toBool()) {\n");
                    emitValStmts(b.body, sb, ind + "    ", allFns, allCls, modAliases, new HashSet<String>(locals), globals, superCls);
                    sb.append(ind).append("}\n");
                }
                if (ifs.elseBranch != null) {
                    sb.append(ind).append("else {\n");
                    emitValStmts(ifs.elseBranch, sb, ind + "    ", allFns, allCls, modAliases, new HashSet<String>(locals), globals, superCls);
                    sb.append(ind).append("}\n");
                }
            } else if (s instanceof PxAst.ForStmt) {
                PxAst.ForStmt f = (PxAst.ForStmt) s;
                Set<String> nl = new HashSet<String>(locals);
                nl.add(f.varName);
                sb.append(ind).append("for (PxVal ").append(cppId(f.varName)).append(" : px_iter(")
                        .append(emitValExpr(f.iterable, allFns, allCls, modAliases, locals, globals, superCls)).append(")) {\n");
                emitValStmts(f.body, sb, ind + "    ", allFns, allCls, modAliases, nl, globals, superCls);
                sb.append(ind).append("}\n");
            } else if (s instanceof PxAst.WhileStmt) {
                PxAst.WhileStmt w = (PxAst.WhileStmt) s;
                sb.append(ind).append("while ((").append(emitValExpr(w.condition, allFns, allCls, modAliases, locals, globals, superCls)).append(").toBool()) {\n");
                emitValStmts(w.body, sb, ind + "    ", allFns, allCls, modAliases, new HashSet<String>(locals), globals, superCls);
                sb.append(ind).append("}\n");
            } else if (s instanceof PxAst.MatchStmt) {
                PxAst.MatchStmt ms = (PxAst.MatchStmt) s;
                String mv = "_mt" + (System.identityHashCode(ms) & 0xFFFF);
                sb.append(ind).append("{\n").append(ind).append("    PxVal ").append(mv).append(" = ")
                        .append(emitValExpr(ms.target, allFns, allCls, modAliases, locals, globals, superCls)).append(";\n");
                for (int i = 0; i < ms.cases.size(); i++) {
                    PxAst.MatchCase mc = ms.cases.get(i);
                    sb.append(ind).append(i == 0 ? "    if (" : "    else if (");
                    for (int j = 0; j < mc.patterns.size(); j++) {
                        if (j > 0) sb.append(" || ");
                        sb.append("(").append(mv).append(" == ")
                                .append(emitValExpr(mc.patterns.get(j), allFns, allCls, modAliases, locals, globals, superCls)).append(").toBool()");
                    }
                    sb.append(") {\n");
                    emitValStmts(mc.body, sb, ind + "        ", allFns, allCls, modAliases, new HashSet<String>(locals), globals, superCls);
                    sb.append(ind).append("    }\n");
                }
                if (ms.defaultBody != null) {
                    sb.append(ind).append(ms.cases.isEmpty() ? "    {\n" : "    else {\n");
                    emitValStmts(ms.defaultBody, sb, ind + "        ", allFns, allCls, modAliases, new HashSet<String>(locals), globals, superCls);
                    sb.append(ind).append("    }\n");
                }
                sb.append(ind).append("}\n");
            } else if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                sb.append(ind).append("try {\n");
                emitValStmts(ts.tryBody, sb, ind + "    ", allFns, allCls, modAliases, new HashSet<String>(locals), globals, superCls);
                sb.append(ind).append("} catch (const PxThrow& _pxe) {\n");
                if (ts.catchBody != null) {
                    Set<String> cl = new HashSet<String>(locals);
                    if (ts.catchVar != null && !ts.catchVar.isEmpty()) {
                        cl.add(ts.catchVar);
                        sb.append(ind).append("    PxVal ").append(cppId(ts.catchVar)).append(" = _pxe.val;\n");
                    }
                    emitValStmts(ts.catchBody, sb, ind + "    ", allFns, allCls, modAliases, cl, globals, superCls);
                }
                sb.append(ind).append("} catch (const std::exception& _ste) {\n");
                if (ts.catchBody != null) {
                    Set<String> cl = new HashSet<String>(locals);
                    if (ts.catchVar != null && !ts.catchVar.isEmpty()) {
                        cl.add(ts.catchVar);
                        sb.append(ind).append("    PxVal ").append(cppId(ts.catchVar)).append(" = PxVal(std::string(_ste.what()));\n");
                    }
                    emitValStmts(ts.catchBody, sb, ind + "    ", allFns, allCls, modAliases, cl, globals, superCls);
                }
                sb.append(ind).append("}\n");
                if (ts.finallyBody != null) {
                    emitValStmts(ts.finallyBody, sb, ind, allFns, allCls, modAliases, new HashSet<String>(locals), globals, superCls);
                }
            } else if (s instanceof PxAst.ThrowStmt) {
                sb.append(ind).append("throw PxThrow(")
                        .append(emitValExpr(((PxAst.ThrowStmt) s).value, allFns, allCls, modAliases, locals, globals, superCls)).append(");\n");
            } else if (s instanceof PxAst.BreakStmt) {
                sb.append(ind).append("break;\n");
            } else if (s instanceof PxAst.ContinueStmt) {
                sb.append(ind).append("continue;\n");
            } else if (s instanceof PxAst.ExprStmt) {
                sb.append(ind).append(emitValExpr(((PxAst.ExprStmt) s).expr, allFns, allCls, modAliases, locals, globals, superCls)).append(";\n");
            }
        }
    }

    private static String emitValExpr(PxAst.Expr e, Map<String, PxAst.FunctionDecl> allFns,
                                      Map<String, PxAst.ClassDecl> allCls, Set<String> modAliases,
                                      Set<String> locals, Set<String> globals, String superCls) {
        if (e == null) return "PxVal()";
        if (e instanceof PxAst.LiteralExpr) {
            Object v = ((PxAst.LiteralExpr) e).value;
            if (v == null) return "PxVal()";
            if (v instanceof Boolean) return "PxVal(" + (((Boolean) v).booleanValue() ? "true" : "false") + ")";
            if (v instanceof Long) return "PxVal((int64_t)" + v + "LL)";
            if (v instanceof Double) return "PxVal((double)" + v + ")";
            return "PxVal(std::string(\"" + PxProjectCompiler.escJava(String.valueOf(v)) + "\"))";
        }
        if (e instanceof PxAst.ThisExpr) return "_self";
        if (e instanceof PxAst.IdentExpr) {
            String n = ((PxAst.IdentExpr) e).name;
            if (locals.contains(n)) return cppId(n);
            CppModCtx ctx = TL_CTX.get();
            String gName = ctx != null ? ctx.resolveGlobal(n, globals) : (globals.contains(n) ? n : null);
            if (gName != null) return cppId(gName);
            String qFn = ctx != null ? ctx.resolveFn(n, allFns) : (allFns.containsKey(n) ? n : null);
            if (qFn != null) {
                return "PxVal([](const std::vector<PxVal>& _fa) -> PxVal { return px_fn_" + PxProjectCompiler.safeJavaId(qFn) + "(_fa); })";
            }
            return cppId(n);
        }
        if (e instanceof PxAst.ListExpr) {
            StringBuilder lb = new StringBuilder("PxVal::mkList({");
            List<PxAst.Expr> els = ((PxAst.ListExpr) e).elements;
            for (int i = 0; i < els.size(); i++) {
                if (i > 0) lb.append(", ");
                lb.append(emitValExpr(els.get(i), allFns, allCls, modAliases, locals, globals, superCls));
            }
            return lb.append("})").toString();
        }
        if (e instanceof PxAst.MapExpr) {
            StringBuilder mb = new StringBuilder("PxVal::mkMap({");
            List<PxAst.MapEntry> ens = ((PxAst.MapExpr) e).entries;
            for (int i = 0; i < ens.size(); i++) {
                if (i > 0) mb.append(", ");
                mb.append("{(").append(emitValExpr(ens.get(i).key, allFns, allCls, modAliases, locals, globals, superCls))
                        .append(").toStr(), ").append(emitValExpr(ens.get(i).value, allFns, allCls, modAliases, locals, globals, superCls)).append("}");
            }
            return mb.append("})").toString();
        }
        if (e instanceof PxAst.RangeExpr) {
            PxAst.RangeExpr r = (PxAst.RangeExpr) e;
            return "px_range(" + emitValExpr(r.start, allFns, allCls, modAliases, locals, globals, superCls) + ", "
                    + emitValExpr(r.end, allFns, allCls, modAliases, locals, globals, superCls) + ")";
        }
        if (e instanceof PxAst.IndexExpr) {
            PxAst.IndexExpr ix = (PxAst.IndexExpr) e;
            String obj = emitValExpr(ix.object, allFns, allCls, modAliases, locals, globals, superCls);
            if (ix.index instanceof PxAst.RangeExpr) {
                PxAst.RangeExpr re = (PxAst.RangeExpr) ix.index;
                return "px_slice(" + obj + ", " + emitValExpr(re.start, allFns, allCls, modAliases, locals, globals, superCls)
                        + ", " + emitValExpr(re.end, allFns, allCls, modAliases, locals, globals, superCls) + ")";
            }
            return "(" + obj + ").getIdx(" + emitValExpr(ix.index, allFns, allCls, modAliases, locals, globals, superCls) + ")";
        }
        if (e instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) e;
            if (m.object instanceof PxAst.IdentExpr) {
                String alias = ((PxAst.IdentExpr) m.object).name;
                CppModCtx ctx = TL_CTX.get();
                PxAnalyzer.ModuleUnit dep = ctx != null ? ctx.importedMod(alias) : null;
                if (dep != null) {
                    String dp = ctx.pfx(dep);
                    if (allFns.containsKey(dp + m.property)) {
                        return "PxVal([](const std::vector<PxVal>& _fa) -> PxVal { return px_fn_" + PxProjectCompiler.safeJavaId(dp + m.property) + "(_fa); })";
                    }
                    return cppId(dp + m.property);
                }
                if (modAliases.contains(alias)) return cppId(m.property);
            }
            return "(" + emitValExpr(m.object, allFns, allCls, modAliases, locals, globals, superCls)
                    + ").getProp(\"" + PxProjectCompiler.escJava(m.property) + "\")";
        }
        if (e instanceof PxAst.UnaryExpr) {
            PxAst.UnaryExpr u = (PxAst.UnaryExpr) e;
            String r = emitValExpr(u.right, allFns, allCls, modAliases, locals, globals, superCls);
            if (u.op == PxToken.Type.NOT) return "PxVal(!(" + r + ").toBool())";
            if (u.op == PxToken.Type.BIT_NOT) return "PxVal((int64_t)~(" + r + ").toInt())";
            return "(-(" + r + "))";
        }
        if (e instanceof PxAst.BinaryExpr) {
            PxAst.BinaryExpr b = (PxAst.BinaryExpr) e;
            String l = emitValExpr(b.left, allFns, allCls, modAliases, locals, globals, superCls);
            String r = emitValExpr(b.right, allFns, allCls, modAliases, locals, globals, superCls);
            if (b.op == PxToken.Type.NULL_COALESCE) return "([&]() -> PxVal { PxVal _l = " + l + "; return _l.k != PxVal::K_NULL ? _l : (" + r + "); })()";
            if (b.op == PxToken.Type.AND) return "PxVal((" + l + ").toBool() && (" + r + ").toBool())";
            if (b.op == PxToken.Type.OR) return "PxVal((" + l + ").toBool() || (" + r + ").toBool())";
            if (b.op == PxToken.Type.KW_IN) return "px_in(" + l + ", " + r + ")";
            return "(" + l + " " + cppOp(b.op) + " " + r + ")";
        }
        if (e instanceof PxAst.TernaryExpr) {
            PxAst.TernaryExpr t = (PxAst.TernaryExpr) e;
            return "((" + emitValExpr(t.condition, allFns, allCls, modAliases, locals, globals, superCls) + ").toBool() ? ("
                    + emitValExpr(t.thenExpr, allFns, allCls, modAliases, locals, globals, superCls) + ") : ("
                    + emitValExpr(t.elseExpr, allFns, allCls, modAliases, locals, globals, superCls) + "))";
        }
        if (e instanceof PxAst.LambdaExpr) {
            PxAst.LambdaExpr lm = (PxAst.LambdaExpr) e;
            Set<String> nl = new HashSet<String>(locals);
            StringBuilder lb = new StringBuilder("PxVal([=](const std::vector<PxVal>& _la) -> PxVal {\n");
            for (int i = 0; i < lm.params.size(); i++) {
                PxAst.Param p = lm.params.get(i);
                nl.add(p.name);
                String defE = p.defaultValue != null ? emitValExpr(p.defaultValue, allFns, allCls, modAliases, nl, globals, superCls) : "PxVal()";
                lb.append("    PxVal ").append(cppId(p.name)).append(" = (_la.size() > ").append(i)
                        .append(" ? _la[").append(i).append("] : ").append(defE).append(");\n");
            }
            if (lm.exprBody != null) {
                lb.append("    return ").append(emitValExpr(lm.exprBody, allFns, allCls, modAliases, nl, globals, superCls)).append(";\n})");
            } else {
                Set<String> lamParams = new HashSet<String>();
                for (PxAst.Param p : lm.params) lamParams.add(p.name);
                Set<String> lamPre = new HashSet<String>();
                collectFuncLocals(lm.blockBody, lamParams, locals, globals, lamPre);
                for (String lv : lamPre) {
                    nl.add(lv);
                    lb.append("    PxVal ").append(cppId(lv)).append(";\n");
                }
                emitValStmts(lm.blockBody, lb, "    ", allFns, allCls, modAliases, nl, globals, superCls);
                lb.append("    return PxVal();\n})");
            }
            return lb.toString();
        }
        if (e instanceof PxAst.CallExpr) {
            PxAst.CallExpr c = (PxAst.CallExpr) e;
            StringBuilder ab = new StringBuilder("{");
            for (int i = 0; i < c.args.size(); i++) {
                if (i > 0) ab.append(", ");
                ab.append(emitValExpr(c.args.get(i).value, allFns, allCls, modAliases, locals, globals, superCls));
            }
            ab.append("}");
            if (c.callee instanceof PxAst.MemberExpr) {
                PxAst.MemberExpr m = (PxAst.MemberExpr) c.callee;
                CppModCtx ctx = TL_CTX.get();
                if (m.object instanceof PxAst.SuperExpr && superCls != null && allCls.containsKey(superCls)) {
                    PxAst.ClassDecl sc = allCls.get(superCls);
                    for (PxAst.FunctionDecl md : sc.methods) {
                        if (md.name.equals(m.property)) {
                            return "px_m_" + PxProjectCompiler.safeJavaId(superCls) + "_"
                                    + PxProjectCompiler.safeJavaId(m.property) + "(_self, " + ab + ")";
                        }
                    }
                }
                if (m.object instanceof PxAst.IdentExpr) {
                    String on = ((PxAst.IdentExpr) m.object).name;
                    PxAnalyzer.ModuleUnit dep = ctx != null ? ctx.importedMod(on) : null;
                    if (dep != null || modAliases.contains(on)) {
                        String dp = dep != null ? ctx.pfx(dep) : "";
                        String qCls = allCls.containsKey(dp + m.property) ? (dp + m.property) : m.property;
                        if (allCls.containsKey(qCls)) return "px_new_" + PxProjectCompiler.safeJavaId(qCls) + "(" + ab + ")";
                        String qFn = allFns.containsKey(dp + m.property) ? (dp + m.property) : m.property;
                        if (allFns.containsKey(qFn)) return "px_fn_" + PxProjectCompiler.safeJavaId(qFn) + "(" + ab + ")";
                    }
                    if (CPP_MODULES.contains(on)) {
                        return "px_mod(\"" + PxProjectCompiler.escJava(on) + "\", \"" + PxProjectCompiler.escJava(m.property) + "\", " + ab + ")";
                    }
                }
                return "px_dispatch_obj(" + emitValExpr(m.object, allFns, allCls, modAliases, locals, globals, superCls)
                        + ", \"" + PxProjectCompiler.escJava(m.property) + "\", " + ab + ")";
            }
            if (c.callee instanceof PxAst.IdentExpr) {
                String fn = ((PxAst.IdentExpr) c.callee).name;
                CppModCtx ctx = TL_CTX.get();
                String qCls = ctx != null ? ctx.resolveCls(fn, allCls) : (allCls.containsKey(fn) ? fn : null);
                if (qCls != null) return "px_new_" + PxProjectCompiler.safeJavaId(qCls) + "(" + ab + ")";
                String qFn = ctx != null ? ctx.resolveFn(fn, allFns) : (allFns.containsKey(fn) ? fn : null);
                if (qFn != null && !locals.contains(fn)) return "px_fn_" + PxProjectCompiler.safeJavaId(qFn) + "(" + ab + ")";
                if (locals.contains(fn)) return "px_invoke(" + cppId(fn) + ", " + ab + ")";
                String gFn = ctx != null ? ctx.resolveGlobal(fn, globals) : (globals.contains(fn) ? fn : null);
                if (gFn != null) return "px_invoke(" + cppId(gFn) + ", " + ab + ")";
                return "px_builtin(\"" + PxProjectCompiler.escJava(fn) + "\", " + ab + ")";
            }
            return "px_invoke(" + emitValExpr(c.callee, allFns, allCls, modAliases, locals, globals, superCls) + ", " + ab + ")";
        }
        return "PxVal()";
    }

    private static void emitCppStmts(List<PxAst.Stmt> stmts, StringBuilder sb, String ind, Set<String> declared) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt) {
                PxAst.AssignStmt a = (PxAst.AssignStmt) s;
                String prefix = "";
                if (a.target instanceof PxAst.IdentExpr) {
                    String vn = ((PxAst.IdentExpr) a.target).name;
                    if (declared.add(vn)) {
                        prefix = (a.typeHint != null) ? (cppType(a.typeHint) + " ") : "auto ";
                    }
                }
                sb.append(ind).append(prefix).append(emitCppExpr(a.target)).append(" = ").append(emitCppExpr(a.value)).append(";\n");
            } else if (s instanceof PxAst.ReturnStmt) {
                PxAst.ReturnStmt r = (PxAst.ReturnStmt) s;
                sb.append(ind).append("return").append(r.value != null ? (" " + emitCppExpr(r.value)) : "").append(";\n");
            } else if (s instanceof PxAst.ForStmt) {
                PxAst.ForStmt f = (PxAst.ForStmt) s;
                Set<String> loopDec = new HashSet<String>(declared);
                loopDec.add(f.varName);
                if (f.iterable instanceof PxAst.RangeExpr) {
                    PxAst.RangeExpr re = (PxAst.RangeExpr) f.iterable;
                    sb.append(ind).append("for (int64_t ").append(f.varName).append(" = ").append(emitCppExpr(re.start))
                            .append("; ").append(f.varName).append(" <= ").append(emitCppExpr(re.end))
                            .append("; ++").append(f.varName).append(") {\n");
                    emitCppStmts(f.body, sb, ind + "    ", loopDec);
                    sb.append(ind).append("}\n");
                } else {
                    sb.append(ind).append("for (const auto& ").append(f.varName).append(" : ").append(emitCppExpr(f.iterable)).append(") {\n");
                    emitCppStmts(f.body, sb, ind + "    ", loopDec);
                    sb.append(ind).append("}\n");
                }
            } else if (s instanceof PxAst.WhileStmt) {
                PxAst.WhileStmt w = (PxAst.WhileStmt) s;
                sb.append(ind).append("while (").append(emitCppExpr(w.condition)).append(") {\n");
                emitCppStmts(w.body, sb, ind + "    ", new HashSet<String>(declared));
                sb.append(ind).append("}\n");
            } else if (s instanceof PxAst.IfStmt) {
                PxAst.IfStmt ifs = (PxAst.IfStmt) s;
                for (int i = 0; i < ifs.branches.size(); i++) {
                    PxAst.IfBranch b = ifs.branches.get(i);
                    sb.append(ind).append(i == 0 ? "if (" : "else if (").append(emitCppExpr(b.condition)).append(") {\n");
                    emitCppStmts(b.body, sb, ind + "    ", new HashSet<String>(declared));
                    sb.append(ind).append("}\n");
                }
                if (ifs.elseBranch != null) {
                    sb.append(ind).append("else {\n");
                    emitCppStmts(ifs.elseBranch, sb, ind + "    ", new HashSet<String>(declared));
                    sb.append(ind).append("}\n");
                }
            } else if (s instanceof PxAst.BreakStmt) {
                sb.append(ind).append("break;\n");
            } else if (s instanceof PxAst.ContinueStmt) {
                sb.append(ind).append("continue;\n");
            } else if (s instanceof PxAst.ExprStmt) {
                PxAst.Expr e = ((PxAst.ExprStmt) s).expr;
                if (e instanceof PxAst.CallExpr && ((PxAst.CallExpr) e).callee instanceof PxAst.IdentExpr) {
                    String fn = ((PxAst.IdentExpr) ((PxAst.CallExpr) e).callee).name;
                    if (("print".equals(fn) || "show".equals(fn) || "dikhao".equals(fn) || "likho".equals(fn) || "bolo".equals(fn)) && !((PxAst.CallExpr) e).args.isEmpty()) {
                        sb.append(ind).append("std::cout << ").append(emitCppExpr(((PxAst.CallExpr) e).args.get(0).value)).append(" << std::endl;\n");
                        continue;
                    }
                }
                sb.append(ind).append(emitCppExpr(e)).append(";\n");
            }
        }
    }

    private static String emitCppExpr(PxAst.Expr e) {
        if (e == null) return "0";
        if (e instanceof PxAst.LiteralExpr) {
            Object v = ((PxAst.LiteralExpr) e).value;
            if (v == null) return "0";
            if (v instanceof String) return "std::string(\"" + PxProjectCompiler.escJava((String) v) + "\")";
            if (v instanceof Boolean) return ((Boolean) v).booleanValue() ? "true" : "false";
            if (v instanceof Long) return v + "LL";
            return String.valueOf(v);
        }
        if (e instanceof PxAst.IdentExpr) return ((PxAst.IdentExpr) e).name;
        if (e instanceof PxAst.ListExpr) {
            PxAst.ListExpr le = (PxAst.ListExpr) e;
            StringBuilder lb = new StringBuilder("std::vector{");
            for (int i = 0; i < le.elements.size(); i++) {
                if (i > 0) lb.append(", ");
                lb.append(emitCppExpr(le.elements.get(i)));
            }
            return lb.append("}").toString();
        }
        if (e instanceof PxAst.UnaryExpr) {
            PxAst.UnaryExpr u = (PxAst.UnaryExpr) e;
            String op = u.op == PxToken.Type.NOT ? "!" : (u.op == PxToken.Type.BIT_NOT ? "~" : "-");
            return "(" + op + emitCppExpr(u.right) + ")";
        }
        if (e instanceof PxAst.BinaryExpr) {
            PxAst.BinaryExpr b = (PxAst.BinaryExpr) e;
            return "(" + emitCppExpr(b.left) + " " + cppOp(b.op) + " " + emitCppExpr(b.right) + ")";
        }
        if (e instanceof PxAst.TernaryExpr) {
            PxAst.TernaryExpr t = (PxAst.TernaryExpr) e;
            return "(" + emitCppExpr(t.condition) + " ? " + emitCppExpr(t.thenExpr) + " : " + emitCppExpr(t.elseExpr) + ")";
        }
        if (e instanceof PxAst.CallExpr) {
            PxAst.CallExpr c = (PxAst.CallExpr) e;
            String calleeName = emitCppExpr(c.callee);
            if (c.callee instanceof PxAst.IdentExpr) {
                String fn = ((PxAst.IdentExpr) c.callee).name;
                if ("sin".equals(fn) || "cos".equals(fn) || "tan".equals(fn) || "atan2".equals(fn)
                        || "sqrt".equals(fn) || "pow".equals(fn) || "abs".equals(fn)
                        || "floor".equals(fn) || "ceil".equals(fn) || "round".equals(fn)
                        || "log".equals(fn) || "exp".equals(fn)) {
                    calleeName = "std::" + fn;
                } else if ("min".equals(fn) || "max".equals(fn)) {
                    calleeName = "std::" + fn;
                }
            }
            StringBuilder cb = new StringBuilder(calleeName).append("(");
            for (int i = 0; i < c.args.size(); i++) {
                if (i > 0) cb.append(", ");
                cb.append(emitCppExpr(c.args.get(i).value));
            }
            return cb.append(")").toString();
        }
        return "0";
    }

    private static String cppType(String t) {
        if (t == null) return "int64_t";
        String base = t.trim().toLowerCase(java.util.Locale.US);
        int lt = base.indexOf('<');
        if (lt > 0) base = base.substring(0, lt).trim();
        if ("void".equals(base) || "shunya".equals(base)) return "void";
        if ("f32".equals(base)) return "float";
        if ("dec".equals(base) || "double".equals(base) || "float".equals(base) || "f64".equals(base) || "dashamlav".equals(base)) return "double";
        if ("flag".equals(base) || "bool".equals(base) || "boolean".equals(base)) return "bool";
        if ("text".equals(base) || "string".equals(base) || "str".equals(base) || "shabd".equals(base)) return "std::string";
        if ("num".equals(base) || "int".equals(base) || "i8".equals(base) || "i16".equals(base) || "i32".equals(base) || "i64".equals(base) || "long".equals(base) || "ank".equals(base)) return "int64_t";
        if ("tensor".equals(base) || "patra".equals(base) || "list".equals(base) || "soochi".equals(base) || "map".equals(base) || "naksha".equals(base) || "model".equals(base) || "jaal".equals(base) || "any".equals(base)) return "PxVal";
        return "int64_t";
    }

    static String cppOp(PxToken.Type t) {
        switch (t) {
        case PLUS: return "+"; case MINUS: return "-"; case STAR: return "*"; case SLASH: return "/";
        case PERCENT: return "%"; case EQ: return "=="; case NEQ: return "!="; case LT: return "<";
        case LTE: return "<="; case GT: return ">"; case GTE: return ">="; case AND: return "&&";
        case OR: return "||"; case BIT_AND: return "&"; case BIT_OR: return "|"; case BIT_XOR: return "^";
        case SHL: return "<<"; case SHR: return ">>"; default: return "+";
        }
    }
}