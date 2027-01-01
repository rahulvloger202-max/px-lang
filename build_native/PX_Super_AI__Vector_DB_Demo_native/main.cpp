#include <iostream>
#include <fstream>
#include <sstream>
#include <cmath>
#include <algorithm>
#include <string>
#include <vector>
#include <map>
#include <memory>
#include <functional>
#include <cstdint>
#include <chrono>
#include <ctime>
#include <thread>
#include <future>
#include <mutex>
#include <atomic>
#include <random>
#include <regex>
#include <filesystem>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <stdexcept>
#if !defined(__EMSCRIPTEN__)
#ifdef _WIN32
#include <winsock2.h>
#include <ws2tcpip.h>
#pragma comment(lib, "ws2_32.lib")
#define PX_SOCK SOCKET
#define PX_BAD_SOCK INVALID_SOCKET
#define PX_CLOSE(s) closesocket(s)
#else
#include <sys/types.h>
#include <sys/socket.h>
#include <netdb.h>
#include <arpa/inet.h>
#include <unistd.h>
#define PX_SOCK int
#define PX_BAD_SOCK (-1)
#define PX_CLOSE(s) ::close(s)
#endif
#endif

namespace fs = std::filesystem;
struct PxTaskBox; struct PxTensor; struct PxMlp;
struct PxVal {
    enum Kind { K_NULL, K_INT, K_DBL, K_BOOL, K_STR, K_LIST, K_MAP, K_FN, K_TASK, K_TENSOR, K_MLP };
    Kind k = K_NULL; int64_t iv = 0; double dv = 0.0; bool bv = false; std::string sv;
    std::shared_ptr<std::vector<PxVal>> lv;
    std::shared_ptr<std::map<std::string, PxVal>> mv;
    std::function<PxVal(const std::vector<PxVal>&)> fv;
    std::shared_ptr<PxTaskBox> tv;
 std::shared_ptr<PxTensor> tsv;
 std::shared_ptr<PxMlp> mlpv;
    PxVal() = default;
    PxVal(int64_t x) : k(K_INT), iv(x) {}
    PxVal(int x) : k(K_INT), iv(x) {}
    PxVal(double x) : k(K_DBL), dv(x) {}
    PxVal(bool x) : k(K_BOOL), bv(x) {}
    PxVal(const char* s) : k(K_STR), sv(s ? s : "") {}
    PxVal(std::string s) : k(K_STR), sv(std::move(s)) {}
    PxVal(std::function<PxVal(const std::vector<PxVal>&)> f) : k(K_FN), fv(std::move(f)) {}
    static PxVal mkList(std::initializer_list<PxVal> xs = {}) { PxVal v; v.k = K_LIST; v.lv = std::make_shared<std::vector<PxVal>>(xs); return v; }
    static PxVal mkMap(std::initializer_list<std::pair<const std::string, PxVal>> xs = {}) { PxVal v; v.k = K_MAP; v.mv = std::make_shared<std::map<std::string, PxVal>>(xs); return v; }
    bool toBool() const {
        if (k == K_NULL) return false; if (k == K_BOOL) return bv; if (k == K_INT) return iv != 0; if (k == K_DBL) return dv != 0.0;
        if (k == K_STR) return !sv.empty() && sv != "false" && sv != "nahi" && sv != "0";
        if (k == K_LIST) return lv && !lv->empty(); if (k == K_MAP) return mv && !mv->empty(); return true;
    }
    int64_t toInt() const {
        if (k == K_INT) return iv; if (k == K_DBL) return (int64_t)dv; if (k == K_BOOL) return bv ? 1 : 0;
        if (k == K_STR) { try { return std::stoll(sv); } catch (...) { try { return (int64_t)std::stod(sv); } catch (...) { return 0; } } } return 0;
    }
    double toDbl() const {
        if (k == K_DBL) return dv; if (k == K_INT) return (double)iv; if (k == K_BOOL) return bv ? 1.0 : 0.0;
        if (k == K_STR) { try { return std::stod(sv); } catch (...) { return 0.0; } } return 0.0;
    }
    std::string toStr() const {
        if (k == K_NULL) return ""; if (k == K_STR) return sv; if (k == K_BOOL) return bv ? "true" : "false";
        if (k == K_INT) return std::to_string(iv);
        if (k == K_DBL) { std::ostringstream o; o << dv; return o.str(); }
        if (k == K_LIST) { std::string s = "["; for (size_t i = 0; i < lv->size(); ++i) { if (i) s += ", "; s += (*lv)[i].toStr(); } return s + "]"; }
        if (k == K_MAP) { std::string s = "{"; size_t i = 0; for (auto& kv : *mv) { if (i++) s += ", "; s += kv.first + "=" + kv.second.toStr(); } return s + "}"; }
        if (k == K_TENSOR) return "<tensor>"; if (k == K_MLP) return "<mlp>"; return k == K_TASK ? "<task>" : "<fn>";
    }
    PxVal getProp(const std::string& p) const {
        if (k == K_MAP && mv) { auto it = mv->find(p); if (it != mv->end()) return it->second; if (p == "len" || p == "size" || p == "lambai") return PxVal((int64_t)mv->size()); if (p == "empty" || p == "khali") return PxVal(mv->empty()); }
        if (k == K_LIST && lv) { if (p == "len" || p == "size" || p == "lambai" || p == "ginti") return PxVal((int64_t)lv->size()); if (p == "empty" || p == "khali") return PxVal(lv->empty()); if (p == "first" || p == "pehla") return lv->empty() ? PxVal() : lv->front(); if (p == "last" || p == "aakhiri") return lv->empty() ? PxVal() : lv->back(); }
        if (k == K_STR) { if (p == "len" || p == "size" || p == "lambai") return PxVal((int64_t)sv.size()); if (p == "empty" || p == "khali") return PxVal(sv.empty()); }
        return PxVal();
    }
    void setProp(const std::string& p, const PxVal& v) { if (k == K_MAP && mv) (*mv)[p] = v; }
    PxVal getIdx(const PxVal& idx) const {
        if (k == K_LIST && lv) { int64_t i = idx.toInt(); if (i < 0) i += (int64_t)lv->size(); return (i >= 0 && (size_t)i < lv->size()) ? (*lv)[i] : PxVal(); }
        if (k == K_MAP && mv) { auto it = mv->find(idx.toStr()); return it != mv->end() ? it->second : PxVal(); }
        if (k == K_STR) { int64_t i = idx.toInt(); if (i < 0) i += (int64_t)sv.size(); return (i >= 0 && (size_t)i < sv.size()) ? PxVal(std::string(1, sv[i])) : PxVal(""); }
        return PxVal();
    }
    void setIdx(const PxVal& idx, const PxVal& v) {
        if (k == K_LIST && lv) { int64_t i = idx.toInt(); if (i < 0) i += (int64_t)lv->size(); if (i >= 0 && (size_t)i < lv->size()) (*lv)[i] = v; else if ((size_t)i == lv->size()) lv->push_back(v); }
        else if (k == K_MAP && mv) (*mv)[idx.toStr()] = v;
    }
    PxVal operator-() const { return k == K_DBL ? PxVal(-dv) : PxVal(-toInt()); }
    PxVal operator+(const PxVal& r) const {
        if (k == K_LIST && r.k == K_LIST) { PxVal o = mkList(); o.lv->insert(o.lv->end(), lv->begin(), lv->end()); o.lv->insert(o.lv->end(), r.lv->begin(), r.lv->end()); return o; }
        if (k == K_STR || r.k == K_STR) return PxVal(toStr() + r.toStr());
        if (k == K_DBL || r.k == K_DBL) return PxVal(toDbl() + r.toDbl()); return PxVal(toInt() + r.toInt());
    }
    PxVal operator-(const PxVal& r) const { return (k == K_DBL || r.k == K_DBL) ? PxVal(toDbl() - r.toDbl()) : PxVal(toInt() - r.toInt()); }
    PxVal operator*(const PxVal& r) const {
        if (k == K_STR && (r.k == K_INT || r.k == K_DBL)) { std::string o; int64_t n = std::max<int64_t>(0, r.toInt()); for (int64_t i = 0; i < n; ++i) o += sv; return PxVal(o); }
        return (k == K_DBL || r.k == K_DBL) ? PxVal(toDbl() * r.toDbl()) : PxVal(toInt() * r.toInt());
    }
    PxVal operator/(const PxVal& r) const { if (k == K_DBL || r.k == K_DBL) { double b = r.toDbl(); return PxVal(b == 0.0 ? 0.0 : toDbl() / b); } int64_t b = r.toInt(); return PxVal(b == 0 ? (int64_t)0 : toInt() / b); }
    PxVal operator%(const PxVal& r) const { int64_t b = r.toInt(); return PxVal(b == 0 ? (int64_t)0 : toInt() % b); }
    PxVal operator&(const PxVal& r) const { return PxVal(toInt() & r.toInt()); }
    PxVal operator|(const PxVal& r) const { return PxVal(toInt() | r.toInt()); }
    PxVal operator^(const PxVal& r) const { return PxVal(toInt() ^ r.toInt()); }
    PxVal operator<<(const PxVal& r) const { return PxVal(toInt() << r.toInt()); }
    PxVal operator>>(const PxVal& r) const { return PxVal(toInt() >> r.toInt()); }
    bool eq(const PxVal& r) const {
        if (k == K_NULL && r.k == K_NULL) return true; if (k == K_NULL || r.k == K_NULL) return false;
        if ((k == K_INT || k == K_DBL) && (r.k == K_INT || r.k == K_DBL)) return toDbl() == r.toDbl();
        if (k == K_BOOL && r.k == K_BOOL) return bv == r.bv; if (k == K_STR && r.k == K_STR) return sv == r.sv;
        if (k == K_LIST && r.k == K_LIST) return lv == r.lv; if (k == K_MAP && r.k == K_MAP) return mv == r.mv; return false;
    }
    PxVal operator==(const PxVal& r) const { return PxVal(eq(r)); }
    PxVal operator!=(const PxVal& r) const { return PxVal(!eq(r)); }
    PxVal operator<(const PxVal& r) const { return PxVal(toDbl() < r.toDbl()); }
    PxVal operator<=(const PxVal& r) const { return PxVal(toDbl() <= r.toDbl()); }
    PxVal operator>(const PxVal& r) const { return PxVal(toDbl() > r.toDbl()); }
    PxVal operator>=(const PxVal& r) const { return PxVal(toDbl() >= r.toDbl()); }
};
struct PxTaskBox { std::shared_future<PxVal> fut; };
struct PxThrow { PxVal val; PxThrow(PxVal v) : val(std::move(v)) {} };
static PxVal px_cli_args = PxVal::mkList();
static int64_t px_last_exit = 0;
static PxVal px_invoke(const PxVal& fn, const std::vector<PxVal>& a) { return (fn.k == PxVal::K_FN && fn.fv) ? fn.fv(a) : PxVal(); }
static PxVal px_range(const PxVal& a, const PxVal& b) { PxVal o = PxVal::mkList(); for (int64_t i = a.toInt(), e = b.toInt(); i <= e; ++i) o.lv->push_back(PxVal(i)); return o; }
static std::vector<PxVal> px_iter(const PxVal& c) {
    std::vector<PxVal> o; if (c.k == PxVal::K_LIST && c.lv) return *c.lv;
    if (c.k == PxVal::K_MAP && c.mv) { for (auto& kv : *c.mv) o.push_back(PxVal(kv.first)); }
    else if (c.k == PxVal::K_STR) { for (char ch : c.sv) o.push_back(PxVal(std::string(1, ch))); } return o;
}
static PxVal px_in(const PxVal& l, const PxVal& r) {
    if (r.k == PxVal::K_LIST && r.lv) { for (auto& x : *r.lv) if (x.eq(l)) return PxVal(true); return PxVal(false); }
    if (r.k == PxVal::K_MAP && r.mv) return PxVal(r.mv->count(l.toStr()) > 0);
    return PxVal(r.toStr().find(l.toStr()) != std::string::npos);
}
static PxVal px_slice(const PxVal& obj, const PxVal& s0, const PxVal& e0) {
    int64_t st = s0.toInt(), en = e0.toInt();
    if (obj.k == PxVal::K_LIST && obj.lv) { int64_t sz = obj.lv->size(); if (en > sz) en = sz; if (st < 0) st += sz; if (en < 0) en += sz; st = std::max<int64_t>(0, std::min(sz, st)); en = std::max(st, std::min(sz, en)); PxVal o = PxVal::mkList(); for (int64_t i = st; i < en; ++i) o.lv->push_back((*obj.lv)[i]); return o; }
    if (obj.k == PxVal::K_STR) { int64_t sz = obj.sv.size(); if (en > sz) en = sz; if (st < 0) st += sz; if (en < 0) en += sz; st = std::max<int64_t>(0, std::min(sz, st)); en = std::max(st, std::min(sz, en)); return PxVal(obj.sv.substr(st, en - st)); }
    return PxVal();
}
static std::string px_json_esc(const std::string& s) {
    std::string o = "\"";
    for (unsigned char c : s) {
        if (c == '"') o += "\\\""; else if (c == '\\') o += "\\\\"; else if (c == '\n') o += "\\n";
        else if (c == '\r') o += "\\r"; else if (c == '\t') o += "\\t"; else o += (char)c;
    } return o + "\"";
}
static std::string px_json_str(const PxVal& v) {
    if (v.k == PxVal::K_NULL) return "null"; if (v.k == PxVal::K_BOOL) return v.bv ? "true" : "false";
    if (v.k == PxVal::K_INT) return std::to_string(v.iv);
    if (v.k == PxVal::K_DBL) { std::ostringstream o; o << v.dv; return o.str(); }
    if (v.k == PxVal::K_STR) return px_json_esc(v.sv);
    if (v.k == PxVal::K_LIST && v.lv) { std::string o = "["; for (size_t i = 0; i < v.lv->size(); ++i) { if (i) o += ","; o += px_json_str((*v.lv)[i]); } return o + "]"; }
    if (v.k == PxVal::K_MAP && v.mv) { std::string o = "{"; size_t i = 0; for (auto& kv : *v.mv) { if (i++) o += ","; o += px_json_esc(kv.first) + ":" + px_json_str(kv.second); } return o + "}"; }
    return "null";
}
struct PxJsonP { const std::string& s; size_t p = 0;
    void ws() { while (p < s.size() && (s[p] == ' ' || s[p] == '\t' || s[p] == '\r' || s[p] == '\n')) ++p; }
    std::string str() { std::string o; if (p < s.size() && s[p] == '"') ++p; while (p < s.size() && s[p] != '"') { if (s[p] == '\\' && p + 1 < s.size()) { char e = s[++p]; o += (e == 'n' ? '\n' : e == 'r' ? '\r' : e == 't' ? '\t' : e); ++p; } else o += s[p++]; } if (p < s.size() && s[p] == '"') ++p; return o; }
    PxVal val() { ws(); if (p >= s.size()) return PxVal(); char c = s[p];
        if (c == '"') return PxVal(str());
        if (c == '[') { ++p; PxVal l = PxVal::mkList(); ws(); if (p < s.size() && s[p] == ']') { ++p; return l; } while (p < s.size()) { l.lv->push_back(val()); ws(); if (p < s.size() && s[p] == ',') { ++p; continue; } if (p < s.size() && s[p] == ']') ++p; break; } return l; }
        if (c == '{') { ++p; PxVal m = PxVal::mkMap(); ws(); if (p < s.size() && s[p] == '}') { ++p; return m; } while (p < s.size()) { ws(); std::string k = str(); ws(); if (p < s.size() && s[p] == ':') ++p; (*m.mv)[k] = val(); ws(); if (p < s.size() && s[p] == ',') { ++p; continue; } if (p < s.size() && s[p] == '}') ++p; break; } return m; }
        if (s.compare(p, 4, "true") == 0) { p += 4; return PxVal(true); }
        if (s.compare(p, 5, "false") == 0) { p += 5; return PxVal(false); }
        if (s.compare(p, 4, "null") == 0) { p += 4; return PxVal(); }
        size_t st = p; bool isD = false; if (s[p] == '-') ++p; while (p < s.size() && (std::isdigit((unsigned char)s[p]) || s[p] == '.' || s[p] == 'e' || s[p] == 'E' || s[p] == '+' || s[p] == '-')) { if (s[p] == '.' || s[p] == 'e' || s[p] == 'E') isD = true; ++p; }
        std::string num = s.substr(st, p - st); try { return isD ? PxVal(std::stod(num)) : PxVal((int64_t)std::stoll(num)); } catch (...) { return PxVal(); }
    }
};
static PxVal px_json_parse(const std::string& raw) { PxJsonP jp{raw, 0}; return jp.val(); }
static std::string px_hex(const std::string& s) { static const char* hx = "0123456789abcdef"; std::string o; o.reserve(s.size() * 2); for (unsigned char c : s) { o += hx[c >> 4]; o += hx[c & 15]; } return o; }
static std::string px_unhex(const std::string& s) { std::string o; for (size_t i = 0; i + 1 < s.size(); i += 2) { try { o += (char)std::stoi(s.substr(i, 2), nullptr, 16); } catch (...) {} } return o; }
static std::string px_b64_enc(const std::string& in) { static const char* T = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"; std::string o; int v = 0, b = -6; for (unsigned char c : in) { v = (v << 8) + c; b += 8; while (b >= 0) { o += T[(v >> b) & 63]; b -= 6; } } if (b > -6) o += T[((v << 8) >> (b + 8)) & 63]; while (o.size() % 4) o += '='; return o; }
static std::string px_b64_dec(const std::string& in) { static const std::string T = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"; std::string o; int v = 0, b = -8; for (unsigned char c : in) { if (c == '=') break; size_t idx = T.find((char)c); if (idx == std::string::npos) continue; v = (v << 6) + (int)idx; b += 6; if (b >= 0) { o += (char)((v >> b) & 255); b -= 8; } } return o; }
static std::string px_sha256(const std::string& msg) {
    static const uint32_t K[64] = {0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2};
    uint32_t H[8] = {0x6a09e667,0xbb67ae85,0x3c6ef372,0xa54ff53a,0x510e527f,0x9b05688c,0x1f83d9ab,0x5be0cd19};
    std::vector<uint8_t> d(msg.begin(), msg.end()); uint64_t bits = (uint64_t)d.size() * 8ULL; d.push_back(0x80);
    while ((d.size() % 64) != 56) d.push_back(0); for (int i = 7; i >= 0; --i) d.push_back((uint8_t)((bits >> (i * 8)) & 0xFF));
    auto rr = [](uint32_t x, uint32_t n) { return (x >> n) | (x << (32 - n)); };
    for (size_t off = 0; off < d.size(); off += 64) {
        uint32_t W[64]; for (int i = 0; i < 16; ++i) W[i] = ((uint32_t)d[off+i*4]<<24)|((uint32_t)d[off+i*4+1]<<16)|((uint32_t)d[off+i*4+2]<<8)|d[off+i*4+3];
        for (int i = 16; i < 64; ++i) { uint32_t s0 = rr(W[i-15],7)^rr(W[i-15],18)^(W[i-15]>>3); uint32_t s1 = rr(W[i-2],17)^rr(W[i-2],19)^(W[i-2]>>10); W[i] = W[i-16]+s0+W[i-7]+s1; }
        uint32_t a=H[0],b=H[1],c=H[2],e0=H[3],e=H[4],f=H[5],g=H[6],h=H[7];
        for (int i = 0; i < 64; ++i) { uint32_t S1=rr(e,6)^rr(e,11)^rr(e,25), ch=(e&f)^((~e)&g), t1=h+S1+ch+K[i]+W[i], S0=rr(a,2)^rr(a,13)^rr(a,22), mj=(a&b)^(a&c)^(b&c), t2=S0+mj; h=g;g=f;f=e;e=e0+t1;e0=c;c=b;b=a;a=t1+t2; }
        H[0]+=a;H[1]+=b;H[2]+=c;H[3]+=e0;H[4]+=e;H[5]+=f;H[6]+=g;H[7]+=h;
    }
    static const char* hx = "0123456789abcdef"; std::string out; out.reserve(64);
    for (int i = 0; i < 8; ++i) for (int j = 7; j >= 0; --j) out += hx[(H[i] >> (j * 4)) & 15]; return out;
}
static std::mutex px_db_mtx; static PxVal px_db_mem = PxVal::mkMap(); static bool px_db_loaded = false;
static void px_db_ensure() { if (px_db_loaded) return; px_db_loaded = true; std::ifstream f(".pxdb"); if (f.good()) { std::ostringstream ss; ss << f.rdbuf(); PxVal p = px_json_parse(ss.str()); if (p.k == PxVal::K_MAP && p.mv) px_db_mem = p; } }
static void px_db_flush() { std::ofstream f(".pxdb"); if (f.good()) f << px_json_str(px_db_mem); }
#if !defined(__EMSCRIPTEN__)
static void px_net_init() { #ifdef _WIN32
 static bool ok = false; if (!ok) { WSADATA wd; WSAStartup(MAKEWORD(2, 2), &wd); ok = true; } 
#endif
 }
static std::string px_sock_resolve(const std::string& host) {
    px_net_init(); struct addrinfo hints{}, *res = nullptr; hints.ai_family = AF_INET; hints.ai_socktype = SOCK_STREAM;
    if (getaddrinfo(host.c_str(), nullptr, &hints, &res) != 0 || !res) return "";
    char ip[64] = {0}; auto* a = (struct sockaddr_in*)res->ai_addr; inet_ntop(AF_INET, &a->sin_addr, ip, sizeof(ip)); freeaddrinfo(res); return std::string(ip);
}
static bool px_sock_ping(const std::string& host, int port) {
    px_net_init(); struct addrinfo hints{}, *res = nullptr; hints.ai_family = AF_INET; hints.ai_socktype = SOCK_STREAM;
    std::string ps = std::to_string(port); if (getaddrinfo(host.c_str(), ps.c_str(), &hints, &res) != 0 || !res) return false;
    PX_SOCK s = socket(res->ai_family, res->ai_socktype, res->ai_protocol); bool ok = false;
    if (s != PX_BAD_SOCK) { ok = (connect(s, res->ai_addr, (int)res->ai_addrlen) == 0); PX_CLOSE(s); } freeaddrinfo(res); return ok;
}
static std::string px_sock_tcp(const std::string& host, int port, const std::string& pay) {
    px_net_init(); struct addrinfo hints{}, *res = nullptr; hints.ai_family = AF_INET; hints.ai_socktype = SOCK_STREAM;
    std::string ps = std::to_string(port); if (getaddrinfo(host.c_str(), ps.c_str(), &hints, &res) != 0 || !res) return "";
    PX_SOCK s = socket(res->ai_family, res->ai_socktype, res->ai_protocol); std::string out;
    if (s != PX_BAD_SOCK) {
        if (connect(s, res->ai_addr, (int)res->ai_addrlen) == 0) {
            if (!pay.empty()) send(s, pay.c_str(), (int)pay.size(), 0);
            char buf[4096]; int n; while ((n = (int)recv(s, buf, sizeof(buf), 0)) > 0) { out.append(buf, n); if (out.size() >= 65536) break; }
        } PX_CLOSE(s);
    } freeaddrinfo(res); return out;
}
static std::atomic<bool> px_srv_on{false}; static std::atomic<int> px_srv_port{0}; static PX_SOCK px_srv_fd = PX_BAD_SOCK;
static void px_srv_stop() { px_srv_on = false; px_srv_port = 0; if (px_srv_fd != PX_BAD_SOCK) { PX_CLOSE(px_srv_fd); px_srv_fd = PX_BAD_SOCK; } }
static bool px_srv_start(int port, PxVal handler) {
    px_net_init(); px_srv_stop(); int p = (port <= 0 || port > 65535) ? 8080 : port;
    PX_SOCK s = socket(AF_INET, SOCK_STREAM, 0); if (s == PX_BAD_SOCK) return false;
    int opt = 1; setsockopt(s, SOL_SOCKET, SO_REUSEADDR, (const char*)&opt, sizeof(opt));
    struct sockaddr_in addr{}; addr.sin_family = AF_INET; addr.sin_addr.s_addr = INADDR_ANY; addr.sin_port = htons((uint16_t)p);
    if (bind(s, (struct sockaddr*)&addr, sizeof(addr)) != 0 || listen(s, 32) != 0) { PX_CLOSE(s); return false; }
    px_srv_fd = s; px_srv_port = p; px_srv_on = true;
    std::thread([s, handler]() {
        while (px_srv_on) {
            PX_SOCK c = accept(s, nullptr, nullptr); if (c == PX_BAD_SOCK) { if (!px_srv_on) break; continue; }
            std::thread([c, handler]() {
                char buf[8192]; int n = (int)recv(c, buf, sizeof(buf) - 1, 0);
                if (n > 0) {
                    buf[n] = 0; std::string raw(buf, n); std::istringstream iss(raw); std::string meth, rawP, body;
                    iss >> meth >> rawP; size_t sep = raw.find("\r\n\r\n"); if (sep != std::string::npos) body = raw.substr(sep + 4);
                    std::string path = rawP; size_t qi = rawP.find('?'); if (qi != std::string::npos) path = rawP.substr(0, qi);
                    PxVal req = PxVal::mkMap({{"method", PxVal(meth)}, {"path", PxVal(path)}, {"rawPath", PxVal(rawP)}, {"body", PxVal(body)}});
                    PxVal res = px_invoke(handler, {req}); int st = 200; std::string ct = "text/plain; charset=UTF-8", rb;
                    if (res.k == PxVal::K_MAP && res.mv && (res.mv->count("status") || res.mv->count("body"))) {
                        if (res.mv->count("status")) st = (int)(*res.mv)["status"].toInt();
                        if (res.mv->count("type")) ct = (*res.mv)["type"].toStr();
                        PxVal b0 = (*res.mv)["body"]; if (b0.k == PxVal::K_MAP || b0.k == PxVal::K_LIST) { rb = px_json_str(b0); if (!res.mv->count("type")) ct = "application/json"; } else rb = b0.toStr();
                    } else if (res.k == PxVal::K_MAP || res.k == PxVal::K_LIST) { rb = px_json_str(res); ct = "application/json"; } else { rb = res.toStr(); if (!rb.empty() && rb[0] == '<') ct = "text/html; charset=UTF-8"; }
                    std::string out = "HTTP/1.1 " + std::to_string(st) + " OK\r\nContent-Type: " + ct + "\r\nContent-Length: " + std::to_string(rb.size()) + "\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n" + rb;
                    send(c, out.c_str(), (int)out.size(), 0);
                } PX_CLOSE(c);
            }).detach();
        }
    }).detach(); return true;
}
static void px_launch_desktop_ui(const std::string& html, int port) {
    PxVal handler([html](const std::vector<PxVal>&) -> PxVal {
        return PxVal::mkMap({{"status", PxVal((int64_t)200)}, {"type", PxVal("text/html; charset=UTF-8")}, {"body", PxVal(html)}});
    });
    if (!px_srv_start(port, handler)) return;
    std::string url = "http://127.0.0.1:" + std::to_string(px_srv_port.load());
    std::cout << "[PrimX Desktop UI] " << url << " (Ctrl+C to exit)" << std::endl;
#ifdef _WIN32
    std::system(("start \"\" \"" + url + "\"").c_str());
#elif defined(__APPLE__)
    std::system(("open \"" + url + "\"").c_str());
#else
    std::system(("xdg-open \"" + url + "\" >/dev/null 2>&1 &").c_str());
#endif
    while (px_srv_on.load()) std::this_thread::sleep_for(std::chrono::milliseconds(250));
}
#endif
#include <cctype>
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
static PxVal px_builtin(std::string n, const std::vector<PxVal>& a) {
    if (n == "print" || n == "show" || n == "dikhao" || n == "likho" || n == "bolo") { std::cout << (a.empty() ? "" : a[0].toStr()) << std::endl; return PxVal(); }
    if (n == "exit") { std::exit((int)(a.empty() ? 0 : a[0].toInt())); }
    if (n == "input" || n == "pucho") { if (!a.empty()) std::cout << a[0].toStr() << std::flush; std::string ln; std::getline(std::cin, ln); return PxVal(ln); }
    if (n == "sleep" || n == "ruko") { std::this_thread::sleep_for(std::chrono::milliseconds(a.empty() ? 100 : a[0].toInt())); return PxVal(); }
    if ((n == "async" || n == "saath") && !a.empty()) {
        PxVal fn = a[0]; std::vector<PxVal> ca; if (a.size() >= 2) ca.push_back(a[1]);
        PxVal tk; tk.k = PxVal::K_TASK; tk.tv = std::make_shared<PxTaskBox>();
        tk.tv->fut = std::async(std::launch::async, [fn, ca]() { return px_invoke(fn, ca); }).share(); return tk;
    }
    if ((n == "await" || n == "intezaar") && !a.empty()) {
        if (a[0].k == PxVal::K_TASK && a[0].tv) return a[0].tv->fut.get();
        if (a[0].k == PxVal::K_LIST && a[0].lv) { PxVal o = PxVal::mkList(); for (auto& it : *a[0].lv) o.lv->push_back((it.k == PxVal::K_TASK && it.tv) ? it.tv->fut.get() : it); return o; }
        return a[0];
    }
    if ((n == "parallel" || n == "ek_saath") && !a.empty() && a[0].k == PxVal::K_LIST && a[0].lv) {
        std::vector<std::future<PxVal>> fs; for (auto& fn : *a[0].lv) fs.push_back(std::async(std::launch::async, [fn]() { return px_invoke(fn, {}); }));
        PxVal o = PxVal::mkList(); for (auto& f : fs) o.lv->push_back(f.get()); return o;
    }
    if (n == "len" || n == "lambai" || n == "ginti") { if (a.empty()) return PxVal((int64_t)0); if (a[0].k == PxVal::K_LIST) return PxVal((int64_t)a[0].lv->size()); if (a[0].k == PxVal::K_MAP) return PxVal((int64_t)a[0].mv->size()); return PxVal((int64_t)a[0].toStr().size()); }
    if (n == "toNum" || n == "ank") return PxVal(a.empty() ? (int64_t)0 : a[0].toInt());
    if (n == "toDec" || n == "dashamlav") return PxVal(a.empty() ? 0.0 : a[0].toDbl());
    if (n == "toText" || n == "shabd") return PxVal(a.empty() ? std::string("") : a[0].toStr());
    if (n == "toFlag") return PxVal(!a.empty() && a[0].toBool());
    if (n == "abs") return a.empty() ? PxVal((int64_t)0) : (a[0].k == PxVal::K_DBL ? PxVal(std::fabs(a[0].toDbl())) : PxVal(std::llabs(a[0].toInt())));
    if (n == "sqrt" || n == "vargmool") return PxVal(std::sqrt(std::max(0.0, a.empty() ? 0.0 : a[0].toDbl())));
    if (n == "pow") return PxVal(std::pow(a.size() > 0 ? a[0].toDbl() : 0.0, a.size() > 1 ? a[1].toDbl() : 1.0));
    if (n == "min") return PxVal(std::min(a.size() > 0 ? a[0].toInt() : 0, a.size() > 1 ? a[1].toInt() : 0));
    if (n == "max") return PxVal(std::max(a.size() > 0 ? a[0].toInt() : 0, a.size() > 1 ? a[1].toInt() : 0));
    if (n == "round") return PxVal((int64_t)std::llround(a.empty() ? 0.0 : a[0].toDbl()));
    if (n == "floor") return PxVal((int64_t)std::floor(a.empty() ? 0.0 : a[0].toDbl()));
    if (n == "ceil") return PxVal((int64_t)std::ceil(a.empty() ? 0.0 : a[0].toDbl()));
    if (n == "sin") return PxVal(std::sin(a.empty() ? 0.0 : a[0].toDbl())); if (n == "cos") return PxVal(std::cos(a.empty() ? 0.0 : a[0].toDbl()));
    if (n == "upper" || n == "bada") { std::string s = a.empty() ? "" : a[0].toStr(); std::transform(s.begin(), s.end(), s.begin(), ::toupper); return PxVal(s); }
    if (n == "lower" || n == "chhota") { std::string s = a.empty() ? "" : a[0].toStr(); std::transform(s.begin(), s.end(), s.begin(), ::tolower); return PxVal(s); }
    if (n == "trim" || n == "saaf") { std::string s = a.empty() ? "" : a[0].toStr(); size_t b = s.find_first_not_of(" \t\r\n"), e = s.find_last_not_of(" \t\r\n"); return PxVal(b == std::string::npos ? "" : s.substr(b, e - b + 1)); }
    if ((n == "split" || n == "tukde") && !a.empty()) { std::string s = a[0].toStr(), sep = a.size() > 1 ? a[1].toStr() : " "; PxVal o = PxVal::mkList(); size_t p = 0, q; while (!sep.empty() && (q = s.find(sep, p)) != std::string::npos) { o.lv->push_back(PxVal(s.substr(p, q - p))); p = q + sep.size(); } o.lv->push_back(PxVal(s.substr(p))); return o; }
    if ((n == "replace" || n == "badlo") && a.size() >= 3) { std::string s = a[0].toStr(), f = a[1].toStr(), t = a[2].toStr(); if (!f.empty()) { size_t p = 0; while ((p = s.find(f, p)) != std::string::npos) { s.replace(p, f.size(), t); p += t.size(); } } return PxVal(s); }
    if ((n == "contains" || n == "shaamil") && a.size() >= 2) return px_in(a[1], a[0]);
    if ((n == "range" || n == "seema") && !a.empty()) { int64_t st = a.size() > 1 ? a[0].toInt() : 0, en = a.size() > 1 ? a[1].toInt() : a[0].toInt(); PxVal o = PxVal::mkList(); for (int64_t i = st; i < en; ++i) o.lv->push_back(PxVal(i)); return o; }
    if (n == "random" || n == "andaza") { static std::mt19937_64 rg(std::random_device{}()); int64_t lo = a.size() > 1 ? a[0].toInt() : 0, hi = a.size() > 1 ? a[1].toInt() : (a.size() == 1 ? a[0].toInt() : 100); if (lo > hi) std::swap(lo, hi); return PxVal(std::uniform_int_distribution<int64_t>(lo, hi)(rg)); }
    if (n == "startsWith" && a.size() >= 2) { std::string s = a[0].toStr(), p = a[1].toStr(); return PxVal(s.size() >= p.size() && s.compare(0, p.size(), p) == 0); }
    if (n == "endsWith" && a.size() >= 2) { std::string s = a[0].toStr(), p = a[1].toStr(); return PxVal(s.size() >= p.size() && s.compare(s.size() - p.size(), p.size(), p) == 0); }
    if (n == "indexOf" && a.size() >= 2) { auto pos = a[0].toStr().find(a[1].toStr()); return PxVal(pos == std::string::npos ? (int64_t)-1 : (int64_t)pos); }
    if (n == "substr" && a.size() >= 2) { std::string s = a[0].toStr(); int64_t sz = (int64_t)s.size(), st = std::max<int64_t>(0, std::min(sz, a[1].toInt())); int64_t en = a.size() >= 3 ? std::max(st, std::min(sz, a[2].toInt())) : sz; return PxVal(s.substr((size_t)st, (size_t)(en - st))); }
    if ((n == "keys" || n == "kunji") && !a.empty() && a[0].k == PxVal::K_MAP && a[0].mv) { PxVal o = PxVal::mkList(); for (auto& kv : *a[0].mv) o.lv->push_back(PxVal(kv.first)); return o; }
    if ((n == "values" || n == "maan") && !a.empty() && a[0].k == PxVal::K_MAP && a[0].mv) { PxVal o = PxVal::mkList(); for (auto& kv : *a[0].mv) o.lv->push_back(kv.second); return o; }
    if (n == "bytes" && !a.empty()) { PxVal o = PxVal::mkList(); if (a[0].k == PxVal::K_STR) { for (unsigned char c : a[0].sv) o.lv->push_back(PxVal((int64_t)c)); } else { int64_t sz = std::max<int64_t>(0, std::min<int64_t>(1048576, a[0].toInt())); o.lv->assign((size_t)sz, PxVal((int64_t)0)); } return o; }
    if ((n == "clone" || n == "nakal") && !a.empty()) { if (a[0].k == PxVal::K_LIST && a[0].lv) { PxVal o = PxVal::mkList(); *o.lv = *a[0].lv; return o; } if (a[0].k == PxVal::K_MAP && a[0].mv) { PxVal o = PxVal::mkMap(); *o.mv = *a[0].mv; return o; } return a[0]; }
    if ((n == "merge" || n == "milana") && a.size() >= 2) { if (a[0].k == PxVal::K_MAP && a[1].k == PxVal::K_MAP) { PxVal o = PxVal::mkMap(); *o.mv = *a[0].mv; for (auto& kv : *a[1].mv) (*o.mv)[kv.first] = kv.second; return o; } if (a[0].k == PxVal::K_LIST && a[1].k == PxVal::K_LIST) return a[0] + a[1]; }
    if ((n == "unique" || n == "anokha") && !a.empty() && a[0].k == PxVal::K_LIST && a[0].lv) { PxVal o = PxVal::mkList(); for (auto& x : *a[0].lv) { bool dup = false; for (auto& y : *o.lv) if (x.eq(y)) { dup = true; break; } if (!dup) o.lv->push_back(x); } return o; }
    if ((n == "flatten" || n == "seedha") && !a.empty() && a[0].k == PxVal::K_LIST && a[0].lv) { PxVal o = PxVal::mkList(); for (auto& x : *a[0].lv) { if (x.k == PxVal::K_LIST && x.lv) o.lv->insert(o.lv->end(), x.lv->begin(), x.lv->end()); else o.lv->push_back(x); } return o; }
    if (n == "tan") return PxVal(std::tan(a.empty() ? 0.0 : a[0].toDbl()));
    if (n == "atan2") return PxVal(std::atan2(a.size() > 0 ? a[0].toDbl() : 0.0, a.size() > 1 ? a[1].toDbl() : 0.0));
    if (n == "log") return PxVal(std::log(std::max(1e-12, a.empty() ? 1.0 : a[0].toDbl())));
    if (n == "exp") return PxVal(std::exp(a.empty() ? 0.0 : a[0].toDbl()));
    if (n == "isInstance" && a.size() >= 2) return PxVal(a[0].k == PxVal::K_MAP && a[0].mv && a[0].mv->count("__cls") && (*a[0].mv)["__cls"].toStr() == a[1].toStr());
    if (n == "ord") { std::string s = a.empty() ? "" : a[0].toStr(); return PxVal(s.empty() ? (int64_t)0 : (int64_t)(unsigned char)s[0]); }
    if (n == "chr") return PxVal(std::string(1, (char)(a.empty() ? 0 : a[0].toInt())));
    if (n == "type" || n == "prakar") { if (a.empty() || a[0].k == PxVal::K_NULL) return PxVal("null"); static const char* ts[] = {"null","num","dec","flag","text","list","map","fn","task","tensor","mlp"}; return PxVal(ts[a[0].k]); }
    return PxVal();
}
static PxVal px_call_method(PxVal obj, std::string m, const std::vector<PxVal>& a) {
    if (obj.k == PxVal::K_TASK && obj.tv) { if (m == "wait" || m == "get" || m == "result") return obj.tv->fut.get(); return PxVal(); }
    if (obj.k == PxVal::K_LIST && obj.lv) {
        if (m == "add" || m == "push" || m == "jodo") { if (!a.empty()) obj.lv->push_back(a[0]); return PxVal(true); }
        if (m == "pop" || m == "nikalo") { if (obj.lv->empty()) return PxVal(); PxVal r = obj.lv->back(); obj.lv->pop_back(); return r; }
        if (m == "clear" || m == "saaf") { obj.lv->clear(); return PxVal(true); }
        if (m == "len" || m == "size" || m == "lambai") return PxVal((int64_t)obj.lv->size());
        if (m == "reverse" || m == "ulto") { std::reverse(obj.lv->begin(), obj.lv->end()); return obj; }
        if (m == "join" || m == "milao") { std::string sep = a.empty() ? ", " : a[0].toStr(), o; for (size_t i = 0; i < obj.lv->size(); ++i) { if (i) o += sep; o += (*obj.lv)[i].toStr(); } return PxVal(o); }
        if (m == "insert" && a.size() >= 2) { int64_t i = std::max<int64_t>(0, std::min<int64_t>((int64_t)obj.lv->size(), a[0].toInt())); obj.lv->insert(obj.lv->begin() + i, a[1]); return PxVal(true); }
        if (m == "map" && !a.empty()) { PxVal o = PxVal::mkList(); for (size_t i = 0; i < obj.lv->size(); ++i) o.lv->push_back(px_invoke(a[0], {(*obj.lv)[i], PxVal((int64_t)i)})); return o; }
        if (m == "filter" && !a.empty()) { PxVal o = PxVal::mkList(); for (size_t i = 0; i < obj.lv->size(); ++i) if (px_invoke(a[0], {(*obj.lv)[i], PxVal((int64_t)i)}).toBool()) o.lv->push_back((*obj.lv)[i]); return o; }
        if (m == "reduce" && !a.empty()) { PxVal fn = a.size() >= 2 ? a[1] : a[0]; size_t st = a.size() >= 2 ? 0 : 1; PxVal ac = a.size() >= 2 ? a[0] : (obj.lv->empty() ? PxVal() : (*obj.lv)[0]); for (size_t i = st; i < obj.lv->size(); ++i) ac = px_invoke(fn, {ac, (*obj.lv)[i], PxVal((int64_t)i)}); return ac; }
        if (m == "find" && !a.empty()) { for (size_t i = 0; i < obj.lv->size(); ++i) if (px_invoke(a[0], {(*obj.lv)[i], PxVal((int64_t)i)}).toBool()) return (*obj.lv)[i]; return PxVal(); }
        if (m == "any" && !a.empty()) { for (size_t i = 0; i < obj.lv->size(); ++i) if (px_invoke(a[0], {(*obj.lv)[i], PxVal((int64_t)i)}).toBool()) return PxVal(true); return PxVal(false); }
        if (m == "all" && !a.empty()) { for (size_t i = 0; i < obj.lv->size(); ++i) if (!px_invoke(a[0], {(*obj.lv)[i], PxVal((int64_t)i)}).toBool()) return PxVal(false); return PxVal(true); }
        if (m == "forEach" && !a.empty()) { for (size_t i = 0; i < obj.lv->size(); ++i) px_invoke(a[0], {(*obj.lv)[i], PxVal((int64_t)i)}); return PxVal(); }
        if (m == "sortBy" && !a.empty()) { PxVal fn = a[0]; std::sort(obj.lv->begin(), obj.lv->end(), [&fn](const PxVal& x, const PxVal& y) { PxVal kx = px_invoke(fn, {x}), ky = px_invoke(fn, {y}); if ((kx.k == PxVal::K_INT || kx.k == PxVal::K_DBL) && (ky.k == PxVal::K_INT || ky.k == PxVal::K_DBL)) return kx.toDbl() < ky.toDbl(); return kx.toStr() < ky.toStr(); }); return obj; }
        if ((m == "get" || m == "lo") && !a.empty()) return obj.getIdx(a[0]);
        if ((m == "set" || m == "rakho") && a.size() >= 2) { obj.setIdx(a[0], a[1]); return PxVal(true); }
        if ((m == "contains" || m == "shaamil") && !a.empty()) return px_in(a[0], obj);
        if (m == "indexOf" && !a.empty()) { for (size_t i = 0; i < obj.lv->size(); ++i) if ((*obj.lv)[i].eq(a[0])) return PxVal((int64_t)i); return PxVal((int64_t)-1); }
        if (m == "removeAt" && !a.empty()) { int64_t i = a[0].toInt(); if (i >= 0 && (size_t)i < obj.lv->size()) { PxVal r = (*obj.lv)[i]; obj.lv->erase(obj.lv->begin() + i); return r; } return PxVal(); }
        if ((m == "remove" || m == "hatao") && !a.empty()) { for (size_t i = 0; i < obj.lv->size(); ++i) if ((*obj.lv)[i].eq(a[0])) { obj.lv->erase(obj.lv->begin() + i); return PxVal(true); } return PxVal(false); }
        if (m == "slice" && a.size() >= 2) return px_slice(obj, a[0], a[1]);
        if (m == "sort" || m == "kram") { std::sort(obj.lv->begin(), obj.lv->end(), [](const PxVal& x, const PxVal& y) { if ((x.k == PxVal::K_INT || x.k == PxVal::K_DBL) && (y.k == PxVal::K_INT || y.k == PxVal::K_DBL)) return x.toDbl() < y.toDbl(); return x.toStr() < y.toStr(); }); return obj; }
        if (m == "toText") { std::string o; o.reserve(obj.lv->size()); for (auto& b : *obj.lv) o.push_back((char)(b.toInt() & 0xFF)); return PxVal(o); }
        if (m == "toHex") { static const char* hx = "0123456789abcdef"; std::string o; o.reserve(obj.lv->size() * 2); for (auto& b : *obj.lv) { unsigned char v = (unsigned char)(b.toInt() & 0xFF); o += hx[v >> 4]; o += hx[v & 15]; } return PxVal(o); }
        return PxVal();
    }
    if (obj.k == PxVal::K_MAP && obj.mv) {
        auto it = obj.mv->find(m); if (it != obj.mv->end() && it->second.k == PxVal::K_FN) return px_invoke(it->second, a);
        if ((m == "get" || m == "lo") && !a.empty()) { auto f = obj.mv->find(a[0].toStr()); return f != obj.mv->end() ? f->second : (a.size() > 1 ? a[1] : PxVal()); }
        if ((m == "set" || m == "rakho") && a.size() >= 2) { (*obj.mv)[a[0].toStr()] = a[1]; return PxVal(true); }
        if ((m == "has" || m == "hai") && !a.empty()) return PxVal(obj.mv->count(a[0].toStr()) > 0);
        if ((m == "remove" || m == "hatao") && !a.empty()) { auto f = obj.mv->find(a[0].toStr()); if (f == obj.mv->end()) return PxVal(); PxVal r = f->second; obj.mv->erase(f); return r; }
        if (m == "keys" || m == "kunji") { PxVal o = PxVal::mkList(); for (auto& kv : *obj.mv) o.lv->push_back(PxVal(kv.first)); return o; }
        if (m == "values" || m == "maan") { PxVal o = PxVal::mkList(); for (auto& kv : *obj.mv) o.lv->push_back(kv.second); return o; }
        if (m == "clear" || m == "saaf") { obj.mv->clear(); return PxVal(true); }
        if (m == "len" || m == "size" || m == "lambai") return PxVal((int64_t)obj.mv->size());
        return PxVal();
    }
    if (obj.k == PxVal::K_STR) { std::vector<PxVal> sa = {obj}; sa.insert(sa.end(), a.begin(), a.end()); return px_builtin(m, sa); }
    return PxVal();
}
static PxVal px_mod(const std::string& mod, const std::string& m, const std::vector<PxVal>& a) {
    if (mod == "ai" || mod == "dimag") { bool _h = false; return px_mod_ai(m, a, _h); }
 if (mod == "db" || mod == "khata") return px_mod_fastdb(m, a);
 if (mod == "ml" || mod == "vec") { bool _h = false; PxVal _r = px_mod_ai(m, a, _h); if (_h) return _r; }
 if (mod == "json") {
        if ((m == "parse" || m == "padho") && !a.empty()) return px_json_parse(a[0].toStr());
        if ((m == "stringify" || m == "encode" || m == "likho") && !a.empty()) return PxVal(px_json_str(a[0]));
    }
    if (mod == "db" || mod == "khata") {
        std::lock_guard<std::mutex> lk(px_db_mtx); px_db_ensure();
        if (m == "set" && a.size() >= 2) { (*px_db_mem.mv)[a[0].toStr()] = PxVal(a[1].toStr()); px_db_flush(); return PxVal(true); }
        if (m == "get" && !a.empty()) { auto it = px_db_mem.mv->find(a[0].toStr()); return it != px_db_mem.mv->end() ? it->second : (a.size() > 1 ? a[1] : PxVal("")); }
        if (m == "has" && !a.empty()) return PxVal(px_db_mem.mv->count(a[0].toStr()) > 0);
        if (m == "del" && !a.empty()) { px_db_mem.mv->erase(a[0].toStr()); px_db_flush(); return PxVal(true); }
        if (m == "keys") { PxVal o = PxVal::mkList(); for (auto& kv : *px_db_mem.mv) o.lv->push_back(PxVal(kv.first)); return o; }
    }
    if (mod == "file" || mod == "fs" || mod == "faile") {
        if (m == "cwd" || m == "dir" || m == "jagah") return PxVal(fs::current_path().string());
        if (a.empty()) return PxVal(); std::string p = a[0].toStr(); std::error_code ec;
        if (m == "exists" || m == "hai") return PxVal(fs::exists(p, ec));
        if (m == "isDir" || m == "folderHai") return PxVal(fs::is_directory(p, ec));
        if (m == "size" || m == "aakar") return PxVal((int64_t)(fs::is_regular_file(p, ec) ? fs::file_size(p, ec) : 0));
        if (m == "mkdir" || m == "folderBanao") return PxVal(fs::create_directories(p, ec) || fs::is_directory(p, ec));
        if (m == "read" || m == "padho") { std::ifstream f(p, std::ios::binary); std::ostringstream ss; ss << f.rdbuf(); return PxVal(ss.str()); }
        if (m == "readBytes" || m == "bytesPadho") { std::ifstream f(p, std::ios::binary); PxVal o = PxVal::mkList(); if (f.good()) { std::ostringstream ss; ss << f.rdbuf(); std::string buf = ss.str(); o.lv->reserve(buf.size()); for (unsigned char c : buf) o.lv->push_back(PxVal((int64_t)c)); } return o; }
        if ((m == "write" || m == "likho") && a.size() >= 2) { fs::path fp(p); if (fp.has_parent_path()) fs::create_directories(fp.parent_path(), ec); std::ofstream f(p, std::ios::binary); f << a[1].toStr(); return PxVal(f.good()); }
        if ((m == "writeBytes" || m == "bytesLikho") && a.size() >= 2) { fs::path fp(p); if (fp.has_parent_path()) fs::create_directories(fp.parent_path(), ec); std::ofstream f(p, std::ios::binary); if (a[1].k == PxVal::K_LIST && a[1].lv) { std::string buf; buf.reserve(a[1].lv->size()); for (auto& b : *a[1].lv) buf.push_back((char)(b.toInt() & 0xFF)); f.write(buf.data(), (std::streamsize)buf.size()); } else { std::string s = a[1].toStr(); f.write(s.data(), (std::streamsize)s.size()); } return PxVal(f.good()); }
        if ((m == "append" || m == "jodo") && a.size() >= 2) { fs::path fp(p); if (fp.has_parent_path()) fs::create_directories(fp.parent_path(), ec); std::ofstream f(p, std::ios::binary | std::ios::app); f << a[1].toStr(); return PxVal(f.good()); }
        if (m == "delete" || m == "mitao") return PxVal(fs::remove_all(p, ec) > 0);
        if ((m == "copy" || m == "nakal") && a.size() >= 2) { fs::copy(p, a[1].toStr(), fs::copy_options::overwrite_existing | fs::copy_options::recursive, ec); return PxVal(!ec); }
        if ((m == "move" || m == "rename" || m == "bhejo") && a.size() >= 2) { fs::rename(p, a[1].toStr(), ec); return PxVal(!ec); }
        if (m == "list" || m == "soochi") { PxVal o = PxVal::mkList(); std::vector<std::string> ns; for (auto& de : fs::directory_iterator(p, ec)) ns.push_back(de.path().filename().string()); std::sort(ns.begin(), ns.end()); for (auto& x : ns) o.lv->push_back(PxVal(x)); return o; }
        if (m == "walk") { PxVal o = PxVal::mkList(); std::vector<std::string> rs; for (auto& de : fs::recursive_directory_iterator(p, ec)) if (de.is_regular_file(ec)) rs.push_back(fs::relative(de.path(), p, ec).generic_string()); std::sort(rs.begin(), rs.end()); for (auto& x : rs) o.lv->push_back(PxVal(x)); return o; }
    }
    if (mod == "sys" || mod == "sh" || mod == "crypto" || mod == "tantra" || mod == "gupt") {
        if (m == "time" || m == "timeMs" || m == "samay") return PxVal((int64_t)std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::system_clock::now().time_since_epoch()).count());
        if (m == "args") return px_cli_args; if (m == "cwd") return PxVal(fs::current_path().string());
        if (m == "env" && !a.empty()) { const char* v = std::getenv(a[0].toStr().c_str()); return PxVal(v ? std::string(v) : std::string("")); }
        if (m == "exit") std::exit((int)(a.empty() ? 0 : a[0].toInt()));
        if (m == "uuid") { static std::mt19937_64 rg(std::random_device{}()); static const char* hx = "0123456789abcdef"; std::string u; u.reserve(36); for (int i = 0; i < 32; ++i) { if (i == 8 || i == 12 || i == 16 || i == 20) u += '-'; u += hx[rg() & 15]; } return PxVal(u); }
        if (m == "sha256" && !a.empty()) return PxVal(px_sha256(a[0].toStr()));
        if (m == "b64Encode" && !a.empty()) return PxVal(px_b64_enc(a[0].toStr()));
        if (m == "b64Decode" && !a.empty()) return PxVal(px_b64_dec(a[0].toStr()));
        if ((m == "hex" || m == "hexEncode") && !a.empty()) return PxVal(px_hex(a[0].toStr()));
        if ((m == "unhex" || m == "hexDecode") && !a.empty()) return PxVal(px_unhex(a[0].toStr()));
        if (m == "xor" && a.size() >= 2) { std::string s = a[0].toStr(), k = a[1].toStr(); if (!k.empty()) for (size_t i = 0; i < s.size(); ++i) s[i] ^= k[i % k.size()]; return PxVal(s); }
        if (m == "os") {
#if defined(__EMSCRIPTEN__)
 return PxVal("wasm");
#elif defined(_WIN32)
 return PxVal("windows");
#elif defined(__APPLE__)
 return PxVal("macos");
#elif defined(__ANDROID__)
 return PxVal("android");
#else
 return PxVal("linux");
#endif
        }
        if (m == "arch") {
#if defined(__EMSCRIPTEN__)
 return PxVal("wasm32");
#elif defined(__aarch64__) || defined(_M_ARM64)
 return PxVal("arm64");
#elif defined(__x86_64__) || defined(_M_X64)
 return PxVal("x64");
#else
 return PxVal("unknown");
#endif
        }
        if (m == "exitCode") return PxVal(px_last_exit);
#if !defined(__EMSCRIPTEN__)
        if ((m == "run" || m == "shell") && !a.empty()) { std::string res; FILE* fp = popen(a[0].toStr().c_str(), "r"); if (fp) { char buf[512]; while (fgets(buf, sizeof(buf), fp)) res += buf; int rc = pclose(fp); px_last_exit = (rc == 0) ? 0 : (rc >= 256 ? (rc >> 8) : rc); } else px_last_exit = -1; return PxVal(res); }
#endif
    }
#if !defined(__EMSCRIPTEN__)
    if (mod == "sock" || mod == "socket" || mod == "taar") {
        if ((m == "resolve" || m == "ip") && !a.empty()) return PxVal(px_sock_resolve(a[0].toStr()));
        if ((m == "ping" || m == "janch") && a.size() >= 2) return PxVal(px_sock_ping(a[0].toStr(), (int)a[1].toInt()));
        if ((m == "tcp" || m == "bhejo") && a.size() >= 2) return PxVal(px_sock_tcp(a[0].toStr(), (int)a[1].toInt(), a.size() >= 3 ? a[2].toStr() : ""));
    }
    if (mod == "server" || mod == "seva") {
        if (m == "start" && a.size() >= 2) return PxVal(px_srv_start((int)a[0].toInt(), a[1]));
        if (m == "stop") { px_srv_stop(); return PxVal(true); }
        if (m == "running") return PxVal(px_srv_on.load());
        if (m == "port") return PxVal((int64_t)px_srv_port.load());
        if (m == "ip") return PxVal("127.0.0.1");
    }
    if (mod == "net" || mod == "http" || mod == "jaal") {
        if ((m == "fetch" || m == "req") && a.size() >= 2) {
            std::string meth = a[0].toStr(), url = a[1].toStr();
            std::string cmd = "curl -sL -w \"\\n%{http_code}\" -X " + meth + " ";
            if (a.size() >= 3 && a[2].k != PxVal::K_NULL && meth != "GET" && meth != "HEAD") {
                std::string bd = (a[2].k == PxVal::K_STR) ? a[2].sv : px_json_str(a[2]);
                cmd += "-H 'Content-Type: application/json' -d '" + bd + "' ";
            }
            cmd += "\"" + url + "\""; std::string raw; FILE* fp = popen(cmd.c_str(), "r");
            if (fp) { char buf[512]; while (fgets(buf, sizeof(buf), fp)) raw += buf; pclose(fp); }
            int st = 0; std::string body = raw; size_t nl = raw.find_last_of('\n');
            if (nl != std::string::npos) { try { st = std::stoi(raw.substr(nl + 1)); body = raw.substr(0, nl); } catch (...) {} }
            bool ok = (st >= 200 && st < 300);
            return PxVal::mkMap({{"ok", PxVal(ok)}, {"status", PxVal((int64_t)st)}, {"body", PxVal(body)}, {"error", PxVal(ok ? "" : ("HTTP " + std::to_string(st)))}});
        }
        if ((m == "get" || m == "lao") && !a.empty()) { std::string cmd = "curl -sL \"" + a[0].toStr() + "\""; std::string res; FILE* fp = popen(cmd.c_str(), "r"); if (fp) { char buf[512]; while (fgets(buf, sizeof(buf), fp)) res += buf; pclose(fp); } return PxVal(res); }
        if ((m == "post" || m == "bhejo") && a.size() >= 2) { std::string cmd = "curl -sL -X POST -H 'Content-Type: application/json' -d '" + a[1].toStr() + "' \"" + a[0].toStr() + "\""; std::string res; FILE* fp = popen(cmd.c_str(), "r"); if (fp) { char buf[512]; while (fgets(buf, sizeof(buf), fp)) res += buf; pclose(fp); } return PxVal(res); }
    }
#endif
    if ((mod == "data" || mod == "stats" || mod == "aankda") && !a.empty() && a[0].k == PxVal::K_LIST && a[0].lv) {
        auto& v = *a[0].lv; if (m == "count" || m == "ginti") return PxVal((int64_t)v.size()); if (v.empty()) return PxVal(0.0);
        double s = 0, mn = v[0].toDbl(), mx = mn; for (auto& x : v) { double d = x.toDbl(); s += d; mn = std::min(mn, d); mx = std::max(mx, d); }
        if (m == "sum" || m == "jod") return PxVal(s); if (m == "mean" || m == "avg" || m == "ausat") return PxVal(s / v.size());
        if (m == "min" || m == "kam") return PxVal(mn); if (m == "max" || m == "zyada") return PxVal(mx);
    }
    if (mod == "regex" && a.size() >= 2) {
        std::string tx = a[0].toStr(), pt = a[1].toStr();
        try { std::regex re(pt); if (m == "match") return PxVal(std::regex_search(tx, re)); if (m == "exact") return PxVal(std::regex_match(tx, re)); if (m == "find") { std::smatch sm; return PxVal(std::regex_search(tx, sm, re) ? sm.str() : std::string("")); } if (m == "replace" && a.size() >= 3) return PxVal(std::regex_replace(tx, re, a[2].toStr())); } catch (...) {}
    }
    if (mod == "dt") {
        auto nowMs = std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::system_clock::now().time_since_epoch()).count();
        if (m == "now") return PxVal((int64_t)nowMs); int64_t ms = a.empty() ? nowMs : a[0].toInt(); std::time_t tt = (std::time_t)(ms / 1000); std::tm* tm = std::localtime(&tt);
        if (tm) { if (m == "year") return PxVal((int64_t)(tm->tm_year + 1900)); if (m == "month") return PxVal((int64_t)(tm->tm_mon + 1)); if (m == "day") return PxVal((int64_t)tm->tm_mday); if (m == "hour") return PxVal((int64_t)tm->tm_hour); if (m == "minute") return PxVal((int64_t)tm->tm_min); if (m == "second") return PxVal((int64_t)tm->tm_sec); if (m == "iso" || m == "format") { char buf[64]; std::strftime(buf, sizeof(buf), "%Y-%m-%d %H:%M:%S", tm); return PxVal(std::string(buf)); } }
    }
    if (mod == "ml" || mod == "vec") {
        if (m == "dot" && a.size() >= 2 && a[0].k == PxVal::K_LIST && a[1].k == PxVal::K_LIST) { size_t n = std::min(a[0].lv->size(), a[1].lv->size()); double s = 0; for (size_t i = 0; i < n; ++i) s += (*a[0].lv)[i].toDbl() * (*a[1].lv)[i].toDbl(); return PxVal(s); }
        if (m == "norm" && !a.empty() && a[0].k == PxVal::K_LIST) { double s = 0; for (auto& x : *a[0].lv) { double v = x.toDbl(); s += v * v; } return PxVal(std::sqrt(s)); }
        if (m == "cosine" && a.size() >= 2 && a[0].k == PxVal::K_LIST && a[1].k == PxVal::K_LIST) { size_t n = std::min(a[0].lv->size(), a[1].lv->size()); double d = 0, nx = 0, ny = 0; for (size_t i = 0; i < n; ++i) { double x = (*a[0].lv)[i].toDbl(), y = (*a[1].lv)[i].toDbl(); d += x * y; nx += x * x; ny += y * y; } double dn = std::sqrt(nx) * std::sqrt(ny); return PxVal(dn == 0 ? 0.0 : d / dn); }
        if (m == "relu" && !a.empty()) return PxVal(std::max(0.0, a[0].toDbl()));
        if (m == "sigmoid" && !a.empty()) return PxVal(1.0 / (1.0 + std::exp(-a[0].toDbl())));
        if (m == "softmax" && !a.empty() && a[0].k == PxVal::K_LIST && !a[0].lv->empty()) { double mx = (*a[0].lv)[0].toDbl(), sm = 0; for (auto& x : *a[0].lv) mx = std::max(mx, x.toDbl()); PxVal o = PxVal::mkList(); for (auto& x : *a[0].lv) { double e = std::exp(x.toDbl() - mx); sm += e; o.lv->push_back(PxVal(e)); } for (auto& x : *o.lv) x = PxVal(sm == 0 ? 0.0 : x.dv / sm); return o; }
        if (m == "argmax" && !a.empty() && a[0].k == PxVal::K_LIST && !a[0].lv->empty()) { size_t bi = 0; double bv = (*a[0].lv)[0].toDbl(); for (size_t i = 1; i < a[0].lv->size(); ++i) if ((*a[0].lv)[i].toDbl() > bv) { bv = (*a[0].lv)[i].toDbl(); bi = i; } return PxVal((int64_t)bi); }
    }
    if (mod == "game" || mod == "khel") {
        if ((m == "hitRect" || m == "takkar") && a.size() >= 8) { double x1=a[0].toDbl(),y1=a[1].toDbl(),w1=a[2].toDbl(),h1=a[3].toDbl(),x2=a[4].toDbl(),y2=a[5].toDbl(),w2=a[6].toDbl(),h2=a[7].toDbl(); return PxVal(x1<x2+w2 && x1+w1>x2 && y1<y2+h2 && y1+h1>y2); }
        if ((m == "hitCircle" || m == "golTakkar") && a.size() >= 6) { double dx=a[0].toDbl()-a[3].toDbl(),dy=a[1].toDbl()-a[4].toDbl(),rs=a[2].toDbl()+a[5].toDbl(); return PxVal(dx*dx+dy*dy <= rs*rs); }
        if ((m == "dist" || m == "doori") && a.size() >= 4) return PxVal(std::hypot(a[2].toDbl()-a[0].toDbl(), a[3].toDbl()-a[1].toDbl()));
        if (m == "lerp" && a.size() >= 3) return PxVal(a[0].toDbl() + (a[1].toDbl()-a[0].toDbl())*a[2].toDbl());
        if (m == "clamp" && a.size() >= 3) return PxVal(std::max(a[1].toDbl(), std::min(a[2].toDbl(), a[0].toDbl())));
        if (m == "angle" && a.size() >= 4) return PxVal(std::atan2(a[3].toDbl()-a[1].toDbl(), a[2].toDbl()-a[0].toDbl()) * 57.29577951308232);
    }
    return PxVal();
}

static PxVal A;
static PxVal B;
static PxVal m0;
static PxVal C;
static PxVal m1;
static PxVal dtTrain;
static PxVal C2;
static PxVal hits;
static PxVal loss;
static PxVal X;
static PxVal Y;
static PxVal w0;
static PxVal model;
static PxVal w1;
static PxVal t0;

static PxVal px_dispatch_obj(PxVal obj, const std::string& m, const std::vector<PxVal>& a);

static PxVal px_dispatch_obj(PxVal obj, const std::string& m, const std::vector<PxVal>& a) {
    if (obj.k == PxVal::K_MAP && (obj.mv->count("__ckey") || obj.mv->count("__cls"))) {
        if (m == "toMap") return obj;
        std::string ck = obj.mv->count("__ckey") ? (*obj.mv)["__ckey"].toStr() : (*obj.mv)["__cls"].toStr();
    }
    return px_call_method(obj, m, a);
}

int main(int argc, char** argv) {
    for (int i = 1; i < argc; ++i) px_cli_args.lv->push_back(PxVal(std::string(argv[i])));
    try {
        px_builtin("dikhao", {PxVal(std::string("=== 1. Hinglish Neural Network (XOR Training - Backprop + AdamW) ==="))});
        PxVal t0 = px_mod("tantra", "samay", {});
        PxVal model = px_mod("dimag", "jaal", {PxVal::mkList({PxVal((int64_t)2LL), PxVal((int64_t)16LL), PxVal((int64_t)1LL)}), PxVal(std::string("tanh")), PxVal((double)0.03), PxVal((int64_t)7LL)});
        PxVal X = PxVal::mkList({PxVal::mkList({PxVal((int64_t)0LL), PxVal((int64_t)0LL)}), PxVal::mkList({PxVal((int64_t)0LL), PxVal((int64_t)1LL)}), PxVal::mkList({PxVal((int64_t)1LL), PxVal((int64_t)0LL)}), PxVal::mkList({PxVal((int64_t)1LL), PxVal((int64_t)1LL)})});
        PxVal Y = PxVal::mkList({PxVal::mkList({PxVal((int64_t)0LL)}), PxVal::mkList({PxVal((int64_t)1LL)}), PxVal::mkList({PxVal((int64_t)1LL)}), PxVal::mkList({PxVal((int64_t)0LL)})});
        PxVal loss = px_mod("dimag", "sikhao", {model, X, Y, PxVal((int64_t)600LL)});
        PxVal dtTrain = (px_mod("tantra", "samay", {}) - t0);
        px_builtin("dikhao", {(((PxVal(std::string("600 Epochs Trained in ")) + px_builtin("shabd", {dtTrain})) + PxVal(std::string(" ms | Final Loss: "))) + px_builtin("shabd", {loss}))});
        px_builtin("dikhao", {(PxVal(std::string("Predict [0,0] -> ")) + px_builtin("shabd", {px_mod("dimag", "batao", {model, PxVal::mkList({PxVal((int64_t)0LL), PxVal((int64_t)0LL)})})}))});
        px_builtin("dikhao", {(PxVal(std::string("Predict [0,1] -> ")) + px_builtin("shabd", {px_mod("dimag", "batao", {model, PxVal::mkList({PxVal((int64_t)0LL), PxVal((int64_t)1LL)})})}))});
        px_builtin("dikhao", {(PxVal(std::string("Predict [1,0] -> ")) + px_builtin("shabd", {px_mod("dimag", "batao", {model, PxVal::mkList({PxVal((int64_t)1LL), PxVal((int64_t)0LL)})})}))});
        px_builtin("dikhao", {(PxVal(std::string("Predict [1,1] -> ")) + px_builtin("shabd", {px_mod("dimag", "batao", {model, PxVal::mkList({PxVal((int64_t)1LL), PxVal((int64_t)1LL)})})}))});
        px_mod("dimag", "bachao", {model, PxVal(std::string("/storage/emulated/0/PX-lang/xor_brain.pxai"))});
        px_builtin("dikhao", {PxVal(std::string(""))});
        px_builtin("dikhao", {PxVal(std::string("=== 2. Hybrid Database + Offline AI Vector Search (.pxdb) ==="))});
        px_mod("khata", "kholo", {PxVal(std::string("/storage/emulated/0/PX-lang/gyan.pxdb"))});
        px_mod("khata", "daalo", {PxVal(std::string("users")), PxVal::mkMap({{(PxVal(std::string("naam"))).toStr(), PxVal(std::string("Rahul"))}, {(PxVal(std::string("role"))).toStr(), PxVal(std::string("Creator"))}, {(PxVal(std::string("lang"))).toStr(), PxVal(std::string("PX"))}})});
        px_mod("khata", "daalo", {PxVal(std::string("users")), PxVal::mkMap({{(PxVal(std::string("naam"))).toStr(), PxVal(std::string("PrimX"))}, {(PxVal(std::string("role"))).toStr(), PxVal(std::string("IDE"))}, {(PxVal(std::string("lang"))).toStr(), PxVal(std::string("PX"))}})});
        px_builtin("dikhao", {(PxVal(std::string("Total Users: ")) + px_builtin("shabd", {px_mod("khata", "gino", {PxVal(std::string("users"))})}))});
        px_builtin("dikhao", {(PxVal(std::string("Find Creator: ")) + px_builtin("shabd", {px_mod("khata", "dhundo", {PxVal(std::string("users")), PxVal::mkMap({{(PxVal(std::string("role"))).toStr(), PxVal(std::string("Creator"))}})})}))});
        px_mod("khata", "yaadRakho", {PxVal(std::string("docs")), PxVal(std::string("d1")), PxVal(std::string("PX-lang phone par AI model train karta hai aur fast tensor chalata hai"))});
        px_mod("khata", "yaadRakho", {PxVal(std::string("docs")), PxVal(std::string("d2")), PxVal(std::string("RK-Studio cloud par APK publish aur PAT token generate hota hai"))});
        px_mod("khata", "yaadRakho", {PxVal(std::string("docs")), PxVal(std::string("d3")), PxVal(std::string("Khata database offline vector search aur table store deta hai"))});
        px_mod("khata", "bachao", {});
        PxVal hits = px_mod("khata", "yaadDhundo", {PxVal(std::string("docs")), PxVal(std::string("offline database vector store")), PxVal((int64_t)2LL)});
        px_builtin("dikhao", {(PxVal(std::string("Vector Search Top-2: ")) + px_builtin("shabd", {hits}))});
        px_builtin("dikhao", {PxVal(std::string(""))});
        px_builtin("dikhao", {PxVal(std::string("=== 3. Flat-Float 128x128 MatMul Speed Benchmark ==="))});
        PxVal A = px_mod("dimag", "andaza", {PxVal((int64_t)128LL), PxVal((int64_t)128LL), PxVal((double)1.0), PxVal((int64_t)1LL)});
        PxVal B = px_mod("dimag", "andaza", {PxVal((int64_t)128LL), PxVal((int64_t)128LL), PxVal((double)1.0), PxVal((int64_t)2LL)});
        PxVal m0 = px_mod("tantra", "samay", {});
        PxVal C = px_mod("dimag", "guna", {A, B});
        PxVal m1 = (px_mod("tantra", "samay", {}) - m0);
        px_builtin("dikhao", {(((PxVal(std::string("PX-lang Flat-Float 128x128 MatMul: ")) + px_builtin("shabd", {m1})) + PxVal(std::string(" ms | Shape: "))) + px_builtin("shabd", {px_mod("dimag", "aakar", {C})}))});
        PxVal w0 = px_mod("tantra", "samay", {});
        PxVal C2 = px_mod("dimag", "guna", {A, B});
        PxVal w1 = (px_mod("tantra", "samay", {}) - w0);
        px_builtin("dikhao", {((PxVal(std::string("PX-lang Multi-Core Warm 128x128 MatMul: ")) + px_builtin("shabd", {w1})) + PxVal(std::string(" ms (vs Python 1812 ms)")))});
    } catch (const PxThrow& e) {
        std::cerr << "[ERROR] " << e.val.toStr() << std::endl;
        return 1;
    } catch (const std::exception& e) {
        std::cerr << "[ERROR] " << e.what() << std::endl;
        return 1;
    }
    return 0;
}
