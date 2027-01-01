package com.primx.px.codegen;

import com.primx.px.*;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class PxFlutterDartGen {

    private PxFlutterDartGen() {}

    public static String buildFlutterMainDart(PxAnalyzer.Result analysis, String title) {
        PxWebFlutterGen.WebModCtx wctx = new PxWebFlutterGen.WebModCtx(analysis);
        PxWebFlutterGen.TL_WCTX.set(wctx);
        try {
            Set<String> fnNames = new HashSet<String>();
            if (analysis != null && analysis.topoOrder != null) {
                for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                    if (mu == null || mu.program == null) continue;
                    String pfx = wctx.pfx(mu);
                    for (PxAst.FunctionDecl f : mu.program.functions) fnNames.add(pfx + f.name);
                }
            }
            if (analysis != null && analysis.allScreens != null) {
                for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                    for (PxAst.FunctionDecl f : sc.methods) fnNames.add(f.name);
                }
            }

            StringBuilder d = new StringBuilder(4096);
            d.append("import 'package:flutter/material.dart';\n")
            .append("void main() => runApp(const MaterialApp(debugShowCheckedModeBanner: false, home: PxApp()));\n")
            .append("class PxApp extends StatefulWidget {\n  const PxApp({super.key});\n  @override State<PxApp> createState() => _PxAppState();\n}\n")
            .append("class _PxAppState extends State<PxApp> {\n")
            .append("  final Map<String, dynamic> state = {};\n")
            .append("  final Map<String, TextEditingController> ctrls = {};\n")
            .append("  bool pxBool(dynamic v) { if (v == null) return false; if (v is bool) return v; if (v is num) return v != 0; if (v is String) return v.isNotEmpty && v != 'false' && v != '0'; if (v is Iterable) return v.isNotEmpty; if (v is Map) return v.isNotEmpty; return true; }\n")
            .append("  dynamic pxAdd(dynamic a, dynamic b) { if (a is String || b is String) return '${a ?? ''}${b ?? ''}'; if (a is List && b is List) return [...a, ...b]; return (a is num ? a : 0) + (b is num ? b : 0); }\n")
            .append("  int pxLen(dynamic v) { if (v is String) return v.length; if (v is Iterable) return v.length; if (v is Map) return v.length; return '${v ?? ''}'.length; }\n")
            .append("  String pxSubstr(dynamic s, dynamic st0, [dynamic en0]) { final t = '${s ?? ''}'; final st = ((st0 is num ? st0.toInt() : 0)).clamp(0, t.length); final en = en0 == null ? t.length : ((en0 is num ? en0.toInt() : t.length)).clamp(st, t.length); return t.substring(st, en); }\n")
            .append("  void pxToast(dynamic msg) { if (!mounted) return; ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('${msg ?? ''}'), duration: const Duration(seconds: 2))); }\n");

            if (analysis != null && analysis.topoOrder != null) {
                for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                    if (mu == null || mu.program == null) continue;
                    wctx.cur = mu;
                    String pfx = wctx.pfx(mu);
                    for (PxAst.FunctionDecl f : mu.program.functions) emitDartFn(pfx + f.name, f, fnNames, d);
                }
            }
            wctx.cur = wctx.entry;
            if (analysis != null && analysis.allScreens != null) {
                for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                    for (PxAst.FunctionDecl f : sc.methods) emitDartFn(f.name, f, fnNames, d);
                }
            }

            d.append("  @override void initState() {\n    super.initState();\n");
            Set<String> emptyLocs = Collections.emptySet();
            if (analysis != null && analysis.topoOrder != null) {
                for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                    if (mu == null || mu.program == null) continue;
                    wctx.cur = mu;
                    emitDartStmts(mu.program.topLevelStmts, fnNames, emptyLocs, "    ", d);
                }
            }
            wctx.cur = wctx.entry;
            if (analysis != null && analysis.allScreens != null) {
                for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                    for (PxAst.AssignStmt st : sc.states) {
                        if (st.target instanceof PxAst.IdentExpr) {
                            String vn = ((PxAst.IdentExpr) st.target).name;
                            d.append("    state['").append(PxProjectCompiler.escJava(vn)).append("'] = ")
                            .append(dartExpr(st.value, fnNames, emptyLocs)).append(";\n");
                        }
                    }
                }
            }
            d.append("  }\n  @override void dispose() {\n    for (final c in ctrls.values()) c.dispose();\n    super.dispose();\n  }\n")
            .append("  TextEditingController ctrlFor(String key) {\n    final c = ctrls.putIfAbsent(key, () => TextEditingController(text: '${state[key] ?? \"\"}'));\n")
            .append("    final cur = '${state[key] ?? \"\"}'; if (c.text != cur) c.text = cur; return c;\n  }\n")
            .append("  @override Widget build(BuildContext context) {\n")
            .append("    return Scaffold(\n")
            .append("      backgroundColor: const Color(0xFF0D1117),\n")
            .append("      appBar: AppBar(backgroundColor: const Color(0xFF161B22), foregroundColor: Colors.white, title: const Text('")
            .append(PxProjectCompiler.escJava(title)).append("')),\n")
            .append("      body: ListView(padding: const EdgeInsets.all(16), children: [\n");
            if (analysis != null && analysis.allScreens != null && !analysis.allScreens.isEmpty()) {
                appendFlutterItems(analysis.allScreens.values().iterator().next().items, fnNames, emptyLocs, d);
            }
            return d.append("      ]),\n    );\n  }\n}\n").toString();
        } finally {
            PxWebFlutterGen.TL_WCTX.remove();
        }
    }

    public static void emitDartFn(String qFnName, PxAst.FunctionDecl f, Set<String> fnNames, StringBuilder d) {
        Set<String> locs = new HashSet<String>();
        d.append("  dynamic pxFn_").append(PxProjectCompiler.safeJavaId(qFnName)).append("(");
        for (int i = 0; i < f.params.size(); i++) {
            if (i > 0) d.append(", ");
            String pn = PxProjectCompiler.safeJavaId(f.params.get(i).name);
            locs.add(f.params.get(i).name);
            d.append("dynamic ").append(pn);
        }
        d.append(") {\n");
        emitDartStmts(f.body, fnNames, locs, "    ", d);
        d.append("    return null;\n  }\n");
    }

    public static void emitDartStmts(List<PxAst.Stmt> stmts, Set<String> fnNames, Set<String> locs, String ind, StringBuilder d) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt) {
                PxAst.AssignStmt a = (PxAst.AssignStmt) s;
                if (a.isLocal && a.target instanceof PxAst.IdentExpr && locs instanceof HashSet) {
                    String vn = ((PxAst.IdentExpr) a.target).name;
                    String rhs = dartExpr(a.value, fnNames, locs);
                    if (locs.add(vn)) d.append(ind).append("dynamic ").append(PxProjectCompiler.safeJavaId(vn)).append(" = ").append(rhs).append(";\n");
                    else d.append(ind).append(PxProjectCompiler.safeJavaId(vn)).append(" = ").append(rhs).append(";\n");
                } else {
                    d.append(ind).append(dartExpr(a.target, fnNames, locs)).append(" = ").append(dartExpr(a.value, fnNames, locs)).append(";\n");
                }
            } else if (s instanceof PxAst.IfStmt) {
                PxAst.IfStmt ifs = (PxAst.IfStmt) s;
                for (int i = 0; i < ifs.branches.size(); i++) {
                    PxAst.IfBranch b = ifs.branches.get(i);
                    d.append(ind).append(i == 0 ? "if (pxBool(" : "else if (pxBool(").append(dartExpr(b.condition, fnNames, locs)).append(")) {\n");
                    emitDartStmts(b.body, fnNames, new HashSet<String>(locs), ind + "  ", d);
                    d.append(ind).append("}\n");
                }
                if (ifs.elseBranch != null) {
                    d.append(ind).append("else {\n");
                    emitDartStmts(ifs.elseBranch, fnNames, new HashSet<String>(locs), ind + "  ", d);
                    d.append(ind).append("}\n");
                }
            } else if (s instanceof PxAst.ForStmt) {
                PxAst.ForStmt f = (PxAst.ForStmt) s;
                Set<String> nl = new HashSet<String>(locs); nl.add(f.varName);
                d.append(ind).append("for (final ").append(PxProjectCompiler.safeJavaId(f.varName))
                .append(" in (").append(dartExpr(f.iterable, fnNames, locs)).append(" as Iterable? ?? const [])) {\n");
                emitDartStmts(f.body, fnNames, nl, ind + "  ", d);
                d.append(ind).append("}\n");
            } else if (s instanceof PxAst.WhileStmt) {
                PxAst.WhileStmt w = (PxAst.WhileStmt) s;
                d.append(ind).append("while (pxBool(").append(dartExpr(w.condition, fnNames, locs)).append(")) {\n");
                emitDartStmts(w.body, fnNames, new HashSet<String>(locs), ind + "  ", d);
                d.append(ind).append("}\n");
            } else if (s instanceof PxAst.ReturnStmt) {
                PxAst.ReturnStmt r = (PxAst.ReturnStmt) s;
                d.append(ind).append("return ").append(r.value != null ? dartExpr(r.value, fnNames, locs) : "null").append(";\n");
            } else if (s instanceof PxAst.BreakStmt) {
                d.append(ind).append("break;\n");
            } else if (s instanceof PxAst.ContinueStmt) {
                d.append(ind).append("continue;\n");
            } else if (s instanceof PxAst.ExprStmt) {
                PxAst.Expr ex = ((PxAst.ExprStmt) s).expr;
                if (ex instanceof PxAst.IdentExpr && fnNames.contains(((PxAst.IdentExpr) ex).name)) {
                    d.append(ind).append("pxFn_").append(PxProjectCompiler.safeJavaId(((PxAst.IdentExpr) ex).name)).append("();\n");
                } else {
                    d.append(ind).append(dartExpr(ex, fnNames, locs)).append(";\n");
                }
            }
        }
    }

    public static String dartExpr(PxAst.Expr e, Set<String> fnNames, Set<String> locs) {
        if (e == null) return "null";
        if (e instanceof PxAst.LiteralExpr) {
            Object v = ((PxAst.LiteralExpr) e).value;
            if (v == null) return "null";
            if (v instanceof Boolean) return ((Boolean) v).booleanValue() ? "true" : "false";
            if (v instanceof Number) return String.valueOf(v);
            return "'" + PxProjectCompiler.escJava(String.valueOf(v)).replace("'", "\\'").replace("$", "\\$") + "'";
        }
        if (e instanceof PxAst.IdentExpr) {
            String n = ((PxAst.IdentExpr) e).name;
            if (locs.contains(n)) return PxProjectCompiler.safeJavaId(n);
            PxWebFlutterGen.WebModCtx wctx = PxWebFlutterGen.TL_WCTX.get();
            String gName = wctx != null ? wctx.resolveGlobal(n) : null;
            return "state['" + PxProjectCompiler.escJava(gName != null ? gName : n) + "']";
        }
        if (e instanceof PxAst.ListExpr) {
            StringBuilder sb = new StringBuilder("<dynamic>[");
            List<PxAst.Expr> els = ((PxAst.ListExpr) e).elements;
            for (int i = 0; i < els.size(); i++) { if (i > 0) sb.append(", "); sb.append(dartExpr(els.get(i), fnNames, locs)); }
            return sb.append("]").toString();
        }
        if (e instanceof PxAst.MapExpr) {
            StringBuilder sb = new StringBuilder("<String, dynamic>{");
            List<PxAst.MapEntry> ens = ((PxAst.MapExpr) e).entries;
            for (int i = 0; i < ens.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append("'${").append(dartExpr(ens.get(i).key, fnNames, locs)).append("}': ").append(dartExpr(ens.get(i).value, fnNames, locs));
            }
            return sb.append("}").toString();
        }
        if (e instanceof PxAst.RangeExpr) {
            PxAst.RangeExpr r = (PxAst.RangeExpr) e;
            return "List.generate(((" + dartExpr(r.end, fnNames, locs) + ") - (" + dartExpr(r.start, fnNames, locs) + ") + 1).clamp(0, 50000), (i) => (" + dartExpr(r.start, fnNames, locs) + ") + i)";
        }
        if (e instanceof PxAst.UnaryExpr) {
            PxAst.UnaryExpr u = (PxAst.UnaryExpr) e;
            return u.op == PxToken.Type.NOT ? ("(!pxBool(" + dartExpr(u.right, fnNames, locs) + "))") : ("(-(" + dartExpr(u.right, fnNames, locs) + "))");
        }
        if (e instanceof PxAst.BinaryExpr) {
            PxAst.BinaryExpr b = (PxAst.BinaryExpr) e;
            String l = dartExpr(b.left, fnNames, locs), r = dartExpr(b.right, fnNames, locs);
            if (b.op == PxToken.Type.PLUS) return "pxAdd(" + l + ", " + r + ")";
            if (b.op == PxToken.Type.AND) return "(pxBool(" + l + ") && pxBool(" + r + "))";
            if (b.op == PxToken.Type.OR) return "(pxBool(" + l + ") || pxBool(" + r + "))";
            if (b.op == PxToken.Type.NULL_COALESCE) return "((" + l + ") ?? (" + r + "))";
            return "(" + l + " " + PxCppCodeGen.cppOp(b.op) + " " + r + ")";
        }
        if (e instanceof PxAst.IndexExpr) {
            PxAst.IndexExpr ix = (PxAst.IndexExpr) e;
            return "(" + dartExpr(ix.object, fnNames, locs) + ")[" + dartExpr(ix.index, fnNames, locs) + "]";
        }
        if (e instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) e;
            if (m.object instanceof PxAst.IdentExpr) {
                PxWebFlutterGen.WebModCtx wctx = PxWebFlutterGen.TL_WCTX.get();
                PxAnalyzer.ModuleUnit dep = wctx != null ? wctx.importedMod(((PxAst.IdentExpr) m.object).name) : null;
                if (dep != null) return "state['" + PxProjectCompiler.escJava(wctx.pfx(dep) + m.property) + "']";
            }
            if ("len".equals(m.property) || "size".equals(m.property) || "lambai".equals(m.property)) {
                return "pxLen(" + dartExpr(m.object, fnNames, locs) + ")";
            }
            return "(" + dartExpr(m.object, fnNames, locs) + ")['" + PxProjectCompiler.escJava(m.property) + "']";
        }
        if (e instanceof PxAst.CallExpr) {
            PxAst.CallExpr c = (PxAst.CallExpr) e;
            StringBuilder ab = new StringBuilder();
            for (int i = 0; i < c.args.size(); i++) { if (i > 0) ab.append(", "); ab.append(dartExpr(c.args.get(i).value, fnNames, locs)); }
            if (c.callee instanceof PxAst.MemberExpr) {
                PxAst.MemberExpr m = (PxAst.MemberExpr) c.callee;
                String p = m.property;
                if (m.object instanceof PxAst.IdentExpr) {
                    PxWebFlutterGen.WebModCtx wctx = PxWebFlutterGen.TL_WCTX.get();
                    PxAnalyzer.ModuleUnit dep = wctx != null ? wctx.importedMod(((PxAst.IdentExpr) m.object).name) : null;
                    if (dep != null && fnNames.contains(wctx.pfx(dep) + p)) {
                        return "pxFn_" + PxProjectCompiler.safeJavaId(wctx.pfx(dep) + p) + "(" + ab + ")";
                    }
                }
                if ("add".equals(p) || "push".equals(p) || "jodo".equals(p)) return "(" + dartExpr(m.object, fnNames, locs) + " as List).add(" + ab + ")";
                if ("clear".equals(p) || "saaf".equals(p)) return "(" + dartExpr(m.object, fnNames, locs) + ").clear()";
                if ("remove".equals(p) || "hatao".equals(p)) return "(" + dartExpr(m.object, fnNames, locs) + ").remove(" + ab + ")";
                return "null";
            }
            if (c.callee instanceof PxAst.IdentExpr) {
                String fn = ((PxAst.IdentExpr) c.callee).name;
                if ("print".equals(fn) || "show".equals(fn) || "dikhao".equals(fn) || "likho".equals(fn) || "bolo".equals(fn)) {
                    return "pxToast(" + (ab.length() == 0 ? "''" : ab.toString()) + ")";
                }
                if ("len".equals(fn) || "lambai".equals(fn) || "ginti".equals(fn)) return "pxLen(" + ab + ")";
                if ("toText".equals(fn) || "shabd".equals(fn)) return "'${" + (ab.length() == 0 ? "''" : ab.toString()) + " ?? ''}'";
                if ("toNum".equals(fn) || "ank".equals(fn)) return "(num.tryParse('${" + (ab.length() == 0 ? "0" : ab.toString()) + "}')?.toInt() ?? 0)";
                if ("trim".equals(fn) || "saaf".equals(fn)) return "'${" + ab + " ?? ''}'.trim()";
                if ("upper".equals(fn) || "bada".equals(fn)) return "'${" + ab + " ?? ''}'.toUpperCase()";
                if ("lower".equals(fn) || "chhota".equals(fn)) return "'${" + ab + " ?? ''}'.toLowerCase()";
                if ("startsWith".equals(fn) && c.args.size() >= 2) return "'${" + dartExpr(c.args.get(0).value, fnNames, locs) + " ?? ''}'.startsWith('${" + dartExpr(c.args.get(1).value, fnNames, locs) + " ?? ''}')";
                if ("endsWith".equals(fn) && c.args.size() >= 2) return "'${" + dartExpr(c.args.get(0).value, fnNames, locs) + " ?? ''}'.endsWith('${" + dartExpr(c.args.get(1).value, fnNames, locs) + " ?? ''}')";
                if ("indexOf".equals(fn) && c.args.size() >= 2) return "'${" + dartExpr(c.args.get(0).value, fnNames, locs) + " ?? ''}'.indexOf('${" + dartExpr(c.args.get(1).value, fnNames, locs) + " ?? ''}')";
                if ("substr".equals(fn) && c.args.size() >= 2) return "pxSubstr(" + ab + ")";
                if ("replace".equals(fn) && c.args.size() >= 3) return "'${" + dartExpr(c.args.get(0).value, fnNames, locs) + " ?? ''}'.replaceAll('${" + dartExpr(c.args.get(1).value, fnNames, locs) + " ?? ''}', '${" + dartExpr(c.args.get(2).value, fnNames, locs) + " ?? ''}')";
                if ("split".equals(fn) && c.args.size() >= 1) return "'${" + dartExpr(c.args.get(0).value, fnNames, locs) + " ?? ''}'.split('${" + (c.args.size() >= 2 ? dartExpr(c.args.get(1).value, fnNames, locs) : "' '") + " ?? ' '}')";
                PxWebFlutterGen.WebModCtx wctx = PxWebFlutterGen.TL_WCTX.get();
                String qFn = wctx != null ? wctx.resolveFn(fn, fnNames) : (fnNames.contains(fn) ? fn : null);
                if (qFn != null) return "pxFn_" + PxProjectCompiler.safeJavaId(qFn) + "(" + ab + ")";
            }
        }
        return "null";
    }

    public static void appendFlutterItems(List<PxAst.UiItem> items, Set<String> fnNames, Set<String> locs, StringBuilder d) {
        if (items == null) return;
        for (PxAst.UiItem it : items) {
            if (it instanceof PxAst.UiIf) {
                PxAst.UiIf uif = (PxAst.UiIf) it;
                for (PxAst.UiBranch b : uif.branches) {
                    d.append("        if (pxBool(").append(dartExpr(b.condition, fnNames, locs)).append(")) ...[\n");
                    appendFlutterItems(b.body, fnNames, locs, d);
                    d.append("        ],\n");
                }
                if (uif.elseBranch != null) appendFlutterItems(uif.elseBranch, fnNames, locs, d);
                continue;
            }
            if (it instanceof PxAst.UiFor) {
                PxAst.UiFor uf = (PxAst.UiFor) it;
                Set<String> nl = new HashSet<String>(locs); nl.add(uf.varName);
                d.append("        for (final ").append(PxProjectCompiler.safeJavaId(uf.varName))
                .append(" in (").append(dartExpr(uf.iterable, fnNames, locs)).append(" as Iterable? ?? const [])) ...[\n");
                appendFlutterItems(uf.body, fnNames, nl, d);
                d.append("        ],\n");
                continue;
            }
            if (!(it instanceof PxAst.UiWidget)) continue;
            PxAst.UiWidget w = (PxAst.UiWidget) it;
            String wt = w.widgetType;
            if ("button".equals(wt) || "btn".equals(wt)) {
                String lbl = !w.positionalArgs.isEmpty() ? ("'${" + dartExpr(w.positionalArgs.get(0), fnNames, locs) + " ?? ''}'") : "'Button'";
                d.append("        Padding(padding: const EdgeInsets.only(bottom: 10), child: ElevatedButton(\n")
                .append("          onPressed: () => setState(() {\n");
                if (w.events != null) {
                    for (List<PxAst.Stmt> body : w.events.values()) emitDartStmts(body, fnNames, new HashSet<String>(locs), "            ", d);
                }
                d.append("          }),\n          child: Text(").append(lbl).append("),\n        )),\n");
            } else if ("input".equals(wt)) {
                String bv = (!w.positionalArgs.isEmpty() && w.positionalArgs.get(0) instanceof PxAst.IdentExpr)
                ? ((PxAst.IdentExpr) w.positionalArgs.get(0)).name : "_input";
                String hint = (w.props != null && w.props.get("hint") instanceof PxAst.LiteralExpr)
                ? PxProjectCompiler.escJava(String.valueOf(((PxAst.LiteralExpr) w.props.get("hint")).value)).replace("'", "\\'") : "";
                d.append("        Padding(padding: const EdgeInsets.only(bottom: 10), child: TextField(\n")
                .append("          controller: ctrlFor('").append(PxProjectCompiler.escJava(bv)).append("'),\n")
                .append("          style: const TextStyle(color: Colors.white),\n")
                .append("          onChanged: (v) => setState(() => state['").append(PxProjectCompiler.escJava(bv)).append("'] = v),\n")
                .append("          decoration: InputDecoration(hintText: '").append(hint).append("', border: const OutlineInputBorder()),\n")
                .append("        )),\n");
            } else if ("text".equals(wt)) {
                String txt = !w.positionalArgs.isEmpty() ? ("'${" + dartExpr(w.positionalArgs.get(0), fnNames, locs) + " ?? ''}'") : "''";
                d.append("        Padding(padding: const EdgeInsets.symmetric(vertical: 6), child: Text(").append(txt)
                .append(", style: const TextStyle(color: Colors.white, fontSize: 15))),\n");
            } else if ("row".equals(wt)) {
                d.append("        Row(children: [\n");
                appendFlutterItems(w.children, fnNames, locs, d);
                d.append("        ]),\n");
            } else if ("card".equals(wt) || "box".equals(wt) || "hero".equals(wt)) {
                d.append("        Card(color: const Color(0xFF161B22), margin: const EdgeInsets.only(bottom: 10), child: Padding(padding: const EdgeInsets.all(14), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [\n");
                appendFlutterItems(w.children, fnNames, locs, d);
                d.append("        ]))),\n");
            } else if (!w.children.isEmpty()) {
                appendFlutterItems(w.children, fnNames, locs, d);
            }
        }
    }
}
