package com.primx.px.dex;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.Adler32;

final class PxDexAssembler {

    private PxDexAssembler() {
    }

    static final class DexProtoKey {
        final String ret, shorty, key;
        final String[] params;

        DexProtoKey(String ret, String... params) {
            this.ret = ret;
            this.params = params == null ? new String[0] : params;
            StringBuilder sh = new StringBuilder();
            sh.append(shortyChar(ret));
            StringBuilder kb = new StringBuilder("(");
            for (int i = 0; i < this.params.length; i++) {
                sh.append(shortyChar(this.params[i]));
                kb.append(this.params[i]);
            }
            kb.append(")").append(ret);
            this.shorty = sh.toString();
            this.key = kb.toString();
        }

        private static char shortyChar(String d) {
            if (d == null || d.isEmpty()) return 'V';
            char c = d.charAt(0);
            return (c == 'L' || c == '[') ? 'L' : c;
        }
    }

    static final class DexFieldKey {
        final String owner, name, type, key;
        DexFieldKey(String owner, String name, String type) {
            this.owner = owner; this.name = name; this.type = type;
            this.key = owner + "->" + name + ":" + type;
        }
    }

    static final class DexMethodKey {
        final String owner, name, key;
        final DexProtoKey proto;
        DexMethodKey(String owner, String name, DexProtoKey proto) {
            this.owner = owner; this.name = name; this.proto = proto;
            this.key = owner + "->" + name + proto.key;
        }
    }

    static final class DexFixup {
        final int unitIndex, kind;
        final String key;
        DexFixup(int unitIndex, int kind, String key) {
            this.unitIndex = unitIndex; this.kind = kind; this.key = key;
        }
    }

    static final class DexTry {
        final int startUnit, countUnits, handlerUnit;
        final String catchType;
        DexTry(int startUnit, int countUnits, String catchType, int handlerUnit) {
            this.startUnit = startUnit; this.countUnits = countUnits;
            this.catchType = catchType; this.handlerUnit = handlerUnit;
        }
    }

    static final class DexCode {
        int registersSize, insSize, outsSize, insnsLen = 0;
        short[] insns = new short[64];
        final List<DexFixup> fixups = new ArrayList<DexFixup>();
        final List<DexTry> tries = new ArrayList<DexTry>();

        int pos() { return insnsLen; }
        void emit(int unit) {
            if (insnsLen >= insns.length) insns = Arrays.copyOf(insns, insns.length * 2);
            insns[insnsLen++] = (short) (unit & 0xFFFF);
        }
        void patch(int at, int unit) { insns[at] = (short) (unit & 0xFFFF); }
        void emitRef(int kind, String key) { fixups.add(new DexFixup(insnsLen, kind, key)); emit(0); }
        void ensureOuts(int n) { if (n > outsSize) outsSize = n; }
    }

    static final class DexFieldDef {
        final DexFieldKey ref; final int accessFlags;
        DexFieldDef(DexFieldKey ref, int accessFlags) { this.ref = ref; this.accessFlags = accessFlags; }
    }

    static final class DexMethodDef {
        final DexMethodKey ref; final int accessFlags; final DexCode code;
        DexMethodDef(DexMethodKey ref, int accessFlags, DexCode code) { this.ref = ref; this.accessFlags = accessFlags; this.code = code; }
        boolean isDirect() { return (accessFlags & 0x1000A) != 0; }
    }

    static final class DexClassDef {
        final String desc, superDesc; final int accessFlags;
        final List<String> interfaces = new ArrayList<String>();
        final List<DexFieldDef> staticFields = new ArrayList<DexFieldDef>();
        final List<DexFieldDef> instanceFields = new ArrayList<DexFieldDef>();
        final List<DexMethodDef> methods = new ArrayList<DexMethodDef>();
        DexClassDef(String desc, String superDesc, int accessFlags) { this.desc = desc; this.superDesc = superDesc; this.accessFlags = accessFlags; }
    }

    static final class DexWriter {
        static final int ACC_PUBLIC = 0x0001, ACC_STATIC = 0x0008, ACC_FINAL = 0x0010, ACC_NATIVE = 0x0100, ACC_CONSTRUCTOR = 0x10000;

        private final Set<String> stringSet = new HashSet<String>();
        private final Set<String> typeSet = new HashSet<String>();
        private final Map<String, DexProtoKey> protoMap = new LinkedHashMap<String, DexProtoKey>();
        private final Map<String, DexFieldKey> fieldMap = new LinkedHashMap<String, DexFieldKey>();
        private final Map<String, DexMethodKey> methodMap = new LinkedHashMap<String, DexMethodKey>();
        private final Map<String, DexClassDef> classMap = new LinkedHashMap<String, DexClassDef>();

        String addString(String s) { String v = (s == null) ? "" : s; stringSet.add(v); return v; }
        String addType(String desc) { addString(desc); typeSet.add(desc); return desc; }

        DexProtoKey addProto(String ret, String... params) {
            DexProtoKey pk = new DexProtoKey(ret, params);
            if (!protoMap.containsKey(pk.key)) {
                addString(pk.shorty); addType(pk.ret);
                for (String p : pk.params) addType(p);
                protoMap.put(pk.key, pk);
            }
            return protoMap.get(pk.key);
        }

        DexFieldKey addField(String owner, String name, String type) {
            DexFieldKey fk = new DexFieldKey(owner, name, type);
            if (!fieldMap.containsKey(fk.key)) { addType(owner); addString(name); addType(type); fieldMap.put(fk.key, fk); }
            return fieldMap.get(fk.key);
        }

        DexMethodKey addMethod(String owner, String name, String ret, String... params) {
            DexProtoKey pk = addProto(ret, params);
            DexMethodKey mk = new DexMethodKey(owner, name, pk);
            if (!methodMap.containsKey(mk.key)) { addType(owner); addString(name); methodMap.put(mk.key, mk); }
            return methodMap.get(mk.key);
        }

        DexClassDef addClass(String desc, String superDesc, int flags, String... ifaces) {
            addType(desc);
            if (superDesc != null) addType(superDesc);
            DexClassDef cd = new DexClassDef(desc, superDesc, flags);
            if (ifaces != null) for (String inf : ifaces) { addType(inf); cd.interfaces.add(inf); }
            classMap.put(desc, cd);
            return cd;
        }

        void addClassField(DexClassDef cd, String name, String type, int flags) {
            DexFieldKey fk = addField(cd.desc, name, type);
            DexFieldDef fd = new DexFieldDef(fk, flags);
            if ((flags & ACC_STATIC) != 0) cd.staticFields.add(fd); else cd.instanceFields.add(fd);
        }

        void addClassMethod(DexClassDef cd, String name, String ret, String[] params, int flags, DexCode code) {
            DexMethodKey mk = addMethod(cd.desc, name, ret, params);
            if (code != null) for (DexTry t : code.tries) if (t.catchType != null) addType(t.catchType);
            cd.methods.add(new DexMethodDef(mk, flags, code));
        }

        byte[] build() throws Exception {
            final List<String> strings = new ArrayList<String>(stringSet);
            Collections.sort(strings);
            final Map<String, Integer> strIdx = new HashMap<String, Integer>();
            for (int i = 0; i < strings.size(); i++) strIdx.put(strings.get(i), Integer.valueOf(i));

            final List<String> types = new ArrayList<String>(typeSet);
            Collections.sort(types, new Comparator<String>() {
                @Override public int compare(String a, String b) { return Integer.compare(strIdx.get(a).intValue(), strIdx.get(b).intValue()); }
            });
            final Map<String, Integer> typeIdx = new HashMap<String, Integer>();
            for (int i = 0; i < types.size(); i++) typeIdx.put(types.get(i), Integer.valueOf(i));

            final List<DexProtoKey> protos = new ArrayList<DexProtoKey>(protoMap.values());
            Collections.sort(protos, new Comparator<DexProtoKey>() {
                @Override public int compare(DexProtoKey a, DexProtoKey b) {
                    int c = Integer.compare(typeIdx.get(a.ret).intValue(), typeIdx.get(b.ret).intValue());
                    if (c != 0) return c;
                    int n = Math.min(a.params.length, b.params.length);
                    for (int i = 0; i < n; i++) {
                        c = Integer.compare(typeIdx.get(a.params[i]).intValue(), typeIdx.get(b.params[i]).intValue());
                        if (c != 0) return c;
                    }
                    return Integer.compare(a.params.length, b.params.length);
                }
            });
            final Map<String, Integer> protoIdx = new HashMap<String, Integer>();
            for (int i = 0; i < protos.size(); i++) protoIdx.put(protos.get(i).key, Integer.valueOf(i));

            final List<DexFieldKey> fields = new ArrayList<DexFieldKey>(fieldMap.values());
            Collections.sort(fields, new Comparator<DexFieldKey>() {
                @Override public int compare(DexFieldKey a, DexFieldKey b) {
                    int c = Integer.compare(typeIdx.get(a.owner).intValue(), typeIdx.get(b.owner).intValue());
                    if (c != 0) return c;
                    c = Integer.compare(strIdx.get(a.name).intValue(), strIdx.get(b.name).intValue());
                    return c != 0 ? c : Integer.compare(typeIdx.get(a.type).intValue(), typeIdx.get(b.type).intValue());
                }
            });
            final Map<String, Integer> fieldIdx = new HashMap<String, Integer>();
            for (int i = 0; i < fields.size(); i++) fieldIdx.put(fields.get(i).key, Integer.valueOf(i));

            final List<DexMethodKey> methods = new ArrayList<DexMethodKey>(methodMap.values());
            Collections.sort(methods, new Comparator<DexMethodKey>() {
                @Override public int compare(DexMethodKey a, DexMethodKey b) {
                    int c = Integer.compare(typeIdx.get(a.owner).intValue(), typeIdx.get(b.owner).intValue());
                    if (c != 0) return c;
                    c = Integer.compare(strIdx.get(a.name).intValue(), strIdx.get(b.name).intValue());
                    return c != 0 ? c : Integer.compare(protoIdx.get(a.proto.key).intValue(), protoIdx.get(b.proto.key).intValue());
                }
            });
            final Map<String, Integer> methodIdx = new HashMap<String, Integer>();
            for (int i = 0; i < methods.size(); i++) methodIdx.put(methods.get(i).key, Integer.valueOf(i));

            List<DexClassDef> classes = topoSortClasses();

            int strIdsOff = 112;
            int typeIdsOff = strIdsOff + strings.size() * 4;
            int protoIdsOff = typeIdsOff + types.size() * 4;
            int fieldIdsOff = protoIdsOff + protos.size() * 12;
            int methodIdsOff = fieldIdsOff + fields.size() * 8;
            int classDefsOff = methodIdsOff + methods.size() * 8;
            int dataOff = classDefsOff + classes.size() * 32;

            ByteArrayOutputStream data = new ByteArrayOutputStream(4096);

            Map<String, Integer> typeListOffMap = new LinkedHashMap<String, Integer>();
            int typeListStart = -1, typeListCount = 0;
            for (DexProtoKey pk : protos) {
                if (pk.params.length == 0) continue;
                String tlKey = joinTypes(pk.params);
                if (!typeListOffMap.containsKey(tlKey)) {
                    align4(data); int off = dataOff + data.size();
                    if (typeListStart < 0) typeListStart = off;
                    typeListOffMap.put(tlKey, Integer.valueOf(off));
                    PxApkPacker.writeU32Le(data, pk.params.length);
                    for (String p : pk.params) PxApkPacker.writeU16Le(data, typeIdx.get(p).intValue());
                    typeListCount++;
                }
            }
            for (DexClassDef cd : classes) {
                if (cd.interfaces.isEmpty()) continue;
                String[] arr = cd.interfaces.toArray(new String[0]);
                String tlKey = joinTypes(arr);
                if (!typeListOffMap.containsKey(tlKey)) {
                    align4(data); int off = dataOff + data.size();
                    if (typeListStart < 0) typeListStart = off;
                    typeListOffMap.put(tlKey, Integer.valueOf(off));
                    PxApkPacker.writeU32Le(data, arr.length);
                    for (String inf : arr) PxApkPacker.writeU16Le(data, typeIdx.get(inf).intValue());
                    typeListCount++;
                }
            }

            Map<DexMethodDef, Integer> codeOffMap = new IdentityHashMap<DexMethodDef, Integer>();
            int codeStart = -1, codeCount = 0;
            for (DexClassDef cd : classes) {
                for (DexMethodDef md : cd.methods) {
                    if (md.code == null) continue;
                    align4(data); int off = dataOff + data.size();
                    if (codeStart < 0) codeStart = off;
                    codeOffMap.put(md, Integer.valueOf(off));
                    writeCodeItem(data, md.code, strIdx, typeIdx, fieldIdx, methodIdx);
                    codeCount++;
                }
            }

            int[] stringDataOffs = new int[strings.size()];
            int stringDataStart = dataOff + data.size();
            for (int i = 0; i < strings.size(); i++) {
                stringDataOffs[i] = dataOff + data.size();
                writeMutf8(data, strings.get(i));
            }

            Map<DexClassDef, Integer> classDataOffMap = new IdentityHashMap<DexClassDef, Integer>();
            int classDataStart = -1, classDataCount = 0;
            for (DexClassDef cd : classes) {
                if (cd.staticFields.isEmpty() && cd.instanceFields.isEmpty() && cd.methods.isEmpty()) continue;
                int off = dataOff + data.size();
                if (classDataStart < 0) classDataStart = off;
                classDataOffMap.put(cd, Integer.valueOf(off));
                writeClassData(data, cd, fieldIdx, methodIdx, codeOffMap);
                classDataCount++;
            }

            align4(data);
            int mapOff = dataOff + data.size();
            List<int[]> mapItems = new ArrayList<int[]>();
            mapItems.add(new int[] { 0x0000, 1, 0 });
            if (!strings.isEmpty()) mapItems.add(new int[] { 0x0001, strings.size(), strIdsOff });
            if (!types.isEmpty()) mapItems.add(new int[] { 0x0002, types.size(), typeIdsOff });
            if (!protos.isEmpty()) mapItems.add(new int[] { 0x0003, protos.size(), protoIdsOff });
            if (!fields.isEmpty()) mapItems.add(new int[] { 0x0004, fields.size(), fieldIdsOff });
            if (!methods.isEmpty()) mapItems.add(new int[] { 0x0005, methods.size(), methodIdsOff });
            if (!classes.isEmpty()) mapItems.add(new int[] { 0x0006, classes.size(), classDefsOff });
            if (typeListCount > 0) mapItems.add(new int[] { 0x1001, typeListCount, typeListStart });
            if (codeCount > 0) mapItems.add(new int[] { 0x2001, codeCount, codeStart });
            if (!strings.isEmpty()) mapItems.add(new int[] { 0x2002, strings.size(), stringDataStart });
            if (classDataCount > 0) mapItems.add(new int[] { 0x2000, classDataCount, classDataStart });
            mapItems.add(new int[] { 0x1000, 1, mapOff });
            PxApkPacker.writeU32Le(data, mapItems.size());
            for (int[] it : mapItems) {
                PxApkPacker.writeU16Le(data, it[0]); PxApkPacker.writeU16Le(data, 0);
                PxApkPacker.writeU32Le(data, it[1]); PxApkPacker.writeU32Le(data, it[2]);
            }

            byte[] dataBytes = data.toByteArray();
            int fileSize = dataOff + dataBytes.length;
            ByteBuffer out = ByteBuffer.allocate(fileSize).order(ByteOrder.LITTLE_ENDIAN);
            out.put("dex\n035\0".getBytes(StandardCharsets.US_ASCII));
            out.putInt(0); out.put(new byte[20]); out.putInt(fileSize); out.putInt(112); out.putInt(0x12345678);
            out.putInt(0); out.putInt(0); out.putInt(mapOff);
            out.putInt(strings.size()); out.putInt(strings.isEmpty() ? 0 : strIdsOff);
            out.putInt(types.size()); out.putInt(types.isEmpty() ? 0 : typeIdsOff);
            out.putInt(protos.size()); out.putInt(protos.isEmpty() ? 0 : protoIdsOff);
            out.putInt(fields.size()); out.putInt(fields.isEmpty() ? 0 : fieldIdsOff);
            out.putInt(methods.size()); out.putInt(methods.isEmpty() ? 0 : methodIdsOff);
            out.putInt(classes.size()); out.putInt(classes.isEmpty() ? 0 : classDefsOff);
            out.putInt(dataBytes.length); out.putInt(dataOff);

            for (int sOff : stringDataOffs) out.putInt(sOff);
            for (String t : types) out.putInt(strIdx.get(t).intValue());
            for (DexProtoKey pk : protos) {
                out.putInt(strIdx.get(pk.shorty).intValue());
                out.putInt(typeIdx.get(pk.ret).intValue());
                out.putInt(pk.params.length == 0 ? 0 : typeListOffMap.get(joinTypes(pk.params)).intValue());
            }
            for (DexFieldKey fk : fields) {
                out.putShort((short) typeIdx.get(fk.owner).intValue());
                out.putShort((short) typeIdx.get(fk.type).intValue());
                out.putInt(strIdx.get(fk.name).intValue());
            }
            for (DexMethodKey mk : methods) {
                out.putShort((short) typeIdx.get(mk.owner).intValue());
                out.putShort((short) protoIdx.get(mk.proto.key).intValue());
                out.putInt(strIdx.get(mk.name).intValue());
            }
            for (DexClassDef cd : classes) {
                out.putInt(typeIdx.get(cd.desc).intValue());
                out.putInt(cd.accessFlags);
                out.putInt(cd.superDesc != null ? typeIdx.get(cd.superDesc).intValue() : -1);
                out.putInt(cd.interfaces.isEmpty() ? 0 : typeListOffMap.get(joinTypes(cd.interfaces.toArray(new String[0]))).intValue());
                out.putInt(-1); out.putInt(0);
                Integer cdOff = classDataOffMap.get(cd);
                out.putInt(cdOff != null ? cdOff.intValue() : 0);
                out.putInt(0);
            }
            out.put(dataBytes);

            byte[] dex = out.array();
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            sha1.update(dex, 32, dex.length - 32);
            System.arraycopy(sha1.digest(), 0, dex, 12, 20);
            Adler32 adler = new Adler32();
            adler.update(dex, 12, dex.length - 12);
            int csum = (int) adler.getValue();
            dex[8] = (byte) (csum & 0xFF); dex[9] = (byte) ((csum >> 8) & 0xFF);
            dex[10] = (byte) ((csum >> 16) & 0xFF); dex[11] = (byte) ((csum >> 24) & 0xFF);
            return dex;
        }

        private List<DexClassDef> topoSortClasses() {
            List<DexClassDef> out = new ArrayList<DexClassDef>();
            Set<String> visited = new HashSet<String>();
            for (DexClassDef cd : classMap.values()) visitClass(cd, visited, out);
            return out;
        }

        private void visitClass(DexClassDef cd, Set<String> visited, List<DexClassDef> out) {
            if (cd == null || !visited.add(cd.desc)) return;
            if (cd.superDesc != null && classMap.containsKey(cd.superDesc)) visitClass(classMap.get(cd.superDesc), visited, out);
            for (String inf : cd.interfaces) if (classMap.containsKey(inf)) visitClass(classMap.get(inf), visited, out);
            out.add(cd);
        }

        private void writeCodeItem(ByteArrayOutputStream out, DexCode c, Map<String, Integer> strIdx,
                Map<String, Integer> typeIdx, Map<String, Integer> fieldIdx, Map<String, Integer> methodIdx) throws IOException {
            short[] patched = Arrays.copyOf(c.insns, c.insnsLen);
            for (DexFixup fx : c.fixups) {
                int id = (fx.kind == 1) ? strIdx.get(fx.key).intValue() : (fx.kind == 2) ? typeIdx.get(fx.key).intValue()
                        : (fx.kind == 3) ? fieldIdx.get(fx.key).intValue() : methodIdx.get(fx.key).intValue();
                patched[fx.unitIndex] = (short) (id & 0xFFFF);
            }
            PxApkPacker.writeU16Le(out, c.registersSize); PxApkPacker.writeU16Le(out, c.insSize);
            PxApkPacker.writeU16Le(out, c.outsSize); PxApkPacker.writeU16Le(out, c.tries.size());
            PxApkPacker.writeU32Le(out, 0); PxApkPacker.writeU32Le(out, patched.length);
            for (int i = 0; i < patched.length; i++) PxApkPacker.writeU16Le(out, patched[i] & 0xFFFF);
            if (!c.tries.isEmpty()) {
                if ((patched.length & 1) != 0) PxApkPacker.writeU16Le(out, 0);
                List<DexTry> sorted = new ArrayList<DexTry>(c.tries);
                Collections.sort(sorted, new Comparator<DexTry>() {
                    @Override public int compare(DexTry a, DexTry b) { return Integer.compare(a.startUnit, b.startUnit); }
                });
                ByteArrayOutputStream handlers = new ByteArrayOutputStream();
                writeUleb128(handlers, sorted.size());
                int[] hOffs = new int[sorted.size()];
                for (int i = 0; i < sorted.size(); i++) {
                    hOffs[i] = handlers.size();
                    DexTry t = sorted.get(i);
                    if (t.catchType == null) { writeSleb128(handlers, 0); writeUleb128(handlers, t.handlerUnit); }
                    else { writeSleb128(handlers, 1); writeUleb128(handlers, typeIdx.get(t.catchType).intValue()); writeUleb128(handlers, t.handlerUnit); }
                }
                for (int i = 0; i < sorted.size(); i++) {
                    DexTry t = sorted.get(i);
                    PxApkPacker.writeU32Le(out, t.startUnit); PxApkPacker.writeU16Le(out, t.countUnits); PxApkPacker.writeU16Le(out, hOffs[i]);
                }
                out.write(handlers.toByteArray());
            }
        }

        private void writeClassData(ByteArrayOutputStream out, DexClassDef cd, final Map<String, Integer> fieldIdx,
                final Map<String, Integer> methodIdx, Map<DexMethodDef, Integer> codeOffMap) {
            List<DexFieldDef> sf = new ArrayList<DexFieldDef>(cd.staticFields), ifd = new ArrayList<DexFieldDef>(cd.instanceFields);
            Comparator<DexFieldDef> fCmp = new Comparator<DexFieldDef>() {
                @Override public int compare(DexFieldDef a, DexFieldDef b) { return Integer.compare(fieldIdx.get(a.ref.key).intValue(), fieldIdx.get(b.ref.key).intValue()); }
            };
            Collections.sort(sf, fCmp); Collections.sort(ifd, fCmp);
            List<DexMethodDef> dm = new ArrayList<DexMethodDef>(), vm = new ArrayList<DexMethodDef>();
            for (DexMethodDef m : cd.methods) { if (m.isDirect()) dm.add(m); else vm.add(m); }
            Comparator<DexMethodDef> mCmp = new Comparator<DexMethodDef>() {
                @Override public int compare(DexMethodDef a, DexMethodDef b) { return Integer.compare(methodIdx.get(a.ref.key).intValue(), methodIdx.get(b.ref.key).intValue()); }
            };
            Collections.sort(dm, mCmp); Collections.sort(vm, mCmp);
            writeUleb128(out, sf.size()); writeUleb128(out, ifd.size()); writeUleb128(out, dm.size()); writeUleb128(out, vm.size());
            int prev = 0;
            for (DexFieldDef f : sf) { int id = fieldIdx.get(f.ref.key).intValue(); writeUleb128(out, id - prev); writeUleb128(out, f.accessFlags); prev = id; }
            prev = 0;
            for (DexFieldDef f : ifd) { int id = fieldIdx.get(f.ref.key).intValue(); writeUleb128(out, id - prev); writeUleb128(out, f.accessFlags); prev = id; }
            prev = 0;
            for (DexMethodDef m : dm) { int id = methodIdx.get(m.ref.key).intValue(); writeUleb128(out, id - prev); writeUleb128(out, m.accessFlags); Integer co = codeOffMap.get(m); writeUleb128(out, co != null ? co.intValue() : 0); prev = id; }
            prev = 0;
            for (DexMethodDef m : vm) { int id = methodIdx.get(m.ref.key).intValue(); writeUleb128(out, id - prev); writeUleb128(out, m.accessFlags); Integer co = codeOffMap.get(m); writeUleb128(out, co != null ? co.intValue() : 0); prev = id; }
        }

        private static String joinTypes(String[] ts) { StringBuilder sb = new StringBuilder(); for (String t : ts) sb.append(t).append(','); return sb.toString(); }
        private static void align4(ByteArrayOutputStream o) { while ((o.size() & 3) != 0) o.write(0); }
        private static void writeUleb128(ByteArrayOutputStream o, int v) { int r = v; while ((r >>> 7) != 0) { o.write((r & 0x7F) | 0x80); r >>>= 7; } o.write(r & 0x7F); }
        private static void writeSleb128(ByteArrayOutputStream o, int v) {
            boolean more = true; int r = v;
            while (more) { int b = r & 0x7F; r >>= 7; if ((r == 0 && (b & 0x40) == 0) || (r == -1 && (b & 0x40) != 0)) more = false; else b |= 0x80; o.write(b); }
        }
        private static void writeMutf8(ByteArrayOutputStream o, String s) {
            writeUleb128(o, s.length());
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c != 0 && c <= 0x7F) o.write(c);
                else if (c <= 0x7FF) { o.write(0xC0 | ((c >> 6) & 0x1F)); o.write(0x80 | (c & 0x3F)); }
                else { o.write(0xE0 | ((c >> 12) & 0x0F)); o.write(0x80 | ((c >> 6) & 0x3F)); o.write(0x80 | (c & 0x3F)); }
            }
            o.write(0);
        }
    }

    static final class DexAsm {
        final DexWriter w;
        final DexCode c = new DexCode();
        private final Map<String, Integer> labels = new HashMap<String, Integer>();
        private final List<int[]> pendingJumps = new ArrayList<int[]>();
        private final List<String> pendingJumpLabels = new ArrayList<String>();

        DexAsm(DexWriter w, int regs, int ins) { this.w = w; this.c.registersSize = regs; this.c.insSize = ins; }
        void label(String name) { labels.put(name, Integer.valueOf(c.pos())); }

        void finish() {
            for (int i = 0; i < pendingJumps.size(); i++) {
                int[] jp = pendingJumps.get(i);
                Integer tgt = labels.get(pendingJumpLabels.get(i));
                if (tgt == null) throw new IllegalStateException("Missing DEX label: " + pendingJumpLabels.get(i));
                c.patch(jp[1], (tgt.intValue() - jp[0]) & 0xFFFF);
            }
        }

        void moveRes(int dst) { c.emit((dst << 8) | 0x0A); }
        void moveResWide(int dst) { c.emit((dst << 8) | 0x0B); }
        void moveResObj(int dst) { c.emit((dst << 8) | 0x0C); }
        void moveExc(int dst) { c.emit((dst << 8) | 0x0D); }
        void retVoid() { c.emit(0x000E); }
        void retInt(int r) { c.emit((r << 8) | 0x0F); }
        void retWide(int r) { c.emit((r << 8) | 0x10); }
        void retObj(int r) { c.emit((r << 8) | 0x11); }

        void constInt(int r, int val) {
            if (r < 16 && val >= -8 && val <= 7) c.emit(((val & 0xF) << 12) | (r << 8) | 0x12);
            else if (val >= -32768 && val <= 32767) { c.emit((r << 8) | 0x13); c.emit(val & 0xFFFF); }
            else { c.emit((r << 8) | 0x14); c.emit(val & 0xFFFF); c.emit((val >>> 16) & 0xFFFF); }
        }

        void constWide(int r, long val) {
            c.emit((r << 8) | 0x18);
            c.emit((int) (val & 0xFFFFL)); c.emit((int) ((val >>> 16) & 0xFFFFL));
            c.emit((int) ((val >>> 32) & 0xFFFFL)); c.emit((int) ((val >>> 48) & 0xFFFFL));
        }

        void constStr(int r, String s) { String k = w.addString(s); c.emit((r << 8) | 0x1A); c.emitRef(1, k); }
        void checkCast(int r, String typeDesc) { w.addType(typeDesc); c.emit((r << 8) | 0x1F); c.emitRef(2, typeDesc); }
        void instanceOf(int dst, int obj, String typeDesc) { w.addType(typeDesc); c.emit((obj << 12) | (dst << 8) | 0x20); c.emitRef(2, typeDesc); }
        void newInstance(int r, String typeDesc) { w.addType(typeDesc); c.emit((r << 8) | 0x22); c.emitRef(2, typeDesc); }
        void newArray(int dst, int lenReg, String arrTypeDesc) { w.addType(arrTypeDesc); c.emit((lenReg << 12) | (dst << 8) | 0x23); c.emitRef(2, arrTypeDesc); }
        void arrayLen(int dst, int arr) { c.emit(((arr & 0xF) << 12) | ((dst & 0xF) << 8) | 0x21); }
        void agetObj(int dst, int arr, int idx) { c.emit((dst << 8) | 0x46); c.emit((idx << 8) | arr); }
        void aputObj(int val, int arr, int idx) { c.emit((val << 8) | 0x4D); c.emit((idx << 8) | arr); }
        void aputInt(int val, int arr, int idx) { c.emit((val << 8) | 0x4B); c.emit((idx << 8) | arr); }
        void igetObj(int dst, int obj, String owner, String name, String type) { DexFieldKey fk = w.addField(owner, name, type); c.emit((obj << 12) | (dst << 8) | 0x54); c.emitRef(3, fk.key); }
        void iputObj(int val, int obj, String owner, String name, String type) { DexFieldKey fk = w.addField(owner, name, type); c.emit((obj << 12) | (val << 8) | 0x5B); c.emitRef(3, fk.key); }
        void sgetObj(int dst, String owner, String name, String type) { DexFieldKey fk = w.addField(owner, name, type); c.emit((dst << 8) | 0x62); c.emitRef(3, fk.key); }
        void sputObj(int val, String owner, String name, String type) { DexFieldKey fk = w.addField(owner, name, type); c.emit((val << 8) | 0x69); c.emitRef(3, fk.key); }
        void binLong(int op, int dst, int a, int b) { c.emit((dst << 8) | op); c.emit((b << 8) | a); }
        void cmpLong(int dst, int a, int b) { c.emit((dst << 8) | 0x31); c.emit((b << 8) | a); }
        void negLong(int dst, int src) { c.emit((src << 12) | (dst << 8) | 0x7D); }
        void bnotLong(int dst, int src) { c.emit(((src & 0xF) << 12) | ((dst & 0xF) << 8) | 0x7E); }
        void intToLong(int dst, int src) { c.emit(((src & 0xF) << 12) | ((dst & 0xF) << 8) | 0x81); }
        void longToInt(int dst, int src) { c.emit(((src & 0xF) << 12) | ((dst & 0xF) << 8) | 0x84); }
        void addInt(int dst, int a, int b) { c.emit(((dst & 0xFF) << 8) | 0x90); c.emit(((b & 0xFF) << 8) | (a & 0xFF)); }
        void moveObj(int dst, int src) { c.emit(((dst & 0xFF) << 8) | 0x08); c.emit(src & 0xFFFF); }
        void throwExc(int r) { c.emit(((r & 0xFF) << 8) | 0x27); }
        void ifNe(int a, int b, String lbl) { int ip = c.pos(); c.emit(((b & 0xF) << 12) | ((a & 0xF) << 8) | 0x33); int pp = c.pos(); c.emit(0); pendingJumps.add(new int[] { ip, pp }); pendingJumpLabels.add(lbl); }
        void constClass(int r, String typeDesc) { w.addType(typeDesc); c.emit(((r & 0xFF) << 8) | 0x1C); c.emitRef(2, typeDesc); }
        void sgetBool(int dst, String owner, String name) { DexFieldKey fk = w.addField(owner, name, "Z"); c.emit(((dst & 0xFF) << 8) | 0x63); c.emitRef(3, fk.key); }
        void sputBool(int val, String owner, String name) { DexFieldKey fk = w.addField(owner, name, "Z"); c.emit(((val & 0xFF) << 8) | 0x6A); c.emitRef(3, fk.key); }
        void longToFloat(int dst, int src) { c.emit(((src & 0xF) << 12) | ((dst & 0xF) << 8) | 0x85); }
        void addFloat(int dst, int a, int b) { c.emit(((dst & 0xFF) << 8) | 0xA6); c.emit(((b & 0xFF) << 8) | (a & 0xFF)); }
        void invokeRange(int op, String owner, String name, String ret, String[] params, int startReg, int count) {
            DexMethodKey mk = w.addMethod(owner, name, ret, params);
            c.ensureOuts(count);
            c.emit(((count & 0xFF) << 8) | (op & 0xFF));
            c.emitRef(4, mk.key);
            c.emit(startReg & 0xFFFF);
        }

        void gotoLabel(String lbl) { int ip = c.pos(); c.emit(0x0029); int pp = c.pos(); c.emit(0); pendingJumps.add(new int[] { ip, pp }); pendingJumpLabels.add(lbl); }
        void ifZ(int op, int reg, String lbl) { int ip = c.pos(); c.emit((reg << 8) | op); int pp = c.pos(); c.emit(0); pendingJumps.add(new int[] { ip, pp }); pendingJumpLabels.add(lbl); }
        void ifEq(int a, int b, String lbl) { int ip = c.pos(); c.emit((b << 12) | (a << 8) | 0x32); int pp = c.pos(); c.emit(0); pendingJumps.add(new int[] { ip, pp }); pendingJumpLabels.add(lbl); }
        void ifLt(int a, int b, String lbl) { int ip = c.pos(); c.emit(((b & 0xF) << 12) | ((a & 0xF) << 8) | 0x34); int pp = c.pos(); c.emit(0); pendingJumps.add(new int[] { ip, pp }); pendingJumpLabels.add(lbl); }
        void ifLe(int a, int b, String lbl) { int ip = c.pos(); c.emit(((b & 0xF) << 12) | ((a & 0xF) << 8) | 0x37); int pp = c.pos(); c.emit(0); pendingJumps.add(new int[] { ip, pp }); pendingJumpLabels.add(lbl); }
        void ifGe(int a, int b, String lbl) { int ip = c.pos(); c.emit(((b & 0xF) << 12) | ((a & 0xF) << 8) | 0x35); int pp = c.pos(); c.emit(0); pendingJumps.add(new int[] { ip, pp }); pendingJumpLabels.add(lbl); }
        void addIntLit8(int dst, int src, int lit8) { c.emit(((dst & 0xFF) << 8) | 0xD8); c.emit(((lit8 & 0xFF) << 8) | (src & 0xFF)); }

        void invoke(int op, String owner, String name, String ret, String[] params, int... regs) {
            DexMethodKey mk = w.addMethod(owner, name, ret, params);
            int cnt = regs == null ? 0 : regs.length;
            c.ensureOuts(cnt);
            int r0 = cnt > 0 ? regs[0] : 0, r1 = cnt > 1 ? regs[1] : 0;
            int r2 = cnt > 2 ? regs[2] : 0, r3 = cnt > 3 ? regs[3] : 0, r4 = cnt > 4 ? regs[4] : 0;
            c.emit((cnt << 12) | ((r4 & 0xF) << 8) | op);
            c.emitRef(4, mk.key);
            c.emit(((r3 & 0xF) << 12) | ((r2 & 0xF) << 8) | ((r1 & 0xF) << 4) | (r0 & 0xF));
        }

        void addTry(int startUnit, int endUnit, String catchType, int handlerUnit) {
            if (endUnit > startUnit) c.tries.add(new DexTry(startUnit, endUnit - startUnit, catchType, handlerUnit));
        }
    }
}