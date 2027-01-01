(function () {
  "use strict";

  const CACHE_KEY = "rk_hub_apps_v8", SAVED_KEY = "rk_saved_apps_v1", DELETED_KEY = "rk_hub_del_guard_v1";
  const AVATAR_GRADS = ["linear-gradient(135deg,#2563eb,#7c3aed)", "linear-gradient(135deg,#059669,#0d9488)", "linear-gradient(135deg,#ea580c,#db2777)", "linear-gradient(135deg,#4f46e5,#06b6d4)", "linear-gradient(135deg,#e11d48,#f97316)"];
  const FALLBACK_APPS = [
    { id: "primx-ide", source: "github", name: "PrimX-IDE", version: "v6.1", category: "IDEs", fileType: "APK", size: "30.04 MB", featured: true, isOfficial: true, status: "approved", iconUrl: "builtin:primx", screenshots: [], sha256: "", authorName: "Royan Alk", downloads: 1240, stars: 98, downloadUrl: "https://github.com/rahulvloger202-max/RK-Studio/releases/download/v6.1/app-release-6.1.apk", githubRepo: "rahulvloger202-max/RK-Studio", description: "On-device Android Studio clone with Canvas editor, offline ECJ/AAPT2/D8 APK builder, Native com.primx Termux & AI Copilot.", changelog: "Public v6.1 release with native com.primx terminal support.", updatedAt: "2026-12-21T15:30:00Z", versions: [] },
    { id: "primx-native-packages", source: "github", name: "PrimX Native Termux & APT", version: "v1-native-arm64", category: "Termux", fileType: "ZIP", size: "aarch64", featured: false, isOfficial: true, status: "approved", iconUrl: "builtin:primx", screenshots: [], sha256: "", authorName: "Royan Alk", downloads: 420, stars: 64, downloadUrl: "https://github.com/rahulvloger202-max/primx-packages/releases/tag/v1-native-arm64", githubRepo: "rahulvloger202-max/primx-packages", description: "100% Native com.primx arm64 Termux bootstrap (zero PRoot) and 24/7 auto-built APT packages.", changelog: "Auto-synced 24/7 native com.primx APT repository.", updatedAt: "2026-12-23T03:00:00Z", versions: [] }
  ];
  const SHOWCASE_APPS = [
    { id: "sc-mindustry", source: "showcase", name: "Mindustry", version: "v146", category: "Games", fileType: "APK", size: "64.2 MB", status: "approved", isOfficial: false, iconUrl: "https://github.com/Anuken.png?size=160", authorName: "Anuken Studio", downloads: 8420, stars: 412, githubRepo: "Anuken/Mindustry", downloadUrl: "https://github.com/Anuken/Mindustry/releases/latest", description: "Open-source sandbox tower-defense & factory automation game for Android.", updatedAt: "2026-12-15T00:00:00Z", screenshots: [], versions: [] },
    { id: "sc-shattered-pd", source: "showcase", name: "Shattered Pixel Dungeon", version: "v2.5", category: "Games", fileType: "APK", size: "18.6 MB", status: "approved", isOfficial: false, iconUrl: "https://github.com/00-Evan.png?size=160", authorName: "Evan Pixel Dev", downloads: 6150, stars: 340, githubRepo: "00-Evan/shattered-pixel-dungeon", downloadUrl: "https://github.com/00-Evan/shattered-pixel-dungeon/releases/latest", description: "Classic roguelike dungeon crawler RPG with pixel art and offline gameplay.", updatedAt: "2026-12-14T00:00:00Z", screenshots: [], versions: [] },
    { id: "sc-unciv", source: "showcase", name: "Unciv Strategy", version: "v4.14", category: "Games", fileType: "APK", size: "24.8 MB", status: "approved", isOfficial: false, iconUrl: "https://github.com/yairm210.png?size=160", authorName: "Yairm210 Games", downloads: 5290, stars: 285, githubRepo: "yairm210/Unciv", downloadUrl: "https://github.com/yairm210/Unciv/releases/latest", description: "Lightweight open-source civilization strategy game with mod support.", updatedAt: "2026-12-13T00:00:00Z", screenshots: [], versions: [] },
    { id: "sc-termux", source: "showcase", name: "Termux Terminal", version: "v0.118", category: "Termux", fileType: "APK", size: "96.4 MB", status: "approved", isOfficial: false, iconUrl: "https://github.com/termux.png?size=160", authorName: "Termux Dev Team", downloads: 9850, stars: 520, githubRepo: "termux/termux-app", downloadUrl: "https://github.com/termux/termux-app/releases/latest", description: "Full Linux terminal emulator and package environment for Android.", updatedAt: "2026-12-16T00:00:00Z", screenshots: [], versions: [] },
    { id: "sc-acode", source: "showcase", name: "Acode Code Editor", version: "v1.10", category: "IDEs", fileType: "APK", size: "21.5 MB", status: "approved", isOfficial: false, iconUrl: "https://github.com/deadlyjack.png?size=160", authorName: "Foxdebug Labs", downloads: 4310, stars: 215, githubRepo: "deadlyjack/Acode", downloadUrl: "https://github.com/deadlyjack/Acode/releases/latest", description: "Fast lightweight HTML, CSS, JavaScript, and web code editor for Android.", updatedAt: "2026-12-12T00:00:00Z", screenshots: [], versions: [] },
    { id: "sc-newpipe", source: "showcase", name: "NewPipe Media", version: "v0.27", category: "APKs", fileType: "APK", size: "11.2 MB", status: "approved", isOfficial: false, iconUrl: "https://github.com/TeamNewPipe.png?size=160", authorName: "TeamNewPipe", downloads: 7640, stars: 390, githubRepo: "TeamNewPipe/NewPipe", downloadUrl: "https://github.com/TeamNewPipe/NewPipe/releases/latest", description: "Lightweight privacy-friendly media streaming client with background playback.", updatedAt: "2026-12-14T00:00:00Z", screenshots: [], versions: [] },
    { id: "sc-vlc", source: "showcase", name: "VLC for Android", version: "v3.6", category: "APKs", fileType: "APK", size: "38.5 MB", status: "approved", isOfficial: false, iconUrl: "https://github.com/videolan.png?size=160", authorName: "VideoLAN", downloads: 9120, stars: 488, githubRepo: "videolan/vlc-android", downloadUrl: "https://github.com/videolan/vlc-android/releases", description: "Free open-source multimedia player supporting all video and audio formats.", updatedAt: "2026-12-15T00:00:00Z", screenshots: [], versions: [] },
    { id: "sc-material-files", source: "showcase", name: "Material Files", version: "v1.7", category: "Tools", fileType: "APK", size: "6.8 MB", status: "approved", isOfficial: false, iconUrl: "https://github.com/zhanghai.png?size=160", authorName: "ZhangHai Dev", downloads: 3890, stars: 194, githubRepo: "zhanghai/MaterialFiles", downloadUrl: "https://github.com/zhanghai/MaterialFiles/releases/latest", description: "Clean Material Design open-source file manager with FTP and ZIP support.", updatedAt: "2026-12-11T00:00:00Z", screenshots: [], versions: [] },
    { id: "sc-shizuku", source: "showcase", name: "Shizuku ADB Bridge", version: "v13.5", category: "Tools", fileType: "APK", size: "3.9 MB", status: "approved", isOfficial: false, iconUrl: "https://github.com/RikkaApps.png?size=160", authorName: "RikkaApps", downloads: 5120, stars: 276, githubRepo: "RikkaApps/Shizuku", downloadUrl: "https://github.com/RikkaApps/Shizuku/releases/latest", description: "Use system APIs directly via ADB wireless debugging without root access.", updatedAt: "2026-12-10T00:00:00Z", screenshots: [], versions: [] },
    { id: "sc-ankidroid", source: "showcase", name: "AnkiDroid Flashcards", version: "v2.19", category: "APKs", fileType: "APK", size: "19.4 MB", status: "approved", isOfficial: false, iconUrl: "https://github.com/ankidroid.png?size=160", authorName: "AnkiDroid Open", downloads: 3450, stars: 180, githubRepo: "ankidroid/Anki-Android", downloadUrl: "https://github.com/ankidroid/Anki-Android/releases/latest", description: "Spaced-repetition study flashcards app for coding, languages, and exams.", updatedAt: "2026-12-09T00:00:00Z", screenshots: [], versions: [] }
  ];

  let deepLinkHandled = false;
  let savedIds = loadSaved();
  function loadSaved() { try { return new Set(JSON.parse(localStorage.getItem(SAVED_KEY) || "[]")); } catch (e) { return new Set(); } }
  function toggleSaved(id) {
    if (!id) return false;
    let on = false;
    if (savedIds.has(id)) savedIds.delete(id); else { savedIds.add(id); on = true; }
    try { localStorage.setItem(SAVED_KEY, JSON.stringify(Array.from(savedIds))); } catch (e) {}
    return on;
  }

  function safeMediaUrl(src) { const s = String(src || "").trim(); return /^(data:image\/(png|jpeg|jpg|webp|svg\+xml);base64,[A-Za-z0-9+/=]+|https?:\/\/|\.\/)/i.test(s) ? s : ""; }
  function isValidHttpUrl(val) { return /^https?:\/\/[^\s]+$/i.test(String(val || "").trim()); }
  function fitSvg(svg) { return String(svg || "").replace("<svg", '<svg class="fp-icon-real"'); }
  function formatMetaLine(parts) { return parts.filter(function (p) { return Boolean(String(p || "").trim()); }).join(" • "); }
  function avatarHtml(name, avatarUrl, sz) {
    const size = Number(sz || 36), safe = safeMediaUrl(avatarUrl), label = String(name || "U").trim(), ch = (label[0] || "U").toUpperCase();
    let h = 0; for (let i = 0; i < label.length; i++) h = ((h << 5) - h) + label.charCodeAt(i);
    const g = AVATAR_GRADS[Math.abs(h) % AVATAR_GRADS.length];
    return safe ? '<span class="rk-avatar" style="width:' + size + 'px;height:' + size + 'px;background:' + g + ';"><img src="' + RKUI.escapeHtml(safe) + '" alt="' + RKUI.escapeHtml(label) + '" /></span>'
      : '<span class="rk-avatar" style="width:' + size + 'px;height:' + size + 'px;font-size:' + Math.max(12, Math.round(size * 0.44)) + 'px;background:' + g + ';">' + RKUI.escapeHtml(ch) + '</span>';
  }
  function loadDeletedGuard() {
    try { const m = JSON.parse(localStorage.getItem(DELETED_KEY) || "{}"), n = Date.now(), f = {}; Object.keys(m).forEach(function (k) { if (n - m[k] < 180000) f[k] = m[k]; }); return f; } catch (e) { return {}; }
  }
  function markDeletedLocal(id, u) { const m = loadDeletedGuard(), n = Date.now(); if (id) m[id] = n; if (u) m[u] = n; try { localStorage.setItem(DELETED_KEY, JSON.stringify(m)); } catch (e) {} }
  function filterDeletedGuard(l) { const m = loadDeletedGuard(); return (Array.isArray(l) ? l : []).filter(function (a) { return a && !m[a.id] && (!a.downloadUrl || !m[a.downloadUrl]); }); }
  function loadCachedApps() { try { const p = JSON.parse(localStorage.getItem(CACHE_KEY) || "null"); if (Array.isArray(p)) return filterDeletedGuard(p); } catch (e) {} return FALLBACK_APPS.slice(); }
  function saveCachedApps(l) { try { localStorage.setItem(CACHE_KEY, JSON.stringify(Array.isArray(l) ? l : [])); } catch (e) {} }

  const state = { tab: "discover", pkgMode: "apt", libMode: "downloads", category: "All", sort: "latest", ghApps: loadCachedApps(), cloudApps: [], apps: [], brandTapCount: 0, brandTapTimer: 0 };

  function isOwnerActive() { const u = RKCloud.getUser(); return RKGithub.loadConfig().connected || Boolean(u && u.isAdmin); }
  function rebuildMergedApps() {
    const byUrl = new Set(), merged = [], ownerOn = isOwnerActive(), u = RKCloud.getUser();
    state.ghApps.forEach(function (a) { const it = Object.assign({ source: "github", status: "approved", isOfficial: true }, a); merged.push(it); if (it.downloadUrl) byUrl.add(it.downloadUrl); });
    state.cloudApps.forEach(function (c) {
      if (c.downloadUrl && byUrl.has(c.downloadUrl)) return;
      if (c.status !== "approved" && !ownerOn && !(u && c.authorUid === u.uid)) return;
      merged.push(c); if (c.downloadUrl) byUrl.add(c.downloadUrl);
    });
    filterDeletedGuard(SHOWCASE_APPS).forEach(function (s) { if (!byUrl.has(s.downloadUrl) && !merged.some(function (m) { return m.id === s.id; })) merged.push(Object.assign({}, s)); });
    state.apps = merged;
  }

  function iconHtml(app) {
    if (app.iconUrl === "builtin:primx") return RKIcons.primxOfficialLogo();
    const safe = safeMediaUrl(app.iconUrl);
    const fbCat = String(app.category || "Tools").replace(/'/g, "");
    return safe ? '<img src="' + RKUI.escapeHtml(safe) + '" alt="' + RKUI.escapeHtml(app.name) + '" loading="lazy" onerror="this.onerror=null;if(window.RKIcons&&this.parentElement)this.parentElement.innerHTML=RKIcons.generateAppLogo(this.alt,\'' + fbCat + '\')" />' : RKIcons.generateAppLogo(app.name, app.category);
  }

  async function startDownload(item) {
    const url = String((item && item.url) || "").trim();
    if (!isValidHttpUrl(url)) { RKUI.toast("Invalid download URL", "danger"); return; }
    if (item && item.cloudId) RKCloud.incrementDownload(item.cloudId);
    const clean = url.split("?")[0];
    if (!/\.(apk|zip|jar|aar|pom|sh|tar|gz|xz|deb|bin)$/i.test(clean) && /github\.com\/[^/]+\/[^/]+\/(releases|tree|blob)/i.test(clean)) {
      const slug = RKExplore.parseRepoSlug((item && item.githubRepo) || url);
      if (slug) {
        RKUI.toast("Finding latest binary...", "ok");
        const d = await RKExplore.resolveDirectAsset(slug);
        if (d && d.url) { RKDownloader.start(Object.assign({}, item, { url: d.url, version: d.tag || item.version, type: d.fileType || item.type || "APK", sizeText: d.size || item.sizeText })); return; }
      }
      window.open(url, "_blank", "noopener,noreferrer"); return;
    }
    RKDownloader.start(item);
  }

  function renderDiscover() {
    const homeSlot = document.getElementById("discoverHomeSlot"), grid = document.getElementById("storeGrid"), sortRow = document.getElementById("storeSortStrip");
    const approved = state.apps.filter(function (a) { return a.status === "approved"; });
    const isHome = state.category === "All";
    if (sortRow) sortRow.classList.toggle("hidden", isHome);

    function wireCards(root) {
      root.querySelectorAll("[data-app-det]").forEach(function (el) { el.addEventListener("click", function () { const a = state.apps.find(function (x) { return x.id === el.getAttribute("data-app-det"); }); if (a) openAppPage(a); }); });
      root.querySelectorAll("[data-app-dl]").forEach(function (b) { b.addEventListener("click", function (e) { e.stopPropagation(); const a = state.apps.find(function (x) { return x.id === b.getAttribute("data-app-dl"); }); if (a) startDownload({ name: a.name, version: a.version, url: a.downloadUrl, type: a.fileType || "APK", sizeText: a.size, cloudId: a.cloudId, githubRepo: a.githubRepo }); }); });
    }

    if (isHome) {
      const spots = [approved.find(function (x) { return x.featured; }) || approved[0]].concat(approved.filter(function (x) { return !x.featured; }).slice(0, 3)).filter(Boolean);
      const topCharts = approved.slice().sort(function (a, b) { return (b.downloads || 0) - (a.downloads || 0); }).slice(0, 9);
      const cols = []; for (let i = 0; i < topCharts.length; i += 3) cols.push(topCharts.slice(i, i + 3));
      const games = approved.filter(function (x) { return String(x.category).toLowerCase() === "games"; });
      const devTools = approved.filter(function (x) { return /^(ides|termux|tools|compilers)$/i.test(String(x.category || "")); });
      const pxSum = window.RKPrimxPkgs ? RKPrimxPkgs.getSummary() : { total: 0, featured: [] };
      const kits = window.RKPrimxPkgs ? RKPrimxPkgs.getStarterPacks() : [];

      homeSlot.innerHTML =
        '<div class="spot-strip">' + spots.map(function (h) {
          return '<article class="spot-card" data-app-det="' + RKUI.escapeHtml(h.id) + '">' +
            '<div class="spot-top"><div class="spot-ico">' + iconHtml(h) + '</div><div style="min-width:0;flex:1;"><div class="spot-title">' + RKUI.escapeHtml(h.name) + '</div><div class="card-sub">' + RKUI.escapeHtml(formatMetaLine([h.category, h.version, h.size])) + '</div></div></div>' +
            '<div class="spot-desc">' + RKUI.escapeHtml(h.description || "Verified on RK-Studio") + '</div>' +
            '<div class="spot-foot"><span class="pill-badge ' + (h.isOfficial ? 'ok' : 'cobalt') + '">' + (h.isOfficial ? "Official" : (h.authorName || "Open Source")) + '</span><button type="button" class="fd-get-btn solid" data-app-dl="' + RKUI.escapeHtml(h.id) + '">' + RKIcons.get("download") + '<span>Install</span></button></div>' +
          '</article>';
        }).join("") + '</div>' +
        '<div class="bento-3">' +
          '<button type="button" class="bento-tile" data-jump="openworld"><span class="bento-ico">' + RKIcons.get("globe") + '</span><strong>Open World</strong><span>' + RKExplore.getChannels().length + '+ GitHub repos</span></button>' +
          '<button type="button" class="bento-tile" data-jump="apt"><span class="bento-ico">' + RKIcons.get("terminal") + '</span><strong>' + (pxSum.total || "450") + '+ .DEB</strong><span>Native APT</span></button>' +
          '<button type="button" class="bento-tile" data-jump="studio"><span class="bento-ico">' + RKIcons.get("code") + '</span><strong>Studio</strong><span>Publish &amp; Tools</span></button>' +
        '</div>' +
        '<div class="ps-sec-title"><span>Top Charts</span><span class="card-sub">Swipe &rarr;</span></div>' +
        '<div class="chart-strip">' + cols.map(function (col, ci) {
          return '<div class="chart-col">' + col.map(function (a, ri) {
            return '<div class="chart-row" data-app-det="' + RKUI.escapeHtml(a.id) + '"><span class="chart-rank">' + (ci * 3 + ri + 1) + '</span><div class="fd-app-ico" style="width:44px;height:44px;">' + iconHtml(a) + '</div><div class="fd-row-body"><div class="fd-row-title">' + RKUI.escapeHtml(a.name) + '</div><div class="fd-row-meta">' + RKUI.escapeHtml(formatMetaLine([a.category, a.size, a.stars ? (a.stars + "★") : ""])) + '</div></div><button type="button" class="fd-get-btn" data-app-dl="' + RKUI.escapeHtml(a.id) + '">Get</button></div>';
          }).join("") + '</div>';
        }).join("") + '</div>' +
        (games.length ? '<div class="ps-sec-title"><span>Featured Games</span><button type="button" class="fd-ghost-btn" data-setcat="Games">See All</button></div><div class="ps-shelf">' + games.map(function (g) {
          return '<article class="ps-card" data-app-det="' + RKUI.escapeHtml(g.id) + '"><div class="ps-card-ico">' + iconHtml(g) + '</div><div class="ps-card-name">' + RKUI.escapeHtml(g.name) + '</div><div class="ps-card-dev">' + RKUI.escapeHtml(g.authorName || "Game") + '</div><div class="ps-card-sub">' + RKUI.escapeHtml(g.size || "APK") + '</div></article>';
        }).join("") + '</div>' : '') +
        (kits.length ? '<div class="ps-sec-title"><span>Developer Starter Kits</span><button type="button" class="fd-ghost-btn" data-jump="kits">All Kits</button></div><div class="ps-shelf">' + kits.map(function (pk, i) {
          return '<article class="rk-pack-card rk-pack-shelf-item" data-home-kit="' + i + '"><div class="rk-pack-head"><div class="rk-pack-ico">' + RKIcons.generateAppLogo(pk.name, pk.cat) + '</div><div style="min-width:0;flex:1;"><div class="fd-row-title">' + RKUI.escapeHtml(pk.name) + '</div><div class="card-sub">' + pk.readyCount + '/' + pk.pkgs.length + ' ready</div></div></div><div class="rk-pack-pills">' + pk.pkgs.slice(0, 4).map(function (n) { return '<span class="rk-pack-pill">' + RKUI.escapeHtml(n) + '</span>'; }).join("") + '</div></article>';
        }).join("") + '</div>' : '') +
        (devTools.length ? '<div class="ps-sec-title"><span>IDEs &amp; Power Tools</span><button type="button" class="fd-ghost-btn" data-setcat="IDEs">See All</button></div><div class="ps-shelf">' + devTools.map(function (d) {
          return '<article class="ps-card" data-app-det="' + RKUI.escapeHtml(d.id) + '"><div class="ps-card-ico">' + iconHtml(d) + '</div><div class="ps-card-name">' + RKUI.escapeHtml(d.name) + '</div><div class="ps-card-dev">' + RKUI.escapeHtml(d.category) + '</div><div class="ps-card-sub">' + RKUI.escapeHtml(d.version || d.size) + '</div></article>';
        }).join("") + '</div>' : '');

      grid.innerHTML = "";
      wireCards(homeSlot);
      homeSlot.querySelectorAll("[data-jump]").forEach(function (b) {
        b.addEventListener("click", function () {
          const j = b.getAttribute("data-jump");
          if (j === "openworld") switchTab("openworld");
          else if (j === "studio") switchTab("studio");
          else if (j === "apt") { switchTab("packages"); setPkgMode("apt"); }
          else if (j === "kits") { switchTab("packages"); setPkgMode("kits"); }
        });
      });
      homeSlot.querySelectorAll("[data-setcat]").forEach(function (b) {
        b.addEventListener("click", function () {
          state.category = b.getAttribute("data-setcat");
          document.querySelectorAll("#storeCatStrip .fd-chip").forEach(function (c) { c.classList.toggle("active", c.getAttribute("data-cat") === state.category); });
          renderDiscover();
        });
      });
      homeSlot.querySelectorAll("[data-home-kit]").forEach(function (c) {
        c.addEventListener("click", function () { RKPrimxPkgs.openStarterPackModal(kits[Number(c.getAttribute("data-home-kit"))]); });
      });
      return;
    }

    homeSlot.innerHTML = "";
    const low = state.category.toLowerCase();
    const list = approved.filter(function (a) {
      return String(a.category || "").toLowerCase() === low || (low === "open source" && Boolean(a.githubRepo));
    }).sort(function (a, b) {
      if (state.sort === "popular") return (b.downloads || 0) - (a.downloads || 0);
      if (state.sort === "stars") return (b.stars || 0) - (a.stars || 0);
      return (Date.parse(b.updatedAt) || 0) - (Date.parse(a.updatedAt) || 0);
    });
    grid.innerHTML = list.length ? list.map(function (a) {
      return '<article class="fd-row" data-app-det="' + RKUI.escapeHtml(a.id) + '"><div class="fd-app-ico">' + iconHtml(a) + '</div><div class="fd-row-body"><div class="fd-row-title">' + RKUI.escapeHtml(a.name) + '</div>' + (a.description ? '<div class="fd-row-desc">' + RKUI.escapeHtml(a.description) + '</div>' : '') + '<div class="fd-row-meta">' + RKUI.escapeHtml(formatMetaLine([a.version, a.size, a.authorName])) + '</div></div><button type="button" class="fd-get-btn solid" style="height:34px;padding:0 14px;" data-app-dl="' + RKUI.escapeHtml(a.id) + '">Install</button></article>';
    }).join("") : '<div class="empty-box">No items in ' + RKUI.escapeHtml(state.category) + ' yet.</div>';
    wireCards(grid);
  }

  function openFullPage(opts) {
    const page = document.createElement("div");
    page.className = "rk-fullpage";
    page.innerHTML = '<div class="fp-head"><h3>' + RKUI.escapeHtml(opts.title || "") + '</h3><button type="button" class="icon-btn" id="fpTopClose">' + RKIcons.get("close") + '</button></div><div class="fp-body"><div class="fp-inner" id="fpInner"></div></div>' + (opts.hideFooter ? '' : '<div class="fp-foot"><button type="button" class="btn btn-secondary" id="fpCancelBtn">' + RKIcons.get(opts.secondaryIcon || "close") + '<span>' + RKUI.escapeHtml(opts.secondaryLabel || "Cancel") + '</span></button><button type="button" class="btn ' + (opts.primaryReady ? 'btn-publish-ready' : 'btn-publish-idle') + '" id="fpPrimaryBtn"' + (opts.primaryReady ? '' : ' disabled') + '>' + RKIcons.get(opts.primaryIcon || "upload") + '<span>' + RKUI.escapeHtml(opts.primaryLabel || "Publish") + '</span></button></div>');
    document.body.appendChild(page); document.body.style.overflow = "hidden";
    function close() { page.remove(); if (!document.querySelector(".rk-fullpage")) document.body.style.overflow = ""; if (opts.onClose) opts.onClose(); }
    page.querySelector("#fpTopClose").addEventListener("click", close);
    const sec = page.querySelector("#fpCancelBtn"); if (sec && !opts.customSecondary) sec.addEventListener("click", close);
    return { el: page, inner: page.querySelector("#fpInner"), secondaryBtn: sec, primaryBtn: page.querySelector("#fpPrimaryBtn"), close: close };
  }

  function confirmOverlay(title, msg, lbl) {
    return new Promise(function (resolve) {
      const ov = document.createElement("div"); ov.className = "rk-sub-overlay";
      ov.innerHTML = '<div class="fp-sheet-card"><div class="fp-sheet-title">' + RKUI.escapeHtml(title) + '</div><p class="card-sub" style="text-align:center;">' + RKUI.escapeHtml(msg) + '</p><button type="button" class="btn btn-danger btn-full" id="cfY">' + RKUI.escapeHtml(lbl || "Confirm") + '</button><button type="button" class="btn btn-secondary btn-full" id="cfN">Cancel</button></div>';
      function done(v) { ov.remove(); resolve(v); }
      ov.querySelector("#cfY").addEventListener("click", function () { done(true); });
      ov.querySelector("#cfN").addEventListener("click", function () { done(false); });
      ov.addEventListener("click", function (e) { if (e.target === ov) done(false); });
      document.body.appendChild(ov);
    });
  }

  function openIconActionSheet(title, onEdit, onDel, delTxt) {
    const ov = document.createElement("div"); ov.className = "rk-sub-overlay";
    ov.innerHTML = '<div class="fp-sheet-card"><div class="fp-sheet-title">' + RKUI.escapeHtml(title) + '</div><button type="button" class="btn btn-primary btn-full" id="acE">' + RKIcons.get("edit") + '<span>Edit Icon</span></button><button type="button" class="btn btn-danger btn-full" id="acD">' + RKIcons.get("trash") + '<span>' + RKUI.escapeHtml(delTxt || "Remove") + '</span></button><button type="button" class="btn btn-secondary btn-full" id="acC">Cancel</button></div>';
    ov.querySelector("#acE").addEventListener("click", function () { ov.remove(); if (onEdit) onEdit(); });
    ov.querySelector("#acD").addEventListener("click", function () { ov.remove(); if (onDel) onDel(); });
    ov.querySelector("#acC").addEventListener("click", function () { ov.remove(); });
    document.body.appendChild(ov);
  }

  function openAppPage(app) {
    const dl = RKUI.safeUrl(app.downloadUrl) || app.downloadUrl || "", shots = (app.screenshots || []).map(safeMediaUrl).filter(Boolean);
    const repoSlug = RKExplore.parseRepoSlug(app.githubRepo || ""), u = RKCloud.getUser();
    const canEdit = isOwnerActive() || Boolean(u && app.source === "cloud" && u.uid === app.authorUid);
    let isSaved = savedIds.has(app.id);
    const fp = openFullPage({ title: app.name, secondaryIcon: "share", secondaryLabel: "Share", customSecondary: true, primaryIcon: "download", primaryLabel: "Install" + (app.size ? (" (" + app.size + ")") : ""), primaryReady: true });

    fp.inner.innerHTML =
      '<div class="det-head-card"><div class="det-app-ico">' + iconHtml(app) + '</div><div style="min-width:0;flex:1;"><div class="det-title">' + RKUI.escapeHtml(app.name) + '</div><div class="card-sub">' + RKUI.escapeHtml((app.authorName || "Official") + " • " + (app.category || "App")) + '</div></div><div class="fd-row-act"><button type="button" class="fd-mini-ico' + (isSaved ? ' picked' : '') + '" id="detSaveBtn" title="Save to Library">' + RKIcons.get(isSaved ? "starFill" : "star") + '</button>' + (canEdit ? '<button type="button" class="fd-mini-ico" id="detEdBtn">' + RKIcons.get("edit") + '</button>' : '') + '</div></div>' +
      '<div class="ps-stats"><div class="ps-stat"><strong>' + (app.stars ? (app.stars + " ★") : "New") + '</strong><span>Rating</span></div><div class="ps-stat"><strong>' + RKUI.escapeHtml(app.size || "Auto") + '</strong><span>Size</span></div><div class="ps-stat"><strong>' + (app.downloads || 0) + '+</strong><span>Installs</span></div><div class="ps-stat"><strong>' + RKUI.escapeHtml(app.fileType || "APK") + '</strong><span>' + RKUI.escapeHtml(app.version || "Latest") + '</span></div></div>' +
      (shots.length ? '<div class="ss-strip">' + shots.map(function (s, i) { return '<button type="button" class="ss-thumb-btn" data-ss="' + i + '"><img src="' + RKUI.escapeHtml(s) + '" alt="Shot" /></button>'; }).join("") + '</div>' : '') +
      (app.description ? '<div class="det-sec-title">About</div><p style="font-size:0.9rem;">' + RKUI.escapeHtml(app.description) + '</p>' : '') +
      (app.changelog ? '<div class="det-sec-title">What\'s new</div><p class="card-sub">' + RKUI.escapeHtml(app.changelog) + '</p>' : '') +
      (repoSlug ? '<div class="sub-card"><div class="dl-head"><strong class="mono">' + RKUI.escapeHtml(repoSlug) + '</strong><button type="button" class="btn btn-primary btn-sm" id="detOpenRepo">Releases &amp; README</button></div></div>' : '') +
      (Array.isArray(app.versions) && app.versions.length ? '<div class="det-sec-title">Older Versions</div><div class="ver-list">' + app.versions.slice(0, 6).map(function (v, vi) { return '<div class="ver-row"><div><strong>' + RKUI.escapeHtml(v.version || ('Release #' + (vi + 1))) + '</strong><div class="card-sub">' + RKUI.escapeHtml(formatMetaLine([v.size, RKUI.formatDate(v.updatedAt)])) + '</div></div><button type="button" class="fd-get-btn" data-ver-dl="' + vi + '">' + RKIcons.get('download') + '<span>Get</span></button></div>'; }).join('') + '</div>' : '') +
      (dl ? '<div class="card-actions"><button type="button" class="btn btn-secondary btn-sm" id="detCopyCurl">' + RKIcons.get('terminal') + '<span>Copy Termux cURL</span></button>' + (app.sha256 ? '<button type="button" class="btn btn-secondary btn-sm" id="detCopySha">' + RKIcons.get('copy') + '<span>Copy SHA-256</span></button>' : '') + '</div>' : '') +
      '<div class="ps-safety"><div class="ps-safe-row">' + RKIcons.get("check") + '<span>' + (app.isOfficial ? "Verified Official RK-Studio Release" : "Open-Source / Reviewed Developer Build") + '</span></div><div class="ps-safe-row">' + RKIcons.get("check") + '<span>Direct HTTPS install • Updated ' + RKUI.formatDate(app.updatedAt) + '</span></div></div>';

    fp.secondaryBtn.addEventListener("click", function () {
      const link = location.origin + location.pathname + "?app=" + encodeURIComponent(app.id);
      if (navigator.share) navigator.share({ title: app.name, url: link }).catch(function () {}); else RKUI.copyText(link, "Share link copied");
    });
    fp.primaryBtn.addEventListener("click", function () { startDownload({ name: app.name, version: app.version, url: dl, type: app.fileType || "APK", sizeText: app.size, cloudId: app.cloudId, githubRepo: app.githubRepo }); });
    const sv = fp.inner.querySelector("#detSaveBtn");
    sv.addEventListener("click", function () {
      isSaved = toggleSaved(app.id);
      sv.classList.toggle("picked", isSaved);
      sv.innerHTML = RKIcons.get(isSaved ? "starFill" : "star");
      RKCloud.toggleStar(app).catch(function () {});
      RKUI.toast(isSaved ? "Saved to Library!" : "Removed from Saved", "ok");
    });
    const ed = fp.inner.querySelector("#detEdBtn");
    if (ed) ed.addEventListener("click", function () { fp.close(); RKStudioPanel.openPublishPage(getCtx(), app, app.source === "github"); });
    const rp = fp.inner.querySelector("#detOpenRepo");
    if (rp) rp.addEventListener("click", function () { RKExplore.openRepoModal(repoSlug); });
    fp.inner.querySelectorAll("[data-ver-dl]").forEach(function (b) { b.addEventListener("click", function () { const v = app.versions[Number(b.getAttribute("data-ver-dl"))]; if (v && v.downloadUrl) startDownload({ name: app.name, version: v.version, url: v.downloadUrl, type: app.fileType || "APK", sizeText: v.size }); }); });
    const cpCurl = fp.inner.querySelector("#detCopyCurl");
    if (cpCurl) cpCurl.addEventListener("click", function () { const fn = (dl.split("?")[0].split("/").pop() || (app.id + ".apk")); RKUI.copyText('curl -fSL -o "' + fn + '" "' + dl + '"', "Termux cURL copied"); });
    const cpSha = fp.inner.querySelector("#detCopySha");
    if (cpSha) cpSha.addEventListener("click", function () { RKUI.copyText(app.sha256, "SHA-256 copied"); });
    fp.inner.querySelectorAll("[data-ss]").forEach(function (b) { b.addEventListener("click", function () { RKMedia.openLightbox(shots, Number(b.getAttribute("data-ss"))); }); });
  }

  function openOwnerUnlockModal() {
    const u = RKCloud.getUser(), wrap = document.createElement("div"); wrap.className = "form-stack";
    wrap.innerHTML = (u && u.isAdmin)
      ? '<div class="acc-profile-hero">' + avatarHtml(u.name, u.avatarUrl, 56) + '<strong>' + RKUI.escapeHtml(u.name) + '</strong><button type="button" class="btn btn-danger btn-sm" id="ownOut">Lock &amp; Sign Out</button></div>'
      : '<form id="ownForm" class="form-stack"><div class="field"><label>Owner Email</label><input type="email" id="ownEm" required value="' + RKUI.escapeHtml((window.RK_CONFIG && window.RK_CONFIG.adminEmail) || "") + '" /></div><div class="field"><label>Owner Password</label><input type="password" id="ownPw" required minlength="6" /></div><button type="submit" class="btn btn-primary btn-full" id="ownGo">Unlock Owner Mode</button></form>';
    const f = wrap.querySelector("#ownForm");
    if (f) f.addEventListener("submit", async function (e) {
      e.preventDefault();
      try {
        const lg = await RKCloud.signIn(wrap.querySelector("#ownEm").value.trim(), wrap.querySelector("#ownPw").value);
        if (!lg || !lg.isAdmin) { await RKCloud.signOut(); throw new Error("Not Owner account"); }
        syncChrome(); await syncAll(); RKUI.closeModal(); RKUI.toast("Owner Mode unlocked!", "ok");
      } catch (err) { RKUI.toast(err.message || "Login failed", "danger"); }
    });
    const out = wrap.querySelector("#ownOut");
    if (out) out.addEventListener("click", async function () { await RKCloud.signOut(); lockOwnerMode(); RKUI.closeModal(); });
    RKUI.openModal({ title: "Owner Mode", content: wrap, small: true });
  }

  function lockOwnerMode() { RKGithub.clearConfig(); syncChrome(); rebuildMergedApps(); renderActiveView(); RKUI.toast("Owner Mode locked", "warn"); }

  async function deleteApp(id) {
    const app = state.apps.find(function (x) { return x.id === id; }); if (!app) return false;
    if (!(await confirmOverlay("Delete " + app.name + "?", "Remove permanently?", "Delete"))) return false;
    try {
      if (app.source === "cloud" && app.cloudId) { await RKCloud.deleteCloudApp(app.cloudId); state.cloudApps = state.cloudApps.filter(function (x) { return x.cloudId !== app.cloudId; }); }
      else {
        markDeletedLocal(id, app.downloadUrl);
        state.ghApps = state.ghApps.filter(function (x) { return x.id !== id; }); saveCachedApps(state.ghApps);
        if (RKGithub.loadConfig().connected) { const cat = await RKGithub.readCatalogFromGitHub(); await RKGithub.saveCatalogToGitHub({ apps: (cat.apps || []).filter(function (x) { return x.id !== id; }) }, "Delete " + app.name); }
      }
      rebuildMergedApps(); renderActiveView(); RKUI.toast("Removed " + app.name, "warn"); return true;
    } catch (e) { RKUI.toast(e.message, "danger"); return false; }
  }

  async function openModerationPage() {
    const fp = openFullPage({ title: "Moderation Queue", hideFooter: true });
    state.cloudApps = await RKCloud.fetchCloudApps(true); rebuildMergedApps();
    const pending = state.cloudApps.filter(function (a) { return a.status === "pending"; });
    fp.inner.innerHTML = pending.length ? pending.map(function (a, i) {
      return '<div class="sub-card"><strong>' + RKUI.escapeHtml(a.name) + '</strong><div class="card-sub">' + RKUI.escapeHtml(formatMetaLine([a.category, a.version, a.size, "by " + a.authorName])) + '</div><div class="card-actions"><button type="button" class="btn btn-ok btn-sm btn-grow" data-ok="' + i + '">Approve</button><button type="button" class="btn btn-danger btn-sm" data-no="' + i + '">Delete</button></div></div>';
    }).join("") : '<div class="empty-box">No pending community submissions.</div>';
    fp.inner.querySelectorAll("[data-ok]").forEach(function (b) { b.addEventListener("click", async function () { await RKCloud.moderateCloudApp(pending[Number(b.getAttribute("data-ok"))].cloudId, { status: "approved" }); RKUI.toast("Approved", "ok"); fp.close(); syncAll(); }); });
    fp.inner.querySelectorAll("[data-no]").forEach(function (b) { b.addEventListener("click", async function () { await RKCloud.deleteCloudApp(pending[Number(b.getAttribute("data-no"))].cloudId); RKUI.toast("Deleted", "warn"); fp.close(); syncAll(); }); });
  }

  function openManagePage() {
    const fp = openFullPage({ title: "Manage Catalog (" + state.apps.length + ")", hideFooter: true });
    fp.inner.innerHTML = state.apps.map(function (a) {
      return '<div class="update-row"><div class="fd-app-ico" style="width:40px;height:40px;">' + iconHtml(a) + '</div><div style="min-width:0;flex:1;"><strong>' + RKUI.escapeHtml(a.name) + '</strong><div class="card-sub">' + RKUI.escapeHtml([a.version, a.category].filter(Boolean).join(" • ")) + '</div></div><div class="fd-row-act"><button type="button" class="fd-mini-ico" data-me="' + RKUI.escapeHtml(a.id) + '">' + RKIcons.get("edit") + '</button><button type="button" class="fd-mini-ico danger" data-md="' + RKUI.escapeHtml(a.id) + '">' + RKIcons.get("trash") + '</button></div></div>';
    }).join("");
    fp.inner.querySelectorAll("[data-me]").forEach(function (b) { b.addEventListener("click", function () { const a = state.apps.find(function (x) { return x.id === b.getAttribute("data-me"); }); fp.close(); if (a) RKStudioPanel.openPublishPage(getCtx(), a, a.source === "github"); }); });
    fp.inner.querySelectorAll("[data-md]").forEach(function (b) { b.addEventListener("click", async function () { if (await deleteApp(b.getAttribute("data-md"))) { fp.close(); openManagePage(); } }); });
  }

  function openApiModal() {
    const box = document.createElement("div"); box.className = "form-stack";
    box.innerHTML = '<div class="sub-card"><strong>Render Master API</strong><div class="card-sub mono">' + RKUI.escapeHtml(RKCloud.MASTER_API) + '</div><button type="button" class="btn btn-primary btn-sm" id="chkA">Check Health</button><pre id="chkO" class="code-box hidden"></pre></div><div class="sub-card"><strong>Termux Upload CLI</strong><pre class="code-box">bash /sdcard/RK-Studio/rk-upload.sh /sdcard/Download/app.apk</pre></div>';
    box.querySelector("#chkA").addEventListener("click", async function () { const o = box.querySelector("#chkO"); o.classList.remove("hidden"); o.textContent = "Checking..."; try { o.textContent = JSON.stringify(await RKCloud.checkMasterHealth(), null, 2); } catch (e) { o.textContent = e.message; } });
    RKUI.openModal({ title: "API & Termux CLI", content: box, small: true });
  }

  function syncThemeBtn() {
    const tb = document.getElementById("themeToggleBtn"); if (!tb) return;
    const eff = document.documentElement.getAttribute("data-theme") || "obsidian";
    tb.innerHTML = RKIcons.get(eff === "light" ? "moon" : "sun");
  }
  function syncAccountBtn() {
    const b = document.getElementById("accountBtn"); if (!b) return;
    const u = RKCloud.getUser(); b.classList.toggle("avatar-only", Boolean(u));
    b.innerHTML = u ? avatarHtml(u.name, u.avatarUrl, 36) : (RKIcons.get("user") + '<span>Sign In</span>');
  }
  function syncChrome() {
    syncThemeBtn(); syncAccountBtn();
    const p = document.getElementById("ownerModePill"); if (p) p.classList.toggle("hidden", !isOwnerActive());
  }

  function setPkgMode(mode) {
    state.pkgMode = (mode === "maven" || mode === "kits") ? mode : "apt";
    ["apt", "maven", "kits"].forEach(function (k) { const el = document.getElementById("pkg" + k[0].toUpperCase() + k.slice(1) + "Pane"); if (el) el.classList.toggle("hidden", state.pkgMode !== k); });
    document.querySelectorAll("#pkgModeTabs .seg-tab").forEach(function (b) { b.classList.toggle("active", b.getAttribute("data-pkm") === state.pkgMode); });
    if (state.pkgMode === "apt") RKPrimxPkgs.ensureLoaded();
    if (state.pkgMode === "kits") RKPrimxPkgs.renderKits();
  }

  function setLibMode(mode) {
    state.libMode = (mode === "saved" || mode === "settings") ? mode : "downloads";
    document.getElementById("libDownloadsPane").classList.toggle("hidden", state.libMode !== "downloads");
    document.getElementById("libSavedPane").classList.toggle("hidden", state.libMode !== "saved");
    document.getElementById("libSettingsPane").classList.toggle("hidden", state.libMode !== "settings");
    document.querySelectorAll("#libModeTabs .seg-tab").forEach(function (b) { b.classList.toggle("active", b.getAttribute("data-lbm") === state.libMode); });
    if (state.libMode === "downloads") RKDownloader.markSeen();
    if (state.libMode === "saved") RKHubViews.renderLibrarySaved(getCtx());
    if (state.libMode === "settings") RKHubViews.renderLibrarySettings(getCtx());
  }

  function renderActiveView() {
    renderDiscover();
    if (state.tab === "studio") RKHubViews.renderStudio(getCtx());
    if (state.tab === "library" && state.libMode === "saved") RKHubViews.renderLibrarySaved(getCtx());
    if (state.tab === "library" && state.libMode === "settings") RKHubViews.renderLibrarySettings(getCtx());
  }

  function switchTab(tab) {
    if (window.RKOmniSearch) RKOmniSearch.close();
    state.tab = tab;
    document.querySelectorAll(".tab-panel").forEach(function (p) { p.classList.remove("active"); });
    const t = document.getElementById("panel-" + tab); if (t) t.classList.add("active");
    document.querySelectorAll(".fd-nav-btn").forEach(function (b) { b.classList.toggle("active", b.getAttribute("data-tab") === tab); });
    if (tab === "openworld") RKExplore.ensureLoaded();
    if (tab === "packages") setPkgMode(state.pkgMode);
    if (tab === "studio") RKHubViews.renderStudio(getCtx());
    if (tab === "library") setLibMode(state.libMode);
    window.scrollTo({ top: 0, behavior: "smooth" });
  }

  function applySyncedState() {
    rebuildMergedApps(); syncChrome(); renderActiveView();
    if (!deepLinkHandled) {
      const id = new URLSearchParams(location.search).get("app");
      const hit = id && state.apps.find(function (x) { return x.id === id; });
      if (hit) { deepLinkHandled = true; openAppPage(hit); }
    }
  }

  async function syncAll(forceRefresh) {
    try {
      const catUrl = (forceRefresh && navigator.onLine !== false) ? ("./data/catalog.json?t=" + Date.now()) : "./data/catalog.json";
      const r = await fetch(catUrl, { cache: forceRefresh ? "no-store" : "default" });
      if (r.ok) {
        const d = await r.json();
        if (Array.isArray(d.apps)) { state.ghApps = filterDeletedGuard(d.apps); saveCachedApps(state.ghApps); }
      }
    } catch (e) {}
    applySyncedState();
    if (navigator.onLine !== false) {
      RKMaven.syncRemote();
      if (window.RKPrimxPkgs && forceRefresh) RKPrimxPkgs.sync(false);
      RKCloud.ensureSdk().then(function (ok) {
        if (!ok) return;
        return RKCloud.fetchCloudApps(isOwnerActive()).then(function (list) {
          state.cloudApps = list;
          applySyncedState();
        });
      }).catch(function () {});
    }
  }

  function getCtx() {
    return {
      openFullPage: openFullPage, confirmOverlay: confirmOverlay, openIconActionSheet: openIconActionSheet,
      iconHtml: iconHtml, avatarHtml: avatarHtml, fitSvg: fitSvg, safeMediaUrl: safeMediaUrl,
      isValidHttpUrl: isValidHttpUrl, formatMetaLine: formatMetaLine,
      getAllApps: function () { return state.apps.slice(); }, getSavedIds: function () { return new Set(savedIds); },
      toggleSaved: toggleSaved, openApp: openAppPage, startDownload: startDownload,
      refreshAll: function () { return syncAll(true); }, deleteApp: deleteApp, syncAccountBtn: syncAccountBtn, syncThemeBtn: syncThemeBtn,
      isOwnerActive: isOwnerActive, getPendingCount: function () { return state.cloudApps.filter(function (a) { return a.status === "pending"; }).length; },
      openOwnerUnlock: openOwnerUnlockModal, lockOwner: lockOwnerMode, openModeration: openModerationPage,
      openManage: openManagePage, openImportGh: function () { RKExplore.setMode("github"); switchTab("openworld"); }, openApiModal: openApiModal
    };
  }

  function init() {
    RKHubViews.applyTheme(RKHubViews.getTheme(), true);
    RKCloud.init();
    RKCloud.onAuthChange(function () { syncChrome(); syncAll(); });
    document.querySelectorAll("[data-ico]").forEach(function (el) { el.innerHTML = RKIcons.get(el.getAttribute("data-ico")); });
    document.getElementById("searchToggleBtn").innerHTML = RKIcons.get("search");
    document.getElementById("searchIconSlot").innerHTML = RKIcons.get("search");
    document.getElementById("closeSearchBtn").innerHTML = RKIcons.get("close");
    syncChrome();

    RKDownloader.wire(); RKMaven.wire();
    RKExplore.wire({ onStartDownload: startDownload, onQuickPublish: function (pf) { RKStudioPanel.openPublishPage(getCtx(), pf, RKGithub.loadConfig().connected); }, onChannelsChange: renderActiveView });
    RKPrimxPkgs.wire({ onStartDownload: startDownload, onUpdate: renderActiveView, onCartChange: function () { if (state.tab === "library" && state.libMode === "saved") RKHubViews.renderLibrarySaved(getCtx()); } });
    RKOmniSearch.wire({ getApps: function () { return state.apps.slice(); }, openApp: openAppPage, startDownload: startDownload, switchTab: switchTab, setPkgMode: setPkgMode, iconHtml: iconHtml });

    rebuildMergedApps(); renderDiscover();
    document.getElementById("accountBtn").addEventListener("click", function () { if (RKCloud.getUser()) RKStudioPanel.openDeveloperHub(getCtx()); else RKStudioPanel.openAuthModal(getCtx()); });
    document.getElementById("themeToggleBtn").addEventListener("click", function () { RKHubViews.cycleTheme(); syncThemeBtn(); if (state.tab === "library" && state.libMode === "settings") RKHubViews.renderLibrarySettings(getCtx()); });

    const drawer = document.getElementById("searchDrawer"), sIn = document.getElementById("globalSearch");
    document.getElementById("searchToggleBtn").addEventListener("click", function () { if (!drawer.classList.toggle("hidden")) sIn.focus(); });
    document.getElementById("closeSearchBtn").addEventListener("click", function () { sIn.value = ""; drawer.classList.add("hidden"); RKOmniSearch.close(); });
    sIn.addEventListener("input", function () { RKOmniSearch.query(sIn.value); });

    document.getElementById("brandHomeBtn").addEventListener("click", function () {
      state.brandTapCount += 1; clearTimeout(state.brandTapTimer);
      if (state.brandTapCount >= 5) { state.brandTapCount = 0; openOwnerUnlockModal(); return; }
      state.brandTapTimer = setTimeout(function () { state.brandTapCount = 0; }, 1600);
      switchTab("discover");
    });

    document.querySelectorAll(".fd-nav-btn").forEach(function (b) { b.addEventListener("click", function () { switchTab(b.getAttribute("data-tab")); }); });
    document.querySelectorAll("#pkgModeTabs .seg-tab").forEach(function (b) { b.addEventListener("click", function () { setPkgMode(b.getAttribute("data-pkm")); }); });
    document.querySelectorAll("#libModeTabs .seg-tab").forEach(function (b) { b.addEventListener("click", function () { setLibMode(b.getAttribute("data-lbm")); }); });
    document.querySelectorAll("#storeCatStrip .fd-chip").forEach(function (b) { b.addEventListener("click", function () { document.querySelectorAll("#storeCatStrip .fd-chip").forEach(function (x) { x.classList.remove("active"); }); b.classList.add("active"); state.category = b.getAttribute("data-cat") || "All"; renderDiscover(); }); });
    document.querySelectorAll("#storeSortStrip .pick-chip").forEach(function (b) { b.addEventListener("click", function () { document.querySelectorAll("#storeSortStrip .pick-chip").forEach(function (x) { x.classList.remove("active"); }); b.classList.add("active"); state.sort = b.getAttribute("data-sort") || "latest"; renderDiscover(); }); });

    const offBar = document.getElementById("offlineBanner");
    function syncNetBar() { if (offBar) offBar.classList.toggle("hidden", navigator.onLine !== false); }
    syncNetBar();
    window.addEventListener("offline", syncNetBar);
    window.addEventListener("online", function () { syncNetBar(); syncAll(true); });
    syncAll(false);
    setTimeout(function () { RKCloud.warmUpMasterApi(); }, 3000);
  }

  init();
})();
