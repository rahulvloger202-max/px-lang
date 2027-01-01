window.RKDownloader = (function () {
  "use strict";

  const HIST_KEY = "rk_dl_hist_v3";
  const active = new Map();
  let history = loadHistory();
  let unreadCount = 0;

  function loadHistory() {
    try {
      const raw = localStorage.getItem(HIST_KEY);
      const list = raw ? JSON.parse(raw) : [];
      return Array.isArray(list) ? list : [];
    } catch (e) {
      return [];
    }
  }

  function saveHistory() {
    try { localStorage.setItem(HIST_KEY, JSON.stringify(history.slice(0, 40))); } catch (e) {}
  }

  function guessFilename(item) {
    const cleanUrl = String(item.url || "").split("?")[0];
    const last = cleanUrl.split("/").pop() || "";
    if (last && last.indexOf(".") > 0) return decodeURIComponent(last);
    const base = String(item.name || "file").replace(/[^a-zA-Z0-9._-]+/g, "_");
    const ext = String(item.type || "bin").toLowerCase().replace(/[^a-z0-9]/g, "");
    return base + (ext ? "." + ext : "");
  }

  function triggerBlobSave(blob, filename) {
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = filename;
    a.style.display = "none";
    document.body.appendChild(a);
    a.click();
    setTimeout(function () {
      a.remove();
      URL.revokeObjectURL(url);
    }, 3000);
  }

  function triggerSilentNativeDownload(url, filename) {
    const a = document.createElement("a");
    a.href = url;
    a.download = filename || "";
    a.rel = "noopener noreferrer";
    a.style.display = "none";
    document.body.appendChild(a);
    a.click();
    setTimeout(function () { a.remove(); }, 1500);
  }

  function canStreamDirectly(url) {
    try {
      const u = new URL(url, location.href);
      if (u.origin === location.origin) return true;
      if (u.hostname === "raw.githubusercontent.com") return true;
      return false;
    } catch (e) {
      return false;
    }
  }

  function isDownloadsTabOpen() {
    const panel = document.getElementById("panel-library");
    const pane = document.getElementById("libDownloadsPane");
    return Boolean(panel && panel.classList.contains("active") && pane && !pane.classList.contains("hidden"));
  }

  function updateBadge() {
    const total = active.size + unreadCount;
    const dot = document.getElementById("headerDlDot");
    if (dot) {
      dot.textContent = total > 99 ? "99+" : String(total);
      dot.classList.toggle("hidden", total <= 0);
    }
  }

  function formatSec(ms) {
    const s = Math.max(0, Math.floor(ms / 1000));
    const m = Math.floor(s / 60);
    const r = s % 60;
    return (m > 0 ? m + "m " : "") + (r < 10 && m > 0 ? "0" : "") + r + "s";
  }

  function pushHistory(job, status, note) {
    history.unshift({
      id: job.id,
      name: job.name,
      version: job.version,
      type: job.type,
      url: job.url,
      filename: job.filename,
      sizeText: job.sizeText,
      status: status,
      note: note,
      time: new Date().toISOString()
    });
    saveHistory();
    if (!isDownloadsTabOpen()) unreadCount += 1;
  }

  function finishJob(id, status, note) {
    const job = active.get(id);
    if (!job) return;
    if (job.timer) clearInterval(job.timer);
    active.delete(id);
    pushHistory(job, status, note);
    render();
    updateBadge();
  }

  function cancelJob(id) {
    const job = active.get(id);
    if (!job) return;
    if (job.timer) clearInterval(job.timer);
    if (job.controller) {
      try { job.controller.abort(); } catch (e) {}
    }
    active.delete(id);
    pushHistory(job, "Cancelled", "Stopped by user");
    render();
    updateBadge();
    RKUI.toast("Download cancelled", "warn");
  }

  function render() {
    const activeWrap = document.getElementById("dlActiveWrap");
    const histWrap = document.getElementById("dlHistoryWrap");
    if (!activeWrap || !histWrap) return;

    const actList = Array.from(active.values());
    if (!actList.length) {
      activeWrap.innerHTML = "";
    } else {
      activeWrap.innerHTML = actList.map(function (j) {
        const pctText = j.indet ? (formatSec(Date.now() - j.startedAt)) : (j.pct + "%");
        const fillStyle = j.indet ? "" : (' style="width:' + j.pct + '%"');
        return (
          '<article class="dl-card active">' +
            '<div class="dl-head">' +
              '<div style="min-width:0;flex:1;">' +
                '<div class="badge-row" style="margin-top:0;margin-bottom:4px;">' +
                  '<span class="pill-badge cobalt">' + RKUI.escapeHtml(j.indet ? "ACTIVE" : "DOWNLOADING") + "</span>" +
                  '<span class="pill-badge ok">' + RKUI.escapeHtml(j.type) + "</span>" +
                "</div>" +
                '<div class="dl-title">' + RKUI.escapeHtml(j.name + (j.version ? (" " + j.version) : "")) + "</div>" +
              "</div>" +
              '<div class="fd-row-act">' +
                (j.indet ? '<button type="button" class="btn btn-secondary btn-sm" data-dl-done="' + RKUI.escapeHtml(j.id) + '">Done</button>' : "") +
                '<button type="button" class="btn btn-danger btn-sm" data-dl-cancel="' + RKUI.escapeHtml(j.id) + '">Cancel</button>' +
              "</div>" +
            "</div>" +
            '<div class="dl-prog-track"><div class="dl-prog-fill' + (j.indet ? " indet" : "") + '"' + fillStyle + "></div></div>" +
            '<div class="dl-meta"><span>' + RKUI.escapeHtml(j.statusText) + "</span><span>" + RKUI.escapeHtml(pctText) + "</span></div>" +
          "</article>"
        );
      }).join("");

      activeWrap.querySelectorAll("[data-dl-cancel]").forEach(function (b) {
        b.addEventListener("click", function () { cancelJob(b.getAttribute("data-dl-cancel")); });
      });
      activeWrap.querySelectorAll("[data-dl-done]").forEach(function (b) {
        b.addEventListener("click", function () {
          finishJob(b.getAttribute("data-dl-done"), "Saved", "Completed in browser downloader");
          RKUI.toast("Marked complete", "ok");
        });
      });
    }

    if (!history.length && !actList.length) {
      histWrap.innerHTML = '<div class="empty-box">No downloads yet.</div>';
      return;
    }

    histWrap.innerHTML = history.map(function (h, idx) {
      const badgeCls = h.status === "Cancelled" ? "orange" : "ok";
      return (
        '<article class="dl-card">' +
          '<div class="dl-head">' +
            '<div style="min-width:0;flex:1;">' +
              '<div class="badge-row" style="margin-top:0;margin-bottom:4px;">' +
                '<span class="pill-badge ' + badgeCls + '">' + RKUI.escapeHtml(h.status) + "</span>" +
                '<span class="pill-badge">' + RKUI.escapeHtml(h.type || "FILE") + "</span>" +
              "</div>" +
              '<div class="dl-title">' + RKUI.escapeHtml(h.name + (h.version ? (" " + h.version) : "")) + "</div>" +
              '<div class="card-sub">' + RKUI.escapeHtml(h.note + " • " + RKUI.formatDate(h.time)) + "</div>" +
            "</div>" +
            '<div class="fd-row-act">' +
              '<button type="button" class="btn btn-primary btn-sm" data-hist-re="' + idx + '">' + RKIcons.get("download") + "<span>Again</span></button>" +
              '<button type="button" class="fd-mini-ico" data-hist-curl="' + idx + '" title="Copy cURL">' + RKIcons.get("terminal") + "</button>" +
            "</div>" +
          "</div>" +
        "</article>"
      );
    }).join("");

    histWrap.querySelectorAll("[data-hist-re]").forEach(function (b) {
      b.addEventListener("click", function () {
        const h = history[Number(b.getAttribute("data-hist-re"))];
        if (h) start({ name: h.name, version: h.version, url: h.url, type: h.type, sizeText: h.sizeText });
      });
    });
    histWrap.querySelectorAll("[data-hist-curl]").forEach(function (b) {
      b.addEventListener("click", function () {
        const h = history[Number(b.getAttribute("data-hist-curl"))];
        if (h) RKUI.copyText('curl -fSL -o "' + h.filename + '" "' + h.url + '"', "cURL copied");
      });
    });
  }

  function startNativeTracked(job) {
    job.indet = true;
    job.statusText = "Downloading in browser (" + (job.sizeText || job.filename) + ")";
    triggerSilentNativeDownload(job.url, job.filename);
    render();
    updateBadge();

    job.timer = setInterval(function () {
      if (!active.has(job.id)) return;
      const elapsed = Date.now() - job.startedAt;
      if (elapsed >= 25000) {
        finishJob(job.id, "Saved", "Transferred via browser (" + (job.sizeText || job.filename) + ")");
        return;
      }
      render();
    }, 1000);
  }

  async function startStreamed(job) {
    job.controller = new AbortController();
    job.indet = false;
    job.pct = 0;
    job.statusText = "Connecting...";
    render();
    updateBadge();

    try {
      const res = await fetch(job.url, { signal: job.controller.signal, mode: "cors" });
      if (!res.ok) throw new Error("HTTP " + res.status);
      const total = Number(res.headers.get("content-length") || 0);
      if (total > 15 * 1024 * 1024) {
        try { job.controller.abort(); } catch (e) {}
        startNativeTracked(job);
        return;
      }
      if (!res.body || !res.body.getReader) {
        const blob = await res.blob();
        triggerBlobSave(blob, job.filename);
        finishJob(job.id, "Saved", RKUI.formatBytes(blob.size) + " saved");
        RKUI.toast("Downloaded " + job.name, "ok");
        return;
      }

      const reader = res.body.getReader();
      const chunks = [];
      let loaded = 0;
      let lastPaint = 0;

      while (true) {
        const step = await reader.read();
        if (step.done) break;
        chunks.push(step.value);
        loaded += step.value.byteLength;
        const now = Date.now();
        if (now - lastPaint > 160) {
          lastPaint = now;
          const secs = Math.max(0.2, (now - job.startedAt) / 1000);
          const speed = RKUI.formatBytes(loaded / secs) + "/s";
          if (total > 0) {
            job.indet = false;
            job.pct = Math.min(99, Math.round((loaded / total) * 100));
            job.statusText = RKUI.formatBytes(loaded) + " / " + RKUI.formatBytes(total) + " • " + speed;
          } else {
            job.indet = true;
            job.statusText = RKUI.formatBytes(loaded) + " • " + speed;
          }
          render();
        }
      }

      const blob = new Blob(chunks);
      job.pct = 100;
      triggerBlobSave(blob, job.filename);
      finishJob(job.id, "Saved", RKUI.formatBytes(blob.size) + " saved");
      RKUI.toast("Saved " + job.name, "ok");
    } catch (err) {
      if (err && err.name === "AbortError") return;
      startNativeTracked(job);
    }
  }

  function start(item) {
    const url = String((item && item.url) || "").trim();
    if (!url) { RKUI.toast("Missing download URL", "danger"); return; }
    const job = {
      id: "dl-" + Date.now() + "-" + Math.random().toString(36).slice(2, 6),
      name: String(item.name || "Download"),
      version: String(item.version || ""),
      type: String(item.type || "FILE").toUpperCase(),
      url: url,
      filename: guessFilename(item),
      sizeText: String(item.sizeText || ""),
      startedAt: Date.now(),
      pct: 0,
      indet: true,
      statusText: "Starting...",
      controller: null,
      timer: null
    };

    active.set(job.id, job);
    updateBadge();
    render();
    RKUI.toast("Downloading " + job.name + " — check Downloads", "ok");

    if (canStreamDirectly(url)) {
      startStreamed(job);
    } else {
      startNativeTracked(job);
    }
  }

  function markSeen() {
    unreadCount = 0;
    updateBadge();
    render();
  }

  function wire() {
    const clr = document.getElementById("dlClearHistBtn");
    if (clr) {
      clr.addEventListener("click", function () {
        history = [];
        unreadCount = 0;
        saveHistory();
        updateBadge();
        render();
        RKUI.toast("History cleared", "warn");
      });
    }
    updateBadge();
    render();
  }

  return { wire: wire, start: start, markSeen: markSeen, render: render };
})();