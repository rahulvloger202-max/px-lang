package com.primx.px.codegen;

import com.primx.px.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PxAotJavaEmitter {

    private static final Set<String> RUNTIME_MODULES = new HashSet<String>(Arrays.asList(
            "net", "http", "jaal", "json", "file", "fs", "faile", "db", "khata", "hw", "yantra",
            "sys", "sh", "crypto", "tantra", "gupt", "canvas", "chitra", "media", "awaz",
            "dialog", "sandesh", "timer", "samay", "android", "java", "server", "seva",
            "regex", "dt", "nav", "disha", "sock", "socket", "taar", "data", "stats", "aankda", "xml",
            "ml", "vec", "ai", "dimag", "game", "khel", "ws", "websocket"
    ));

    private static final class ResolvedClass {
        final PxAnalyzer.ModuleUnit mod;
        final PxAst.ClassDecl decl;

        ResolvedClass(PxAnalyzer.ModuleUnit mod, PxAst.ClassDecl decl) {
            this.mod = mod;
            this.decl = decl;
        }
    }

    private final String pkg;
    private final String appName;
    private final List<String> perms;
    private final PxAnalyzer.Result analysis;
    private final Map<String, Integer> modIds = new HashMap<String, Integer>();
    private final Set<String> entryFnNames = new HashSet<String>();
    private int uid = 0;

    public PxAotJavaEmitter(String pkg, String appName, List<String> perms, PxAnalyzer.Result analysis) {
        this.pkg = pkg;
        this.appName = appName;
        this.perms = perms;
        this.analysis = analysis;
        for (int i = 0; i < analysis.topoOrder.size(); i++) {
            PxAnalyzer.ModuleUnit u = analysis.topoOrder.get(i);
            modIds.put(u.key, Integer.valueOf(i));
        }
        if (analysis.entryModule != null) {
            entryFnNames.addAll(analysis.entryModule.functions.keySet());
        }
        for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
            for (PxAst.FunctionDecl f : sc.methods) entryFnNames.add(f.name);
        }
    }

    private static String escJava(String s) { return PxProjectCompiler.escJava(s); }
    private String safeId(String raw) { return PxProjectCompiler.safeJavaId(raw); }

    private ResolvedClass resolveClass(PxAnalyzer.ModuleUnit mod, String name) {
        if (mod == null || name == null || name.isEmpty()) return null;
        int dot = name.indexOf('.');
        if (dot > 0) {
            PxAnalyzer.ModuleUnit dep = mod.imports.get(name.substring(0, dot));
            if (dep != null) {
                PxAst.ClassDecl c = dep.classes.get(name.substring(dot + 1));
                if (c != null) return new ResolvedClass(dep, c);
            }
            return null;
        }
        PxAst.ClassDecl c = mod.classes.get(name);
        if (c != null) return new ResolvedClass(mod, c);
        if (analysis.entryModule != null && analysis.entryModule.classes.containsKey(name)) {
            return new ResolvedClass(analysis.entryModule, analysis.entryModule.classes.get(name));
        }
        return null;
    }

    private List<ResolvedClass> classChain(ResolvedClass rc) {
        List<ResolvedClass> chain = new ArrayList<ResolvedClass>();
        Set<String> guard = new HashSet<String>();
        ResolvedClass cur = rc;
        while (cur != null) {
            String k = cur.mod.key + ":" + cur.decl.name;
            if (!guard.add(k)) break;
            chain.add(0, cur);
            cur = cur.decl.superClass != null ? resolveClass(cur.mod, cur.decl.superClass) : null;
        }
        return chain;
    }

    private List<PxAst.FieldDecl> collectFields(ResolvedClass rc) {
        List<PxAst.FieldDecl> out = new ArrayList<PxAst.FieldDecl>();
        for (ResolvedClass c : classChain(rc)) out.addAll(c.decl.fields);
        return out;
    }

    private PxAst.FunctionDecl findClassMethod(ResolvedClass rc, String mName) {
        List<ResolvedClass> chain = classChain(rc);
        for (int i = chain.size() - 1; i >= 0; i--) {
            for (PxAst.FunctionDecl m : chain.get(i).decl.methods) {
                if (m.name.equals(mName)) return m;
            }
        }
        return null;
    }

    private String classKey(PxAnalyzer.ModuleUnit u, PxAst.ClassDecl cls) {
        return modPrefix(u) + safeId(cls.name);
    }

    private String modPrefix(PxAnalyzer.ModuleUnit u) {
        return (u == analysis.entryModule) ? "" : ("m" + modIds.get(u.key).intValue() + "_");
    }

    private String modScopeExpr(PxAnalyzer.ModuleUnit u) {
        return (u == analysis.entryModule) ? "rt.rootScope" : ("modScope_" + modIds.get(u.key).intValue());
    }

    public String emit() {
        StringBuilder sb = new StringBuilder(8192);
        sb.append("package ").append(pkg).append(";\n\n");
        sb.append("import android.app.Activity;\n");
        sb.append("import android.os.Bundle;\n");
        sb.append("import android.view.View;\n");
        sb.append("import android.view.ViewGroup;\n");
        sb.append("import android.widget.FrameLayout;\n");
        sb.append("import android.widget.LinearLayout;\n");
        sb.append("import android.widget.ScrollView;\n\n");
        sb.append("public class MainActivity extends Activity {\n");
        sb.append("    private PxRt rt;\n");

        for (PxAnalyzer.ModuleUnit u : analysis.topoOrder) {
            if (u != analysis.entryModule) {
                sb.append("    private PxRt.Scope modScope_").append(modIds.get(u.key).intValue()).append(";\n");
            }
        }

        sb.append("\n    @Override protected void onCreate(Bundle savedInstanceState) {\n");
        sb.append("        super.onCreate(savedInstanceState);\n");
        sb.append("        String[] perms = new String[] { ");
        for (int i = 0; i < perms.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append("\"").append(escJava(perms.get(i))).append("\"");
        }
        sb.append(" };\n");
        sb.append("        rt = new PxRt(this, perms, new PxRt.Dispatcher() {\n");
        sb.append("            @Override public Object call(String fn, Object... args) { return dispatchFn(fn, args); }\n");
        sb.append("            @Override public boolean renderScreen(String name) { return dispatchScreen(name); }\n");
        sb.append("            @Override public Object callObjMethod(PxRt.PxObj obj, String m, Object... args) { return dispatchObjByKey(obj, obj.classKey, m, args); }\n");
        sb.append("            @Override public Object callSuperMethod(PxRt.PxSuperRef sup, String m, Object... args) { return dispatchObjByKey(sup.instance, sup.superClassKey, m, args); }\n");
        sb.append("        });\n");
        if (PxCppCodeGen.hasBackgroundConfig(analysis.program)) {
            sb.append("        try { android.content.Intent _si = new android.content.Intent(this, PxService.class); if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(_si); else startService(_si); } catch (Throwable ignored) {}\n");
        }
        sb.append("        rt.configureSandbox(new String[] { ");
        for (int i = 0; i < analysis.allPermissions.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append("\"").append(escJava(analysis.allPermissions.get(i))).append("\"");
        }
        sb.append(" }, new String[] { ");
        for (int i = 0; i < analysis.deniedPermissions.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append("\"").append(escJava(analysis.deniedPermissions.get(i))).append("\"");
        }
        boolean permScreenOn = true;
        if (analysis.program != null && analysis.program.appConfig != null && analysis.program.appConfig.props.containsKey("perm_screen")) {
            PxAst.Expr pse = analysis.program.appConfig.props.get("perm_screen");
            if (pse instanceof PxAst.LiteralExpr && Boolean.FALSE.equals(((PxAst.LiteralExpr) pse).value)) permScreenOn = false;
        }
        sb.append(" }, ").append(analysis.strictMode).append(", ").append(permScreenOn).append(");\n");
        sb.append("        initModules();\n");
        int appBg = PxLiveWidgets.resolveAppBgColor(analysis.program);
        String firstScreen = analysis.allScreens.isEmpty() ? "" : analysis.allScreens.keySet().iterator().next();
        sb.append("        rt.setAppBg(").append(appBg).append(");\n");
        sb.append("        rt.startApp(\"").append(escJava(firstScreen)).append("\", \"").append(escJava(appName)).append("\");\n");
        if (entryFnNames.contains("main")) {
            sb.append("        rt.runAsync(\"main\", null);\n");
        }
        sb.append("    }\n\n");
        sb.append("    @Override public void onBackPressed() { if (rt == null || !rt.goBack()) super.onBackPressed(); }\n");
        sb.append("    @Override public void onRequestPermissionsResult(int rc, String[] ps, int[] gr) { super.onRequestPermissionsResult(rc, ps, gr); if (rt != null) rt.onPermResult(ps, gr); }\n");
        sb.append("    @Override protected void onResume() { super.onResume(); if (rt != null) rt.onLifecycle(\"onResume\"); }\n");
        sb.append("    @Override protected void onPause() { if (rt != null) rt.onLifecycle(\"onPause\"); super.onPause(); }\n");
        sb.append("    @Override protected void onActivityResult(int rq, int rs, android.content.Intent d) { super.onActivityResult(rq, rs, d); if (rt != null) rt.onActivityResult(rq, rs, d); }\n");
        sb.append("    @Override protected void onDestroy() { if (rt != null) rt.shutdown(); super.onDestroy(); }\n\n");

        // initModules
        sb.append("    private void initModules() {\n");
        for (PxAnalyzer.ModuleUnit u : analysis.topoOrder) {
            if (u != analysis.entryModule) {
                sb.append("        modScope_").append(modIds.get(u.key).intValue()).append(" = new PxRt.Scope(null, false);\n");
            }
            if (!u.program.topLevelStmts.isEmpty()) {
                sb.append("        {\n");
                sb.append("            final PxRt.Scope sc = ").append(modScopeExpr(u)).append(";\n");
                emitStmts(u.program.topLevelStmts, u, "sc", sb, "            ");
                sb.append("        }\n");
            }
        }
        sb.append("    }\n\n");

        // dispatchFn
        sb.append("    private Object dispatchFn(String fn, Object... args) {\n");
        for (String fnName : entryFnNames) {
            sb.append("        if (\"").append(escJava(fnName)).append("\".equals(fn)) return pxFn_")
                    .append(safeId(fnName)).append("(rt.activeScope(), args);\n");
        }
        sb.append("        return null;\n    }\n\n");

        // dispatchScreen
        sb.append("    private boolean dispatchScreen(String name) {\n");
        for (String scName : analysis.allScreens.keySet()) {
            sb.append("        if (\"").append(escJava(scName)).append("\".equals(name)) { renderScreen_")
                    .append(safeId(scName)).append("(); return true; }\n");
        }
        sb.append("        return false;\n    }\n\n");

        // dispatchObjByKey
        sb.append("    private Object dispatchObjByKey(PxRt.PxObj obj, String key, String method, Object... args) {\n");
        sb.append("        if (\"toMap\".equals(method)) { PxRt.PxMap m = new PxRt.PxMap(); m.putAll(obj.fields); return m; }\n");
        for (PxAnalyzer.ModuleUnit u : analysis.topoOrder) {
            for (PxAst.ClassDecl cls : u.program.classes) {
                String ck = classKey(u, cls);
                sb.append("        if (\"").append(escJava(ck)).append("\".equals(key)) {\n");
                List<ResolvedClass> chain = classChain(new ResolvedClass(u, cls));
                Set<String> emittedM = new HashSet<String>();
                for (int i = chain.size() - 1; i >= 0; i--) {
                    ResolvedClass owner = chain.get(i);
                    String ock = classKey(owner.mod, owner.decl);
                    for (PxAst.FunctionDecl m : owner.decl.methods) {
                        if (emittedM.add(m.name)) {
                            sb.append("            if (\"").append(escJava(m.name)).append("\".equals(method)) return pxMeth_")
                                    .append(ock).append("_").append(safeId(m.name)).append("(obj, args);\n");
                        }
                    }
                }
                sb.append("            throw new RuntimeException(\"Method '\" + method + \"' not found in \" + obj.className);\n");
                sb.append("        }\n");
            }
        }
        sb.append("        return null;\n    }\n\n");

        // Emit all classes & structs
        for (PxAnalyzer.ModuleUnit u : analysis.topoOrder) {
            for (PxAst.ClassDecl cls : u.program.classes) {
                emitClass(cls, u, sb);
            }
        }

        // Emit all module functions
        for (PxAnalyzer.ModuleUnit u : analysis.topoOrder) {
            String pfx = modPrefix(u);
            for (PxAst.FunctionDecl f : u.program.functions) {
                emitFunction(f, u, pfx, sb);
            }
        }

        // Emit all screens and screen methods
        for (PxAnalyzer.ModuleUnit u : analysis.topoOrder) {
            for (PxAst.ScreenDecl sc : u.program.screens) {
                for (PxAst.FunctionDecl f : sc.methods) {
                    emitFunction(f, u, "", sb);
                }
                emitScreen(sc, u, sb);
            }
        }

        sb.append("}\n");
        return sb.toString();
    }

    private void emitFunction(PxAst.FunctionDecl f, PxAnalyzer.ModuleUnit mod, String pfx, StringBuilder sb) {
        sb.append("    private Object pxFn_").append(pfx).append(safeId(f.name))
                .append("(final PxRt.Scope _p, Object... _a) {\n");
        sb.append("        final PxRt.Scope sc = new PxRt.Scope(_p, false);\n");
        for (int i = 0; i < f.params.size(); i++) {
            PxAst.Param p = f.params.get(i);
            String defExpr = p.defaultValue != null ? emitExpr(p.defaultValue, mod, "sc") : "Long.valueOf(0L)";
            sb.append("        sc.def(\"").append(escJava(p.name)).append("\", (_a.length > ").append(i)
                    .append(" && _a[").append(i).append("] != PxRt.UNSET) ? _a[").append(i).append("] : ").append(defExpr).append(");\n");
        }
        if (f.isNative) {
            emitNativeBridgeGuard(f, pfx + safeId(f.name), sb, "        ");
        }
        emitStmts(f.body, mod, "sc", sb, "        ");
        if (!alwaysReturns(f.body)) sb.append("        return null;\n");
        sb.append("    }\n\n");
    }

    private void emitNativeBridgeGuard(PxAst.FunctionDecl f, String jniName, StringBuilder sb, String ind) {
        StringBuilder call = new StringBuilder("PxNative.").append(jniName).append("(");
        for (int i = 0; i < f.params.size(); i++) {
            if (i > 0) call.append(", ");
            PxAst.Param p = f.params.get(i);
            String g = "sc.get(\"" + escJava(p.name) + "\")";
            String pt = p.typeName;
            if ("dec".equals(pt) || "double".equals(pt)) call.append("PxRt.toDouble(").append(g).append(")");
            else if ("flag".equals(pt) || "bool".equals(pt)) call.append("PxRt.toBool(").append(g).append(")");
            else if ("text".equals(pt) || "string".equals(pt)) call.append("PxRt.toStr(").append(g).append(")");
            else call.append("PxRt.toLong(").append(g).append(")");
        }
        call.append(")");
        String rt = f.returnType;
        sb.append(ind).append("if (PxNative.isLoaded()) {\n");
        if ("void".equals(rt)) {
            sb.append(ind).append("    ").append(call).append("; return null;\n");
        } else if ("dec".equals(rt) || "double".equals(rt)) {
            sb.append(ind).append("    return Double.valueOf(").append(call).append(");\n");
        } else if ("flag".equals(rt) || "bool".equals(rt)) {
            sb.append(ind).append("    return Boolean.valueOf(").append(call).append(");\n");
        } else if ("text".equals(rt) || "string".equals(rt)) {
            sb.append(ind).append("    return ").append(call).append(";\n");
        } else {
            sb.append(ind).append("    return Long.valueOf(").append(call).append(");\n");
        }
        sb.append(ind).append("}\n");
    }

    private void emitClass(PxAst.ClassDecl cls, PxAnalyzer.ModuleUnit mod, StringBuilder sb) {
        ResolvedClass rc = new ResolvedClass(mod, cls);
        String ck = classKey(mod, cls);
        List<ResolvedClass> chain = classChain(rc);
        sb.append("    private PxRt.PxObj pxNew_").append(ck).append("(Object... _a) {\n");
        sb.append("        final PxRt.PxObj _o = new PxRt.PxObj(\"").append(escJava(cls.name)).append("\", \"")
                .append(escJava(ck)).append("\", new String[] { ");
        for (int i = chain.size() - 1; i >= 0; i--) {
            if (i < chain.size() - 1) sb.append(", ");
            sb.append("\"").append(escJava(chain.get(i).decl.name)).append("\"");
        }
        sb.append(" });\n");
        List<String> fieldNames = new ArrayList<String>();
        for (int i = 0; i < chain.size(); i++) {
            ResolvedClass c = chain.get(i);
            String cScope = modScopeExpr(c.mod);
            for (PxAst.FieldDecl f : c.decl.fields) {
                String defE = f.defaultValue != null ? emitExpr(f.defaultValue, c.mod, cScope) : "null";
                sb.append("        _o.fields.put(\"").append(escJava(f.name)).append("\", ").append(defE).append(");\n");
                fieldNames.add(f.name);
            }
        }
        ResolvedClass initOwner = null;
        for (int i = chain.size() - 1; i >= 0; i--) {
            for (PxAst.FunctionDecl m : chain.get(i).decl.methods) {
                if ("init".equals(m.name)) { initOwner = chain.get(i); break; }
            }
            if (initOwner != null) break;
        }
        if (initOwner != null) {
            sb.append("        pxMeth_").append(classKey(initOwner.mod, initOwner.decl)).append("_init(_o, _a);\n");
        } else {
            for (int i = 0; i < fieldNames.size(); i++) {
                sb.append("        if (_a.length > ").append(i).append(" && _a[").append(i).append("] != PxRt.UNSET) _o.fields.put(\"")
                        .append(escJava(fieldNames.get(i))).append("\", _a[").append(i).append("]);\n");
            }
        }
        sb.append("        return _o;\n    }\n\n");

        for (PxAst.FunctionDecl m : cls.methods) {
            sb.append("    private Object pxMeth_").append(ck).append("_").append(safeId(m.name))
                    .append("(final PxRt.PxObj _this, Object... _a) {\n");
            sb.append("        final PxRt.Scope sc = new PxRt.Scope(").append(modScopeExpr(mod)).append(", false);\n");
            sb.append("        sc.def(\"this\", _this);\n");
            if (cls.superClass != null) {
                ResolvedClass supRc = resolveClass(mod, cls.superClass);
                if (supRc != null) {
                    sb.append("        sc.def(\"__super__\", new PxRt.PxSuperRef(_this, \"")
                            .append(escJava(classKey(supRc.mod, supRc.decl))).append("\"));\n");
                }
            }
            for (int i = 0; i < m.params.size(); i++) {
                PxAst.Param p = m.params.get(i);
                String defExpr = p.defaultValue != null ? emitExpr(p.defaultValue, mod, "sc") : "Long.valueOf(0L)";
                sb.append("        sc.def(\"").append(escJava(p.name)).append("\", _a.length > ").append(i)
                        .append(" && _a[").append(i).append("] != PxRt.UNSET ? _a[").append(i).append("] : ").append(defExpr).append(");\n");
            }
            emitStmts(m.body, mod, "sc", sb, "        ");
            if (!alwaysReturns(m.body)) sb.append("        return null;\n");
            sb.append("    }\n\n");
        }
    }

    private void emitScreen(PxAst.ScreenDecl screen, PxAnalyzer.ModuleUnit mod, StringBuilder sb) {
        List<PxAst.UiWidget> topBars = new ArrayList<PxAst.UiWidget>();
        List<PxAst.UiWidget> bottomBars = new ArrayList<PxAst.UiWidget>();
        List<PxAst.UiWidget> fabs = new ArrayList<PxAst.UiWidget>();
        List<PxAst.UiItem> bodyItems = new ArrayList<PxAst.UiItem>();
        boolean hasOwnScroll = false;

        for (PxAst.UiItem item : screen.items) {
            if (item instanceof PxAst.UiWidget) {
                PxAst.UiWidget w = (PxAst.UiWidget) item;
                if ("topbar".equals(w.widgetType) || "appbar".equals(w.widgetType)) { topBars.add(w); continue; }
                if ("bottombar".equals(w.widgetType) || "navbar".equals(w.widgetType)) { bottomBars.add(w); continue; }
                if ("fab".equals(w.widgetType)) { fabs.add(w); continue; }
                if ("scroll".equals(w.widgetType) || "list".equals(w.widgetType)) hasOwnScroll = true;
            }
            bodyItems.add(item);
        }

        sb.append("    private void renderScreen_").append(safeId(screen.name)).append("() {\n");
        int scrBg = PxLiveWidgets.resolveScreenBgColor(analysis.program, screen);
        sb.append("        final PxRt.Scope sc = rt.beginScreenScope(\"").append(escJava(screen.name)).append("\");\n");
        sb.append("        rt.setScreenBg(").append(scrBg).append(");\n");
        for (PxAst.AssignStmt st : screen.states) {
            if (st.target instanceof PxAst.IdentExpr) {
                String vn = ((PxAst.IdentExpr) st.target).name;
                sb.append("        rt.defState(sc, \"").append(escJava(vn)).append("\", ")
                        .append(emitExpr(st.value, mod, "sc")).append(");\n");
            }
        }
        sb.append("        final ViewGroup _body = rt.beginScaffold(").append(!topBars.isEmpty()).append(", ")
                .append(!bottomBars.isEmpty()).append(", ").append(hasOwnScroll).append(");\n");

        for (PxAst.UiWidget tb : topBars) {
            String v = emitWidgetBuild(tb, mod, "sc", sb, "        ", false, false, null);
            sb.append("        rt.addTopBar(").append(v).append(");\n");
        }
        emitUiItems(bodyItems, mod, "sc", "_body", sb, "        ", false, false);
        for (PxAst.UiWidget bb : bottomBars) {
            String v = emitWidgetBuild(bb, mod, "sc", sb, "        ", false, false, null);
            sb.append("        rt.addBottomBar(").append(v).append(");\n");
        }
        for (PxAst.UiWidget fab : fabs) {
            String v = emitWidgetBuild(fab, mod, "sc", sb, "        ", false, true, null);
            sb.append("        rt.addFab(").append(v).append(");\n");
        }
        sb.append("        rt.finishScaffold();\n    }\n\n");
    }

    private void emitUiItems(List<PxAst.UiItem> items, PxAnalyzer.ModuleUnit mod, String scVar,
                             String parentVar, StringBuilder sb, String ind, boolean inRow, boolean inStack) {
        if (items == null) return;
        for (PxAst.UiItem item : items) {
            if (item instanceof PxAst.UiWidget) {
                emitWidgetBuild((PxAst.UiWidget) item, mod, scVar, sb, ind, inRow, inStack, parentVar);
            } else if (item instanceof PxAst.UiIf) {
                emitUiIf((PxAst.UiIf) item, mod, scVar, parentVar, sb, ind, inRow);
            } else if (item instanceof PxAst.UiFor) {
                emitUiFor((PxAst.UiFor) item, mod, scVar, parentVar, sb, ind, inRow);
            }
        }
    }

    private void emitUiIf(PxAst.UiIf uif, PxAnalyzer.ModuleUnit mod, String scVar, String parentVar,
                          StringBuilder sb, String ind, boolean inRow) {
        int n = uid++;
        String slotP = "_sp" + n;
        sb.append(ind).append("rt.mountIf(").append(parentVar).append(", ").append(inRow).append(", new PxRt.SlotRenderer() {\n");
        sb.append(ind).append("    @Override public void render(final ViewGroup ").append(slotP).append(") {\n");
        for (int i = 0; i < uif.branches.size(); i++) {
            PxAst.UiBranch b = uif.branches.get(i);
            sb.append(ind).append("        ").append(i == 0 ? "if (" : "} else if (")
                    .append("PxRt.toBool(").append(emitExpr(b.condition, mod, scVar)).append(")) {\n");
            String bs = "_ifSc" + (uid++);
            sb.append(ind).append("            final PxRt.Scope ").append(bs).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
            emitUiItems(b.body, mod, bs, slotP, sb, ind + "            ", inRow, false);
        }
        if (uif.elseBranch != null) {
            sb.append(ind).append("        } else {\n");
            String es = "_elSc" + (uid++);
            sb.append(ind).append("            final PxRt.Scope ").append(es).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
            emitUiItems(uif.elseBranch, mod, es, slotP, sb, ind + "            ", inRow, false);
        }
        sb.append(ind).append("        }\n");
        sb.append(ind).append("    }\n").append(ind).append("});\n");
    }

    private void emitUiFor(PxAst.UiFor uf, PxAnalyzer.ModuleUnit mod, String scVar, String parentVar,
                           StringBuilder sb, String ind, boolean inRow) {
        int n = uid++;
        String slotP = "_fp" + n, itemV = "_fi" + n, itemSc = "_fSc" + n;
        sb.append(ind).append("rt.mountFor(").append(parentVar).append(", ").append(inRow).append(", new PxRt.ExprFn() {\n");
        sb.append(ind).append("    @Override public Object eval() { return ").append(emitExpr(uf.iterable, mod, scVar)).append("; }\n");
        sb.append(ind).append("}, new PxRt.ItemRenderer() {\n");
        sb.append(ind).append("    @Override public void render(final ViewGroup ").append(slotP).append(", final Object ").append(itemV).append(") {\n");
        sb.append(ind).append("        final PxRt.Scope ").append(itemSc).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
        sb.append(ind).append("        ").append(itemSc).append(".def(\"").append(escJava(uf.varName)).append("\", ").append(itemV).append(");\n");
        emitUiItems(uf.body, mod, itemSc, slotP, sb, ind + "        ", inRow, false);
        sb.append(ind).append("    }\n").append(ind).append("});\n");
    }

    private String emitWidgetBuild(PxAst.UiWidget w, PxAnalyzer.ModuleUnit mod, String scVar,
                                   StringBuilder sb, String ind, boolean inRow, boolean inStack, String attachParent) {
        String wt = w.widgetType;
        String v = "_w" + (uid++);

        if ("topbar".equals(wt) || "appbar".equals(wt) || "bottombar".equals(wt) || "navbar".equals(wt)) {
            boolean isTop = "topbar".equals(wt) || "appbar".equals(wt);
            sb.append(ind).append("final LinearLayout ").append(v).append(" = rt.wBar(").append(isTop).append(", ")
                    .append(propStr(w, "bg", mod, scVar, "#161B22")).append(");\n");
            if (!w.positionalArgs.isEmpty() && w.children.isEmpty()) {
                String tv = "_wt" + (uid++);
                sb.append(ind).append("final View ").append(tv).append(" = rt.wText(\"#F0F6FC\", 18, true, ")
                        .append(wrapExprFn(w.positionalArgs.get(0), mod, scVar)).append(");\n");
                sb.append(ind).append("rt.addBarChild(").append(v).append(", ").append(tv).append(", ").append(isTop).append(", \"text\", true);\n");
            }
            for (int i = 0; i < w.children.size(); i++) {
                PxAst.UiItem ci = w.children.get(i);
                if (ci instanceof PxAst.UiWidget) {
                    PxAst.UiWidget cw = (PxAst.UiWidget) ci;
                    String cv = emitWidgetBuild(cw, mod, scVar, sb, ind, true, false, null);
                    sb.append(ind).append("rt.addBarChild(").append(v).append(", ").append(cv).append(", ")
                            .append(isTop).append(", \"").append(escJava(cw.widgetType)).append("\", ")
                            .append(i == w.children.size() - 1).append(");\n");
                }
            }
        } else if ("list".equals(wt)) {
            PxAst.Expr dataExpr = null;
            String itemVar = "item";
            List<PxAst.UiItem> rowItems = null;
            if (!w.positionalArgs.isEmpty()) {
                dataExpr = w.positionalArgs.get(0);
                PxAst.Expr ve = w.props.containsKey("var") ? w.props.get("var") : w.props.get("as");
                if (ve instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) ve).value instanceof String) {
                    itemVar = ((String) ((PxAst.LiteralExpr) ve).value).trim();
                }
                rowItems = w.children;
            } else if (w.children.size() == 1 && w.children.get(0) instanceof PxAst.UiFor) {
                PxAst.UiFor uf = (PxAst.UiFor) w.children.get(0);
                dataExpr = uf.iterable;
                itemVar = uf.varName;
                rowItems = uf.body;
            }
            if (dataExpr != null && rowItems != null) {
                int n = uid++;
                String rowP = "_lp" + n, rowIt = "_li" + n, rowIdx = "_lx" + n, rowSc = "_lSc" + n;
                sb.append(ind).append("final View ").append(v).append(" = rt.wList(")
                        .append(propInt(w, "gap", mod, scVar, 0)).append(", ")
                        .append(wrapExprFn(dataExpr, mod, scVar)).append(", new PxRt.ListRowRenderer() {\n");
                sb.append(ind).append("    @Override public void render(final ViewGroup ").append(rowP)
                        .append(", final Object ").append(rowIt).append(", final int ").append(rowIdx).append(") {\n");
                sb.append(ind).append("        final PxRt.Scope ").append(rowSc).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
                sb.append(ind).append("        ").append(rowSc).append(".def(\"").append(escJava(itemVar)).append("\", ").append(rowIt).append(");\n");
                if (!"index".equals(itemVar)) {
                    sb.append(ind).append("        ").append(rowSc).append(".def(\"index\", Long.valueOf(").append(rowIdx).append("));\n");
                }
                emitUiItems(rowItems, mod, rowSc, rowP, sb, ind + "        ", false, false);
                sb.append(ind).append("    }\n").append(ind).append("});\n");
            } else {
                String inner = "_si" + (uid++);
                sb.append(ind).append("final ScrollView ").append(v).append(" = rt.wScroll();\n");
                sb.append(ind).append("final LinearLayout ").append(inner).append(" = rt.scrollInner(").append(v).append(");\n");
                emitUiItems(w.children, mod, scVar, inner, sb, ind, false, false);
            }
        } else if ("scroll".equals(wt)) {
            String inner = "_si" + (uid++);
            sb.append(ind).append("final ScrollView ").append(v).append(" = rt.wScroll();\n");
            sb.append(ind).append("final LinearLayout ").append(inner).append(" = rt.scrollInner(").append(v).append(");\n");
            emitUiItems(w.children, mod, scVar, inner, sb, ind, false, false);
        } else if ("grid".equals(wt)) {
            String cols = !w.positionalArgs.isEmpty() ? ("PxRt.toInt(" + emitExpr(w.positionalArgs.get(0), mod, scVar) + ")") : propInt(w, "cols", mod, scVar, 2);
            String gap = propInt(w, "gap", mod, scVar, 8);
            if (w.children.size() == 1 && w.children.get(0) instanceof PxAst.UiFor) {
                PxAst.UiFor uf = (PxAst.UiFor) w.children.get(0);
                int n = uid++;
                String gp = "_gp" + n, gi = "_gi" + n, gSc = "_gSc" + n;
                sb.append(ind).append("final LinearLayout ").append(v).append(" = rt.wGridFor(").append(cols).append(", ").append(gap)
                        .append(", ").append(wrapExprFn(uf.iterable, mod, scVar)).append(", new PxRt.ItemRenderer() {\n")
                        .append(ind).append("    @Override public void render(final ViewGroup ").append(gp).append(", final Object ").append(gi).append(") {\n")
                        .append(ind).append("        final PxRt.Scope ").append(gSc).append(" = new PxRt.Scope(").append(scVar).append(", false);\n")
                        .append(ind).append("        ").append(gSc).append(".def(\"").append(escJava(uf.varName)).append("\", ").append(gi).append(");\n");
                emitUiItems(uf.body, mod, gSc, gp, sb, ind + "        ", false, false);
                sb.append(ind).append("    }\n").append(ind).append("});\n");
            } else {
                sb.append(ind).append("final LinearLayout ").append(v).append(" = rt.wBox(false, false, \"#00000000\", false, 0);\n");
                emitUiItems(w.children, mod, scVar, v, sb, ind, false, false);
                sb.append(ind).append("rt.packGrid(").append(v).append(", ").append(cols).append(", ").append(gap).append(");\n");
            }
        } else if ("stack".equals(wt) || "overlay".equals(wt)) {
            sb.append(ind).append("final FrameLayout ").append(v).append(" = rt.wStack();\n");
            emitUiItems(w.children, mod, scVar, v, sb, ind, false, true);
        } else if ("row".equals(wt) || "col".equals(wt) || "card".equals(wt) || "box".equals(wt)) {
            boolean isRow = "row".equals(wt), isCard = "card".equals(wt);
            String gapExpr = propInt(w, "gap", mod, scVar, isRow ? 8 : 0);
            sb.append(ind).append("final LinearLayout ").append(v).append(" = rt.wBox(").append(isRow).append(", ")
                    .append(isCard).append(", ").append(propStr(w, "bg", mod, scVar, "#161B22")).append(", ")
                    .append(w.props.containsKey("bg")).append(", ").append(propInt(w, "radius", mod, scVar, 14)).append(");\n");
            emitUiItems(w.children, mod, scVar, v, sb, ind, isRow, false);
            sb.append(ind).append("rt.finishBoxGaps(").append(v).append(", ").append(isRow).append(", ").append(gapExpr).append(");\n");
        } else if ("input".equals(wt)) {
            String bindVar = (!w.positionalArgs.isEmpty() && w.positionalArgs.get(0) instanceof PxAst.IdentExpr)
                    ? ((PxAst.IdentExpr) w.positionalArgs.get(0)).name : "";
            sb.append(ind).append("final View ").append(v).append(" = rt.wInput(").append(scVar).append(", \"")
                    .append(escJava(bindVar)).append("\", ").append(propStr(w, "hint", mod, scVar, "")).append(", ")
                    .append(propBool(w, "multiline", mod, scVar, false)).append(", ")
                    .append(propInt(w, "lines", mod, scVar, 1)).append(");\n");
        } else if ("button".equals(wt) || "btn".equals(wt)) {
            String lblFn = !w.positionalArgs.isEmpty()
                    ? wrapExprFn(w.positionalArgs.get(0), mod, scVar)
                    : "new PxRt.ExprFn() { @Override public Object eval() { return \"Button\"; } }";
            sb.append(ind).append("final View ").append(v).append(" = rt.wButton(")
                    .append(propStr(w, "bg", mod, scVar, "#238636")).append(", ")
                    .append(propStr(w, "color", mod, scVar, "#FFFFFF")).append(", ")
                    .append(propInt(w, "size", mod, scVar, 14)).append(", ")
                    .append(propInt(w, "radius", mod, scVar, 14)).append(", ").append(lblFn).append(");\n");
        } else if ("icon".equals(wt) || "fab".equals(wt)) {
            boolean isFab = "fab".equals(wt);
            String icName = !w.positionalArgs.isEmpty()
                    ? ("PxRt.toStr(" + emitExpr(w.positionalArgs.get(0), mod, scVar) + ")")
                    : propStr(w, "icon", mod, scVar, isFab ? "add" : "star");
            sb.append(ind).append("final View ").append(v).append(" = rt.wIcon(").append(icName).append(", ")
                    .append(propStr(w, "color", mod, scVar, "#FFFFFF")).append(", ")
                    .append(propStr(w, "bg", mod, scVar, "#2962FF")).append(", ")
                    .append(w.props.containsKey("bg")).append(", ")
                    .append(propInt(w, "size", mod, scVar, isFab ? 56 : 36)).append(", ").append(isFab).append(");\n");
        } else if ("image".equals(wt) || "img".equals(wt)) {
            PxAst.Expr srcE = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : w.props.get("src");
            String srcFn = srcE != null ? wrapExprFn(srcE, mod, scVar) : "null";
            sb.append(ind).append("final View ").append(v).append(" = rt.wImage(")
                    .append(propInt(w, "height", mod, scVar, 200)).append(", ").append(srcFn).append(");\n");
        } else if ("video".equals(wt)) {
            PxAst.Expr srcE = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : w.props.get("src");
            String srcFn = srcE != null ? wrapExprFn(srcE, mod, scVar) : "null";
            sb.append(ind).append("final View ").append(v).append(" = rt.wVideo(")
                    .append(propInt(w, "height", mod, scVar, 230)).append(", ").append(srcFn).append(");\n");
        } else if ("canvas".equals(wt)) {
            String touchAct = w.events.containsKey("touch") ? wrapTouchAction(w.events.get("touch"), mod, scVar, ind) : "null";
            sb.append(ind).append("final View ").append(v).append(" = rt.wCanvas(")
                    .append(propStr(w, "bg", mod, scVar, "#0D1117")).append(", ")
                    .append(propInt(w, "height", mod, scVar, 260)).append(", ")
                    .append(propInt(w, "radius", mod, scVar, 16)).append(", ").append(touchAct).append(");\n");
        } else if ("toggle".equals(wt)) {
            String lbl = !w.positionalArgs.isEmpty() ? ("PxRt.toStr(" + emitExpr(w.positionalArgs.get(0), mod, scVar) + ")") : "\"\"";
            String chg = w.events.containsKey("change") ? wrapAction(w.events.get("change"), mod, scVar, ind) : "null";
            sb.append(ind).append("final View ").append(v).append(" = rt.wToggle(").append(lbl).append(", ")
                    .append(propBool(w, "value", mod, scVar, false)).append(", ").append(chg).append(");\n");
        } else if ("slider".equals(wt) || "bar".equals(wt)) {
            String chg = ("slider".equals(wt) && w.events.containsKey("change"))
                    ? wrapIntAction(w.events.get("change"), mod, scVar, ind) : "null";
            sb.append(ind).append("final View ").append(v).append(" = rt.wSlider(").append("slider".equals(wt)).append(", ")
                    .append(propInt(w, "max", mod, scVar, 100)).append(", ").append(propInt(w, "value", mod, scVar, 0))
                    .append(", ").append(chg).append(");\n");
        } else if ("web".equals(wt) || "webview".equals(wt) || "flutter".equals(wt)) {
            PxAst.Expr srcE = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : w.props.get("src");
            String u = srcE != null ? ("PxRt.toStr(" + emitExpr(srcE, mod, scVar) + ")") : "\"\"";
            sb.append(ind).append("final View ").append(v).append(" = rt.wWeb(")
                    .append(propInt(w, "height", mod, scVar, 360)).append(", ").append(u).append(");\n");
        } else if ("xml".equals(wt)) {
            PxAst.Expr srcE = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : w.props.get("src");
            String xFn = srcE != null ? wrapExprFn(srcE, mod, scVar) : "null";
            sb.append(ind).append("final View ").append(v).append(" = rt.wXml(").append(xFn).append(");\n");
        } else if ("spacer".equals(wt)) {
            sb.append(ind).append("final View ").append(v).append(" = rt.wSpacer(").append(inRow).append(", ")
                    .append(propInt(w, "size", mod, scVar, 12)).append(");\n");
        } else if ("divider".equals(wt)) {
            sb.append(ind).append("final View ").append(v).append(" = rt.wDivider(")
                    .append(propStr(w, "color", mod, scVar, "#30363D")).append(");\n");
        } else if ("hero".equals(wt)) {
            PxAst.Expr tE = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : null;
            PxAst.Expr sE = w.props.get("subtitle");
            sb.append(ind).append("final LinearLayout ").append(v).append(" = rt.wHero(")
                    .append(propStr(w, "gradient", mod, scVar, w.props.containsKey("bg") ? "" : "#2563EB,#7C3AED")).append(", ")
                    .append(propStr(w, "bg", mod, scVar, "#2563EB")).append(", ")
                    .append(propInt(w, "radius", mod, scVar, 18)).append(", ")
                    .append(propInt(w, "shadow", mod, scVar, 6)).append(", ")
                    .append(propInt(w, "padding", mod, scVar, 20)).append(", ")
                    .append(tE != null ? wrapExprFn(tE, mod, scVar) : "null").append(", ")
                    .append(sE != null ? wrapExprFn(sE, mod, scVar) : "null").append(");\n");
            emitUiItems(w.children, mod, scVar, v, sb, ind, false, false);
        } else if ("avatar".equals(wt)) {
            PxAst.Expr sE = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : w.props.get("src");
            sb.append(ind).append("final View ").append(v).append(" = rt.wAvatar(")
                    .append(sE != null ? wrapExprFn(sE, mod, scVar) : "null").append(", ")
                    .append(propStr(w, "bg", mod, scVar, "#2563EB")).append(", ")
                    .append(propStr(w, "color", mod, scVar, "#FFFFFF")).append(", ")
                    .append(propInt(w, "size", mod, scVar, 48)).append(");\n");
        } else if ("tabs".equals(wt)) {
            PxAst.Expr itE = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : null;
            PxAst.Expr acE = w.props.containsKey("active") ? w.props.get("active") : w.props.get("value");
            String chg = w.events.containsKey("change") ? wrapTabAction(w.events.get("change"), mod, scVar, ind) : "null";
            sb.append(ind).append("final View ").append(v).append(" = rt.wTabs(")
                    .append(itE != null ? wrapExprFn(itE, mod, scVar) : "null").append(", ")
                    .append(acE != null ? wrapExprFn(acE, mod, scVar) : "null").append(", ")
                    .append(propStr(w, "bg", mod, scVar, "#2563EB")).append(", ")
                    .append(chg).append(");\n");
        } else if ("chip".equals(wt) || "badge".equals(wt)) {
            boolean isBadge = "badge".equals(wt);
            PxAst.Expr tE = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : null;
            String tFn = tE != null ? wrapExprFn(tE, mod, scVar) : "null";
            sb.append(ind).append("final View ").append(v).append(" = rt.wChip(").append(isBadge).append(", ")
                    .append(propStr(w, "bg", mod, scVar, isBadge ? "#E74C3C" : "#21262D")).append(", ")
                    .append(propStr(w, "color", mod, scVar, isBadge ? "#FFFFFF" : "#C9D1D9")).append(", ")
                    .append(propStr(w, "border", mod, scVar, "#30363D")).append(", ")
                    .append(propInt(w, "size", mod, scVar, isBadge ? 11 : 13)).append(", ")
                    .append(propInt(w, "radius", mod, scVar, 12)).append(", ").append(tFn).append(");\n");
        } else {
            PxAst.Expr tE = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : null;
            sb.append(ind).append("final View ").append(v).append(" = rt.wText(")
                    .append(propStr(w, "color", mod, scVar, "#F0F6FC")).append(", ")
                    .append(propInt(w, "size", mod, scVar, 15)).append(", ")
                    .append(propBool(w, "bold", mod, scVar, false)).append(", ")
                    .append(tE != null ? wrapExprFn(tE, mod, scVar) : "null").append(");\n");
        }

        List<PxAst.Stmt> tapBody = w.events.get("tap") != null ? w.events.get("tap") : w.events.get("click");
        String tapAct = (tapBody != null && !tapBody.isEmpty()) ? wrapAction(tapBody, mod, scVar, ind) : "null";
        String wSpec = w.props.containsKey("width") ? propStr(w, "width", mod, scVar, "") : "\"\"";
        String hSpec = w.props.containsKey("height") ? propInt(w, "height", mod, scVar, 0) : "0";
        String idSpec = w.props.containsKey("id") ? propStr(w, "id", mod, scVar, "") : "\"\"";

        sb.append(ind).append("rt.attachWidget(").append(attachParent != null ? attachParent : "null").append(", ")
                .append(v).append(", \"").append(escJava(wt)).append("\", ").append(inRow).append(", ").append(inStack)
                .append(", ").append(idSpec).append(", ").append(wSpec).append(", ").append(hSpec).append(", ")
                .append(tapAct).append(");\n");
        if (w.props.containsKey("padding") || w.props.containsKey("margin") || w.props.containsKey("align")
                || w.props.containsKey("border") || w.props.containsKey("font")
                || w.props.containsKey("opacity") || w.props.containsKey("visible")) {
            sb.append(ind).append("rt.styleView(").append(v).append(", ")
                    .append(w.props.containsKey("padding") ? propInt(w, "padding", mod, scVar, 0) : "-1").append(", ")
                    .append(w.props.containsKey("margin") ? propInt(w, "margin", mod, scVar, 0) : "-1").append(", ")
                    .append(propStr(w, "align", mod, scVar, "")).append(", ")
                    .append(propStr(w, "border", mod, scVar, "")).append(", ")
                    .append(propStr(w, "bg", mod, scVar, "")).append(", ")
                    .append(propInt(w, "radius", mod, scVar, 12)).append(", ")
                    .append(propStr(w, "font", mod, scVar, "")).append(", ")
                    .append(w.props.containsKey("opacity") ? wrapExprFn(w.props.get("opacity"), mod, scVar) : "null").append(", ")
                    .append(w.props.containsKey("visible") ? wrapExprFn(w.props.get("visible"), mod, scVar) : "null").append(");\n");
        }
        if (w.props.containsKey("gradient") || w.props.containsKey("shadow")) {
            sb.append(ind).append("rt.styleFx(").append(v).append(", ")
                    .append(propStr(w, "gradient", mod, scVar, "")).append(", ")
                    .append(propInt(w, "radius", mod, scVar, 14)).append(", ")
                    .append(propStr(w, "border", mod, scVar, "")).append(", ")
                    .append(w.props.containsKey("shadow") ? propInt(w, "shadow", mod, scVar, 4) : "-1").append(");\n");
        }
        return v;
    }

    private String wrapExprFn(PxAst.Expr e, PxAnalyzer.ModuleUnit mod, String scVar) {
        return "new PxRt.ExprFn() { @Override public Object eval() { return " + emitExpr(e, mod, scVar) + "; } }";
    }

    private String wrapAction(List<PxAst.Stmt> body, PxAnalyzer.ModuleUnit mod, String scVar, String ind) {
        StringBuilder ab = new StringBuilder();
        String evSc = "_evSc" + (uid++);
        ab.append("new PxRt.Action() {\n");
        ab.append(ind).append("    @Override public Object run() {\n");
        ab.append(ind).append("        final PxRt.Scope ").append(evSc).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
        emitStmts(body, mod, evSc, ab, ind + "        ");
        if (!alwaysReturns(body)) ab.append(ind).append("        return null;\n");
        ab.append(ind).append("    }\n").append(ind).append("}");
        return ab.toString();
    }

    private String wrapIntAction(List<PxAst.Stmt> body, PxAnalyzer.ModuleUnit mod, String scVar, String ind) {
        StringBuilder ab = new StringBuilder();
        String evSc = "_slSc" + (uid++);
        ab.append("new PxRt.IntAction() {\n");
        ab.append(ind).append("    @Override public void run(long _val) {\n");
        ab.append(ind).append("        final PxRt.Scope ").append(evSc).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
        ab.append(ind).append("        ").append(evSc).append(".def(\"value\", Long.valueOf(_val));\n");
        emitStmts(body, mod, evSc, ab, ind + "        ");
        ab.append(ind).append("    }\n").append(ind).append("}");
        return ab.toString();
    }

    private String wrapTabAction(List<PxAst.Stmt> body, PxAnalyzer.ModuleUnit mod, String scVar, String ind) {
        StringBuilder ab = new StringBuilder();
        String evSc = "_tbSc" + (uid++);
        ab.append("new PxRt.TabAction() {\n");
        ab.append(ind).append("    @Override public void run(Object _val, long _idx, String _lbl) {\n");
        ab.append(ind).append("        final PxRt.Scope ").append(evSc).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
        ab.append(ind).append("        ").append(evSc).append(".def(\"value\", _val);\n");
        ab.append(ind).append("        ").append(evSc).append(".def(\"index\", Long.valueOf(_idx));\n");
        ab.append(ind).append("        ").append(evSc).append(".def(\"label\", _lbl);\n");
        emitStmts(body, mod, evSc, ab, ind + "        ");
        ab.append(ind).append("    }\n").append(ind).append("}");
        return ab.toString();
    }

    private String wrapTouchAction(List<PxAst.Stmt> body, PxAnalyzer.ModuleUnit mod, String scVar, String ind) {
        StringBuilder ab = new StringBuilder();
        String evSc = "_tcSc" + (uid++);
        ab.append("new PxRt.TouchAction() {\n");
        ab.append(ind).append("    @Override public void run(long _x, long _y, boolean _d) {\n");
        ab.append(ind).append("        final PxRt.Scope ").append(evSc).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
        ab.append(ind).append("        ").append(evSc).append(".def(\"x\", Long.valueOf(_x));\n");
        ab.append(ind).append("        ").append(evSc).append(".def(\"y\", Long.valueOf(_y));\n");
        ab.append(ind).append("        ").append(evSc).append(".def(\"down\", Boolean.valueOf(_d));\n");
        emitStmts(body, mod, evSc, ab, ind + "        ");
        ab.append(ind).append("    }\n").append(ind).append("}");
        return ab.toString();
    }

    private void emitStmts(List<PxAst.Stmt> stmts, PxAnalyzer.ModuleUnit mod, String scVar, StringBuilder sb, String ind) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt) {
                PxAst.AssignStmt a = (PxAst.AssignStmt) s;
                String val = emitExpr(a.value, mod, scVar);
                if (a.target instanceof PxAst.IdentExpr) {
                    sb.append(ind).append(scVar).append(a.isLocal ? ".def(\"" : ".set(\"")
                            .append(escJava(((PxAst.IdentExpr) a.target).name))
                            .append("\", ").append(val).append(");\n");
                } else if (a.target instanceof PxAst.MemberExpr) {
                    PxAst.MemberExpr m = (PxAst.MemberExpr) a.target;
                    sb.append(ind).append("rt.setProp(").append(emitExpr(m.object, mod, scVar)).append(", \"")
                            .append(escJava(m.property)).append("\", ").append(val).append(");\n");
                } else if (a.target instanceof PxAst.IndexExpr) {
                    PxAst.IndexExpr ix = (PxAst.IndexExpr) a.target;
                    sb.append(ind).append("rt.setIndex(").append(emitExpr(ix.object, mod, scVar)).append(", ")
                            .append(emitExpr(ix.index, mod, scVar)).append(", ").append(val).append(");\n");
                }
            } else if (s instanceof PxAst.IfStmt) {
                PxAst.IfStmt ifs = (PxAst.IfStmt) s;
                for (int i = 0; i < ifs.branches.size(); i++) {
                    PxAst.IfBranch b = ifs.branches.get(i);
                    sb.append(ind).append(i == 0 ? "if (" : "} else if (")
                            .append("PxRt.toBool(").append(emitExpr(b.condition, mod, scVar)).append(")) {\n");
                    String bs = "_bSc" + (uid++);
                    sb.append(ind).append("    final PxRt.Scope ").append(bs).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
                    emitStmts(b.body, mod, bs, sb, ind + "    ");
                }
                if (ifs.elseBranch != null) {
                    sb.append(ind).append("} else {\n");
                    String es = "_eSc" + (uid++);
                    sb.append(ind).append("    final PxRt.Scope ").append(es).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
                    emitStmts(ifs.elseBranch, mod, es, sb, ind + "    ");
                }
                sb.append(ind).append("}\n");
            } else if (s instanceof PxAst.ForStmt) {
                PxAst.ForStmt f = (PxAst.ForStmt) s;
                int n = uid++;
                String ls = "_lSc" + n, it = "_it" + n;
                sb.append(ind).append("final PxRt.Scope ").append(ls).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
                sb.append(ind).append("for (Object ").append(it).append(" : PxRt.toIter(")
                        .append(emitExpr(f.iterable, mod, scVar)).append(")) {\n");
                sb.append(ind).append("    ").append(ls).append(".def(\"").append(escJava(f.varName)).append("\", ").append(it).append(");\n");
                emitStmts(f.body, mod, ls, sb, ind + "    ");
                sb.append(ind).append("}\n");
            } else if (s instanceof PxAst.WhileStmt) {
                PxAst.WhileStmt w = (PxAst.WhileStmt) s;
                int n = uid++;
                String g = "_wg" + n, ws = "_wSc" + n;
                sb.append(ind).append("int ").append(g).append(" = 0;\n");
                sb.append(ind).append("while (PxRt.toBool(").append(emitExpr(w.condition, mod, scVar)).append(")) {\n");
                sb.append(ind).append("    if (++").append(g).append(" > 5000000) throw new RuntimeException(\"Loop limit exceeded\");\n");
                sb.append(ind).append("    final PxRt.Scope ").append(ws).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
                emitStmts(w.body, mod, ws, sb, ind + "    ");
                sb.append(ind).append("}\n");
            } else if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                int n = uid++;
                sb.append(ind).append("try {\n");
                sb.append(ind).append("    final PxRt.Scope _tSc").append(n).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
                emitStmts(ts.tryBody, mod, "_tSc" + n, sb, ind + "    ");
                if (ts.catchBody != null) {
                    sb.append(ind).append("} catch (Throwable _ex").append(n).append(") {\n");
                    sb.append(ind).append("    final PxRt.Scope _cSc").append(n).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
                    if (ts.catchVar != null && !ts.catchVar.isEmpty()) {
                        sb.append(ind).append("    _cSc").append(n).append(".def(\"").append(escJava(ts.catchVar))
                                .append("\", PxRt.unwrapError(_ex").append(n).append("));\n");
                    }
                    emitStmts(ts.catchBody, mod, "_cSc" + n, sb, ind + "    ");
                }
                if (ts.finallyBody != null) {
                    sb.append(ind).append("} finally {\n");
                    sb.append(ind).append("    final PxRt.Scope _fSc").append(n).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
                    emitStmts(ts.finallyBody, mod, "_fSc" + n, sb, ind + "    ");
                }
                sb.append(ind).append("}\n");
            } else if (s instanceof PxAst.ThrowStmt) {
                PxAst.ThrowStmt th = (PxAst.ThrowStmt) s;
                sb.append(ind).append("throw new PxRt.PxThrown(")
                        .append(emitExpr(th.value, mod, scVar)).append(");\n");
            } else if (s instanceof PxAst.MatchStmt) {
                PxAst.MatchStmt ms = (PxAst.MatchStmt) s;
                int n = uid++;
                String mv = "_mt" + n;
                sb.append(ind).append("final Object ").append(mv).append(" = ").append(emitExpr(ms.target, mod, scVar)).append(";\n");
                for (int i = 0; i < ms.cases.size(); i++) {
                    PxAst.MatchCase mc = ms.cases.get(i);
                    sb.append(ind).append(i == 0 ? "if (" : "} else if (");
                    for (int j = 0; j < mc.patterns.size(); j++) {
                        if (j > 0) sb.append(" || ");
                        sb.append("PxRt.eqVal(").append(mv).append(", ").append(emitExpr(mc.patterns.get(j), mod, scVar)).append(")");
                    }
                    sb.append(") {\n");
                    String cs = "_mSc" + (uid++);
                    sb.append(ind).append("    final PxRt.Scope ").append(cs).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
                    emitStmts(mc.body, mod, cs, sb, ind + "    ");
                }
                if (ms.defaultBody != null) {
                    sb.append(ind).append(ms.cases.isEmpty() ? "{\n" : "} else {\n");
                    String ds = "_mdSc" + (uid++);
                    sb.append(ind).append("    final PxRt.Scope ").append(ds).append(" = new PxRt.Scope(").append(scVar).append(", false);\n");
                    emitStmts(ms.defaultBody, mod, ds, sb, ind + "    ");
                }
                if (!ms.cases.isEmpty() || ms.defaultBody != null) sb.append(ind).append("}\n");
            } else if (s instanceof PxAst.ReturnStmt) {
                PxAst.ReturnStmt r = (PxAst.ReturnStmt) s;
                sb.append(ind).append("return ")
                        .append(r.value != null ? emitExpr(r.value, mod, scVar) : "null").append(";\n");
            } else if (s instanceof PxAst.BreakStmt) {
                sb.append(ind).append("break;\n");
            } else if (s instanceof PxAst.ContinueStmt) {
                sb.append(ind).append("continue;\n");
            } else if (s instanceof PxAst.ExprStmt) {
                PxAst.Expr ex = ((PxAst.ExprStmt) s).expr;
                if (ex instanceof PxAst.IdentExpr) {
                    sb.append(ind).append("PxRt.execIfFn(").append(emitExpr(ex, mod, scVar)).append(");\n");
                } else {
                    sb.append(ind).append(emitExpr(ex, mod, scVar)).append(";\n");
                }
            }
            if (exitsBlock(s)) break;
        }
    }

    private boolean exitsBlock(PxAst.Stmt s) {
        if (s instanceof PxAst.ReturnStmt || s instanceof PxAst.ThrowStmt
                || s instanceof PxAst.BreakStmt || s instanceof PxAst.ContinueStmt) return true;
        return alwaysReturns(Collections.singletonList(s));
    }

    private boolean alwaysReturns(List<PxAst.Stmt> stmts) {
        if (stmts == null) return false;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.ReturnStmt || s instanceof PxAst.ThrowStmt) return true;
            if (s instanceof PxAst.IfStmt) {
                PxAst.IfStmt ifs = (PxAst.IfStmt) s;
                if (ifs.elseBranch != null && alwaysReturns(ifs.elseBranch)) {
                    boolean all = true;
                    for (PxAst.IfBranch b : ifs.branches) { if (!alwaysReturns(b.body)) { all = false; break; } }
                    if (all) return true;
                }
            } else if (s instanceof PxAst.MatchStmt) {
                PxAst.MatchStmt ms = (PxAst.MatchStmt) s;
                if (ms.defaultBody != null && alwaysReturns(ms.defaultBody)) {
                    boolean all = true;
                    for (PxAst.MatchCase mc : ms.cases) { if (!alwaysReturns(mc.body)) { all = false; break; } }
                    if (all) return true;
                }
            } else if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                if (ts.finallyBody != null && alwaysReturns(ts.finallyBody)) return true;
                if (alwaysReturns(ts.tryBody) && (ts.catchBody == null || alwaysReturns(ts.catchBody))) return true;
            }
        }
        return false;
    }

    private String emitExpr(PxAst.Expr e, PxAnalyzer.ModuleUnit mod, String scVar) {
        if (e == null) return "null";
        if (e instanceof PxAst.LiteralExpr) {
            Object v = ((PxAst.LiteralExpr) e).value;
            if (v == null) return "null";
            if (v instanceof Boolean) return ((Boolean) v).booleanValue() ? "Boolean.TRUE" : "Boolean.FALSE";
            if (v instanceof Long) return "Long.valueOf(" + v + "L)";
            if (v instanceof Double) return "Double.valueOf(" + v + "d)";
            return "\"" + escJava(String.valueOf(v)) + "\"";
        }
        if (e instanceof PxAst.IdentExpr) {
            String n = ((PxAst.IdentExpr) e).name;
            if (mod.functions.containsKey(n)) {
                return "(" + scVar + ".has(\"" + escJava(n) + "\") ? " + scVar + ".get(\"" + escJava(n)
                        + "\") : new PxRt.PxFn() { @Override public Object call(Object... _fa) { return pxFn_"
                        + modPrefix(mod) + safeId(n) + "(" + modScopeExpr(mod) + ", _fa); } })";
            }
            if (entryFnNames.contains(n)) {
                return "(" + scVar + ".has(\"" + escJava(n) + "\") ? " + scVar + ".get(\"" + escJava(n)
                        + "\") : new PxRt.PxFn() { @Override public Object call(Object... _fa) { return pxFn_"
                        + safeId(n) + "(rt.activeScope(), _fa); } })";
            }
            return scVar + ".get(\"" + escJava(n) + "\")";
        }
        if (e instanceof PxAst.ThisExpr) {
            return scVar + ".get(\"this\")";
        }
        if (e instanceof PxAst.SuperExpr) {
            return scVar + ".get(\"__super__\")";
        }
        if (e instanceof PxAst.TernaryExpr) {
            PxAst.TernaryExpr t = (PxAst.TernaryExpr) e;
            return "(PxRt.toBool(" + emitExpr(t.condition, mod, scVar) + ") ? ("
                    + emitExpr(t.thenExpr, mod, scVar) + ") : (" + emitExpr(t.elseExpr, mod, scVar) + "))";
        }
        if (e instanceof PxAst.LambdaExpr) {
            PxAst.LambdaExpr lm = (PxAst.LambdaExpr) e;
            String lSc = "_lmSc" + (uid++);
            StringBuilder lb = new StringBuilder();
            lb.append("new PxRt.PxFn() { @Override public Object call(Object... _la) { final PxRt.Scope ")
                    .append(lSc).append(" = new PxRt.Scope(").append(scVar).append(", false); ");
            for (int i = 0; i < lm.params.size(); i++) {
                PxAst.Param p = lm.params.get(i);
                String defE = p.defaultValue != null ? emitExpr(p.defaultValue, mod, lSc) : "null";
                lb.append(lSc).append(".def(\"").append(escJava(p.name)).append("\", _la.length > ").append(i)
                        .append(" ? _la[").append(i).append("] : ").append(defE).append("); ");
            }
            if (lm.exprBody != null) {
                lb.append("return ").append(emitExpr(lm.exprBody, mod, lSc)).append("; } }");
            } else {
                lb.append("\n");
                emitStmts(lm.blockBody, mod, lSc, lb, "            ");
                if (!alwaysReturns(lm.blockBody)) lb.append("            return null; ");
                lb.append("} }");
            }
            return lb.toString();
        }
        if (e instanceof PxAst.UnaryExpr) {
            PxAst.UnaryExpr u = (PxAst.UnaryExpr) e;
            String r = emitExpr(u.right, mod, scVar);
            if (u.op == PxToken.Type.NOT) return "PxRt.not(" + r + ")";
            if (u.op == PxToken.Type.BIT_NOT) return "PxRt.bnot(" + r + ")";
            return "PxRt.neg(" + r + ")";
        }
        if (e instanceof PxAst.BinaryExpr) {
            PxAst.BinaryExpr b = (PxAst.BinaryExpr) e;
            String l = emitExpr(b.left, mod, scVar), r = emitExpr(b.right, mod, scVar);
            if (b.op == PxToken.Type.NULL_COALESCE) return "PxRt.coalesce(" + l + ", new PxRt.ExprFn() { @Override public Object eval() { return " + r + "; } })";
            if (b.op == PxToken.Type.AND) return "Boolean.valueOf(PxRt.toBool(" + l + ") && PxRt.toBool(" + r + "))";
            if (b.op == PxToken.Type.OR) return "Boolean.valueOf(PxRt.toBool(" + l + ") || PxRt.toBool(" + r + "))";
            return "PxRt.bin(\"" + b.op.name() + "\", " + l + ", " + r + ")";
        }
        if (e instanceof PxAst.RangeExpr) {
            PxAst.RangeExpr r = (PxAst.RangeExpr) e;
            return "PxRt.range(" + emitExpr(r.start, mod, scVar) + ", " + emitExpr(r.end, mod, scVar) + ")";
        }
        if (e instanceof PxAst.ListExpr) {
            StringBuilder lb = new StringBuilder("PxRt.listOf(");
            List<PxAst.Expr> els = ((PxAst.ListExpr) e).elements;
            for (int i = 0; i < els.size(); i++) {
                if (i > 0) lb.append(", ");
                lb.append(emitExpr(els.get(i), mod, scVar));
            }
            return lb.append(")").toString();
        }
        if (e instanceof PxAst.MapExpr) {
            StringBuilder mb = new StringBuilder("PxRt.mapOf(");
            List<PxAst.MapEntry> ens = ((PxAst.MapExpr) e).entries;
            for (int i = 0; i < ens.size(); i++) {
                if (i > 0) mb.append(", ");
                mb.append(emitExpr(ens.get(i).key, mod, scVar)).append(", ").append(emitExpr(ens.get(i).value, mod, scVar));
            }
            return mb.append(")").toString();
        }
        if (e instanceof PxAst.IndexExpr) {
            PxAst.IndexExpr ix = (PxAst.IndexExpr) e;
            if (ix.index instanceof PxAst.RangeExpr) {
                PxAst.RangeExpr re = (PxAst.RangeExpr) ix.index;
                return "PxRt.sliceRange(" + emitExpr(ix.object, mod, scVar) + ", "
                        + emitExpr(re.start, mod, scVar) + ", " + emitExpr(re.end, mod, scVar) + ")";
            }
            return "PxRt.getIndex(" + emitExpr(ix.object, mod, scVar) + ", " + emitExpr(ix.index, mod, scVar) + ")";
        }
        if (e instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) e;
            if (m.object instanceof PxAst.IdentExpr) {
                String alias = ((PxAst.IdentExpr) m.object).name;
                if (mod.javaImports.containsKey(alias)) {
                    return "rt.mod(\"android\", \"field\", \"" + escJava(mod.javaImports.get(alias))
                            + "\", \"" + escJava(m.property) + "\")";
                }
                PxAnalyzer.ModuleUnit dep = mod.imports.get(alias);
                if (dep != null) return modScopeExpr(dep) + ".get(\"" + escJava(m.property) + "\")";
            }
            return "rt.getProp(" + emitExpr(m.object, mod, scVar) + ", \"" + escJava(m.property) + "\")";
        }
        if (e instanceof PxAst.CallExpr) {
            return emitCall((PxAst.CallExpr) e, mod, scVar);
        }
        return "null";
    }

    private String emitCall(PxAst.CallExpr c, PxAnalyzer.ModuleUnit mod, String scVar) {
        if (c.callee instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) c.callee;
            if (m.object instanceof PxAst.IdentExpr) {
                String obj = ((PxAst.IdentExpr) m.object).name;
                if (mod.javaImports.containsKey(obj)) {
                    return "rt.mod(\"android\", \"static\", \"" + escJava(mod.javaImports.get(obj))
                            + "\", \"" + escJava(m.property) + "\""
                            + formatCallArgs(c.args, null, mod, scVar, true) + ")";
                }
                PxAnalyzer.ModuleUnit dep = mod.imports.get(obj);
                if (dep != null) {
                    if (dep.classes.containsKey(m.property)) {
                        ResolvedClass rc = new ResolvedClass(dep, dep.classes.get(m.property));
                        return "pxNew_" + classKey(dep, rc.decl) + "("
                                + formatClassCtorArgs(c.args, rc, mod, scVar) + ")";
                    }
                    PxAst.FunctionDecl fn = dep.functions.get(m.property);
                    return "pxFn_" + modPrefix(dep) + safeId(m.property) + "(" + modScopeExpr(dep)
                            + formatCallArgs(c.args, fn, mod, scVar, true) + ")";
                }
                if (RUNTIME_MODULES.contains(obj)) {
                    return "rt.mod(\"" + escJava(obj) + "\", \"" + escJava(m.property) + "\""
                            + formatCallArgs(c.args, null, mod, scVar, true) + ")";
                }
            }
            return "rt.callMethod(" + emitExpr(m.object, mod, scVar) + ", \"" + escJava(m.property) + "\""
                    + formatCallArgs(c.args, null, mod, scVar, true) + ")";
        }
        if (c.callee instanceof PxAst.IdentExpr) {
            String fn = ((PxAst.IdentExpr) c.callee).name;
            if ("print".equals(fn) || "show".equals(fn) || "dikhao".equals(fn) || "likho".equals(fn) || "bolo".equals(fn)) {
                return "rt.print(" + (c.args.isEmpty() ? "\"\"" : emitExpr(c.args.get(0).value, mod, scVar)) + ")";
            }
            if (("go".equals(fn) || "jao".equals(fn)) && !c.args.isEmpty()) {
                String pay = c.args.size() >= 2 ? emitExpr(c.args.get(1).value, mod, scVar) : "null";
                return "rt.navigate(PxRt.toStr(" + emitExpr(c.args.get(0).value, mod, scVar) + "), " + pay + ")";
            }
            if (("async".equals(fn) || "saath".equals(fn)) && !c.args.isEmpty()) {
                String arg2 = c.args.size() >= 2 ? emitExpr(c.args.get(1).value, mod, scVar) : "null";
                return "rt.runAsync(" + emitExpr(c.args.get(0).value, mod, scVar) + ", " + arg2 + ")";
            }
            if (("parallel".equals(fn) || "ek_saath".equals(fn)) && !c.args.isEmpty()) {
                return "rt.runParallel(" + emitExpr(c.args.get(0).value, mod, scVar) + ")";
            }
            if ("input".equals(fn) || "pucho".equals(fn)) {
                String p0 = c.args.isEmpty() ? "\"Input\"" : emitExpr(c.args.get(0).value, mod, scVar);
                String p1 = c.args.size() >= 2 ? emitExpr(c.args.get(1).value, mod, scVar) : "\"\"";
                return "rt.mod(\"dialog\", \"prompt\", " + p0 + ", " + p0 + ", " + p1 + ")";
            }
            if ("sleep".equals(fn) || "ruko".equals(fn)) {
                return "PxRt.sleep(" + (c.args.isEmpty() ? "Long.valueOf(100L)" : emitExpr(c.args.get(0).value, mod, scVar)) + ")";
            }
            ResolvedClass rc = resolveClass(mod, fn);
            if (rc != null) {
                return "pxNew_" + classKey(rc.mod, rc.decl) + "("
                        + formatClassCtorArgs(c.args, rc, mod, scVar) + ")";
            }
            if (mod.javaImports.containsKey(fn)) {
                return "rt.mod(\"android\", \"new\", \"" + escJava(mod.javaImports.get(fn)) + "\""
                        + formatCallArgs(c.args, null, mod, scVar, true) + ")";
            }
            if (mod.functions.containsKey(fn)) {
                return "pxFn_" + modPrefix(mod) + safeId(fn) + "(" + modScopeExpr(mod)
                        + formatCallArgs(c.args, mod.functions.get(fn), mod, scVar, true) + ")";
            }
            if (entryFnNames.contains(fn)) {
                PxAst.FunctionDecl fDecl = analysis.entryModule != null ? analysis.entryModule.functions.get(fn) : null;
                return "pxFn_" + safeId(fn) + "(rt.activeScope()"
                        + formatCallArgs(c.args, fDecl, mod, scVar, true) + ")";
            }
            return "PxRt.callOrBuiltin(" + scVar + ", \"" + escJava(fn) + "\"" + formatCallArgs(c.args, null, mod, scVar, true) + ")";
        }
        return "PxRt.callFn(" + emitExpr(c.callee, mod, scVar) + formatCallArgs(c.args, null, mod, scVar, true) + ")";
    }

    private String formatCallArgs(List<PxAst.CallArg> args, PxAst.FunctionDecl fn,
                                  PxAnalyzer.ModuleUnit mod, String scVar, boolean leadingComma) {
        if (args.isEmpty()) return "";
        List<String> out = new ArrayList<String>();
        boolean hasNamed = false;
        for (PxAst.CallArg a : args) if (a.name != null) { hasNamed = true; break; }
        if (hasNamed && fn != null) {
            Map<String, PxAst.Expr> named = new HashMap<String, PxAst.Expr>();
            List<PxAst.Expr> pos = new ArrayList<PxAst.Expr>();
            for (PxAst.CallArg a : args) {
                if (a.name != null) named.put(a.name, a.value); else pos.add(a.value);
            }
            for (int i = 0; i < fn.params.size(); i++) {
                PxAst.Param p = fn.params.get(i);
                if (named.containsKey(p.name)) out.add(emitExpr(named.get(p.name), mod, scVar));
                else if (i < pos.size()) out.add(emitExpr(pos.get(i), mod, scVar));
                else out.add("PxRt.UNSET");
            }
        } else {
            for (PxAst.CallArg a : args) out.add(emitExpr(a.value, mod, scVar));
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < out.size(); i++) {
            if (leadingComma || i > 0) sb.append(", ");
            sb.append(out.get(i));
        }
        return sb.toString();
    }

    private String formatClassCtorArgs(List<PxAst.CallArg> args, ResolvedClass rc,
                                       PxAnalyzer.ModuleUnit mod, String scVar) {
        if (args.isEmpty()) return "";
        PxAst.FunctionDecl init = findClassMethod(rc, "init");
        if (init != null) return formatCallArgs(args, init, mod, scVar, false);
        boolean hasNamed = false;
        for (PxAst.CallArg a : args) if (a.name != null) { hasNamed = true; break; }
        if (!hasNamed) return formatCallArgs(args, null, mod, scVar, false);
        List<PxAst.FieldDecl> flds = collectFields(rc);
        Map<String, PxAst.Expr> named = new HashMap<String, PxAst.Expr>();
        List<PxAst.Expr> pos = new ArrayList<PxAst.Expr>();
        for (PxAst.CallArg a : args) {
            if (a.name != null) named.put(a.name, a.value); else pos.add(a.value);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < flds.size(); i++) {
            if (i > 0) sb.append(", ");
            String fn = flds.get(i).name;
            if (named.containsKey(fn)) sb.append(emitExpr(named.get(fn), mod, scVar));
            else if (i < pos.size()) sb.append(emitExpr(pos.get(i), mod, scVar));
            else sb.append("PxRt.UNSET");
        }
        return sb.toString();
    }

    private String propStr(PxAst.UiWidget w, String k, PxAnalyzer.ModuleUnit mod, String scVar, String def) {
        PxAst.Expr e = w.props.get(k);
        return e == null ? ("\"" + escJava(def) + "\"") : ("PxRt.toStr(" + emitExpr(e, mod, scVar) + ")");
    }

    private String propInt(PxAst.UiWidget w, String k, PxAnalyzer.ModuleUnit mod, String scVar, int def) {
        PxAst.Expr e = w.props.get(k);
        return e == null ? String.valueOf(def) : ("PxRt.toInt(" + emitExpr(e, mod, scVar) + ")");
    }

    private String propBool(PxAst.UiWidget w, String k, PxAnalyzer.ModuleUnit mod, String scVar, boolean def) {
        PxAst.Expr e = w.props.get(k);
        return e == null ? String.valueOf(def) : ("PxRt.toBool(" + emitExpr(e, mod, scVar) + ")");
    }
}