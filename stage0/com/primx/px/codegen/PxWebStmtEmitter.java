package com.primx.px.codegen;

import com.primx.px.*;
import java.util.Collections;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class PxWebStmtEmitter {

    private PxWebStmtEmitter() {}

    public static Set<String> computeWebAsyncFns(PxAnalyzer.Result analysis, PxWebFlutterGen.WebModCtx wctx) {
        Set<String> asyncSet = new HashSet<String>();
        if (analysis == null) return asyncSet;
        List<String> keys = new ArrayList<String>();
        List<PxAst.FunctionDecl> all = new ArrayList<PxAst.FunctionDecl>();
        if (analysis.topoOrder != null) {
            for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                if (mu == null || mu.program == null) continue;
                String pfx = wctx.pfx(mu);
                for (PxAst.FunctionDecl f : mu.program.functions) { keys.add(pfx + f.name); all.add(f); }
                for (PxAst.ClassDecl c : mu.program.classes) {
                    for (PxAst.FunctionDecl m : c.methods) { keys.add(m.name); all.add(m); }
                }
            }
        }
        if (analysis.allScreens != null) {
            for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                for (PxAst.FunctionDecl f : sc.methods) { keys.add(f.name); all.add(f); }
            }
        }
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int i = 0; i < all.size(); i++) {
                String k = keys.get(i);
                PxAst.FunctionDecl f = all.get(i);
                if (!asyncSet.contains(k) && stmtsNeedAsync(f.body, asyncSet)) {
                    asyncSet.add(k);
                    asyncSet.add(f.name);
                    changed = true;
                }
            }
        }
        return asyncSet;
    }

    public static boolean stmtsNeedAsync(List<PxAst.Stmt> stmts, Set<String> asyncSet) {
        if (stmts == null) return false;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt && exprNeedsAsync(((PxAst.AssignStmt) s).value, asyncSet)) return true;
            if (s instanceof PxAst.ReturnStmt && exprNeedsAsync(((PxAst.ReturnStmt) s).value, asyncSet)) return true;
            if (s instanceof PxAst.ExprStmt && exprNeedsAsync(((PxAst.ExprStmt) s).expr, asyncSet)) return true;
            if (s instanceof PxAst.IfStmt) {
                for (PxAst.IfBranch b : ((PxAst.IfStmt) s).branches) {
                    if (exprNeedsAsync(b.condition, asyncSet) || stmtsNeedAsync(b.body, asyncSet)) return true;
                }
                if (stmtsNeedAsync(((PxAst.IfStmt) s).elseBranch, asyncSet)) return true;
            }
            if (s instanceof PxAst.ForStmt && (exprNeedsAsync(((PxAst.ForStmt) s).iterable, asyncSet) || stmtsNeedAsync(((PxAst.ForStmt) s).body, asyncSet))) return true;
            if (s instanceof PxAst.WhileStmt && (exprNeedsAsync(((PxAst.WhileStmt) s).condition, asyncSet) || stmtsNeedAsync(((PxAst.WhileStmt) s).body, asyncSet))) return true;
            if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                if (stmtsNeedAsync(ts.tryBody, asyncSet) || stmtsNeedAsync(ts.catchBody, asyncSet) || stmtsNeedAsync(ts.finallyBody, asyncSet)) return true;
            }
        }
        return false;
    }

    public static boolean exprNeedsAsync(PxAst.Expr e, Set<String> asyncSet) {
        if (e == null) return false;
        if (e instanceof PxAst.CallExpr) {
            PxAst.CallExpr c = (PxAst.CallExpr) e;
            for (PxAst.CallArg a : c.args) if (exprNeedsAsync(a.value, asyncSet)) return true;
            if (c.callee instanceof PxAst.IdentExpr) {
                String fn = ((PxAst.IdentExpr) c.callee).name;
                if ("sleep".equals(fn) || "ruko".equals(fn) || "await".equals(fn) || "intezaar".equals(fn)
                        || "input".equals(fn) || "pucho".equals(fn) || "parallel".equals(fn) || "ek_saath".equals(fn)
                        || asyncSet.contains(fn)) return true;
            } else if (c.callee instanceof PxAst.MemberExpr) {
                PxAst.MemberExpr m = (PxAst.MemberExpr) c.callee;
                if (m.object instanceof PxAst.IdentExpr) {
                    String on = ((PxAst.IdentExpr) m.object).name;
                    if ("net".equals(on) || "http".equals(on) || "jaal".equals(on)
                            || "dialog".equals(on) || "sandesh".equals(on)) return true;
                    if (("hw".equals(on) || "yantra".equals(on)) && ("pickFile".equals(m.property) || "pickImage".equals(m.property))) return true;
                    if (("file".equals(on) || "fs".equals(on)) && "asset".equals(m.property)) return true;
                }
                if (asyncSet.contains(m.property)) return true;
            }
        } else if (e instanceof PxAst.BinaryExpr) {
            return exprNeedsAsync(((PxAst.BinaryExpr) e).left, asyncSet) || exprNeedsAsync(((PxAst.BinaryExpr) e).right, asyncSet);
        } else if (e instanceof PxAst.UnaryExpr) {
            return exprNeedsAsync(((PxAst.UnaryExpr) e).right, asyncSet);
        } else if (e instanceof PxAst.TernaryExpr) {
            PxAst.TernaryExpr t = (PxAst.TernaryExpr) e;
            return exprNeedsAsync(t.condition, asyncSet) || exprNeedsAsync(t.thenExpr, asyncSet) || exprNeedsAsync(t.elseExpr, asyncSet);
        }
        return false;
    }

    public static void emitWebClass(String qClsName, PxAnalyzer.ModuleUnit owner, PxAst.ClassDecl c, Set<String> fnNames, Set<String> clsNames, Set<String> asyncFns, StringBuilder h) {
        h.append("class ").append(PxProjectCompiler.safeJavaId(qClsName));
        if (c.superClass != null) {
            PxWebFlutterGen.WebModCtx wctx = PxWebFlutterGen.TL_WCTX.get();
            String qSup = wctx != null ? wctx.resolveSuper(owner, c.superClass, clsNames) : null;
            if (qSup == null) qSup = c.superClass.indexOf('.') >= 0 ? c.superClass.substring(c.superClass.indexOf('.') + 1) : c.superClass;
            h.append(" extends ").append(PxProjectCompiler.safeJavaId(qSup));
        }
        h.append("{\nconstructor(..._a){\n");
        if (c.superClass != null) h.append("super(..._a);\n");
        Set<String> emptyLocs = Collections.emptySet();
        for (PxAst.FieldDecl fd : c.fields) {
            h.append("this.").append(fd.name).append('=').append(PxWebExprEmitter.emitWebExpr(fd.defaultValue, fnNames, clsNames, asyncFns, emptyLocs, false)).append(";\n");
        }
        boolean hasInit = false;
        for (PxAst.FunctionDecl m : c.methods) if ("init".equals(m.name)) { hasInit = true; break; }
        if (hasInit) {
            h.append("this.init(..._a);\n");
        } else {
            for (int i = 0; i < c.fields.size(); i++) {
                h.append("if(_a.length>").append(i).append(")this.").append(c.fields.get(i).name).append("=_a[").append(i).append("];\n");
            }
        }
        h.append("}\ntoMap(){return Object.assign({},this);}\n");
        for (PxAst.FunctionDecl m : c.methods) {
            boolean isAs = asyncFns.contains(m.name);
            Set<String> locs = new HashSet<String>();
            h.append(isAs ? "async " : "").append(PxProjectCompiler.safeJavaId(m.name)).append("(");
            for (int i = 0; i < m.params.size(); i++) {
                if (i > 0) h.append(',');
                String pn = m.params.get(i).name;
                locs.add(pn);
                h.append(pn);
                if (m.params.get(i).defaultValue != null) {
                    h.append('=').append(PxWebExprEmitter.emitWebExpr(m.params.get(i).defaultValue, fnNames, clsNames, asyncFns, locs, false));
                }
            }
            h.append("){\n");
            emitWebStmts(m.body, fnNames, clsNames, asyncFns, locs, true, h);
            h.append("}\n");
        }
        h.append("}\n");
    }

    public static void emitWebFn(String qFnName, PxAst.FunctionDecl f, Set<String> fnNames, Set<String> clsNames, Set<String> asyncFns, StringBuilder h) {
        Set<String> locs = new HashSet<String>();
        boolean isAs = asyncFns.contains(qFnName);
        h.append(isAs ? "async function pxFn_" : "function pxFn_").append(PxProjectCompiler.safeJavaId(qFnName)).append("(");
        for (int i = 0; i < f.params.size(); i++) {
            if (i > 0) h.append(',');
            String pn = f.params.get(i).name;
            locs.add(pn);
            h.append(pn);
            if (f.params.get(i).defaultValue != null) {
                h.append('=').append(PxWebExprEmitter.emitWebExpr(f.params.get(i).defaultValue, fnNames, clsNames, asyncFns, locs, false));
            }
        }
        h.append("){\n");
        emitWebStmts(f.body, fnNames, clsNames, asyncFns, locs, false, h);
        h.append("}\n");
    }

    public static void emitWebStmts(List<PxAst.Stmt> stmts, Set<String> fnNames, Set<String> clsNames, Set<String> asyncFns, Set<String> locs, boolean inClass, StringBuilder h) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt) {
                PxAst.AssignStmt a = (PxAst.AssignStmt) s;
                if (a.isLocal && a.target instanceof PxAst.IdentExpr && locs instanceof HashSet) {
                    String vn = ((PxAst.IdentExpr) a.target).name;
                    String rhs = PxWebExprEmitter.emitWebExpr(a.value, fnNames, clsNames, asyncFns, locs, inClass);
                    if (locs.add(vn)) h.append("let ").append(vn).append('=').append(rhs).append(";\n");
                    else h.append(vn).append('=').append(rhs).append(";\n");
                } else {
                    h.append(PxWebExprEmitter.emitWebExpr(a.target, fnNames, clsNames, asyncFns, locs, inClass)).append('=').append(PxWebExprEmitter.emitWebExpr(a.value, fnNames, clsNames, asyncFns, locs, inClass)).append(";\n");
                }
            } else if (s instanceof PxAst.IfStmt) {
                PxAst.IfStmt ifs = (PxAst.IfStmt) s;
                for (int i = 0; i < ifs.branches.size(); i++) {
                    PxAst.IfBranch b = ifs.branches.get(i);
                    h.append(i == 0 ? "if(pxBool(" : "else if(pxBool(").append(PxWebExprEmitter.emitWebExpr(b.condition, fnNames, clsNames, asyncFns, locs, inClass)).append(")){\n");
                    emitWebStmts(b.body, fnNames, clsNames, asyncFns, locs, inClass, h);
                    h.append("}\n");
                }
                if (ifs.elseBranch != null) { h.append("else{\n"); emitWebStmts(ifs.elseBranch, fnNames, clsNames, asyncFns, locs, inClass, h); h.append("}\n"); }
            } else if (s instanceof PxAst.ForStmt) {
                PxAst.ForStmt f = (PxAst.ForStmt) s;
                Set<String> nl = new HashSet<String>(locs); nl.add(f.varName);
                h.append("for(const ").append(f.varName).append(" of (").append(PxWebExprEmitter.emitWebExpr(f.iterable, fnNames, clsNames, asyncFns, locs, inClass)).append("||[])){\n");
                emitWebStmts(f.body, fnNames, clsNames, asyncFns, nl, inClass, h);
                h.append("}\n");
            } else if (s instanceof PxAst.WhileStmt) {
                PxAst.WhileStmt w = (PxAst.WhileStmt) s;
                h.append("for(let _g=0;_g<500000&&pxBool(").append(PxWebExprEmitter.emitWebExpr(w.condition, fnNames, clsNames, asyncFns, locs, inClass)).append(");_g++){\n");
                emitWebStmts(w.body, fnNames, clsNames, asyncFns, locs, inClass, h);
                h.append("}\n");
            } else if (s instanceof PxAst.ReturnStmt) {
                PxAst.ReturnStmt r = (PxAst.ReturnStmt) s;
                h.append("return ").append(r.value != null ? PxWebExprEmitter.emitWebExpr(r.value, fnNames, clsNames, asyncFns, locs, inClass) : "null").append(";\n");
            } else if (s instanceof PxAst.BreakStmt) { h.append("break;\n"); }
            else if (s instanceof PxAst.ContinueStmt) { h.append("continue;\n"); }
            else if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                h.append("try{\n");
                emitWebStmts(ts.tryBody, fnNames, clsNames, asyncFns, locs, inClass, h);
                h.append("}catch(_e){\n");
                if (ts.catchVar != null && !ts.catchVar.isEmpty()) {
                    h.append("const ").append(ts.catchVar).append("=(_e&&_e.message)?_e.message:String(_e);\n");
                }
                if (ts.catchBody != null) emitWebStmts(ts.catchBody, fnNames, clsNames, asyncFns, locs, inClass, h);
                h.append("}");
                if (ts.finallyBody != null) { h.append("finally{\n"); emitWebStmts(ts.finallyBody, fnNames, clsNames, asyncFns, locs, inClass, h); h.append("}"); }
                h.append("\n");
            } else if (s instanceof PxAst.MatchStmt) {
                PxAst.MatchStmt ms = (PxAst.MatchStmt) s;
                String mv = "_mt" + (System.identityHashCode(ms) & 0xFFFF);
                h.append("{const ").append(mv).append('=').append(PxWebExprEmitter.emitWebExpr(ms.target, fnNames, clsNames, asyncFns, locs, inClass)).append(";\n");
                for (int i = 0; i < ms.cases.size(); i++) {
                    PxAst.MatchCase mc = ms.cases.get(i);
                    h.append(i == 0 ? "if(" : "else if(");
                    for (int j = 0; j < mc.patterns.size(); j++) {
                        if (j > 0) h.append("||");
                        h.append(mv).append("==").append(PxWebExprEmitter.emitWebExpr(mc.patterns.get(j), fnNames, clsNames, asyncFns, locs, inClass));
                    }
                    h.append("){\n");
                    emitWebStmts(mc.body, fnNames, clsNames, asyncFns, locs, inClass, h);
                    h.append("}\n");
                }
                if (ms.defaultBody != null) {
                    h.append(ms.cases.isEmpty() ? "{\n" : "else{\n");
                    emitWebStmts(ms.defaultBody, fnNames, clsNames, asyncFns, locs, inClass, h);
                    h.append("}\n");
                }
                h.append("}\n");
            } else if (s instanceof PxAst.ThrowStmt) {
                h.append("throw new Error(pxStr(").append(PxWebExprEmitter.emitWebExpr(((PxAst.ThrowStmt) s).value, fnNames, clsNames, asyncFns, locs, inClass)).append("));\n");
            } else if (s instanceof PxAst.ExprStmt) {
                PxAst.Expr ex = ((PxAst.ExprStmt) s).expr;
                if (ex instanceof PxAst.IdentExpr) {
                    String rawFn = ((PxAst.IdentExpr) ex).name;
                    PxWebFlutterGen.WebModCtx wctx = PxWebFlutterGen.TL_WCTX.get();
                    String qFn = wctx != null ? wctx.resolveFn(rawFn, fnNames) : (fnNames.contains(rawFn) ? rawFn : null);
                    if (qFn != null && !locs.contains(rawFn)) {
                        h.append(asyncFns.contains(qFn) ? "await pxFn_" : "pxFn_").append(PxProjectCompiler.safeJavaId(qFn)).append("();\n");
                    } else {
                        h.append(PxWebExprEmitter.emitWebExpr(ex, fnNames, clsNames, asyncFns, locs, inClass)).append(";\n");
                    }
                } else {
                    h.append(PxWebExprEmitter.emitWebExpr(ex, fnNames, clsNames, asyncFns, locs, inClass)).append(";\n");
                }
            }
        }
    }
}
