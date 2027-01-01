package com.primx.px.runtime;

import com.primx.px.*;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class PxFastDbEngine {

    private static final int MAGIC_DB = 0x50584442; // PXDB

    private static final class VecEntry {
        final String id;
        final String text;
        final float[] vec;
        VecEntry(String id, String text, float[] vec) {
            this.id = id;
            this.text = text;
            this.vec = vec;
        }
    }

    private final Map<String, String> kv = new LinkedHashMap<String, String>();
    private final Map<String, List<PxVm.PxMap>> tables = new LinkedHashMap<String, List<PxVm.PxMap>>();
    private final Map<String, Map<String, Map<String, List<Integer>>>> indexes = new LinkedHashMap<String, Map<String, Map<String, List<Integer>>>>();
    private final Map<String, List<VecEntry>> vecCols = new LinkedHashMap<String, List<VecEntry>>();
    private File dbFile = null;
    private boolean dirty = false;

    public boolean isHybridMethod(String m, int argCount) {
        if ("query".equals(m)) return argCount >= 2;
        return "open".equals(m) || "kholo".equals(m)
                || "save".equals(m) || "bachao".equals(m)
                || "insert".equals(m) || "daalo".equals(m)
                || "find".equals(m) || "dhundo".equals(m)
                || "findOne".equals(m) || "ekDhundo".equals(m)
                || "update".equals(m) || "badlo".equals(m)
                || "chhano".equals(m)
                || "index".equals(m) || "soochiBanao".equals(m)
                || "drop".equals(m) || "tableMitao".equals(m)
                || "stats".equals(m) || "jaankari".equals(m)
                || "count".equals(m) || "gino".equals(m)
                || "deleteWhere".equals(m) || "hatao".equals(m)
                || "tables".equals(m) || "soochi".equals(m)
                || "vecPut".equals(m) || "yaadRakho".equals(m)
                || "vecSearch".equals(m) || "yaadDhundo".equals(m)
                || "vecCount".equals(m) || "vecClear".equals(m);
    }

    public boolean isHybridMethod(String m) {
        return isHybridMethod(m, 2);
    }

    public synchronized Object dispatch(String rawM, List<Object> a, File projectDir) {
        String m = normMethod(rawM);
        if ("open".equals(m) && !a.isEmpty()) {
            File f = resolve(PxVm.toStr(a.get(0)), projectDir);
            this.dbFile = f;
            loadFromDisk(f);
            return Boolean.TRUE;
        }
        if ("save".equals(m)) {
            if (!a.isEmpty()) this.dbFile = resolve(PxVm.toStr(a.get(0)), projectDir);
            return Boolean.valueOf(saveToDisk());
        }
        if ("set".equals(m) && a.size() >= 2) {
            kv.put(PxVm.toStr(a.get(0)), PxVm.toStr(a.get(1)));
            dirty = true;
            return Boolean.TRUE;
        }
        if ("get".equals(m) && !a.isEmpty()) {
            String k = PxVm.toStr(a.get(0));
            String def = a.size() >= 2 ? PxVm.toStr(a.get(1)) : "";
            return kv.containsKey(k) ? kv.get(k) : def;
        }
        if ("has".equals(m) && !a.isEmpty()) return Boolean.valueOf(kv.containsKey(PxVm.toStr(a.get(0))));
        if ("del".equals(m) && !a.isEmpty()) {
            dirty = true;
            return Boolean.valueOf(kv.remove(PxVm.toStr(a.get(0))) != null);
        }
        if ("keys".equals(m)) {
            PxVm.PxList out = new PxVm.PxList(kv.size());
            out.addAll(kv.keySet());
            return out;
        }
        if ("tables".equals(m)) {
            PxVm.PxList out = new PxVm.PxList(tables.size());
            out.addAll(tables.keySet());
            return out;
        }
        if ("index".equals(m) && a.size() >= 2) {
            String tbl = PxVm.toStr(a.get(0)).trim();
            String col = PxVm.toStr(a.get(1)).trim();
            if (tbl.isEmpty() || col.isEmpty()) return Boolean.FALSE;
            buildIndex(tbl, col);
            dirty = true;
            return Boolean.TRUE;
        }
        if ("drop".equals(m) && !a.isEmpty()) {
            String tbl = PxVm.toStr(a.get(0)).trim();
            tables.remove(tbl);
            indexes.remove(tbl);
            dirty = true;
            return Boolean.TRUE;
        }
        if ("stats".equals(m)) {
            long totalRows = 0L, totalVecs = 0L, totalIdx = 0L;
            for (List<PxVm.PxMap> r : tables.values()) totalRows += r.size();
            for (List<VecEntry> v : vecCols.values()) totalVecs += v.size();
            for (Map<String, Map<String, List<Integer>>> im : indexes.values()) totalIdx += im.size();
            PxVm.PxMap st = new PxVm.PxMap();
            st.put("kvCount", Long.valueOf(kv.size()));
            st.put("tables", Long.valueOf(tables.size()));
            st.put("rows", Long.valueOf(totalRows));
            st.put("indexes", Long.valueOf(totalIdx));
            st.put("vecCollections", Long.valueOf(vecCols.size()));
            st.put("vectors", Long.valueOf(totalVecs));
            st.put("fileSize", Long.valueOf(dbFile != null && dbFile.isFile() ? dbFile.length() : 0L));
            return st;
        }
        if ("insert".equals(m) && a.size() >= 2) {
            String tbl = PxVm.toStr(a.get(0)).trim();
            List<PxVm.PxMap> rows = tables.get(tbl);
            if (rows == null) {
                rows = new ArrayList<PxVm.PxMap>();
                tables.put(tbl, rows);
            }
            PxVm.PxMap row = new PxVm.PxMap();
            if (a.get(1) instanceof Map) {
                for (Map.Entry<?, ?> e : ((Map<?, ?>) a.get(1)).entrySet()) {
                    row.put(PxVm.toStr(e.getKey()), e.getValue());
                }
            } else {
                row.put("value", a.get(1));
            }
            int rowIdx = rows.size();
            rows.add(row);
            indexRow(tbl, rowIdx, row);
            dirty = true;
            return Long.valueOf(rows.size());
        }
        if ("find".equals(m) && !a.isEmpty()) {
            String tbl = PxVm.toStr(a.get(0)).trim();
            Map<?, ?> where = (a.size() >= 2 && a.get(1) instanceof Map) ? (Map<?, ?>) a.get(1) : null;
            return findRows(tbl, where, false);
        }
        if ("findOne".equals(m) && !a.isEmpty()) {
            String tbl = PxVm.toStr(a.get(0)).trim();
            Map<?, ?> where = (a.size() >= 2 && a.get(1) instanceof Map) ? (Map<?, ?>) a.get(1) : null;
            PxVm.PxList hits = findRows(tbl, where, true);
            return hits.isEmpty() ? null : hits.get(0);
        }
        if ("query".equals(m) && !a.isEmpty()) {
            String tbl = PxVm.toStr(a.get(0)).trim();
            Map<?, ?> where = (a.size() >= 2 && a.get(1) instanceof Map) ? (Map<?, ?>) a.get(1) : null;
            Map<?, ?> opts = (a.size() >= 3 && a.get(2) instanceof Map) ? (Map<?, ?>) a.get(2) : null;
            PxVm.PxList res = findRows(tbl, where, false);
            if (opts != null && !opts.isEmpty()) {
                final String sortKey = optStr(opts, "sortBy", "kram", "");
                final boolean desc = optBool(opts, "desc", "ulta", false);
                if (!sortKey.isEmpty() && res.size() > 1) {
                    Collections.sort(res, new Comparator<Object>() {
                        @Override
                        public int compare(Object o1, Object o2) {
                            Object v1 = (o1 instanceof Map) ? ((Map<?, ?>) o1).get(sortKey) : null;
                            Object v2 = (o2 instanceof Map) ? ((Map<?, ?>) o2).get(sortKey) : null;
                            int cmp = compareValues(v1, v2);
                            return desc ? -cmp : cmp;
                        }
                    });
                }
                int offset = (int) Math.max(0L, optLong(opts, "offset", "chhod", 0L));
                int limit = (int) optLong(opts, "limit", "seema", -1L);
                if (offset > 0 || (limit >= 0 && limit < res.size())) {
                    PxVm.PxList sliced = new PxVm.PxList();
                    int end = (limit >= 0) ? Math.min(res.size(), offset + limit) : res.size();
                    for (int i = offset; i < end; i++) sliced.add(res.get(i));
                    res = sliced;
                }
            }
            return res;
        }
        if ("update".equals(m) && a.size() >= 3) {
            String tbl = PxVm.toStr(a.get(0)).trim();
            Map<?, ?> where = (a.get(1) instanceof Map) ? (Map<?, ?>) a.get(1) : null;
            Map<?, ?> patch = (a.get(2) instanceof Map) ? (Map<?, ?>) a.get(2) : null;
            List<PxVm.PxMap> rows = tables.get(tbl);
            if (rows == null || patch == null || patch.isEmpty()) return Long.valueOf(0L);
            List<Integer> cands = candidateIndices(tbl, rows, where);
            int updated = 0;
            for (int i = 0; i < cands.size(); i++) {
                PxVm.PxMap r = rows.get(cands.get(i).intValue());
                if (matchesWhere(r, where)) {
                    for (Map.Entry<?, ?> pe : patch.entrySet()) {
                        r.put(PxVm.toStr(pe.getKey()), pe.getValue());
                    }
                    updated++;
                }
            }
            if (updated > 0) {
                rebuildTableIndexes(tbl);
                dirty = true;
            }
            return Long.valueOf(updated);
        }
        if ("count".equals(m) && !a.isEmpty()) {
            String tbl = PxVm.toStr(a.get(0)).trim();
            if (a.size() >= 2 && a.get(1) instanceof Map) {
                return Long.valueOf(findRows(tbl, (Map<?, ?>) a.get(1), false).size());
            }
            List<PxVm.PxMap> rows = tables.get(tbl);
            return Long.valueOf(rows == null ? 0L : rows.size());
        }
        if ("deleteWhere".equals(m) && !a.isEmpty()) {
            String tbl = PxVm.toStr(a.get(0)).trim();
            Map<?, ?> where = (a.size() >= 2 && a.get(1) instanceof Map) ? (Map<?, ?>) a.get(1) : null;
            List<PxVm.PxMap> rows = tables.get(tbl);
            if (rows == null) return Long.valueOf(0L);
            int removed = 0;
            List<PxVm.PxMap> keep = new ArrayList<PxVm.PxMap>(rows.size());
            for (int i = 0; i < rows.size(); i++) {
                if (matchesWhere(rows.get(i), where)) removed++;
                else keep.add(rows.get(i));
            }
            tables.put(tbl, keep);
            if (removed > 0) {
                rebuildTableIndexes(tbl);
                dirty = true;
            }
            return Long.valueOf(removed);
        }
        if ("vecPut".equals(m) && a.size() >= 3) {
            String col = PxVm.toStr(a.get(0)).trim();
            String id = PxVm.toStr(a.get(1));
            String text = PxVm.toStr(a.get(2));
            float[] vec;
            if (a.size() >= 4 && (a.get(3) instanceof PxAiEngine.PxTensor || a.get(3) instanceof List)) {
                float[] raw = PxAiEngine.toFlatFloats(a.get(3));
                vec = new float[raw.length];
                System.arraycopy(raw, 0, vec, 0, raw.length);
                PxAiEngine.normalizeInPlace(vec);
            } else {
                vec = PxAiEngine.embedText(text, 128);
            }
            List<VecEntry> list = vecCols.get(col);
            if (list == null) {
                list = new ArrayList<VecEntry>();
                vecCols.put(col, list);
            }
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id.equals(id)) {
                    list.set(i, new VecEntry(id, text, vec));
                    dirty = true;
                    return Boolean.TRUE;
                }
            }
            list.add(new VecEntry(id, text, vec));
            dirty = true;
            return Boolean.TRUE;
        }
        if ("vecSearch".equals(m) && a.size() >= 2) {
            String col = PxVm.toStr(a.get(0)).trim();
            int topK = a.size() >= 3 ? (int) Math.max(1L, PxVm.toLong(a.get(2))) : 5;
            List<VecEntry> list = vecCols.get(col);
            PxVm.PxList out = new PxVm.PxList();
            if (list == null || list.isEmpty()) return out;
            int dim = list.get(0).vec.length;
            float[] qv;
            if (a.get(1) instanceof PxAiEngine.PxTensor || a.get(1) instanceof List) {
                qv = PxAiEngine.toFlatFloats(a.get(1));
            } else {
                qv = PxAiEngine.embedText(PxVm.toStr(a.get(1)), dim);
            }
            List<Object[]> scored = new ArrayList<Object[]>(list.size());
            for (int i = 0; i < list.size(); i++) {
                VecEntry ve = list.get(i);
                double sc = PxAiEngine.cosineSim(qv, ve.vec);
                scored.add(new Object[] { Double.valueOf(sc), ve });
            }
            Collections.sort(scored, new Comparator<Object[]>() {
                @Override
                public int compare(Object[] x, Object[] y) {
                    return Double.compare(((Double) y[0]).doubleValue(), ((Double) x[0]).doubleValue());
                }
            });
            int lim = Math.min(topK, scored.size());
            for (int i = 0; i < lim; i++) {
                VecEntry ve = (VecEntry) scored.get(i)[1];
                PxVm.PxMap hit = new PxVm.PxMap();
                hit.put("id", ve.id);
                hit.put("text", ve.text);
                hit.put("score", scored.get(i)[0]);
                out.add(hit);
            }
            return out;
        }
        if ("vecCount".equals(m) && !a.isEmpty()) {
            List<VecEntry> list = vecCols.get(PxVm.toStr(a.get(0)).trim());
            return Long.valueOf(list == null ? 0L : list.size());
        }
        if ("vecClear".equals(m) && !a.isEmpty()) {
            vecCols.remove(PxVm.toStr(a.get(0)).trim());
            dirty = true;
            return Boolean.TRUE;
        }
        return null;
    }

    private PxVm.PxList findRows(String tbl, Map<?, ?> where, boolean stopAtFirst) {
        PxVm.PxList out = new PxVm.PxList();
        List<PxVm.PxMap> rows = tables.get(tbl);
        if (rows == null || rows.isEmpty()) return out;
        List<Integer> cands = candidateIndices(tbl, rows, where);
        for (int i = 0; i < cands.size(); i++) {
            PxVm.PxMap r = rows.get(cands.get(i).intValue());
            if (matchesWhere(r, where)) {
                out.add(r);
                if (stopAtFirst) break;
            }
        }
        return out;
    }

    private List<Integer> candidateIndices(String tbl, List<PxVm.PxMap> rows, Map<?, ?> where) {
        Map<String, Map<String, List<Integer>>> tblIdx = indexes.get(tbl);
        if (tblIdx != null && where != null && !where.isEmpty()) {
            List<Integer> smallest = null;
            for (Map.Entry<?, ?> e : where.entrySet()) {
                if (e.getValue() instanceof Map) continue; // range/op filter cannot use exact hash bucket
                String col = PxVm.toStr(e.getKey());
                Map<String, List<Integer>> colIdx = tblIdx.get(col);
                if (colIdx != null) {
                    List<Integer> bucket = colIdx.get(PxVm.toStr(e.getValue()));
                    if (bucket == null) return Collections.emptyList();
                    if (smallest == null || bucket.size() < smallest.size()) smallest = bucket;
                }
            }
            if (smallest != null) return smallest;
        }
        List<Integer> all = new ArrayList<Integer>(rows.size());
        for (int i = 0; i < rows.size(); i++) all.add(Integer.valueOf(i));
        return all;
    }

    private void buildIndex(String tbl, String col) {
        Map<String, Map<String, List<Integer>>> tblIdx = indexes.get(tbl);
        if (tblIdx == null) {
            tblIdx = new LinkedHashMap<String, Map<String, List<Integer>>>();
            indexes.put(tbl, tblIdx);
        }
        Map<String, List<Integer>> bucketMap = new HashMap<String, List<Integer>>();
        List<PxVm.PxMap> rows = tables.get(tbl);
        if (rows != null) {
            for (int i = 0; i < rows.size(); i++) {
                PxVm.PxMap r = rows.get(i);
                if (r.containsKey(col)) {
                    String k = PxVm.toStr(r.get(col));
                    List<Integer> list = bucketMap.get(k);
                    if (list == null) { list = new ArrayList<Integer>(2); bucketMap.put(k, list); }
                    list.add(Integer.valueOf(i));
                }
            }
        }
        tblIdx.put(col, bucketMap);
    }

    private void indexRow(String tbl, int rowIdx, PxVm.PxMap row) {
        Map<String, Map<String, List<Integer>>> tblIdx = indexes.get(tbl);
        if (tblIdx == null) return;
        for (Map.Entry<String, Map<String, List<Integer>>> e : tblIdx.entrySet()) {
            String col = e.getKey();
            if (row.containsKey(col)) {
                String valKey = PxVm.toStr(row.get(col));
                List<Integer> bucket = e.getValue().get(valKey);
                if (bucket == null) { bucket = new ArrayList<Integer>(2); e.getValue().put(valKey, bucket); }
                bucket.add(Integer.valueOf(rowIdx));
            }
        }
    }

    private void rebuildTableIndexes(String tbl) {
        Map<String, Map<String, List<Integer>>> tblIdx = indexes.get(tbl);
        if (tblIdx == null || tblIdx.isEmpty()) return;
        List<String> cols = new ArrayList<String>(tblIdx.keySet());
        for (int i = 0; i < cols.size(); i++) buildIndex(tbl, cols.get(i));
    }

    public synchronized void flushIfOpen() {
        if (dbFile != null && dirty) saveToDisk();
    }

    private static String normMethod(String m) {
        if ("kholo".equals(m)) return "open";
        if ("bachao".equals(m)) return "save";
        if ("rakho".equals(m)) return "set";
        if ("lo".equals(m)) return "get";
        if ("hai".equals(m)) return "has";
        if ("mitao".equals(m)) return "del";
        if ("kunji".equals(m)) return "keys";
        if ("soochi".equals(m)) return "tables";
        if ("daalo".equals(m)) return "insert";
        if ("dhundo".equals(m)) return "find";
        if ("ekDhundo".equals(m)) return "findOne";
        if ("badlo".equals(m)) return "update";
        if ("chhano".equals(m)) return "query";
        if ("soochiBanao".equals(m)) return "index";
        if ("tableMitao".equals(m)) return "drop";
        if ("jaankari".equals(m)) return "stats";
        if ("gino".equals(m)) return "count";
        if ("hatao".equals(m)) return "deleteWhere";
        if ("yaadRakho".equals(m)) return "vecPut";
        if ("yaadDhundo".equals(m)) return "vecSearch";
        return m;
    }

    private static boolean matchesWhere(PxVm.PxMap row, Map<?, ?> where) {
        if (where == null || where.isEmpty()) return true;
        for (Map.Entry<?, ?> e : where.entrySet()) {
            String k = PxVm.toStr(e.getKey());
            if (!row.containsKey(k)) return false;
            Object actual = row.get(k);
            Object want = e.getValue();
            if (want instanceof Map) {
                Map<?, ?> ops = (Map<?, ?>) want;
                for (Map.Entry<?, ?> oe : ops.entrySet()) {
                    String op = PxVm.toStr(oe.getKey()).trim().toLowerCase(Locale.US);
                    Object rhs = oe.getValue();
                    if (">".equals(op) || "gt".equals(op)) { if (!(compareValues(actual, rhs) > 0)) return false; }
                    else if (">=".equals(op) || "gte".equals(op)) { if (!(compareValues(actual, rhs) >= 0)) return false; }
                    else if ("<".equals(op) || "lt".equals(op)) { if (!(compareValues(actual, rhs) < 0)) return false; }
                    else if ("<=".equals(op) || "lte".equals(op)) { if (!(compareValues(actual, rhs) <= 0)) return false; }
                    else if ("!=".equals(op) || "ne".equals(op)) { if (PxVm.toStr(actual).equals(PxVm.toStr(rhs))) return false; }
                    else if ("contains".equals(op) || "shaamil".equals(op)) {
                        if (!PxVm.toStr(actual).toLowerCase(Locale.US).contains(PxVm.toStr(rhs).toLowerCase(Locale.US))) return false;
                    } else if ("startswith".equals(op)) {
                        if (!PxVm.toStr(actual).toLowerCase(Locale.US).startsWith(PxVm.toStr(rhs).toLowerCase(Locale.US))) return false;
                    }
                }
            } else {
                if (!PxVm.toStr(actual).equals(PxVm.toStr(want))) return false;
            }
        }
        return true;
    }

    private static int compareValues(Object a, Object b) {
        if (a == b) return 0;
        if (a == null) return -1;
        if (b == null) return 1;
        if (a instanceof Number && b instanceof Number) {
            return Double.compare(((Number) a).doubleValue(), ((Number) b).doubleValue());
        }
        String sa = PxVm.toStr(a), sb = PxVm.toStr(b);
        try {
            return Double.compare(Double.parseDouble(sa), Double.parseDouble(sb));
        } catch (Throwable ignored) {}
        return sa.compareToIgnoreCase(sb);
    }

    private static String optStr(Map<?, ?> opts, String k1, String k2, String def) {
        if (opts.containsKey(k1)) return PxVm.toStr(opts.get(k1));
        if (opts.containsKey(k2)) return PxVm.toStr(opts.get(k2));
        return def;
    }

    private static boolean optBool(Map<?, ?> opts, String k1, String k2, boolean def) {
        if (opts.containsKey(k1)) return PxVm.toBool(opts.get(k1));
        if (opts.containsKey(k2)) return PxVm.toBool(opts.get(k2));
        return def;
    }

    private static long optLong(Map<?, ?> opts, String k1, String k2, long def) {
        if (opts.containsKey(k1)) return PxVm.toLong(opts.get(k1));
        if (opts.containsKey(k2)) return PxVm.toLong(opts.get(k2));
        return def;
    }

    private static File resolve(String raw, File projectDir) {
        File f = new File(raw == null ? "primx.pxdb" : raw.trim());
        if (f.isAbsolute()) return f;
        return projectDir != null ? new File(projectDir, f.getPath()) : f;
    }

    private boolean saveToDisk() {
        if (dbFile == null) return false;
        File tmp = new File(dbFile.getAbsolutePath() + ".tmp");
        DataOutputStream dos = null;
        try {
            if (dbFile.getParentFile() != null && !dbFile.getParentFile().exists()) dbFile.getParentFile().mkdirs();
            dos = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)));
            dos.writeInt(MAGIC_DB);
            dos.writeInt(2); // v2 with index metadata
            dos.writeInt(kv.size());
            for (Map.Entry<String, String> e : kv.entrySet()) {
                dos.writeUTF(e.getKey());
                dos.writeUTF(e.getValue() == null ? "" : e.getValue());
            }
            dos.writeInt(tables.size());
            for (Map.Entry<String, List<PxVm.PxMap>> e : tables.entrySet()) {
                dos.writeUTF(e.getKey());
                byte[] jb = PxCoreModules.jsonStringify(e.getValue()).getBytes("UTF-8");
                dos.writeInt(jb.length);
                dos.write(jb);
            }
            dos.writeInt(vecCols.size());
            for (Map.Entry<String, List<VecEntry>> e : vecCols.entrySet()) {
                dos.writeUTF(e.getKey());
                List<VecEntry> ls = e.getValue();
                dos.writeInt(ls.size());
                for (int i = 0; i < ls.size(); i++) {
                    VecEntry ve = ls.get(i);
                    dos.writeUTF(ve.id);
                    dos.writeUTF(ve.text);
                    dos.writeInt(ve.vec.length);
                    for (int k = 0; k < ve.vec.length; k++) dos.writeFloat(ve.vec[k]);
                }
            }
            dos.writeInt(indexes.size());
            for (Map.Entry<String, Map<String, Map<String, List<Integer>>>> e : indexes.entrySet()) {
                dos.writeUTF(e.getKey());
                dos.writeInt(e.getValue().size());
                for (String col : e.getValue().keySet()) dos.writeUTF(col);
            }
            dos.flush();
            dos.close();
            dos = null;
            if (dbFile.exists()) dbFile.delete();
            tmp.renameTo(dbFile);
            dirty = false;
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            if (dos != null) try { dos.close(); } catch (Throwable ignored) {}
        }
    }

    private void loadFromDisk(File f) {
        kv.clear();
        tables.clear();
        indexes.clear();
        vecCols.clear();
        dirty = false;
        if (f == null || !f.isFile()) return;
        DataInputStream dis = null;
        try {
            dis = new DataInputStream(new BufferedInputStream(new FileInputStream(f)));
            if (dis.readInt() != MAGIC_DB) return;
            int ver = dis.readInt();
            int nKv = dis.readInt();
            for (int i = 0; i < nKv; i++) kv.put(dis.readUTF(), dis.readUTF());
            int nTbl = dis.readInt();
            for (int i = 0; i < nTbl; i++) {
                String name = dis.readUTF();
                String rawJson;
                if (ver >= 2) {
                    int len = dis.readInt();
                    byte[] jb = new byte[Math.max(0, len)];
                    dis.readFully(jb);
                    rawJson = new String(jb, "UTF-8");
                } else {
                    rawJson = dis.readUTF();
                }
                Object parsed = PxCoreModules.jsonParse(rawJson);
                List<PxVm.PxMap> rows = new ArrayList<PxVm.PxMap>();
                if (parsed instanceof List) {
                    for (Object o : (List<?>) parsed) {
                        if (o instanceof PxVm.PxMap) rows.add((PxVm.PxMap) o);
                    }
                }
                tables.put(name, rows);
            }
            int nVec = dis.readInt();
            for (int i = 0; i < nVec; i++) {
                String col = dis.readUTF();
                int cnt = dis.readInt();
                List<VecEntry> ls = new ArrayList<VecEntry>(cnt);
                for (int j = 0; j < cnt; j++) {
                    String id = dis.readUTF();
                    String txt = dis.readUTF();
                    int dim = dis.readInt();
                    float[] vec = new float[dim];
                    for (int k = 0; k < dim; k++) vec[k] = dis.readFloat();
                    ls.add(new VecEntry(id, txt, vec));
                }
                vecCols.put(col, ls);
            }
            if (ver >= 2) {
                int nIdx = dis.readInt();
                for (int i = 0; i < nIdx; i++) {
                    String tbl = dis.readUTF();
                    int nCols = dis.readInt();
                    for (int j = 0; j < nCols; j++) buildIndex(tbl, dis.readUTF());
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (dis != null) try { dis.close(); } catch (Throwable ignored) {}
        }
    }
}
