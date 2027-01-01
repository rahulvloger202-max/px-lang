window.RKHubViews = (function () {
  "use strict";

  const THEME_KEY = "rk_hub_theme_v1";
  const THEMES = [
    { id: "system", label: "System Auto", bg: "#090d14", accent: "#f6f8fc" },
    { id: "obsidian", label: "Obsidian Dark", bg: "#090d14", accent: "#3b82f6" },
    { id: "midnight", label: "Midnight Blue", bg: "#071226", accent: "#38bdf8" },
    { id: "light", label: "Clean Light", bg: "#f6f8fc", accent: "#1d4ed8" }
  ];

  function resolveEffective(id) {
    if (id === "system") {
      const dark = window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches;
      return dark ? "obsidian" : "light";
    }
    return id === "dark" ? "obsidian" : id;
  }

  function getTheme() {
    const t = localStorage.getItem(THEME_KEY) || "system";
    return t === "dark" ? "obsidian" : (THEMES.some(function (x) { return x.id === t; }) ? t : "system");
  }

  function applyTheme(id, silent) {
    const clean = id === "dark" ? "obsidian" : (THEMES.some(function (x) { return x.id === id; }) ? id : "system");
    const eff = resolveEffective(clean);
    document.documentElement.setAttribute("data-theme", eff);
    localStorage.setItem(THEME_KEY, clean);
    const meta = document.querySelector('meta[name="theme-color"]');
    const obj = THEMES.find(function (x) { return x.id === eff; }) || THEMES[1];
    if (meta && obj) meta.setAttribute("content", obj.bg);
    const lbl = THEMES.find(function (x) { return x.id === clean; });
    if (!silent && lbl) RKUI.toast(lbl.label, "ok");
    return clean;
  }

  if (window.matchMedia) {
    const mq = window.matchMedia("(prefers-color-scheme: dark)");
    const onSys = function () { if (getTheme() === "system") applyTheme("system", true); };
    if (mq.addEventListener) mq.addEventListener("change", onSys);
    else if (mq.addListener) mq.addListener(onSys);
  }

  function cycleTheme() {
    const cur = getTheme();
    const idx = THEMES.findIndex(function (x) { return x.id === cur; });
    return applyTheme(THEMES[(idx + 1) % THEMES.length].id, false);
  }

  function openApkInspectorModal(ctx) {
    const box = document.createElement("div");
    box.className = "form-stack";
    box.innerHTML =
      '<p class="card-sub">100% offline in-browser inspector — extracts real APK icon, verifies ZIP signature, and computes SHA-256 without uploading.</p>' +
      '<input type="file" id="apkInspFile" accept=".apk,.zip,.jar,.deb" class="hidden" />' +
      '<button type="button" class="btn btn-primary btn-full" id="apkInspPick">' + RKIcons.get("package") + '<span>Select Local APK / File</span></button>' +
      '<div id="apkInspOut" class="form-stack hidden"></div>';

    RKUI.openModal({ title: "Offline APK Inspector", content: box });
    const fin = box.querySelector("#apkInspFile"), out = box.querySelector("#apkInspOut");
    box.querySelector("#apkInspPick").addEventListener("click", function () { fin.click(); });
    fin.addEventListener("change", async function (ev) {
      const f = ev.target.files && ev.target.files[0];
      ev.target.value = "";
      if (!f) return;
      out.classList.remove("hidden");
      out.innerHTML = '<div class="card-sub">Inspecting ' + RKUI.escapeHtml(f.name) + '...</div>';
      const head = new Uint8Array(await f.slice(0, 4).arrayBuffer());
      const isZip = head[0] === 0x50 && head[1] === 0x4B;
      const isDeb = head[0] === 0x21 && head[1] === 0x3C && head[2] === 0x61 && head[3] === 0x72;
      const sha = await RKUI.computeSha256(f);
      const ico = (/\.apk$/i.test(f.name) && RKMedia.extractApkIcon) ? await RKMedia.extractApkIcon(f) : "";
      const sigTxt = isZip ? "Valid APK/ZIP Archive (PK)" : (isDeb ? "Valid Debian Package (ar)" : "Binary / Custom File");
      out.innerHTML =
        '<div class="icon-preview-row"><div class="icon-preview-box">' + (ico ? '<img src="' + RKUI.escapeHtml(ico) + '" alt="Icon" />' : RKIcons.generateAppLogo(f.name, "APKs")) + '</div>' +
          '<div style="min-width:0;flex:1;"><strong>' + RKUI.escapeHtml(f.name) + '</strong><div class="card-sub">' + RKUI.escapeHtml(RKUI.formatBytes(f.size) + " • " + sigTxt) + '</div></div></div>' +
        '<div class="field"><label>SHA-256 Checksum</label><pre class="code-box">' + RKUI.escapeHtml(sha || "Unavailable") + '</pre></div>' +
        '<div class="card-actions">' +
          '<button type="button" class="btn btn-secondary btn-grow" id="inspCpSha">' + RKIcons.get("copy") + '<span>Copy SHA-256</span></button>' +
          (ico ? '<button type="button" class="btn btn-secondary" id="inspDlIco">' + RKIcons.get("download") + '<span>Save Icon</span></button>' : '') +
        '</div>' +
        '<button type="button" class="btn btn-ok btn-full" id="inspPubBtn">' + RKIcons.get("upload") + '<span>Open Publish Studio</span></button>';
      out.querySelector("#inspCpSha").addEventListener("click", function () { RKUI.copyText(sha, "SHA-256 copied"); });
      const dlIco = out.querySelector("#inspDlIco");
      if (dlIco) dlIco.addEventListener("click", function () { const a = document.createElement("a"); a.href = ico; a.download = f.name.replace(/\.[^.]+$/, "") + "_icon.png"; a.click(); });
      out.querySelector("#inspPubBtn").addEventListener("click", function () { RKUI.closeModal(); RKStudioPanel.openPublishPage(ctx, { name: f.name.replace(/\.[^.]+$/, ""), size: RKUI.formatBytes(f.size), sha256: sha, iconUrl: ico }, false); });
    });
  }

  function renderStudio(ctx) {
    const mount = document.getElementById("studioMount");
    if (!mount) return;
    const u = RKCloud.getUser(), isOwner = ctx.isOwnerActive();
    const myApps = u ? ctx.getAllApps().filter(function (a) { return a.source === "cloud" && a.authorUid === u.uid; }) : [];
    const pendingCnt = ctx.getPendingCount();
    const sum = window.RKPrimxPkgs ? RKPrimxPkgs.getSummary() : { total: 0, shards: ["apt-arm64"] };

    mount.innerHTML =
      '<div class="spot-card" id="stuHeroCard">' +
        '<div class="spot-top"><div class="spot-ico">' + RKIcons.primxOfficialLogo() + '</div>' +
          '<div style="min-width:0;flex:1;"><div class="spot-title">Creator Studio</div><div class="card-sub">' + (u ? ("Signed in as " + RKUI.escapeHtml(u.name)) : "Publish APKs, inspect binaries &amp; generate APT scripts") + '</div></div></div>' +
        '<div class="card-actions">' +
          '<button type="button" class="btn btn-ok btn-grow" id="stuPubBtn">' + RKIcons.get("upload") + '<span>Publish App / Tool</span></button>' +
          '<button type="button" class="btn btn-secondary" id="stuDevBtn">' + RKIcons.get("user") + '<span>' + (u ? "My Hub" : "Sign In") + '</span></button>' +
        '</div>' +
      '</div>' +
      '<div class="ps-sec-title"><span>Offline Developer Tools</span><span class="pill-badge ok">Zero Login</span></div>' +
      '<div class="bento-2">' +
        '<button type="button" class="bento-tile" id="stuApkInsp"><span class="bento-ico">' + RKIcons.get("package") + '</span><strong>APK Inspector</strong><span>Extract icon &amp; SHA-256</span></button>' +
        '<button type="button" class="bento-tile" id="stuIconLab"><span class="bento-ico">' + RKIcons.get("image") + '</span><strong>Vector Icon Lab</strong><span>Crop, SVG &amp; Vector XML</span></button>' +
        '<button type="button" class="bento-tile" id="stuAptGen"><span class="bento-ico">' + RKIcons.get("terminal") + '</span><strong>APT Script Gen</strong><span>' + sum.shards.length + ' shard(s) • ' + sum.total + ' pkgs</span></button>' +
        '<button type="button" class="bento-tile" id="stuApiChk"><span class="bento-ico">' + RKIcons.get("sync") + '</span><strong>API &amp; Termux CLI</strong><span>Master API &amp; rk-upload</span></button>' +
      '</div>' +
      (myApps.length
        ? '<div class="ps-sec-title"><span>My Published Tools (' + myApps.length + ')</span><button type="button" class="fd-ghost-btn" id="stuMyAll">Manage</button></div><div class="fd-list">' +
          myApps.slice(0, 4).map(function (a) {
            return '<article class="fd-row" data-stu-ed="' + RKUI.escapeHtml(a.id) + '"><div class="fd-app-ico">' + ctx.iconHtml(a) + '</div><div class="fd-row-body"><div class="fd-row-title">' + RKUI.escapeHtml(a.name) + '</div><div class="fd-row-meta">' + RKUI.escapeHtml([a.version, a.status, (a.downloads || 0) + " installs"].filter(Boolean).join(" • ")) + '</div></div><span class="fd-mini-ico">' + RKIcons.get("edit") + '</span></article>';
          }).join("") + '</div>'
        : '') +
      (isOwner
        ? '<div class="ps-sec-title"><span>Owner Control Center</span><span class="pill-badge orange">Owner Active</span></div>' +
          '<div class="bento-2">' +
            '<button type="button" class="bento-tile" id="ownModBtn"><span class="bento-ico">' + RKIcons.get("shield") + '</span><strong>Moderation Queue</strong><span>' + pendingCnt + ' pending item(s)</span></button>' +
            '<button type="button" class="bento-tile" id="ownMngBtn"><span class="bento-ico">' + RKIcons.get("apps") + '</span><strong>Manage Catalog</strong><span>Edit or pin any app</span></button>' +
            '<button type="button" class="bento-tile" id="ownImpBtn"><span class="bento-ico">' + RKIcons.get("repo") + '</span><strong>Import GitHub</strong><span>Scan owner releases</span></button>' +
            '<button type="button" class="bento-tile" id="ownLckBtn"><span class="bento-ico">' + RKIcons.get("lock") + '</span><strong>Lock Owner Mode</strong><span>Return to public view</span></button>' +
          '</div>'
        : '');

    mount.querySelector("#stuPubBtn").addEventListener("click", function () { RKStudioPanel.openPublishPage(ctx, null, false); });
    mount.querySelector("#stuDevBtn").addEventListener("click", function () { if (RKCloud.getUser()) RKStudioPanel.openDeveloperHub(ctx); else RKStudioPanel.openAuthModal(ctx); });
    mount.querySelector("#stuApkInsp").addEventListener("click", function () { openApkInspectorModal(ctx); });
    mount.querySelector("#stuIconLab").addEventListener("click", function () {
      RKMedia.openIconStudio({ title: "Vector Icon Lab", onApply: function (url) { RKUI.copyText(url, "Icon Data URL copied!"); } });
    });
    mount.querySelector("#stuAptGen").addEventListener("click", function () {
      const cmd = window.RKPrimxPkgs ? RKPrimxPkgs.buildAptSetupCmd() : RKExplore.PRIMX_APT_CMD;
      RKUI.copyText(cmd, "Multi-shard APT setup copied!");
    });
    mount.querySelector("#stuApiChk").addEventListener("click", function () { ctx.openApiModal(); });
    const myAll = mount.querySelector("#stuMyAll");
    if (myAll) myAll.addEventListener("click", function () { RKStudioPanel.openDeveloperHub(ctx); });
    mount.querySelectorAll("[data-stu-ed]").forEach(function (el) {
      el.addEventListener("click", function () {
        const app = myApps.find(function (x) { return x.id === el.getAttribute("data-stu-ed"); });
        if (app) RKStudioPanel.openPublishPage(ctx, app, false);
      });
    });
    if (isOwner) {
      mount.querySelector("#ownModBtn").addEventListener("click", function () { ctx.openModeration(); });
      mount.querySelector("#ownMngBtn").addEventListener("click", function () { ctx.openManage(); });
      mount.querySelector("#ownImpBtn").addEventListener("click", function () { ctx.openImportGh(); });
      mount.querySelector("#ownLckBtn").addEventListener("click", function () { ctx.lockOwner(); });
    }
  }

  function renderLibrarySaved(ctx) {
    const wrap = document.getElementById("libSavedWrap");
    if (!wrap) return;
    const savedIds = ctx.getSavedIds();
    const savedApps = ctx.getAllApps().filter(function (a) { return savedIds.has(a.id); });
    const cart = window.RKPrimxPkgs ? RKPrimxPkgs.getCart() : [];
    const pinned = RKExplore.getChannels().filter(function (c) { return !c.official; });

    const sections = [];
    if (cart.length) {
      sections.push(
        '<div class="sub-card"><div class="dl-head"><strong>APT Bundle Cart (' + cart.length + ' pkgs)</strong>' +
          '<button type="button" class="btn btn-danger btn-sm" id="libClrCart">Clear</button></div>' +
          '<pre class="code-box">' + RKUI.escapeHtml(RKPrimxPkgs.cartCommand()) + '</pre>' +
          '<button type="button" class="btn btn-primary btn-sm" id="libCpCart">' + RKIcons.get("terminal") + '<span>Copy Install Command</span></button></div>'
      );
    }

    sections.push('<div class="ps-sec-title"><span>Saved Apps (' + savedApps.length + ')</span></div>' + (
      savedApps.length
        ? '<div class="fd-list">' + savedApps.map(function (a) {
            return '<article class="fd-row" data-ls-app="' + RKUI.escapeHtml(a.id) + '"><div class="fd-app-ico">' + ctx.iconHtml(a) + '</div><div class="fd-row-body"><div class="fd-row-title">' + RKUI.escapeHtml(a.name) + '</div><div class="fd-row-meta">' + RKUI.escapeHtml([a.version, a.size, a.category].filter(Boolean).join(" • ")) + '</div></div><div class="fd-row-act"><button type="button" class="fd-get-btn" data-ls-dl="' + RKUI.escapeHtml(a.id) + '">' + RKIcons.get("download") + '<span>Install</span></button><button type="button" class="fd-mini-ico danger" data-ls-rm="' + RKUI.escapeHtml(a.id) + '">' + RKIcons.get("trash") + '</button></div></article>';
          }).join("") + '</div>'
        : '<div class="empty-box">No saved apps yet. Tap the Star icon on any app page to bookmark it here.</div>'
    ));

    if (pinned.length) {
      sections.push('<div class="ps-sec-title"><span>Pinned GitHub Repos (' + pinned.length + ')</span></div><div class="fd-list">' + pinned.map(function (c, i) {
        return '<article class="fd-row" data-ls-ch="' + i + '"><div class="fd-app-ico">' + RKExplore.channelIconHtml(c) + '</div><div class="fd-row-body"><div class="fd-row-title">' + RKUI.escapeHtml(c.name) + '</div><div class="fd-row-meta mono">' + RKUI.escapeHtml(c.slug) + '</div></div><button type="button" class="fd-mini-ico" data-ls-ch="' + i + '">' + RKIcons.get("external") + '</button></article>';
      }).join("") + '</div>');
    }

    wrap.innerHTML = sections.join("");
    const cpC = wrap.querySelector("#libCpCart"), clC = wrap.querySelector("#libClrCart");
    if (cpC) cpC.addEventListener("click", function () { RKUI.copyText(RKPrimxPkgs.cartCommand(), "APT command copied"); });
    if (clC) clC.addEventListener("click", function () { RKPrimxPkgs.clearCart(); renderLibrarySaved(ctx); });
    wrap.querySelectorAll("[data-ls-app]").forEach(function (el) { el.addEventListener("click", function () { const a = savedApps.find(function (x) { return x.id === el.getAttribute("data-ls-app"); }); if (a) ctx.openApp(a); }); });
    wrap.querySelectorAll("[data-ls-dl]").forEach(function (b) { b.addEventListener("click", function (e) { e.stopPropagation(); const a = savedApps.find(function (x) { return x.id === b.getAttribute("data-ls-dl"); }); if (a) ctx.startDownload({ name: a.name, version: a.version, url: a.downloadUrl, type: a.fileType || "APK", sizeText: a.size, cloudId: a.cloudId, githubRepo: a.githubRepo }); }); });
    wrap.querySelectorAll("[data-ls-rm]").forEach(function (b) { b.addEventListener("click", function (e) { e.stopPropagation(); ctx.toggleSaved(b.getAttribute("data-ls-rm")); renderLibrarySaved(ctx); }); });
    wrap.querySelectorAll("[data-ls-ch]").forEach(function (el) { el.addEventListener("click", function () { const c = pinned[Number(el.getAttribute("data-ls-ch"))]; if (c) RKExplore.openRepoModal(c); }); });
  }

  function renderLibrarySettings(ctx) {
    const wrap = document.getElementById("libSettingsWrap");
    if (!wrap) return;
    const cur = getTheme(), u = RKCloud.getUser(), isOwner = ctx.isOwnerActive();
    wrap.innerHTML =
      '<div class="sub-card"><strong>Appearance Theme</strong><div class="theme-grid">' +
        THEMES.map(function (t) {
          return '<button type="button" class="theme-card' + (t.id === cur ? ' active' : '') + '" data-set-th="' + t.id + '"><span class="theme-swatch" style="background:linear-gradient(135deg,' + t.bg + ' 50%,' + t.accent + ' 50%);"></span><span>' + t.label + '</span></button>';
        }).join("") + '</div></div>' +
      '<div class="sub-card"><div class="dl-head"><div><strong>Developer Account</strong><div class="card-sub">' + (u ? RKUI.escapeHtml(u.name + " • " + u.email) : "Not signed in (free browsing enabled)") + '</div></div>' +
        '<button type="button" class="btn btn-primary btn-sm" id="setAccBtn">' + (u ? "Open Hub" : "Sign In") + '</button></div></div>' +
      '<div class="sub-card"><strong>Data &amp; Offline Cache</strong><div class="card-sub">RK-Studio 2.0 (v38) • ' + (navigator.onLine === false ? "Offline (Cached)" : "Online") + ' • Fast Cache-First Engine.</div>' +
        '<div class="card-actions"><button type="button" class="btn btn-secondary btn-grow" id="setSyncBtn">' + RKIcons.get("sync") + '<span>Refresh All Catalogs</span></button>' +
        '<button type="button" class="btn btn-secondary" id="setResetSw">Clear Cache</button></div></div>' +
      '';

    wrap.querySelectorAll("[data-set-th]").forEach(function (b) {
      b.addEventListener("click", function () { applyTheme(b.getAttribute("data-set-th"), false); ctx.syncThemeBtn(); renderLibrarySettings(ctx); });
    });
    wrap.querySelector("#setAccBtn").addEventListener("click", function () { if (RKCloud.getUser()) RKStudioPanel.openDeveloperHub(ctx); else RKStudioPanel.openAuthModal(ctx); });
    wrap.querySelector("#setSyncBtn").addEventListener("click", function () { RKUI.toast("Refreshing catalogs...", "ok"); ctx.refreshAll(); });
    wrap.querySelector("#setResetSw").addEventListener("click", async function () {
      try { if (window.caches) { const ks = await caches.keys(); await Promise.all(ks.map(function (k) { return caches.delete(k); })); } } catch (e) {}
      localStorage.removeItem("rk_primx_pkgs_v1");
      RKUI.toast("Cache cleared — reloading...", "ok");
      setTimeout(function () { location.reload(); }, 600);
    });
    
  }

  return {
    getTheme: getTheme,
    applyTheme: applyTheme,
    cycleTheme: cycleTheme,
    renderStudio: renderStudio,
    renderLibrarySaved: renderLibrarySaved,
    renderLibrarySettings: renderLibrarySettings
  };
})();
