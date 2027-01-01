package com.primx.px;

import android.content.Context;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import com.primx.px.runtime.*;

public final class PxVm {

    public interface OutputListener {
        void onPrint(String line);
        void onError(String err);
    }

    public interface StateListener {
        void onRead(String name);
        void onWrite(String name);
    }

    public interface HostBridge {
        void onPrint(String msg);
        void onNavigate(String screenName, Object payload);
    }

    public static final Object NOT_HANDLED = new Object();

    public static final class PxList extends ArrayList<Object> {
        private static final long serialVersionUID = 1L;
        public PxList() { super(); }
        public PxList(int cap) { super(Math.max(0, cap)); }
        public Object getAt(long idx) {
            int i = (int) idx;
            if (i < 0) i += size();
            return (i >= 0 && i < size()) ? get(i) : null;
        }
        public boolean setAt(long idx, Object val) {
            int i = (int) idx;
            if (i < 0) i += size();
            if (i >= 0 && i < size()) { set(i, val); return true; }
            return false;
        }
        public Object popLast() { return isEmpty() ? null : remove(size() - 1); }
        public PxList sliceRange(long st, long en) {
            int s = (int) Math.max(0L, Math.min((long) size(), st));
            int e = (int) Math.max((long) s, Math.min((long) size(), en));
            PxList out = new PxList(Math.max(0, e - s));
            for (int i = s; i < e; i++) out.add(get(i));
            return out;
        }
        public String joinWith(String sep) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < size(); i++) {
                if (i > 0) sb.append(sep);
                sb.append(toStr(get(i)));
            }
            return sb.toString();
        }
    }

    public static final class PxMap extends LinkedHashMap<String, Object> {
        private static final long serialVersionUID = 1L;
        public Object getVal(Object k) { return super.get(toStr(k)); }
        public Object getVal(Object k, Object def) {
            String s = toStr(k);
            return containsKey(s) ? super.get(s) : def;
        }
        public boolean hasKey(Object k) { return containsKey(toStr(k)); }
        public PxList keysList() { PxList l = new PxList(size()); l.addAll(keySet()); return l; }
        public PxList valuesList() { PxList l = new PxList(size()); l.addAll(values()); return l; }
    }

    public static final class PxBytes {
        public final byte[] data;
        public PxBytes(int n) { this.data = new byte[Math.max(0, n)]; }
        public PxBytes(byte[] raw) { this.data = raw == null ? new byte[0] : raw; }
        public long len() { return (long) data.length; }
        public long get(long idx) {
            int i = (int) idx;
            return (i >= 0 && i < data.length) ? (long) (data[i] & 0xFF) : 0L;
        }
        public boolean set(long idx, long val) {
            int i = (int) idx;
            if (i >= 0 && i < data.length) { data[i] = (byte) (val & 0xFF); return true; }
            return false;
        }
        public String toText() {
            try { return new String(data, "UTF-8"); } catch (Throwable t) { return ""; }
        }
        public String toHex() {
            char[] hx = "0123456789abcdef".toCharArray();
            char[] out = new char[data.length * 2];
            for (int i = 0; i < data.length; i++) {
                int v = data[i] & 0xFF;
                out[i * 2] = hx[v >>> 4];
                out[i * 2 + 1] = hx[v & 0x0F];
            }
            return new String(out);
        }
    }

    public static final class PxClass {
        public final PxAst.ClassDecl decl;
        public final ModuleEnv env;
        public final PxClass parent;
        public final Map<String, PxAst.FunctionDecl> methods = new LinkedHashMap<String, PxAst.FunctionDecl>();

        public PxClass(PxAst.ClassDecl decl, ModuleEnv env, PxClass parent) {
            this.decl = decl;
            this.env = env;
            this.parent = parent;
            if (decl != null && decl.methods != null) {
                for (PxAst.FunctionDecl m : decl.methods) methods.put(m.name, m);
            }
        }

        public PxAst.FunctionDecl findMethod(String name) {
            for (PxClass c = this; c != null; c = c.parent) {
                PxAst.FunctionDecl m = c.methods.get(name);
                if (m != null) return m;
            }
            return null;
        }

        public PxClass findMethodOwner(String name) {
            for (PxClass c = this; c != null; c = c.parent) {
                if (c.methods.containsKey(name)) return c;
            }
            return null;
        }

        public boolean isSubclassOf(String className) {
            for (PxClass c = this; c != null; c = c.parent) {
                if (c.decl.name.equals(className)) return true;
            }
            return false;
        }
    }

    public static final class PxInstance {
        public final PxClass pxClass;
        public final Map<String, Object> fields = new LinkedHashMap<String, Object>();

        public PxInstance(PxClass pxClass) {
            this.pxClass = pxClass;
        }

        @Override
        public String toString() {
            return pxClass.decl.name + fields.toString();
        }
    }

    public interface PxCallable {
        Object call(List<Object> args);
    }
    public static final class PxTask implements PxCallable {
        public final java.util.concurrent.CompletableFuture<Object> future = new java.util.concurrent.CompletableFuture<Object>();
        public Object join() {
            try { return future.get(); }
            catch (java.util.concurrent.ExecutionException ee) {
                Throwable c = ee.getCause();
                if (c instanceof RuntimeException) throw (RuntimeException) c;
                throw new RuntimeException(c != null ? c.getMessage() : "Task failed");
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        @Override public Object call(List<Object> args) { return join(); }
    }

    private static final class PxSuperRef {
        final PxInstance instance;
        final PxClass superClass;
        PxSuperRef(PxInstance instance, PxClass superClass) {
            this.instance = instance;
            this.superClass = superClass;
        }
    }

    private static final class PxThrownException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final Object value;
        PxThrownException(Object value) {
            super(toStr(value));
            this.value = value;
        }
        @Override public synchronized Throwable fillInStackTrace() { return this; }
    }

    public static final class PxRuntimeException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        public final String fileName;
        public final int line;
        public final int column;
        public final String rawMessage;

        public PxRuntimeException(String msg, PxAst.Span span) {
            super((span != null ? ("[" + span.file + ":" + span.line + ":" + span.col + "] ") : "") + msg);
            this.fileName = span != null ? span.file : "main.px";
            this.line = span != null ? span.line : 1;
            this.column = span != null ? span.col : 1;
            this.rawMessage = msg;
        }
    }

    private static PxRuntimeException wrapError(Throwable t, PxAst.Span span) {
        if (t instanceof PxRuntimeException) return (PxRuntimeException) t;
        String msg = (t != null && t.getMessage() != null && !t.getMessage().isEmpty())
                ? t.getMessage()
                : (t != null ? t.getClass().getSimpleName() : "Runtime error");
        return new PxRuntimeException(msg, span);
    }

    public static boolean toBool(Object v) {
        if (v == null) return false;
        if (v instanceof Boolean) return ((Boolean) v).booleanValue();
        if (v instanceof Number) return ((Number) v).doubleValue() != 0.0;
        if (v instanceof String) {
            String s = ((String) v).trim().toLowerCase(java.util.Locale.US);
            return !s.isEmpty() && !"false".equals(s) && !"nahi".equals(s) && !"0".equals(s);
        }
        if (v instanceof PxList) return !((PxList) v).isEmpty();
        if (v instanceof PxMap) return !((PxMap) v).isEmpty();
        if (v instanceof PxBytes) return ((PxBytes) v).data.length > 0;
        return true;
    }

    public static long toLong(Object v) {
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof Boolean) return ((Boolean) v).booleanValue() ? 1L : 0L;
        if (v instanceof String) {
            String s = ((String) v).trim();
            if (s.isEmpty()) return 0L;
            try { return Long.parseLong(s); }
            catch (Throwable ignored) {
                try { return (long) Double.parseDouble(s); } catch (Throwable ignored2) { return 0L; }
            }
        }
        return 0L;
    }

    public static double toDouble(Object v) {
        if (v instanceof Number) return ((Number) v).doubleValue();
        if (v instanceof Boolean) return ((Boolean) v).booleanValue() ? 1.0 : 0.0;
        if (v instanceof String) {
            String s = ((String) v).trim();
            if (s.isEmpty()) return 0.0;
            try { return Double.parseDouble(s); } catch (Throwable ignored) { return 0.0; }
        }
        return 0.0;
    }

    public static String toStr(Object v) { return v == null ? "" : String.valueOf(v); }

    public static Object callBuiltin(String name, List<Object> a) {
        return PxVmBuiltins.callBuiltin(name, a);
    }

    public static Object callListMethod(PxList list, String m, List<Object> a) {
        return PxVmBuiltins.callListMethod(list, m, a);
    }

    public static Object callMapMethod(PxMap map, String m, List<Object> a) {
        return PxVmBuiltins.callMapMethod(map, m, a);
    }

    public static Object callBytesMethod(PxBytes b, String m, List<Object> a) {
        return PxVmBuiltins.callBytesMethod(b, m, a);
    }

    public static final class RunResult {
        public final boolean ok;
        public final String output;
        public final String error;
        public final long elapsedMs;

        public RunResult(boolean ok, String output, String error, long elapsedMs) {
            this.ok = ok;
            this.output = output;
            this.error = error;
            this.elapsedMs = elapsedMs;
        }
    }

    private static final class ReturnSig extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final Object value;
        ReturnSig(Object value) { this.value = value; }
        @Override public synchronized Throwable fillInStackTrace() { return this; }
    }

    private static final class BreakSig extends RuntimeException {
        private static final long serialVersionUID = 1L;
        @Override public synchronized Throwable fillInStackTrace() { return this; }
    }

    private static final class ContinueSig extends RuntimeException {
        private static final long serialVersionUID = 1L;
        @Override public synchronized Throwable fillInStackTrace() { return this; }
    }

    public static final class Scope {
        public final Scope parent;
        public final boolean reactive;
        public final Map<String, Object> vars = Collections.synchronizedMap(new LinkedHashMap<String, Object>());

        public Scope(Scope parent, boolean reactive) {
            this.parent = parent;
            this.reactive = reactive;
        }
    }

    public static final class ModuleEnv {
        public final PxAnalyzer.ModuleUnit unit;
        public final Scope scope;
        public final Map<String, PxAst.FunctionDecl> functions = new LinkedHashMap<String, PxAst.FunctionDecl>();
        public final Map<String, PxClass> classes = new LinkedHashMap<String, PxClass>();

        ModuleEnv(PxAnalyzer.ModuleUnit unit, Scope scope) {
            this.unit = unit;
            this.scope = scope;
        }
    }

    private final Context ctx;
    private final PxAnalyzer.Result analysis;
    private final PxCoreModules modules;
    private final HostBridge host;
    private final ExecutorService asyncPool = Executors.newCachedThreadPool();
    private final Map<String, ModuleEnv> moduleEnvs = new LinkedHashMap<String, ModuleEnv>();
    private final IdentityHashMap<Object, Set<String>> collectionOwners = new IdentityHashMap<Object, Set<String>>();
    private ModuleEnv entryEnv;
    private volatile StateListener stateListener;
    private volatile boolean stopped = false;
    private volatile boolean mainExecuted = false;

    public PxVm(Context ctx, PxAnalyzer.Result analysis, PxCoreModules modules, HostBridge host) {
        this.ctx = ctx;
        this.analysis = analysis;
        this.modules = modules;
        this.host = host;
    }

    public void setStateListener(StateListener listener) { this.stateListener = listener; }
    public Scope entryScope() { return entryEnv != null ? entryEnv.scope : new Scope(null, true); }
    public void registerEntryFunction(PxAst.FunctionDecl fn) {
        if (entryEnv != null && fn != null) entryEnv.functions.put(fn.name, fn);
    }

    public void initModules() {
        moduleEnvs.clear();
        File baseDir = (analysis != null && analysis.entryModule != null) ? analysis.entryModule.dir : null;
        PxLibManager.loadRuntimeLibs(ctx, baseDir, analysis);
        for (PxAnalyzer.ModuleUnit unit : analysis.topoOrder) {
            Scope modScope = new Scope(null, unit == analysis.entryModule);
            ModuleEnv env = new ModuleEnv(unit, modScope);
            for (PxAst.FunctionDecl fn : unit.program.functions) env.functions.put(fn.name, fn);
            for (Map.Entry<String, String> ji : unit.javaImports.entrySet()) {
                modScope.vars.put(ji.getKey(), new PxLibManager.JavaClassHandle(ji.getValue()));
            }
            for (Map.Entry<String, PxAnalyzer.ModuleUnit> imp : unit.imports.entrySet()) {
                ModuleEnv depEnv = moduleEnvs.get(imp.getValue().key);
                if (depEnv != null) modScope.vars.put(imp.getKey(), depEnv);
            }
            for (PxAst.ClassDecl cls : unit.program.classes) {
                env.classes.put(cls.name, new PxClass(cls, env, null));
            }
            for (PxAst.ClassDecl cls : unit.program.classes) {
                if (cls.superClass != null) {
                    PxClass parent = resolveClassByName(cls.superClass, env);
                    env.classes.put(cls.name, new PxClass(cls, env, parent));
                }
            }
            moduleEnvs.put(unit.key, env);
            if (unit == analysis.entryModule) entryEnv = env;
            execBlock(unit.program.topLevelStmts, modScope, env);
        }
    }

    private PxClass resolveClassByName(String name, ModuleEnv env) {
        if (name == null || env == null) return null;
        int dot = name.indexOf('.');
        if (dot > 0) {
            Object imp = env.scope.vars.get(name.substring(0, dot));
            if (imp instanceof ModuleEnv) return ((ModuleEnv) imp).classes.get(name.substring(dot + 1));
            return null;
        }
        PxClass c = env.classes.get(name);
        return c != null ? c : (entryEnv != null ? entryEnv.classes.get(name) : null);
    }

    public void defineReactiveVar(Scope sc, String name, Object val) {
        sc.vars.put(name, val);
        trackCollectionOwner(val, name);
        notifyWrite(name);
    }

    private boolean hasVar(Scope sc, String name) {
        for (Scope cur = sc; cur != null; cur = cur.parent) {
            if (cur.vars.containsKey(name)) return true;
        }
        return false;
    }

    public Object readVar(Scope sc, String name) {
        for (Scope cur = sc; cur != null; cur = cur.parent) {
            if (cur.vars.containsKey(name)) {
                if (cur.reactive && stateListener != null) stateListener.onRead(name);
                return cur.vars.get(name);
            }
        }
        return null;
    }

    public void writeVar(Scope sc, String name, Object val) {
        for (Scope cur = sc; cur != null; cur = cur.parent) {
            if (cur.vars.containsKey(name)) {
                cur.vars.put(name, val);
                if (cur.reactive) {
                    trackCollectionOwner(val, name);
                    notifyWrite(name);
                }
                return;
            }
        }
        sc.vars.put(name, val);
        if (sc.reactive) {
            trackCollectionOwner(val, name);
            notifyWrite(name);
        }
    }

    private void trackCollectionOwner(Object val, String name) {
        if (val instanceof PxList || val instanceof PxMap || val instanceof PxInstance) {
            synchronized (collectionOwners) {
                Set<String> owners = collectionOwners.get(val);
                if (owners == null) {
                    owners = new HashSet<String>();
                    collectionOwners.put(val, owners);
                }
                owners.add(name);
            }
        }
    }

    private void notifyCollectionMutated(Object col) {
        if (col == null) return;
        List<String> names = null;
        synchronized (collectionOwners) {
            Set<String> owners = collectionOwners.get(col);
            if (owners != null && !owners.isEmpty()) names = new ArrayList<String>(owners);
        }
        if (names != null) {
            for (int i = 0; i < names.size(); i++) notifyWrite(names.get(i));
        }
    }

    private void notifyWrite(String name) {
        StateListener sl = stateListener;
        if (sl != null) sl.onWrite(name);
    }

    public void execBlock(List<PxAst.Stmt> stmts, Scope sc) {
        execBlock(stmts, sc, entryEnv);
    }

    private void execBlock(List<PxAst.Stmt> stmts, Scope sc, ModuleEnv env) {
        if (stmts == null) return;
        for (int i = 0; i < stmts.size(); i++) {
            if (stopped) break;
            execStmt(stmts.get(i), sc, env);
        }
    }

    private void execStmt(PxAst.Stmt stmt, Scope sc, ModuleEnv env) {
        if (stmt == null) return;
        try {
            execStmtInner(stmt, sc, env);
        } catch (ReturnSig e) {
            throw e;
        } catch (BreakSig e) {
            throw e;
        } catch (ContinueSig e) {
            throw e;
        } catch (PxThrownException e) {
            throw e;
        } catch (PxRuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw wrapError(t, stmt.span);
        }
    }

    private void execStmtInner(PxAst.Stmt stmt, Scope sc, ModuleEnv env) {
        if (stmt instanceof PxAst.AssignStmt) {
            PxAst.AssignStmt a = (PxAst.AssignStmt) stmt;
            Object val = evalExpr(a.value, sc, env);
            if (a.target instanceof PxAst.IdentExpr) {
                String vn = ((PxAst.IdentExpr) a.target).name;
                if (a.isLocal) {
                    sc.vars.put(vn, val);
                    if (sc.reactive) {
                        trackCollectionOwner(val, vn);
                        notifyWrite(vn);
                    }
                } else {
                    writeVar(sc, vn, val);
                }
            } else if (a.target instanceof PxAst.MemberExpr) {
                PxAst.MemberExpr m = (PxAst.MemberExpr) a.target;
                Object obj = evalExpr(m.object, sc, env);
                if (obj instanceof PxInstance) {
                    ((PxInstance) obj).fields.put(m.property, val);
                    notifyCollectionMutated(obj);
                } else if (obj instanceof PxMap) {
                    ((PxMap) obj).put(m.property, val);
                    notifyCollectionMutated(obj);
                } else if (obj != null) {
                    PxCoreModules.javaSetField(obj, m.property, val);
                }
            } else if (a.target instanceof PxAst.IndexExpr) {
                PxAst.IndexExpr ix = (PxAst.IndexExpr) a.target;
                Object obj = evalExpr(ix.object, sc, env);
                Object key = evalExpr(ix.index, sc, env);
                if (obj instanceof PxList) {
                    PxList l = (PxList) obj;
                    int idx = (int) toLong(key);
                    if (idx < 0) idx += l.size();
                    if (idx >= 0 && idx < l.size()) l.set(idx, val);
                    else if (idx == l.size()) l.add(val);
                    notifyCollectionMutated(obj);
                } else if (obj instanceof PxMap) {
                    ((PxMap) obj).put(toStr(key), val);
                    notifyCollectionMutated(obj);
                } else if (obj instanceof PxBytes) {
                    ((PxBytes) obj).set(toLong(key), toLong(val));
                }
            }
        } else if (stmt instanceof PxAst.IfStmt) {
            PxAst.IfStmt ifs = (PxAst.IfStmt) stmt;
            for (PxAst.IfBranch b : ifs.branches) {
                if (toBool(evalExpr(b.condition, sc, env))) {
                    execBlock(b.body, new Scope(sc, false), env);
                    return;
                }
            }
            if (ifs.elseBranch != null) execBlock(ifs.elseBranch, new Scope(sc, false), env);
        } else if (stmt instanceof PxAst.ForStmt) {
            PxAst.ForStmt fs = (PxAst.ForStmt) stmt;
            List<Object> items = toIterable(evalExpr(fs.iterable, sc, env));
            Scope loopSc = new Scope(sc, false);
            for (int i = 0; i < items.size() && !stopped; i++) {
                loopSc.vars.put(fs.varName, items.get(i));
                try { execBlock(fs.body, loopSc, env); }
                catch (BreakSig b) { break; }
                catch (ContinueSig c) { continue; }
            }
        } else if (stmt instanceof PxAst.WhileStmt) {
            PxAst.WhileStmt ws = (PxAst.WhileStmt) stmt;
            int guard = 0;
            while (toBool(evalExpr(ws.condition, sc, env)) && !stopped) {
                if (++guard > 50000000) throw new RuntimeException("Loop limit exceeded");
                try { execBlock(ws.body, new Scope(sc, false), env); }
                catch (BreakSig b) { break; }
                catch (ContinueSig c) { continue; }
            }
        } else if (stmt instanceof PxAst.TryStmt) {
            PxAst.TryStmt ts = (PxAst.TryStmt) stmt;
            try {
                execBlock(ts.tryBody, new Scope(sc, false), env);
            } catch (ReturnSig rs) {
                throw rs;
            } catch (BreakSig bs) {
                throw bs;
            } catch (ContinueSig cs) {
                throw cs;
            } catch (Throwable err) {
                if (ts.catchBody != null) {
                    Scope catchSc = new Scope(sc, false);
                    Object errVal;
                    if (err instanceof PxThrownException) {
                        errVal = ((PxThrownException) err).value;
                    } else {
                        PxMap errMap = new PxMap();
                        errMap.put("message", (err.getMessage() != null && !err.getMessage().isEmpty()) ? err.getMessage() : err.getClass().getSimpleName());
                        errMap.put("type", err.getClass().getSimpleName());
                        if (err instanceof PxRuntimeException) {
                            PxRuntimeException re = (PxRuntimeException) err;
                            errMap.put("file", re.fileName);
                            errMap.put("line", Long.valueOf(re.line));
                            errMap.put("col", Long.valueOf(re.column));
                        }
                        errVal = errMap;
                    }
                    if (ts.catchVar != null && !ts.catchVar.isEmpty()) {
                        catchSc.vars.put(ts.catchVar, errVal);
                    }
                    execBlock(ts.catchBody, catchSc, env);
                } else {
                    if (err instanceof RuntimeException) throw (RuntimeException) err;
                    throw new RuntimeException(err);
                }
            } finally {
                if (ts.finallyBody != null) {
                    execBlock(ts.finallyBody, new Scope(sc, false), env);
                }
            }
        } else if (stmt instanceof PxAst.ThrowStmt) {
            PxAst.ThrowStmt th = (PxAst.ThrowStmt) stmt;
            throw new PxThrownException(evalExpr(th.value, sc, env));
        } else if (stmt instanceof PxAst.MatchStmt) {
            PxAst.MatchStmt ms = (PxAst.MatchStmt) stmt;
            Object targetVal = evalExpr(ms.target, sc, env);
            for (PxAst.MatchCase mc : ms.cases) {
                for (PxAst.Expr pat : mc.patterns) {
                    if (valuesEqual(targetVal, evalExpr(pat, sc, env))) {
                        execBlock(mc.body, new Scope(sc, false), env);
                        return;
                    }
                }
            }
            if (ms.defaultBody != null) {
                execBlock(ms.defaultBody, new Scope(sc, false), env);
            }
        } else if (stmt instanceof PxAst.ReturnStmt) {
            PxAst.ReturnStmt r = (PxAst.ReturnStmt) stmt;
            throw new ReturnSig(r.value == null ? null : evalExpr(r.value, sc, env));
        } else if (stmt instanceof PxAst.BreakStmt) {
            throw new BreakSig();
        } else if (stmt instanceof PxAst.ContinueStmt) {
            throw new ContinueSig();
        } else if (stmt instanceof PxAst.ExprStmt) {
            PxAst.Expr ex = ((PxAst.ExprStmt) stmt).expr;
            Object res = evalExpr(ex, sc, env);
            if (ex instanceof PxAst.IdentExpr && res instanceof PxCallable) {
                ((PxCallable) res).call(Collections.<Object>emptyList());
            }
        }
    }

    public Object evalExpr(PxAst.Expr expr, Scope sc) {
        return evalExpr(expr, sc, entryEnv);
    }

    private Object evalExpr(PxAst.Expr expr, Scope sc, ModuleEnv env) {
        if (expr == null) return null;
        try {
            return evalExprInner(expr, sc, env);
        } catch (ReturnSig e) {
            throw e;
        } catch (BreakSig e) {
            throw e;
        } catch (ContinueSig e) {
            throw e;
        } catch (PxThrownException e) {
            throw e;
        } catch (PxRuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw wrapError(t, expr.span);
        }
    }

    private Object evalExprInner(PxAst.Expr expr, Scope sc, ModuleEnv env) {
        if (expr instanceof PxAst.LiteralExpr) return ((PxAst.LiteralExpr) expr).value;
        if (expr instanceof PxAst.IdentExpr) {
            String n = ((PxAst.IdentExpr) expr).name;
            if (hasVar(sc, n)) return readVar(sc, n);
            final PxAst.FunctionDecl fnRef = (env != null && env.functions.containsKey(n))
            ? env.functions.get(n)
            : (entryEnv != null ? entryEnv.functions.get(n) : null);
            if (fnRef != null) {
                final ModuleEnv refEnv = (env != null && env.functions.containsKey(n)) ? env : entryEnv;
                return new PxCallable() {
                    @Override public Object call(List<Object> args) {
                        return invokeFuncPositional(fnRef, args, refEnv != null ? refEnv.scope : entryScope(), refEnv);
                    }
                };
            }
            return null;
        }
        if (expr instanceof PxAst.ThisExpr) return readVar(sc, "this");
        if (expr instanceof PxAst.SuperExpr) {
            Object th = readVar(sc, "this");
            Object ow = readVar(sc, "__owner__");
            if (th instanceof PxInstance && ow instanceof PxClass && ((PxClass) ow).parent != null) {
                return new PxSuperRef((PxInstance) th, ((PxClass) ow).parent);
            }
            return null;
        }
        if (expr instanceof PxAst.TernaryExpr) {
            PxAst.TernaryExpr t = (PxAst.TernaryExpr) expr;
            return toBool(evalExpr(t.condition, sc, env))
            ? evalExpr(t.thenExpr, sc, env)
            : evalExpr(t.elseExpr, sc, env);
        }
        if (expr instanceof PxAst.LambdaExpr) {
            final PxAst.LambdaExpr lm = (PxAst.LambdaExpr) expr;
            final Scope captured = sc;
            final ModuleEnv capturedEnv = env;
            return new PxCallable() {
                @Override public Object call(List<Object> args) {
                    Scope lSc = new Scope(captured, false);
                    for (int i = 0; i < lm.params.size(); i++) {
                        PxAst.Param p = lm.params.get(i);
                        Object v = (args != null && i < args.size()) ? args.get(i)
                        : (p.defaultValue != null ? evalExpr(p.defaultValue, lSc, capturedEnv) : null);
                        lSc.vars.put(p.name, v);
                    }
                    if (lm.exprBody != null) return evalExpr(lm.exprBody, lSc, capturedEnv);
                    try { execBlock(lm.blockBody, lSc, capturedEnv); } catch (ReturnSig r) { return r.value; }
                    return null;
                }
            };
        }
        if (expr instanceof PxAst.UnaryExpr) {
            PxAst.UnaryExpr u = (PxAst.UnaryExpr) expr;
            Object r = evalExpr(u.right, sc, env);
            if (u.op == PxToken.Type.NOT) return Boolean.valueOf(!toBool(r));
            if (u.op == PxToken.Type.BIT_NOT) return Long.valueOf(~toLong(r));
            return (r instanceof Double) ? (Object) Double.valueOf(-((Double) r).doubleValue()) : Long.valueOf(-toLong(r));
        }
        if (expr instanceof PxAst.BinaryExpr) {
            PxAst.BinaryExpr b = (PxAst.BinaryExpr) expr;
            if (b.op == PxToken.Type.NULL_COALESCE) {
                Object lv = evalExpr(b.left, sc, env);
                return lv != null ? lv : evalExpr(b.right, sc, env);
            }
            if (b.op == PxToken.Type.AND) return Boolean.valueOf(toBool(evalExpr(b.left, sc, env)) && toBool(evalExpr(b.right, sc, env)));
            if (b.op == PxToken.Type.OR) return Boolean.valueOf(toBool(evalExpr(b.left, sc, env)) || toBool(evalExpr(b.right, sc, env)));
            return evalBinary(b.op, evalExpr(b.left, sc, env), evalExpr(b.right, sc, env));
        }
        if (expr instanceof PxAst.RangeExpr) {
            PxAst.RangeExpr r = (PxAst.RangeExpr) expr;
            long a = toLong(evalExpr(r.start, sc, env));
            long b = toLong(evalExpr(r.end, sc, env));
            PxList out = new PxList();
            long lim = Math.min(b, a + 200000L);
            for (long i = a; i <= lim; i++) out.add(Long.valueOf(i));
            return out;
        }
        if (expr instanceof PxAst.ListExpr) {
            PxList l = new PxList();
            for (PxAst.Expr el : ((PxAst.ListExpr) expr).elements) l.add(evalExpr(el, sc, env));
            return l;
        }
        if (expr instanceof PxAst.MapExpr) {
            PxMap m = new PxMap();
            for (PxAst.MapEntry en : ((PxAst.MapExpr) expr).entries) {
                m.put(toStr(evalExpr(en.key, sc, env)), evalExpr(en.value, sc, env));
            }
            return m;
        }
        if (expr instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) expr;
            Object obj = evalExpr(m.object, sc, env);
            if (obj instanceof ModuleEnv) {
                ModuleEnv targetMod = (ModuleEnv) obj;
                if (!targetMod.unit.sharedNames.contains(m.property)) {
                    throw new RuntimeException("'" + targetMod.unit.fileName + "." + m.property + "' private hai ('share' lagao)");
                }
                return targetMod.scope.vars.get(m.property);
            }
            if (obj instanceof PxInstance) return ((PxInstance) obj).fields.get(m.property);
            if (obj instanceof PxLibManager.JavaClassHandle) {
                return ((PxLibManager.JavaClassHandle) obj).getStaticField(m.property);
            }
            if (obj instanceof PxList) {
                PxList l = (PxList) obj;
                if ("len".equals(m.property) || "size".equals(m.property) || "lambai".equals(m.property) || "ginti".equals(m.property)) return Long.valueOf(l.size());
                if ("empty".equals(m.property) || "khali".equals(m.property)) return Boolean.valueOf(l.isEmpty());
                if ("first".equals(m.property) || "pehla".equals(m.property)) return l.isEmpty() ? null : l.get(0);
                if ("last".equals(m.property) || "aakhiri".equals(m.property)) return l.isEmpty() ? null : l.get(l.size() - 1);
            }
            if (obj instanceof PxMap) {
                PxMap mp = (PxMap) obj;
                if (mp.containsKey(m.property)) return mp.get(m.property);
                if ("len".equals(m.property) || "size".equals(m.property) || "lambai".equals(m.property) || "ginti".equals(m.property)) return Long.valueOf(mp.size());
                if ("empty".equals(m.property) || "khali".equals(m.property)) return Boolean.valueOf(mp.isEmpty());
                return null;
            }
            if (obj instanceof PxBytes && ("len".equals(m.property) || "lambai".equals(m.property))) return Long.valueOf(((PxBytes) obj).len());
            if (obj instanceof String) {
                String st = (String) obj;
                if ("len".equals(m.property) || "size".equals(m.property) || "lambai".equals(m.property)) return Long.valueOf(st.length());
                if ("empty".equals(m.property) || "khali".equals(m.property)) return Boolean.valueOf(st.isEmpty());
            }
            if (obj != null) return PxCoreModules.javaGetField(obj, m.property);
            return null;
        }
        if (expr instanceof PxAst.IndexExpr) {
            PxAst.IndexExpr ix = (PxAst.IndexExpr) expr;
            Object obj = evalExpr(ix.object, sc, env);
            if (ix.index instanceof PxAst.RangeExpr) {
                PxAst.RangeExpr re = (PxAst.RangeExpr) ix.index;
                long stVal = toLong(evalExpr(re.start, sc, env));
                long enVal = toLong(evalExpr(re.end, sc, env));
                if (obj instanceof PxList) {
                    PxList l = (PxList) obj; int sz = l.size();
                    int st = (int) stVal;
                    int en = enVal == Long.MAX_VALUE ? sz : (int) enVal;
                    if (st < 0) st += sz; if (en < 0) en += sz;
                    st = Math.max(0, Math.min(sz, st)); en = Math.max(st, Math.min(sz, en));
                    PxList out = new PxList(Math.max(0, en - st));
                    for (int i = st; i < en; i++) out.add(l.get(i));
                    return out;
                }
                if (obj instanceof String) {
                    String s = (String) obj; int sz = s.length();
                    int st = (int) stVal;
                    int en = enVal == Long.MAX_VALUE ? sz : (int) enVal;
                    if (st < 0) st += sz; if (en < 0) en += sz;
                    st = Math.max(0, Math.min(sz, st)); en = Math.max(st, Math.min(sz, en));
                    return s.substring(st, en);
                }
                return null;
            }
            Object k = evalExpr(ix.index, sc, env);
            if (obj instanceof PxList) {
                PxList l = (PxList) obj; int i = (int) toLong(k);
                if (i < 0) i += l.size();
                return (i >= 0 && i < l.size()) ? l.get(i) : null;
            }
            if (obj instanceof PxMap) return ((PxMap) obj).get(toStr(k));
            if (obj instanceof PxBytes) return Long.valueOf(((PxBytes) obj).get(toLong(k)));
            if (obj instanceof String) {
                String s = (String) obj; int i = (int) toLong(k);
                if (i < 0) i += s.length();
                return (i >= 0 && i < s.length()) ? String.valueOf(s.charAt(i)) : "";
            }
            return null;
        }
        if (expr instanceof PxAst.CallExpr) return evalCall((PxAst.CallExpr) expr, sc, env);
        return null;
    }

    private Object evalCall(PxAst.CallExpr call, Scope sc, ModuleEnv env) {
        if (call.callee instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) call.callee;
            if (m.object instanceof PxAst.IdentExpr) {
                String objName = ((PxAst.IdentExpr) m.object).name;
                if (!hasVar(sc, objName)) {
                    Object modRes = modules != null ? modules.dispatch(objName, m.property, evalPositional(call.args, sc, env)) : NOT_HANDLED;
                    if (modRes != NOT_HANDLED) return modRes;
                }
            }
            Object target = evalExpr(m.object, sc, env);
            if (target == null) {
                if (m.nullSafe) return null;
                if (m.object instanceof PxAst.IdentExpr) {
                    String objName = ((PxAst.IdentExpr) m.object).name;
                    if (!hasVar(sc, objName)) {
                        throw new PxRuntimeException("'" + objName + "' define nahi hai (method '" + m.property + "' call nahi ho sakta)", call.span);
                    }
                }
                return null;
            }
            if (target instanceof PxLibManager.JavaClassHandle) {
                return ((PxLibManager.JavaClassHandle) target).callStatic(m.property, evalPositional(call.args, sc, env));
            }
            if (target instanceof PxSuperRef) {
                PxSuperRef sr = (PxSuperRef) target;
                PxClass owner = sr.superClass.findMethodOwner(m.property);
                PxAst.FunctionDecl method = owner != null ? owner.methods.get(m.property) : null;
                if (method == null) throw new RuntimeException("Super method '" + m.property + "' nahi mila");
                return invokeInstanceMethod(sr.instance, owner, method, call.args, sc, env);
            }
            if (target instanceof ModuleEnv) {
                ModuleEnv dep = (ModuleEnv) target;
                if (!dep.unit.sharedNames.contains(m.property)) {
                    throw new RuntimeException("Module member '" + m.property + "' public nahi hai");
                }
                PxClass cls = dep.classes.get(m.property);
                if (cls != null) return instantiateClass(cls, call.args, sc, env);
                PxAst.FunctionDecl fn = dep.functions.get(m.property);
                if (fn == null) throw new RuntimeException("Module function '" + m.property + "' nahi mila");
                return invokeFunction(fn, call.args, sc, env, dep.scope, dep);
            }
            if (target instanceof PxInstance) {
                PxInstance inst = (PxInstance) target;
                if ("toMap".equals(m.property)) {
                    PxMap out = new PxMap();
                    out.putAll(inst.fields);
                    return out;
                }
                PxClass owner = inst.pxClass.findMethodOwner(m.property);
                if (owner != null) {
                    return invokeInstanceMethod(inst, owner, owner.methods.get(m.property), call.args, sc, env);
                }
                Object fv = inst.fields.get(m.property);
                if (fv instanceof PxCallable) {
                    return ((PxCallable) fv).call(evalPositional(call.args, sc, env));
                }
                throw new RuntimeException("Method '" + m.property + "' class '" + inst.pxClass.decl.name + "' mein nahi mila");
            }
            List<Object> posArgs = evalPositional(call.args, sc, env);
            if (target instanceof PxList) {
                Object hof = callListHof((PxList) target, m.property, posArgs);
                if (hof != NOT_HANDLED) return hof;
                Object r = callListMethod((PxList) target, m.property, posArgs);
                if (isMutatingListMethod(m.property)) notifyCollectionMutated(target);
                return r;
            }
            if (target instanceof PxMap) {
                Object mv = ((PxMap) target).get(m.property);
                if (mv instanceof PxCallable) return ((PxCallable) mv).call(posArgs);
                Object r = callMapMethod((PxMap) target, m.property, posArgs);
                if ("set".equals(m.property) || "remove".equals(m.property) || "clear".equals(m.property)
                || "rakho".equals(m.property) || "hatao".equals(m.property) || "saaf".equals(m.property)) {
                    notifyCollectionMutated(target);
                }
                return r;
            }
            if (target instanceof PxBytes) return callBytesMethod((PxBytes) target, m.property, posArgs);
            if (target instanceof PxTask) {
                PxTask tk = (PxTask) target;
                if ("wait".equals(m.property) || "result".equals(m.property) || "get".equals(m.property)) return tk.join();
                if ("done".equals(m.property)) return Boolean.valueOf(tk.future.isDone());
                return null;
            }
            if (target instanceof String) {
                List<Object> sa = new ArrayList<Object>(posArgs.size() + 1);
                sa.add(target); sa.addAll(posArgs);
                Object sr = callBuiltin(m.property, sa);
                if (sr != NOT_HANDLED) return sr;
            }
            return PxCoreModules.javaInvokeMethod(target, m.property, posArgs.toArray(new Object[0]));
        }

        if (call.callee instanceof PxAst.IdentExpr) {
            String fnName = ((PxAst.IdentExpr) call.callee).name;
            List<Object> posArgs = evalPositional(call.args, sc, env);
            if ("print".equals(fnName) || "show".equals(fnName) || "dikhao".equals(fnName) || "likho".equals(fnName) || "bolo".equals(fnName) || "bol".equals(fnName)) {
                StringBuilder msb = new StringBuilder();
                for (int pi = 0; pi < posArgs.size(); pi++) {
                    if (pi > 0) msb.append(' ');
                    msb.append(toStr(posArgs.get(pi)));
                }
                String msg = msb.toString();
                if (host != null) host.onPrint(msg);
                return null;
            }
            if ("input".equals(fnName) || "pucho".equals(fnName)) {
                String prompt = posArgs.isEmpty() ? "" : toStr(posArgs.get(0));
                String def = posArgs.size() >= 2 ? toStr(posArgs.get(1)) : "";
                if (modules != null) {
                    List<Object> da = new ArrayList<Object>(3);
                    da.add(prompt.isEmpty() ? "Input" : prompt);
                    da.add(prompt);
                    da.add(def);
                    Object r = modules.dispatch("dialog", "prompt", da);
                    if (r != null && r != NOT_HANDLED) return r;
                }
                try {
                    if (!prompt.isEmpty() && host != null) host.onPrint(prompt);
                    java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(System.in, "UTF-8"));
                    String line = br.readLine();
                    return line != null ? line : def;
                } catch (Throwable ignored) {
                    return def;
                }
            }
            if (("go".equals(fnName) || "jao".equals(fnName)) && !posArgs.isEmpty()) {
                if (host != null) host.onNavigate(toStr(posArgs.get(0)), posArgs.size() >= 2 ? posArgs.get(1) : null);
                return null;
            }
            if (("async".equals(fnName) || "saath".equals(fnName)) && !posArgs.isEmpty()) {
                final Object firstArg = posArgs.get(0);
                final Object payload = posArgs.size() >= 2 ? posArgs.get(1) : null;
                final PxTask task = new PxTask();
                asyncPool.execute(new Runnable() {
                    @Override public void run() {
                        try {
                            List<Object> a = new ArrayList<Object>();
                            if (payload != null) a.add(payload);
                            Object res = (firstArg instanceof PxCallable) ? ((PxCallable) firstArg).call(a)
                                    : invokeByName(toStr(firstArg), a, sc);
                            task.future.complete(res);
                        } catch (Throwable t) {
                            task.future.completeExceptionally(t);
                            if (host != null && !stopped) {
                                String em = (t.getMessage() != null && !t.getMessage().isEmpty())
                                ? t.getMessage() : t.getClass().getSimpleName();
                                host.onPrint("Error: " + em);
                            }
                        }
                    }
                });
                return task;
            }
            if (("await".equals(fnName) || "intezaar".equals(fnName)) && !posArgs.isEmpty()) {
                Object arg0 = posArgs.get(0);
                if (arg0 instanceof PxTask) return ((PxTask) arg0).join();
                if (arg0 instanceof PxList) {
                    PxList l = (PxList) arg0, out = new PxList(l.size());
                    for (int i = 0; i < l.size(); i++) {
                        Object it = l.get(i);
                        out.add(it instanceof PxTask ? ((PxTask) it).join() : it);
                    }
                    return out;
                }
                return arg0;
            }
            if (("parallel".equals(fnName) || "ek_saath".equals(fnName)) && !posArgs.isEmpty()) {
                Object tasks = posArgs.get(0);
                if (tasks instanceof PxList) {
                    for (int i = 0; i < ((PxList) tasks).size(); i++) {
                        final Object task = ((PxList) tasks).get(i);
                        asyncPool.execute(new Runnable() {
                            @Override public void run() {
                                try {
                                    if (task instanceof PxCallable) ((PxCallable) task).call(Collections.<Object>emptyList());
                                    else invokeByName(toStr(task), Collections.<Object>emptyList(), sc);
                                } catch (Throwable t) {
                                    if (host != null && !stopped) host.onPrint("Parallel Error: " + t.getMessage());
                                }
                            }
                        });
                    }
                }
                return Boolean.TRUE;
            }
            if ("sleep".equals(fnName) || "ruko".equals(fnName)) {
                try { Thread.sleep(Math.min(60000L, Math.max(0L, posArgs.isEmpty() ? 100L : toLong(posArgs.get(0))))); } catch (InterruptedException ignored) {}
                return null;
            }
            if (("eval".equals(fnName) || "chalao".equals(fnName)) && !posArgs.isEmpty()) {
                return evalDynamicPx(toStr(posArgs.get(0)), sc, env);
            }
            Object std = callBuiltin(fnName, posArgs);
            if (std != NOT_HANDLED) return std;
            if (hasVar(sc, fnName)) {
                Object v = readVar(sc, fnName);
                if (v instanceof PxCallable) return ((PxCallable) v).call(posArgs);
            }
            PxClass cls = resolveClassByName(fnName, env != null ? env : entryEnv);
            if (cls != null) return instantiateClass(cls, call.args, sc, env);
            PxAst.FunctionDecl fn = (env != null && env.functions.containsKey(fnName))
            ? env.functions.get(fnName)
            : (entryEnv != null ? entryEnv.functions.get(fnName) : null);
            if (fn == null) throw new RuntimeException("Function '" + fnName + "' nahi mila");
            return invokeFunction(fn, call.args, sc, env, env != null ? env.scope : entryScope(), env);
        }
        Object calleeVal = evalExpr(call.callee, sc, env);
        if (calleeVal instanceof PxCallable) {
            return ((PxCallable) calleeVal).call(evalPositional(call.args, sc, env));
        }
        return null;
    }

    private Object callListHof(PxList list, String m, List<Object> a) {
        Object res = PxVmBuiltins.callListHof(list, m, a);
        if (res != NOT_HANDLED && "sortBy".equals(m)) notifyCollectionMutated(list);
        return res;
    }

    private Object invokeFuncPositional(PxAst.FunctionDecl fn, List<Object> posArgs, Scope defParentSc, ModuleEnv env) {
        if ("main".equals(fn.name)) mainExecuted = true;
        Scope fnSc = new Scope(defParentSc, false);
        for (int i = 0; i < fn.params.size(); i++) {
            PxAst.Param p = fn.params.get(i);
            Object v = (posArgs != null && i < posArgs.size()) ? posArgs.get(i)
            : (p.defaultValue != null ? evalExpr(p.defaultValue, fnSc, env) : Long.valueOf(0L));
            fnSc.vars.put(p.name, v);
        }
        try { execBlock(fn.body, fnSc, env); } catch (ReturnSig r) { return r.value; }
        return null;
    }

    public Object invokeByName(String fnName, List<Object> posArgs, Scope callerScope) {
        PxAst.FunctionDecl fn = (entryEnv != null) ? entryEnv.functions.get(fnName) : null;
        if (fn == null) return null;
        if ("main".equals(fn.name)) mainExecuted = true;
        Scope fnSc = new Scope(callerScope != null ? callerScope : entryScope(), false);
        for (int i = 0; i < fn.params.size(); i++) {
            PxAst.Param p = fn.params.get(i);
            Object v = (posArgs != null && i < posArgs.size()) ? posArgs.get(i)
            : (p.defaultValue != null ? evalExpr(p.defaultValue, fnSc, entryEnv) : Long.valueOf(0L));
            fnSc.vars.put(p.name, v);
        }
        try { execBlock(fn.body, fnSc, entryEnv); } catch (ReturnSig r) { return r.value; }
        return null;
    }

    private Object instantiateClass(PxClass cls, List<PxAst.CallArg> callArgs, Scope callerSc, ModuleEnv callerEnv) {
        PxInstance inst = new PxInstance(cls);
        List<PxClass> chain = new ArrayList<PxClass>();
        for (PxClass c = cls; c != null; c = c.parent) chain.add(0, c);
        List<PxAst.FieldDecl> allFields = new ArrayList<PxAst.FieldDecl>();
        for (int i = 0; i < chain.size(); i++) {
            PxClass c = chain.get(i);
            for (PxAst.FieldDecl f : c.decl.fields) {
                Object dv = f.defaultValue != null ? evalExpr(f.defaultValue, c.env.scope, c.env) : null;
                inst.fields.put(f.name, dv);
                allFields.add(f);
            }
        }
        PxAst.FunctionDecl init = cls.findMethod("init");
        if (init != null) {
            invokeInstanceMethod(inst, init, callArgs, callerSc, callerEnv);
        } else if (!callArgs.isEmpty()) {
            int posIdx = 0;
            for (PxAst.CallArg ca : callArgs) {
                Object v = evalExpr(ca.value, callerSc, callerEnv);
                if (ca.name != null) {
                    inst.fields.put(ca.name, v);
                } else if (posIdx < allFields.size()) {
                    inst.fields.put(allFields.get(posIdx).name, v);
                    posIdx++;
                }
            }
        }
        return inst;
    }

    private Object invokeInstanceMethod(PxInstance inst, PxAst.FunctionDecl method, List<PxAst.CallArg> callArgs, Scope callerSc, ModuleEnv callerEnv) {
        return invokeInstanceMethod(inst, inst.pxClass.findMethodOwner(method.name), method, callArgs, callerSc, callerEnv);
    }

    private Object invokeInstanceMethod(PxInstance inst, PxClass owner, PxAst.FunctionDecl method, List<PxAst.CallArg> callArgs, Scope callerSc, ModuleEnv callerEnv) {
        ModuleEnv defEnv = (owner != null && owner.env != null) ? owner.env : (inst.pxClass.env != null ? inst.pxClass.env : entryEnv);
        Scope fnSc = new Scope(defEnv != null ? defEnv.scope : entryScope(), false);
        fnSc.vars.put("this", inst);
        if (owner != null) fnSc.vars.put("__owner__", owner);
        Map<String, Object> named = new HashMap<String, Object>();
        List<Object> pos = new ArrayList<Object>();
        for (PxAst.CallArg ca : callArgs) {
            Object v = evalExpr(ca.value, callerSc, callerEnv);
            if (ca.name != null) named.put(ca.name, v); else pos.add(v);
        }
        for (int i = 0; i < method.params.size(); i++) {
            PxAst.Param p = method.params.get(i);
            Object val = named.containsKey(p.name) ? named.get(p.name)
            : (i < pos.size() ? pos.get(i) : (p.defaultValue != null ? evalExpr(p.defaultValue, fnSc, defEnv) : Long.valueOf(0L)));
            fnSc.vars.put(p.name, val);
        }
        try { execBlock(method.body, fnSc, defEnv); } catch (ReturnSig r) { return r.value; }
        return null;
    }

    private Object invokeFunction(PxAst.FunctionDecl fn, List<PxAst.CallArg> callArgs, Scope callerSc, ModuleEnv callerEnv, Scope defParentSc, ModuleEnv defEnv) {
        Scope fnSc = new Scope(defParentSc, false);
        if ("main".equals(fn.name)) mainExecuted = true;
        Map<String, Object> named = new HashMap<String, Object>();
        List<Object> pos = new ArrayList<Object>();
        for (PxAst.CallArg ca : callArgs) {
            Object v = evalExpr(ca.value, callerSc, callerEnv);
            if (ca.name != null) named.put(ca.name, v); else pos.add(v);
        }
        for (int i = 0; i < fn.params.size(); i++) {
            PxAst.Param p = fn.params.get(i);
            Object val = named.containsKey(p.name) ? named.get(p.name)
            : (i < pos.size() ? pos.get(i) : (p.defaultValue != null ? evalExpr(p.defaultValue, fnSc, defEnv) : Long.valueOf(0L)));
            fnSc.vars.put(p.name, val);
        }
        try { execBlock(fn.body, fnSc, defEnv); } catch (ReturnSig r) { return r.value; }
        return null;
    }

    private List<Object> evalPositional(List<PxAst.CallArg> args, Scope sc, ModuleEnv env) {
        List<Object> out = new ArrayList<Object>(args.size());
        for (PxAst.CallArg a : args) out.add(evalExpr(a.value, sc, env));
        return out;
    }

    public List<Object> toIterable(Object col) {
        List<Object> items = new ArrayList<Object>();
        if (col instanceof PxList) items.addAll((PxList) col);
        else if (col instanceof PxMap) items.addAll(((PxMap) col).keySet());
        else if (col instanceof PxBytes) {
            PxBytes b = (PxBytes) col;
            for (int i = 0; i < b.data.length; i++) items.add(Long.valueOf(b.get(i)));
        } else if (col instanceof String) {
            String s = (String) col;
            for (int i = 0; i < s.length(); i++) items.add(String.valueOf(s.charAt(i)));
        }
        return items;
    }

    private boolean isMutatingListMethod(String m) {
        return "add".equals(m) || "push".equals(m) || "insert".equals(m) || "set".equals(m) || "remove".equals(m)
        || "removeAt".equals(m) || "pop".equals(m) || "clear".equals(m)
        || "sort".equals(m) || "reverse".equals(m) || "jodo".equals(m)
        || "nikalo".equals(m) || "rakho".equals(m) || "hatao".equals(m)
        || "saaf".equals(m) || "kram".equals(m) || "ulto".equals(m);
    }

    private Object evalBinary(PxToken.Type op, Object l, Object r) {
        if (op == PxToken.Type.KW_IN) {
            if (r instanceof PxList) return Boolean.valueOf(((PxList) r).contains(l));
            if (r instanceof PxMap) return Boolean.valueOf(((PxMap) r).containsKey(toStr(l)));
            return Boolean.valueOf(toStr(r).contains(toStr(l)));
        }
        if (op == PxToken.Type.PLUS && l instanceof PxList && r instanceof PxList) {
            PxList out = new PxList(((PxList) l).size() + ((PxList) r).size());
            out.addAll((PxList) l); out.addAll((PxList) r);
            return out;
        }
        if (op == PxToken.Type.PLUS && (l instanceof String || r instanceof String)) return toStr(l) + toStr(r);
        if (op == PxToken.Type.STAR && ((l instanceof String && r instanceof Number) || (r instanceof String && l instanceof Number))) {
            String base = (l instanceof String) ? (String) l : (String) r;
            long cnt = Math.max(0L, Math.min(10000L, toLong((l instanceof String) ? r : l)));
            StringBuilder sb = new StringBuilder((int) Math.min(100000L, base.length() * cnt));
            for (long i = 0; i < cnt && sb.length() < 100000; i++) sb.append(base);
            return sb.toString();
        }
        if (op == PxToken.Type.STAR && ((l instanceof PxList && r instanceof Number) || (r instanceof PxList && l instanceof Number))) {
            PxList base = (l instanceof PxList) ? (PxList) l : (PxList) r;
            long cnt = Math.max(0L, Math.min(5000L, toLong((l instanceof PxList) ? r : l)));
            PxList out = new PxList();
            for (long i = 0; i < cnt && out.size() < 50000; i++) out.addAll(base);
            return out;
        }
        if (op == PxToken.Type.EQ) return Boolean.valueOf(valuesEqual(l, r));
        if (op == PxToken.Type.NEQ) return Boolean.valueOf(!valuesEqual(l, r));
        if (l instanceof Double || r instanceof Double) {
            double a = toDouble(l), b = toDouble(r);
            switch (op) {
            case PLUS: return Double.valueOf(a + b); case MINUS: return Double.valueOf(a - b);
            case STAR: return Double.valueOf(a * b); case SLASH: return Double.valueOf(b == 0.0 ? 0.0 : a / b);
            case PERCENT: return Double.valueOf(b == 0.0 ? 0.0 : a % b);
            case LT: return Boolean.valueOf(a < b); case LTE: return Boolean.valueOf(a <= b);
            case GT: return Boolean.valueOf(a > b); default: return Boolean.valueOf(a >= b);
            }
        }
        long a = toLong(l), b = toLong(r);
        switch (op) {
        case PLUS: return Long.valueOf(a + b); case MINUS: return Long.valueOf(a - b);
        case STAR: return Long.valueOf(a * b); case SLASH: return Long.valueOf(b == 0L ? 0L : a / b);
        case PERCENT: return Long.valueOf(b == 0L ? 0L : a % b);
        case BIT_AND: return Long.valueOf(a & b); case BIT_OR: return Long.valueOf(a | b);
        case BIT_XOR: return Long.valueOf(a ^ b); case SHL: return Long.valueOf(a << b); case SHR: return Long.valueOf(a >> b);
        case LT: return Boolean.valueOf(a < b); case LTE: return Boolean.valueOf(a <= b);
        case GT: return Boolean.valueOf(a > b); default: return Boolean.valueOf(a >= b);
        }
    }

    private boolean valuesEqual(Object a, Object b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a instanceof Number && b instanceof Number) return ((Number) a).doubleValue() == ((Number) b).doubleValue();
        return a.equals(b);
    }

    private Object evalDynamicPx(String code, Scope sc, ModuleEnv env) {
        if (code == null || code.trim().isEmpty()) return null;
        List<PxToken> toks = new PxLexer("<eval>", code).tokenize();
        PxAst.Program prog = new PxParser(toks).parseProgram();
        ModuleEnv targetEnv = env != null ? env : entryEnv;
        if (targetEnv != null) {
            for (PxAst.FunctionDecl f : prog.functions) targetEnv.functions.put(f.name, f);
            for (PxAst.ClassDecl c : prog.classes) {
                PxClass par = c.superClass != null ? resolveClassByName(c.superClass, targetEnv) : null;
                targetEnv.classes.put(c.name, new PxClass(c, targetEnv, par));
            }
        }
        Object last = null;
        try {
            List<PxAst.Stmt> stmts = prog.topLevelStmts;
            for (int i = 0; i < stmts.size() && !stopped; i++) {
                PxAst.Stmt st = stmts.get(i);
                if (i == stmts.size() - 1 && st instanceof PxAst.ExprStmt) {
                    last = evalExpr(((PxAst.ExprStmt) st).expr, sc, targetEnv);
                } else {
                    execStmt(st, sc, targetEnv);
                }
            }
        } catch (ReturnSig r) {
            return r.value;
        }
        return last;
    }

    public Object evalSnippet(String code, Scope sc) {
        return evalDynamicPx(code, sc != null ? sc : entryScope(), entryEnv);
    }

    public void shutdown() {
        stopped = true;
        asyncPool.shutdownNow();
    }

    public static RunResult runConsole(Context ctx, String source, File baseDir, final OutputListener listener) {
        long t0 = System.currentTimeMillis();
        final StringBuilder out = new StringBuilder();
        PxAnalyzer.Result res = PxAnalyzer.analyze(source, baseDir, "main.px");
        if (res.hasErrors() || res.program == null) {
            String err = res.formatReport();
            if (listener != null) listener.onError(err);
            return new RunResult(false, "", err, System.currentTimeMillis() - t0);
        }
        final PxVm[] vmRef = new PxVm[1];
        final PxCoreModules mods = new PxCoreModules(ctx, null, null, new PxCoreModules.CallbackInvoker() {
            @Override public void invoke(String fnName, Object arg) {
                PxVm v = vmRef[0];
                if (v == null || v.stopped) return;
                List<Object> a = new ArrayList<Object>();
                if (arg != null) a.add(arg);
                try { v.invokeByName(fnName, a, v.entryScope()); }
                catch (Throwable t) {
                    if (listener != null) listener.onError(t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName());
                }
            }
        });
        mods.setProjectDir(baseDir);
        mods.configurePermissions(res.allPermissions, res.deniedPermissions, res.strictMode);
        final PxVm vm = new PxVm(ctx, res, mods, new HostBridge() {
            @Override public void onPrint(String msg) {
                out.append(msg).append('\n');
                if (listener != null) listener.onPrint(msg);
            }
            @Override public void onNavigate(String screenName, Object payload) {}
        });
        vmRef[0] = vm;
        mods.setSyncInvoker(new PxCoreModules.SyncInvoker() {
            @Override public Object call(String fnName, Object arg) {
                List<Object> a = new ArrayList<Object>();
                if (arg != null) a.add(arg);
                return vm.invokeByName(fnName, a, vm.entryScope());
            }
        });
        try {
            vm.initModules();
            if (!vm.mainExecuted && vm.entryEnv != null && vm.entryEnv.functions.containsKey("main")) {
                vm.invokeByName("main", new ArrayList<Object>(), vm.entryScope());
            }
            return new RunResult(true, out.toString(), "", System.currentTimeMillis() - t0);
        } catch (Throwable t) {
            String msg = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            if (listener != null) listener.onError(msg);
            return new RunResult(false, out.toString(), msg, System.currentTimeMillis() - t0);
        } finally {
            vm.shutdown();
            mods.shutdown();
        }
    }
}