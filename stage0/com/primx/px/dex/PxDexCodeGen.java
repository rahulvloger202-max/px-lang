package com.primx.px.dex;

import com.primx.px.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class PxDexCodeGen {

    private static final String OBJ = "Ljava/lang/Object;";
    private static final String STR = "Ljava/lang/String;";
    private static final String LNG = "Ljava/lang/Long;";
    private static final String DBL = "Ljava/lang/Double;";
    private static final String BOOL = "Ljava/lang/Boolean;";
    private static final String MAP = "Ljava/util/HashMap;";
    private static final String LHM = "Ljava/util/LinkedHashMap;";
    private static final String AL = "Ljava/util/ArrayList;";
    private static final String CTX = "Landroid/content/Context;";
    private static final String THR = "Ljava/lang/Throwable;";
    private static final String REX = "Ljava/lang/RuntimeException;";

    private final String mainDesc;
    private final String opsDesc;
    private final Map<String, PxAst.FunctionDecl> fnMap;
    private final Map<String, PxAst.ClassDecl> classMap;
    private final List<String> loopStartStack = new ArrayList<String>();
    private final List<String> loopEndStack = new ArrayList<String>();
    private final List<Integer> loopFinDepthStack = new ArrayList<Integer>();
    private final List<List<PxAst.Stmt>> finallyStack = new ArrayList<List<PxAst.Stmt>>();
    private int funcFinallyBase = 0;
    private final List<PxAst.LambdaExpr> lambdas = new ArrayList<PxAst.LambdaExpr>();
    private final List<PxAnalyzer.ModuleUnit> lambdaOwners = new ArrayList<PxAnalyzer.ModuleUnit>();
    private final Map<String, String> modPrefixes = new java.util.HashMap<String, String>();
    private final Map<String, Set<String>> modGlobals = new java.util.HashMap<String, Set<String>>();
    private final Map<String, PxAnalyzer.ModuleUnit> classOwners = new java.util.HashMap<String, PxAnalyzer.ModuleUnit>();
    private PxAnalyzer.ModuleUnit entryMod;
    private PxAnalyzer.ModuleUnit currentMod;
    private Set<String> moduleAliases = Collections.emptySet();
    private Map<String, String> javaImports = Collections.emptyMap();
    private String activeSuperClass = null;
    private int lblSeq = 0;

    void configureModules(PxAnalyzer.Result analysis) {
        modPrefixes.clear();
        modGlobals.clear();
        classOwners.clear();
        entryMod = analysis != null ? analysis.entryModule : null;
        currentMod = entryMod;
        if (analysis == null || analysis.topoOrder == null) return;
        for (int i = 0; i < analysis.topoOrder.size(); i++) {
            PxAnalyzer.ModuleUnit mu = analysis.topoOrder.get(i);
            if (mu == null) continue;
            modPrefixes.put(mu.key, mu == entryMod ? "" : ("m" + i + "_"));
            Set<String> g = new java.util.HashSet<String>();
            if (mu.program != null) collectTopAssigned(mu.program.topLevelStmts, g);
            modGlobals.put(mu.key, g);
        }
    }

    private void collectTopAssigned(List<PxAst.Stmt> stmts, Set<String> out) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt && ((PxAst.AssignStmt) s).target instanceof PxAst.IdentExpr) {
                out.add(((PxAst.IdentExpr) ((PxAst.AssignStmt) s).target).name);
            } else if (s instanceof PxAst.IfStmt) {
                for (PxAst.IfBranch b : ((PxAst.IfStmt) s).branches) collectTopAssigned(b.body, out);
                collectTopAssigned(((PxAst.IfStmt) s).elseBranch, out);
            } else if (s instanceof PxAst.ForStmt) {
                collectTopAssigned(((PxAst.ForStmt) s).body, out);
            } else if (s instanceof PxAst.WhileStmt) {
                collectTopAssigned(((PxAst.WhileStmt) s).body, out);
            }
        }
    }

    void setCurrentModule(PxAnalyzer.ModuleUnit mu) {
        this.currentMod = (mu != null) ? mu : entryMod;
    }

    String modPrefix(PxAnalyzer.ModuleUnit mu) {
        if (mu == null || mu == entryMod) return "";
        String p = modPrefixes.get(mu.key);
        return p != null ? p : "";
    }

    void registerClassOwner(String qKey, PxAnalyzer.ModuleUnit mu) {
        if (qKey != null && mu != null) classOwners.put(qKey, mu);
    }

    PxAnalyzer.ModuleUnit getClassOwner(String qKey) {
        return classOwners.get(qKey);
    }

    PxAnalyzer.ModuleUnit getLambdaOwner(int idx) {
        return (idx >= 0 && idx < lambdaOwners.size()) ? lambdaOwners.get(idx) : entryMod;
    }

    String qualifyGlobal(String name) {
        if (currentMod != null && currentMod != entryMod) {
            Set<String> g = modGlobals.get(currentMod.key);
            if (g != null && g.contains(name)) return modPrefix(currentMod) + name;
        }
        return name;
    }

    String qualifyFn(String name) {
        String qp = modPrefix(currentMod) + name;
        return (fnMap != null && fnMap.containsKey(qp)) ? qp : name;
    }

    String qualifyCls(String name) {
        String qp = modPrefix(currentMod) + name;
        return (classMap != null && classMap.containsKey(qp)) ? qp : name;
    }

    String resolveSuperKey(PxAnalyzer.ModuleUnit owner, String rawSuper) {
        if (rawSuper == null || rawSuper.isEmpty() || classMap == null) return null;
        int dot = rawSuper.indexOf('.');
        if (dot > 0 && owner != null) {
            PxAnalyzer.ModuleUnit dep = owner.imports.get(rawSuper.substring(0, dot));
            String cn = rawSuper.substring(dot + 1);
            if (dep != null && classMap.containsKey(modPrefix(dep) + cn)) return modPrefix(dep) + cn;
            return classMap.containsKey(cn) ? cn : null;
        }
        String qp = modPrefix(owner) + rawSuper;
        if (classMap.containsKey(qp)) return qp;
        return classMap.containsKey(rawSuper) ? rawSuper : null;
    }

    void setModuleAliases(Set<String> aliases) {
        this.moduleAliases = aliases != null ? aliases : Collections.<String>emptySet();
    }

    void setJavaImports(Map<String, String> imports) {
        this.javaImports = imports != null ? imports : Collections.<String, String>emptyMap();
    }

    PxDexCodeGen(String mainDesc, String opsDesc, Map<String, PxAst.FunctionDecl> fnMap, Map<String, PxAst.ClassDecl> classMap) {
        this.mainDesc = mainDesc;
        this.opsDesc = opsDesc;
        this.fnMap = fnMap;
        this.classMap = classMap;
    }

    List<PxAst.LambdaExpr> getLambdas() {
        return lambdas;
    }

    void setActiveSuperClass(String superClass) {
        this.activeSuperClass = superClass;
    }

    private String resolveSuperMethodOwner(String startClassKey, String methodName) {
        String cur = startClassKey;
        int guard = 0;
        while (cur != null && classMap != null && guard++ < 32) {
            PxAst.ClassDecl cd = classMap.get(cur);
            if (cd == null) break;
            for (PxAst.FunctionDecl m : cd.methods) {
                if (m.name.equals(methodName)) return cur;
            }
            cur = resolveSuperKey(classOwners.get(cur), cd.superClass);
        }
        return null;
    }

    String nextLbl(String pfx) {
        return pfx + "_" + (lblSeq++);
    }

    void emitStmts(PxDexAssembler.DexAsm a, List<PxAst.Stmt> stmts, int localMapReg, boolean inFunc) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt) {
                PxAst.AssignStmt as = (PxAst.AssignStmt) s;
                if (as.target instanceof PxAst.IdentExpr) {
                    String name = ((PxAst.IdentExpr) as.target).name;
                    emitExpr(a, as.value, 0, localMapReg);
                    if (as.isLocal) defLocalVar(a, name, 0, localMapReg);
                    else storeVar(a, name, 0, localMapReg);
                } else if (as.target instanceof PxAst.IndexExpr) {
                    PxAst.IndexExpr ix = (PxAst.IndexExpr) as.target;
                    String kObj = nextLbl("__io"), kIdx = nextLbl("__ii");
                    emitExpr(a, ix.object, 0, localMapReg);
                    saveTemp(a, kObj, 0, localMapReg);
                    emitExpr(a, ix.index, 0, localMapReg);
                    saveTemp(a, kIdx, 0, localMapReg);
                    emitExpr(a, as.value, 2, localMapReg);
                    takeTemp(a, kObj, 0, localMapReg);
                    takeTemp(a, kIdx, 1, localMapReg);
                    a.invoke(0x71, opsDesc, "setIdx", OBJ, new String[] { OBJ, OBJ, OBJ }, 0, 1, 2);
                } else if (as.target instanceof PxAst.MemberExpr) {
                    PxAst.MemberExpr me = (PxAst.MemberExpr) as.target;
                    String kObj = nextLbl("__mo");
                    emitExpr(a, me.object, 0, localMapReg);
                    saveTemp(a, kObj, 0, localMapReg);
                    emitExpr(a, as.value, 2, localMapReg);
                    takeTemp(a, kObj, 0, localMapReg);
                    a.constStr(1, me.property);
                    a.invoke(0x71, opsDesc, "setIdx", OBJ, new String[] { OBJ, OBJ, OBJ }, 0, 1, 2);
                }
            } else if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                boolean hasFin = ts.finallyBody != null && !ts.finallyBody.isEmpty();
                String lAfter = nextLbl("tryend");
                int tStart = a.c.pos();
                if (hasFin) finallyStack.add(ts.finallyBody);
                emitStmts(a, ts.tryBody, localMapReg, inFunc);
                if (hasFin) finallyStack.remove(finallyStack.size() - 1);
                int tEnd = a.c.pos();
                if (hasFin) emitStmts(a, ts.finallyBody, localMapReg, inFunc);
                a.gotoLabel(lAfter);
                int tCatch = a.c.pos();
                a.moveExc(0);
                if (ts.catchBody != null) {
                    if (ts.catchVar != null && !ts.catchVar.isEmpty()) {
                        a.invoke(0x71, opsDesc, "errMsg", STR, new String[] { THR }, 0);
                        a.moveResObj(0);
                        storeVar(a, ts.catchVar, 0, localMapReg);
                    }
                    if (hasFin) finallyStack.add(ts.finallyBody);
                    emitStmts(a, ts.catchBody, localMapReg, inFunc);
                    if (hasFin) finallyStack.remove(finallyStack.size() - 1);
                    if (hasFin) emitStmts(a, ts.finallyBody, localMapReg, inFunc);
                } else {
                    String kEx = nextLbl("__ex");
                    saveTemp(a, kEx, 0, localMapReg);
                    if (hasFin) emitStmts(a, ts.finallyBody, localMapReg, inFunc);
                    takeTemp(a, kEx, 0, localMapReg);
                    a.checkCast(0, THR);
                    a.throwExc(0);
                }
                a.label(lAfter);
                a.addTry(tStart, tEnd, THR, tCatch);
            } else if (s instanceof PxAst.ThrowStmt) {
                PxAst.ThrowStmt th = (PxAst.ThrowStmt) s;
                emitExpr(a, th.value, 0, localMapReg);
                a.invoke(0x71, opsDesc, "throwErr", REX, new String[] { OBJ }, 0);
                a.moveResObj(0);
                a.throwExc(0);
            } else if (s instanceof PxAst.ExprStmt) {
            PxAst.Expr ex = ((PxAst.ExprStmt) s).expr;
            if (ex instanceof PxAst.IdentExpr) {
                String qFn = qualifyFn(((PxAst.IdentExpr) ex).name);
                if (fnMap != null && fnMap.containsKey(qFn)) {
                    a.constInt(0, 0);
                    a.newArray(1, 0, "[" + OBJ);
                    a.invoke(0x71, mainDesc, "pxFn_" + PxProjectCompiler.safeJavaId(qFn), OBJ, new String[] { "[" + OBJ }, 1);
                    continue;
                }
            }
            emitExpr(a, ex, 0, localMapReg);
        } else if (s instanceof PxAst.ReturnStmt) {
                PxAst.ReturnStmt rs = (PxAst.ReturnStmt) s;
                if (inFunc) {
                    if (rs.value != null) emitExpr(a, rs.value, 0, localMapReg);
                    else a.constInt(0, 0);
                    if (finallyStack.size() > funcFinallyBase) {
                        String kRet = nextLbl("__rv");
                        saveTemp(a, kRet, 0, localMapReg);
                        emitActiveFinallies(a, funcFinallyBase, localMapReg, inFunc);
                        takeTemp(a, kRet, 0, localMapReg);
                    }
                    a.retObj(0);
                }
            } else if (s instanceof PxAst.WhileStmt) {
                PxAst.WhileStmt ws = (PxAst.WhileStmt) s;
                String lTop = nextLbl("wtop"), lEnd = nextLbl("wend");
                loopStartStack.add(lTop);
                loopEndStack.add(lEnd);
                loopFinDepthStack.add(Integer.valueOf(finallyStack.size()));
                a.label(lTop);
                emitExpr(a, ws.condition, 0, localMapReg);
                a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, 0);
                a.moveRes(0);
                a.ifZ(0x38, 0, lEnd);
                emitStmts(a, ws.body, localMapReg, inFunc);
                a.gotoLabel(lTop);
                a.label(lEnd);
                loopStartStack.remove(loopStartStack.size() - 1);
                loopEndStack.remove(loopEndStack.size() - 1);
                loopFinDepthStack.remove(loopFinDepthStack.size() - 1);
            } else if (s instanceof PxAst.ForStmt) {
                PxAst.ForStmt fs = (PxAst.ForStmt) s;
                if (fs.iterable instanceof PxAst.RangeExpr) {
                    PxAst.RangeExpr re = (PxAst.RangeExpr) fs.iterable;
                    String endKey = "__fend_" + (lblSeq++);
                    emitExpr(a, re.end, 0, localMapReg);
                    storeVar(a, endKey, 0, localMapReg);
                    emitExpr(a, re.start, 0, localMapReg);
                    storeVar(a, fs.varName, 0, localMapReg);
                    String lTop = nextLbl("ftop"), lStep = nextLbl("fstep"), lEnd = nextLbl("fend");
                    loopStartStack.add(lStep);
                    loopEndStack.add(lEnd);
                    loopFinDepthStack.add(Integer.valueOf(finallyStack.size()));
                    a.label(lTop);
                    loadVar(a, fs.varName, 0, localMapReg);
                    loadVar(a, endKey, 1, localMapReg);
                    a.constInt(2, 3);
                    a.invoke(0x71, opsDesc, "cmp", OBJ, new String[] { "I", OBJ, OBJ }, 2, 0, 1);
                    a.moveResObj(0);
                    a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, 0);
                    a.moveRes(0);
                    a.ifZ(0x38, 0, lEnd);
                    emitStmts(a, fs.body, localMapReg, inFunc);
                    a.label(lStep);
                    loadVar(a, fs.varName, 0, localMapReg);
                    a.constWide(2, 1L);
                    a.invoke(0x71, LNG, "valueOf", LNG, new String[] { "J" }, 2, 3);
                    a.moveResObj(1);
                    a.invoke(0x71, opsDesc, "add", OBJ, new String[] { OBJ, OBJ }, 0, 1);
                    a.moveResObj(0);
                    storeVar(a, fs.varName, 0, localMapReg);
                    a.gotoLabel(lTop);
                    a.label(lEnd);
                    loopStartStack.remove(loopStartStack.size() - 1);
                    loopEndStack.remove(loopEndStack.size() - 1);
                    loopFinDepthStack.remove(loopFinDepthStack.size() - 1);
                } else {
                    String listKey = "__fl_" + (lblSeq++), idxKey = "__fi_" + (lblSeq++);
                    emitExpr(a, fs.iterable, 0, localMapReg);
                    a.invoke(0x71, opsDesc, "toIter", AL, new String[] { OBJ }, 0);
                    a.moveResObj(0);
                    storeVar(a, listKey, 0, localMapReg);
                    a.constWide(0, 0L);
                    a.invoke(0x71, LNG, "valueOf", LNG, new String[] { "J" }, 0, 1);
                    a.moveResObj(0);
                    storeVar(a, idxKey, 0, localMapReg);
                    String lTop = nextLbl("ftop"), lStep = nextLbl("fstep"), lEnd = nextLbl("fend");
                    loopStartStack.add(lStep);
                    loopEndStack.add(lEnd);
                    loopFinDepthStack.add(Integer.valueOf(finallyStack.size()));
                    a.label(lTop);
                    loadVar(a, idxKey, 0, localMapReg);
                    loadVar(a, listKey, 1, localMapReg);
                    a.constStr(2, "len");
                    a.invoke(0x71, opsDesc, "getProp", OBJ, new String[] { OBJ, STR }, 1, 2);
                    a.moveResObj(1);
                    a.constInt(2, 2);
                    a.invoke(0x71, opsDesc, "cmp", OBJ, new String[] { "I", OBJ, OBJ }, 2, 0, 1);
                    a.moveResObj(0);
                    a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, 0);
                    a.moveRes(0);
                    a.ifZ(0x38, 0, lEnd);
                    loadVar(a, listKey, 0, localMapReg);
                    loadVar(a, idxKey, 1, localMapReg);
                    a.invoke(0x71, opsDesc, "getIdx", OBJ, new String[] { OBJ, OBJ }, 0, 1);
                    a.moveResObj(0);
                    storeVar(a, fs.varName, 0, localMapReg);
                    emitStmts(a, fs.body, localMapReg, inFunc);
                    a.label(lStep);
                    loadVar(a, idxKey, 0, localMapReg);
                    a.constWide(2, 1L);
                    a.invoke(0x71, LNG, "valueOf", LNG, new String[] { "J" }, 2, 3);
                    a.moveResObj(1);
                    a.invoke(0x71, opsDesc, "add", OBJ, new String[] { OBJ, OBJ }, 0, 1);
                    a.moveResObj(0);
                    storeVar(a, idxKey, 0, localMapReg);
                    a.gotoLabel(lTop);
                    a.label(lEnd);
                    loopStartStack.remove(loopStartStack.size() - 1);
                    loopEndStack.remove(loopEndStack.size() - 1);
                    loopFinDepthStack.remove(loopFinDepthStack.size() - 1);
                }
            } else if (s instanceof PxAst.BreakStmt) {
                if (!loopEndStack.isEmpty()) {
                    emitActiveFinallies(a, loopFinDepthStack.get(loopFinDepthStack.size() - 1).intValue(), localMapReg, inFunc);
                    a.gotoLabel(loopEndStack.get(loopEndStack.size() - 1));
                }
            } else if (s instanceof PxAst.ContinueStmt) {
                if (!loopStartStack.isEmpty()) {
                    emitActiveFinallies(a, loopFinDepthStack.get(loopFinDepthStack.size() - 1).intValue(), localMapReg, inFunc);
                    a.gotoLabel(loopStartStack.get(loopStartStack.size() - 1));
                }
            } else if (s instanceof PxAst.IfStmt) {
                PxAst.IfStmt is = (PxAst.IfStmt) s;
                String lEnd = nextLbl("iend");
                for (PxAst.IfBranch br : is.branches) {
                    String lNext = nextLbl("inext");
                    emitExpr(a, br.condition, 0, localMapReg);
                    a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, 0);
                    a.moveRes(0);
                    a.ifZ(0x38, 0, lNext);
                    emitStmts(a, br.body, localMapReg, inFunc);
                    a.gotoLabel(lEnd);
                    a.label(lNext);
                }
                if (is.elseBranch != null) emitStmts(a, is.elseBranch, localMapReg, inFunc);
                a.label(lEnd);
            } else if (s instanceof PxAst.MatchStmt) {
                PxAst.MatchStmt ms = (PxAst.MatchStmt) s;
                String lEnd = nextLbl("mend");
                String kMat = nextLbl("__mt");
                emitExpr(a, ms.target, 0, localMapReg);
                saveTemp(a, kMat, 0, localMapReg);
                for (PxAst.MatchCase mc : ms.cases) {
                    String lBody = nextLbl("mbody"), lNext = nextLbl("mnext");
                    for (PxAst.Expr pat : mc.patterns) {
                        emitExpr(a, pat, 1, localMapReg);
                        loadTemp(a, kMat, 2, localMapReg);
                        a.constInt(0, 0);
                        a.invoke(0x71, opsDesc, "cmp", OBJ, new String[] { "I", OBJ, OBJ }, 0, 2, 1);
                        a.moveResObj(0);
                        a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, 0);
                        a.moveRes(0);
                        a.ifZ(0x39, 0, lBody);
                    }
                    a.gotoLabel(lNext);
                    a.label(lBody);
                    takeTemp(a, kMat, 0, localMapReg);
                    emitStmts(a, mc.body, localMapReg, inFunc);
                    a.gotoLabel(lEnd);
                    a.label(lNext);
                }
                takeTemp(a, kMat, 0, localMapReg);
                if (ms.defaultBody != null) emitStmts(a, ms.defaultBody, localMapReg, inFunc);
                a.label(lEnd);
            }
        }
    }

    void emitExpr(PxDexAssembler.DexAsm a, PxAst.Expr e, int dst, int localMapReg) {
        if (e == null) { a.constInt(dst, 0); return; }
        if (e instanceof PxAst.LiteralExpr) {
            Object v = ((PxAst.LiteralExpr) e).value;
            if (v == null) { a.constInt(dst, 0); return; }
            if (v instanceof String) { a.constStr(dst, (String) v); return; }
            if (v instanceof Boolean) {
                a.constInt(dst, ((Boolean) v).booleanValue() ? 1 : 0);
                a.invoke(0x71, BOOL, "valueOf", BOOL, new String[] { "Z" }, dst);
                a.moveResObj(dst);
                return;
            }
            if (v instanceof Double || v instanceof Float) {
                int r = Math.min(dst, 9);
                a.constWide(r, Double.doubleToRawLongBits(((Number) v).doubleValue()));
                a.invoke(0x71, DBL, "valueOf", DBL, new String[] { "D" }, r, r + 1);
                a.moveResObj(dst);
                return;
            }
            if (v instanceof Number) {
                int r = Math.min(dst, 9);
                a.constWide(r, ((Number) v).longValue());
                a.invoke(0x71, LNG, "valueOf", LNG, new String[] { "J" }, r, r + 1);
                a.moveResObj(dst);
                return;
            }
            a.constStr(dst, String.valueOf(v));
            return;
        }
        if (e instanceof PxAst.IdentExpr) {
            String nm = ((PxAst.IdentExpr) e).name;
            loadVar(a, nm, dst, localMapReg);
            String qFn = qualifyFn(nm);
            if (fnMap != null && fnMap.containsKey(qFn)) {
                String lOk = nextLbl("fok");
                a.ifZ(0x39, dst, lOk);
                a.constStr(dst, qFn);
                a.label(lOk);
            }
            return;
        }
        if (e instanceof PxAst.ThisExpr) {
            loadVar(a, "this", dst, localMapReg);
            return;
        }
        if (e instanceof PxAst.LambdaExpr) {
            PxAst.LambdaExpr lm = (PxAst.LambdaExpr) e;
            int id = lambdas.size();
            lambdas.add(lm);
            lambdaOwners.add(currentMod);
            a.newInstance(0, LHM);
            a.invoke(0x70, LHM, "<init>", "V", new String[0], 0);
            a.constStr(1, "__fn");
            a.constStr(2, "__lam_" + id);
            a.invoke(0x6E, LHM, "put", OBJ, new String[] { OBJ, OBJ }, 0, 1, 2);
            if (localMapReg >= 0) {
                a.constStr(1, "__cap");
                a.invoke(0x6E, LHM, "put", OBJ, new String[] { OBJ, OBJ }, 0, 1, localMapReg);
            }
            if (dst != 0) a.moveObj(dst, 0);
            return;
        }
        if (e instanceof PxAst.RangeExpr) {
            PxAst.RangeExpr re = (PxAst.RangeExpr) e;
            String kSt = nextLbl("__rs");
            emitExpr(a, re.start, 0, localMapReg);
            saveTemp(a, kSt, 0, localMapReg);
            emitExpr(a, re.end, 1, localMapReg);
            takeTemp(a, kSt, 0, localMapReg);
            a.invoke(0x71, opsDesc, "mkRange", AL, new String[] { OBJ, OBJ }, 0, 1);
            a.moveResObj(dst);
            return;
        }
        if (e instanceof PxAst.ListExpr) {
            PxAst.ListExpr le = (PxAst.ListExpr) e;
            String kLst = nextLbl("__ls");
            a.newInstance(0, AL);
            a.invoke(0x70, AL, "<init>", "V", new String[0], 0);
            saveTemp(a, kLst, 0, localMapReg);
            for (int i = 0; i < le.elements.size(); i++) {
                emitExpr(a, le.elements.get(i), 1, localMapReg);
                loadTemp(a, kLst, 0, localMapReg);
                a.invoke(0x6E, AL, "add", "Z", new String[] { OBJ }, 0, 1);
            }
            takeTemp(a, kLst, dst, localMapReg);
            return;
        }
        if (e instanceof PxAst.MapExpr) {
            PxAst.MapExpr me = (PxAst.MapExpr) e;
            String kMp = nextLbl("__mp"), kKy = nextLbl("__mk");
            a.newInstance(0, LHM);
            a.invoke(0x70, LHM, "<init>", "V", new String[0], 0);
            saveTemp(a, kMp, 0, localMapReg);
            for (int i = 0; i < me.entries.size(); i++) {
                emitExpr(a, me.entries.get(i).key, 0, localMapReg);
                a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 0);
                a.moveResObj(0);
                saveTemp(a, kKy, 0, localMapReg);
                emitExpr(a, me.entries.get(i).value, 2, localMapReg);
                loadTemp(a, kMp, 0, localMapReg);
                takeTemp(a, kKy, 1, localMapReg);
                a.invoke(0x6E, LHM, "put", OBJ, new String[] { OBJ, OBJ }, 0, 1, 2);
            }
            takeTemp(a, kMp, dst, localMapReg);
            return;
        }
        if (e instanceof PxAst.IndexExpr) {
            PxAst.IndexExpr ix = (PxAst.IndexExpr) e;
            if (ix.index instanceof PxAst.RangeExpr) {
                PxAst.RangeExpr re = (PxAst.RangeExpr) ix.index;
                String kO = nextLbl("__so"), kS = nextLbl("__ss");
                emitExpr(a, ix.object, 0, localMapReg);
                saveTemp(a, kO, 0, localMapReg);
                emitExpr(a, re.start, 0, localMapReg);
                saveTemp(a, kS, 0, localMapReg);
                emitExpr(a, re.end, 2, localMapReg);
                takeTemp(a, kO, 0, localMapReg);
                takeTemp(a, kS, 1, localMapReg);
                a.invoke(0x71, opsDesc, "sliceRange", OBJ, new String[] { OBJ, OBJ, OBJ }, 0, 1, 2);
                a.moveResObj(dst);
                return;
            }
            String kObj = nextLbl("__xo");
            emitExpr(a, ix.object, 0, localMapReg);
            saveTemp(a, kObj, 0, localMapReg);
            emitExpr(a, ix.index, 1, localMapReg);
            takeTemp(a, kObj, 0, localMapReg);
            a.invoke(0x71, opsDesc, "getIdx", OBJ, new String[] { OBJ, OBJ }, 0, 1);
            a.moveResObj(dst);
            return;
        }
        if (e instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr me = (PxAst.MemberExpr) e;
            if (me.object instanceof PxAst.IdentExpr) {
                String on = ((PxAst.IdentExpr) me.object).name;
                if (javaImports.containsKey(on)) {
                    a.constStr(0, javaImports.get(on));
                    a.constStr(1, me.property);
                    a.invoke(0x71, opsDesc, "jField", OBJ, new String[] { STR, STR }, 0, 1);
                    a.moveResObj(dst);
                    return;
                }
                PxAnalyzer.ModuleUnit dep = (currentMod != null) ? currentMod.imports.get(on) : null;
                if (dep != null) {
                    String dp = modPrefix(dep);
                    if (fnMap != null && fnMap.containsKey(dp + me.property)) {
                        a.constStr(dst, dp + me.property);
                    } else {
                        loadRawGlobal(a, dp + me.property, dst);
                    }
                    return;
                }
                if (moduleAliases.contains(on)) {
                    loadRawGlobal(a, me.property, dst);
                    return;
                }
            }
            int r2 = Math.min(dst + 1, 10);
            emitExpr(a, me.object, dst, localMapReg);
            a.constStr(r2, me.property);
            a.invoke(0x71, opsDesc, "getProp", OBJ, new String[] { OBJ, STR }, dst, r2);
            a.moveResObj(dst);
            return;
        }
        if (e instanceof PxAst.TernaryExpr) {
            PxAst.TernaryExpr t = (PxAst.TernaryExpr) e;
            String lElse = nextLbl("te"), lEnd = nextLbl("td");
            emitExpr(a, t.condition, dst, localMapReg);
            a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, dst);
            a.moveRes(dst);
            a.ifZ(0x38, dst, lElse);
            emitExpr(a, t.thenExpr, dst, localMapReg);
            a.gotoLabel(lEnd);
            a.label(lElse);
            emitExpr(a, t.elseExpr, dst, localMapReg);
            a.label(lEnd);
            return;
        }
        if (e instanceof PxAst.UnaryExpr) {
            PxAst.UnaryExpr u = (PxAst.UnaryExpr) e;
            emitExpr(a, u.right, dst, localMapReg);
            if (u.op == PxToken.Type.NOT) {
                String lTrue = nextLbl("nt"), lDone = nextLbl("nd");
                a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, dst);
                a.moveRes(dst);
                a.ifZ(0x38, dst, lTrue);
                a.constInt(dst, 0);
                a.gotoLabel(lDone);
                a.label(lTrue);
                a.constInt(dst, 1);
                a.label(lDone);
                a.invoke(0x71, BOOL, "valueOf", BOOL, new String[] { "Z" }, dst);
                a.moveResObj(dst);
                return;
            }
            if (u.op == PxToken.Type.MINUS) {
                String kU = nextLbl("__un");
                saveTemp(a, kU, dst, localMapReg);
                a.constWide(0, 0L);
                a.invoke(0x71, LNG, "valueOf", LNG, new String[] { "J" }, 0, 1);
                a.moveResObj(1);
                takeTemp(a, kU, 2, localMapReg);
                a.constInt(0, 1);
                a.invoke(0x71, opsDesc, "math", OBJ, new String[] { "I", OBJ, OBJ }, 0, 1, 2);
                a.moveResObj(dst);
                return;
            }
            if (u.op == PxToken.Type.BIT_NOT) {
                int r = Math.min(dst, 9);
                a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, dst);
                a.moveResWide(r);
                a.bnotLong(r, r);
                a.invoke(0x71, LNG, "valueOf", LNG, new String[] { "J" }, r, r + 1);
                a.moveResObj(dst);
                return;
            }
            return;
        }
        if (e instanceof PxAst.BinaryExpr) {
            PxAst.BinaryExpr b = (PxAst.BinaryExpr) e;
            emitExpr(a, b.left, dst, localMapReg);
            if (b.op == PxToken.Type.NULL_COALESCE) {
                String lDone = nextLbl("nc");
                a.ifZ(0x39, dst, lDone);
                emitExpr(a, b.right, dst, localMapReg);
                a.label(lDone);
                return;
            }
            if (b.op == PxToken.Type.AND) {
                String lFalse = nextLbl("af"), lDone = nextLbl("ad");
                a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, dst);
                a.moveRes(dst);
                a.ifZ(0x38, dst, lFalse);
                emitExpr(a, b.right, dst, localMapReg);
                a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, dst);
                a.moveRes(dst);
                a.ifZ(0x38, dst, lFalse);
                a.constInt(dst, 1);
                a.gotoLabel(lDone);
                a.label(lFalse);
                a.constInt(dst, 0);
                a.label(lDone);
                a.invoke(0x71, BOOL, "valueOf", BOOL, new String[] { "Z" }, dst);
                a.moveResObj(dst);
                return;
            }
            if (b.op == PxToken.Type.OR) {
                String lTrue = nextLbl("ot"), lDone = nextLbl("od");
                a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, dst);
                a.moveRes(dst);
                a.ifZ(0x39, dst, lTrue);
                emitExpr(a, b.right, dst, localMapReg);
                a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, dst);
                a.moveRes(dst);
                a.ifZ(0x39, dst, lTrue);
                a.constInt(dst, 0);
                a.gotoLabel(lDone);
                a.label(lTrue);
                a.constInt(dst, 1);
                a.label(lDone);
                a.invoke(0x71, BOOL, "valueOf", BOOL, new String[] { "Z" }, dst);
                a.moveResObj(dst);
                return;
            }
            String kL = nextLbl("__bl");
            saveTemp(a, kL, dst, localMapReg);
            emitExpr(a, b.right, 2, localMapReg);
            takeTemp(a, kL, 1, localMapReg);
            if (b.op == PxToken.Type.KW_IN) {
                a.constInt(0, 8);
                a.constInt(3, 0);
                a.invoke(0x71, opsDesc, "strOp", OBJ, new String[] { "I", OBJ, OBJ, OBJ }, 0, 2, 1, 3);
                a.moveResObj(dst);
                return;
            }
            if (b.op == PxToken.Type.PLUS) {
                a.invoke(0x71, opsDesc, "add", OBJ, new String[] { OBJ, OBJ }, 1, 2);
                a.moveResObj(dst);
                return;
            }
            int mop = (b.op == PxToken.Type.MINUS) ? 1 : (b.op == PxToken.Type.STAR) ? 2
                    : (b.op == PxToken.Type.SLASH) ? 3 : (b.op == PxToken.Type.PERCENT) ? 4
                    : (b.op == PxToken.Type.BIT_AND) ? 5 : (b.op == PxToken.Type.BIT_OR) ? 6
                    : (b.op == PxToken.Type.BIT_XOR) ? 7 : (b.op == PxToken.Type.SHL) ? 8
                    : (b.op == PxToken.Type.SHR) ? 9 : -1;
            if (mop > 0) {
                a.constInt(0, mop);
                a.invoke(0x71, opsDesc, "math", OBJ, new String[] { "I", OBJ, OBJ }, 0, 1, 2);
                a.moveResObj(dst);
                return;
            }
            int cop = (b.op == PxToken.Type.EQ) ? 0 : (b.op == PxToken.Type.NEQ) ? 1
                    : (b.op == PxToken.Type.LT) ? 2 : (b.op == PxToken.Type.LTE) ? 3
                    : (b.op == PxToken.Type.GT) ? 4 : (b.op == PxToken.Type.GTE) ? 5 : -1;
            if (cop >= 0) {
                a.constInt(0, cop);
                a.invoke(0x71, opsDesc, "cmp", OBJ, new String[] { "I", OBJ, OBJ }, 0, 1, 2);
                a.moveResObj(dst);
                return;
            }
            return;
        }
        if (e instanceof PxAst.CallExpr) {
            emitCallExpr(a, (PxAst.CallExpr) e, dst, localMapReg);
            return;
        }
        a.constInt(dst, 0);
    }

    private void emitArgsArr(PxDexAssembler.DexAsm a, List<PxAst.CallArg> args, int arrReg, int idxReg, int valReg, int localMapReg) {
        int batch = lblSeq++;
        for (int i = 0; i < args.size(); i++) {
            emitExpr(a, args.get(i).value, 0, localMapReg);
            saveTemp(a, "__a" + batch + "_" + i, 0, localMapReg);
        }
        a.constInt(idxReg, args.size());
        a.newArray(arrReg, idxReg, "[" + OBJ);
        for (int i = 0; i < args.size(); i++) {
            takeTemp(a, "__a" + batch + "_" + i, valReg, localMapReg);
            a.constInt(idxReg, i);
            a.aputObj(valReg, arrReg, idxReg);
        }
    }

    private void emitStrOp(PxDexAssembler.DexAsm a, int op, List<PxAst.CallArg> args, int dst, int localMapReg) {
        String kA = nextLbl("__sa"), kB = nextLbl("__sb"), kC = nextLbl("__sc");
        if (args.size() > 0) emitExpr(a, args.get(0).value, 0, localMapReg); else a.constInt(0, 0);
        saveTemp(a, kA, 0, localMapReg);
        if (args.size() > 1) emitExpr(a, args.get(1).value, 0, localMapReg); else a.constInt(0, 0);
        saveTemp(a, kB, 0, localMapReg);
        if (args.size() > 2) emitExpr(a, args.get(2).value, 0, localMapReg); else a.constInt(0, 0);
        saveTemp(a, kC, 0, localMapReg);
        takeTemp(a, kA, 1, localMapReg);
        takeTemp(a, kB, 2, localMapReg);
        takeTemp(a, kC, 3, localMapReg);
        a.constInt(0, op);
        a.invoke(0x71, opsDesc, "strOp", OBJ, new String[] { "I", OBJ, OBJ, OBJ }, 0, 1, 2, 3);
        a.moveResObj(dst);
    }

    private void emitFileOp(PxDexAssembler.DexAsm a, int op, List<PxAst.CallArg> args, int dst, int localMapReg) {
        String kA = nextLbl("__fa"), kB = nextLbl("__fb");
        if (args.size() > 0) emitExpr(a, args.get(0).value, 0, localMapReg); else a.constInt(0, 0);
        saveTemp(a, kA, 0, localMapReg);
        if (args.size() > 1) emitExpr(a, args.get(1).value, 0, localMapReg); else a.constInt(0, 0);
        saveTemp(a, kB, 0, localMapReg);
        takeTemp(a, kA, 1, localMapReg);
        takeTemp(a, kB, 2, localMapReg);
        a.constInt(0, op);
        a.invoke(0x71, opsDesc, "fileOp", OBJ, new String[] { "I", OBJ, OBJ }, 0, 1, 2);
        a.moveResObj(dst);
    }

    private void emitCallExpr(PxDexAssembler.DexAsm a, PxAst.CallExpr c, int dst, int localMapReg) {
        if (c.callee instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) c.callee;
            String prop = m.property;
            if (m.object instanceof PxAst.SuperExpr && activeSuperClass != null) {
                String owner = resolveSuperMethodOwner(activeSuperClass, prop);
                if (owner != null) {
                    emitArgsArr(a, c.args, 2, 3, 4, localMapReg);
                    loadVar(a, "this", 0, localMapReg);
                    a.invoke(0x71, mainDesc, "pxMeth_" + PxProjectCompiler.safeJavaId(owner) + "_" + PxProjectCompiler.safeJavaId(prop),
                            OBJ, new String[] { OBJ, "[" + OBJ }, 0, 2);
                    a.moveResObj(dst);
                    return;
                }
            }
            if (m.object instanceof PxAst.IdentExpr) {
                String mod = ((PxAst.IdentExpr) m.object).name;
                if (javaImports.containsKey(mod)) {
                    emitArgsArr(a, c.args, 3, 4, 5, localMapReg);
                    a.constStr(0, javaImports.get(mod));
                    a.constInt(1, 0);
                    a.constStr(2, prop);
                    a.invoke(0x71, opsDesc, "jCall", OBJ, new String[] { STR, OBJ, STR, "[" + OBJ }, 0, 1, 2, 3);
                    a.moveResObj(dst);
                    return;
                }
                PxAnalyzer.ModuleUnit dep = (currentMod != null) ? currentMod.imports.get(mod) : null;
                if (dep != null || moduleAliases.contains(mod)) {
                    String dp = dep != null ? modPrefix(dep) : "";
                    String qCls = (classMap != null && classMap.containsKey(dp + prop)) ? (dp + prop) : prop;
                    if (classMap != null && classMap.containsKey(qCls)) {
                        emitArgsArr(a, c.args, 0, 1, 2, localMapReg);
                        a.invoke(0x71, mainDesc, "pxNew_" + PxProjectCompiler.safeJavaId(qCls), OBJ, new String[] { "[" + OBJ }, 0);
                        a.moveResObj(dst);
                        return;
                    }
                    String qFn = fnMap.containsKey(dp + prop) ? (dp + prop) : prop;
                    if (fnMap.containsKey(qFn)) {
                        emitArgsArr(a, c.args, 0, 1, 2, localMapReg);
                        a.invoke(0x71, mainDesc, "pxFn_" + PxProjectCompiler.safeJavaId(qFn), OBJ, new String[] { "[" + OBJ }, 0);
                        a.moveResObj(dst);
                        return;
                    }
                }
                if ("file".equals(mod) || "fs".equals(mod) || "faile".equals(mod)) {
                    if ("dir".equals(prop) || "jagah".equals(prop)) {
                        a.sgetObj(0, mainDesc, "_act", mainDesc);
                        a.invoke(0x71, opsDesc, "fileDir", STR, new String[] { CTX }, 0);
                        a.moveResObj(dst);
                        return;
                    }
                    int op = ("exists".equals(prop) || "hai".equals(prop)) ? 0
                            : ("read".equals(prop) || "padho".equals(prop)) ? 1
                            : ("write".equals(prop) || "likho".equals(prop)) ? 2
                            : ("delete".equals(prop) || "mitao".equals(prop)) ? 3
                            : ("list".equals(prop) || "soochi".equals(prop)) ? 4
                            : ("isDir".equals(prop) || "folderHai".equals(prop)) ? 5
                            : ("mkdir".equals(prop) || "folderBanao".equals(prop)) ? 6
                            : ("size".equals(prop) || "aakar".equals(prop)) ? 7
                            : ("move".equals(prop) || "rename".equals(prop) || "bhejo".equals(prop)) ? 8
                            : ("append".equals(prop) || "jodo".equals(prop)) ? 9
                            : ("readBytes".equals(prop) || "bytesPadho".equals(prop)) ? 10
                            : ("writeBytes".equals(prop) || "bytesLikho".equals(prop)) ? 11 : -1;
                    if (op >= 0) { emitFileOp(a, op, c.args, dst, localMapReg); return; }
                }
                if (("nav".equals(mod) || "disha".equals(mod)) && ("go".equals(prop) || "jao".equals(prop)) && !c.args.isEmpty()) {
                    emitExpr(a, c.args.get(0).value, 1, localMapReg);
                    a.sgetObj(0, mainDesc, "_act", mainDesc);
                    a.invoke(0x6E, mainDesc, "goScreen", "V", new String[] { OBJ }, 0, 1);
                    a.constInt(dst, 0);
                    return;
                }
                if (("nav".equals(mod) || "disha".equals(mod)) && "back".equals(prop)) {
                    a.sgetObj(0, mainDesc, "_act", mainDesc);
                    a.invoke(0x6E, mainDesc, "goBack", "Z", new String[0], 0); a.moveRes(0);
                    a.invoke(0x71, BOOL, "valueOf", BOOL, new String[] { "Z" }, 0); a.moveResObj(dst);
                    return;
                }
                if (("nav".equals(mod) || "disha".equals(mod)) && "current".equals(prop)) {
                    a.sgetObj(0, mainDesc, "_act", mainDesc);
                    a.invoke(0x6E, mainDesc, "curScreen", STR, new String[0], 0); a.moveResObj(dst);
                    return;
                }
                if (("net".equals(mod) || "http".equals(mod) || "jaal".equals(mod)) && ("fetch".equals(prop) || "req".equals(prop))) {
                    String kM = nextLbl("__nm"), kU = nextLbl("__nu");
                    if (c.args.size() > 0) emitExpr(a, c.args.get(0).value, 0, localMapReg); else a.constStr(0, "GET");
                    saveTemp(a, kM, 0, localMapReg);
                    if (c.args.size() > 1) emitExpr(a, c.args.get(1).value, 0, localMapReg); else a.constStr(0, "");
                    saveTemp(a, kU, 0, localMapReg);
                    if (c.args.size() > 2) emitExpr(a, c.args.get(2).value, 2, localMapReg); else a.constInt(2, 0);
                    takeTemp(a, kM, 0, localMapReg);
                    takeTemp(a, kU, 1, localMapReg);
                    a.invoke(0x71, opsDesc, "netFetch", LHM, new String[] { OBJ, OBJ, OBJ }, 0, 1, 2);
                    a.moveResObj(dst);
                    return;
                }
                if (("net".equals(mod) || "http".equals(mod) || "jaal".equals(mod)) && ("get".equals(prop) || "lao".equals(prop))) {
                    if (!c.args.isEmpty()) emitExpr(a, c.args.get(0).value, 0, localMapReg); else a.constStr(0, "");
                    a.invoke(0x71, opsDesc, "netGet", STR, new String[] { OBJ }, 0);
                    a.moveResObj(dst);
                    return;
                }
                if (("net".equals(mod) || "http".equals(mod) || "jaal".equals(mod)) && ("post".equals(prop) || "bhejo".equals(prop))) {
                    String kPu = nextLbl("__pu");
                    if (c.args.size() > 0) emitExpr(a, c.args.get(0).value, 0, localMapReg); else a.constStr(0, "");
                    saveTemp(a, kPu, 0, localMapReg);
                    if (c.args.size() > 1) emitExpr(a, c.args.get(1).value, 1, localMapReg); else a.constStr(1, "");
                    takeTemp(a, kPu, 0, localMapReg);
                    a.invoke(0x71, opsDesc, "netPost", STR, new String[] { OBJ, OBJ }, 0, 1);
                    a.moveResObj(dst);
                    return;
                }
                if ("json".equals(mod)) {
                    if (("parse".equals(prop) || "padho".equals(prop)) && !c.args.isEmpty()) {
                        emitExpr(a, c.args.get(0).value, 0, localMapReg);
                        a.invoke(0x71, opsDesc, "jsonParse", OBJ, new String[] { OBJ }, 0);
                        a.moveResObj(dst);
                        return;
                    }
                    if (("stringify".equals(prop) || "encode".equals(prop) || "likho".equals(prop)) && !c.args.isEmpty()) {
                        emitExpr(a, c.args.get(0).value, 0, localMapReg);
                        a.invoke(0x71, opsDesc, "jsonStr", STR, new String[] { OBJ }, 0);
                        a.moveResObj(dst);
                        return;
                    }
                }
                if (("timer".equals(mod) || "samay".equals(mod)) && ("after".equals(prop) || "baad".equals(prop)) && c.args.size() >= 2) {
                    String kMs = nextLbl("__tm");
                    emitExpr(a, c.args.get(0).value, 0, localMapReg);
                    saveTemp(a, kMs, 0, localMapReg);
                    if (c.args.get(1).value instanceof PxAst.IdentExpr && fnMap.containsKey(qualifyFn(((PxAst.IdentExpr) c.args.get(1).value).name))) {
                        a.constStr(2, qualifyFn(((PxAst.IdentExpr) c.args.get(1).value).name));
                    } else {
                        emitExpr(a, c.args.get(1).value, 2, localMapReg);
                    }
                    takeTemp(a, kMs, 1, localMapReg);
                    a.sgetObj(0, mainDesc, "_act", mainDesc);
                    a.invoke(0x6E, mainDesc, "startAfter", "V", new String[] { OBJ, OBJ }, 0, 1, 2);
                    a.constInt(dst, 0);
                    return;
                }
                if (("sys".equals(mod) || "sh".equals(mod) || "tantra".equals(mod)) && ("run".equals(prop) || "shell".equals(prop))) {
                    if (!c.args.isEmpty()) emitExpr(a, c.args.get(0).value, 0, localMapReg); else a.constStr(0, "");
                    a.invoke(0x71, opsDesc, "shRun", STR, new String[] { OBJ }, 0);
                    a.moveResObj(dst);
                    return;
                }
                if ("sys".equals(mod) || "sh".equals(mod) || "crypto".equals(mod) || "tantra".equals(mod) || "gupt".equals(mod)) {
                    int yop = ("time".equals(prop) || "timeMs".equals(prop) || "samay".equals(prop)) ? 0
                            : "uuid".equals(prop) ? 1
                            : "b64Encode".equals(prop) ? 2
                            : "b64Decode".equals(prop) ? 3
                            : "sha256".equals(prop) ? 4
                            : "args".equals(prop) ? 5
                            : "exit".equals(prop) ? 6
                            : "cwd".equals(prop) ? 7
                            : "env".equals(prop) ? 8 : -1;
                    if (yop >= 0) {
                        if (!c.args.isEmpty()) emitExpr(a, c.args.get(0).value, 1, localMapReg); else a.constStr(1, "");
                        a.constInt(0, yop);
                        a.invoke(0x71, opsDesc, "sysOp", OBJ, new String[] { "I", OBJ }, 0, 1);
                        a.moveResObj(dst);
                        return;
                    }
                }
                if ("db".equals(mod) || "khata".equals(mod)) {
                    if ("set".equals(prop) && c.args.size() >= 2) {
                        String kDk = nextLbl("__dk");
                        emitExpr(a, c.args.get(0).value, 0, localMapReg);
                        saveTemp(a, kDk, 0, localMapReg);
                        emitExpr(a, c.args.get(1).value, 2, localMapReg);
                        takeTemp(a, kDk, 1, localMapReg);
                        a.sgetObj(0, mainDesc, "_act", mainDesc);
                        a.invoke(0x71, opsDesc, "dbSet", "V", new String[] { CTX, OBJ, OBJ }, 0, 1, 2);
                        a.constInt(dst, 0);
                        return;
                    }
                    if ("get".equals(prop) && !c.args.isEmpty()) {
                        String kDk = nextLbl("__dg");
                        emitExpr(a, c.args.get(0).value, 0, localMapReg);
                        saveTemp(a, kDk, 0, localMapReg);
                        if (c.args.size() >= 2) emitExpr(a, c.args.get(1).value, 2, localMapReg); else a.constStr(2, "");
                        takeTemp(a, kDk, 1, localMapReg);
                        a.sgetObj(0, mainDesc, "_act", mainDesc);
                        a.invoke(0x71, opsDesc, "dbGet", STR, new String[] { CTX, OBJ, OBJ }, 0, 1, 2);
                        a.moveResObj(dst);
                        return;
                    }
                }
                if (("hw".equals(mod) || "yantra".equals(mod)) && ("vibrate".equals(prop) || "kampan".equals(prop))) {
                    if (!c.args.isEmpty()) emitExpr(a, c.args.get(0).value, 1, localMapReg); else { a.constWide(2, 60L); a.invoke(0x71, LNG, "valueOf", LNG, new String[] { "J" }, 2, 3); a.moveResObj(1); }
                    a.sgetObj(0, mainDesc, "_act", mainDesc);
                    a.invoke(0x71, opsDesc, "vibrate", "V", new String[] { CTX, OBJ }, 0, 1);
                    a.constInt(dst, 0);
                    return;
                }
                if ("hw".equals(mod) || "yantra".equals(mod)) {
                    int hop = ("copy".equals(prop) || "nakal".equals(prop)) ? 0
                            : ("paste".equals(prop) || "chipkao".equals(prop)) ? 1
                            : ("share".equals(prop) || "baanto".equals(prop)) ? 2
                            : ("openUrl".equals(prop) || "kholo".equals(prop)) ? 3 : -1;
                    if (hop >= 0) {
                        if (!c.args.isEmpty()) emitExpr(a, c.args.get(0).value, 2, localMapReg); else a.constStr(2, "");
                        a.sgetObj(0, mainDesc, "_act", mainDesc);
                        a.constInt(1, hop);
                        a.invoke(0x71, opsDesc, "hwOp", STR, new String[] { CTX, "I", OBJ }, 0, 1, 2);
                        a.moveResObj(dst);
                        return;
                    }
                }
                if (("dialog".equals(mod) || "sandesh".equals(mod)) && "alert".equals(prop)) {
                    if (c.args.size() >= 2) {
                        String kDt = nextLbl("__dt");
                        emitExpr(a, c.args.get(0).value, 0, localMapReg);
                        saveTemp(a, kDt, 0, localMapReg);
                        emitExpr(a, c.args.get(1).value, 2, localMapReg);
                        takeTemp(a, kDt, 1, localMapReg);
                    } else if (c.args.size() == 1) {
                        emitExpr(a, c.args.get(0).value, 2, localMapReg);
                        a.constStr(1, "Notice");
                    } else {
                        a.constStr(1, "Notice"); a.constStr(2, "");
                    }
                    a.sgetObj(0, mainDesc, "_act", mainDesc);
                    a.invoke(0x71, opsDesc, "dlgAlert", "V", new String[] { CTX, OBJ, OBJ }, 0, 1, 2);
                    a.constInt(dst, 0);
                    return;
                }
                if ("canvas".equals(mod) || "chitra".equals(mod)) {
                    int cop = "clear".equals(prop) ? 0 : "rect".equals(prop) ? 1 : "circle".equals(prop) ? 2
                            : "line".equals(prop) ? 3 : "text".equals(prop) ? 4 : -1;
                    if (cop >= 0) {
                        emitArgsArr(a, c.args, 1, 2, 3, localMapReg);
                        a.constInt(0, cop);
                        a.invoke(0x71, opsDesc, "cvOp", "V", new String[] { "I", "[" + OBJ }, 0, 1);
                        a.constInt(dst, 0);
                        return;
                    }
                }
            }
            String kTgt = nextLbl("__co");
            emitExpr(a, m.object, 0, localMapReg);
            saveTemp(a, kTgt, 0, localMapReg);
            emitArgsArr(a, c.args, 2, 3, 4, localMapReg);
            takeTemp(a, kTgt, 0, localMapReg);
            a.constStr(1, prop);
            a.invoke(0x71, mainDesc, "pxCallM", OBJ, new String[] { OBJ, STR, "[" + OBJ }, 0, 1, 2);
            a.moveResObj(dst);
            return;
        }
        if (c.callee instanceof PxAst.IdentExpr) {
            String fn = ((PxAst.IdentExpr) c.callee).name;
            if ("sleep".equals(fn) || "ruko".equals(fn)) {
                if (!c.args.isEmpty()) emitExpr(a, c.args.get(0).value, 0, localMapReg); else a.constInt(0, 100);
                a.invoke(0x71, opsDesc, "sleepMs", "V", new String[] { OBJ }, 0);
                a.constInt(dst, 0);
                return;
            }
            if (("async".equals(fn) || "saath".equals(fn)) && !c.args.isEmpty()) {
                String kAf = nextLbl("__af");
                if (c.args.get(0).value instanceof PxAst.IdentExpr && fnMap.containsKey(qualifyFn(((PxAst.IdentExpr) c.args.get(0).value).name))) {
                    a.constStr(0, qualifyFn(((PxAst.IdentExpr) c.args.get(0).value).name));
                } else {
                    emitExpr(a, c.args.get(0).value, 0, localMapReg);
                }
                saveTemp(a, kAf, 0, localMapReg);
                if (c.args.size() >= 2) emitExpr(a, c.args.get(1).value, 2, localMapReg); else a.constInt(2, 0);
                takeTemp(a, kAf, 1, localMapReg);
                a.sgetObj(0, mainDesc, "_act", mainDesc);
                a.invoke(0x6E, mainDesc, "startAsync", "V", new String[] { OBJ, OBJ }, 0, 1, 2);
                a.constInt(dst, 0);
                return;
            }
            if (("go".equals(fn) || "jao".equals(fn)) && !c.args.isEmpty()) {
                emitExpr(a, c.args.get(0).value, 1, localMapReg);
                a.sgetObj(0, mainDesc, "_act", mainDesc);
                a.invoke(0x6E, mainDesc, "goScreen", "V", new String[] { OBJ }, 0, 1);
                a.constInt(dst, 0);
                return;
            }
            if (("show".equals(fn) || "print".equals(fn) || "dikhao".equals(fn) || "likho".equals(fn) || "bolo".equals(fn)) && !c.args.isEmpty()) {
                emitExpr(a, c.args.get(0).value, dst, localMapReg);
                int cr = Math.min(dst + 1, 11);
                a.sgetObj(cr, mainDesc, "_act", mainDesc);
                a.invoke(0x71, opsDesc, "toast", "V", new String[] { CTX, OBJ }, cr, dst);
                a.constInt(dst, 0);
                return;
            }
            int mop = "abs".equals(fn) ? 0 : "min".equals(fn) ? 1 : "max".equals(fn) ? 2
                    : ("random".equals(fn) || "andaza".equals(fn)) ? 3
                    : "round".equals(fn) ? 4 : "floor".equals(fn) ? 5 : "ceil".equals(fn) ? 6
                    : ("sqrt".equals(fn) || "vargmool".equals(fn)) ? 7 : "pow".equals(fn) ? 8 : -1;
            if (mop >= 0) {
                String kM0 = nextLbl("__ma"), kM1 = nextLbl("__mb");
                if (c.args.size() > 0) emitExpr(a, c.args.get(0).value, 0, localMapReg); else a.constInt(0, 0);
                saveTemp(a, kM0, 0, localMapReg);
                if (c.args.size() > 1) emitExpr(a, c.args.get(1).value, 0, localMapReg); else a.constInt(0, 0);
                saveTemp(a, kM1, 0, localMapReg);
                takeTemp(a, kM0, 1, localMapReg);
                takeTemp(a, kM1, 2, localMapReg);
                a.constInt(0, mop);
                a.invoke(0x71, opsDesc, "mathOp", OBJ, new String[] { "I", OBJ, OBJ }, 0, 1, 2);
                a.moveResObj(dst);
                return;
            }
            if ("len".equals(fn) || "lambai".equals(fn) || "ginti".equals(fn)) {
                if (!c.args.isEmpty()) emitExpr(a, c.args.get(0).value, 0, localMapReg); else a.constInt(0, 0);
                a.invoke(0x71, opsDesc, "len", OBJ, new String[] { OBJ }, 0); a.moveResObj(dst); return;
            }
            if ("toText".equals(fn) || "shabd".equals(fn)) {
                if (!c.args.isEmpty()) emitExpr(a, c.args.get(0).value, 0, localMapReg); else a.constInt(0, 0);
                a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 0); a.moveResObj(dst); return;
            }
            if ("toNum".equals(fn) || "ank".equals(fn)) {
                if (!c.args.isEmpty()) emitExpr(a, c.args.get(0).value, 0, localMapReg); else a.constInt(0, 0);
                a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 0); a.moveResWide(0);
                a.invoke(0x71, LNG, "valueOf", LNG, new String[] { "J" }, 0, 1); a.moveResObj(dst); return;
            }
            if ("toDec".equals(fn) || "dashamlav".equals(fn)) {
                if (!c.args.isEmpty()) emitExpr(a, c.args.get(0).value, 0, localMapReg); else a.constInt(0, 0);
                a.invoke(0x71, opsDesc, "toDouble", "D", new String[] { OBJ }, 0); a.moveResWide(0);
                a.invoke(0x71, DBL, "valueOf", DBL, new String[] { "D" }, 0, 1); a.moveResObj(dst); return;
            }
            if (("range".equals(fn) || "seema".equals(fn)) && !c.args.isEmpty()) {
                String kSt = nextLbl("__rgs");
                if (c.args.size() >= 2) {
                    emitExpr(a, c.args.get(0).value, 0, localMapReg);
                    saveTemp(a, kSt, 0, localMapReg);
                    emitExpr(a, c.args.get(1).value, 1, localMapReg);
                } else {
                    a.constWide(0, 0L);
                    a.invoke(0x71, LNG, "valueOf", LNG, new String[] { "J" }, 0, 1);
                    a.moveResObj(0);
                    saveTemp(a, kSt, 0, localMapReg);
                    emitExpr(a, c.args.get(0).value, 1, localMapReg);
                }
                a.constWide(2, 1L);
                a.invoke(0x71, LNG, "valueOf", LNG, new String[] { "J" }, 2, 3);
                a.moveResObj(2);
                a.constInt(0, 1);
                a.invoke(0x71, opsDesc, "math", OBJ, new String[] { "I", OBJ, OBJ }, 0, 1, 2);
                a.moveResObj(1);
                takeTemp(a, kSt, 0, localMapReg);
                a.invoke(0x71, opsDesc, "mkRange", AL, new String[] { OBJ, OBJ }, 0, 1);
                a.moveResObj(dst);
                return;
            }
            if ("toFlag".equals(fn)) {
                if (!c.args.isEmpty()) emitExpr(a, c.args.get(0).value, 0, localMapReg); else a.constInt(0, 0);
                a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, 0); a.moveRes(0);
                a.invoke(0x71, BOOL, "valueOf", BOOL, new String[] { "Z" }, 0); a.moveResObj(dst); return;
            }
            int sop = "startsWith".equals(fn) ? 0 : "endsWith".equals(fn) ? 1
                    : ("trim".equals(fn) || "saaf".equals(fn)) ? 2 : "substr".equals(fn) ? 3
                    : "indexOf".equals(fn) ? 4 : ("upper".equals(fn) || "bada".equals(fn)) ? 5
                    : ("lower".equals(fn) || "chhota".equals(fn)) ? 6
                    : ("replace".equals(fn) || "badlo".equals(fn)) ? 7
                    : ("contains".equals(fn) || "shaamil".equals(fn)) ? 8
                    : ("split".equals(fn) || "tukde".equals(fn)) ? 9
                    : "ord".equals(fn) ? 10
                    : "chr".equals(fn) ? 11 : -1;
            if (sop >= 0) { emitStrOp(a, sop, c.args, dst, localMapReg); return; }
            String qCls = qualifyCls(fn);
            if (classMap != null && classMap.containsKey(qCls)) {
                emitArgsArr(a, c.args, 0, 1, 2, localMapReg);
                a.invoke(0x71, mainDesc, "pxNew_" + PxProjectCompiler.safeJavaId(qCls), OBJ, new String[] { "[" + OBJ }, 0);
                a.moveResObj(dst);
                return;
            }
            if (javaImports.containsKey(fn)) {
                emitArgsArr(a, c.args, 1, 2, 3, localMapReg);
                a.constStr(0, javaImports.get(fn));
                a.invoke(0x71, opsDesc, "jNew", OBJ, new String[] { STR, "[" + OBJ }, 0, 1);
                a.moveResObj(dst);
                return;
            }
            String qFn = qualifyFn(fn);
            if (fnMap.containsKey(qFn)) {
                emitArgsArr(a, c.args, 0, 1, 2, localMapReg);
                a.invoke(0x71, mainDesc, "pxFn_" + PxProjectCompiler.safeJavaId(qFn), OBJ, new String[] { "[" + OBJ }, 0);
                a.moveResObj(dst);
                return;
            }
        }
        String kFn = nextLbl("__fn");
        emitExpr(a, c.callee, 0, localMapReg);
        saveTemp(a, kFn, 0, localMapReg);
        emitArgsArr(a, c.args, 2, 3, 4, localMapReg);
        takeTemp(a, kFn, 0, localMapReg);
        a.invoke(0x71, mainDesc, "pxCallFn", OBJ, new String[] { OBJ, "[" + OBJ }, 0, 2);
        a.moveResObj(dst);
    }

    private void emitActiveFinallies(PxDexAssembler.DexAsm a, int downTo, int localMapReg, boolean inFunc) {
        if (finallyStack.size() <= downTo) return;
        List<List<PxAst.Stmt>> snap = new ArrayList<List<PxAst.Stmt>>();
        for (int i = finallyStack.size() - 1; i >= downTo; i--) snap.add(finallyStack.get(i));
        List<List<PxAst.Stmt>> saved = new ArrayList<List<PxAst.Stmt>>(finallyStack);
        int savedBase = funcFinallyBase;
        while (finallyStack.size() > downTo) finallyStack.remove(finallyStack.size() - 1);
        funcFinallyBase = downTo;
        try {
            for (int i = 0; i < snap.size(); i++) emitStmts(a, snap.get(i), localMapReg, inFunc);
        } finally {
            finallyStack.clear();
            finallyStack.addAll(saved);
            funcFinallyBase = savedBase;
        }
    }

    void loadRawGlobal(PxDexAssembler.DexAsm a, String gKey, int dst) {
        int kr = (dst >= 4) ? (dst == 4 ? 5 : 0) : 4;
        a.constStr(kr, gKey);
        a.sgetObj(dst, mainDesc, "_g", MAP);
        a.invoke(0x6E, MAP, "get", OBJ, new String[] { OBJ }, dst, kr);
        a.moveResObj(dst);
    }

    void loadVar(PxDexAssembler.DexAsm a, String name, int dst, int localMapReg) {
        int kr = (dst >= 4) ? (dst == 4 ? 5 : 0) : 4;
        String gKey = qualifyGlobal(name);
        if (localMapReg >= 0) {
            a.constStr(kr, name);
            String lGlob = nextLbl("lg"), lDone = nextLbl("ld");
            a.invoke(0x6E, MAP, "containsKey", "Z", new String[] { OBJ }, localMapReg, kr);
            a.moveRes(dst);
            a.ifZ(0x38, dst, lGlob);
            a.invoke(0x6E, MAP, "get", OBJ, new String[] { OBJ }, localMapReg, kr);
            a.moveResObj(dst);
            a.gotoLabel(lDone);
            a.label(lGlob);
            if (!gKey.equals(name)) a.constStr(kr, gKey);
            a.sgetObj(dst, mainDesc, "_g", MAP);
            a.invoke(0x6E, MAP, "get", OBJ, new String[] { OBJ }, dst, kr);
            a.moveResObj(dst);
            a.label(lDone);
        } else {
            loadRawGlobal(a, gKey, dst);
        }
    }

    private void saveTemp(PxDexAssembler.DexAsm a, String key, int valReg, int localMapReg) {
        int mr = Math.min(valReg + 1, 10);
        int kr = Math.min(valReg + 2, 11);
        a.constStr(kr, key);
        if (localMapReg >= 0) {
            a.invoke(0x6E, MAP, "put", OBJ, new String[] { OBJ, OBJ }, localMapReg, kr, valReg);
        } else {
            a.sgetObj(mr, mainDesc, "_g", MAP);
            a.invoke(0x6E, MAP, "put", OBJ, new String[] { OBJ, OBJ }, mr, kr, valReg);
        }
    }

    private void loadTemp(PxDexAssembler.DexAsm a, String key, int dst, int localMapReg) {
        int kr = (dst >= 4) ? (dst == 4 ? 5 : 0) : 4;
        a.constStr(kr, key);
        if (localMapReg >= 0) {
            a.invoke(0x6E, MAP, "get", OBJ, new String[] { OBJ }, localMapReg, kr);
        } else {
            a.sgetObj(dst, mainDesc, "_g", MAP);
            a.invoke(0x6E, MAP, "get", OBJ, new String[] { OBJ }, dst, kr);
        }
        a.moveResObj(dst);
    }

    private void takeTemp(PxDexAssembler.DexAsm a, String key, int dst, int localMapReg) {
        int kr = (dst >= 4) ? (dst == 4 ? 5 : 0) : 4;
        a.constStr(kr, key);
        if (localMapReg >= 0) {
            a.invoke(0x6E, MAP, "remove", OBJ, new String[] { OBJ }, localMapReg, kr);
        } else {
            a.sgetObj(dst, mainDesc, "_g", MAP);
            a.invoke(0x6E, MAP, "remove", OBJ, new String[] { OBJ }, dst, kr);
        }
        a.moveResObj(dst);
    }

    void defLocalVar(PxDexAssembler.DexAsm a, String name, int valReg, int localMapReg) {
        if (localMapReg < 0) {
            storeVar(a, name, valReg, -1);
            return;
        }
        int kr = Math.min(valReg + 2, 10);
        a.constStr(kr, name);
        a.invoke(0x6E, MAP, "put", OBJ, new String[] { OBJ, OBJ }, localMapReg, kr, valReg);
    }

    void storeVar(PxDexAssembler.DexAsm a, String name, int valReg, int localMapReg) {
        int mr = Math.min(valReg + 1, 9);
        int kr = Math.min(valReg + 2, 10);
        int tr = Math.min(valReg + 3, 11);
        String gKey = qualifyGlobal(name);
        if (localMapReg >= 0) {
            a.constStr(kr, name);
            String lLoc = nextLbl("sl"), lLocR = nextLbl("slr"), lDone = nextLbl("sd");
            a.invoke(0x6E, MAP, "containsKey", "Z", new String[] { OBJ }, localMapReg, kr);
            a.moveRes(tr);
            a.ifZ(0x39, tr, lLoc);
            if (!gKey.equals(name)) a.constStr(kr, gKey);
            a.sgetObj(mr, mainDesc, "_g", MAP);
            a.invoke(0x6E, MAP, "containsKey", "Z", new String[] { OBJ }, mr, kr);
            a.moveRes(tr);
            a.ifZ(0x38, tr, lLocR);
            a.invoke(0x6E, MAP, "put", OBJ, new String[] { OBJ, OBJ }, mr, kr, valReg);
            a.gotoLabel(lDone);
            a.label(lLocR);
            if (!gKey.equals(name)) a.constStr(kr, name);
            a.label(lLoc);
            a.invoke(0x6E, MAP, "put", OBJ, new String[] { OBJ, OBJ }, localMapReg, kr, valReg);
            a.label(lDone);
        } else {
            a.constStr(kr, gKey);
            a.sgetObj(mr, mainDesc, "_g", MAP);
            a.invoke(0x6E, MAP, "put", OBJ, new String[] { OBJ, OBJ }, mr, kr, valReg);
        }
    }
}