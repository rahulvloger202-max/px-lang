package com.primx.px.bytecode;

import com.primx.px.*;
import com.primx.px.runtime.*;

import android.content.Context;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PxBytecodeVm {

    private static final Object UNSET = new Object();
    private static BufferedReader STDIN_READER = null;

    public static final class Scope {
        public final Scope parent;
        public final Map<String, Object> vars = Collections.synchronizedMap(new LinkedHashMap<String, Object>());

        public Scope(Scope parent) {
            this.parent = parent;
        }

        public boolean has(String name) {
            for (Scope c = this; c != null; c = c.parent) {
                if (c.vars.containsKey(name)) return true;
            }
            return false;
        }

        public Object get(String name) {
            for (Scope c = this; c != null; c = c.parent) {
                if (c.vars.containsKey(name)) return c.vars.get(name);
            }
            return null;
        }

        public void set(String name, Object val) {
            for (Scope c = this; c != null; c = c.parent) {
                if (c.vars.containsKey(name)) {
                    c.vars.put(name, val);
                    return;
                }
            }
            vars.put(name, val);
        }

        public void def(String name, Object val) {
            vars.put(name, val);
        }
    }

    public static final class BcObj {
        public final String className;
        public final PxVm.PxMap fields = new PxVm.PxMap();

        public BcObj(String className) {
            this.className = className == null ? "" : className;
        }

        @Override
        public String toString() {
            return className + fields.toString();
        }
    }

    private static final class BcThrown extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final Object value;

        BcThrown(Object value) {
            super(PxVm.toStr(value));
            this.value = value;
        }

        @Override
        public synchronized Throwable fillInStackTrace() {
            return this;
        }
    }

    private final PxBytecode.Module mod;
    private final PxCoreModules modules;
    private final PxVm.HostBridge host;
    private final ExecutorService asyncPool = Executors.newCachedThreadPool();
    private final Scope rootScope = new Scope(null);
    private final Map<String, Integer> fnByName = new HashMap<String, Integer>();
    private final Map<String, Integer> classByName = new HashMap<String, Integer>();
    private final Map<String, Map<String, Integer>> classMethods = new HashMap<String, Map<String, Integer>>();
    private volatile boolean stopped = false;
    private volatile boolean mainRan = false;

    public PxBytecodeVm(PxBytecode.Module mod, PxCoreModules modules, PxVm.HostBridge host) {
        this.mod = mod;
        this.modules = modules;
        this.host = host;
        indexModule();
    }

    private void indexModule() {
        for (Map.Entry<String, String> ji : mod.javaImports.entrySet()) {
            rootScope.def(ji.getKey(), new PxLibManager.JavaClassHandle(ji.getValue()));
        }
        for (int i = 0; i < mod.functions.size(); i++) {
            PxBytecode.FnDef f = mod.functions.get(i);
            if (f.ownerClass.isEmpty() && !f.name.startsWith("__lam_")) {
                fnByName.put(f.name, Integer.valueOf(i));
            }
        }
        for (int i = 0; i < mod.classes.size(); i++) {
            PxBytecode.ClassDef c = mod.classes.get(i);
            classByName.put(c.name, Integer.valueOf(i));
            Map<String, Integer> mMap = new LinkedHashMap<String, Integer>();
            for (int k = 0; k < c.methodFnIds.length; k++) {
                int fid = c.methodFnIds[k];
                if (fid >= 0 && fid < mod.functions.size()) {
                    mMap.put(mod.functions.get(fid).name, Integer.valueOf(fid));
                }
            }
            classMethods.put(c.name, mMap);
        }
    }

    public Scope getRootScope() {
        return rootScope;
    }

    public void runTopLevel() {
        execChunk(mod.topLevel, rootScope, null, "");
        if (!mainRan && fnByName.containsKey("main")) {
            invokeFn(fnByName.get("main").intValue(), Collections.<Object>emptyList(), rootScope, null, "");
        }
    }

    public Object invokeByName(String fnName, List<Object> args) {
        Integer fid = fnByName.get(fnName);
        if (fid == null) return null;
        return invokeFn(fid.intValue(), args, rootScope, null, "");
    }

    public void shutdown() {
        stopped = true;
        asyncPool.shutdownNow();
    }

    private Object invokeFn(int fnId, List<Object> args, Scope parentScope, BcObj thisObj, String ownerClass) {
        PxBytecode.FnDef fn = mod.functions.get(fnId);
        if ("main".equals(fn.name) && fn.ownerClass.isEmpty()) mainRan = true;
        Scope fnSc = new Scope(parentScope != null ? parentScope : rootScope);
        if (thisObj != null) fnSc.def("this", thisObj);
        if (ownerClass != null && !ownerClass.isEmpty()) fnSc.def("__owner__", ownerClass);
        for (int i = 0; i < fn.params.length; i++) {
            Object v = (args != null && i < args.size()) ? args.get(i) : UNSET;
            fnSc.def(fn.params[i], v);
        }
        return execChunk(fn.code, fnSc, thisObj, ownerClass);
    }

    private Object execChunk(PxBytecode.Chunk c, Scope sc, BcObj thisObj, String ownerClass) {
        Object[] stack = new Object[64];
        int sp = 0;
        int[] tryIps = new int[16];
        int[] trySps = new int[16];
        int tryTop = 0;
        int ip = 0;
        int guard = 0;

        while (ip < c.size && !stopped) {
            if (++guard > 200000000) throw new RuntimeException("PXB execution step limit exceeded");
            int op = c.ops[ip];
            int a1 = c.a1[ip];
            int a2 = c.a2[ip];
            int a3 = c.a3[ip];
            int line = c.lines[ip];
            ip++;

            try {
                if (sp + 8 >= stack.length) {
                    Object[] grown = new Object[stack.length * 2];
                    System.arraycopy(stack, 0, grown, 0, sp);
                    stack = grown;
                }

                switch (op) {
                case PxBytecode.OP_NOP:
                    break;
                case PxBytecode.OP_PUSH_CONST:
                    stack[sp++] = mod.constants.get(a1);
                    break;
                case PxBytecode.OP_PUSH_UNSET:
                    stack[sp++] = UNSET;
                    break;
                case PxBytecode.OP_POP:
                    if (sp > 0) stack[--sp] = null;
                    break;
                case PxBytecode.OP_DUP:
                    stack[sp] = stack[sp - 1];
                    sp++;
                    break;
                case PxBytecode.OP_LOAD_VAR: {
                    String name = String.valueOf(mod.constants.get(a1));
                    stack[sp++] = loadVar(sc, name);
                    break;
                }
                case PxBytecode.OP_STORE_VAR: {
                    String name = String.valueOf(mod.constants.get(a1));
                    Object v = stack[--sp];
                    sc.set(name, v);
                    break;
                }
                case PxBytecode.OP_DEF_LOCAL: {
                    String name = String.valueOf(mod.constants.get(a1));
                    Object v = stack[--sp];
                    sc.def(name, v);
                    break;
                }
                case PxBytecode.OP_LOAD_THIS:
                    stack[sp++] = thisObj != null ? thisObj : sc.get("this");
                    break;
                case PxBytecode.OP_LOAD_SUPER:
                    stack[sp++] = ownerClass;
                    break;
                case PxBytecode.OP_JMP:
                    ip = a1;
                    break;
                case PxBytecode.OP_JMP_FALSE: {
                    Object cond = stack[--sp];
                    if (!PxVm.toBool(cond)) ip = a1;
                    break;
                }
                case PxBytecode.OP_JMP_TRUE: {
                    Object cond = stack[--sp];
                    if (PxVm.toBool(cond)) ip = a1;
                    break;
                }
                case PxBytecode.OP_JMP_NOT_NULL: {
                    if (stack[sp - 1] != null) ip = a1;
                    break;
                }
                case PxBytecode.OP_JMP_NOT_UNSET: {
                    Object v = stack[--sp];
                    if (v != UNSET) ip = a1;
                    break;
                }
                case PxBytecode.OP_NEG: {
                    Object r = stack[--sp];
                    stack[sp++] = (r instanceof Double) ? (Object) Double.valueOf(-((Double) r).doubleValue()) : Long.valueOf(-PxVm.toLong(r));
                    break;
                }
                case PxBytecode.OP_NOT:
                    stack[sp - 1] = Boolean.valueOf(!PxVm.toBool(stack[sp - 1]));
                    break;
                case PxBytecode.OP_BIT_NOT:
                    stack[sp - 1] = Long.valueOf(~PxVm.toLong(stack[sp - 1]));
                    break;
                case PxBytecode.OP_ADD:
                case PxBytecode.OP_SUB:
                case PxBytecode.OP_MUL:
                case PxBytecode.OP_DIV:
                case PxBytecode.OP_MOD:
                case PxBytecode.OP_BIT_AND:
                case PxBytecode.OP_BIT_OR:
                case PxBytecode.OP_BIT_XOR:
                case PxBytecode.OP_SHL:
                case PxBytecode.OP_SHR:
                case PxBytecode.OP_EQ:
                case PxBytecode.OP_NEQ:
                case PxBytecode.OP_LT:
                case PxBytecode.OP_LTE:
                case PxBytecode.OP_GT:
                case PxBytecode.OP_GTE:
                case PxBytecode.OP_IN: {
                    Object r = stack[--sp];
                    Object l = stack[--sp];
                    stack[sp++] = evalBin(op, l, r);
                    break;
                }
                case PxBytecode.OP_MAKE_LIST: {
                    PxVm.PxList list = new PxVm.PxList(a1);
                    int base = sp - a1;
                    for (int i = 0; i < a1; i++) list.add(stack[base + i]);
                    sp = base;
                    stack[sp++] = list;
                    break;
                }
                case PxBytecode.OP_MAKE_MAP: {
                    PxVm.PxMap map = new PxVm.PxMap();
                    int base = sp - (a1 * 2);
                    for (int i = 0; i < a1; i++) {
                        map.put(PxVm.toStr(stack[base + i * 2]), stack[base + i * 2 + 1]);
                    }
                    sp = base;
                    stack[sp++] = map;
                    break;
                }
                case PxBytecode.OP_MAKE_RANGE: {
                    long en = PxVm.toLong(stack[--sp]);
                    long st = PxVm.toLong(stack[--sp]);
                    PxVm.PxList out = new PxVm.PxList();
                    long lim = Math.min(en, st + 200000L);
                    for (long i = st; i <= lim; i++) out.add(Long.valueOf(i));
                    stack[sp++] = out;
                    break;
                }
                case PxBytecode.OP_TO_ITER: {
                    stack[sp - 1] = toIterable(stack[sp - 1]);
                    break;
                }
                case PxBytecode.OP_ITER_LEN: {
                    Object it = stack[--sp];
                    int sz = (it instanceof List) ? ((List<?>) it).size() : 0;
                    stack[sp++] = Long.valueOf(sz);
                    break;
                }
                case PxBytecode.OP_GET_IDX: {
                    Object key = stack[--sp];
                    Object obj = stack[--sp];
                    stack[sp++] = getIndex(obj, key);
                    break;
                }
                case PxBytecode.OP_SET_IDX: {
                    Object val = stack[--sp];
                    Object key = stack[--sp];
                    Object obj = stack[--sp];
                    setIndex(obj, key, val);
                    break;
                }
                case PxBytecode.OP_SLICE: {
                    long en = PxVm.toLong(stack[--sp]);
                    long st = PxVm.toLong(stack[--sp]);
                    Object obj = stack[--sp];
                    stack[sp++] = sliceRange(obj, st, en);
                    break;
                }
                case PxBytecode.OP_GET_PROP:
                case PxBytecode.OP_GET_PROP_SAFE: {
                    String prop = String.valueOf(mod.constants.get(a1));
                    Object obj = stack[--sp];
                    stack[sp++] = getProp(obj, prop);
                    break;
                }
                case PxBytecode.OP_SET_PROP: {
                    String prop = String.valueOf(mod.constants.get(a1));
                    Object val = stack[--sp];
                    Object obj = stack[--sp];
                    setProp(obj, prop, val);
                    break;
                }
                case PxBytecode.OP_MAKE_CLOSURE: {
                    final int lamId = a1;
                    final Scope capScope = sc;
                    final BcObj capThis = thisObj;
                    final String capOwner = ownerClass;
                    stack[sp++] = new PxVm.PxCallable() {
                        @Override public Object call(List<Object> cArgs) {
                            return invokeFn(lamId, cArgs, capScope, capThis, capOwner);
                        }
                    };
                    break;
                }
                case PxBytecode.OP_EXEC_IF_FN: {
                    Object top = stack[sp - 1];
                    if (top instanceof PxVm.PxCallable) {
                        stack[sp - 1] = ((PxVm.PxCallable) top).call(Collections.<Object>emptyList());
                    }
                    break;
                }
                case PxBytecode.OP_CALL: {
                    List<Object> args = popArgs(stack, sp, a1);
                    sp -= a1;
                    Object callee = stack[--sp];
                    stack[sp++] = (callee instanceof PxVm.PxCallable) ? ((PxVm.PxCallable) callee).call(args) : null;
                    break;
                }
                case PxBytecode.OP_CALL_NAME: {
                    String fnName = String.valueOf(mod.constants.get(a1));
                    List<Object> args = popArgs(stack, sp, a2);
                    sp -= a2;
                    stack[sp++] = callByName(fnName, args, sc);
                    break;
                }
                case PxBytecode.OP_CALL_MOD: {
                    String modName = String.valueOf(mod.constants.get(a1));
                    String meth = String.valueOf(mod.constants.get(a2));
                    List<Object> args = popArgs(stack, sp, a3);
                    sp -= a3;
                    Object r = modules != null ? modules.dispatch(modName, meth, args) : PxVm.NOT_HANDLED;
                    stack[sp++] = (r == PxVm.NOT_HANDLED) ? null : r;
                    break;
                }
                case PxBytecode.OP_CALL_METHOD: {
                    String meth = String.valueOf(mod.constants.get(a1));
                    List<Object> args = popArgs(stack, sp, a2);
                    sp -= a2;
                    Object target = stack[--sp];
                    stack[sp++] = callMethod(target, meth, args);
                    break;
                }
                case PxBytecode.OP_NEW_OBJ: {
                    List<Object> args = popArgs(stack, sp, a2);
                    sp -= a2;
                    stack[sp++] = instantiateClass(a1, args);
                    break;
                }
                case PxBytecode.OP_CALL_SUPER: {
                    String meth = String.valueOf(mod.constants.get(a1));
                    List<Object> args = popArgs(stack, sp, a2);
                    sp -= a2;
                    stack[sp++] = callSuperMethod(thisObj, ownerClass, meth, args);
                    break;
                }
                case PxBytecode.OP_TRY_PUSH: {
                    if (tryTop >= tryIps.length) {
                        int nCap = tryIps.length * 2;
                        int[] ni = new int[nCap];
                        int[] ns = new int[nCap];
                        System.arraycopy(tryIps, 0, ni, 0, tryTop);
                        System.arraycopy(trySps, 0, ns, 0, tryTop);
                        tryIps = ni;
                        trySps = ns;
                    }
                    tryIps[tryTop] = a1;
                    trySps[tryTop] = sp;
                    tryTop++;
                    break;
                }
                case PxBytecode.OP_TRY_POP:
                    if (tryTop > 0) tryTop--;
                    break;
                case PxBytecode.OP_THROW:
                    throw new BcThrown(stack[--sp]);
                case PxBytecode.OP_RET:
                    return sp > 0 ? stack[--sp] : null;
                case PxBytecode.OP_HALT:
                    return sp > 0 ? stack[--sp] : null;
                default:
                    throw new RuntimeException("Unknown PXB opcode: " + op);
                }
            } catch (Throwable err) {
                if (tryTop > 0) {
                    tryTop--;
                    ip = tryIps[tryTop];
                    sp = trySps[tryTop];
                    stack[sp++] = unwrapCatchValue(err, line);
                } else {
                    if (err instanceof RuntimeException) throw (RuntimeException) err;
                    throw new RuntimeException("Line " + line + ": " + err.getMessage(), err);
                }
            }
        }
        return null;
    }

    private Object unwrapCatchValue(Throwable err, int line) {
        if (err instanceof BcThrown) return ((BcThrown) err).value;
        PxVm.PxMap m = new PxVm.PxMap();
        m.put("message", (err.getMessage() != null && !err.getMessage().isEmpty()) ? err.getMessage() : err.getClass().getSimpleName());
        m.put("type", err.getClass().getSimpleName());
        m.put("line", Long.valueOf(line));
        return m;
    }

    private List<Object> popArgs(Object[] stack, int sp, int count) {
        if (count <= 0) return Collections.emptyList();
        List<Object> args = new ArrayList<Object>(count);
        int base = sp - count;
        for (int i = 0; i < count; i++) args.add(stack[base + i]);
        return args;
    }

    private Object loadVar(Scope sc, String name) {
        if (sc.has(name)) return sc.get(name);
        final Integer fid = fnByName.get(name);
        if (fid != null) {
            return new PxVm.PxCallable() {
                @Override public Object call(List<Object> args) {
                    return invokeFn(fid.intValue(), args, rootScope, null, "");
                }
            };
        }
        return null;
    }

    private Object callByName(String fn, List<Object> args, final Scope sc) {
        if ("print".equals(fn) || "show".equals(fn) || "dikhao".equals(fn) || "likho".equals(fn) || "bolo".equals(fn) || "bol".equals(fn)) {
            StringBuilder msb = new StringBuilder();
            for (int pi = 0; pi < args.size(); pi++) {
                if (pi > 0) msb.append(' ');
                msb.append(PxVm.toStr(args.get(pi)));
            }
            String msg = msb.toString();
            if (host != null) host.onPrint(msg);
            else System.out.println(msg);
            return null;
        }
        if ("input".equals(fn) || "pucho".equals(fn)) {
            String prompt = args.isEmpty() ? "" : PxVm.toStr(args.get(0));
            String def = args.size() >= 2 ? PxVm.toStr(args.get(1)) : "";
            if (modules != null) {
                List<Object> da = new ArrayList<Object>(3);
                da.add(prompt.isEmpty() ? "Input" : prompt);
                da.add(prompt);
                da.add(def);
                Object r = modules.dispatch("dialog", "prompt", da);
                if (r != null && r != PxVm.NOT_HANDLED) return r;
            }
            try {
                if (!prompt.isEmpty()) { System.out.print(prompt); System.out.flush(); }
                BufferedReader br = new BufferedReader(new InputStreamReader(System.in, "UTF-8"));
                String ln = br.readLine();
                return ln != null ? ln : def;
            } catch (Throwable t) {
                return def;
            }
        }
        if (("go".equals(fn) || "jao".equals(fn)) && !args.isEmpty()) {
            if (host != null) host.onNavigate(PxVm.toStr(args.get(0)), args.size() >= 2 ? args.get(1) : null);
            return null;
        }
        if (("async".equals(fn) || "saath".equals(fn)) && !args.isEmpty()) {
            final Object target = args.get(0);
            final Object pay = args.size() >= 2 ? args.get(1) : null;
            final PxVm.PxTask task = new PxVm.PxTask();
            asyncPool.execute(new Runnable() {
                @Override public void run() {
                    try {
                        List<Object> ca = new ArrayList<Object>();
                        if (pay != null) ca.add(pay);
                        Object res = (target instanceof PxVm.PxCallable)
                                ? ((PxVm.PxCallable) target).call(ca)
                                : invokeByName(PxVm.toStr(target), ca);
                        task.future.complete(res);
                    } catch (Throwable t) {
                        task.future.completeExceptionally(t);
                    }
                }
            });
            return task;
        }
        if (("await".equals(fn) || "intezaar".equals(fn)) && !args.isEmpty()) {
            Object a0 = args.get(0);
            if (a0 instanceof PxVm.PxTask) return ((PxVm.PxTask) a0).join();
            if (a0 instanceof List) {
                List<?> src = (List<?>) a0;
                PxVm.PxList out = new PxVm.PxList(src.size());
                for (int i = 0; i < src.size(); i++) {
                    Object it = src.get(i);
                    out.add(it instanceof PxVm.PxTask ? ((PxVm.PxTask) it).join() : it);
                }
                return out;
            }
            return a0;
        }
        if (("parallel".equals(fn) || "ek_saath".equals(fn)) && !args.isEmpty() && args.get(0) instanceof List) {
            List<?> tasks = (List<?>) args.get(0);
            for (int i = 0; i < tasks.size(); i++) {
                final Object tk = tasks.get(i);
                asyncPool.execute(new Runnable() {
                    @Override public void run() {
                        try {
                            if (tk instanceof PxVm.PxCallable) ((PxVm.PxCallable) tk).call(Collections.<Object>emptyList());
                            else invokeByName(PxVm.toStr(tk), Collections.<Object>emptyList());
                        } catch (Throwable ignored) {}
                    }
                });
            }
            return Boolean.TRUE;
        }
        if ("sleep".equals(fn) || "ruko".equals(fn)) {
            try { Thread.sleep(Math.min(60000L, Math.max(0L, args.isEmpty() ? 100L : PxVm.toLong(args.get(0))))); }
            catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
            return null;
        }
        if ("isInstance".equals(fn) && args.size() >= 2) {
            return Boolean.valueOf(args.get(0) instanceof BcObj && isSubclass(((BcObj) args.get(0)).className, PxVm.toStr(args.get(1))));
        }
        if (("type".equals(fn) || "prakar".equals(fn)) && !args.isEmpty() && args.get(0) instanceof BcObj) {
            return ((BcObj) args.get(0)).className;
        }
        Object std = PxVmBuiltins.callBuiltin(fn, args);
        if (std != PxVm.NOT_HANDLED) return std;
        if (sc.has(fn)) {
            Object v = sc.get(fn);
            if (v instanceof PxVm.PxCallable) return ((PxVm.PxCallable) v).call(args);
        }
        Integer fid = fnByName.get(fn);
        if (fid != null) return invokeFn(fid.intValue(), args, rootScope, null, "");
        throw new RuntimeException("Function '" + fn + "' nahi mila");
    }

    private BcObj instantiateClass(int classId, List<Object> args) {
        PxBytecode.ClassDef cls = mod.classes.get(classId);
        BcObj obj = new BcObj(cls.name);
        List<PxBytecode.ClassDef> chain = classChain(cls.name);
        List<String> allFields = new ArrayList<String>();
        for (int i = 0; i < chain.size(); i++) {
            PxBytecode.ClassDef c = chain.get(i);
            execChunk(c.fieldInit, new Scope(rootScope), obj, c.name);
            for (int f = 0; f < c.fields.length; f++) allFields.add(c.fields[f]);
        }
        MethodHit initHit = findMethod(cls.name, "init");
        if (initHit != null) {
            invokeFn(initHit.fnId, args, rootScope, obj, initHit.ownerClass);
        } else {
            for (int i = 0; i < args.size() && i < allFields.size(); i++) {
                if (args.get(i) != UNSET) obj.fields.put(allFields.get(i), args.get(i));
            }
        }
        return obj;
    }

    private static final class MethodHit {
        final String ownerClass;
        final int fnId;
        MethodHit(String ownerClass, int fnId) { this.ownerClass = ownerClass; this.fnId = fnId; }
    }

    private List<PxBytecode.ClassDef> classChain(String className) {
        List<PxBytecode.ClassDef> out = new ArrayList<PxBytecode.ClassDef>();
        Set<String> seen = new HashSet<String>();
        String cur = className;
        while (cur != null && !cur.isEmpty() && seen.add(cur)) {
            Integer id = classByName.get(cur);
            if (id == null) break;
            PxBytecode.ClassDef cd = mod.classes.get(id.intValue());
            out.add(0, cd);
            cur = cd.superClass;
        }
        return out;
    }

    private boolean isSubclass(String sub, String sup) {
        List<PxBytecode.ClassDef> ch = classChain(sub);
        for (int i = 0; i < ch.size(); i++) {
            if (ch.get(i).name.equals(sup)) return true;
        }
        return false;
    }

    private MethodHit findMethod(String startClass, String methodName) {
        Set<String> seen = new HashSet<String>();
        String cur = startClass;
        while (cur != null && !cur.isEmpty() && seen.add(cur)) {
            Map<String, Integer> mm = classMethods.get(cur);
            if (mm != null && mm.containsKey(methodName)) {
                return new MethodHit(cur, mm.get(methodName).intValue());
            }
            Integer id = classByName.get(cur);
            cur = id != null ? mod.classes.get(id.intValue()).superClass : null;
        }
        return null;
    }

    private Object callSuperMethod(BcObj thisObj, String ownerClass, String meth, List<Object> args) {
        if (thisObj == null || ownerClass == null || ownerClass.isEmpty()) return null;
        Integer oid = classByName.get(ownerClass);
        if (oid == null) return null;
        String parentName = mod.classes.get(oid.intValue()).superClass;
        MethodHit hit = findMethod(parentName, meth);
        if (hit == null) throw new RuntimeException("Super method '" + meth + "' nahi mila");
        return invokeFn(hit.fnId, args, rootScope, thisObj, hit.ownerClass);
    }

    private Object callMethod(Object target, String meth, List<Object> args) {
        if (target == null) return null;
        if (target instanceof PxLibManager.JavaClassHandle) {
            return ((PxLibManager.JavaClassHandle) target).callStatic(meth, args);
        }
        if (target instanceof BcObj) {
            BcObj obj = (BcObj) target;
            if ("toMap".equals(meth)) {
                PxVm.PxMap out = new PxVm.PxMap();
                out.putAll(obj.fields);
                return out;
            }
            MethodHit hit = findMethod(obj.className, meth);
            if (hit != null) return invokeFn(hit.fnId, args, rootScope, obj, hit.ownerClass);
            Object fv = obj.fields.get(meth);
            if (fv instanceof PxVm.PxCallable) return ((PxVm.PxCallable) fv).call(args);
            throw new RuntimeException("Method '" + meth + "' class '" + obj.className + "' mein nahi mila");
        }
        if (target instanceof PxVm.PxList) {
            Object hof = PxVmBuiltins.callListHof((PxVm.PxList) target, meth, args);
            if (hof != PxVm.NOT_HANDLED) return hof;
            return PxVmBuiltins.callListMethod((PxVm.PxList) target, meth, args);
        }
        if (target instanceof PxVm.PxMap) {
            Object mv = ((PxVm.PxMap) target).get(meth);
            if (mv instanceof PxVm.PxCallable) return ((PxVm.PxCallable) mv).call(args);
            return PxVmBuiltins.callMapMethod((PxVm.PxMap) target, meth, args);
        }
        if (target instanceof PxVm.PxBytes) return PxVmBuiltins.callBytesMethod((PxVm.PxBytes) target, meth, args);
        if (target instanceof PxVm.PxTask) {
            PxVm.PxTask tk = (PxVm.PxTask) target;
            if ("wait".equals(meth) || "result".equals(meth) || "get".equals(meth)) return tk.join();
            if ("done".equals(meth)) return Boolean.valueOf(tk.future.isDone());
            return null;
        }
        if (target instanceof String) {
            List<Object> sa = new ArrayList<Object>(args.size() + 1);
            sa.add(target);
            sa.addAll(args);
            Object sr = PxVmBuiltins.callBuiltin(meth, sa);
            if (sr != PxVm.NOT_HANDLED) return sr;
        }
        return PxCoreModules.javaInvokeMethod(target, meth, args.toArray(new Object[0]));
    }

    private Object evalBin(int op, Object l, Object r) {
        if (op == PxBytecode.OP_IN) {
            if (r instanceof List) return Boolean.valueOf(((List<?>) r).contains(l));
            if (r instanceof Map) return Boolean.valueOf(((Map<?, ?>) r).containsKey(PxVm.toStr(l)));
            return Boolean.valueOf(PxVm.toStr(r).contains(PxVm.toStr(l)));
        }
        if (op == PxBytecode.OP_ADD && l instanceof PxVm.PxList && r instanceof PxVm.PxList) {
            PxVm.PxList out = new PxVm.PxList(((PxVm.PxList) l).size() + ((PxVm.PxList) r).size());
            out.addAll((PxVm.PxList) l);
            out.addAll((PxVm.PxList) r);
            return out;
        }
        if (op == PxBytecode.OP_ADD && (l instanceof String || r instanceof String)) return PxVm.toStr(l) + PxVm.toStr(r);
        if (op == PxBytecode.OP_MUL && ((l instanceof String && r instanceof Number) || (r instanceof String && l instanceof Number))) {
            String base = (l instanceof String) ? (String) l : (String) r;
            long cnt = Math.max(0L, Math.min(10000L, PxVm.toLong((l instanceof String) ? r : l)));
            StringBuilder sb = new StringBuilder();
            for (long i = 0; i < cnt && sb.length() < 100000; i++) sb.append(base);
            return sb.toString();
        }
        if (op == PxBytecode.OP_EQ) return Boolean.valueOf(eq(l, r));
        if (op == PxBytecode.OP_NEQ) return Boolean.valueOf(!eq(l, r));
        if (l instanceof Double || r instanceof Double) {
            double a = PxVm.toDouble(l), b = PxVm.toDouble(r);
            switch (op) {
            case PxBytecode.OP_ADD: return Double.valueOf(a + b);
            case PxBytecode.OP_SUB: return Double.valueOf(a - b);
            case PxBytecode.OP_MUL: return Double.valueOf(a * b);
            case PxBytecode.OP_DIV: return Double.valueOf(b == 0.0 ? 0.0 : a / b);
            case PxBytecode.OP_MOD: return Double.valueOf(b == 0.0 ? 0.0 : a % b);
            case PxBytecode.OP_LT: return Boolean.valueOf(a < b);
            case PxBytecode.OP_LTE: return Boolean.valueOf(a <= b);
            case PxBytecode.OP_GT: return Boolean.valueOf(a > b);
            default: return Boolean.valueOf(a >= b);
            }
        }
        long a = PxVm.toLong(l), b = PxVm.toLong(r);
        switch (op) {
        case PxBytecode.OP_ADD: return Long.valueOf(a + b);
        case PxBytecode.OP_SUB: return Long.valueOf(a - b);
        case PxBytecode.OP_MUL: return Long.valueOf(a * b);
        case PxBytecode.OP_DIV: return Long.valueOf(b == 0L ? 0L : a / b);
        case PxBytecode.OP_MOD: return Long.valueOf(b == 0L ? 0L : a % b);
        case PxBytecode.OP_BIT_AND: return Long.valueOf(a & b);
        case PxBytecode.OP_BIT_OR: return Long.valueOf(a | b);
        case PxBytecode.OP_BIT_XOR: return Long.valueOf(a ^ b);
        case PxBytecode.OP_SHL: return Long.valueOf(a << b);
        case PxBytecode.OP_SHR: return Long.valueOf(a >> b);
        case PxBytecode.OP_LT: return Boolean.valueOf(a < b);
        case PxBytecode.OP_LTE: return Boolean.valueOf(a <= b);
        case PxBytecode.OP_GT: return Boolean.valueOf(a > b);
        default: return Boolean.valueOf(a >= b);
        }
    }

    private static boolean eq(Object a, Object b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a instanceof Number && b instanceof Number) return ((Number) a).doubleValue() == ((Number) b).doubleValue();
        return a.equals(b);
    }

    private static PxVm.PxList toIterable(Object col) {
        PxVm.PxList out = new PxVm.PxList();
        if (col instanceof List) out.addAll((List<?>) col);
        else if (col instanceof Map) out.addAll(((Map<?, ?>) col).keySet());
        else if (col instanceof PxVm.PxBytes) {
            PxVm.PxBytes b = (PxVm.PxBytes) col;
            for (int i = 0; i < b.data.length; i++) out.add(Long.valueOf(b.get(i)));
        } else if (col instanceof String) {
            String s = (String) col;
            for (int i = 0; i < s.length(); i++) out.add(String.valueOf(s.charAt(i)));
        }
        return out;
    }

    private static Object getIndex(Object obj, Object key) {
        if (obj instanceof List) {
            List<?> l = (List<?>) obj;
            int i = (int) PxVm.toLong(key);
            if (i < 0) i += l.size();
            return (i >= 0 && i < l.size()) ? l.get(i) : null;
        }
        if (obj instanceof Map) return ((Map<?, ?>) obj).get(PxVm.toStr(key));
        if (obj instanceof PxVm.PxBytes) return Long.valueOf(((PxVm.PxBytes) obj).get(PxVm.toLong(key)));
        if (obj instanceof String) {
            String s = (String) obj;
            int i = (int) PxVm.toLong(key);
            if (i < 0) i += s.length();
            return (i >= 0 && i < s.length()) ? String.valueOf(s.charAt(i)) : "";
        }
        return null;
    }

    private static void setIndex(Object obj, Object key, Object val) {
        if (obj instanceof PxVm.PxList) {
            PxVm.PxList l = (PxVm.PxList) obj;
            int i = (int) PxVm.toLong(key);
            if (i < 0) i += l.size();
            if (i >= 0 && i < l.size()) l.set(i, val);
            else if (i == l.size()) l.add(val);
        } else if (obj instanceof PxVm.PxMap) {
            ((PxVm.PxMap) obj).put(PxVm.toStr(key), val);
        } else if (obj instanceof PxVm.PxBytes) {
            ((PxVm.PxBytes) obj).set(PxVm.toLong(key), PxVm.toLong(val));
        }
    }

    private static Object sliceRange(Object obj, long stVal, long enVal) {
        if (obj instanceof List) {
            List<?> l = (List<?>) obj;
            int sz = l.size(), st = (int) stVal, en = enVal == Long.MAX_VALUE ? sz : (int) enVal;
            if (st < 0) st += sz;
            if (en < 0) en += sz;
            st = Math.max(0, Math.min(sz, st));
            en = Math.max(st, Math.min(sz, en));
            PxVm.PxList out = new PxVm.PxList(Math.max(0, en - st));
            for (int i = st; i < en; i++) out.add(l.get(i));
            return out;
        }
        if (obj instanceof String) {
            String s = (String) obj;
            int sz = s.length(), st = (int) stVal, en = enVal == Long.MAX_VALUE ? sz : (int) enVal;
            if (st < 0) st += sz;
            if (en < 0) en += sz;
            st = Math.max(0, Math.min(sz, st));
            en = Math.max(st, Math.min(sz, en));
            return s.substring(st, en);
        }
        return null;
    }

    private static Object getProp(Object obj, String prop) {
        if (obj instanceof PxLibManager.JavaClassHandle) {
            return ((PxLibManager.JavaClassHandle) obj).getStaticField(prop);
        }
        if (obj instanceof BcObj) return ((BcObj) obj).fields.get(prop);
        if (obj instanceof PxVm.PxList) {
            PxVm.PxList l = (PxVm.PxList) obj;
            if ("len".equals(prop) || "size".equals(prop) || "lambai".equals(prop) || "ginti".equals(prop)) return Long.valueOf(l.size());
            if ("empty".equals(prop) || "khali".equals(prop)) return Boolean.valueOf(l.isEmpty());
            if ("first".equals(prop) || "pehla".equals(prop)) return l.isEmpty() ? null : l.get(0);
            if ("last".equals(prop) || "aakhiri".equals(prop)) return l.isEmpty() ? null : l.get(l.size() - 1);
        }
        if (obj instanceof PxVm.PxMap) {
            PxVm.PxMap mp = (PxVm.PxMap) obj;
            if (mp.containsKey(prop)) return mp.get(prop);
            if ("len".equals(prop) || "size".equals(prop) || "lambai".equals(prop) || "ginti".equals(prop)) return Long.valueOf(mp.size());
            if ("empty".equals(prop) || "khali".equals(prop)) return Boolean.valueOf(mp.isEmpty());
            return null;
        }
        if (obj instanceof PxVm.PxBytes && ("len".equals(prop) || "lambai".equals(prop))) return Long.valueOf(((PxVm.PxBytes) obj).len());
        if (obj instanceof String) {
            String st = (String) obj;
            if ("len".equals(prop) || "size".equals(prop) || "lambai".equals(prop)) return Long.valueOf(st.length());
            if ("empty".equals(prop) || "khali".equals(prop)) return Boolean.valueOf(st.isEmpty());
        }
        if (obj != null) return PxCoreModules.javaGetField(obj, prop);
        return null;
    }

    private static void setProp(Object obj, String prop, Object val) {
        if (obj instanceof BcObj) ((BcObj) obj).fields.put(prop, val);
        else if (obj instanceof PxVm.PxMap) ((PxVm.PxMap) obj).put(prop, val);
        else if (obj != null) PxCoreModules.javaSetField(obj, prop, val);
    }

    public static PxVm.RunResult runBytes(Context ctx, byte[] pxbBytes, File baseDir, final PxVm.OutputListener listener) {
        long t0 = System.currentTimeMillis();
        final StringBuilder out = new StringBuilder();
        PxBytecodeVm vm = null;
        PxCoreModules mods = null;
        try {
            PxBytecode.Module m = PxBytecode.Module.fromBytes(pxbBytes);
            PxLibManager.loadRuntimeLibs(ctx, baseDir, null);
            final PxBytecodeVm[] ref = new PxBytecodeVm[1];
            mods = new PxCoreModules(ctx, null, null, new PxCoreModules.CallbackInvoker() {
                @Override public void invoke(String fnName, Object arg) {
                    if (ref[0] == null || ref[0].stopped) return;
                    List<Object> a = new ArrayList<Object>();
                    if (arg != null) a.add(arg);
                    ref[0].invokeByName(fnName, a);
                }
            });
            mods.setProjectDir(baseDir);
            mods.configurePermissions(m.permissions, m.deniedPermissions, m.strictMode);
            vm = new PxBytecodeVm(m, mods, new PxVm.HostBridge() {
                @Override public void onPrint(String msg) {
                    out.append(msg).append('\n');
                    if (listener != null) listener.onPrint(msg);
                }
                @Override public void onNavigate(String screenName, Object payload) {}
            });
            ref[0] = vm;
            final PxBytecodeVm fVm = vm;
            mods.setSyncInvoker(new PxCoreModules.SyncInvoker() {
                @Override public Object call(String fnName, Object arg) {
                    List<Object> a = new ArrayList<Object>();
                    if (arg != null) a.add(arg);
                    return fVm.invokeByName(fnName, a);
                }
            });
            vm.runTopLevel();
            return new PxVm.RunResult(true, out.toString(), "", System.currentTimeMillis() - t0);
        } catch (Throwable t) {
            String msg = (t.getMessage() != null && !t.getMessage().isEmpty()) ? t.getMessage() : t.getClass().getSimpleName();
            if (listener != null) listener.onError(msg);
            return new PxVm.RunResult(false, out.toString(), msg, System.currentTimeMillis() - t0);
        } finally {
            if (vm != null) vm.shutdown();
            if (mods != null) mods.shutdown();
        }
    }

    public static void main(String[] args) throws Exception {
        if (args == null || args.length == 0) {
            System.out.println("Usage: PxBytecodeVm <file.pxb> [args...]");
            return;
        }
        File f = new File(args[0]);
        List<String> cli = new ArrayList<String>();
        for (int i = 1; i < args.length; i++) cli.add(args[i]);
        PxCoreModules.cliArgs = cli;
        FileInputStream fis = new FileInputStream(f);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) bos.write(buf, 0, n);
        } finally {
            fis.close();
        }
        PxVm.RunResult res = runBytes(null, bos.toByteArray(), f.getParentFile(), new PxVm.OutputListener() {
            @Override public void onPrint(String line) { System.out.println(line); }
            @Override public void onError(String err) { System.err.println("[ERROR] " + err); }
        });
        if (!res.ok) System.exit(1);
    }
}