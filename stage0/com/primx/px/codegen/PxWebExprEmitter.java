package com.primx.px.codegen;

import com.primx.px.*;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class PxWebExprEmitter {

    private PxWebExprEmitter() {}

    public static String emitWebExpr(PxAst.Expr e, Set<String> fnNames, Set<String> clsNames, Set<String> asyncFns, Set<String> locs, boolean inClass) {
        if (e == null) return "null";
        if (e instanceof PxAst.LiteralExpr) {
            Object v = ((PxAst.LiteralExpr) e).value;
            if (v == null) return "null";
            return (v instanceof String) ? PxWebFlutterGen.jsStr((String) v) : String.valueOf(v);
        }
        if (e instanceof PxAst.ThisExpr) return "this";
        if (e instanceof PxAst.SuperExpr) return "super";
        if (e instanceof PxAst.IdentExpr) {
            String n = ((PxAst.IdentExpr) e).name;
            if (locs.contains(n) || "net".equals(n) || "http".equals(n) || "jaal".equals(n)
            || "hw".equals(n) || "yantra".equals(n) || "db".equals(n) || "khata".equals(n)
            || "file".equals(n) || "fs".equals(n) || "faile".equals(n) || "dialog".equals(n) || "sandesh".equals(n)
            || "canvas".equals(n) || "chitra".equals(n) || "timer".equals(n) || "samay".equals(n)
            || "nav".equals(n) || "disha".equals(n) || "sys".equals(n) || "tantra".equals(n) || "gupt".equals(n)
            || "regex".equals(n) || "dt".equals(n) || "json".equals(n) || "data".equals(n) || "stats".equals(n) || "aankda".equals(n)
            || "media".equals(n) || "awaz".equals(n) || "xml".equals(n)
            || "ml".equals(n) || "vec".equals(n) || "ai".equals(n) || "dimag".equals(n) || "game".equals(n) || "khel".equals(n)
            || "ws".equals(n) || "websocket".equals(n)) return n;
            PxWebFlutterGen.WebModCtx wctx = PxWebFlutterGen.TL_WCTX.get();
            String gName = wctx != null ? wctx.resolveGlobal(n) : null;
            if (gName != null) return "S[" + PxWebFlutterGen.jsStr(gName) + "]";
            String qFn = wctx != null ? wctx.resolveFn(n, fnNames) : (fnNames.contains(n) ? n : null);
            if (qFn != null) return "pxFn_" + PxProjectCompiler.safeJavaId(qFn);
            return "S[" + PxWebFlutterGen.jsStr(n) + "]";
        }
        if (e instanceof PxAst.TernaryExpr) {
            PxAst.TernaryExpr t = (PxAst.TernaryExpr) e;
            return "(pxBool(" + emitWebExpr(t.condition, fnNames, clsNames, asyncFns, locs, inClass) + ")?("
                    + emitWebExpr(t.thenExpr, fnNames, clsNames, asyncFns, locs, inClass) + "):(" + emitWebExpr(t.elseExpr, fnNames, clsNames, asyncFns, locs, inClass) + "))";
        }
        if (e instanceof PxAst.LambdaExpr) {
            PxAst.LambdaExpr lm = (PxAst.LambdaExpr) e;
            Set<String> nl = new HashSet<String>(locs);
            StringBuilder lb = new StringBuilder("((");
            for (int i = 0; i < lm.params.size(); i++) {
                if (i > 0) lb.append(',');
                String pn = lm.params.get(i).name;
                nl.add(pn);
                lb.append(pn);
            }
            lb.append(")=>");
            if (lm.exprBody != null) {
                lb.append('(').append(emitWebExpr(lm.exprBody, fnNames, clsNames, asyncFns, nl, inClass)).append("))");
            } else {
                lb.append("{\n");
                PxWebStmtEmitter.emitWebStmts(lm.blockBody, fnNames, clsNames, asyncFns, nl, inClass, lb);
                lb.append("})");
            }
            return lb.toString();
        }
        if (e instanceof PxAst.UnaryExpr) {
            PxAst.UnaryExpr u = (PxAst.UnaryExpr) e;
            return u.op == PxToken.Type.NOT ? ("(!pxBool(" + emitWebExpr(u.right, fnNames, clsNames, asyncFns, locs, inClass) + "))")
            : ("(-Number(" + emitWebExpr(u.right, fnNames, clsNames, asyncFns, locs, inClass) + "))");
        }
        if (e instanceof PxAst.BinaryExpr) {
            PxAst.BinaryExpr b = (PxAst.BinaryExpr) e;
            String l = emitWebExpr(b.left, fnNames, clsNames, asyncFns, locs, inClass), r = emitWebExpr(b.right, fnNames, clsNames, asyncFns, locs, inClass);
            if (b.op == PxToken.Type.PLUS) return "pxAdd(" + l + "," + r + ")";
            if (b.op == PxToken.Type.STAR) return "pxMul(" + l + "," + r + ")";
            if (b.op == PxToken.Type.AND) return "(pxBool(" + l + ")&&pxBool(" + r + "))";
            if (b.op == PxToken.Type.OR) return "(pxBool(" + l + ")||pxBool(" + r + "))";
            if (b.op == PxToken.Type.NULL_COALESCE) return "((" + l + ")??(" + r + "))";
            if (b.op == PxToken.Type.KW_IN) return "pxIn(" + l + "," + r + ")";
            return "(" + l + PxCppCodeGen.cppOp(b.op) + r + ")";
        }
        if (e instanceof PxAst.RangeExpr) {
            PxAst.RangeExpr r = (PxAst.RangeExpr) e;
            return "pxRange(" + emitWebExpr(r.start, fnNames, clsNames, asyncFns, locs, inClass) + "," + emitWebExpr(r.end, fnNames, clsNames, asyncFns, locs, inClass) + ")";
        }
        if (e instanceof PxAst.ListExpr) {
            StringBuilder lb = new StringBuilder("[");
            List<PxAst.Expr> els = ((PxAst.ListExpr) e).elements;
            for (int i = 0; i < els.size(); i++) { if (i > 0) lb.append(','); lb.append(emitWebExpr(els.get(i), fnNames, clsNames, asyncFns, locs, inClass)); }
            return lb.append(']').toString();
        }
        if (e instanceof PxAst.MapExpr) {
            StringBuilder mb = new StringBuilder("{");
            List<PxAst.MapEntry> ens = ((PxAst.MapExpr) e).entries;
            for (int i = 0; i < ens.size(); i++) {
                if (i > 0) mb.append(',');
                mb.append('[').append(emitWebExpr(ens.get(i).key, fnNames, clsNames, asyncFns, locs, inClass)).append("]:").append(emitWebExpr(ens.get(i).value, fnNames, clsNames, asyncFns, locs, inClass));
            }
            return mb.append('}').toString();
        }
        if (e instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) e;
            if (m.object instanceof PxAst.ThisExpr) return "this." + m.property;
            if (m.object instanceof PxAst.IdentExpr) {
                PxWebFlutterGen.WebModCtx wctx = PxWebFlutterGen.TL_WCTX.get();
                PxAnalyzer.ModuleUnit dep = wctx != null ? wctx.importedMod(((PxAst.IdentExpr) m.object).name) : null;
                if (dep != null) {
                    String dp = wctx.pfx(dep);
                    if (fnNames.contains(dp + m.property)) return "pxFn_" + PxProjectCompiler.safeJavaId(dp + m.property);
                    return "S[" + PxWebFlutterGen.jsStr(dp + m.property) + "]";
                }
            }
            return "pxProp(" + emitWebExpr(m.object, fnNames, clsNames, asyncFns, locs, inClass) + "," + PxWebFlutterGen.jsStr(m.property) + ")";
        }
        if (e instanceof PxAst.IndexExpr) {
            PxAst.IndexExpr ix = (PxAst.IndexExpr) e;
            if (ix.index instanceof PxAst.RangeExpr) {
                PxAst.RangeExpr re = (PxAst.RangeExpr) ix.index;
                return "pxSlice(" + emitWebExpr(ix.object, fnNames, clsNames, asyncFns, locs, inClass) + ","
                        + emitWebExpr(re.start, fnNames, clsNames, asyncFns, locs, inClass) + ","
                        + emitWebExpr(re.end, fnNames, clsNames, asyncFns, locs, inClass) + ")";
            }
            return "(" + emitWebExpr(ix.object, fnNames, clsNames, asyncFns, locs, inClass) + ")[" + emitWebExpr(ix.index, fnNames, clsNames, asyncFns, locs, inClass) + "]";
        }
        if (e instanceof PxAst.CallExpr) {
            PxAst.CallExpr c = (PxAst.CallExpr) e;
            StringBuilder ab = new StringBuilder();
            for (int i = 0; i < c.args.size(); i++) { if (i > 0) ab.append(','); ab.append(emitWebExpr(c.args.get(i).value, fnNames, clsNames, asyncFns, locs, inClass)); }
            if (c.callee instanceof PxAst.MemberExpr) {
                PxAst.MemberExpr m = (PxAst.MemberExpr) c.callee;
                if (m.object instanceof PxAst.SuperExpr) {
                    return (asyncFns.contains(m.property) ? "(await super." : "super.") + PxProjectCompiler.safeJavaId(m.property) + "(" + ab + ")" + (asyncFns.contains(m.property) ? ")" : "");
                }
                if (m.object instanceof PxAst.IdentExpr) {
                    String on = ((PxAst.IdentExpr) m.object).name;
                    PxWebFlutterGen.WebModCtx wctx = PxWebFlutterGen.TL_WCTX.get();
                    PxAnalyzer.ModuleUnit dep = wctx != null ? wctx.importedMod(on) : null;
                    if (dep != null) {
                        String dp = wctx.pfx(dep);
                        if (clsNames.contains(dp + m.property)) return "(new " + PxProjectCompiler.safeJavaId(dp + m.property) + "(" + ab + "))";
                        String qFn = dp + m.property;
                        if (fnNames.contains(qFn)) {
                            return (asyncFns.contains(qFn) ? "(await pxFn_" : "pxFn_") + PxProjectCompiler.safeJavaId(qFn) + "(" + ab + ")" + (asyncFns.contains(qFn) ? ")" : "");
                        }
                    }
                    if ("net".equals(on) || "http".equals(on) || "jaal".equals(on)
                            || "dialog".equals(on) || "sandesh".equals(on)) {
                        boolean isAsync = !"close".equals(m.property) && !"loading".equals(m.property)
                                && !"status".equals(m.property) && !"error".equals(m.property) && !"online".equals(m.property) && !"encode".equals(m.property);
                        return (isAsync ? "(await " : "") + on + "." + m.property + "(" + ab + ")" + (isAsync ? ")" : "");
                    }
                    if (("hw".equals(on) || "yantra".equals(on)) && ("pickFile".equals(m.property) || "pickImage".equals(m.property))) {
                        return "(await " + on + "." + m.property + "(" + ab + "))";
                    }
                    if (("file".equals(on) || "fs".equals(on)) && "asset".equals(m.property)) {
                        return "(await " + on + ".asset(" + ab + "))";
                    }
                    if ("hw".equals(on) || "yantra".equals(on) || "db".equals(on) || "khata".equals(on)
                    || "file".equals(on) || "fs".equals(on) || "faile".equals(on)
                    || "canvas".equals(on) || "chitra".equals(on) || "timer".equals(on) || "samay".equals(on)
                    || "nav".equals(on) || "disha".equals(on) || "sys".equals(on) || "tantra".equals(on) || "gupt".equals(on)
                    || "regex".equals(on) || "dt".equals(on) || "json".equals(on) || "data".equals(on) || "stats".equals(on) || "aankda".equals(on)
                    || "media".equals(on) || "awaz".equals(on) || "xml".equals(on)
                    || "ml".equals(on) || "vec".equals(on) || "game".equals(on) || "khel".equals(on)
                    || "ws".equals(on) || "websocket".equals(on)) {
                        return on + "." + m.property + "(" + ab + ")";
                    }
                }
                if (asyncFns.contains(m.property)) {
                    return "(await " + emitWebExpr(m.object, fnNames, clsNames, asyncFns, locs, inClass) + "." + PxProjectCompiler.safeJavaId(m.property) + "(" + ab + "))";
                }
                return "pxCall(" + emitWebExpr(m.object, fnNames, clsNames, asyncFns, locs, inClass) + "," + PxWebFlutterGen.jsStr(m.property) + ",[" + ab + "])";
            }
            if (c.callee instanceof PxAst.IdentExpr) {
                String fn = ((PxAst.IdentExpr) c.callee).name;
                PxWebFlutterGen.WebModCtx wctx = PxWebFlutterGen.TL_WCTX.get();
                String qCls = wctx != null ? wctx.resolveCls(fn, clsNames) : (clsNames.contains(fn) ? fn : null);
                if (qCls != null) return "(new " + PxProjectCompiler.safeJavaId(qCls) + "(" + ab + "))";
                String qFn = wctx != null ? wctx.resolveFn(fn, fnNames) : (fnNames.contains(fn) ? fn : null);
                if (qFn != null && !locs.contains(fn)) {
                    return (asyncFns.contains(qFn) ? "(await pxFn_" : "pxFn_") + PxProjectCompiler.safeJavaId(qFn) + "(" + ab + ")" + (asyncFns.contains(qFn) ? ")" : "");
                }
                boolean isAsyncBuiltin = "sleep".equals(fn) || "ruko".equals(fn) || "await".equals(fn) || "intezaar".equals(fn)
                        || "parallel".equals(fn) || "ek_saath".equals(fn);
                if ("input".equals(fn) || "pucho".equals(fn)) return "(await dialog.prompt(" + ab + "))";
                return (isAsyncBuiltin ? "(await pxBuiltin(" : "pxBuiltin(") + PxWebFlutterGen.jsStr(fn) + ",[" + ab + "])" + (isAsyncBuiltin ? ")" : "");
            }
        }
        return "null";
    }
}
