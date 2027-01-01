package com.primx.px.bytecode;

import com.primx.px.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PxBytecodeCompiler {

    private static final Set<String> BUILTIN_MODULES = new HashSet<String>(Arrays.asList(
            "net", "http", "jaal", "json", "file", "fs", "faile", "db", "khata", "hw", "yantra",
            "sys", "sh", "crypto", "tantra", "gupt", "canvas", "chitra", "media", "awaz",
            "dialog", "sandesh", "timer", "samay", "android", "java", "server", "seva",
            "regex", "dt", "nav", "disha", "sock", "socket", "taar", "data", "stats", "aankda", "xml",
            "ml", "vec", "ai", "dimag", "game", "khel", "ws", "websocket"
    ));

    private static final class LoopCtx {
        final List<Integer> breakJumps = new ArrayList<Integer>();
        final List<Integer> continueJumps = new ArrayList<Integer>();
        final int tryDepth;
        final int finallyDepth;

        LoopCtx(int tryDepth, int finallyDepth) {
            this.tryDepth = tryDepth;
            this.finallyDepth = finallyDepth;
        }
    }

    private final PxBytecode.Module mod = new PxBytecode.Module();
    private final Set<String> moduleAliases = new HashSet<String>();
    private final Map<String, String> modPrefixes = new HashMap<String, String>();
    private PxAnalyzer.ModuleUnit entryMod;
    private PxAnalyzer.ModuleUnit currentMod;
    private final Map<String, Integer> classIds = new LinkedHashMap<String, Integer>();
    private final Map<String, PxAst.ClassDecl> classDecls = new LinkedHashMap<String, PxAst.ClassDecl>();
    private final Map<String, PxAst.FunctionDecl> fnDecls = new LinkedHashMap<String, PxAst.FunctionDecl>();

    private String modPrefix(PxAnalyzer.ModuleUnit mu) {
        if (mu == null || mu == entryMod) return "";
        String p = modPrefixes.get(mu.key);
        return p != null ? p : "";
    }
    private final List<LoopCtx> loopStack = new ArrayList<LoopCtx>();
    private final List<List<PxAst.Stmt>> finallyStack = new ArrayList<List<PxAst.Stmt>>();
    private int funcFinallyBase = 0;
    private int tryDepth = 0;
    private int tempSeq = 0;

    private PxBytecodeCompiler() {
    }

    public static PxBytecode.Module compile(PxAnalyzer.Result analysis) {
        if (analysis == null || analysis.hasErrors() || analysis.program == null) {
            throw new IllegalStateException(analysis != null ? analysis.formatReport() : "Invalid analysis result");
        }
        return new PxBytecodeCompiler().build(analysis);
    }

    public static byte[] compileToBytes(PxAnalyzer.Result analysis) throws Exception {
        return compile(analysis).toBytes();
    }

    private PxBytecode.Module build(PxAnalyzer.Result analysis) {
        if (analysis.program.appConfig != null && analysis.program.appConfig.name != null
                && !analysis.program.appConfig.name.trim().isEmpty()) {
            mod.appName = analysis.program.appConfig.name.trim();
        }
        mod.targetMode = analysis.targetMode != null ? analysis.targetMode : "app";
        mod.strictMode = analysis.strictMode;
        if (analysis.allPermissions != null) mod.permissions.addAll(analysis.allPermissions);
        if (analysis.deniedPermissions != null) mod.deniedPermissions.addAll(analysis.deniedPermissions);

        entryMod = analysis.entryModule;
        List<PxAst.ClassDecl> orderedClasses = new ArrayList<PxAst.ClassDecl>();
        List<PxAnalyzer.ModuleUnit> classOwners = new ArrayList<PxAnalyzer.ModuleUnit>();
        List<PxAst.FunctionDecl> orderedFns = new ArrayList<PxAst.FunctionDecl>();
        List<PxAnalyzer.ModuleUnit> fnOwners = new ArrayList<PxAnalyzer.ModuleUnit>();

        if (analysis.topoOrder != null) {
            for (int mi = 0; mi < analysis.topoOrder.size(); mi++) {
                PxAnalyzer.ModuleUnit mu = analysis.topoOrder.get(mi);
                if (mu == null || mu.program == null) continue;
                String pfx = (mu == entryMod) ? "" : ("m" + mi + "_");
                modPrefixes.put(mu.key, pfx);
                for (PxAst.UseDecl ud : mu.program.uses) {
                    if ("java".equals(ud.kind) && ud.alias != null) {
                        mod.javaImports.put(ud.alias, ud.modulePath);
                    } else if (!ud.isNativeHeader && "px".equals(ud.kind) && ud.alias != null && !BUILTIN_MODULES.contains(ud.modulePath)) {
                        moduleAliases.add(ud.alias);
                    }
                }
                for (PxAst.ClassDecl cls : mu.program.classes) {
                    String qCls = pfx + cls.name;
                    if (!classIds.containsKey(qCls)) {
                        classIds.put(qCls, Integer.valueOf(orderedClasses.size()));
                        classDecls.put(qCls, cls);
                        orderedClasses.add(cls);
                        classOwners.add(mu);
                    }
                }
                for (PxAst.FunctionDecl fn : mu.program.functions) {
                    String qFn = pfx + fn.name;
                    fnDecls.put(qFn, fn);
                    orderedFns.add(fn);
                    fnOwners.add(mu);
                }
            }
        }
        if (analysis.allScreens != null) {
            for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                for (PxAst.FunctionDecl fn : sc.methods) {
                    fnDecls.put(fn.name, fn);
                    orderedFns.add(fn);
                    fnOwners.add(entryMod);
                }
            }
        }

        for (int i = 0; i < orderedFns.size(); i++) {
            currentMod = fnOwners.get(i);
            compileFunction(orderedFns.get(i), "", modPrefix(currentMod));
        }

        for (int i = 0; i < orderedClasses.size(); i++) {
            currentMod = classOwners.get(i);
            compileClass(orderedClasses.get(i), modPrefix(currentMod));
        }

        if (analysis.topoOrder != null) {
            for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                if (mu != null && mu.program != null && mu.program.topLevelStmts != null) {
                    currentMod = mu;
                    emitStmts(mod.topLevel, mu.program.topLevelStmts, false);
                }
            }
        }
        currentMod = entryMod;
        mod.topLevel.emit(PxBytecode.OP_HALT, 1);
        return mod;
    }

    private int compileFunction(PxAst.FunctionDecl fn, String ownerClass, String fnPrefix) {
        PxBytecode.Chunk c = new PxBytecode.Chunk();
        int line = spanLine(fn.span);
        String[] paramNames = new String[fn.params.size()];
        for (int i = 0; i < fn.params.size(); i++) {
            PxAst.Param p = fn.params.get(i);
            paramNames[i] = p.name;
            emitParamDefault(c, p, Long.valueOf(0L));
        }
        int savedTry = tryDepth;
        int savedFinBase = funcFinallyBase;
        tryDepth = 0;
        funcFinallyBase = finallyStack.size();
        emitStmts(c, fn.body, true);
        tryDepth = savedTry;
        funcFinallyBase = savedFinBase;
        c.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(null), line);
        c.emit(PxBytecode.OP_RET, line);
        int fnId = mod.functions.size();
        String regName = (ownerClass == null || ownerClass.isEmpty()) ? (fnPrefix + fn.name) : fn.name;
        mod.functions.add(new PxBytecode.FnDef(regName, ownerClass, paramNames, fn.isNative, fn.isShared, c));
        return fnId;
    }

    private void compileClass(PxAst.ClassDecl cls, String clsPrefix) {
        String qClsName = clsPrefix + cls.name;
        String superName = resolveSuperQName(cls.superClass, clsPrefix);
        String[] fieldNames = new String[cls.fields.size()];
        PxBytecode.Chunk initChunk = new PxBytecode.Chunk();
        for (int i = 0; i < cls.fields.size(); i++) {
            PxAst.FieldDecl fd = cls.fields.get(i);
            fieldNames[i] = fd.name;
            int ln = spanLine(fd.span);
            initChunk.emit(PxBytecode.OP_LOAD_THIS, ln);
            if (fd.defaultValue != null) emitExpr(initChunk, fd.defaultValue);
            else initChunk.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(null), ln);
            initChunk.emit(PxBytecode.OP_SET_PROP, mod.addConst(fd.name), ln);
        }
        initChunk.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(null), spanLine(cls.span));
        initChunk.emit(PxBytecode.OP_RET, spanLine(cls.span));

        int[] mIds = new int[cls.methods.size()];
        for (int i = 0; i < cls.methods.size(); i++) {
            mIds[i] = compileFunction(cls.methods.get(i), qClsName, "");
        }
        mod.classes.add(new PxBytecode.ClassDef(qClsName, superName == null ? "" : superName, fieldNames, initChunk, mIds));
    }

    private String resolveSuperQName(String rawSuper, String clsPrefix) {
        if (rawSuper == null || rawSuper.isEmpty()) return "";
        int dot = rawSuper.indexOf('.');
        if (dot > 0 && currentMod != null) {
            PxAnalyzer.ModuleUnit dep = currentMod.imports.get(rawSuper.substring(0, dot));
            String name = rawSuper.substring(dot + 1);
            return dep != null ? (modPrefix(dep) + name) : name;
        }
        if (classDecls.containsKey(clsPrefix + rawSuper)) return clsPrefix + rawSuper;
        return rawSuper;
    }

    private void emitParamDefault(PxBytecode.Chunk c, PxAst.Param p, Object fallback) {
        int ln = spanLine(p.span);
        int nameIdx = mod.addConst(p.name);
        c.emit(PxBytecode.OP_LOAD_VAR, nameIdx, ln);
        int jmp = c.emit(PxBytecode.OP_JMP_NOT_UNSET, 0, ln);
        if (p.defaultValue != null) emitExpr(c, p.defaultValue);
        else c.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(fallback), ln);
        c.emit(PxBytecode.OP_DEF_LOCAL, nameIdx, ln);
        c.patchA1(jmp, c.pos());
    }

    private void emitStmts(PxBytecode.Chunk c, List<PxAst.Stmt> stmts, boolean inFunc) {
        if (stmts == null) return;
        for (int i = 0; i < stmts.size(); i++) {
            emitStmt(c, stmts.get(i), inFunc);
        }
    }

    private void emitStmt(PxBytecode.Chunk c, PxAst.Stmt s, boolean inFunc) {
        if (s == null) return;
        int ln = spanLine(s.span);

        if (s instanceof PxAst.AssignStmt) {
            PxAst.AssignStmt a = (PxAst.AssignStmt) s;
            if (a.target instanceof PxAst.IdentExpr) {
                emitExpr(c, a.value);
                c.emit(a.isLocal ? PxBytecode.OP_DEF_LOCAL : PxBytecode.OP_STORE_VAR,
                        mod.addConst(((PxAst.IdentExpr) a.target).name), ln);
            } else if (a.target instanceof PxAst.MemberExpr) {
                PxAst.MemberExpr m = (PxAst.MemberExpr) a.target;
                emitExpr(c, m.object);
                emitExpr(c, a.value);
                c.emit(PxBytecode.OP_SET_PROP, mod.addConst(m.property), ln);
            } else if (a.target instanceof PxAst.IndexExpr) {
                PxAst.IndexExpr ix = (PxAst.IndexExpr) a.target;
                emitExpr(c, ix.object);
                emitExpr(c, ix.index);
                emitExpr(c, a.value);
                c.emit(PxBytecode.OP_SET_IDX, ln);
            }
            return;
        }

        if (s instanceof PxAst.IfStmt) {
            PxAst.IfStmt ifs = (PxAst.IfStmt) s;
            List<Integer> endJumps = new ArrayList<Integer>();
            for (int i = 0; i < ifs.branches.size(); i++) {
                PxAst.IfBranch b = ifs.branches.get(i);
                emitExpr(c, b.condition);
                int jmpNext = c.emit(PxBytecode.OP_JMP_FALSE, 0, spanLine(b.span));
                emitStmts(c, b.body, inFunc);
                endJumps.add(Integer.valueOf(c.emit(PxBytecode.OP_JMP, 0, ln)));
                c.patchA1(jmpNext, c.pos());
            }
            if (ifs.elseBranch != null) emitStmts(c, ifs.elseBranch, inFunc);
            int endPos = c.pos();
            for (int i = 0; i < endJumps.size(); i++) c.patchA1(endJumps.get(i).intValue(), endPos);
            return;
        }

        if (s instanceof PxAst.WhileStmt) {
            PxAst.WhileStmt ws = (PxAst.WhileStmt) s;
            LoopCtx lctx = new LoopCtx(tryDepth, finallyStack.size());
            loopStack.add(lctx);
            int lTop = c.pos();
            emitExpr(c, ws.condition);
            int jmpEnd = c.emit(PxBytecode.OP_JMP_FALSE, 0, ln);
            emitStmts(c, ws.body, inFunc);
            c.emit(PxBytecode.OP_JMP, lTop, ln);
            int lEnd = c.pos();
            c.patchA1(jmpEnd, lEnd);
            for (int j : lctx.continueJumps) c.patchA1(j, lTop);
            for (int j : lctx.breakJumps) c.patchA1(j, lEnd);
            loopStack.remove(loopStack.size() - 1);
            return;
        }

        if (s instanceof PxAst.ForStmt) {
            PxAst.ForStmt fs = (PxAst.ForStmt) s;
            int seq = tempSeq++;
            int itIdx = mod.addConst("__it_" + seq);
            int ixIdx = mod.addConst("__ix_" + seq);
            int lnIdx = mod.addConst("__ln_" + seq);
            int varIdx = mod.addConst(fs.varName);

            emitExpr(c, fs.iterable);
            c.emit(PxBytecode.OP_TO_ITER, ln);
            c.emit(PxBytecode.OP_DEF_LOCAL, itIdx, ln);
            c.emit(PxBytecode.OP_LOAD_VAR, itIdx, ln);
            c.emit(PxBytecode.OP_ITER_LEN, ln);
            c.emit(PxBytecode.OP_DEF_LOCAL, lnIdx, ln);
            c.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(Long.valueOf(0L)), ln);
            c.emit(PxBytecode.OP_DEF_LOCAL, ixIdx, ln);

            LoopCtx lctx = new LoopCtx(tryDepth, finallyStack.size());
            loopStack.add(lctx);
            int lTop = c.pos();
            c.emit(PxBytecode.OP_LOAD_VAR, ixIdx, ln);
            c.emit(PxBytecode.OP_LOAD_VAR, lnIdx, ln);
            c.emit(PxBytecode.OP_LT, ln);
            int jmpEnd = c.emit(PxBytecode.OP_JMP_FALSE, 0, ln);

            c.emit(PxBytecode.OP_LOAD_VAR, itIdx, ln);
            c.emit(PxBytecode.OP_LOAD_VAR, ixIdx, ln);
            c.emit(PxBytecode.OP_GET_IDX, ln);
            c.emit(PxBytecode.OP_DEF_LOCAL, varIdx, ln);

            emitStmts(c, fs.body, inFunc);
            int lStep = c.pos();
            c.emit(PxBytecode.OP_LOAD_VAR, ixIdx, ln);
            c.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(Long.valueOf(1L)), ln);
            c.emit(PxBytecode.OP_ADD, ln);
            c.emit(PxBytecode.OP_STORE_VAR, ixIdx, ln);
            c.emit(PxBytecode.OP_JMP, lTop, ln);

            int lEnd = c.pos();
            c.patchA1(jmpEnd, lEnd);
            for (int j : lctx.continueJumps) c.patchA1(j, lStep);
            for (int j : lctx.breakJumps) c.patchA1(j, lEnd);
            loopStack.remove(loopStack.size() - 1);
            return;
        }

        if (s instanceof PxAst.BreakStmt) {
            if (!loopStack.isEmpty()) {
                LoopCtx top = loopStack.get(loopStack.size() - 1);
                for (int k = top.tryDepth; k < tryDepth; k++) c.emit(PxBytecode.OP_TRY_POP, ln);
                emitActiveFinallies(c, top.finallyDepth, top.tryDepth, inFunc);
                top.breakJumps.add(Integer.valueOf(c.emit(PxBytecode.OP_JMP, 0, ln)));
            }
            return;
        }

        if (s instanceof PxAst.ContinueStmt) {
            if (!loopStack.isEmpty()) {
                LoopCtx top = loopStack.get(loopStack.size() - 1);
                for (int k = top.tryDepth; k < tryDepth; k++) c.emit(PxBytecode.OP_TRY_POP, ln);
                emitActiveFinallies(c, top.finallyDepth, top.tryDepth, inFunc);
                top.continueJumps.add(Integer.valueOf(c.emit(PxBytecode.OP_JMP, 0, ln)));
            }
            return;
        }

        if (s instanceof PxAst.MatchStmt) {
            PxAst.MatchStmt ms = (PxAst.MatchStmt) s;
            int mtIdx = mod.addConst("__mt_" + (tempSeq++));
            emitExpr(c, ms.target);
            c.emit(PxBytecode.OP_DEF_LOCAL, mtIdx, ln);
            List<Integer> endJumps = new ArrayList<Integer>();
            for (int i = 0; i < ms.cases.size(); i++) {
                PxAst.MatchCase mc = ms.cases.get(i);
                List<Integer> bodyJumps = new ArrayList<Integer>();
                for (int p = 0; p < mc.patterns.size(); p++) {
                    c.emit(PxBytecode.OP_LOAD_VAR, mtIdx, ln);
                    emitExpr(c, mc.patterns.get(p));
                    c.emit(PxBytecode.OP_EQ, ln);
                    bodyJumps.add(Integer.valueOf(c.emit(PxBytecode.OP_JMP_TRUE, 0, ln)));
                }
                int jmpNext = c.emit(PxBytecode.OP_JMP, 0, ln);
                int bodyPos = c.pos();
                for (int j : bodyJumps) c.patchA1(j, bodyPos);
                emitStmts(c, mc.body, inFunc);
                endJumps.add(Integer.valueOf(c.emit(PxBytecode.OP_JMP, 0, ln)));
                c.patchA1(jmpNext, c.pos());
            }
            if (ms.defaultBody != null) emitStmts(c, ms.defaultBody, inFunc);
            int endPos = c.pos();
            for (int j : endJumps) c.patchA1(j, endPos);
            return;
        }

        if (s instanceof PxAst.TryStmt) {
            PxAst.TryStmt ts = (PxAst.TryStmt) s;
            boolean hasFin = ts.finallyBody != null && !ts.finallyBody.isEmpty();
            int pushIdx = c.emit(PxBytecode.OP_TRY_PUSH, 0, ln);
            tryDepth++;
            if (hasFin) finallyStack.add(ts.finallyBody);
            emitStmts(c, ts.tryBody, inFunc);
            if (hasFin) finallyStack.remove(finallyStack.size() - 1);
            tryDepth--;
            c.emit(PxBytecode.OP_TRY_POP, ln);
            if (hasFin) emitStmts(c, ts.finallyBody, inFunc);
            int jmpAfter = c.emit(PxBytecode.OP_JMP, 0, ln);

            c.patchA1(pushIdx, c.pos());
            if (ts.catchBody != null) {
                if (ts.catchVar != null && !ts.catchVar.isEmpty()) {
                    c.emit(PxBytecode.OP_DEF_LOCAL, mod.addConst(ts.catchVar), ln);
                } else {
                    c.emit(PxBytecode.OP_POP, ln);
                }
                if (hasFin) finallyStack.add(ts.finallyBody);
                emitStmts(c, ts.catchBody, inFunc);
                if (hasFin) finallyStack.remove(finallyStack.size() - 1);
                if (hasFin) emitStmts(c, ts.finallyBody, inFunc);
            } else {
                int errTmp = mod.addConst("__err_" + (tempSeq++));
                c.emit(PxBytecode.OP_DEF_LOCAL, errTmp, ln);
                if (hasFin) emitStmts(c, ts.finallyBody, inFunc);
                c.emit(PxBytecode.OP_LOAD_VAR, errTmp, ln);
                c.emit(PxBytecode.OP_THROW, ln);
            }
            c.patchA1(jmpAfter, c.pos());
            return;
        }

        if (s instanceof PxAst.ThrowStmt) {
            emitExpr(c, ((PxAst.ThrowStmt) s).value);
            c.emit(PxBytecode.OP_THROW, ln);
            return;
        }

        if (s instanceof PxAst.ReturnStmt) {
            PxAst.ReturnStmt r = (PxAst.ReturnStmt) s;
            if (r.value != null) emitExpr(c, r.value);
            else c.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(null), ln);
            if (finallyStack.size() > funcFinallyBase) {
                int retTmp = mod.addConst("__ret_" + (tempSeq++));
                c.emit(PxBytecode.OP_DEF_LOCAL, retTmp, ln);
                for (int k = 0; k < tryDepth; k++) c.emit(PxBytecode.OP_TRY_POP, ln);
                emitActiveFinallies(c, funcFinallyBase, 0, inFunc);
                c.emit(PxBytecode.OP_LOAD_VAR, retTmp, ln);
            } else {
                for (int k = 0; k < tryDepth; k++) c.emit(PxBytecode.OP_TRY_POP, ln);
            }
            if (inFunc) c.emit(PxBytecode.OP_RET, ln);
            else c.emit(PxBytecode.OP_HALT, ln);
            return;
        }

        if (s instanceof PxAst.ExprStmt) {
            PxAst.Expr ex = ((PxAst.ExprStmt) s).expr;
            emitExpr(c, ex);
            if (ex instanceof PxAst.IdentExpr) c.emit(PxBytecode.OP_EXEC_IF_FN, ln);
            c.emit(PxBytecode.OP_POP, ln);
        }
    }

    private void emitExpr(PxBytecode.Chunk c, PxAst.Expr e) {
        if (e == null) {
            c.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(null), 1);
            return;
        }
        int ln = spanLine(e.span);

        if (e instanceof PxAst.LiteralExpr) {
            c.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(((PxAst.LiteralExpr) e).value), ln);
            return;
        }
        if (e instanceof PxAst.IdentExpr) {
            c.emit(PxBytecode.OP_LOAD_VAR, mod.addConst(((PxAst.IdentExpr) e).name), ln);
            return;
        }
        if (e instanceof PxAst.ThisExpr) {
            c.emit(PxBytecode.OP_LOAD_THIS, ln);
            return;
        }
        if (e instanceof PxAst.SuperExpr) {
            c.emit(PxBytecode.OP_LOAD_SUPER, ln);
            return;
        }
        if (e instanceof PxAst.TernaryExpr) {
            PxAst.TernaryExpr t = (PxAst.TernaryExpr) e;
            emitExpr(c, t.condition);
            int jElse = c.emit(PxBytecode.OP_JMP_FALSE, 0, ln);
            emitExpr(c, t.thenExpr);
            int jEnd = c.emit(PxBytecode.OP_JMP, 0, ln);
            c.patchA1(jElse, c.pos());
            emitExpr(c, t.elseExpr);
            c.patchA1(jEnd, c.pos());
            return;
        }
        if (e instanceof PxAst.LambdaExpr) {
            PxAst.LambdaExpr lm = (PxAst.LambdaExpr) e;
            PxBytecode.Chunk lc = new PxBytecode.Chunk();
            String[] pNames = new String[lm.params.size()];
            for (int i = 0; i < lm.params.size(); i++) {
                PxAst.Param p = lm.params.get(i);
                pNames[i] = p.name;
                emitParamDefault(lc, p, null);
            }
            int savedTry = tryDepth;
            int savedFinBase = funcFinallyBase;
            tryDepth = 0;
            funcFinallyBase = finallyStack.size();
            if (lm.exprBody != null) {
                emitExpr(lc, lm.exprBody);
                lc.emit(PxBytecode.OP_RET, ln);
            } else {
                emitStmts(lc, lm.blockBody, true);
                lc.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(null), ln);
                lc.emit(PxBytecode.OP_RET, ln);
            }
            tryDepth = savedTry;
            funcFinallyBase = savedFinBase;
            int fnId = mod.functions.size();
            mod.functions.add(new PxBytecode.FnDef("__lam_" + fnId, "", pNames, false, false, lc));
            c.emit(PxBytecode.OP_MAKE_CLOSURE, fnId, ln);
            return;
        }
        if (e instanceof PxAst.UnaryExpr) {
            PxAst.UnaryExpr u = (PxAst.UnaryExpr) e;
            emitExpr(c, u.right);
            if (u.op == PxToken.Type.NOT) c.emit(PxBytecode.OP_NOT, ln);
            else if (u.op == PxToken.Type.BIT_NOT) c.emit(PxBytecode.OP_BIT_NOT, ln);
            else c.emit(PxBytecode.OP_NEG, ln);
            return;
        }
        if (e instanceof PxAst.BinaryExpr) {
            PxAst.BinaryExpr b = (PxAst.BinaryExpr) e;
            if (b.op == PxToken.Type.NULL_COALESCE) {
                emitExpr(c, b.left);
                int jKeep = c.emit(PxBytecode.OP_JMP_NOT_NULL, 0, ln);
                c.emit(PxBytecode.OP_POP, ln);
                emitExpr(c, b.right);
                c.patchA1(jKeep, c.pos());
                return;
            }
            if (b.op == PxToken.Type.AND) {
                emitExpr(c, b.left);
                int jF1 = c.emit(PxBytecode.OP_JMP_FALSE, 0, ln);
                emitExpr(c, b.right);
                int jF2 = c.emit(PxBytecode.OP_JMP_FALSE, 0, ln);
                c.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(Boolean.TRUE), ln);
                int jEnd = c.emit(PxBytecode.OP_JMP, 0, ln);
                int fPos = c.pos();
                c.patchA1(jF1, fPos);
                c.patchA1(jF2, fPos);
                c.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(Boolean.FALSE), ln);
                c.patchA1(jEnd, c.pos());
                return;
            }
            if (b.op == PxToken.Type.OR) {
                emitExpr(c, b.left);
                int jT1 = c.emit(PxBytecode.OP_JMP_TRUE, 0, ln);
                emitExpr(c, b.right);
                int jT2 = c.emit(PxBytecode.OP_JMP_TRUE, 0, ln);
                c.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(Boolean.FALSE), ln);
                int jEnd = c.emit(PxBytecode.OP_JMP, 0, ln);
                int tPos = c.pos();
                c.patchA1(jT1, tPos);
                c.patchA1(jT2, tPos);
                c.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(Boolean.TRUE), ln);
                c.patchA1(jEnd, c.pos());
                return;
            }
            emitExpr(c, b.left);
            emitExpr(c, b.right);
            c.emit(mapBinOp(b.op), ln);
            return;
        }
        if (e instanceof PxAst.RangeExpr) {
            PxAst.RangeExpr r = (PxAst.RangeExpr) e;
            emitExpr(c, r.start);
            emitExpr(c, r.end);
            c.emit(PxBytecode.OP_MAKE_RANGE, ln);
            return;
        }
        if (e instanceof PxAst.ListExpr) {
            List<PxAst.Expr> els = ((PxAst.ListExpr) e).elements;
            for (int i = 0; i < els.size(); i++) emitExpr(c, els.get(i));
            c.emit(PxBytecode.OP_MAKE_LIST, els.size(), ln);
            return;
        }
        if (e instanceof PxAst.MapExpr) {
            List<PxAst.MapEntry> ens = ((PxAst.MapExpr) e).entries;
            for (int i = 0; i < ens.size(); i++) {
                emitExpr(c, ens.get(i).key);
                emitExpr(c, ens.get(i).value);
            }
            c.emit(PxBytecode.OP_MAKE_MAP, ens.size(), ln);
            return;
        }
        if (e instanceof PxAst.IndexExpr) {
            PxAst.IndexExpr ix = (PxAst.IndexExpr) e;
            emitExpr(c, ix.object);
            if (ix.index instanceof PxAst.RangeExpr) {
                PxAst.RangeExpr re = (PxAst.RangeExpr) ix.index;
                emitExpr(c, re.start);
                emitExpr(c, re.end);
                c.emit(PxBytecode.OP_SLICE, ln);
            } else {
                emitExpr(c, ix.index);
                c.emit(PxBytecode.OP_GET_IDX, ln);
            }
            return;
        }
        if (e instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) e;
            if (m.object instanceof PxAst.IdentExpr) {
                String alias = ((PxAst.IdentExpr) m.object).name;
                PxAnalyzer.ModuleUnit dep = (currentMod != null) ? currentMod.imports.get(alias) : null;
                if (dep != null) {
                    String qn = dep.functions.containsKey(m.property) ? (modPrefix(dep) + m.property) : m.property;
                    c.emit(PxBytecode.OP_LOAD_VAR, mod.addConst(qn), ln);
                    return;
                }
                if (moduleAliases.contains(alias)) {
                    c.emit(PxBytecode.OP_LOAD_VAR, mod.addConst(m.property), ln);
                    return;
                }
            }
            emitExpr(c, m.object);
            c.emit(m.nullSafe ? PxBytecode.OP_GET_PROP_SAFE : PxBytecode.OP_GET_PROP, mod.addConst(m.property), ln);
            return;
        }
        if (e instanceof PxAst.CallExpr) {
            emitCall(c, (PxAst.CallExpr) e);
            return;
        }
        c.emit(PxBytecode.OP_PUSH_CONST, mod.addConst(null), ln);
    }

    private void emitCall(PxBytecode.Chunk c, PxAst.CallExpr call) {
        int ln = spanLine(call.span);
        if (call.callee instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) call.callee;
            if (m.object instanceof PxAst.SuperExpr) {
                int argc = emitCallArgs(c, call.args, null, null);
                c.emit(PxBytecode.OP_CALL_SUPER, mod.addConst(m.property), argc, 0, ln);
                return;
            }
            if (m.object instanceof PxAst.IdentExpr) {
                String objName = ((PxAst.IdentExpr) m.object).name;
                PxAnalyzer.ModuleUnit dep = (currentMod != null) ? currentMod.imports.get(objName) : null;
                if (dep != null || moduleAliases.contains(objName)) {
                    String dp = dep != null ? modPrefix(dep) : "";
                    String qCls = classIds.containsKey(dp + m.property) ? (dp + m.property) : m.property;
                    if (classIds.containsKey(qCls)) {
                        int argc = emitCallArgs(c, call.args, null, classDecls.get(qCls));
                        c.emit(PxBytecode.OP_NEW_OBJ, classIds.get(qCls).intValue(), argc, 0, ln);
                        return;
                    }
                    String qFn = fnDecls.containsKey(dp + m.property) ? (dp + m.property) : m.property;
                    int argc = emitCallArgs(c, call.args, fnDecls.get(qFn), null);
                    c.emit(PxBytecode.OP_CALL_NAME, mod.addConst(qFn), argc, 0, ln);
                    return;
                }
                if (BUILTIN_MODULES.contains(objName)) {
                    int argc = emitCallArgs(c, call.args, null, null);
                    c.emit(PxBytecode.OP_CALL_MOD, mod.addConst(objName), mod.addConst(m.property), argc, ln);
                    return;
                }
            }
            emitExpr(c, m.object);
            int argc = emitCallArgs(c, call.args, null, null);
            c.emit(PxBytecode.OP_CALL_METHOD, mod.addConst(m.property), argc, 0, ln);
            return;
        }
        if (call.callee instanceof PxAst.IdentExpr) {
            String fnName = ((PxAst.IdentExpr) call.callee).name;
            String cp = modPrefix(currentMod);
            String qCls = classIds.containsKey(cp + fnName) ? (cp + fnName) : fnName;
            if (classIds.containsKey(qCls)) {
                int argc = emitCallArgs(c, call.args, null, classDecls.get(qCls));
                c.emit(PxBytecode.OP_NEW_OBJ, classIds.get(qCls).intValue(), argc, 0, ln);
                return;
            }
            String qFn = fnDecls.containsKey(cp + fnName) ? (cp + fnName) : fnName;
            int argc = emitCallArgs(c, call.args, fnDecls.get(qFn), null);
            c.emit(PxBytecode.OP_CALL_NAME, mod.addConst(qFn), argc, 0, ln);
            return;
        }
        emitExpr(c, call.callee);
        int argc = emitCallArgs(c, call.args, null, null);
        c.emit(PxBytecode.OP_CALL, argc, ln);
    }

    private int emitCallArgs(PxBytecode.Chunk c, List<PxAst.CallArg> args, PxAst.FunctionDecl fn, PxAst.ClassDecl cls) {
        if (args == null || args.isEmpty()) return 0;
        boolean hasNamed = false;
        for (int i = 0; i < args.size(); i++) {
            if (args.get(i).name != null) { hasNamed = true; break; }
        }
        if (!hasNamed) {
            for (int i = 0; i < args.size(); i++) emitExpr(c, args.get(i).value);
            return args.size();
        }
        Map<String, PxAst.Expr> named = new HashMap<String, PxAst.Expr>();
        List<PxAst.Expr> pos = new ArrayList<PxAst.Expr>();
        for (int i = 0; i < args.size(); i++) {
            PxAst.CallArg a = args.get(i);
            if (a.name != null) named.put(a.name, a.value);
            else pos.add(a.value);
        }
        if (fn != null) {
            for (int i = 0; i < fn.params.size(); i++) {
                String pn = fn.params.get(i).name;
                if (named.containsKey(pn)) emitExpr(c, named.get(pn));
                else if (i < pos.size()) emitExpr(c, pos.get(i));
                else c.emit(PxBytecode.OP_PUSH_UNSET, spanLine(fn.span));
            }
            return fn.params.size();
        }
        if (cls != null) {
            for (int i = 0; i < cls.methods.size(); i++) {
                if ("init".equals(cls.methods.get(i).name)) {
                    return emitCallArgs(c, args, cls.methods.get(i), null);
                }
            }
            List<PxAst.FieldDecl> flds = collectClassFields(cls);
            for (int i = 0; i < flds.size(); i++) {
                String fnm = flds.get(i).name;
                if (named.containsKey(fnm)) emitExpr(c, named.get(fnm));
                else if (i < pos.size()) emitExpr(c, pos.get(i));
                else c.emit(PxBytecode.OP_PUSH_UNSET, spanLine(cls.span));
            }
            return flds.size();
        }
        for (int i = 0; i < args.size(); i++) emitExpr(c, args.get(i).value);
        return args.size();
    }

    private List<PxAst.FieldDecl> collectClassFields(PxAst.ClassDecl cls) {
        List<PxAst.ClassDecl> chain = new ArrayList<PxAst.ClassDecl>();
        Set<String> seen = new HashSet<String>();
        PxAst.ClassDecl cur = cls;
        while (cur != null && seen.add(cur.name)) {
            chain.add(0, cur);
            String sc = cur.superClass;
            if (sc != null && sc.indexOf('.') >= 0) sc = sc.substring(sc.indexOf('.') + 1);
            cur = sc != null ? classDecls.get(sc) : null;
        }
        List<PxAst.FieldDecl> out = new ArrayList<PxAst.FieldDecl>();
        for (int i = 0; i < chain.size(); i++) out.addAll(chain.get(i).fields);
        return out;
    }

    private static int mapBinOp(PxToken.Type t) {
        switch (t) {
        case PLUS: return PxBytecode.OP_ADD;
        case MINUS: return PxBytecode.OP_SUB;
        case STAR: return PxBytecode.OP_MUL;
        case SLASH: return PxBytecode.OP_DIV;
        case PERCENT: return PxBytecode.OP_MOD;
        case BIT_AND: return PxBytecode.OP_BIT_AND;
        case BIT_OR: return PxBytecode.OP_BIT_OR;
        case BIT_XOR: return PxBytecode.OP_BIT_XOR;
        case SHL: return PxBytecode.OP_SHL;
        case SHR: return PxBytecode.OP_SHR;
        case EQ: return PxBytecode.OP_EQ;
        case NEQ: return PxBytecode.OP_NEQ;
        case LT: return PxBytecode.OP_LT;
        case LTE: return PxBytecode.OP_LTE;
        case GT: return PxBytecode.OP_GT;
        case GTE: return PxBytecode.OP_GTE;
        case KW_IN: return PxBytecode.OP_IN;
        default: return PxBytecode.OP_ADD;
        }
    }

    private void emitActiveFinallies(PxBytecode.Chunk c, int downTo, int targetTryDepth, boolean inFunc) {
        if (finallyStack.size() <= downTo) return;
        List<List<PxAst.Stmt>> snapshot = new ArrayList<List<PxAst.Stmt>>();
        for (int i = finallyStack.size() - 1; i >= downTo; i--) {
            snapshot.add(finallyStack.get(i));
        }
        List<List<PxAst.Stmt>> savedFin = new ArrayList<List<PxAst.Stmt>>(finallyStack);
        int savedTry = tryDepth;
        int savedBase = funcFinallyBase;
        while (finallyStack.size() > downTo) finallyStack.remove(finallyStack.size() - 1);
        tryDepth = targetTryDepth;
        funcFinallyBase = downTo;
        try {
            for (int i = 0; i < snapshot.size(); i++) {
                emitStmts(c, snapshot.get(i), inFunc);
            }
        } finally {
            finallyStack.clear();
            finallyStack.addAll(savedFin);
            tryDepth = savedTry;
            funcFinallyBase = savedBase;
        }
    }

    private static int spanLine(PxAst.Span sp) {
        return sp != null ? sp.line : 1;
    }
}