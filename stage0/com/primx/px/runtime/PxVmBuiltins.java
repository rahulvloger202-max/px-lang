package com.primx.px.runtime;

import com.primx.px.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

public final class PxVmBuiltins {

    private static final Random RNG = new Random();

    private PxVmBuiltins() {
    }

    public static Object callBuiltin(String name, List<Object> a) {
        if ("ank".equals(name) || "int".equals(name)) name = "toNum";
        else if ("float".equals(name)) name = "toDec";
        else if ("str".equals(name)) name = "toText";
        else if ("bool".equals(name)) name = "toFlag";
        else if ("takat".equals(name)) name = "pow";
        else if ("dashamlav".equals(name)) name = "toDec";
        else if ("shabd".equals(name)) name = "toText";
        else if ("lambai".equals(name) || "ginti".equals(name)) name = "len";
        else if ("bada".equals(name)) name = "upper";
        else if ("chhota".equals(name)) name = "lower";
        else if ("saaf".equals(name)) name = "trim";
        else if ("shaamil".equals(name)) name = "contains";
        else if ("badlo".equals(name)) name = "replace";
        else if ("tukde".equals(name)) name = "split";
        else if ("kunji".equals(name)) name = "keys";
        else if ("maan".equals(name)) name = "values";
        else if ("seema".equals(name)) name = "range";
        else if ("prakar".equals(name)) name = "type";
        else if ("vargmool".equals(name)) name = "sqrt";
        else if ("andaza".equals(name)) name = "random";
        if ("toNum".equals(name)) return Long.valueOf(a.isEmpty() ? 0L : PxVm.toLong(a.get(0)));
        if ("toDec".equals(name)) return Double.valueOf(a.isEmpty() ? 0.0 : PxVm.toDouble(a.get(0)));
        if ("toText".equals(name)) return a.isEmpty() ? "" : PxVm.toStr(a.get(0));
        if ("toFlag".equals(name)) return Boolean.valueOf(!a.isEmpty() && PxVm.toBool(a.get(0)));
        if ("ord".equals(name)) {
            String s = a.isEmpty() ? "" : PxVm.toStr(a.get(0));
            return Long.valueOf(s.isEmpty() ? 0L : (long) s.charAt(0));
        }
        if ("chr".equals(name)) {
            int code = a.isEmpty() ? 0 : (int) PxVm.toLong(a.get(0));
            return String.valueOf((char) code);
        }
        if ("len".equals(name)) {
            if (a.isEmpty() || a.get(0) == null) return Long.valueOf(0L);
            Object v = a.get(0);
            if (v instanceof PxVm.PxList) return Long.valueOf(((PxVm.PxList) v).size());
            if (v instanceof PxVm.PxMap) return Long.valueOf(((PxVm.PxMap) v).size());
            if (v instanceof PxVm.PxBytes) return Long.valueOf(((PxVm.PxBytes) v).len());
            return Long.valueOf(PxVm.toStr(v).length());
        }
        if ("random".equals(name)) {
            long lo = a.size() >= 2 ? PxVm.toLong(a.get(0)) : 0L;
            long hi = a.size() >= 2 ? PxVm.toLong(a.get(1)) : (a.size() == 1 ? PxVm.toLong(a.get(0)) : 100L);
            long minV = Math.min(lo, hi), maxV = Math.max(lo, hi);
            long span = maxV - minV + 1L;
            return Long.valueOf(span <= 1L ? minV : (minV + (Math.abs(RNG.nextLong()) % span)));
        }
        if ("abs".equals(name)) {
            if (a.isEmpty()) return Long.valueOf(0L);
            return (a.get(0) instanceof Double) ? (Object) Double.valueOf(Math.abs(PxVm.toDouble(a.get(0)))) : Long.valueOf(Math.abs(PxVm.toLong(a.get(0))));
        }
        if ("sqrt".equals(name)) { double d = a.isEmpty() ? 0.0 : PxVm.toDouble(a.get(0)); return Double.valueOf(d < 0.0 ? 0.0 : Math.sqrt(d)); }
        if ("pow".equals(name)) return Double.valueOf(Math.pow(a.isEmpty() ? 0.0 : PxVm.toDouble(a.get(0)), a.size() >= 2 ? PxVm.toDouble(a.get(1)) : 1.0));
        if ("min".equals(name)) return Long.valueOf(Math.min(a.isEmpty() ? 0L : PxVm.toLong(a.get(0)), a.size() >= 2 ? PxVm.toLong(a.get(1)) : 0L));
        if ("max".equals(name)) return Long.valueOf(Math.max(a.isEmpty() ? 0L : PxVm.toLong(a.get(0)), a.size() >= 2 ? PxVm.toLong(a.get(1)) : 0L));
        if ("upper".equals(name)) return a.isEmpty() ? "" : PxVm.toStr(a.get(0)).toUpperCase(Locale.US);
        if ("lower".equals(name)) return a.isEmpty() ? "" : PxVm.toStr(a.get(0)).toLowerCase(Locale.US);
        if ("trim".equals(name)) return a.isEmpty() ? "" : PxVm.toStr(a.get(0)).trim();
        if ("startsWith".equals(name) && a.size() >= 2) return Boolean.valueOf(PxVm.toStr(a.get(0)).startsWith(PxVm.toStr(a.get(1))));
        if ("endsWith".equals(name) && a.size() >= 2) return Boolean.valueOf(PxVm.toStr(a.get(0)).endsWith(PxVm.toStr(a.get(1))));
        if ("indexOf".equals(name) && a.size() >= 2) return Long.valueOf(PxVm.toStr(a.get(0)).indexOf(PxVm.toStr(a.get(1))));
        if ("substr".equals(name) && a.size() >= 2) {
            String s = PxVm.toStr(a.get(0));
            int st = (int) Math.max(0L, Math.min((long) s.length(), PxVm.toLong(a.get(1))));
            int en = a.size() >= 3 ? (int) Math.max((long) st, Math.min((long) s.length(), PxVm.toLong(a.get(2)))) : s.length();
            return s.substring(st, en);
        }
        if ("round".equals(name)) return Long.valueOf(Math.round(a.isEmpty() ? 0.0 : PxVm.toDouble(a.get(0))));
        if ("floor".equals(name)) return Long.valueOf((long) Math.floor(a.isEmpty() ? 0.0 : PxVm.toDouble(a.get(0))));
        if ("ceil".equals(name)) return Long.valueOf((long) Math.ceil(a.isEmpty() ? 0.0 : PxVm.toDouble(a.get(0))));
        if ("sin".equals(name)) return Double.valueOf(Math.sin(a.isEmpty() ? 0.0 : PxVm.toDouble(a.get(0))));
        if ("cos".equals(name)) return Double.valueOf(Math.cos(a.isEmpty() ? 0.0 : PxVm.toDouble(a.get(0))));
        if ("tan".equals(name)) return Double.valueOf(Math.tan(a.isEmpty() ? 0.0 : PxVm.toDouble(a.get(0))));
        if ("atan2".equals(name)) return Double.valueOf(Math.atan2(a.isEmpty() ? 0.0 : PxVm.toDouble(a.get(0)), a.size() >= 2 ? PxVm.toDouble(a.get(1)) : 0.0));
        if ("log".equals(name)) return Double.valueOf(Math.log(Math.max(1e-12, a.isEmpty() ? 1.0 : PxVm.toDouble(a.get(0)))));
        if ("exp".equals(name)) return Double.valueOf(Math.exp(a.isEmpty() ? 0.0 : PxVm.toDouble(a.get(0))));
        if ("isInstance".equals(name) && a.size() >= 2) {
            return Boolean.valueOf(a.get(0) instanceof PxVm.PxInstance && ((PxVm.PxInstance) a.get(0)).pxClass.isSubclassOf(PxVm.toStr(a.get(1))));
        }
        if ("contains".equals(name) && a.size() >= 2) {
            if (a.get(0) instanceof PxVm.PxList) return Boolean.valueOf(((PxVm.PxList) a.get(0)).contains(a.get(1)));
            if (a.get(0) instanceof PxVm.PxMap) return Boolean.valueOf(((PxVm.PxMap) a.get(0)).containsKey(PxVm.toStr(a.get(1))));
            return Boolean.valueOf(PxVm.toStr(a.get(0)).contains(PxVm.toStr(a.get(1))));
        }
        if ("replace".equals(name) && a.size() >= 3) return PxVm.toStr(a.get(0)).replace(PxVm.toStr(a.get(1)), PxVm.toStr(a.get(2)));
        if ("split".equals(name) && !a.isEmpty()) {
            String s = PxVm.toStr(a.get(0)), sep = a.size() >= 2 ? PxVm.toStr(a.get(1)) : " ";
            PxVm.PxList out = new PxVm.PxList();
            if (sep.isEmpty()) { for (int i = 0; i < s.length(); i++) out.add(String.valueOf(s.charAt(i))); return out; }
            int st = 0, idx;
            while ((idx = s.indexOf(sep, st)) != -1) { out.add(s.substring(st, idx)); st = idx + sep.length(); }
            out.add(s.substring(st));
            return out;
        }
        if ("bytes".equals(name) && !a.isEmpty()) {
            Object v0 = a.get(0);
            if (v0 instanceof String) { try { return new PxVm.PxBytes(((String) v0).getBytes("UTF-8")); } catch (Throwable t) { return new PxVm.PxBytes(0); } }
            if (v0 instanceof List) {
                List<?> ls = (List<?>) v0;
                byte[] raw = new byte[ls.size()];
                for (int i = 0; i < ls.size(); i++) raw[i] = (byte) (PxVm.toLong(ls.get(i)) & 0xFFL);
                return new PxVm.PxBytes(raw);
            }
            return new PxVm.PxBytes((int) Math.min(1048576L, Math.max(0L, PxVm.toLong(v0))));
        }
        if ("keys".equals(name)) return (!a.isEmpty() && a.get(0) instanceof PxVm.PxMap) ? ((PxVm.PxMap) a.get(0)).keysList() : new PxVm.PxList();
        if ("values".equals(name)) return (!a.isEmpty() && a.get(0) instanceof PxVm.PxMap) ? ((PxVm.PxMap) a.get(0)).valuesList() : new PxVm.PxList();
        if ("range".equals(name) && !a.isEmpty()) {
            long st = a.size() >= 2 ? PxVm.toLong(a.get(0)) : 0L;
            long en = a.size() >= 2 ? PxVm.toLong(a.get(1)) : PxVm.toLong(a.get(0));
            PxVm.PxList out = new PxVm.PxList();
            for (long i = st; i < Math.min(en, st + 100000L); i++) out.add(Long.valueOf(i));
            return out;
        }
        if (("clone".equals(name) || "nakal".equals(name)) && !a.isEmpty()) {
            return deepCloneVal(a.get(0));
        }
        if (("merge".equals(name) || "milana".equals(name)) && a.size() >= 2) {
            if (a.get(0) instanceof PxVm.PxMap && a.get(1) instanceof PxVm.PxMap) {
                PxVm.PxMap out = new PxVm.PxMap();
                out.putAll((PxVm.PxMap) a.get(0));
                out.putAll((PxVm.PxMap) a.get(1));
                return out;
            }
            if (a.get(0) instanceof PxVm.PxList && a.get(1) instanceof PxVm.PxList) {
                PxVm.PxList out = new PxVm.PxList(((PxVm.PxList) a.get(0)).size() + ((PxVm.PxList) a.get(1)).size());
                out.addAll((PxVm.PxList) a.get(0));
                out.addAll((PxVm.PxList) a.get(1));
                return out;
            }
        }
        if (("unique".equals(name) || "anokha".equals(name)) && !a.isEmpty() && a.get(0) instanceof List) {
            PxVm.PxList out = new PxVm.PxList();
            LinkedHashSet<Object> seen = new LinkedHashSet<Object>((List<?>) a.get(0));
            out.addAll(seen);
            return out;
        }
        if (("flatten".equals(name) || "seedha".equals(name)) && !a.isEmpty() && a.get(0) instanceof List) {
            PxVm.PxList out = new PxVm.PxList();
            for (Object it : (List<?>) a.get(0)) {
                if (it instanceof List) out.addAll((List<?>) it);
                else out.add(it);
            }
            return out;
        }
        if ("type".equals(name)) {
            if (a.isEmpty() || a.get(0) == null) return "null";
            Object v = a.get(0);
            if (v instanceof Long || v instanceof Integer) return "num";
            if (v instanceof Double || v instanceof Float) return "dec";
            if (v instanceof Boolean) return "flag";
            if (v instanceof String) return "text";
            if (v instanceof PxVm.PxList) return "list";
            if (v instanceof PxVm.PxMap) return "map";
            if (v instanceof PxVm.PxBytes) return "bytes";
            if (v instanceof PxVm.PxInstance) return ((PxVm.PxInstance) v).pxClass.decl.name;
            if (v instanceof PxVm.PxCallable) return "fn";
            return v.getClass().getSimpleName();
        }
        return PxVm.NOT_HANDLED;
    }

    public static Object callListMethod(PxVm.PxList list, String m, List<Object> a) {
        if ("jodo".equals(m)) m = "add";
        else if ("nikalo".equals(m)) m = "pop";
        else if ("lo".equals(m)) m = "get";
        else if ("rakho".equals(m)) m = "set";
        else if ("hatao".equals(m)) m = "remove";
        else if ("saaf".equals(m)) m = "clear";
        else if ("lambai".equals(m)) m = "len";
        else if ("milao".equals(m)) m = "join";
        else if ("kram".equals(m)) m = "sort";
        else if ("ulto".equals(m)) m = "reverse";
        if ("add".equals(m) || "push".equals(m)) { if (!a.isEmpty()) list.add(a.get(0)); return Boolean.TRUE; }
        if ("insert".equals(m) && a.size() >= 2) {
            int i = Math.max(0, Math.min(list.size(), (int) PxVm.toLong(a.get(0))));
            list.add(i, a.get(1)); return Boolean.TRUE;
        }
        if ("indexOf".equals(m) && !a.isEmpty()) return Long.valueOf(list.indexOf(a.get(0)));
        if ("pop".equals(m)) return list.popLast();
        if ("get".equals(m)) return a.isEmpty() ? null : list.getAt(PxVm.toLong(a.get(0)));
        if ("set".equals(m) && a.size() >= 2) return Boolean.valueOf(list.setAt(PxVm.toLong(a.get(0)), a.get(1)));
        if ("removeAt".equals(m) && !a.isEmpty()) { int i = (int) PxVm.toLong(a.get(0)); return (i >= 0 && i < list.size()) ? list.remove(i) : null; }
        if ("remove".equals(m) && !a.isEmpty()) return Boolean.valueOf(list.remove(a.get(0)));
        if ("contains".equals(m) && !a.isEmpty()) return Boolean.valueOf(list.contains(a.get(0)));
        if ("clear".equals(m)) { list.clear(); return Boolean.TRUE; }
        if ("len".equals(m) || "size".equals(m)) return Long.valueOf(list.size());
        if ("slice".equals(m) && a.size() >= 2) return list.sliceRange(PxVm.toLong(a.get(0)), PxVm.toLong(a.get(1)));
        if ("join".equals(m)) return list.joinWith(a.isEmpty() ? ", " : PxVm.toStr(a.get(0)));
        if ("sort".equals(m)) {
            Collections.sort(list, new Comparator<Object>() {
                @Override public int compare(Object x, Object y) {
                    if (x instanceof Number && y instanceof Number) return Double.compare(((Number) x).doubleValue(), ((Number) y).doubleValue());
                    return PxVm.toStr(x).compareTo(PxVm.toStr(y));
                }
            });
            return list;
        }
        if ("reverse".equals(m)) { Collections.reverse(list); return list; }
        return null;
    }

    public static Object callMapMethod(PxVm.PxMap map, String m, List<Object> a) {
        if ("lo".equals(m)) m = "get";
        else if ("rakho".equals(m)) m = "set";
        else if ("hai".equals(m)) m = "has";
        else if ("hatao".equals(m)) m = "remove";
        else if ("kunji".equals(m)) m = "keys";
        else if ("maan".equals(m)) m = "values";
        else if ("lambai".equals(m)) m = "len";
        else if ("saaf".equals(m)) m = "clear";
        if ("get".equals(m) && !a.isEmpty()) return a.size() >= 2 ? map.getVal(a.get(0), a.get(1)) : map.getVal(a.get(0));
        if ("set".equals(m) && a.size() >= 2) { map.put(PxVm.toStr(a.get(0)), a.get(1)); return Boolean.TRUE; }
        if ("has".equals(m) && !a.isEmpty()) return Boolean.valueOf(map.hasKey(a.get(0)));
        if ("remove".equals(m) && !a.isEmpty()) return map.remove(PxVm.toStr(a.get(0)));
        if ("keys".equals(m)) return map.keysList();
        if ("values".equals(m)) return map.valuesList();
        if ("len".equals(m) || "size".equals(m)) return Long.valueOf(map.size());
        if ("clear".equals(m)) { map.clear(); return Boolean.TRUE; }
        return null;
    }

    public static Object callBytesMethod(PxVm.PxBytes b, String m, List<Object> a) {
        if ("len".equals(m)) return Long.valueOf(b.len());
        if ("get".equals(m) && !a.isEmpty()) return Long.valueOf(b.get(PxVm.toLong(a.get(0))));
        if ("set".equals(m) && a.size() >= 2) return Boolean.valueOf(b.set(PxVm.toLong(a.get(0)), PxVm.toLong(a.get(1))));
        if ("toText".equals(m)) return b.toText();
        if ("toHex".equals(m)) return b.toHex();
        return null;
    }

    public static Object callListHof(PxVm.PxList list, String m, List<Object> a) {
        if ("map".equals(m) && !a.isEmpty() && a.get(0) instanceof PxVm.PxCallable) {
            PxVm.PxCallable fn = (PxVm.PxCallable) a.get(0);
            PxVm.PxList out = new PxVm.PxList(list.size());
            for (int i = 0; i < list.size(); i++) out.add(fn.call(Arrays.asList(list.get(i), Long.valueOf(i))));
            return out;
        }
        if ("filter".equals(m) && !a.isEmpty() && a.get(0) instanceof PxVm.PxCallable) {
            PxVm.PxCallable fn = (PxVm.PxCallable) a.get(0);
            PxVm.PxList out = new PxVm.PxList();
            for (int i = 0; i < list.size(); i++) {
                Object item = list.get(i);
                if (PxVm.toBool(fn.call(Arrays.asList(item, Long.valueOf(i))))) out.add(item);
            }
            return out;
        }
        if ("reduce".equals(m) && !a.isEmpty()) {
            PxVm.PxCallable fn = (a.size() >= 2 && a.get(1) instanceof PxVm.PxCallable) ? (PxVm.PxCallable) a.get(1)
                    : (a.get(0) instanceof PxVm.PxCallable ? (PxVm.PxCallable) a.get(0) : null);
            if (fn == null) return null;
            int start = (a.size() >= 2) ? 0 : 1;
            Object acc = (a.size() >= 2) ? a.get(0) : (list.isEmpty() ? null : list.get(0));
            for (int i = start; i < list.size(); i++) acc = fn.call(Arrays.asList(acc, list.get(i), Long.valueOf(i)));
            return acc;
        }
        if ("find".equals(m) && !a.isEmpty() && a.get(0) instanceof PxVm.PxCallable) {
            PxVm.PxCallable fn = (PxVm.PxCallable) a.get(0);
            for (int i = 0; i < list.size(); i++) {
                Object item = list.get(i);
                if (PxVm.toBool(fn.call(Arrays.asList(item, Long.valueOf(i))))) return item;
            }
            return null;
        }
        if ("any".equals(m) && !a.isEmpty() && a.get(0) instanceof PxVm.PxCallable) {
            PxVm.PxCallable fn = (PxVm.PxCallable) a.get(0);
            for (int i = 0; i < list.size(); i++) if (PxVm.toBool(fn.call(Arrays.asList(list.get(i), Long.valueOf(i))))) return Boolean.TRUE;
            return Boolean.FALSE;
        }
        if ("all".equals(m) && !a.isEmpty() && a.get(0) instanceof PxVm.PxCallable) {
            PxVm.PxCallable fn = (PxVm.PxCallable) a.get(0);
            for (int i = 0; i < list.size(); i++) if (!PxVm.toBool(fn.call(Arrays.asList(list.get(i), Long.valueOf(i))))) return Boolean.FALSE;
            return Boolean.TRUE;
        }
        if ("forEach".equals(m) && !a.isEmpty() && a.get(0) instanceof PxVm.PxCallable) {
            PxVm.PxCallable fn = (PxVm.PxCallable) a.get(0);
            for (int i = 0; i < list.size(); i++) fn.call(Arrays.asList(list.get(i), Long.valueOf(i)));
            return null;
        }
        if ("sortBy".equals(m) && !a.isEmpty() && a.get(0) instanceof PxVm.PxCallable) {
            final PxVm.PxCallable fn = (PxVm.PxCallable) a.get(0);
            Collections.sort(list, new Comparator<Object>() {
                @Override public int compare(Object x, Object y) {
                    Object kx = fn.call(Collections.singletonList(x));
                    Object ky = fn.call(Collections.singletonList(y));
                    if (kx instanceof Number && ky instanceof Number) return Double.compare(((Number) kx).doubleValue(), ((Number) ky).doubleValue());
                    return PxVm.toStr(kx).compareTo(PxVm.toStr(ky));
                }
            });
            return list;
        }
        return PxVm.NOT_HANDLED;
    }

    public static Object deepCloneVal(Object v) {
        if (v instanceof PxVm.PxList) {
            PxVm.PxList src = (PxVm.PxList) v;
            PxVm.PxList out = new PxVm.PxList(src.size());
            for (int i = 0; i < src.size(); i++) out.add(deepCloneVal(src.get(i)));
            return out;
        }
        if (v instanceof PxVm.PxMap) {
            PxVm.PxMap src = (PxVm.PxMap) v;
            PxVm.PxMap out = new PxVm.PxMap();
            for (Map.Entry<String, Object> e : src.entrySet()) out.put(e.getKey(), deepCloneVal(e.getValue()));
            return out;
        }
        if (v instanceof PxVm.PxBytes) {
            byte[] raw = ((PxVm.PxBytes) v).data;
            return new PxVm.PxBytes(Arrays.copyOf(raw, raw.length));
        }
        return v;
    }
}