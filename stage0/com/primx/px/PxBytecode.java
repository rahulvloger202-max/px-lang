package com.primx.px;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PxBytecode {

    public static final int MAGIC = 0x50584231; // "PXB1"
    public static final int VERSION = 1;

    // Constant tags
    public static final int CONST_NULL = 0;
    public static final int CONST_BOOL = 1;
    public static final int CONST_INT = 2;
    public static final int CONST_DEC = 3;
    public static final int CONST_STR = 4;

    // Stack & Variable Opcodes
    public static final int OP_NOP = 0x00;
    public static final int OP_PUSH_CONST = 0x01;
    public static final int OP_POP = 0x02;
    public static final int OP_DUP = 0x03;
    public static final int OP_LOAD_VAR = 0x04;
    public static final int OP_STORE_VAR = 0x05;
    public static final int OP_DEF_LOCAL = 0x06;
    public static final int OP_PUSH_UNSET = 0x07;
    public static final int OP_JMP_NOT_UNSET = 0x08;

    // Arithmetic & Bitwise Opcodes
    public static final int OP_ADD = 0x10;
    public static final int OP_SUB = 0x11;
    public static final int OP_MUL = 0x12;
    public static final int OP_DIV = 0x13;
    public static final int OP_MOD = 0x14;
    public static final int OP_NEG = 0x15;
    public static final int OP_NOT = 0x16;
    public static final int OP_BIT_NOT = 0x17;
    public static final int OP_BIT_AND = 0x18;
    public static final int OP_BIT_OR = 0x19;
    public static final int OP_BIT_XOR = 0x1A;
    public static final int OP_SHL = 0x1B;
    public static final int OP_SHR = 0x1C;

    // Comparison Opcodes
    public static final int OP_EQ = 0x20;
    public static final int OP_NEQ = 0x21;
    public static final int OP_LT = 0x22;
    public static final int OP_LTE = 0x23;
    public static final int OP_GT = 0x24;
    public static final int OP_GTE = 0x25;
    public static final int OP_IN = 0x26;

    // Control Flow Opcodes
    public static final int OP_JMP = 0x30;
    public static final int OP_JMP_FALSE = 0x31;
    public static final int OP_JMP_TRUE = 0x32;
    public static final int OP_JMP_NOT_NULL = 0x33;

    // Data & Indexing Opcodes
    public static final int OP_MAKE_LIST = 0x40;
    public static final int OP_MAKE_MAP = 0x41;
    public static final int OP_MAKE_RANGE = 0x42;
    public static final int OP_GET_IDX = 0x43;
    public static final int OP_SET_IDX = 0x44;
    public static final int OP_SLICE = 0x45;
    public static final int OP_GET_PROP = 0x46;
    public static final int OP_SET_PROP = 0x47;
    public static final int OP_GET_PROP_SAFE = 0x48;
    public static final int OP_TO_ITER = 0x49;
    public static final int OP_ITER_LEN = 0x4A;

    // Calls, OOP & Closures
    public static final int OP_CALL = 0x50;
    public static final int OP_CALL_NAME = 0x51;
    public static final int OP_CALL_METHOD = 0x52;
    public static final int OP_CALL_MOD = 0x53;
    public static final int OP_NEW_OBJ = 0x54;
    public static final int OP_CALL_SUPER = 0x55;
    public static final int OP_MAKE_CLOSURE = 0x56;
    public static final int OP_EXEC_IF_FN = 0x57;
    public static final int OP_LOAD_THIS = 0x58;
    public static final int OP_LOAD_SUPER = 0x59;

    // Exceptions & Return
    public static final int OP_TRY_PUSH = 0x60;
    public static final int OP_TRY_POP = 0x61;
    public static final int OP_THROW = 0x62;
    public static final int OP_RET = 0x70;
    public static final int OP_HALT = 0x7F;

    private PxBytecode() {
    }

    public static final class Chunk {
        public int[] ops = new int[64];
        public int[] a1 = new int[64];
        public int[] a2 = new int[64];
        public int[] a3 = new int[64];
        public int[] lines = new int[64];
        public int size = 0;

        public int pos() {
            return size;
        }

        public int emit(int op, int arg1, int arg2, int arg3, int line) {
            if (size >= ops.length) {
                int cap = ops.length * 2;
                ops = Arrays.copyOf(ops, cap);
                a1 = Arrays.copyOf(a1, cap);
                a2 = Arrays.copyOf(a2, cap);
                a3 = Arrays.copyOf(a3, cap);
                lines = Arrays.copyOf(lines, cap);
            }
            int idx = size++;
            ops[idx] = op;
            a1[idx] = arg1;
            a2[idx] = arg2;
            a3[idx] = arg3;
            lines[idx] = line;
            return idx;
        }

        public int emit(int op, int arg1, int line) {
            return emit(op, arg1, 0, 0, line);
        }

        public int emit(int op, int line) {
            return emit(op, 0, 0, 0, line);
        }

        public void patchA1(int idx, int val) {
            a1[idx] = val;
        }

        void writeTo(DataOutputStream dos) throws IOException {
            dos.writeInt(size);
            for (int i = 0; i < size; i++) {
                dos.writeByte(ops[i]);
                dos.writeInt(a1[i]);
                dos.writeInt(a2[i]);
                dos.writeInt(a3[i]);
                dos.writeInt(lines[i]);
            }
        }

        static Chunk readFrom(DataInputStream dis) throws IOException {
            int n = dis.readInt();
            if (n < 0 || n > 2000000) throw new IOException("Corrupt chunk size: " + n);
            Chunk c = new Chunk();
            if (n > c.ops.length) {
                c.ops = new int[n];
                c.a1 = new int[n];
                c.a2 = new int[n];
                c.a3 = new int[n];
                c.lines = new int[n];
            }
            c.size = n;
            for (int i = 0; i < n; i++) {
                c.ops[i] = dis.readUnsignedByte();
                c.a1[i] = dis.readInt();
                c.a2[i] = dis.readInt();
                c.a3[i] = dis.readInt();
                c.lines[i] = dis.readInt();
            }
            return c;
        }
    }

    public static final class FnDef {
        public final String name;
        public final String ownerClass;
        public final String[] params;
        public final boolean isNative;
        public final boolean isShared;
        public final Chunk code;

        public FnDef(String name, String ownerClass, String[] params, boolean isNative, boolean isShared, Chunk code) {
            this.name = name == null ? "" : name;
            this.ownerClass = ownerClass == null ? "" : ownerClass;
            this.params = params == null ? new String[0] : params;
            this.isNative = isNative;
            this.isShared = isShared;
            this.code = code == null ? new Chunk() : code;
        }
    }

    public static final class ClassDef {
        public final String name;
        public final String superClass;
        public final String[] fields;
        public final Chunk fieldInit;
        public final int[] methodFnIds;

        public ClassDef(String name, String superClass, String[] fields, Chunk fieldInit, int[] methodFnIds) {
            this.name = name == null ? "" : name;
            this.superClass = superClass == null ? "" : superClass;
            this.fields = fields == null ? new String[0] : fields;
            this.fieldInit = fieldInit == null ? new Chunk() : fieldInit;
            this.methodFnIds = methodFnIds == null ? new int[0] : methodFnIds;
        }
    }

    public static final class Module {
        public String appName = "PrimX";
        public String targetMode = "app";
        public boolean strictMode = false;
        public final List<String> permissions = new ArrayList<String>();
        public final List<String> deniedPermissions = new ArrayList<String>();
        public final java.util.Map<String, String> javaImports = new java.util.LinkedHashMap<String, String>();
        public final List<Object> constants = new ArrayList<Object>();
        private final Map<String, Integer> constIndex = new HashMap<String, Integer>();
        public Chunk topLevel = new Chunk();
        public final List<FnDef> functions = new ArrayList<FnDef>();
        public final List<ClassDef> classes = new ArrayList<ClassDef>();

        public int addConst(Object val) {
            String key;
            if (val == null) key = "N:";
            else if (val instanceof Boolean) key = "B:" + val;
            else if (val instanceof Long) key = "I:" + val;
            else if (val instanceof Double) key = "D:" + Double.doubleToRawLongBits(((Double) val).doubleValue());
            else key = "S:" + val;
            Integer existing = constIndex.get(key);
            if (existing != null) return existing.intValue();
            int idx = constants.size();
            constants.add(val);
            constIndex.put(key, Integer.valueOf(idx));
            return idx;
        }

        public byte[] toBytes() throws IOException {
            ByteArrayOutputStream bos = new ByteArrayOutputStream(2048);
            DataOutputStream dos = new DataOutputStream(bos);
            dos.writeInt(MAGIC);
            dos.writeInt(VERSION);
            writeStr(dos, appName);
            writeStr(dos, targetMode);
            dos.writeBoolean(strictMode);
            writeStrList(dos, permissions);
            writeStrList(dos, deniedPermissions);
            dos.writeInt(javaImports.size());
            for (java.util.Map.Entry<String, String> ji : javaImports.entrySet()) {
                writeStr(dos, ji.getKey());
                writeStr(dos, ji.getValue());
            }

            dos.writeInt(constants.size());
            for (int i = 0; i < constants.size(); i++) {
                Object c = constants.get(i);
                if (c == null) {
                    dos.writeByte(CONST_NULL);
                } else if (c instanceof Boolean) {
                    dos.writeByte(CONST_BOOL);
                    dos.writeBoolean(((Boolean) c).booleanValue());
                } else if (c instanceof Long) {
                    dos.writeByte(CONST_INT);
                    dos.writeLong(((Long) c).longValue());
                } else if (c instanceof Double) {
                    dos.writeByte(CONST_DEC);
                    dos.writeDouble(((Double) c).doubleValue());
                } else {
                    dos.writeByte(CONST_STR);
                    writeStr(dos, String.valueOf(c));
                }
            }

            topLevel.writeTo(dos);

            dos.writeInt(functions.size());
            for (int i = 0; i < functions.size(); i++) {
                FnDef f = functions.get(i);
                writeStr(dos, f.name);
                writeStr(dos, f.ownerClass);
                dos.writeInt(f.params.length);
                for (int p = 0; p < f.params.length; p++) writeStr(dos, f.params[p]);
                dos.writeBoolean(f.isNative);
                dos.writeBoolean(f.isShared);
                f.code.writeTo(dos);
            }

            dos.writeInt(classes.size());
            for (int i = 0; i < classes.size(); i++) {
                ClassDef cd = classes.get(i);
                writeStr(dos, cd.name);
                writeStr(dos, cd.superClass);
                dos.writeInt(cd.fields.length);
                for (int f = 0; f < cd.fields.length; f++) writeStr(dos, cd.fields[f]);
                cd.fieldInit.writeTo(dos);
                dos.writeInt(cd.methodFnIds.length);
                for (int m = 0; m < cd.methodFnIds.length; m++) dos.writeInt(cd.methodFnIds[m]);
            }

            dos.flush();
            return bos.toByteArray();
        }

        public static Module fromBytes(byte[] raw) throws IOException {
            if (raw == null || raw.length < 8) throw new IOException("Invalid PXB bytecode");
            DataInputStream dis = new DataInputStream(new ByteArrayInputStream(raw));
            int magic = dis.readInt();
            if (magic != MAGIC) throw new IOException("Bad PXB magic header");
            int ver = dis.readInt();
            if (ver != VERSION) throw new IOException("Unsupported PXB version: " + ver);

            Module m = new Module();
            m.appName = readStr(dis);
            m.targetMode = readStr(dis);
            m.strictMode = dis.readBoolean();
            readStrList(dis, m.permissions);
            readStrList(dis, m.deniedPermissions);
            int jCount = dis.readInt();
            for (int i = 0; i < jCount; i++) {
                m.javaImports.put(readStr(dis), readStr(dis));
            }

            int cCount = dis.readInt();
            for (int i = 0; i < cCount; i++) {
                int tag = dis.readUnsignedByte();
                if (tag == CONST_NULL) m.constants.add(null);
                else if (tag == CONST_BOOL) m.constants.add(Boolean.valueOf(dis.readBoolean()));
                else if (tag == CONST_INT) m.constants.add(Long.valueOf(dis.readLong()));
                else if (tag == CONST_DEC) m.constants.add(Double.valueOf(dis.readDouble()));
                else m.constants.add(readStr(dis));
            }

            m.topLevel = Chunk.readFrom(dis);

            int fCount = dis.readInt();
            for (int i = 0; i < fCount; i++) {
                String fn = readStr(dis);
                String oc = readStr(dis);
                int pLen = dis.readInt();
                String[] ps = new String[pLen];
                for (int p = 0; p < pLen; p++) ps[p] = readStr(dis);
                boolean isNat = dis.readBoolean();
                boolean isSh = dis.readBoolean();
                Chunk code = Chunk.readFrom(dis);
                m.functions.add(new FnDef(fn, oc, ps, isNat, isSh, code));
            }

            int clsCount = dis.readInt();
            for (int i = 0; i < clsCount; i++) {
                String cn = readStr(dis);
                String sc = readStr(dis);
                int fldLen = dis.readInt();
                String[] flds = new String[fldLen];
                for (int f = 0; f < fldLen; f++) flds[f] = readStr(dis);
                Chunk fInit = Chunk.readFrom(dis);
                int mLen = dis.readInt();
                int[] mIds = new int[mLen];
                for (int k = 0; k < mLen; k++) mIds[k] = dis.readInt();
                m.classes.add(new ClassDef(cn, sc, flds, fInit, mIds));
            }
            return m;
        }

        private static void writeStr(DataOutputStream dos, String s) throws IOException {
            byte[] b = (s == null ? "" : s).getBytes(StandardCharsets.UTF_8);
            dos.writeInt(b.length);
            dos.write(b);
        }

        private static String readStr(DataInputStream dis) throws IOException {
            int len = dis.readInt();
            if (len < 0 || len > 16777216) throw new IOException("Corrupt string length: " + len);
            byte[] b = new byte[len];
            dis.readFully(b);
            return new String(b, StandardCharsets.UTF_8);
        }

        private static void writeStrList(DataOutputStream dos, List<String> list) throws IOException {
            dos.writeInt(list.size());
            for (int i = 0; i < list.size(); i++) writeStr(dos, list.get(i));
        }

        private static void readStrList(DataInputStream dis, List<String> out) throws IOException {
            int n = dis.readInt();
            for (int i = 0; i < n; i++) out.add(readStr(dis));
        }
    }
}