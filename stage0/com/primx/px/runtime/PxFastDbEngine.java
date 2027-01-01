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
import java.util.LinkedHashMap;
import java.util.List;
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
    private final Map<String, List<VecEntry>> vecCols = new LinkedHashMap<String, List<VecEntry>>();
    private File dbFile = null;
    private boolean dirty = false;

    public boolean isHybridMethod(String m) {
        return "open".equals(m) || "kholo".equals(m)
                || "save".equals(m) || "bachao".equals(m)
                || "insert".equals(m) || "daalo".equals(m)
                || "find".equals(m) || "dhundo".equals(m)
                || "count".equals(m) || "gino".equals(m)
                || "deleteWhere".equals(m) || "hatao".equals(m)
                || "tables".equals(m) || "soochi".equals(m)
                || "vecPut".equals(m) || "yaadRakho".equals(m)
                || "vecSearch".equals(m) || "yaadDhundo".equals(m)
                || "vecCount".equals(m) || "vecClear".equals(m);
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
            rows.add(row);
            dirty = true;
            return Long.valueOf(rows.size());
        }
        if ("find".equals(m) && !a.isEmpty()) {
            String tbl = PxVm.toStr(a.get(0)).trim();
            Map<?, ?> where = (a.size() >= 2 && a.get(1) instanceof Map) ? (Map<?, ?>) a.get(1) : null;
            PxVm.PxList out = new PxVm.PxList();
            List<PxVm.PxMap> rows = tables.get(tbl);
            if (rows == null) return out;
            for (int i = 0; i < rows.size(); i++) {
                PxVm.PxMap r = rows.get(i);
                if (matchesWhere(r, where)) out.add(r);
            }
            return out;
        }
        if ("count".equals(m) && !a.isEmpty()) {
            List<PxVm.PxMap> rows = tables.get(PxVm.toStr(a.get(0)).trim());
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
            if (removed > 0) dirty = true;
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
            String actual = PxVm.toStr(row.get(k));
            String want = PxVm.toStr(e.getValue());
            if (!actual.equals(want)) return false;
        }
        return true;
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
            dos.writeInt(1);
            dos.writeInt(kv.size());
            for (Map.Entry<String, String> e : kv.entrySet()) {
                dos.writeUTF(e.getKey());
                dos.writeUTF(e.getValue() == null ? "" : e.getValue());
            }
            dos.writeInt(tables.size());
            for (Map.Entry<String, List<PxVm.PxMap>> e : tables.entrySet()) {
                dos.writeUTF(e.getKey());
                dos.writeUTF(PxCoreModules.jsonStringify(e.getValue()));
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
        vecCols.clear();
        dirty = false;
        if (f == null || !f.isFile()) return;
        DataInputStream dis = null;
        try {
            dis = new DataInputStream(new BufferedInputStream(new FileInputStream(f)));
            if (dis.readInt() != MAGIC_DB) return;
            dis.readInt(); // version
            int nKv = dis.readInt();
            for (int i = 0; i < nKv; i++) kv.put(dis.readUTF(), dis.readUTF());
            int nTbl = dis.readInt();
            for (int i = 0; i < nTbl; i++) {
                String name = dis.readUTF();
                Object parsed = PxCoreModules.jsonParse(dis.readUTF());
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
        } catch (Throwable ignored) {
        } finally {
            if (dis != null) try { dis.close(); } catch (Throwable ignored) {}
        }
    }
}
