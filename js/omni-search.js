window.RKOmniSearch = (function () {
  "use strict";

  let ctx = null, activeQuery = "";
  function panelEl() { return document.getElementById("omniSearchPanel"); }
  function mainEl() { return document.querySelector("main.rk-main"); }

  function close() {
    activeQuery = "";
    const p = panelEl(), m = mainEl();
    if (p) { p.classList.add("hidden"); p.innerHTML = ""; }
    if (m) m.classList.remove("omni-open");
  }

  function query(raw) {
    const q = String(raw || "").trim();
    activeQuery = q;
    const p = panelEl(), m = mainEl();
    if (!p || !m) return;
    if (!q) { close(); return; }

    m.classList.add("omni-open");
    p.classList.remove("hidden");
    const low = q.toLowerCase();

    const apps = (ctx && ctx.getApps ? ctx.getApps() : []).filter(function (a) {
      return a.status === "approved" && [a.name, a.category, a.fileType, a.description, a.authorName, a.githubRepo].join(" ").toLowerCase().indexOf(low) !== -1;
    }).slice(0, 6);
    const pkgs = window.RKPrimxPkgs && RKPrimxPkgs.searchLocal ? RKPrimxPkgs.searchLocal(low, 6) : [];
    const mavens = window.RKMaven ? RKMaven.getPackages().filter(function (x) {
      return [x.name, x.group, x.artifact, x.category, x.description].join(" ").toLowerCase().indexOf(low) !== -1;
    }).slice(0, 5) : [];
    const repos = window.RKExplore ? RKExplore.getChannels().filter(function (c) {
      return [c.name, c.slug, c.category, c.description].join(" ").toLowerCase().indexOf(low) !== -1;
    }).slice(0, 4) : [];

    const parts = [];
    if (apps.length) {
      parts.push('<div class="omni-sec-head"><span>Apps &amp; Games (' + apps.length + ')</span></div><div class="fd-list">' + apps.map(function (a, i) {
        return '<article class="fd-row" data-om-app="' + i + '"><div class="fd-app-ico">' + ctx.iconHtml(a) + '</div><div class="fd-row-body"><div class="fd-row-title">' + RKUI.escapeHtml(a.name) + '</div><div class="fd-row-meta">' + RKUI.escapeHtml([a.category, a.version, a.size].filter(Boolean).join(" • ")) + '</div></div><div class="fd-row-act"><button type="button" class="fd-get-btn" data-om-adl="' + i + '">' + RKIcons.get("download") + '<span>Get</span></button></div></article>';
      }).join("") + '</div>');
    }
    if (pkgs.length) {
      parts.push('<div class="omni-sec-head"><span>PrimX Native APT</span><button type="button" class="fd-ghost-btn" id="omAllPx">See All</button></div><div class="fd-list">' + pkgs.map(function (pk, i) {
        return '<article class="fd-row" data-om-px="' + i + '"><div class="fd-app-ico">' + RKIcons.generateAppLogo(pk.n, pk.c === "Compilers" ? "Compilers" : "Termux") + '</div><div class="fd-row-body"><div class="fd-row-title">' + RKUI.escapeHtml(pk.n) + '</div><div class="fd-row-meta mono">' + RKUI.escapeHtml([pk.v, RKUI.formatBytes(pk.s || 0), pk.c].filter(Boolean).join(" • ")) + '</div></div><div class="fd-row-act"><button type="button" class="fd-get-btn" data-om-pdl="' + i + '">' + RKIcons.get("download") + '<span>.DEB</span></button></div></article>';
      }).join("") + '</div>');
    }
    if (mavens.length) {
      parts.push('<div class="omni-sec-head"><span>Maven Libraries</span></div><div class="fd-list">' + mavens.map(function (mv, i) {
        return '<article class="fd-row" data-om-mv="' + i + '"><div class="fd-app-ico">' + RKIcons.generateAppLogo(mv.name || mv.artifact, mv.category) + '</div><div class="fd-row-body"><div class="fd-row-title">' + RKUI.escapeHtml(mv.name || mv.artifact) + '</div><div class="fd-row-meta mono">' + RKUI.escapeHtml(mv.group + ":" + mv.artifact + ":" + mv.version) + '</div></div></article>';
      }).join("") + '</div>');
    }
    if (repos.length) {
      parts.push('<div class="omni-sec-head"><span>Open World Repos</span></div><div class="fd-list">' + repos.map(function (ch, i) {
        return '<article class="fd-row" data-om-ch="' + i + '"><div class="fd-app-ico">' + RKExplore.channelIconHtml(ch) + '</div><div class="fd-row-body"><div class="fd-row-title">' + RKUI.escapeHtml(ch.name) + '</div><div class="fd-row-meta mono">' + RKUI.escapeHtml(ch.slug) + '</div></div></article>';
      }).join("") + '</div>');
    }
    if (!parts.length) parts.push('<div class="empty-box">No local match for "' + RKUI.escapeHtml(q) + '". Search live below.</div>');

    parts.push('<div class="form-stack"><button type="button" class="btn btn-primary btn-full" id="omGhLive">' + RKIcons.get("globe") + '<span>Search "' + RKUI.escapeHtml(q) + '" Live on GitHub</span></button>' + (q.indexOf(":") !== -1 ? '<button type="button" class="btn btn-secondary btn-full" id="omMvnGo">' + RKIcons.get("layers") + '<span>Resolve Maven Coordinate</span></button>' : '') + '</div>');
    p.innerHTML = parts.join("");

    p.querySelectorAll("[data-om-app]").forEach(function (el) { el.addEventListener("click", function () { ctx.openApp(apps[Number(el.getAttribute("data-om-app"))]); }); });
    p.querySelectorAll("[data-om-adl]").forEach(function (b) { b.addEventListener("click", function (e) { e.stopPropagation(); const a = apps[Number(b.getAttribute("data-om-adl"))]; ctx.startDownload({ name: a.name, version: a.version, url: a.downloadUrl, type: a.fileType || "APK", sizeText: a.size, cloudId: a.cloudId, githubRepo: a.githubRepo }); }); });
    p.querySelectorAll("[data-om-px]").forEach(function (el) { el.addEventListener("click", function () { RKPrimxPkgs.openPackageModal(pkgs[Number(el.getAttribute("data-om-px"))]); }); });
    p.querySelectorAll("[data-om-pdl]").forEach(function (b) { b.addEventListener("click", function (e) { e.stopPropagation(); RKPrimxPkgs.download(pkgs[Number(b.getAttribute("data-om-pdl"))]); }); });
    p.querySelectorAll("[data-om-mv]").forEach(function (el) { el.addEventListener("click", function () { RKMaven.openPackageModal(mavens[Number(el.getAttribute("data-om-mv"))]); }); });
    p.querySelectorAll("[data-om-ch]").forEach(function (el) { el.addEventListener("click", function () { RKExplore.openRepoModal(repos[Number(el.getAttribute("data-om-ch"))]); }); });

    const allPx = p.querySelector("#omAllPx");
    if (allPx) allPx.addEventListener("click", function () { close(); ctx.switchTab("packages"); ctx.setPkgMode("apt"); RKPrimxPkgs.setSearch(q); });
    const ghBtn = p.querySelector("#omGhLive");
    if (ghBtn) ghBtn.addEventListener("click", function () { close(); ctx.switchTab("openworld"); RKExplore.search(q); });
    const mvBtn = p.querySelector("#omMvnGo");
    if (mvBtn) mvBtn.addEventListener("click", function () {
      close(); ctx.switchTab("packages"); ctx.setPkgMode("maven");
      const box = document.getElementById("mvnResolverBox"), inp = document.getElementById("mvnCoordInput"), btn = document.getElementById("mvnSearchBtn");
      if (box) box.classList.remove("hidden"); if (inp) inp.value = q; if (btn) btn.click();
    });
  }

  return { wire: function (c) { ctx = c; }, query: query, close: close, isOpen: function () { return Boolean(activeQuery); } };
})();
