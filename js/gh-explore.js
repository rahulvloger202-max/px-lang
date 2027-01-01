window.RKExplore = (function () {
  "use strict";

  const CHANNELS_KEY = "rk_repo_channels_v1";
  const PRIMX_APT_CMD = 'curl -fsSL https://github.com/rahulvloger202-max/primx-packages/releases/download/latest-log/primx_sources.list > "$PREFIX/etc/apt/sources.list" && apt-get update';
  const LANG_COLORS = { Java: "#b07219", Kotlin: "#a97bff", JavaScript: "#f1e05a", TypeScript: "#3178c6", Shell: "#89e051", Python: "#3572a5", "C++": "#f34b7d", C: "#555555", Rust: "#dea584", Go: "#00add8", Dart: "#00b4ab" };

  const OFFICIAL_CHANNELS = [
    { slug: "rahulvloger202-max/RK-Studio", name: "RK-Studio & PrimX-IDE", owner: "rahulvloger202-max", avatar: "builtin:primx", category: "IDEs", description: "Official PrimX-IDE APK releases, RK-Studio Store catalog, and on-device Android tools.", language: "Java", branch: "main", official: true },
    { slug: "rahulvloger202-max/primx-packages", name: "PrimX Native APT", owner: "rahulvloger202-max", avatar: "builtin:primx", category: "Termux", description: "100% Native com.primx arm64 Termux bootstrap (zero PRoot) and live auto-sharded APT packages.", language: "Shell", branch: "main", official: true },
    { slug: "rahulvloger202-max/termux-packages", name: "PrimX Termux Builder", owner: "rahulvloger202-max", avatar: "builtin:primx", category: "Termux", description: "Source recipes & ARM64 cross-compilation factory for native com.primx packages.", language: "Shell", branch: "master", official: true },
    { slug: "rahulvloger202-max/PrimX-Daemon", name: "PrimX Daemon", owner: "rahulvloger202-max", avatar: "builtin:primx", category: "Tools", description: "Privileged wireless ADB pairing & W^X bypass daemon for Android 14/15.", language: "Java", branch: "main", official: true },
    { slug: "rahulvloger202-max/px-lang", name: "PX Language", owner: "rahulvloger202-max", avatar: "builtin:primx", category: "Compilers", description: "Bilingual English & Hinglish programming language with direct DEX/APK & native C++ compiler.", language: "Java", branch: "main", official: true },
    { slug: "termux/termux-app", name: "Termux Official", owner: "termux", avatar: "https://github.com/termux.png?size=160", category: "Termux", description: "Android terminal emulator and full Linux package environment.", language: "Java", branch: "master", official: true },
    { slug: "Anuken/Mindustry", name: "Mindustry Game", owner: "Anuken", avatar: "https://github.com/Anuken.png?size=160", category: "Games", description: "Open-source sandbox tower-defense & factory automation game for Android.", language: "Java", branch: "master", official: true },
    { slug: "deadlyjack/Acode", name: "Acode Editor", owner: "deadlyjack", avatar: "https://github.com/deadlyjack.png?size=160", category: "IDEs", description: "Powerful open-source code editor for Android web & JS projects.", language: "JavaScript", branch: "main", official: true },
    { slug: "RikkaApps/Shizuku", name: "Shizuku ADB", owner: "RikkaApps", avatar: "https://github.com/RikkaApps.png?size=160", category: "Tools", description: "Use Android system APIs via wireless debugging without root.", language: "Kotlin", branch: "master", official: true },
    { slug: "TeamNewPipe/NewPipe", name: "NewPipe", owner: "TeamNewPipe", avatar: "https://github.com/TeamNewPipe.png?size=160", category: "Open Source", description: "Lightweight privacy-first media streaming client for Android.", language: "Java", branch: "dev", official: true }
  ];

  const searchCache = new Map(), repoCache = new Map(), releaseCache = new Map(), releasesListCache = new Map(), readmeCache = new Map();
  let initialized = false, loadedSearchOnce = false, exploreMode = "feed", currentQuery = "android apk open source";
  let customChannels = loadLocalChannels(), cloudChannels = [];
  let callbacks = { onQuickPublish: null, onStartDownload: null, onChannelsChange: null };

  function authHeaders() {
    const h = { Accept: "application/vnd.github+json" };
    try { const cfg = RKGithub.loadConfig(); if (cfg && cfg.token) h.Authorization = "Bearer " + cfg.token; } catch (e) {}
    return h;
  }

  function canPublishToStore() {
    try { return Boolean(RKGithub.loadConfig().connected || (window.RKCloud && RKCloud.getUser())); } catch (e) { return false; }
  }

  function parseRepoSlug(raw) {
    const clean = String(raw || "").trim().replace(/^https?:\/\/(www\.)?github\.com\//i, "").replace(/\.git$/i, "").replace(/^\/+|\/+$/g, "");
    const parts = clean.split("/").filter(Boolean);
    if (parts.length < 2) return "";
    const o = parts[0].replace(/[^A-Za-z0-9._-]/g, ""), r = parts[1].replace(/[^A-Za-z0-9._-]/g, "");
    return o && r ? (o + "/" + r) : "";
  }

  function formatStars(n) {
    const num = Number(n || 0);
    return num >= 1000 ? (num / 1000).toFixed(num >= 10000 ? 0 : 1) + "k" : String(num);
  }

  function guessTypeAndCat(fileName, repoName, desc) {
    const low = String(fileName || "").toLowerCase(), hay = (fileName + " " + repoName + " " + desc).toLowerCase();
    if (low.endsWith(".apk")) {
      if (/game|mindustry|dungeon|unciv|rpg|arcade/.test(hay)) return { fileType: "APK", category: "Games" };
      if (/ide|editor|code|studio|primx/.test(hay)) return { fileType: "APK", category: "IDEs" };
      if (/termux/.test(hay)) return { fileType: "APK", category: "Termux" };
      return { fileType: "APK", category: "APKs" };
    }
    if (low.endsWith(".jar") || low.endsWith(".aar")) return { fileType: "JAR", category: "Compilers" };
    if (low.endsWith(".sh")) return { fileType: "SCRIPT", category: /termux|primx/.test(hay) ? "Termux" : "Scripts" };
    if (/\.(zip|gz|xz|deb)$/.test(low)) return { fileType: low.endsWith(".deb") ? "DEB" : "ZIP", category: /termux|primx|apt/.test(hay) ? "Termux" : "Tools" };
    return { fileType: "BIN", category: "Open Source" };
  }

  function loadLocalChannels() {
    try { const arr = JSON.parse(localStorage.getItem(CHANNELS_KEY) || "[]"); return Array.isArray(arr) ? arr.filter(function (c) { return c && c.slug; }) : []; } catch (e) { return []; }
  }
  function saveLocalChannels() { try { localStorage.setItem(CHANNELS_KEY, JSON.stringify(customChannels.slice(0, 40))); } catch (e) {} }

  function getChannels() {
    const seen = new Set(), merged = [];
    function push(ch, off, cus) {
      const slug = parseRepoSlug(ch.slug || ch.fullName);
      if (!slug || seen.has(slug.toLowerCase())) return;
      seen.add(slug.toLowerCase());
      merged.push(Object.assign({ slug: slug, fullName: slug, name: ch.name || slug.split("/")[1], owner: ch.owner || slug.split("/")[0], avatar: ch.avatar || "", category: ch.category || "Open Source", description: ch.description || "", stars: Number(ch.stars || 0), forks: Number(ch.forks || 0), language: ch.language || "", branch: ch.branch || "main", htmlUrl: "https://github.com/" + slug }, ch, { slug: slug, fullName: slug, official: Boolean(off), custom: Boolean(cus) }));
    }
    OFFICIAL_CHANNELS.forEach(function (c) { push(c, true, false); });
    customChannels.forEach(function (c) { push(c, false, true); });
    cloudChannels.forEach(function (c) { push(c, false, false); });
    return merged;
  }

  function isChannelConnected(slug) { const k = parseRepoSlug(slug).toLowerCase(); return Boolean(k && getChannels().some(function (c) { return c.slug.toLowerCase() === k; })); }
  function isOfficialChannel(slug) { const k = parseRepoSlug(slug).toLowerCase(); return OFFICIAL_CHANNELS.some(function (c) { return c.slug.toLowerCase() === k; }); }
  function notifyChannelsChanged() { renderChannels(); if (typeof callbacks.onChannelsChange === "function") callbacks.onChannelsChange(getChannels()); }

  async function syncCloudChannels() {
    if (!window.RKCloud || typeof RKCloud.fetchCloudChannels !== "function") return;
    try { const list = await RKCloud.fetchCloudChannels(); if (Array.isArray(list)) { cloudChannels = list; notifyChannelsChanged(); } } catch (e) {}
  }

  async function fetchRepoInfo(slugOrUrl) {
    const slug = parseRepoSlug(slugOrUrl);
    if (!slug) throw new Error("Enter valid owner/repo (e.g. termux/termux-app).");
    if (repoCache.has(slug.toLowerCase())) return repoCache.get(slug.toLowerCase());
    const res = await fetch("https://api.github.com/repos/" + slug, { headers: authHeaders() });
    if (res.status === 404) throw new Error("Repository not found: " + slug);
    if (res.status === 403) throw new Error("GitHub API rate limit hit. Try again shortly.");
    if (!res.ok) throw new Error("GitHub error (" + res.status + ")");
    const it = await res.json();
    const obj = { slug: String(it.full_name || slug), fullName: String(it.full_name || slug), name: String(it.name || slug.split("/")[1]), owner: String((it.owner && it.owner.login) || slug.split("/")[0]), avatar: String((it.owner && it.owner.avatar_url) || ""), description: String(it.description || ""), category: guessTypeAndCat("", it.name || "", it.description || "").category, stars: Number(it.stargazers_count || 0), forks: Number(it.forks_count || 0), language: String(it.language || ""), branch: String(it.default_branch || "main"), htmlUrl: String(it.html_url || ("https://github.com/" + slug)) };
    repoCache.set(slug.toLowerCase(), obj);
    return obj;
  }

  async function connectChannel(repoOrSlug) {
    const info = typeof repoOrSlug === "string" ? await fetchRepoInfo(repoOrSlug) : Object.assign({ slug: parseRepoSlug(repoOrSlug.fullName || repoOrSlug.slug) }, repoOrSlug);
    info.fullName = parseRepoSlug(info.fullName || info.slug); info.slug = info.fullName;
    if (!info.slug) throw new Error("Invalid repository.");
    if (!isOfficialChannel(info.slug)) {
      customChannels = customChannels.filter(function (c) { return c.slug.toLowerCase() !== info.slug.toLowerCase(); });
      customChannels.unshift(info); saveLocalChannels();
      if (window.RKCloud && RKCloud.getUser() && RKCloud.saveCloudChannel) RKCloud.saveCloudChannel(info).catch(function () {});
    }
    notifyChannelsChanged();
    return info;
  }

  function disconnectChannel(slug) {
    const k = parseRepoSlug(slug).toLowerCase();
    if (!k || isOfficialChannel(k)) return false;
    customChannels = customChannels.filter(function (c) { return c.slug.toLowerCase() !== k; });
    cloudChannels = cloudChannels.filter(function (c) { return String(c.slug || "").toLowerCase() !== k; });
    saveLocalChannels();
    if (window.RKCloud && RKCloud.getUser() && RKCloud.deleteCloudChannel) RKCloud.deleteCloudChannel(k).catch(function () {});
    notifyChannelsChanged();
    return true;
  }

  function triggerDownload(item) {
    if (typeof callbacks.onStartDownload === "function") callbacks.onStartDownload(item);
    else RKDownloader.start(item);
  }

  async function fetchRepoReleasesList(fullName) {
    const slug = parseRepoSlug(fullName);
    if (!slug) return [];
    const k = slug.toLowerCase();
    if (releasesListCache.has(k)) return releasesListCache.get(k);
    let list = [];
    try { const r = await fetch("https://api.github.com/repos/" + slug + "/releases?per_page=8", { headers: authHeaders() }); if (r.ok) { const a = await r.json(); if (Array.isArray(a)) list = a; } } catch (e) {}
    releasesListCache.set(k, list);
    return list;
  }

  async function fetchRepoRelease(fullName) {
    const slug = parseRepoSlug(fullName);
    if (!slug) return null;
    const k = slug.toLowerCase();
    if (releaseCache.has(k)) return releaseCache.get(k);
    let rel = null;
    try { const r1 = await fetch("https://api.github.com/repos/" + slug + "/releases/latest", { headers: authHeaders() }); if (r1.ok) rel = await r1.json(); } catch (e) {}
    if (!rel || !Array.isArray(rel.assets) || !rel.assets.length) {
      const arr = await fetchRepoReleasesList(slug);
      rel = arr.find(function (r) { return Array.isArray(r.assets) && r.assets.length > 0; }) || rel || arr[0] || null;
    }
    releaseCache.set(k, rel);
    return rel;
  }

  function sortAssets(assets) {
    return (Array.isArray(assets) ? assets : []).filter(function (a) {
      return a && a.browser_download_url && !/\.(idsig|asc|sig|sha256|sha512|md5)$/i.test(String(a.name || ""));
    }).sort(function (a, b) {
      function sc(x) { const n = String(x.name || "").toLowerCase(); return /\.apk$/.test(n) ? (/arm64|aarch64|universal/.test(n) ? 0 : 1) : /\.(zip|tar\.xz|tar\.gz|jar|aar)$/.test(n) ? 2 : /\.deb$/.test(n) ? 3 : 4; }
      return sc(a) - sc(b) || (b.download_count || 0) - (a.download_count || 0);
    });
  }

  async function resolveDirectAsset(fullName) {
    const rel = await fetchRepoRelease(fullName);
    const assets = rel ? sortAssets(rel.assets) : [];
    if (!assets.length) return null;
    const best = assets[0], meta = guessTypeAndCat(best.name, fullName, "");
    return { url: best.browser_download_url, name: best.name, size: RKUI.formatBytes(best.size || 0), tag: String(rel.tag_name || "latest"), fileType: meta.fileType };
  }

  async function fetchRepoReadme(fullName) {
    const slug = parseRepoSlug(fullName);
    if (!slug) return "";
    const k = slug.toLowerCase();
    if (readmeCache.has(k)) return readmeCache.get(k);
    let md = "";
    try {
      const res = await fetch("https://api.github.com/repos/" + slug + "/readme", { headers: authHeaders() });
      if (res.ok) {
        const data = await res.json();
        if (data && data.content) {
          const bin = atob(String(data.content).replace(/\s+/g, ""));
          const bytes = new Uint8Array(bin.length);
          for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
          md = new TextDecoder("utf-8").decode(bytes);
        }
      }
    } catch (e) {}
    readmeCache.set(k, md);
    return md;
  }

  function renderMarkdownHtml(md, repoFullName, branch) {
    const raw = String(md || "").trim();
    if (!raw) return "";
    const slug = parseRepoSlug(repoFullName), br = encodeURIComponent(branch || "main"), lines = raw.replace(/\r\n/g, "\n").split("\n").slice(0, 180), out = [];
    let inCode = false, codeBuf = [];
    function resolveUrl(u, isImg) {
      const c = String(u || "").trim();
      if (/^https?:\/\//i.test(c)) return c;
      if (!slug || !c || /^javascript:/i.test(c)) return "";
      return (isImg ? "https://raw.githubusercontent.com/" : "https://github.com/") + slug + (isImg ? "/" : "/blob/") + br + "/" + c.replace(/^\.?\//, "");
    }
    function inlineFmt(t) {
      return RKUI.escapeHtml(t).replace(/`([^`]+)`/g, '<code class="rm-code">$1</code>').replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>").replace(/\[([^\]]+)\]\(([^)\s]+)\)/g, function (_m, l, h) {
        const s = resolveUrl(h.replace(/&amp;/g, "&"), false);
        return s ? ('<a href="' + RKUI.escapeHtml(s) + '" target="_blank" rel="noopener noreferrer">' + l + "</a>") : l;
      });
    }
    for (let i = 0; i < lines.length; i++) {
      const ln = lines[i], tr = ln.trim();
      if (/^```/.test(tr)) {
        if (inCode) { out.push('<div class="rm-code-wrap"><button type="button" class="rm-copy-btn">Copy</button><pre class="code-box">' + RKUI.escapeHtml(codeBuf.join("\n")) + "</pre></div>"); codeBuf = []; inCode = false; }
        else inCode = true;
        continue;
      }
      if (inCode) { codeBuf.push(ln); continue; }
      if (!tr) continue;
      const im = tr.match(/^!\[([^\]]*)\]\(([^)\s]+)\)$/);
      if (im) { const src = resolveUrl(im[2], true); if (src) out.push('<img class="rm-img" src="' + RKUI.escapeHtml(src) + '" alt="' + RKUI.escapeHtml(im[1] || "Preview") + '" loading="lazy" />'); continue; }
      if (/^###\s+/.test(tr)) out.push("<h4>" + inlineFmt(tr.slice(4)) + "</h4>");
      else if (/^##\s+/.test(tr)) out.push("<h3>" + inlineFmt(tr.slice(3)) + "</h3>");
      else if (/^#\s+/.test(tr)) out.push("<h2>" + inlineFmt(tr.slice(2)) + "</h2>");
      else if (/^[-*+]\s+/.test(tr)) out.push('<div class="rm-li">&bull; ' + inlineFmt(tr.slice(2)) + "</div>");
      else out.push("<div>" + inlineFmt(tr) + "</div>");
    }
    if (inCode && codeBuf.length) out.push('<div class="rm-code-wrap"><button type="button" class="rm-copy-btn">Copy</button><pre class="code-box">' + RKUI.escapeHtml(codeBuf.join("\n")) + "</pre></div>");
    return out.join("");
  }

  function wireReadmeCopy(root) {
    if (!root) return;
    root.querySelectorAll(".rm-copy-btn").forEach(function (b) {
      b.addEventListener("click", function () { const pre = b.parentElement && b.parentElement.querySelector("pre"); if (pre) RKUI.copyText(pre.textContent || "", "Code copied"); });
    });
  }

  function channelIconHtml(ch) {
    if (ch.avatar === "builtin:primx") return RKIcons.primxOfficialLogo();
    if (ch.avatar && /^https?:\/\//i.test(ch.avatar)) return '<img src="' + RKUI.escapeHtml(ch.avatar) + '" alt="' + RKUI.escapeHtml(ch.name) + '" loading="lazy" onerror="this.onerror=null;if(window.RKIcons&&this.parentElement)this.parentElement.innerHTML=RKIcons.generateAppLogo(this.alt,\'Open Source\')" />';
    return RKIcons.generateAppLogo(ch.name || ch.slug, ch.category || "Open Source");
  }

  async function openRepoModal(repoOrSlug) {
    let repo = typeof repoOrSlug === "string"
      ? { slug: parseRepoSlug(repoOrSlug), fullName: parseRepoSlug(repoOrSlug), name: parseRepoSlug(repoOrSlug).split("/")[1] || repoOrSlug, owner: parseRepoSlug(repoOrSlug).split("/")[0] || "", avatar: "", description: "", stars: 0, forks: 0, language: "", branch: "main", htmlUrl: "https://github.com/" + parseRepoSlug(repoOrSlug) }
      : Object.assign({}, repoOrSlug);
    repo.fullName = parseRepoSlug(repo.fullName || repo.slug); repo.slug = repo.fullName;
    if (!repo.fullName) { RKUI.toast("Invalid repository", "danger"); return; }

    const canPub = canPublishToStore(), official = isOfficialChannel(repo.fullName), isPrimx = repo.fullName.toLowerCase() === "rahulvloger202-max/primx-packages";
    let connected = isChannelConnected(repo.fullName), rels = [], activeRelIdx = 0;

    const box = document.createElement("div");
    box.className = "form-stack";
    box.innerHTML =
      '<div class="icon-preview-row"><div class="icon-preview-box" id="ghModIco">' + channelIconHtml(repo) + '</div>' +
        '<div style="min-width:0;flex:1;"><strong id="ghModName">' + RKUI.escapeHtml(repo.name) + '</strong><div class="card-sub mono">' + RKUI.escapeHtml(repo.fullName) + '</div>' +
        '<div class="gh-stat-row" id="ghModStats" style="margin-top:4px;">' + (repo.language ? '<span class="gh-stat-pill">' + RKUI.escapeHtml(repo.language) + '</span>' : '') + '</div></div>' +
        '<button type="button" class="fd-get-btn' + (connected ? ' joined' : '') + '" id="ghModJoinBtn">' + RKIcons.get(connected ? "check" : "plus") + '<span>' + (official ? "Official" : (connected ? "Pinned" : "Pin")) + '</span></button></div>' +
      '<p id="ghModDesc" class="card-sub">' + RKUI.escapeHtml(repo.description || "Loading repository info...") + '</p>' +
      (isPrimx ? '<div class="card-actions"><button type="button" class="btn btn-primary btn-sm btn-grow" id="ghOpenPxTab">' + RKIcons.get("package") + '<span>Open Full APT Registry</span></button></div>' : '') +
      '<div class="seg-tabs cols-2" id="ghModTabs" style="margin-bottom:2px;"><button type="button" class="seg-tab active" data-gmt="rel">Releases</button><button type="button" class="seg-tab" data-gmt="rm">README.md</button></div>' +
      '<div id="ghRelPane" class="form-stack"><div class="card-sub">Loading releases...</div></div>' +
      '<div id="ghRmPane" class="readme-box hidden"><div class="card-sub">Loading README.md...</div></div>';

    RKUI.openModal({ title: repo.name, content: box });

    const openPx = box.querySelector("#ghOpenPxTab");
    if (openPx) openPx.addEventListener("click", function () { RKUI.closeModal(); const b = document.querySelector('.fd-nav-btn[data-tab="packages"]'); if (b) b.click(); });

    const joinBtn = box.querySelector("#ghModJoinBtn");
    joinBtn.addEventListener("click", async function () {
      if (official) { RKUI.toast("Official RK-Studio repo", "ok"); return; }
      if (connected) { disconnectChannel(repo.fullName); connected = false; joinBtn.classList.remove("joined"); joinBtn.innerHTML = RKIcons.get("plus") + "<span>Pin</span>"; RKUI.toast("Unpinned", "warn"); }
      else { await connectChannel(repo); connected = true; joinBtn.classList.add("joined"); joinBtn.innerHTML = RKIcons.get("check") + "<span>Pinned</span>"; RKUI.toast("Pinned to Open World!", "ok"); }
    });

    let rmDone = false;
    box.querySelectorAll("#ghModTabs .seg-tab").forEach(function (t) {
      t.addEventListener("click", async function () {
        const m = t.getAttribute("data-gmt");
        box.querySelectorAll("#ghModTabs .seg-tab").forEach(function (x) { x.classList.toggle("active", x === t); });
        box.querySelector("#ghRelPane").classList.toggle("hidden", m !== "rel");
        box.querySelector("#ghRmPane").classList.toggle("hidden", m !== "rm");
        if (m === "rm" && !rmDone) {
          rmDone = true;
          const slot = box.querySelector("#ghRmPane"), md = await fetchRepoReadme(repo.fullName);
          slot.innerHTML = md ? renderMarkdownHtml(md, repo.fullName, repo.branch) : '<div class="card-sub">No README.md found.</div>';
          wireReadmeCopy(slot);
        }
      });
    });

    fetchRepoInfo(repo.fullName).then(function (live) {
      repo = Object.assign({}, repo, live);
      if (official && repo.fullName.toLowerCase().indexOf("rahulvloger202-max/") === 0) repo.avatar = "builtin:primx";
      const dEl = box.querySelector("#ghModDesc"), sEl = box.querySelector("#ghModStats"), iEl = box.querySelector("#ghModIco");
      if (iEl) iEl.innerHTML = channelIconHtml(repo);
      if (dEl && repo.description) dEl.textContent = repo.description;
      if (sEl) sEl.innerHTML = '<span class="gh-stat-pill">' + RKIcons.get("star") + '<span>' + formatStars(repo.stars) + '</span></span><span class="gh-stat-pill">' + RKIcons.get("repo") + '<span>' + formatStars(repo.forks) + '</span></span>' + (repo.language ? '<span class="gh-stat-pill">' + RKUI.escapeHtml(repo.language) + '</span>' : '');
    }).catch(function () {});

    function paintRelease() {
      const wrap = box.querySelector("#ghRelPane"), rel = rels[activeRelIdx] || null, assets = rel ? sortAssets(rel.assets) : [];
      const tag = (rel && rel.tag_name) || repo.branch || "main";
      const srcZip = "https://github.com/" + repo.fullName + "/archive/refs/heads/" + encodeURIComponent(repo.branch || "main") + ".zip";
      const tagBar = rels.length > 1 ? '<div class="fd-chips" style="padding:0 0 4px;">' + rels.map(function (r, ri) { return '<button type="button" class="pick-chip' + (ri === activeRelIdx ? ' active' : '') + '" data-rtg="' + ri + '">' + RKUI.escapeHtml(r.tag_name || ("#" + (ri + 1))) + '</button>'; }).join("") + '</div>' : '';

      if (assets.length) {
        wrap.innerHTML = tagBar + '<div class="ver-list">' + assets.slice(0, 20).map(function (a, i) {
          const mt = guessTypeAndCat(a.name, repo.name, repo.description);
          return '<div class="ver-row"><div style="min-width:0;flex:1;"><strong class="mono" style="display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">' + RKUI.escapeHtml(a.name) + '</strong><div class="card-sub">' + RKUI.escapeHtml(mt.fileType + " • " + RKUI.formatBytes(a.size || 0)) + '</div></div><div class="fd-row-act"><button type="button" class="fd-get-btn" data-gh-dl="' + i + '">' + RKIcons.get("download") + '<span>Get</span></button>' + (canPub ? '<button type="button" class="fd-mini-ico" data-gh-pub="' + i + '">' + RKIcons.get("upload") + '</button>' : '') + '</div></div>';
        }).join("") + '</div><div class="card-actions"><a class="btn btn-secondary btn-grow" href="' + RKUI.escapeHtml(repo.htmlUrl) + '" target="_blank" rel="noopener noreferrer">' + RKIcons.get("external") + '<span>GitHub</span></a></div>';
        wrap.querySelectorAll("[data-gh-dl]").forEach(function (b) {
          b.addEventListener("click", function () { const a = assets[Number(b.getAttribute("data-gh-dl"))]; if (a) triggerDownload({ name: repo.name, version: tag, url: a.browser_download_url, type: guessTypeAndCat(a.name, repo.name, "").fileType, sizeText: RKUI.formatBytes(a.size || 0) }); });
        });
        wrap.querySelectorAll("[data-gh-pub]").forEach(function (b) {
          b.addEventListener("click", function () {
            const a = assets[Number(b.getAttribute("data-gh-pub"))];
            if (!a || !callbacks.onQuickPublish) return;
            const mt = guessTypeAndCat(a.name, repo.name, repo.description);
            RKUI.closeModal();
            callbacks.onQuickPublish({ name: repo.name, version: tag, category: mt.category, fileType: mt.fileType, size: RKUI.formatBytes(a.size || 0), iconUrl: repo.avatar || "", downloadUrl: a.browser_download_url, githubRepo: repo.fullName, description: repo.description || "", changelog: (rel && rel.body ? String(rel.body).slice(0, 220) : ("Release " + tag)) });
          });
        });
      } else {
        wrap.innerHTML = tagBar + '<div class="card-sub">No binary assets in this release.</div><div class="card-actions"><button type="button" class="btn btn-primary btn-grow" id="ghSrcZipBtn">' + RKIcons.get("download") + '<span>Source ZIP</span></button><a class="btn btn-secondary" href="' + RKUI.escapeHtml(repo.htmlUrl) + '" target="_blank" rel="noopener noreferrer">' + RKIcons.get("external") + '<span>GitHub</span></a></div>';
        wrap.querySelector("#ghSrcZipBtn").addEventListener("click", function () { triggerDownload({ name: repo.name + "-src", version: tag, url: srcZip, type: "ZIP", sizeText: "ZIP" }); });
      }
      wrap.querySelectorAll("[data-rtg]").forEach(function (b) { b.addEventListener("click", function () { activeRelIdx = Number(b.getAttribute("data-rtg")); paintRelease(); }); });
    }

    rels = await fetchRepoReleasesList(repo.fullName);
    if (!rels.length) { const one = await fetchRepoRelease(repo.fullName); if (one) rels = [one]; }
    paintRelease();
  }


  function renderApkMirrors(queryText) {
    const q = encodeURIComponent(String(queryText || "android apk").trim());
    const sites = [
      { name: "F-Droid", sub: "Open-source APKs", url: "https://search.f-droid.org/?q=" + q },
      { name: "APKMirror", sub: "Verified APK bundles", url: "https://www.apkmirror.com/?post_type=app_release&searchtype=apk&s=" + q },
      { name: "APKPure", sub: "Games & APKs", url: "https://apkpure.com/search?q=" + q },
      { name: "Uptodown", sub: "Games & tools", url: "https://en.uptodown.com/android/search/" + q },
      { name: "GitHub Releases", sub: "OSS APKs", url: "https://github.com/search?q=" + q + "&type=repositories" }
    ];
    return '<div class="sub-card"><strong>APK &amp; Game Sources</strong><div class="card-sub">Open search directly on external APK directories:</div><div class="card-actions">' +
      sites.map(function (it) {
        return '<a class="btn btn-secondary btn-sm" href="' + it.url + '" target="_blank" rel="noopener noreferrer">' + it.name + '</a>';
      }).join("") + '</div></div>';
  }

  function renderFeedCard(r, idx, prefix) {
    const lc = LANG_COLORS[r.language] || "#64748b", joined = isChannelConnected(r.slug || r.fullName);
    return '<article class="gh-feed-card" data-' + prefix + '-open="' + idx + '">' +
      '<div class="gh-feed-top"><div class="gh-feed-ava">' + channelIconHtml(r) + '</div>' +
        '<div style="min-width:0;flex:1;"><div class="gh-feed-slug">' + RKUI.escapeHtml(r.name) + '</div><div class="card-sub mono">' + RKUI.escapeHtml(r.slug || r.fullName) + '</div></div>' +
        (r.official ? '<span class="pill-badge ok">Official</span>' : '<span class="pill-badge cobalt">' + RKUI.escapeHtml(r.category || "OSS") + '</span>') + '</div>' +
      (r.description ? '<div class="gh-feed-desc">' + RKUI.escapeHtml(r.description) + '</div>' : '') +
      '<div class="gh-feed-meta">' +
        (r.language ? '<span><i class="lang-dot" style="background:' + lc + ';"></i> ' + RKUI.escapeHtml(r.language) + '</span>' : '') +
        (r.stars ? '<span>&#9733; ' + formatStars(r.stars) + '</span>' : '') +
        '<span>' + RKUI.escapeHtml(r.owner || "GitHub") + '</span></div>' +
      '<div class="gh-feed-foot">' +
        '<button type="button" class="btn btn-secondary btn-sm" data-' + prefix + '-pin="' + idx + '">' + RKIcons.get(joined ? "check" : "plus") + '<span>' + (r.official ? "Official" : (joined ? "Pinned" : "Pin")) + '</span></button>' +
        '<button type="button" class="fd-get-btn solid" style="height:34px;padding:0 14px;" data-' + prefix + '-get="' + idx + '">' + RKIcons.get("download") + '<span>Install Latest</span></button>' +
      '</div></article>';
  }

  function bindFeed(grid, list, prefix) {
    grid.querySelectorAll("[data-" + prefix + "-open]").forEach(function (el) { el.addEventListener("click", function () { const r = list[Number(el.getAttribute("data-" + prefix + "-open"))]; if (r) openRepoModal(r); }); });
    grid.querySelectorAll("[data-" + prefix + "-get]").forEach(function (b) {
      b.addEventListener("click", async function (ev) {
        ev.stopPropagation();
        const r = list[Number(b.getAttribute("data-" + prefix + "-get"))];
        if (!r) return;
        RKUI.toast("Checking latest release...", "ok");
        const direct = await resolveDirectAsset(r.slug || r.fullName);
        if (direct) triggerDownload({ name: r.name, version: direct.tag, url: direct.url, type: direct.fileType, sizeText: direct.size });
        else openRepoModal(r);
      });
    });
    grid.querySelectorAll("[data-" + prefix + "-pin]").forEach(function (b) {
      b.addEventListener("click", async function (ev) {
        ev.stopPropagation();
        const r = list[Number(b.getAttribute("data-" + prefix + "-pin"))];
        if (!r || isOfficialChannel(r.slug || r.fullName)) return;
        if (isChannelConnected(r.slug || r.fullName)) { disconnectChannel(r.slug || r.fullName); RKUI.toast("Unpinned", "warn"); }
        else { await connectChannel(r); RKUI.toast("Pinned " + r.name, "ok"); }
      });
    });
  }

  function renderChannels() {
    const grid = document.getElementById("ghChannelsGrid");
    if (!grid) return;
    const list = getChannels();
    grid.innerHTML = list.length ? list.map(function (c, i) { return renderFeedCard(c, i, "ch"); }).join("") : '<div class="empty-box">No pinned repositories yet.</div>';
    bindFeed(grid, list, "ch");
  }

  function setMode(mode) {
    exploreMode = mode === "github" ? "github" : "feed";
    const chP = document.getElementById("ghChannelsPane"), ghP = document.getElementById("ghSearchPane");
    if (chP) chP.classList.toggle("hidden", exploreMode !== "feed");
    if (ghP) ghP.classList.toggle("hidden", exploreMode !== "github");
    document.querySelectorAll("#exploreModeTabs .seg-tab").forEach(function (b) { b.classList.toggle("active", b.getAttribute("data-exm") === exploreMode); });
    if (exploreMode === "github" && !loadedSearchOnce) { loadedSearchOnce = true; search(currentQuery); }
  }

  async function search(query) {
    setMode("github");
    const q = String(query || "").trim() || "android apk open source";
    currentQuery = q;
    const grid = document.getElementById("ghExploreGrid"), inp = document.getElementById("ghSearchIn");
    if (inp && inp.value.trim() !== q && q !== "android apk open source") inp.value = q;
    if (searchCache.has(q)) { const l = searchCache.get(q); grid.innerHTML = renderApkMirrors(q) + l.map(function (r, i) { return renderFeedCard(r, i, "gh"); }).join(""); bindFeed(grid, l, "gh"); return; }
    if (grid) grid.innerHTML = '<div class="rk-skel-list">' + [1,2,3].map(function () { return '<div class="rk-skel-row"><div class="rk-skel rk-skel-ico"></div><div class="rk-skel-lines"><div class="rk-skel rk-skel-l1"></div><div class="rk-skel rk-skel-l2"></div></div></div>'; }).join("") + '</div>';
    try {
      const res = await fetch("https://api.github.com/search/repositories?q=" + encodeURIComponent(q) + "&sort=stars&order=desc&per_page=14", { headers: authHeaders() });
      if (res.status === 403) { grid.innerHTML = '<div class="empty-box">GitHub rate limit hit. Wait 1 minute or pin repos directly.</div>'; return; }
      const json = await res.json();
      const items = (Array.isArray(json.items) ? json.items : []).map(function (it) {
        return { slug: String(it.full_name || ""), fullName: String(it.full_name || ""), name: String(it.name || "repo"), owner: String((it.owner && it.owner.login) || ""), avatar: String((it.owner && it.owner.avatar_url) || ""), description: String(it.description || ""), stars: Number(it.stargazers_count || 0), forks: Number(it.forks_count || 0), language: String(it.language || ""), branch: String(it.default_branch || "main"), htmlUrl: String(it.html_url || "") };
      });
      searchCache.set(q, items);
      grid.innerHTML = renderApkMirrors(q) + (items.length ? items.map(function (r, i) { return renderFeedCard(r, i, "gh"); }).join("") : '<div class="empty-box">No GitHub repos matched. Use APK sources above.</div>');
      bindFeed(grid, items, "gh");
    } catch (err) { if (grid) grid.innerHTML = renderApkMirrors(q) + '<div class="empty-box">' + RKUI.escapeHtml(err.message || "Network error") + '</div>'; }
  }

  function wire(opts) {
    if (opts) { callbacks.onQuickPublish = opts.onQuickPublish || null; callbacks.onStartDownload = opts.onStartDownload || null; callbacks.onChannelsChange = opts.onChannelsChange || null; }
    if (initialized) return;
    initialized = true;
    document.querySelectorAll("#exploreModeTabs .seg-tab").forEach(function (b) { b.addEventListener("click", function () { setMode(b.getAttribute("data-exm")); }); });
    const jIn = document.getElementById("ghJoinRepoIn"), jBtn = document.getElementById("ghJoinRepoBtn");
    async function doJoin() {
      if (!jIn) return;
      const slug = parseRepoSlug(jIn.value);
      if (!slug) { RKUI.toast("Enter owner/repo", "warn"); return; }
      if (jBtn) { jBtn.disabled = true; jBtn.textContent = "..."; }
      try { const info = await connectChannel(slug); jIn.value = ""; RKUI.toast("Pinned " + info.name, "ok"); openRepoModal(info); }
      catch (err) { RKUI.toast(err.message || "Failed", "danger"); }
      finally { if (jBtn) { jBtn.disabled = false; jBtn.textContent = "Pin"; } }
    }
    if (jBtn) jBtn.addEventListener("click", doJoin);
    if (jIn) jIn.addEventListener("keydown", function (e) { if (e.key === "Enter") { e.preventDefault(); doJoin(); } });
    const sIn = document.getElementById("ghSearchIn"), sBtn = document.getElementById("ghSearchBtn");
    if (sBtn && sIn) { sBtn.addEventListener("click", function () { search(sIn.value); }); sIn.addEventListener("keydown", function (e) { if (e.key === "Enter") { e.preventDefault(); search(sIn.value); } }); }
    document.querySelectorAll("#ghTopicStrip .fd-chip").forEach(function (c) {
      c.addEventListener("click", function () {
        document.querySelectorAll("#ghTopicStrip .fd-chip").forEach(function (x) { x.classList.remove("active"); });
        c.classList.add("active"); if (sIn) sIn.value = ""; search(c.getAttribute("data-ghq"));
      });
    });
    renderChannels(); syncCloudChannels();
  }

  return { PRIMX_APT_CMD: PRIMX_APT_CMD, wire: wire, search: search, setMode: setMode, ensureLoaded: function () { renderChannels(); syncCloudChannels(); }, getChannels: getChannels, isChannelConnected: isChannelConnected, connectChannel: connectChannel, disconnectChannel: disconnectChannel, parseRepoSlug: parseRepoSlug, fetchRepoInfo: fetchRepoInfo, fetchRepoRelease: fetchRepoRelease, fetchRepoReleasesList: fetchRepoReleasesList, fetchRepoReadme: fetchRepoReadme, resolveDirectAsset: resolveDirectAsset, renderMarkdownHtml: renderMarkdownHtml, wireReadmeCopy: wireReadmeCopy, channelIconHtml: channelIconHtml, openRepoModal: openRepoModal };
})();
