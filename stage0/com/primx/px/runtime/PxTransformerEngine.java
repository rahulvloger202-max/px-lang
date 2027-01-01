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
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class PxTransformerEngine {

    private static final int MAGIC_LM = 0x50584C4D; // PXLM

    public static final class PxMiniLlm {
        public final int vocab;
        public final int dModel;
        public final int nHeads;
        public final int headDim;
        public final int ctxLen;
        public final int ffDim;
        public final float lr;
        public int step = 0;

        public final String[] idToTok;
        public final Map<String, Integer> tokToId = new HashMap<String, Integer>();

        // 0:tokEmb, 1:posEmb, 2:g1, 3:Wq, 4:Wk, 5:Wv, 6:Wo,
        // 7:g2, 8:W1, 9:b1, 10:W2, 11:b2, 12:gf, 13:Whead, 14:bhead
        public final float[][] params = new float[15][];
        public final float[][] grads = new float[15][];
        public final float[][] adamM = new float[15][];
        public final float[][] adamV = new float[15][];
        private final Random trainRng;

        public PxMiniLlm(String[] vocabList, int dModel, int nHeads, int ctxLen, float lr, long seed) {
            this.idToTok = vocabList;
            this.vocab = vocabList.length;
            for (int i = 0; i < vocabList.length; i++) tokToId.put(vocabList[i], Integer.valueOf(i));
            int h = Math.max(1, nHeads);
            int dm = Math.max(h * 4, (dModel / h) * h);
            this.dModel = dm;
            this.nHeads = h;
            this.headDim = dm / h;
            this.ctxLen = Math.max(8, Math.min(128, ctxLen));
            this.ffDim = dm * 2;
            this.lr = lr;
            this.trainRng = new Random(seed ^ 0x9E3779B97F4A7C15L);

            int[] sizes = new int[] {
                vocab * dm, this.ctxLen * dm, dm,
                dm * dm, dm * dm, dm * dm, dm * dm,
                dm, ffDim * dm, ffDim, dm * ffDim, dm,
                dm, vocab * dm, vocab
            };
            Random rng = new Random(seed);
            for (int p = 0; p < 15; p++) {
                params[p] = new float[sizes[p]];
                grads[p] = new float[sizes[p]];
                adamM[p] = new float[sizes[p]];
                adamV[p] = new float[sizes[p]];
            }
            Arrays.fill(params[2], 1.0f);
            Arrays.fill(params[7], 1.0f);
            Arrays.fill(params[12], 1.0f);
            initNormal(params[0], 0.08f, rng);
            initNormal(params[1], 0.04f, rng);
            float qSc = (float) (1.0 / Math.sqrt(dm));
            initNormal(params[3], qSc, rng);
            initNormal(params[4], qSc, rng);
            initNormal(params[5], qSc, rng);
            initNormal(params[6], qSc * 0.7f, rng);
            initNormal(params[8], (float) Math.sqrt(2.0 / (dm + ffDim)), rng);
            initNormal(params[10], (float) Math.sqrt(1.0 / (dm + ffDim)), rng);
            initNormal(params[13], qSc, rng);
        }

        private static void initNormal(float[] a, float sc, Random rng) {
            for (int i = 0; i < a.length; i++) a[i] = (float) (rng.nextGaussian() * sc);
        }

        public long paramCount() {
            long c = 0L;
            for (int p = 0; p < 15; p++) c += params[p].length;
            return c;
        }

        public int[] encode(String text) {
            if (text == null || text.isEmpty()) return new int[0];
            int[] out = new int[text.length()];
            for (int i = 0; i < text.length(); i++) {
                Integer id = tokToId.get(String.valueOf(text.charAt(i)));
                out[i] = (id != null) ? id.intValue() : 0;
            }
            return out;
        }

        public String decode(int[] ids) {
            StringBuilder sb = new StringBuilder(ids.length);
            for (int i = 0; i < ids.length; i++) {
                int id = ids[i];
                if (id >= 0 && id < idToTok.length) sb.append(idToTok[id]);
            }
            return sb.toString();
        }

        public double train(String text, int steps) {
            int[] all = encode(text);
            if (all.length < 2) return 0.0;
            int maxStart = Math.max(0, all.length - 1 - ctxLen);
            int nWin = (maxStart == 0) ? 1 : Math.min(4, Math.max(2, (all.length - 1) / ctxLen + 1));
            double lastLoss = 0.0;
            final float b1 = 0.9f, b2 = 0.999f, eps = 1e-8f, wd = 1e-4f;

            for (int st = 0; st < steps; st++) {
                for (int p = 0; p < 15; p++) Arrays.fill(grads[p], 0f);
                int totalTok = 0;
                int[] starts = new int[nWin];
                int[] lens = new int[nWin];
                for (int w = 0; w < nWin; w++) {
                    int sPos = (maxStart == 0) ? 0 : ((st * nWin + w) * 7 + trainRng.nextInt(maxStart + 1)) % (maxStart + 1);
                    int len = Math.min(ctxLen, all.length - 1 - sPos);
                    starts[w] = sPos;
                    lens[w] = len;
                    totalTok += len;
                }
                if (totalTok <= 0) break;
                float invTok = 1.0f / (float) totalTok;
                double lossSum = 0.0;
                for (int w = 0; w < nWin; w++) {
                    lossSum += forwardBackwardWindow(all, starts[w], lens[w], invTok);
                }
                lastLoss = lossSum * invTok;

                step++;
                float bc1 = 1.0f - (float) Math.pow(b1, step);
                float bc2 = 1.0f - (float) Math.pow(b2, step);
                float stepLr = lr * (float) Math.sqrt(bc2) / bc1;

                for (int p = 0; p < 15; p++) {
                    float[] pr = params[p], gr = grads[p], m = adamM[p], v = adamV[p];
                    boolean applyWd = (p != 2 && p != 7 && p != 9 && p != 11 && p != 12 && p != 14);
                    for (int k = 0; k < pr.length; k++) {
                        float g = gr[k];
                        if (g > 5.0f) g = 5.0f;
                        else if (g < -5.0f) g = -5.0f;
                        float mk = b1 * m[k] + (1.0f - b1) * g;
                        float vk = b2 * v[k] + (1.0f - b2) * g * g;
                        m[k] = mk;
                        v[k] = vk;
                        float upd = mk / ((float) Math.sqrt(vk) + eps);
                        if (applyWd) upd += wd * pr[k];
                        pr[k] -= stepLr * upd;
                    }
                }
            }
            return lastLoss;
        }

        private double forwardBackwardWindow(int[] all, int start, int L, float invTok) {
            final int D = dModel, H = nHeads, dh = headDim, F = ffDim, V = vocab;
            final float scale = (float) (1.0 / Math.sqrt(dh));

            float[] x0 = new float[L * D];
            for (int t = 0; t < L; t++) {
                int tid = all[start + t];
                int tOff = tid * D, pOff = t * D, xOff = t * D;
                for (int d = 0; d < D; d++) x0[xOff + d] = params[0][tOff + d] + params[1][pOff + d];
            }

            float[] n1 = new float[L * D], rms1 = new float[L];
            rmsNormFwd(x0, params[2], n1, rms1, L, D);

            float[] Q = new float[L * D], K = new float[L * D], Vm = new float[L * D];
            linFwd(n1, params[3], null, Q, L, D, D);
            linFwd(n1, params[4], null, K, L, D, D);
            linFwd(n1, params[5], null, Vm, L, D, D);

            float[] att = new float[H * L * L];
            float[] ctx = new float[L * D];
            for (int h = 0; h < H; h++) {
                int off = h * dh;
                int hBase = h * L * L;
                for (int t = 0; t < L; t++) {
                    int rowBase = hBase + t * L;
                    float mx = -1e30f;
                    for (int s = 0; s <= t; s++) {
                        float dot = 0f;
                        int qOff = t * D + off, kOff = s * D + off;
                        for (int k = 0; k < dh; k++) dot += Q[qOff + k] * K[kOff + k];
                        float sc = dot * scale;
                        att[rowBase + s] = sc;
                        if (sc > mx) mx = sc;
                    }
                    float sum = 0f;
                    for (int s = 0; s <= t; s++) {
                        float e = (float) Math.exp(att[rowBase + s] - mx);
                        att[rowBase + s] = e;
                        sum += e;
                    }
                    float invS = sum > 0f ? (1.0f / sum) : 0f;
                    int cOff = t * D + off;
                    for (int s = 0; s <= t; s++) {
                        float p = att[rowBase + s] * invS;
                        att[rowBase + s] = p;
                        int vOff = s * D + off;
                        for (int k = 0; k < dh; k++) ctx[cOff + k] += p * Vm[vOff + k];
                    }
                }
            }

            float[] ao = new float[L * D];
            linFwd(ctx, params[6], null, ao, L, D, D);
            float[] x1 = new float[L * D];
            for (int i = 0; i < x1.length; i++) x1[i] = x0[i] + ao[i];

            float[] n2 = new float[L * D], rms2 = new float[L];
            rmsNormFwd(x1, params[7], n2, rms2, L, D);

            float[] hpre = new float[L * F], hact = new float[L * F];
            linFwd(n2, params[8], params[9], hpre, L, D, F);
            for (int i = 0; i < hpre.length; i++) hact[i] = hpre[i] > 0f ? hpre[i] : 0.1f * hpre[i];

            float[] ffo = new float[L * D];
            linFwd(hact, params[10], params[11], ffo, L, F, D);
            float[] x2 = new float[L * D];
            for (int i = 0; i < x2.length; i++) x2[i] = x1[i] + ffo[i];

            float[] nf = new float[L * D], rmsf = new float[L];
            rmsNormFwd(x2, params[12], nf, rmsf, L, D);

            float[] logits = new float[L * V];
            linFwd(nf, params[13], params[14], logits, L, D, V);

            float[] dlogits = new float[L * V];
            double loss = 0.0;
            for (int t = 0; t < L; t++) {
                int off = t * V;
                int tgt = all[start + t + 1];
                float mx = logits[off];
                for (int v = 1; v < V; v++) if (logits[off + v] > mx) mx = logits[off + v];
                double sum = 0.0;
                for (int v = 0; v < V; v++) {
                    float e = (float) Math.exp(logits[off + v] - mx);
                    dlogits[off + v] = e;
                    sum += e;
                }
                float inv = (float) (1.0 / sum);
                for (int v = 0; v < V; v++) {
                    float p = dlogits[off + v] * inv;
                    if (v == tgt) {
                        loss += -Math.log(Math.max(p, 1e-7));
                        dlogits[off + v] = (p - 1.0f) * invTok;
                    } else {
                        dlogits[off + v] = p * invTok;
                    }
                }
            }

            // Backward
            float[] dnf = new float[L * D];
            linBwd(nf, params[13], dlogits, dnf, grads[13], grads[14], L, D, V);

            float[] dx2 = new float[L * D];
            rmsNormBwd(x2, params[12], rmsf, dnf, dx2, grads[12], L, D);

            float[] dx1 = Arrays.copyOf(dx2, dx2.length);
            float[] dhact = new float[L * F];
            linBwd(hact, params[10], dx2, dhact, grads[10], grads[11], L, F, D);

            float[] dhpre = new float[L * F];
            for (int i = 0; i < dhpre.length; i++) dhpre[i] = dhact[i] * (hpre[i] > 0f ? 1.0f : 0.1f);

            float[] dn2 = new float[L * D];
            linBwd(n2, params[8], dhpre, dn2, grads[8], grads[9], L, D, F);
            rmsNormBwd(x1, params[7], rms2, dn2, dx1, grads[7], L, D);

            float[] dx0 = Arrays.copyOf(dx1, dx1.length);
            float[] dctx = new float[L * D];
            linBwd(ctx, params[6], dx1, dctx, grads[6], null, L, D, D);

            float[] dQ = new float[L * D], dK = new float[L * D], dVm = new float[L * D];
            float[] datt = new float[L];
            for (int h = 0; h < H; h++) {
                int off = h * dh;
                int hBase = h * L * L;
                for (int t = 0; t < L; t++) {
                    int rowBase = hBase + t * L;
                    int cOff = t * D + off;
                    float dotAtt = 0f;
                    for (int s = 0; s <= t; s++) {
                        int vOff = s * D + off;
                        float p = att[rowBase + s];
                        float da = 0f;
                        for (int k = 0; k < dh; k++) {
                            float dc = dctx[cOff + k];
                            da += dc * Vm[vOff + k];
                            dVm[vOff + k] += p * dc;
                        }
                        datt[s] = da;
                        dotAtt += da * p;
                    }
                    int qOff = t * D + off;
                    for (int s = 0; s <= t; s++) {
                        float ds = att[rowBase + s] * (datt[s] - dotAtt) * scale;
                        int kOff = s * D + off;
                        for (int k = 0; k < dh; k++) {
                            dQ[qOff + k] += ds * K[kOff + k];
                            dK[kOff + k] += ds * Q[qOff + k];
                        }
                    }
                }
            }

            float[] dn1 = new float[L * D];
            linBwd(n1, params[3], dQ, dn1, grads[3], null, L, D, D);
            linBwd(n1, params[4], dK, dn1, grads[4], null, L, D, D);
            linBwd(n1, params[5], dVm, dn1, grads[5], null, L, D, D);
            rmsNormBwd(x0, params[2], rms1, dn1, dx0, grads[2], L, D);

            for (int t = 0; t < L; t++) {
                int tOff = all[start + t] * D, pOff = t * D, xOff = t * D;
                for (int d = 0; d < D; d++) {
                    float g = dx0[xOff + d];
                    grads[0][tOff + d] += g;
                    grads[1][pOff + d] += g;
                }
            }
            return loss;
        }

        private float[] forwardLastLogits(int[] win) {
            final int L = win.length, D = dModel, H = nHeads, dh = headDim, F = ffDim, V = vocab;
            final float scale = (float) (1.0 / Math.sqrt(dh));
            float[] x0 = new float[L * D];
            for (int t = 0; t < L; t++) {
                int tOff = win[t] * D, pOff = t * D, xOff = t * D;
                for (int d = 0; d < D; d++) x0[xOff + d] = params[0][tOff + d] + params[1][pOff + d];
            }
            float[] n1 = new float[L * D], rms1 = new float[L];
            rmsNormFwd(x0, params[2], n1, rms1, L, D);
            float[] Q = new float[L * D], K = new float[L * D], Vm = new float[L * D];
            linFwd(n1, params[3], null, Q, L, D, D);
            linFwd(n1, params[4], null, K, L, D, D);
            linFwd(n1, params[5], null, Vm, L, D, D);

            // Only last position t = L - 1 is needed for autoregressive step, compute full block cleanly
            float[] ctx = new float[L * D];
            float[] sc = new float[L];
            for (int h = 0; h < H; h++) {
                int off = h * dh;
                int t = L - 1;
                float mx = -1e30f;
                for (int s = 0; s <= t; s++) {
                    float dot = 0f;
                    int qOff = t * D + off, kOff = s * D + off;
                    for (int k = 0; k < dh; k++) dot += Q[qOff + k] * K[kOff + k];
                    sc[s] = dot * scale;
                    if (sc[s] > mx) mx = sc[s];
                }
                float sum = 0f;
                for (int s = 0; s <= t; s++) { sc[s] = (float) Math.exp(sc[s] - mx); sum += sc[s]; }
                float inv = sum > 0f ? (1.0f / sum) : 0f;
                int cOff = t * D + off;
                for (int s = 0; s <= t; s++) {
                    float p = sc[s] * inv;
                    int vOff = s * D + off;
                    for (int k = 0; k < dh; k++) ctx[cOff + k] += p * Vm[vOff + k];
                }
            }
            float[] lastCtx = Arrays.copyOfRange(ctx, (L - 1) * D, L * D);
            float[] ao = new float[D];
            linFwd(lastCtx, params[6], null, ao, 1, D, D);
            float[] x1 = new float[D];
            for (int d = 0; d < D; d++) x1[d] = x0[(L - 1) * D + d] + ao[d];
            float[] n2 = new float[D], rms2 = new float[1];
            rmsNormFwd(x1, params[7], n2, rms2, 1, D);
            float[] hpre = new float[F], hact = new float[F];
            linFwd(n2, params[8], params[9], hpre, 1, D, F);
            for (int i = 0; i < F; i++) hact[i] = hpre[i] > 0f ? hpre[i] : 0.1f * hpre[i];
            float[] ffo = new float[D];
            linFwd(hact, params[10], params[11], ffo, 1, F, D);
            float[] x2 = new float[D];
            for (int d = 0; d < D; d++) x2[d] = x1[d] + ffo[d];
            float[] nf = new float[D], rmsf = new float[1];
            rmsNormFwd(x2, params[12], nf, rmsf, 1, D);
            float[] logits = new float[V];
            linFwd(nf, params[13], params[14], logits, 1, D, V);
            return logits;
        }

        public String generate(String prompt, int maxTokens, float temp) {
            int[] pIds = encode(prompt);
            List<Integer> seq = new ArrayList<Integer>(pIds.length + maxTokens);
            for (int id : pIds) seq.add(Integer.valueOf(id));
            if (seq.isEmpty()) seq.add(Integer.valueOf(vocab > 1 ? 1 : 0));
            Random rng = new Random(System.nanoTime());

            for (int g = 0; g < maxTokens; g++) {
                int L = Math.min(seq.size(), ctxLen);
                int[] win = new int[L];
                int base = seq.size() - L;
                for (int i = 0; i < L; i++) win[i] = seq.get(base + i).intValue();
                float[] logits = forwardLastLogits(win);
                int nextId;
                if (temp <= 0.05f) {
                    nextId = 0;
                    for (int v = 1; v < vocab; v++) if (logits[v] > logits[nextId]) nextId = v;
                } else {
                    float mx = logits[0];
                    for (int v = 1; v < vocab; v++) if (logits[v] > mx) mx = logits[v];
                    float[] probs = new float[vocab];
                    double sum = 0.0;
                    for (int v = 0; v < vocab; v++) {
                        probs[v] = (float) Math.exp((logits[v] - mx) / temp);
                        sum += probs[v];
                    }
                    double r = rng.nextDouble() * sum, acc = 0.0;
                    nextId = vocab - 1;
                    for (int v = 0; v < vocab; v++) {
                        acc += probs[v];
                        if (acc >= r) { nextId = v; break; }
                    }
                }
                seq.add(Integer.valueOf(nextId));
            }
            int[] out = new int[seq.size()];
            for (int i = 0; i < seq.size(); i++) out[i] = seq.get(i).intValue();
            return decode(out);
        }

        @Override
        public String toString() {
            return "PxMiniLlm(vocab=" + vocab + ", d=" + dModel + ", heads=" + nHeads + ", params=" + paramCount() + ", step=" + step + ")";
        }
    }

    private PxTransformerEngine() {}

    public static Object dispatch(String rawM, List<Object> a) {
        String m = normMethod(rawM);
        if ("llm".equals(m) && !a.isEmpty()) {
            String corpus = PxVm.toStr(a.get(0));
            int dModel = a.size() >= 2 ? (int) Math.max(8L, Math.min(256L, PxVm.toLong(a.get(1)))) : 32;
            int nHeads = a.size() >= 3 ? (int) Math.max(1L, Math.min(8L, PxVm.toLong(a.get(2)))) : 4;
            int ctxLen = a.size() >= 4 ? (int) Math.max(8L, Math.min(128L, PxVm.toLong(a.get(3)))) : 24;
            float lr = a.size() >= 5 ? (float) PxVm.toDouble(a.get(4)) : 0.015f;
            long seed = a.size() >= 6 ? PxVm.toLong(a.get(5)) : 42L;
            return new PxMiniLlm(buildVocab(corpus), dModel, nHeads, ctxLen, lr, seed);
        }
        if ("llmTrain".equals(m) && a.size() >= 2 && a.get(0) instanceof PxMiniLlm) {
            PxMiniLlm lm = (PxMiniLlm) a.get(0);
            String txt = PxVm.toStr(a.get(1));
            int steps = a.size() >= 3 ? (int) Math.max(1L, PxVm.toLong(a.get(2))) : 100;
            return Double.valueOf(lm.train(txt, steps));
        }
        if ("llmGen".equals(m) && a.size() >= 2 && a.get(0) instanceof PxMiniLlm) {
            PxMiniLlm lm = (PxMiniLlm) a.get(0);
            String prompt = PxVm.toStr(a.get(1));
            int maxTok = a.size() >= 3 ? (int) Math.max(1L, Math.min(512L, PxVm.toLong(a.get(2)))) : 40;
            float temp = a.size() >= 4 ? (float) PxVm.toDouble(a.get(3)) : 0.0f;
            return lm.generate(prompt, maxTok, temp);
        }
        if ("llmSave".equals(m) && a.size() >= 2 && a.get(0) instanceof PxMiniLlm) {
            return Boolean.valueOf(saveLlm((PxMiniLlm) a.get(0), PxVm.toStr(a.get(1))));
        }
        if ("llmLoad".equals(m) && !a.isEmpty()) {
            return loadLlm(PxVm.toStr(a.get(0)));
        }
        if ("llmInfo".equals(m) && !a.isEmpty() && a.get(0) instanceof PxMiniLlm) {
            PxMiniLlm lm = (PxMiniLlm) a.get(0);
            PxVm.PxMap info = new PxVm.PxMap();
            info.put("vocab", Long.valueOf(lm.vocab));
            info.put("dModel", Long.valueOf(lm.dModel));
            info.put("heads", Long.valueOf(lm.nHeads));
            info.put("ctxLen", Long.valueOf(lm.ctxLen));
            info.put("params", Long.valueOf(lm.paramCount()));
            info.put("step", Long.valueOf(lm.step));
            return info;
        }
        if ("tokenize".equals(m) && a.size() >= 2 && a.get(0) instanceof PxMiniLlm) {
            int[] ids = ((PxMiniLlm) a.get(0)).encode(PxVm.toStr(a.get(1)));
            PxVm.PxList out = new PxVm.PxList(ids.length);
            for (int id : ids) out.add(Long.valueOf(id));
            return out;
        }
        if ("detokenize".equals(m) && a.size() >= 2 && a.get(0) instanceof PxMiniLlm && a.get(1) instanceof List) {
            List<?> ls = (List<?>) a.get(1);
            int[] ids = new int[ls.size()];
            for (int i = 0; i < ls.size(); i++) ids[i] = (int) PxVm.toLong(ls.get(i));
            return ((PxMiniLlm) a.get(0)).decode(ids);
        }
        if ("attention".equals(m) && a.size() >= 3) {
            PxAiEngine.PxTensor Q = PxAiEngine.toTensor(a.get(0));
            PxAiEngine.PxTensor K = PxAiEngine.toTensor(a.get(1));
            PxAiEngine.PxTensor V = PxAiEngine.toTensor(a.get(2));
            boolean causal = a.size() >= 4 && PxVm.toBool(a.get(3));
            return scaledDotAttention(Q, K, V, causal);
        }
        return PxVm.NOT_HANDLED;
    }

    private static String normMethod(String m) {
        if ("bhashaJaal".equals(m)) return "llm";
        if ("bhashaSikhao".equals(m)) return "llmTrain";
        if ("likho".equals(m)) return "llmGen";
        if ("bhashaBachao".equals(m)) return "llmSave";
        if ("bhashaKholo".equals(m)) return "llmLoad";
        if ("bhashaJaankari".equals(m)) return "llmInfo";
        if ("tukde".equals(m)) return "tokenize";
        if ("jodShabd".equals(m)) return "detokenize";
        if ("dhyan".equals(m)) return "attention";
        return m;
    }

    private static String[] buildVocab(String corpus) {
        LinkedHashSet<String> set = new LinkedHashSet<String>();
        set.add(" ");
        if (corpus != null) {
            for (int i = 0; i < corpus.length(); i++) set.add(String.valueOf(corpus.charAt(i)));
        }
        return set.toArray(new String[set.size()]);
    }

    private static PxAiEngine.PxTensor scaledDotAttention(PxAiEngine.PxTensor Q, PxAiEngine.PxTensor K, PxAiEngine.PxTensor V, boolean causal) {
        int T = Q.rows, S = Math.min(K.rows, V.rows), D = Math.min(Q.cols, K.cols), Dv = V.cols;
        float scale = (float) (1.0 / Math.sqrt(Math.max(1, D)));
        PxAiEngine.PxTensor out = new PxAiEngine.PxTensor(T, Dv);
        float[] sc = new float[S];
        for (int t = 0; t < T; t++) {
            float mx = -1e30f;
            int lim = causal ? Math.min(S, t + 1) : S;
            for (int s = 0; s < lim; s++) {
                float dot = 0f;
                int qOff = t * Q.cols, kOff = s * K.cols;
                for (int d = 0; d < D; d++) dot += Q.data[qOff + d] * K.data[kOff + d];
                sc[s] = dot * scale;
                if (sc[s] > mx) mx = sc[s];
            }
            float sum = 0f;
            for (int s = 0; s < lim; s++) { sc[s] = (float) Math.exp(sc[s] - mx); sum += sc[s]; }
            float inv = sum > 0f ? (1.0f / sum) : 0f;
            int oOff = t * Dv;
            for (int s = 0; s < lim; s++) {
                float p = sc[s] * inv;
                int vOff = s * Dv;
                for (int d = 0; d < Dv; d++) out.data[oOff + d] += p * V.data[vOff + d];
            }
        }
        return out;
    }

    private static void linFwd(float[] x, float[] w, float[] b, float[] y, int L, int in, int out) {
        for (int t = 0; t < L; t++) {
            int xOff = t * in, yOff = t * out;
            for (int o = 0; o < out; o++) {
                float acc = (b != null) ? b[o] : 0f;
                int wOff = o * in;
                for (int i = 0; i < in; i++) acc += x[xOff + i] * w[wOff + i];
                y[yOff + o] = acc;
            }
        }
    }

    private static void linBwd(float[] x, float[] w, float[] dy, float[] dx, float[] gw, float[] gb, int L, int in, int out) {
        for (int t = 0; t < L; t++) {
            int xOff = t * in, yOff = t * out;
            for (int o = 0; o < out; o++) {
                float g = dy[yOff + o];
                if (gb != null) gb[o] += g;
                int wOff = o * in;
                for (int i = 0; i < in; i++) {
                    gw[wOff + i] += g * x[xOff + i];
                    dx[xOff + i] += g * w[wOff + i];
                }
            }
        }
    }

    private static void rmsNormFwd(float[] x, float[] g, float[] y, float[] rmsOut, int L, int D) {
        for (int t = 0; t < L; t++) {
            int off = t * D;
            double ss = 0.0;
            for (int d = 0; d < D; d++) { float v = x[off + d]; ss += v * v; }
            float rms = (float) Math.sqrt(ss / D + 1e-5);
            rmsOut[t] = rms;
            float inv = 1.0f / rms;
            for (int d = 0; d < D; d++) y[off + d] = x[off + d] * inv * g[d];
        }
    }

    private static void rmsNormBwd(float[] x, float[] g, float[] rmsArr, float[] dy, float[] dx, float[] gg, int L, int D) {
        for (int t = 0; t < L; t++) {
            int off = t * D;
            float rms = rmsArr[t];
            float inv = 1.0f / rms;
            float dot = 0f;
            for (int d = 0; d < D; d++) {
                float xd = x[off + d];
                float dyd = dy[off + d];
                gg[d] += dyd * xd * inv;
                dot += dyd * g[d] * xd;
            }
            float c = dot / (D * rms * rms);
            for (int d = 0; d < D; d++) {
                dx[off + d] += (dy[off + d] * g[d] - x[off + d] * c) * inv;
            }
        }
    }

    private static boolean saveLlm(PxMiniLlm lm, String path) {
        DataOutputStream dos = null;
        try {
            File f = new File(path);
            if (f.getParentFile() != null && !f.getParentFile().exists()) f.getParentFile().mkdirs();
            dos = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f)));
            dos.writeInt(MAGIC_LM);
            dos.writeInt(1);
            dos.writeInt(lm.dModel);
            dos.writeInt(lm.nHeads);
            dos.writeInt(lm.ctxLen);
            dos.writeFloat(lm.lr);
            dos.writeInt(lm.step);
            dos.writeInt(lm.vocab);
            for (int i = 0; i < lm.vocab; i++) dos.writeUTF(lm.idToTok[i]);
            for (int p = 0; p < 15; p++) {
                dos.writeInt(lm.params[p].length);
                for (float v : lm.params[p]) dos.writeFloat(v);
            }
            dos.flush();
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            if (dos != null) try { dos.close(); } catch (Throwable ignored) {}
        }
    }

    private static PxMiniLlm loadLlm(String path) {
        DataInputStream dis = null;
        try {
            File f = new File(path);
            if (!f.isFile()) return null;
            dis = new DataInputStream(new BufferedInputStream(new FileInputStream(f)));
            if (dis.readInt() != MAGIC_LM) return null;
            dis.readInt(); // ver
            int dm = dis.readInt();
            int nh = dis.readInt();
            int cl = dis.readInt();
            float lr = dis.readFloat();
            int step = dis.readInt();
            int vocab = dis.readInt();
            String[] vList = new String[vocab];
            for (int i = 0; i < vocab; i++) vList[i] = dis.readUTF();
            PxMiniLlm lm = new PxMiniLlm(vList, dm, nh, cl, lr, 1L);
            lm.step = step;
            for (int p = 0; p < 15; p++) {
                int len = dis.readInt();
                for (int k = 0; k < len; k++) {
                    float v = dis.readFloat();
                    if (k < lm.params[p].length) lm.params[p][k] = v;
                }
            }
            return lm;
        } catch (Throwable t) {
            return null;
        } finally {
            if (dis != null) try { dis.close(); } catch (Throwable ignored) {}
        }
    }
}
