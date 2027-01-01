package com.primx.px.codegen;

import com.primx.px.*;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class PxWebFlutterGen {

    public static final class WebModCtx {
        final PxAnalyzer.ModuleUnit entry;
        final java.util.Map<String, String> modPfx = new java.util.HashMap<String, String>();
        final java.util.Map<String, Set<String>> modGlobals = new java.util.HashMap<String, Set<String>>();
        PxAnalyzer.ModuleUnit cur;

        WebModCtx(PxAnalyzer.Result analysis) {
            this.entry = analysis != null ? analysis.entryModule : null;
            this.cur = this.entry;
            if (analysis != null && analysis.topoOrder != null) {
                for (int i = 0; i < analysis.topoOrder.size(); i++) {
                    PxAnalyzer.ModuleUnit mu = analysis.topoOrder.get(i);
                    if (mu == null) continue;
                    modPfx.put(mu.key, mu == entry ? "" : ("m" + i + "_"));
                    Set<String> g = new HashSet<String>();
                    if (mu.program != null) collectTop(mu.program.topLevelStmts, g);
                    modGlobals.put(mu.key, g);
                }
            }
        }

        private static void collectTop(List<PxAst.Stmt> stmts, Set<String> out) {
            if (stmts == null) return;
            for (PxAst.Stmt s : stmts) {
                if (s instanceof PxAst.AssignStmt && ((PxAst.AssignStmt) s).target instanceof PxAst.IdentExpr) {
                    out.add(((PxAst.IdentExpr) ((PxAst.AssignStmt) s).target).name);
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

        String resolveGlobal(String name) {
            if (cur != null && cur != entry) {
                Set<String> g = modGlobals.get(cur.key);
                if (g != null && g.contains(name)) return pfx(cur) + name;
            }
            return null;
        }

        String resolveFn(String name, Set<String> fnNames) {
            String qp = pfx(cur) + name;
            if (fnNames.contains(qp)) return qp;
            return fnNames.contains(name) ? name : null;
        }

        String resolveCls(String name, Set<String> clsNames) {
            String qp = pfx(cur) + name;
            if (clsNames.contains(qp)) return qp;
            return clsNames.contains(name) ? name : null;
        }

        String resolveSuper(PxAnalyzer.ModuleUnit owner, String rawSuper, Set<String> clsNames) {
            if (rawSuper == null || rawSuper.isEmpty()) return null;
            int dot = rawSuper.indexOf('.');
            if (dot > 0 && owner != null) {
                PxAnalyzer.ModuleUnit dep = owner.imports.get(rawSuper.substring(0, dot));
                String cn = rawSuper.substring(dot + 1);
                if (dep != null && clsNames.contains(pfx(dep) + cn)) return pfx(dep) + cn;
                return clsNames.contains(cn) ? cn : null;
            }
            String qp = pfx(owner) + rawSuper;
            if (clsNames.contains(qp)) return qp;
            return clsNames.contains(rawSuper) ? rawSuper : null;
        }
    }

    public static final ThreadLocal<WebModCtx> TL_WCTX = new ThreadLocal<WebModCtx>();

    private PxWebFlutterGen() {
    }

    public static String jsStr(String s) {
        return "\"" + PxProjectCompiler.escJava(s).replace("<", "\\u003c") + "\"";
    }

    public static String escHtml(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    public static String createAppTemplate(String appName, String pkgName) {
        String name = (appName == null || appName.trim().isEmpty()) ? "MyPrimXApp" : appName.trim();
        String pkg = (pkgName == null || pkgName.trim().isEmpty()) ? "com.primx.myapp" : pkgName.trim();
        return "# PrimX Universal .px — Clean Zero-Bracket Syntax\n"
        + "app \"" + name + "\"\n"
        + "  package: " + pkg + "\n"
        + "  theme: dark\n\n"
        + "allow net vibrate notify\n\n"
        + "items = []\n"
        + "note = \"\"\n"
        + "status = \"Ready\"\n\n"
        + "fn addNote\n"
        + "  if note == \"\": return\n"
        + "  items.add note\n"
        + "  note = \"\"\n"
        + "  status = \"Total: {items.len}\"\n"
        + "  hw.vibrate 30\n\n"
        + "screen Main\n"
        + "  topbar\n"
        + "    text \"" + name + "\" bold=true\n"
        + "    text status color=#79C0FF\n"
        + "  scroll\n"
        + "    for item in items\n"
        + "      card\n"
        + "        text item\n"
        + "  bottombar\n"
        + "    input note hint=\"Kuch likho...\"\n"
        + "    button \"Add\" on tap: addNote\n";
    }

    public static String createConsoleTemplate(String scriptName) {
        String name = (scriptName == null || scriptName.trim().isEmpty()) ? "PrimX Script" : scriptName.trim();
        return "# " + name + " — Clean Zero-Bracket Script\n"
        + "console \"" + name + "\"\n"
        + "  theme: dark\n\n"
        + "total = 0\n"
        + "for i in 1..10\n"
        + "  total += i\n"
        + "print \"Sum 1..10: {total}\"\n";
    }

    public static String buildReactiveWebHtml(PxAnalyzer.Result analysis) {
        return PxWebHtmlShell.buildReactiveWebHtml(analysis);
    }

    public static String buildFlutterMainDart(PxAnalyzer.Result analysis, String title) {
        return PxFlutterDartGen.buildFlutterMainDart(analysis, title);
    }
}
