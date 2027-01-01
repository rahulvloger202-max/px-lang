window.RKPrimxPkgs = (function () {
  "use strict";

  const CACHE_KEY = "rk_primx_pkgs_v1", CART_KEY = "rk_primx_cart_v1", SRC_REPO = "rahulvloger202-max/primx-packages", PAGE_SIZE = 30;
  const CATS = ["All", "Compilers", "Languages", "Networking", "Media", "Editors", "Security", "Archives", "System", "CLI Tools", "Libraries"];
  const FEATURED = ["clang", "git", "python", "nodejs-lts", "npm", "ffmpeg", "cmake", "openssh", "tmux", "gh", "aria2", "sqlite", "ripgrep", "zstd", "nmap", "htop"];
  const STARTER_PACKS = [
    { id: "android-dev", name: "Android Dev Kit", cat: "Compilers", desc: "Build, sign, inspect APKs & sync GitHub on smartphone.", pkgs: ["git", "gh", "curl", "unzip", "zip", "sqlite", "aapt", "apksigner", "apktool"] },
    { id: "cpp-suite", name: "C / C++ Toolchain", cat: "Compilers", desc: "Native arm64 Clang compiler, CMake, Ninja & build tools.", pkgs: ["clang", "cmake", "ninja", "make", "pkg-config", "binutils", "file"] },
    { id: "web-script", name: "Node & Python Pack", cat: "IDEs", desc: "Node.js, NPM, Python, SQLite & jq for scripts and servers.", pkgs: ["nodejs-lts", "npm", "python", "jq", "sqlite", "curl", "git"] },
    { id: "linux-pro", name: "Linux Power Tools", cat: "Termux", desc: "Tmux, OpenSSH, ripgrep, fd, fzf, bat, htop & zstd.", pkgs: ["tmux", "openssh", "ripgrep", "fd", "fzf", "bat", "htop", "zstd"] },
    { id: "media-net", name: "Media & Network Kit", cat: "Networking", desc: "FFmpeg audio/video processing, aria2 & net diagnostics.", pkgs: ["ffmpeg", "aria2", "nmap", "socat", "dnsutils", "rclone"] }
  ];

  const state = { packages: [], shards: ["apt-arm64"], updatedAt: "", syncedAt: 0, category: "All", search: "", limit: PAGE_SIZE, loading: false, loaded: false };
  let cart = loadCart(), callbacks = { onUpdate: null, onStartDownload: null, onCartChange: null };

  function loadCart() { try { return new Set(JSON.parse(localStorage.getItem(CART_KEY) || "[]")); } catch (e) { return new Set(); } }
  function saveCart() { try { localStorage.setItem(CART_KEY, JSON.stringify(Array.from(cart))); } catch (e) {} }
  function loadCache() {
    try {
      const d = JSON.parse(localStorage.getItem(CACHE_KEY) || "null");
      if (d && Array.isArray(d.packages) && d.packages.length) { state.packages = d.packages; state.shards = d.shards || ["apt-arm64"]; state.updatedAt = d.updatedAt || ""; state.syncedAt = Number(d.syncedAt || 0); state.loaded = true; }
    } catch (e) {}
  }
  function saveCache() { try { localStorage.setItem(CACHE_KEY, JSON.stringify({ updatedAt: state.updatedAt, syncedAt: state.syncedAt, shards: state.shards, packages: state.packages })); } catch (e) {} }
  function buildAptSetupCmd() {
    const seen = new Set(), lines = [];
    state.packages.forEach(function (p) {
      const rp = p.rp || SRC_REPO, sh = p.sh || "apt-arm64";
      const ln = "deb [trusted=yes] https://github.com/" + rp + "/releases/download/" + sh + " ./";
      if (!seen.has(ln)) { seen.add(ln); lines.push(ln); }
    });
    if (!lines.length) {
      (state.shards.length ? state.shards : ["apt-arm64", "apt-arm64-2"]).forEach(function (sh) {
        lines.push("deb [trusted=yes] https://github.com/" + SRC_REPO + "/releases/download/" + sh + " ./");
      });
    }
    return 'printf "' + lines.join("\\n") + '\\n" > "$PREFIX/etc/apt/sources.list" && apt-get update';
  }
  function triggerDownload(pkg) {
    const it = { name: pkg.n, version: pkg.v || "arm64", url: pkg.u, type: "DEB", sizeText: RKUI.formatBytes(pkg.s || 0) };
    if (callbacks.onStartDownload) callbacks.onStartDownload(it); else RKDownloader.start(it);
  }
  function iconCat(cat) {
    const c = String(cat || "").toLowerCase();
    return c === "compilers" ? "Compilers" : c === "languages" ? "IDEs" : c === "networking" ? "Networking" : c === "system" ? "Termux" : (c === "editors" || c === "cli tools") ? "Scripts" : "Tools";
  }
  function skelHtml() { return '<div class="rk-skel-list">' + [1,2,3,4].map(function () { return '<div class="rk-skel-row"><div class="rk-skel rk-skel-ico"></div><div class="rk-skel-lines"><div class="rk-skel rk-skel-l1"></div><div class="rk-skel rk-skel-l2"></div></div></div>'; }).join("") + '</div>'; }
  function cartCommand() { const l = Array.from(cart); return l.length ? ("pkg install " + l.join(" ")) : ""; }

  function renderCartBar() {
    const bar = document.getElementById("pxCartBar");
    if (!bar) return;
    const list = Array.from(cart);
    bar.classList.toggle("hidden", !list.length);
    if (!list.length) return;
    bar.innerHTML = '<div class="px-cart-info"><strong>APT Bundle (' + list.length + ')</strong><span class="mono">' + RKUI.escapeHtml(list.join(", ")) + '</span></div><div class="px-cart-acts"><button type="button" class="px-cart-btn" id="pxCartCp">' + RKIcons.get("terminal") + '<span>Copy apt</span></button><button type="button" class="px-cart-clr" id="pxCartCl">' + RKIcons.get("close") + '</button></div>';
    bar.querySelector("#pxCartCp").addEventListener("click", function () { RKUI.copyText(cartCommand(), "APT bundle copied"); });
    bar.querySelector("#pxCartCl").addEventListener("click", function () { clearCart(); RKUI.toast("Bundle cleared", "warn"); });
  }

  function toggleCart(name) {
    if (!name) return false;
    let add = false;
    if (cart.has(name)) cart.delete(name); else { cart.add(name); add = true; }
    saveCart(); renderCartBar(); render();
    if (callbacks.onCartChange) callbacks.onCartChange(Array.from(cart));
    return add;
  }
  function clearCart() { cart.clear(); saveCart(); renderCartBar(); render(); if (callbacks.onCartChange) callbacks.onCartChange([]); }

  function getStarterPacks() {
    const set = new Set(state.packages.map(function (p) { return p.n; }));
    return STARTER_PACKS.map(function (pk) { return Object.assign({}, pk, { readyCount: pk.pkgs.filter(function (n) { return set.has(n); }).length }); });
  }

  function openStarterPackModal(pack) {
    if (!pack) return;
    const byName = new Map(); state.packages.forEach(function (p) { byName.set(p.n, p); });
    const live = pack.pkgs.filter(function (n) { return byName.has(n); }), cmdPkgs = live.length ? live : pack.pkgs;
    const cmd = "apt-get update && apt-get install -y " + cmdPkgs.join(" ");
    const box = document.createElement("div");
    box.className = "form-stack";
    box.innerHTML = '<div class="icon-preview-row"><div class="icon-preview-box">' + RKIcons.generateAppLogo(pack.name, pack.cat) + '</div><div style="min-width:0;flex:1;"><strong>' + RKUI.escapeHtml(pack.name) + '</strong><div class="card-sub">' + live.length + '/' + pack.pkgs.length + ' ready live</div></div></div><p class="card-sub">' + RKUI.escapeHtml(pack.desc) + '</p><div class="ver-list">' + pack.pkgs.map(function (n) {
      const h = byName.get(n);
      return '<div class="ver-row"><div style="min-width:0;flex:1;"><strong class="mono">' + RKUI.escapeHtml(n) + '</strong><div class="card-sub">' + (h ? RKUI.escapeHtml((h.v || "arm64") + " • " + RKUI.formatBytes(h.s || 0)) : "Queued in 24/7 factory") + '</div></div>' + (h ? '<button type="button" class="fd-get-btn" data-sp-dl="' + RKUI.escapeHtml(n) + '">' + RKIcons.get("download") + '<span>.DEB</span></button>' : '<span class="pill-badge orange">Building</span>') + '</div>';
    }).join("") + '</div><pre class="code-box">' + RKUI.escapeHtml(cmd) + '</pre><div class="card-actions"><button type="button" class="btn btn-primary btn-grow" id="spCp">' + RKIcons.get("terminal") + '<span>Copy Install</span></button><button type="button" class="btn btn-secondary" id="spAdd">' + RKIcons.get("plus") + '<span>To Bundle</span></button></div>';
    box.querySelector("#spCp").addEventListener("click", function () { RKUI.copyText(cmd, "Pack command copied"); });
    box.querySelector("#spAdd").addEventListener("click", function () { cmdPkgs.forEach(function (n) { cart.add(n); }); saveCart(); renderCartBar(); render(); if (callbacks.onCartChange) callbacks.onCartChange(Array.from(cart)); RKUI.closeModal(); RKUI.toast("Added to APT bundle", "ok"); });
    box.querySelectorAll("[data-sp-dl]").forEach(function (b) { b.addEventListener("click", function () { const h = byName.get(b.getAttribute("data-sp-dl")); if (h) triggerDownload(h); }); });
    RKUI.openModal({ title: pack.name, content: box });
  }

  function renderKits(el) {
    const target = el || document.getElementById("pxKitsGrid");
    if (!target) return;
    const packs = getStarterPacks();
    target.innerHTML = packs.map(function (pk, i) {
      return '<article class="rk-pack-card" data-kit-i="' + i + '"><div class="rk-pack-head"><div class="rk-pack-ico">' + RKIcons.generateAppLogo(pk.name, pk.cat) + '</div><div style="min-width:0;flex:1;"><strong>' + RKUI.escapeHtml(pk.name) + '</strong><div class="card-sub">' + pk.readyCount + '/' + pk.pkgs.length + ' packages ready</div></div><span class="pill-badge ok">Kit</span></div><div class="card-sub">' + RKUI.escapeHtml(pk.desc) + '</div><div class="rk-pack-pills">' + pk.pkgs.map(function (n) { return '<span class="rk-pack-pill">' + RKUI.escapeHtml(n) + '</span>'; }).join("") + '</div></article>';
    }).join("");
    target.querySelectorAll("[data-kit-i]").forEach(function (c) { c.addEventListener("click", function () { openStarterPackModal(packs[Number(c.getAttribute("data-kit-i"))]); }); });
  }

  async function sync(forceToast) {
    if (state.loading) return;
    if (!forceToast && state.packages.length && state.syncedAt && (Date.now() - state.syncedAt < 900000)) return;
    state.loading = true; renderHeader();
    if (!state.packages.length) { const g = document.getElementById("primxPkgsGrid"); if (g) g.innerHTML = skelHtml(); }
    try {
      const url = forceToast ? ("./data/primx-catalog.json?t=" + Date.now()) : "./data/primx-catalog.json";
      const r = await fetch(url, { cache: forceToast ? "no-store" : "default" });
      if (r.ok) {
        const j = await r.json();
        if (Array.isArray(j.packages) && j.packages.length) {
          state.packages = j.packages; state.shards = j.shards || ["apt-arm64"]; state.updatedAt = j.updatedAt || ""; state.syncedAt = Date.now(); state.loaded = true; saveCache();
          if (forceToast) RKUI.toast("Synced " + state.packages.length + " packages", "ok");
        }
      }
    } catch (e) { if (forceToast) RKUI.toast("Sync failed", "danger"); }
    finally { state.loading = false; render(); renderKits(); if (callbacks.onUpdate) callbacks.onUpdate(getSummary()); }
  }

  function getSummary() {
    const byName = new Map(); state.packages.forEach(function (p) { byName.set(p.n, p); });
    const top = []; FEATURED.forEach(function (k) { if (byName.has(k)) top.push(byName.get(k)); });
    for (let i = 0; i < state.packages.length && top.length < 10; i++) if (top.indexOf(state.packages[i]) === -1) top.push(state.packages[i]);
    return { total: state.packages.length, shards: state.shards.slice(), updatedAt: state.updatedAt, featured: top };
  }

  function searchLocal(q, lim) {
    const low = String(q || "").trim().toLowerCase(); if (!low) return [];
    const ex = [], re = [];
    for (let i = 0; i < state.packages.length; i++) {
      const p = state.packages[i], n = p.n.toLowerCase();
      if (n === low || n.indexOf(low) === 0) ex.push(p);
      else if ((n + " " + p.d + " " + p.c).toLowerCase().indexOf(low) !== -1) re.push(p);
    }
    return ex.concat(re).slice(0, lim || 10);
  }

  function openPackageModal(pkg) {
    const aptCmd = "pkg install " + pkg.n, fn = (pkg.u || "").split("/").pop() || (pkg.n + ".deb");
    const curlCmd = 'curl -fSL -o "' + fn + '" "' + pkg.u + '" && dpkg -i "' + fn + '"';
    let inC = cart.has(pkg.n);
    const box = document.createElement("div"); box.className = "form-stack";
    box.innerHTML = '<div class="icon-preview-row"><div class="icon-preview-box">' + RKIcons.generateAppLogo(pkg.n, iconCat(pkg.c)) + '</div><div style="min-width:0;flex:1;"><strong>' + RKUI.escapeHtml(pkg.n) + '</strong><div class="card-sub mono">' + RKUI.escapeHtml((pkg.v || "arm64") + " • " + RKUI.formatBytes(pkg.s || 0)) + '</div><div class="badge-row"><span class="pill-badge ok">' + RKUI.escapeHtml(pkg.sh || "apt-arm64") + '</span><span class="pill-badge cobalt">' + RKUI.escapeHtml(pkg.c || "CLI") + '</span></div></div></div>' +
      '<p style="font-size:0.86rem;">' + RKUI.escapeHtml(pkg.d || ("Native com.primx package: " + pkg.n)) + '</p>' +
      (pkg.dep ? '<div class="field"><label>Depends</label><div class="card-sub mono">' + RKUI.escapeHtml(pkg.dep) + '</div></div>' : '') +
      '<div class="card-actions"><button type="button" class="btn btn-ok btn-grow" id="pxDl">' + RKIcons.get("download") + '<span>Download .DEB</span></button><button type="button" class="btn btn-secondary" id="pxCt">' + RKIcons.get(inC ? "check" : "plus") + '<span>' + (inC ? "In Cart" : "Bundle") + '</span></button></div>' +
      '<div class="field"><label>PrimX Terminal (pxp$)</label><pre class="code-box">' + RKUI.escapeHtml(aptCmd) + '</pre><button type="button" class="btn btn-secondary btn-sm" id="pxAp">' + RKIcons.get("terminal") + '<span>Copy apt</span></button></div>' +
      '<div class="field"><label>Offline cURL + dpkg</label><pre class="code-box">' + RKUI.escapeHtml(curlCmd) + '</pre><button type="button" class="btn btn-secondary btn-sm" id="pxCu">' + RKIcons.get("copy") + '<span>Copy cURL</span></button></div>';
    box.querySelector("#pxDl").addEventListener("click", function () { triggerDownload(pkg); });
    const cb = box.querySelector("#pxCt"); cb.addEventListener("click", function () { inC = toggleCart(pkg.n); cb.innerHTML = RKIcons.get(inC ? "check" : "plus") + '<span>' + (inC ? "In Cart" : "Bundle") + '</span>'; });
    box.querySelector("#pxAp").addEventListener("click", function () { RKUI.copyText(aptCmd, "apt copied"); });
    box.querySelector("#pxCu").addEventListener("click", function () { RKUI.copyText(curlCmd, "cURL copied"); });
    RKUI.openModal({ title: pkg.n, content: box });
  }

  function renderHeader() {
    const s = document.getElementById("pxPkgStats"); if (!s) return;
    s.textContent = (state.loading && !state.packages.length) ? "Syncing live packages..." : (state.packages.length + " native .deb • " + state.shards.length + " shard(s)");
  }

  function render() {
    renderHeader();
    const g = document.getElementById("primxPkgsGrid"); if (!g) return;
    const q = state.search.trim().toLowerCase();
    const flt = state.packages.filter(function (p) { return (state.category === "All" || p.c === state.category) && (!q || (p.n + " " + p.d + " " + p.c).toLowerCase().indexOf(q) !== -1); });
    if (!flt.length) { g.innerHTML = state.loading ? skelHtml() : '<div class="empty-box">No matching packages.</div>'; return; }
    const sl = flt.slice(0, state.limit);
    g.innerHTML = sl.map(function (p, i) {
      const pk = cart.has(p.n);
      return '<article class="fd-row" data-px-i="' + i + '"><div class="fd-app-ico">' + RKIcons.generateAppLogo(p.n, iconCat(p.c)) + '</div><div class="fd-row-body"><div class="fd-row-title">' + RKUI.escapeHtml(p.n) + '</div>' + (p.d ? '<div class="fd-row-desc">' + RKUI.escapeHtml(p.d) + '</div>' : '') + '<div class="fd-row-meta mono">' + RKUI.escapeHtml([p.v, RKUI.formatBytes(p.s || 0), p.c].filter(Boolean).join(" • ")) + '</div></div><div class="fd-row-act"><button type="button" class="fd-mini-ico' + (pk ? ' picked' : '') + '" data-px-c="' + i + '">' + RKIcons.get(pk ? "check" : "plus") + '</button><button type="button" class="fd-get-btn" data-px-d="' + i + '">' + RKIcons.get("download") + '<span>Get</span></button></div></article>';
    }).join("") + (flt.length > sl.length ? '<button type="button" class="btn btn-secondary btn-full" id="pxMore">Load More (' + (flt.length - sl.length) + ')</button>' : '');
    g.querySelectorAll("[data-px-i]").forEach(function (r) { r.addEventListener("click", function () { openPackageModal(sl[Number(r.getAttribute("data-px-i"))]); }); });
    g.querySelectorAll("[data-px-d]").forEach(function (b) { b.addEventListener("click", function (e) { e.stopPropagation(); triggerDownload(sl[Number(b.getAttribute("data-px-d"))]); }); });
    g.querySelectorAll("[data-px-c]").forEach(function (b) { b.addEventListener("click", function (e) { e.stopPropagation(); toggleCart(sl[Number(b.getAttribute("data-px-c"))].n); }); });
    const m = g.querySelector("#pxMore"); if (m) m.addEventListener("click", function () { state.limit += PAGE_SIZE; render(); });
  }

  function wire(opts) {
    if (opts) { callbacks.onUpdate = opts.onUpdate || null; callbacks.onStartDownload = opts.onStartDownload || null; callbacks.onCartChange = opts.onCartChange || null; }
    loadCache();
    const st = document.getElementById("pxCatStrip");
    if (st) {
      st.innerHTML = CATS.map(function (c) { return '<button type="button" class="fd-chip' + (c === state.category ? ' active' : '') + '" data-pxc="' + c + '">' + c + '</button>'; }).join("");
      st.querySelectorAll("[data-pxc]").forEach(function (b) { b.addEventListener("click", function () { state.category = b.getAttribute("data-pxc"); state.limit = PAGE_SIZE; st.querySelectorAll("[data-pxc]").forEach(function (x) { x.classList.toggle("active", x === b); }); render(); }); });
    }
    const si = document.getElementById("pxPkgSearchIn"); if (si) si.addEventListener("input", function () { state.search = si.value; state.limit = PAGE_SIZE; render(); });
    const sb = document.getElementById("pxPkgSyncBtn"); if (sb) sb.addEventListener("click", function () { sync(true); });
    const ab = document.getElementById("pxPkgAptAllBtn"); if (ab) ab.addEventListener("click", function () { RKUI.copyText(buildAptSetupCmd(), "Multi-shard APT setup copied"); });
    render(); renderKits(); renderCartBar(); setTimeout(function () { if (!state.loaded) sync(false); }, 900);
  }

  return { wire: wire, sync: sync, download: triggerDownload, toggleCart: toggleCart, clearCart: clearCart, getCart: function () { return Array.from(cart); }, cartCommand: cartCommand, ensureLoaded: function () { if (!state.loaded && !state.loading) sync(false); render(); renderKits(); renderCartBar(); }, getSummary: getSummary, getStarterPacks: getStarterPacks, searchLocal: searchLocal, renderKits: renderKits, openPackageModal: openPackageModal, openStarterPackModal: openStarterPackModal, buildAptSetupCmd: buildAptSetupCmd, setSearch: function (q) { state.search = String(q || ""); state.limit = PAGE_SIZE; const i = document.getElementById("pxPkgSearchIn"); if (i && i.value !== state.search) i.value = state.search; render(); } };
})();
