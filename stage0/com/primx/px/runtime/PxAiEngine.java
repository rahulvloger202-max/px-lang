package com.primx.px.runtime;

import com.primx.px.*;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

public final class PxAiEngine {

    private static final int MAGIC_AI = 0x50584149; // PXAI

    public static final class PxTensor {
        public final int rows;
        public final int cols;
        public final float[] data;

        public PxTensor(int rows, int cols) {
            this.rows = Math.max(1, rows);
            this.cols = Math.max(1, cols);
            this.data = new float[this.rows * this.cols];
        }

        public PxTensor(int rows, int cols, float[] data) {
            this.rows = Math.max(1, rows);
            this.cols = Math.max(1, cols);
            this.data = data;
        }

        public int size() {
            return data.length;
        }

        @Override
        public String toString() {
            return "Tensor(" + rows + "x" + cols + ")";
        }
    }

    public static final class PxMlp {
        public final int[] dims;
        public final int actCode; // 0=tanh, 1=relu, 2=sigmoid
        public final float lr;
        public int step = 0;
        public final float[][] W;
        public final float[][] b;
        public final float[][] mW;
        public final float[][] vW;
        public final float[][] mb;
        public final float[][] vb;

        public PxMlp(int[] dims, int actCode, float lr, long seed) {
            this.dims = dims;
            this.actCode = actCode;
            this.lr = lr;
            int L = dims.length - 1;
            this.W = new float[L][];
            this.b = new float[L][];
            this.mW = new float[L][];
            this.vW = new float[L][];
            this.mb = new float[L][];
            this.vb = new float[L][];
            Random rng = new Random(seed);
            for (int l = 0; l < L; l++) {
                int in = dims[l], out = dims[l + 1];
                W[l] = new float[out * in];
                b[l] = new float[out];
                mW[l] = new float[out * in];
                vW[l] = new float[out * in];
                mb[l] = new float[out];
                vb[l] = new float[out];
                float scale = (float) Math.sqrt((actCode == 1 ? 2.0 : 1.5) / (in + out));
                for (int k = 0; k < W[l].length; k++) {
                    W[l][k] = (float) (rng.nextGaussian() * scale);
                }
            }
        }

        public float[] forward(float[] x) {
            float[] cur = x;
            int L = W.length;
            for (int l = 0; l < L; l++) {
                int in = dims[l], out = dims[l + 1];
                float[] w = W[l], bias = b[l];
                float[] next = new float[out];
                boolean isHidden = (l < L - 1);
                for (int o = 0; o < out; o++) {
                    float acc = bias[o];
                    int row = o * in;
                    for (int i = 0; i < in; i++) acc += w[row + i] * cur[i];
                    next[o] = isHidden ? activate(acc, actCode) : acc;
                }
                cur = next;
            }
            return cur;
        }

        public double train(float[][] xs, float[][] ys, int epochs) {
            int n = Math.min(xs.length, ys.length);
            if (n <= 0) return 0.0;
            int L = W.length;
            int outLast = dims[L];
            float[][] z = new float[L][];
            float[][] a = new float[L][];
            float[][] delta = new float[L][];
            float[][] gW = new float[L][];
            float[][] gb = new float[L][];
            for (int l = 0; l < L; l++) {
                int in = dims[l], out = dims[l + 1];
                z[l] = new float[out];
                a[l] = new float[out];
                delta[l] = new float[out];
                gW[l] = new float[out * in];
                gb[l] = new float[out];
            }

            final float beta1 = 0.9f, beta2 = 0.999f, eps = 1e-8f, wd = 1e-4f;
            final float invDen = 2.0f / (float) (n * outLast);
            double lastLoss = 0.0;

            for (int ep = 0; ep < epochs; ep++) {
                for (int l = 0; l < L; l++) {
                    Arrays.fill(gW[l], 0f);
                    Arrays.fill(gb[l], 0f);
                }
                double lossSum = 0.0;

                for (int s = 0; s < n; s++) {
                    float[] prev = xs[s];
                    for (int l = 0; l < L; l++) {
                        int in = dims[l], out = dims[l + 1];
                        float[] w = W[l], bias = b[l], zl = z[l], al = a[l];
                        boolean isHidden = (l < L - 1);
                        for (int o = 0; o < out; o++) {
                            float acc = bias[o];
                            int row = o * in;
                            for (int i = 0; i < in; i++) acc += w[row + i] * prev[i];
                            zl[o] = acc;
                            al[o] = isHidden ? activate(acc, actCode) : acc;
                        }
                        prev = al;
                    }

                    float[] outAct = a[L - 1];
                    float[] target = ys[s];
                    float[] dLast = delta[L - 1];
                    for (int o = 0; o < outLast; o++) {
                        float diff = outAct[o] - target[o];
                        lossSum += (double) diff * (double) diff;
                        dLast[o] = diff * invDen;
                    }

                    for (int l = L - 1; l >= 0; l--) {
                        int in = dims[l], out = dims[l + 1];
                        float[] dl = delta[l], gwl = gW[l], gbl = gb[l];
                        float[] prevAct = (l == 0) ? xs[s] : a[l - 1];
                        for (int o = 0; o < out; o++) {
                            float d = dl[o];
                            gbl[o] += d;
                            int row = o * in;
                            for (int i = 0; i < in; i++) gwl[row + i] += d * prevAct[i];
                        }
                        if (l > 0) {
                            float[] dPrev = delta[l - 1];
                            Arrays.fill(dPrev, 0f);
                            float[] w = W[l];
                            for (int o = 0; o < out; o++) {
                                float d = dl[o];
                                int row = o * in;
                                for (int i = 0; i < in; i++) dPrev[i] += d * w[row + i];
                            }
                            float[] zp = z[l - 1], ap = a[l - 1];
                            for (int i = 0; i < in; i++) {
                                dPrev[i] *= activateDeriv(zp[i], ap[i], actCode);
                            }
                        }
                    }
                }

                step++;
                float bc1 = 1.0f - (float) Math.pow(beta1, step);
                float bc2 = 1.0f - (float) Math.pow(beta2, step);
                float stepLr = lr * (float) Math.sqrt(bc2) / bc1;

                for (int l = 0; l < L; l++) {
                    float[] w = W[l], mw = mW[l], vw = vW[l], g = gW[l];
                    for (int k = 0; k < w.length; k++) {
                        float gk = g[k];
                        float mk = beta1 * mw[k] + (1.0f - beta1) * gk;
                        float vk = beta2 * vw[k] + (1.0f - beta2) * gk * gk;
                        mw[k] = mk;
                        vw[k] = vk;
                        w[k] -= stepLr * (mk / ((float) Math.sqrt(vk) + eps) + wd * w[k]);
                    }
                    float[] bias = b[l], mbL = mb[l], vbL = vb[l], gbl = gb[l];
                    for (int k = 0; k < bias.length; k++) {
                        float gk = gbl[k];
                        float mk = beta1 * mbL[k] + (1.0f - beta1) * gk;
                        float vk = beta2 * vbL[k] + (1.0f - beta2) * gk * gk;
                        mbL[k] = mk;
                        vbL[k] = vk;
                        bias[k] -= stepLr * (mk / ((float) Math.sqrt(vk) + eps));
                    }
                }
                lastLoss = lossSum / (double) (n * outLast);
            }
            return lastLoss;
        }

        @Override
        public String toString() {
            return "PxMlp" + Arrays.toString(dims) + "(step=" + step + ")";
        }
    }

    private PxAiEngine() {}

    public static Object dispatch(String rawM, List<Object> a) {
        if (rawM == null) return PxVm.NOT_HANDLED;
        Object tr = PxTransformerEngine.dispatch(rawM, a);
        if (tr != PxVm.NOT_HANDLED) return tr;
        String m = normMethod(rawM);

        if ("zeros".equals(m) && a.size() >= 1) {
            int r = (int) Math.max(1L, PxVm.toLong(a.get(0)));
            int c = a.size() >= 2 ? (int) Math.max(1L, PxVm.toLong(a.get(1))) : 1;
            return new PxTensor(r, c);
        }
        if ("ones".equals(m) && a.size() >= 1) {
            int r = (int) Math.max(1L, PxVm.toLong(a.get(0)));
            int c = a.size() >= 2 ? (int) Math.max(1L, PxVm.toLong(a.get(1))) : 1;
            PxTensor t = new PxTensor(r, c);
            Arrays.fill(t.data, 1.0f);
            return t;
        }
        if ("rand".equals(m) && a.size() >= 1) {
            int r = (int) Math.max(1L, PxVm.toLong(a.get(0)));
            int c = a.size() >= 2 ? (int) Math.max(1L, PxVm.toLong(a.get(1))) : 1;
            float scale = a.size() >= 3 ? (float) PxVm.toDouble(a.get(2)) : 1.0f;
            long seed = a.size() >= 4 ? PxVm.toLong(a.get(3)) : System.nanoTime();
            PxTensor t = new PxTensor(r, c);
            Random rng = new Random(seed);
            for (int i = 0; i < t.data.length; i++) t.data[i] = (rng.nextFloat() * 2.0f - 1.0f) * scale;
            return t;
        }
        if ("tensor".equals(m) && !a.isEmpty()) {
            if (a.size() == 1) return toTensor(a.get(0));
            int r = (int) Math.max(1L, PxVm.toLong(a.get(0)));
            int c = (int) Math.max(1L, PxVm.toLong(a.get(1)));
            PxTensor t = new PxTensor(r, c);
            if (a.size() >= 3) {
                Object src = a.get(2);
                if (src instanceof List) {
                    List<?> ls = (List<?>) src;
                    int lim = Math.min(t.data.length, ls.size());
                    for (int i = 0; i < lim; i++) t.data[i] = (float) PxVm.toDouble(ls.get(i));
                } else {
                    Arrays.fill(t.data, (float) PxVm.toDouble(src));
                }
            }
            return t;
        }
        if ("fromList".equals(m) && !a.isEmpty()) return toTensor(a.get(0));
        if ("toList".equals(m) && !a.isEmpty()) return tensorToList(toTensor(a.get(0)));
        if ("shape".equals(m) && !a.isEmpty()) {
            PxTensor t = toTensor(a.get(0));
            PxVm.PxList out = new PxVm.PxList(2);
            out.add(Long.valueOf(t.rows));
            out.add(Long.valueOf(t.cols));
            return out;
        }
        if ("item".equals(m) && !a.isEmpty()) {
            PxTensor t = toTensor(a.get(0));
            int idx = a.size() >= 2 ? (int) PxVm.toLong(a.get(1)) : 0;
            if (idx < 0 || idx >= t.data.length) return Double.valueOf(0.0);
            return Double.valueOf(t.data[idx]);
        }
        if ("sum".equals(m) && !a.isEmpty()) {
            PxTensor t = toTensor(a.get(0));
            double s = 0.0;
            for (int i = 0; i < t.data.length; i++) s += t.data[i];
            return Double.valueOf(s);
        }
        if ("mean".equals(m) && !a.isEmpty()) {
            PxTensor t = toTensor(a.get(0));
            double s = 0.0;
            for (int i = 0; i < t.data.length; i++) s += t.data[i];
            return Double.valueOf(t.data.length == 0 ? 0.0 : (s / t.data.length));
        }
        if ("matmul".equals(m) && a.size() >= 2) {
            if (a.get(0) instanceof PxTensor || a.get(1) instanceof PxTensor) {
                return matmulTiled(toTensor(a.get(0)), toTensor(a.get(1)));
            }
            return PxVm.NOT_HANDLED;
        }
        if (("add".equals(m) || "sub".equals(m) || "mul".equals(m)) && a.size() >= 2) {
            if (a.get(0) instanceof PxTensor || a.get(1) instanceof PxTensor) {
                PxTensor x = toTensor(a.get(0)), y = toTensor(a.get(1));
                int n = Math.min(x.data.length, y.data.length);
                PxTensor out = new PxTensor(x.rows, x.cols);
                int op = "add".equals(m) ? 0 : ("sub".equals(m) ? 1 : 2);
                for (int i = 0; i < n; i++) {
                    out.data[i] = op == 0 ? (x.data[i] + y.data[i])
                            : (op == 1 ? (x.data[i] - y.data[i]) : (x.data[i] * y.data[i]));
                }
                return out;
            }
            return PxVm.NOT_HANDLED;
        }
        if ("scale".equals(m) && a.size() >= 2 && a.get(0) instanceof PxTensor) {
            PxTensor x = (PxTensor) a.get(0);
            float k = (float) PxVm.toDouble(a.get(1));
            PxTensor out = new PxTensor(x.rows, x.cols);
            for (int i = 0; i < x.data.length; i++) out.data[i] = x.data[i] * k;
            return out;
        }
        if (("relu".equals(m) || "sigmoid".equals(m) || "tanh".equals(m)) && !a.isEmpty() && a.get(0) instanceof PxTensor) {
            PxTensor x = (PxTensor) a.get(0);
            int code = "tanh".equals(m) ? 0 : ("relu".equals(m) ? 1 : 2);
            PxTensor out = new PxTensor(x.rows, x.cols);
            for (int i = 0; i < x.data.length; i++) out.data[i] = activate(x.data[i], code);
            return out;
        }
        if ("softmax".equals(m) && !a.isEmpty() && a.get(0) instanceof PxTensor) {
            PxTensor x = (PxTensor) a.get(0);
            PxTensor out = new PxTensor(x.rows, x.cols);
            float mx = x.data[0];
            for (int i = 1; i < x.data.length; i++) if (x.data[i] > mx) mx = x.data[i];
            double sum = 0.0;
            for (int i = 0; i < x.data.length; i++) {
                float e = (float) Math.exp(x.data[i] - mx);
                out.data[i] = e;
                sum += e;
            }
            if (sum > 0.0) {
                float inv = (float) (1.0 / sum);
                for (int i = 0; i < out.data.length; i++) out.data[i] *= inv;
            }
            return out;
        }
        if ("cosine".equals(m) && a.size() >= 2) {
            float[] x = toFlatFloats(a.get(0)), y = toFlatFloats(a.get(1));
            return Double.valueOf(cosineSim(x, y));
        }
        if ("embed".equals(m) && !a.isEmpty()) {
            String txt = PxVm.toStr(a.get(0));
            int dim = a.size() >= 2 ? (int) Math.max(8L, Math.min(2048L, PxVm.toLong(a.get(1)))) : 128;
            return new PxTensor(1, dim, embedText(txt, dim));
        }
        if ("mlp".equals(m) && !a.isEmpty() && a.get(0) instanceof List) {
            List<?> ls = (List<?>) a.get(0);
            if (ls.size() < 2) return null;
            int[] dims = new int[ls.size()];
            for (int i = 0; i < ls.size(); i++) dims[i] = (int) Math.max(1L, PxVm.toLong(ls.get(i)));
            String actStr = a.size() >= 2 ? PxVm.toStr(a.get(1)).trim().toLowerCase(Locale.US) : "tanh";
            int actCode = "relu".equals(actStr) ? 1 : ("sigmoid".equals(actStr) ? 2 : 0);
            float lr = a.size() >= 3 ? (float) PxVm.toDouble(a.get(2)) : 0.02f;
            long seed = a.size() >= 4 ? PxVm.toLong(a.get(3)) : 42L;
            return new PxMlp(dims, actCode, lr, seed);
        }
        if ("train".equals(m) && a.size() >= 3 && a.get(0) instanceof PxMlp) {
            PxMlp net = (PxMlp) a.get(0);
            float[][] xs = toBatch2D(a.get(1), net.dims[0]);
            float[][] ys = toBatch2D(a.get(2), net.dims[net.dims.length - 1]);
            int epochs = a.size() >= 4 ? (int) Math.max(1L, PxVm.toLong(a.get(3))) : 200;
            return Double.valueOf(net.train(xs, ys, epochs));
        }
        if ("predict".equals(m) && a.size() >= 2 && a.get(0) instanceof PxMlp) {
            PxMlp net = (PxMlp) a.get(0);
            float[] in = toFlatFloats(a.get(1));
            float[] padded = new float[net.dims[0]];
            System.arraycopy(in, 0, padded, 0, Math.min(in.length, padded.length));
            float[] out = net.forward(padded);
            PxVm.PxList res = new PxVm.PxList(out.length);
            for (int i = 0; i < out.length; i++) res.add(Double.valueOf(out[i]));
            return res;
        }
        if ("save".equals(m) && a.size() >= 2 && a.get(0) instanceof PxMlp) {
            return Boolean.valueOf(saveMlp((PxMlp) a.get(0), PxVm.toStr(a.get(1))));
        }
        if ("load".equals(m) && !a.isEmpty()) {
            return loadMlp(PxVm.toStr(a.get(0)));
        }
        return PxVm.NOT_HANDLED;
    }

    private static String normMethod(String m) {
        if ("shunya".equals(m)) return "zeros";
        if ("ek".equals(m)) return "ones";
        if ("andaza".equals(m)) return "rand";
        if ("patra".equals(m)) return "tensor";
        if ("soochiSe".equals(m)) return "fromList";
        if ("soochi".equals(m)) return "toList";
        if ("aakar".equals(m)) return "shape";
        if ("maan".equals(m)) return "item";
        if ("kul".equals(m)) return "sum";
        if ("ausat".equals(m)) return "mean";
        if ("guna".equals(m)) return "matmul";
        if ("jod".equals(m)) return "add";
        if ("ghata".equals(m)) return "sub";
        if ("bhaagGuna".equals(m)) return "mul";
        if ("nap".equals(m)) return "scale";
        if ("samaanta".equals(m)) return "cosine";
        if ("ankit".equals(m)) return "embed";
        if ("jaal".equals(m)) return "mlp";
        if ("sikhao".equals(m)) return "train";
        if ("batao".equals(m)) return "predict";
        if ("bachao".equals(m)) return "save";
        if ("kholo".equals(m)) return "load";
        return m;
    }

    private static final int MM_THREADS = Math.min(4, Math.max(2, Runtime.getRuntime().availableProcessors()));
    private static final ExecutorService MATMUL_POOL = Executors.newFixedThreadPool(MM_THREADS, new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "px-gemm");
            t.setDaemon(true);
            return t;
        }
    });

    private static void matmulRows(float[] a, int aCols, float[] b, float[] c, int K, int N, int rStart, int rEnd) {
        final int BS = 32;
        final int n4 = N & ~3;
        for (int i0 = rStart; i0 < rEnd; i0 += BS) {
            int iMax = Math.min(i0 + BS, rEnd);
            for (int k0 = 0; k0 < K; k0 += BS) {
                int kMax = Math.min(k0 + BS, K);
                for (int i = i0; i < iMax; i++) {
                    int aRow = i * aCols;
                    int cRow = i * N;
                    for (int k = k0; k < kMax; k++) {
                        float aik = a[aRow + k];
                        if (aik == 0f) continue;
                        int bRow = k * N;
                        int j = 0;
                        for (; j < n4; j += 4) {
                            c[cRow + j] += aik * b[bRow + j];
                            c[cRow + j + 1] += aik * b[bRow + j + 1];
                            c[cRow + j + 2] += aik * b[bRow + j + 2];
                            c[cRow + j + 3] += aik * b[bRow + j + 3];
                        }
                        for (; j < N; j++) {
                            c[cRow + j] += aik * b[bRow + j];
                        }
                    }
                }
            }
        }
    }

    public static PxTensor matmulTiled(PxTensor A, PxTensor B) {
        final int M = A.rows, K = Math.min(A.cols, B.rows), N = B.cols;
        final PxTensor C = new PxTensor(M, N);
        final float[] a = A.data, b = B.data, c = C.data;
        final int aCols = A.cols;
        long ops = (long) M * (long) K * (long) N;
        if (M < 64 || ops < 262144L) {
            matmulRows(a, aCols, b, c, K, N, 0, M);
            return C;
        }
        final int parts = Math.min(MM_THREADS, M);
        final int chunk = (M + parts - 1) / parts;
        final CountDownLatch latch = new CountDownLatch(parts);
        for (int p = 0; p < parts; p++) {
            final int rs = p * chunk;
            final int re = Math.min(M, rs + chunk);
            if (rs >= re) {
                latch.countDown();
                continue;
            }
            MATMUL_POOL.execute(new Runnable() {
                @Override
                public void run() {
                    try { matmulRows(a, aCols, b, c, K, N, rs, re); }
                    finally { latch.countDown(); }
                }
            });
        }
        try { latch.await(); } catch (InterruptedException ignored) {}
        return C;
    }

    public static float[] embedText(String raw, int dim) {
        float[] v = new float[dim];
        String s = (raw == null ? "" : raw).toLowerCase(Locale.US).trim();
        if (s.isEmpty()) return v;
        String[] words = s.split("[^a-z0-9_]+");
        for (int wi = 0; wi < words.length; wi++) {
            String w = words[wi];
            if (w.isEmpty()) continue;
            addHashFeature(v, "w:" + w, 2.0f);
            if (w.length() >= 3) {
                for (int i = 0; i <= w.length() - 3; i++) {
                    addHashFeature(v, "g:" + w.substring(i, i + 3), 1.0f);
                }
            }
        }
        normalizeInPlace(v);
        return v;
    }

    private static void addHashFeature(float[] v, String tok, float weight) {
        int h = 0x811C9DC5;
        for (int i = 0; i < tok.length(); i++) {
            h ^= tok.charAt(i);
            h *= 0x01000193;
        }
        int idx = (h & 0x7FFFFFFF) % v.length;
        float sign = ((h >>> 31) == 0) ? 1.0f : -1.0f;
        v[idx] += sign * weight;
    }

    public static void normalizeInPlace(float[] v) {
        double ss = 0.0;
        for (int i = 0; i < v.length; i++) ss += (double) v[i] * (double) v[i];
        if (ss > 1e-12) {
            float inv = (float) (1.0 / Math.sqrt(ss));
            for (int i = 0; i < v.length; i++) v[i] *= inv;
        }
    }

    public static double cosineSim(float[] x, float[] y) {
        int n = Math.min(x.length, y.length);
        double dot = 0.0, nx = 0.0, ny = 0.0;
        for (int i = 0; i < n; i++) {
            double vx = x[i], vy = y[i];
            dot += vx * vy;
            nx += vx * vx;
            ny += vy * vy;
        }
        double den = Math.sqrt(nx) * Math.sqrt(ny);
        return den == 0.0 ? 0.0 : (dot / den);
    }

    public static float[] toFlatFloats(Object obj) {
        if (obj instanceof PxTensor) return ((PxTensor) obj).data;
        if (obj instanceof List) {
            List<?> ls = (List<?>) obj;
            float[] out = new float[ls.size()];
            for (int i = 0; i < ls.size(); i++) out[i] = (float) PxVm.toDouble(ls.get(i));
            return out;
        }
        return new float[] { (float) PxVm.toDouble(obj) };
    }

    public static PxTensor toTensor(Object obj) {
        if (obj instanceof PxTensor) return (PxTensor) obj;
        if (obj instanceof List) {
            List<?> ls = (List<?>) obj;
            if (ls.isEmpty()) return new PxTensor(1, 1);
            if (ls.get(0) instanceof List) {
                int r = ls.size();
                int c = Math.max(1, ((List<?>) ls.get(0)).size());
                PxTensor t = new PxTensor(r, c);
                for (int i = 0; i < r; i++) {
                    Object rowObj = ls.get(i);
                    if (rowObj instanceof List) {
                        List<?> row = (List<?>) rowObj;
                        int lim = Math.min(c, row.size());
                        for (int j = 0; j < lim; j++) t.data[i * c + j] = (float) PxVm.toDouble(row.get(j));
                    }
                }
                return t;
            }
            PxTensor t = new PxTensor(1, ls.size());
            for (int i = 0; i < ls.size(); i++) t.data[i] = (float) PxVm.toDouble(ls.get(i));
            return t;
        }
        PxTensor t = new PxTensor(1, 1);
        t.data[0] = (float) PxVm.toDouble(obj);
        return t;
    }

    private static PxVm.PxList tensorToList(PxTensor t) {
        if (t.rows == 1) {
            PxVm.PxList out = new PxVm.PxList(t.cols);
            for (int i = 0; i < t.cols; i++) out.add(Double.valueOf(t.data[i]));
            return out;
        }
        PxVm.PxList mat = new PxVm.PxList(t.rows);
        for (int r = 0; r < t.rows; r++) {
            PxVm.PxList row = new PxVm.PxList(t.cols);
            int base = r * t.cols;
            for (int c = 0; c < t.cols; c++) row.add(Double.valueOf(t.data[base + c]));
            mat.add(row);
        }
        return mat;
    }

    private static float[][] toBatch2D(Object obj, int width) {
        if (obj instanceof PxTensor) {
            PxTensor t = (PxTensor) obj;
            float[][] out = new float[t.rows][width];
            int lim = Math.min(t.cols, width);
            for (int r = 0; r < t.rows; r++) {
                System.arraycopy(t.data, r * t.cols, out[r], 0, lim);
            }
            return out;
        }
        if (obj instanceof List) {
            List<?> ls = (List<?>) obj;
            float[][] out = new float[ls.size()][width];
            for (int r = 0; r < ls.size(); r++) {
                Object rowObj = ls.get(r);
                if (rowObj instanceof List) {
                    List<?> row = (List<?>) rowObj;
                    int lim = Math.min(row.size(), width);
                    for (int c = 0; c < lim; c++) out[r][c] = (float) PxVm.toDouble(row.get(c));
                } else {
                    out[r][0] = (float) PxVm.toDouble(rowObj);
                }
            }
            return out;
        }
        return new float[0][width];
    }

    private static float activate(float x, int code) {
        if (code == 1) return x > 0f ? x : 0f;
        if (code == 2) return (float) (1.0 / (1.0 + Math.exp(-x)));
        return (float) Math.tanh(x);
    }

    private static float activateDeriv(float z, float a, int code) {
        if (code == 1) return z > 0f ? 1f : 0f;
        if (code == 2) return a * (1.0f - a);
        return 1.0f - a * a;
    }

    private static boolean saveMlp(PxMlp net, String path) {
        DataOutputStream dos = null;
        try {
            File f = new File(path);
            if (f.getParentFile() != null && !f.getParentFile().exists()) f.getParentFile().mkdirs();
            dos = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f)));
            dos.writeInt(MAGIC_AI);
            dos.writeInt(1);
            dos.writeInt(net.actCode);
            dos.writeFloat(net.lr);
            dos.writeInt(net.step);
            dos.writeInt(net.dims.length);
            for (int d : net.dims) dos.writeInt(d);
            for (int l = 0; l < net.W.length; l++) {
                for (float v : net.W[l]) dos.writeFloat(v);
                for (float v : net.b[l]) dos.writeFloat(v);
            }
            dos.flush();
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            if (dos != null) try { dos.close(); } catch (Throwable ignored) {}
        }
    }

    private static PxMlp loadMlp(String path) {
        DataInputStream dis = null;
        try {
            File f = new File(path);
            if (!f.isFile()) return null;
            dis = new DataInputStream(new BufferedInputStream(new FileInputStream(f)));
            if (dis.readInt() != MAGIC_AI) return null;
            dis.readInt(); // version
            int actCode = dis.readInt();
            float lr = dis.readFloat();
            int step = dis.readInt();
            int nDims = dis.readInt();
            int[] dims = new int[nDims];
            for (int i = 0; i < nDims; i++) dims[i] = dis.readInt();
            PxMlp net = new PxMlp(dims, actCode, lr, 1L);
            net.step = step;
            for (int l = 0; l < net.W.length; l++) {
                for (int k = 0; k < net.W[l].length; k++) net.W[l][k] = dis.readFloat();
                for (int k = 0; k < net.b[l].length; k++) net.b[l][k] = dis.readFloat();
            }
            return net;
        } catch (Throwable t) {
            return null;
        } finally {
            if (dis != null) try { dis.close(); } catch (Throwable ignored) {}
        }
    }
}
