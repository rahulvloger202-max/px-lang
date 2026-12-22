package com.primx.px;
import android.content.Context;
import java.io.File;
import java.lang.reflect.*;
import java.util.*;
public final class PxCoreUiBridge {
    private static final Object NO_MATCH = new Object();
    public PxCoreUiBridge(Context ctx) {}
    public static boolean loadExternalDex(Context ctx, File f) { return false; }
    public static Object javaCreate(String clsName, Object[] args) {
        try {
            Class<?> c = Class.forName(clsName);
            for (Constructor<?> ct : c.getConstructors()) {
                Object[] cv = coerce(ct.getParameterTypes(), args);
                if (cv != null) { ct.setAccessible(true); return ct.newInstance(cv); }
            }
        } catch (Throwable ignored) {}
        return null;
    }
    public static Object javaCallStatic(String clsName, String mName, Object[] args) {
        try { return invokeDir(Class.forName(clsName), null, mName, args); } catch (Throwable t) { return null; }
    }
    public static Object javaInvokeMethod(Object target, String mName, Object[] args) {
        if (target == null) return null;
        try { return invokeDir(target.getClass(), target, mName, args); } catch (Throwable t) { return null; }
    }
    private static Object invokeDir(Class<?> c, Object tgt, String mName, Object[] args) throws Exception {
        for (Method m : c.getMethods()) {
            if (!m.getName().equals(mName)) continue;
            Object[] cv = coerce(m.getParameterTypes(), args);
            if (cv != null) {
                m.setAccessible(true);
                Object r = m.invoke(tgt, cv);
                if (r instanceof Integer || r instanceof Short || r instanceof Byte) return Long.valueOf(((Number) r).longValue());
                if (r instanceof Float) return Double.valueOf(((Float) r).doubleValue());
                return r;
            }
        }
        return null;
    }
    public static Object javaStaticField(String clsName, String fName) {
        try { Field f = Class.forName(clsName).getField(fName); return f.get(null); } catch (Throwable t) { return null; }
    }
    public static Object javaGetField(Object target, String fName) {
        if (target == null) return null;
        try { Field f = target.getClass().getField(fName); return f.get(target); } catch (Throwable t) { return null; }
    }
    public static boolean javaSetField(Object target, String fName, Object val) {
        if (target == null) return false;
        try { Field f = target.getClass().getField(fName); Object cv = coerceOne(f.getType(), val); if (cv == NO_MATCH) return false; f.set(target, cv); return true; } catch (Throwable t) { return false; }
    }
    private static Object[] coerce(Class<?>[] pt, Object[] a) {
        if (a == null) a = new Object[0];
        if (pt.length != a.length) return null;
        Object[] out = new Object[pt.length];
        for (int i = 0; i < pt.length; i++) { Object v = coerceOne(pt[i], a[i]); if (v == NO_MATCH) return null; out[i] = v; }
        return out;
    }
    private static Object coerceOne(Class<?> t, Object v) {
        if (v == null) return t.isPrimitive() ? NO_MATCH : null;
        if (t.isInstance(v)) return v;
        if (t == String.class) return PxVm.toStr(v);
        if ((t == int.class || t == Integer.class) && v instanceof Number) return Integer.valueOf(((Number) v).intValue());
        if ((t == long.class || t == Long.class) && v instanceof Number) return Long.valueOf(((Number) v).longValue());
        if ((t == double.class || t == Double.class) && v instanceof Number) return Double.valueOf(((Number) v).doubleValue());
        if ((t == float.class || t == Float.class) && v instanceof Number) return Float.valueOf(((Number) v).floatValue());
        if ((t == boolean.class || t == Boolean.class) && v instanceof Boolean) return v;
        return NO_MATCH;
    }
}
