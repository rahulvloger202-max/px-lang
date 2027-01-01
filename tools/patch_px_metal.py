import json, os, re

ROOT = "/storage/emulated/0/PX-lang/stage0"
paths = {}
for dp, _, fns in os.walk(ROOT):
    for fn in ("PxCppRuntime.java", "PxCppCodeGen.java", "PxCli.java"):
        if fn in fns:
            paths[fn] = os.path.join(dp, fn)

for req in ("PxCppRuntime.java", "PxCppCodeGen.java", "PxCli.java"):
    if req not in paths:
        raise SystemExit(f"[ERR] {req} nahi mili in {ROOT}")

def must_replace(txt, old, new, label):
    if old not in txt:
        raise SystemExit(f"[ERR] Anchor nahi mila: {label}")
    return txt.replace(old, new, 1)

rt_txt = open(paths["PxCppRuntime.java"], "r", encoding="utf-8").read()
pkg_m = re.search(r'^\s*package\s+([^;]+);', rt_txt, re.MULTILINE)
pkg_name = pkg_m.group(1).strip() if pkg_m else "com.primx.px.codegen"

CPP_AI_DB = r'''#include <cctype>
#if defined(__ARM_NEON) || defined(__aarch64__)
#include <arm_neon.h>
#endif

struct PxTensor {
  int rows = 1, cols = 1;
  std::vector<float> data;
  PxTensor(int r = 1, int c = 1) : rows(std::max(1, r)), cols(std::max(1, c)), data((size_t)std::max(1, r) * std::max(1, c), 0.0f) {}
};

struct PxMlp {
  std::vector<int> dims;
  int actCode = 0, step = 0;
  float lr = 0.02f;
  std::vector<std::vector<float>> W, b, mW, vW, mb, vb;

  static inline float act(float x, int code) {
    if (code == 1) return x > 0.0f ? x : 0.0f;
    if (code == 2) return 1.0f / (1.0f + std::exp(-x));
    return std::tanh(x);
  }
  static inline float actD(float z, float a, int code) {
    if (code == 1) return z > 0.0f ? 1.0f : 0.0f;
    if (code == 2) return a * (1.0f - a);
    return 1.0f - a * a;
  }

  PxMlp(std::vector<int> ds, int ac, float lrate, uint64_t seed) : dims(std::move(ds)), actCode(ac), lr(lrate) {
    size_t L = dims.size() > 1 ? dims.size() - 1 : 0;
    W.resize(L); b.resize(L); mW.resize(L); vW.resize(L); mb.resize(L); vb.resize(L);
    std::mt19937_64 rng(seed);
    std::normal_distribution<float> nd(0.0f, 1.0f);
    for (size_t l = 0; l < L; ++l) {
      int in = dims[l], out = dims[l + 1];
      W[l].resize((size_t)out * in); b[l].assign(out, 0.0f);
      mW[l].assign((size_t)out * in, 0.0f); vW[l].assign((size_t)out * in, 0.0f);
      mb[l].assign(out, 0.0f); vb[l].assign(out, 0.0f);
      float sc = std::sqrt((ac == 1 ? 2.0f : 1.5f) / (float)(in + out));
      for (float& v : W[l]) v = nd(rng) * sc;
    }
  }

  std::vector<float> forward(const std::vector<float>& x) const {
    std::vector<float> cur = x;
    size_t L = W.size();
    for (size_t l = 0; l < L; ++l) {
      int in = dims[l], out = dims[l + 1];
      std::vector<float> nxt(out, 0.0f);
      bool hid = (l + 1 < L);
      for (int o = 0; o < out; ++o) {
        float acc = b[l][o];
        const float* row = W[l].data() + (size_t)o * in;
        for (int i = 0; i < in; ++i) acc += row[i] * cur[i];
        nxt[o] = hid ? act(acc, actCode) : acc;
      }
      cur = std::move(nxt);
    }
    return cur;
  }

  double train(const std::vector<std::vector<float>>& xs, const std::vector<std::vector<float>>& ys, int epochs) {
    size_t n = std::min(xs.size(), ys.size()), L = W.size();
    if (n == 0 || L == 0) return 0.0;
    int outLast = dims[L];
    std::vector<std::vector<float>> z(L), a(L), dlt(L), gW(L), gb(L);
    for (size_t l = 0; l < L; ++l) {
      int in = dims[l], out = dims[l + 1];
      z[l].resize(out); a[l].resize(out); dlt[l].resize(out);
      gW[l].resize((size_t)out * in); gb[l].resize(out);
    }
    const float b1 = 0.9f, b2 = 0.999f, eps = 1e-8f, wd = 1e-4f;
    const float invDen = 2.0f / (float)(n * outLast);
    double lastLoss = 0.0;
    for (int ep = 0; ep < epochs; ++ep) {
      for (size_t l = 0; l < L; ++l) { std::fill(gW[l].begin(), gW[l].end(), 0.0f); std::fill(gb[l].begin(), gb[l].end(), 0.0f); }
      double lossSum = 0.0;
      for (size_t s = 0; s < n; ++s) {
        const float* prev = xs[s].data();
        for (size_t l = 0; l < L; ++l) {
          int in = dims[l], out = dims[l + 1];
          bool hid = (l + 1 < L);
          for (int o = 0; o < out; ++o) {
            float acc = b[l][o];
            const float* row = W[l].data() + (size_t)o * in;
            for (int i = 0; i < in; ++i) acc += row[i] * prev[i];
            z[l][o] = acc; a[l][o] = hid ? act(acc, actCode) : acc;
          }
          prev = a[l].data();
        }
        for (int o = 0; o < outLast; ++o) {
          float df = a[L - 1][o] - ys[s][o];
          lossSum += (double)df * (double)df;
          dlt[L - 1][o] = df * invDen;
        }
        for (int l = (int)L - 1; l >= 0; --l) {
          int in = dims[l], out = dims[l + 1];
          const float* pa = (l == 0) ? xs[s].data() : a[l - 1].data();
          for (int o = 0; o < out; ++o) {
            float d = dlt[l][o];
            gb[l][o] += d;
            float* gr = gW[l].data() + (size_t)o * in;
            for (int i = 0; i < in; ++i) gr[i] += d * pa[i];
          }
          if (l > 0) {
            std::fill(dlt[l - 1].begin(), dlt[l - 1].end(), 0.0f);
            for (int o = 0; o < out; ++o) {
              float d = dlt[l][o];
              const float* row = W[l].data() + (size_t)o * in;
              for (int i = 0; i < in; ++i) dlt[l - 1][i] += d * row[i];
            }
            for (int i = 0; i < in; ++i) dlt[l - 1][i] *= actD(z[l - 1][i], a[l - 1][i], actCode);
          }
        }
      }
      step++;
      float bc1 = 1.0f - std::pow(b1, (float)step), bc2 = 1.0f - std::pow(b2, (float)step);
      float slr = lr * std::sqrt(bc2) / bc1;
      for (size_t l = 0; l < L; ++l) {
        for (size_t k = 0; k < W[l].size(); ++k) {
          float gk = gW[l][k];
          mW[l][k] = b1 * mW[l][k] + (1.0f - b1) * gk;
          vW[l][k] = b2 * vW[l][k] + (1.0f - b2) * gk * gk;
          W[l][k] -= slr * (mW[l][k] / (std::sqrt(vW[l][k]) + eps) + wd * W[l][k]);
        }
        for (size_t k = 0; k < b[l].size(); ++k) {
          float gk = gb[l][k];
          mb[l][k] = b1 * mb[l][k] + (1.0f - b1) * gk;
          vb[l][k] = b2 * vb[l][k] + (1.0f - b2) * gk * gk;
          b[l][k] -= slr * (mb[l][k] / (std::sqrt(vb[l][k]) + eps));
        }
      }
      lastLoss = lossSum / (double)(n * outLast);
    }
    return lastLoss;
  }
};

static inline PxVal px_mk_tensor(std::shared_ptr<PxTensor> t) { PxVal v; v.k = PxVal::K_TENSOR; v.tsv = std::move(t); return v; }
static inline PxVal px_mk_mlp(std::shared_ptr<PxMlp> m) { PxVal v; v.k = PxVal::K_MLP; v.mlpv = std::move(m); return v; }

static std::vector<float> px_to_floats(const PxVal& v) {
  if (v.k == PxVal::K_TENSOR && v.tsv) return v.tsv->data;
  std::vector<float> out;
  if (v.k == PxVal::K_LIST && v.lv) {
    out.reserve(v.lv->size());
    for (auto& x : *v.lv) out.push_back((float)x.toDbl());
  } else {
    out.push_back((float)v.toDbl());
  }
  return out;
}

static std::shared_ptr<PxTensor> px_to_tensor(const PxVal& v) {
  if (v.k == PxVal::K_TENSOR && v.tsv) return v.tsv;
  if (v.k == PxVal::K_LIST && v.lv && !v.lv->empty()) {
    if ((*v.lv)[0].k == PxVal::K_LIST && (*v.lv)[0].lv) {
      int r = (int)v.lv->size(), c = std::max(1, (int)(*v.lv)[0].lv->size());
      auto t = std::make_shared<PxTensor>(r, c);
      for (int i = 0; i < r; ++i) {
        if ((*v.lv)[i].k == PxVal::K_LIST && (*v.lv)[i].lv) {
          int lim = std::min(c, (int)(*v.lv)[i].lv->size());
          for (int j = 0; j < lim; ++j) t->data[(size_t)i * c + j] = (float)(*(*v.lv)[i].lv)[j].toDbl();
        }
      }
      return t;
    }
    auto t = std::make_shared<PxTensor>(1, (int)v.lv->size());
    for (size_t i = 0; i < v.lv->size(); ++i) t->data[i] = (float)(*v.lv)[i].toDbl();
    return t;
  }
  auto t = std::make_shared<PxTensor>(1, 1);
  t->data[0] = (float)v.toDbl();
  return t;
}

static void px_gemm_rows(const float* a, int aCols, const float* b, float* c, int K, int N, int rs, int re) {
  const int BS = 32, n4 = N & ~3;
  for (int i0 = rs; i0 < re; i0 += BS) {
    int iMax = std::min(i0 + BS, re);
    for (int k0 = 0; k0 < K; k0 += BS) {
      int kMax = std::min(k0 + BS, K);
      for (int i = i0; i < iMax; ++i) {
        const float* aRow = a + (size_t)i * aCols;
        float* cRow = c + (size_t)i * N;
        for (int k = k0; k < kMax; ++k) {
          float aik = aRow[k];
          if (aik == 0.0f) continue;
          const float* bRow = b + (size_t)k * N;
          int j = 0;
#if defined(__ARM_NEON) || defined(__aarch64__)
          float32x4_t va = vdupq_n_f32(aik);
          for (; j < n4; j += 4) {
            float32x4_t vc = vld1q_f32(cRow + j);
            float32x4_t vb = vld1q_f32(bRow + j);
            vst1q_f32(cRow + j, vfmaq_f32(vc, va, vb));
          }
#else
          for (; j < n4; j += 4) {
            cRow[j]     += aik * bRow[j];
            cRow[j + 1] += aik * bRow[j + 1];
            cRow[j + 2] += aik * bRow[j + 2];
            cRow[j + 3] += aik * bRow[j + 3];
          }
#endif
          for (; j < N; ++j) cRow[j] += aik * bRow[j];
        }
      }
    }
  }
}

static std::shared_ptr<PxTensor> px_matmul_native(const PxTensor& A, const PxTensor& B) {
  int M = A.rows, K = std::min(A.cols, B.rows), N = B.cols;
  auto C = std::make_shared<PxTensor>(M, N);
  int64_t ops = (int64_t)M * (int64_t)K * (int64_t)N;
  int nThreads = std::min(4, std::max(1, (int)std::thread::hardware_concurrency()));
  if (M < 64 || ops < 262144LL || nThreads <= 1) {
    px_gemm_rows(A.data.data(), A.cols, B.data.data(), C->data.data(), K, N, 0, M);
    return C;
  }
  int chunk = (M + nThreads - 1) / nThreads;
  std::vector<std::thread> ts;
  for (int p = 0; p < nThreads; ++p) {
    int rs = p * chunk, re = std::min(M, rs + chunk);
    if (rs >= re) break;
    ts.emplace_back([&, rs, re]() {
      px_gemm_rows(A.data.data(), A.cols, B.data.data(), C->data.data(), K, N, rs, re);
    });
  }
  for (auto& t : ts) t.join();
  return C;
}

static void px_vec_norm(std::vector<float>& v) {
  double ss = 0.0;
  for (float x : v) ss += (double)x * (double)x;
  if (ss > 1e-12) {
    float inv = (float)(1.0 / std::sqrt(ss));
    for (float& x : v) x *= inv;
  }
}

static double px_vec_cos(const std::vector<float>& x, const std::vector<float>& y) {
  size_t n = std::min(x.size(), y.size());
  double d = 0, nx = 0, ny = 0;
  for (size_t i = 0; i < n; ++i) { d += x[i] * y[i]; nx += x[i] * x[i]; ny += y[i] * y[i]; }
  double dn = std::sqrt(nx) * std::sqrt(ny);
  return dn == 0.0 ? 0.0 : (d / dn);
}

static std::vector<float> px_embed_text(const std::string& raw, int dim) {
  std::vector<float> v((size_t)std::max(8, dim), 0.0f);
  std::string s = raw;
  for (char& ch : s) ch = (char)std::tolower((unsigned char)ch);
  auto addFeat = [&](const std::string& tok, float w) {
    uint32_t h = 2166136261u;
    for (unsigned char ch : tok) { h ^= ch; h *= 16777619u; }
    size_t idx = (h & 0x7FFFFFFFu) % v.size();
    v[idx] += ((h >> 31) == 0 ? 1.0f : -1.0f) * w;
  };
  std::string cur;
  auto flushWord = [&]() {
    if (cur.empty()) return;
    addFeat("w:" + cur, 2.0f);
    if (cur.size() >= 3) {
      for (size_t i = 0; i + 3 <= cur.size(); ++i) addFeat("g:" + cur.substr(i, 3), 1.0f);
    }
    cur.clear();
  };
  for (unsigned char ch : s) {
    if (std::isalnum(ch) || ch == '_') cur.push_back((char)ch);
    else flushWord();
  }
  flushWord();
  px_vec_norm(v);
  return v;
}

static std::string px_ai_norm(const std::string& m) {
  if (m == "shunya") return "zeros"; if (m == "ek") return "ones"; if (m == "andaza") return "rand";
  if (m == "patra") return "tensor"; if (m == "soochiSe") return "fromList"; if (m == "soochi") return "toList";
  if (m == "aakar") return "shape"; if (m == "maan") return "item"; if (m == "kul") return "sum";
  if (m == "ausat") return "mean"; if (m == "guna") return "matmul"; if (m == "jod") return "add";
  if (m == "ghata") return "sub"; if (m == "bhaagGuna") return "mul"; if (m == "nap") return "scale";
  if (m == "samaanta") return "cosine"; if (m == "ankit") return "embed"; if (m == "jaal") return "mlp";
  if (m == "sikhao") return "train"; if (m == "batao") return "predict"; if (m == "bachao") return "save";
  if (m == "kholo") return "load"; return m;
}

static PxVal px_mod_ai(const std::string& rawM, const std::vector<PxVal>& a, bool& handled) {
  std::string m = px_ai_norm(rawM);
  handled = true;
  if (m == "zeros" && !a.empty()) return px_mk_tensor(std::make_shared<PxTensor>((int)a[0].toInt(), a.size() >= 2 ? (int)a[1].toInt() : 1));
  if (m == "ones" && !a.empty()) { auto t = std::make_shared<PxTensor>((int)a[0].toInt(), a.size() >= 2 ? (int)a[1].toInt() : 1); std::fill(t->data.begin(), t->data.end(), 1.0f); return px_mk_tensor(t); }
  if (m == "rand" && !a.empty()) {
    auto t = std::make_shared<PxTensor>((int)a[0].toInt(), a.size() >= 2 ? (int)a[1].toInt() : 1);
    float sc = a.size() >= 3 ? (float)a[2].toDbl() : 1.0f;
    uint64_t sd = a.size() >= 4 ? (uint64_t)a[3].toInt() : (uint64_t)std::random_device{}();
    std::mt19937_64 rg(sd); std::uniform_real_distribution<float> ud(-sc, sc);
    for (float& x : t->data) x = ud(rg);
    return px_mk_tensor(t);
  }
  if ((m == "tensor" || m == "fromList") && !a.empty()) return px_mk_tensor(px_to_tensor(a[0]));
  if (m == "shape" && !a.empty()) { auto t = px_to_tensor(a[0]); return PxVal::mkList({PxVal((int64_t)t->rows), PxVal((int64_t)t->cols)}); }
  if (m == "item" && !a.empty()) { auto t = px_to_tensor(a[0]); int ix = a.size() >= 2 ? (int)a[1].toInt() : 0; return PxVal((ix >= 0 && ix < (int)t->data.size()) ? (double)t->data[ix] : 0.0); }
  if (m == "sum" && !a.empty()) { auto t = px_to_tensor(a[0]); double s = 0; for (float x : t->data) s += x; return PxVal(s); }
  if (m == "mean" && !a.empty()) { auto t = px_to_tensor(a[0]); double s = 0; for (float x : t->data) s += x; return PxVal(t->data.empty() ? 0.0 : s / t->data.size()); }
  if (m == "matmul" && a.size() >= 2) return px_mk_tensor(px_matmul_native(*px_to_tensor(a[0]), *px_to_tensor(a[1])));
  if (m == "cosine" && a.size() >= 2) return PxVal(px_vec_cos(px_to_floats(a[0]), px_to_floats(a[1])));
  if (m == "embed" && !a.empty()) {
    int dim = a.size() >= 2 ? std::max(8, std::min(2048, (int)a[1].toInt())) : 128;
    auto t = std::make_shared<PxTensor>(1, dim); t->data = px_embed_text(a[0].toStr(), dim);
    return px_mk_tensor(t);
  }
  if (m == "mlp" && !a.empty() && a[0].k == PxVal::K_LIST && a[0].lv && a[0].lv->size() >= 2) {
    std::vector<int> ds; for (auto& x : *a[0].lv) ds.push_back(std::max(1, (int)x.toInt()));
    std::string ac = a.size() >= 2 ? a[1].toStr() : "tanh";
    int code = (ac == "relu") ? 1 : (ac == "sigmoid" ? 2 : 0);
    float lr = a.size() >= 3 ? (float)a[2].toDbl() : 0.02f;
    uint64_t sd = a.size() >= 4 ? (uint64_t)a[3].toInt() : 42ULL;
    return px_mk_mlp(std::make_shared<PxMlp>(ds, code, lr, sd));
  }
  if (m == "train" && a.size() >= 3 && a[0].k == PxVal::K_MLP && a[0].mlpv) {
    auto& net = *a[0].mlpv;
    auto toBatch = [](const PxVal& v, int w) {
      std::vector<std::vector<float>> out;
      if (v.k == PxVal::K_LIST && v.lv) {
        for (auto& r : *v.lv) {
          std::vector<float> row(w, 0.0f);
          if (r.k == PxVal::K_LIST && r.lv) { for (int c = 0; c < std::min(w, (int)r.lv->size()); ++c) row[c] = (float)(*r.lv)[c].toDbl(); }
          else row[0] = (float)r.toDbl();
          out.push_back(std::move(row));
        }
      }
      return out;
    };
    int eps = a.size() >= 4 ? std::max(1, (int)a[3].toInt()) : 200;
    return PxVal(net.train(toBatch(a[1], net.dims.front()), toBatch(a[2], net.dims.back()), eps));
  }
  if (m == "predict" && a.size() >= 2 && a[0].k == PxVal::K_MLP && a[0].mlpv) {
    auto& net = *a[0].mlpv;
    std::vector<float> in(net.dims.front(), 0.0f), raw = px_to_floats(a[1]);
    for (size_t i = 0; i < std::min(in.size(), raw.size()); ++i) in[i] = raw[i];
    auto res = net.forward(in);
    PxVal o = PxVal::mkList(); for (float x : res) o.lv->push_back(PxVal((double)x));
    return o;
  }
  if (m == "save" && a.size() >= 2 && a[0].k == PxVal::K_MLP && a[0].mlpv) {
    std::ofstream f(a[1].toStr(), std::ios::binary); if (!f.good()) return PxVal(false);
    auto& net = *a[0].mlpv; int32_t magic = 0x50584149, ver = 1, nd = (int32_t)net.dims.size();
    f.write((char*)&magic, 4); f.write((char*)&ver, 4); f.write((char*)&net.actCode, 4); f.write((char*)&net.lr, 4); f.write((char*)&net.step, 4); f.write((char*)&nd, 4);
    for (int d : net.dims) f.write((char*)&d, 4);
    for (size_t l = 0; l < net.W.size(); ++l) {
      f.write((char*)net.W[l].data(), (std::streamsize)(net.W[l].size() * 4));
      f.write((char*)net.b[l].data(), (std::streamsize)(net.b[l].size() * 4));
    }
    return PxVal(f.good());
  }
  handled = false;
  return PxVal();
}

struct PxVecRow { std::string id, text; std::vector<float> vec; };
static std::string px_fdb_path = ".pxdb";
static std::map<std::string, std::vector<PxVal>> px_fdb_tables;
static std::map<std::string, std::vector<PxVecRow>> px_fdb_vecs;

static std::string px_db_norm(const std::string& m) {
  if (m == "kholo") return "open"; if (m == "bachao") return "save"; if (m == "rakho") return "set";
  if (m == "lo") return "get"; if (m == "hai") return "has"; if (m == "mitao") return "del";
  if (m == "kunji") return "keys"; if (m == "soochi") return "tables"; if (m == "daalo") return "insert";
  if (m == "dhundo") return "find"; if (m == "gino") return "count"; if (m == "hatao") return "deleteWhere";
  if (m == "yaadRakho") return "vecPut"; if (m == "yaadDhundo") return "vecSearch"; return m;
}

static PxVal px_mod_fastdb(const std::string& rawM, const std::vector<PxVal>& a) {
  std::lock_guard<std::mutex> lk(px_db_mtx);
  std::string m = px_db_norm(rawM);
  if (m == "open" && !a.empty()) { px_fdb_path = a[0].toStr(); px_fdb_tables.clear(); px_fdb_vecs.clear(); return PxVal(true); }
  if (m == "save") { px_db_flush(); return PxVal(true); }
  if (m == "set" && a.size() >= 2) { px_db_ensure(); (*px_db_mem.mv)[a[0].toStr()] = PxVal(a[1].toStr()); px_db_flush(); return PxVal(true); }
  if (m == "get" && !a.empty()) { px_db_ensure(); auto it = px_db_mem.mv->find(a[0].toStr()); return it != px_db_mem.mv->end() ? it->second : (a.size() > 1 ? a[1] : PxVal("")); }
  if (m == "has" && !a.empty()) { px_db_ensure(); return PxVal(px_db_mem.mv->count(a[0].toStr()) > 0); }
  if (m == "del" && !a.empty()) { px_db_ensure(); px_db_mem.mv->erase(a[0].toStr()); px_db_flush(); return PxVal(true); }
  if (m == "keys") { px_db_ensure(); PxVal o = PxVal::mkList(); for (auto& kv : *px_db_mem.mv) o.lv->push_back(PxVal(kv.first)); return o; }
  if (m == "tables") { PxVal o = PxVal::mkList(); for (auto& kv : px_fdb_tables) o.lv->push_back(PxVal(kv.first)); return o; }
  if (m == "insert" && a.size() >= 2) { auto& rows = px_fdb_tables[a[0].toStr()]; rows.push_back(a[1]); return PxVal((int64_t)rows.size()); }
  if (m == "count" && !a.empty()) { auto it = px_fdb_tables.find(a[0].toStr()); return PxVal((int64_t)(it == px_fdb_tables.end() ? 0 : it->second.size())); }
  if (m == "find" && !a.empty()) {
    PxVal o = PxVal::mkList();
    auto it = px_fdb_tables.find(a[0].toStr());
    if (it == px_fdb_tables.end()) return o;
    bool hasW = (a.size() >= 2 && a[1].k == PxVal::K_MAP && a[1].mv && !a[1].mv->empty());
    for (auto& r : it->second) {
      bool ok = true;
      if (hasW) {
        if (r.k != PxVal::K_MAP || !r.mv) ok = false;
        else for (auto& kv : *a[1].mv) { auto f = r.mv->find(kv.first); if (f == r.mv->end() || f->second.toStr() != kv.second.toStr()) { ok = false; break; } }
      }
      if (ok) o.lv->push_back(r);
    }
    return o;
  }
  if (m == "vecPut" && a.size() >= 3) {
    auto& ls = px_fdb_vecs[a[0].toStr()];
    std::string id = a[1].toStr(), txt = a[2].toStr();
    std::vector<float> vec = (a.size() >= 4) ? px_to_floats(a[3]) : px_embed_text(txt, 128);
    px_vec_norm(vec);
    for (auto& e : ls) if (e.id == id) { e.text = txt; e.vec = vec; return PxVal(true); }
    ls.push_back({id, txt, std::move(vec)});
    return PxVal(true);
  }
  if (m == "vecSearch" && a.size() >= 2) {
    PxVal o = PxVal::mkList();
    auto it = px_fdb_vecs.find(a[0].toStr());
    if (it == px_fdb_vecs.end() || it->second.empty()) return o;
    int topK = a.size() >= 3 ? std::max(1, (int)a[2].toInt()) : 5;
    int dim = (int)it->second[0].vec.size();
    std::vector<float> qv = (a[1].k == PxVal::K_TENSOR || a[1].k == PxVal::K_LIST) ? px_to_floats(a[1]) : px_embed_text(a[1].toStr(), dim);
    std::vector<std::pair<double, const PxVecRow*>> sc;
    for (auto& e : it->second) sc.push_back({px_vec_cos(qv, e.vec), &e});
    std::sort(sc.begin(), sc.end(), [](const auto& x, const auto& y) { return x.first > y.first; });
    for (int i = 0; i < std::min(topK, (int)sc.size()); ++i) {
      o.lv->push_back(PxVal::mkMap({{"id", PxVal(sc[i].second->id)}, {"text", PxVal(sc[i].second->text)}, {"score", PxVal(sc[i].first)}}));
    }
    return o;
  }
  return PxVal();
}
'''

# 1) Create PxCppAiDbRuntime.java
aidb_lines = [
    f"package {pkg_name};\n\n",
    "final class PxCppAiDbRuntime {\n",
    "    private PxCppAiDbRuntime() {}\n\n",
    "    static void appendNativeAiAndDb(StringBuilder sb) {\n",
]
for line in CPP_AI_DB.splitlines(True):
    aidb_lines.append(f"        sb.append({json.dumps(line, ensure_ascii=True)});\n")
aidb_lines.append("    }\n}\n")
aidb_path = os.path.join(os.path.dirname(paths["PxCppRuntime.java"]), "PxCppAiDbRuntime.java")
open(aidb_path, "w", encoding="utf-8").write("".join(aidb_lines))
print("[OK] 1/4 Created PxCppAiDbRuntime.java")

# 2) Patch PxCppRuntime.java
if "PxCppAiDbRuntime" not in rt_txt:
    rt_txt = must_replace(rt_txt,
        "appendBuiltinsAndModules(sb);",
        "PxCppAiDbRuntime.appendNativeAiAndDb(sb);\n        appendBuiltinsAndModules(sb);",
        "appendBuiltinsAndModules")
    rt_txt = must_replace(rt_txt,
        "struct PxTaskBox;",
        "struct PxTaskBox; struct PxTensor; struct PxMlp;",
        "struct PxTaskBox")
    rt_txt = must_replace(rt_txt,
        "K_FN, K_TASK };",
        "K_FN, K_TASK, K_TENSOR, K_MLP };",
        "Kind enum")
    rt_txt = must_replace(rt_txt,
        r'std::shared_ptr<PxTaskBox> tv;\n',
        r'std::shared_ptr<PxTaskBox> tv;\n std::shared_ptr<PxTensor> tsv;\n std::shared_ptr<PxMlp> mlpv;\n',
        "PxVal tv field")
    rt_txt = must_replace(rt_txt,
        r'return k == K_TASK ? \"<task>\" : \"<fn>\";',
        r'if (k == K_TENSOR) return \"<tensor>\"; if (k == K_MLP) return \"<mlp>\"; return k == K_TASK ? \"<task>\" : \"<fn>\";',
        "PxVal toStr")
    rt_txt = must_replace(rt_txt,
        r'\"fn\",\"task\"',
        r'\"fn\",\"task\",\"tensor\",\"mlp\"',
        "type table")
    rt_txt = must_replace(rt_txt,
        r'if (mod == \"json\") {',
        r'if (mod == \"ai\" || mod == \"dimag\") { bool _h = false; return px_mod_ai(m, a, _h); }\n'
        r' if (mod == \"db\" || mod == \"khata\") return px_mod_fastdb(m, a);\n'
        r' if (mod == \"ml\" || mod == \"vec\") { bool _h = false; PxVal _r = px_mod_ai(m, a, _h); if (_h) return _r; }\n'
        r' if (mod == \"json\") {',
        "px_mod dispatch")
    open(paths["PxCppRuntime.java"], "w", encoding="utf-8").write(rt_txt)
    print("[OK] 2/4 Patched PxCppRuntime.java")
else:
    print("[SKIP] 2/4 PxCppRuntime.java already patched")

# 3) Patch PxCppCodeGen.java (Unboxed bare-metal native fn + 64-bit LL literals)
cg = open(paths["PxCppCodeGen.java"], "r", encoding="utf-8").read()
if '"dimag"' not in cg:
    cg = cg.replace('"ml", "vec", "game", "khel"', '"ml", "vec", "ai", "dimag", "game", "khel"', 1)
if "px_raw_" not in cg:
    cg = must_replace(cg,
        'if (v instanceof Boolean) return ((Boolean) v).booleanValue() ? "true" : "false";',
        'if (v instanceof Boolean) return ((Boolean) v).booleanValue() ? "true" : "false";\n'
        '            if (v instanceof Long) return v + "LL";',
        "PxCppCodeGen Long literal")
    fn_pat = re.compile(
        r'(//\s*Function definitions\s*for\s*\(\s*Map\.Entry<String,\s*PxAst\.FunctionDecl>\s*fe\s*:\s*allFns\.entrySet\(\)\s*\)\s*\{\s*'
        r'String\s+qf\s*=\s*fe\.getKey\(\)\s*;\s*'
        r'PxAst\.FunctionDecl\s+f\s*=\s*fe\.getValue\(\)\s*;\s*'
        r'ctx\.cur\s*=\s*fnOwners\.get\(qf\)\s*;)',
        re.MULTILINE
    )
    native_unboxed = r'''
            if (f.isNative) {
                String fid = PxProjectCompiler.safeJavaId(qf);
                String retT = cppType(f.returnType);
                sb.append("static ").append(retT).append(" px_raw_").append(fid).append("(");
                Set<String> ndec = new HashSet<String>();
                for (int i = 0; i < f.params.size(); i++) {
                    if (i > 0) sb.append(", ");
                    PxAst.Param p = f.params.get(i);
                    ndec.add(p.name);
                    sb.append(cppType(p.typeName)).append(" ").append(p.name);
                }
                sb.append(") {\n");
                emitCppStmts(f.body, sb, "  ", ndec);
                if (!"void".equals(f.returnType)) {
                    String dr = ("text".equals(f.returnType) || "string".equals(f.returnType)) ? "\"\""
                            : (("flag".equals(f.returnType) || "bool".equals(f.returnType)) ? "false" : "0");
                    sb.append("  return ").append(dr).append(";\n");
                }
                sb.append("}\n\n");
                sb.append("static PxVal px_fn_").append(fid).append("(const std::vector<PxVal>& _a) {\n");
                StringBuilder cArgs = new StringBuilder();
                for (int i = 0; i < f.params.size(); i++) {
                    if (i > 0) cArgs.append(", ");
                    PxAst.Param p = f.params.get(i);
                    String pt = p.typeName;
                    String defE = p.defaultValue != null ? emitValExpr(p.defaultValue, allFns, allCls, modAliases, Collections.<String>emptySet(), globals, null) : "PxVal()";
                    String ae = "(_a.size() > " + i + " ? _a[" + i + "] : " + defE + ")";
                    if ("dec".equals(pt) || "double".equals(pt)) cArgs.append("(").append(ae).append(").toDbl()");
                    else if ("flag".equals(pt) || "bool".equals(pt)) cArgs.append("(").append(ae).append(").toBool()");
                    else if ("text".equals(pt) || "string".equals(pt)) cArgs.append("(").append(ae).append(").toStr()");
                    else cArgs.append("(").append(ae).append(").toInt()");
                }
                if ("void".equals(f.returnType)) {
                    sb.append("  px_raw_").append(fid).append("(").append(cArgs).append(");\n  return PxVal();\n}\n\n");
                } else {
                    sb.append("  return PxVal(px_raw_").append(fid).append("(").append(cArgs).append("));\n}\n\n");
                }
                continue;
            }'''
    cg, hit = fn_pat.subn(lambda m: m.group(1) + native_unboxed, cg, count=1)
    if hit != 1:
        raise SystemExit("[ERR] PxCppCodeGen Function definitions anchor nahi mila")
    open(paths["PxCppCodeGen.java"], "w", encoding="utf-8").write(cg)
    print("[OK] 3/4 Patched PxCppCodeGen.java")
else:
    print("[SKIP] 3/4 PxCppCodeGen.java already patched")

# 4) Patch PxCli.java (-O3 -ffast-math -funroll-loops)
cli = open(paths["PxCli.java"], "r", encoding="utf-8").read()
if '"-O2"' in cli:
    cli = cli.replace('"-std=c++17", "-O2", "-pthread"', '"-std=c++17", "-O3", "-ffast-math", "-funroll-loops", "-pthread"', 1)
    open(paths["PxCli.java"], "w", encoding="utf-8").write(cli)
    print("[OK] 4/4 Patched PxCli.java (-O3 -ffast-math -funroll-loops)")
else:
    print("[SKIP] 4/4 PxCli.java already -O3")

print("ALL 4 PX (.px) NATIVE METAL PATCHES DONE!")
