window.RKUI = (function () {
  "use strict";

  const THEME_KEY = "rk_hub_theme_v1";

  function escapeHtml(str) {
    return String(str == null ? "" : str)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  function safeUrl(url) {
    const raw = String(url || "").trim();
    return /^https?:\/\//i.test(raw) ? raw : "";
  }

  function safeIconSrc(url) {
    const raw = String(url || "").trim();
    if (raw === "builtin:primx") return raw;
    if (/^https?:\/\//i.test(raw)) return raw;
    if (/^data:image\/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+$/i.test(raw)) return raw;
    return "";
  }

  function formatBytes(bytes) {
    const n = Number(bytes || 0);
    if (!n) return "Unknown";
    if (n < 1024) return n + " B";
    if (n < 1024 * 1024) return (n / 1024).toFixed(1) + " KB";
    return (n / (1024 * 1024)).toFixed(2) + " MB";
  }

  function formatDate(val) {
    if (!val) return "Recent";
    const d = new Date(val);
    if (isNaN(d.getTime())) return String(val);
    return d.toLocaleDateString(undefined, { day: "numeric", month: "short", year: "numeric" });
  }

  function toast(message, type) {
    const root = document.getElementById("toastRoot");
    if (!root) return;
    const item = document.createElement("div");
    item.className = "toast" + (type ? " " + type : "");
    item.textContent = String(message || "");
    root.appendChild(item);
    setTimeout(function () { item.remove(); }, 3000);
  }

  function copyText(text, label) {
    const str = String(text || "");
    if (!str) return;
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(str).then(function () {
        toast(label || "Copied to clipboard", "ok");
      }).catch(function () {
        fallbackCopy(str, label);
      });
    } else {
      fallbackCopy(str, label);
    }
  }

  function fallbackCopy(str, label) {
    const ta = document.createElement("textarea");
    ta.value = str;
    ta.setAttribute("readonly", "");
    ta.style.position = "fixed";
    ta.style.left = "-9999px";
    document.body.appendChild(ta);
    ta.select();
    let ok = false;
    try { ok = document.execCommand("copy"); } catch (e) {}
    document.body.removeChild(ta);
    toast(ok ? (label || "Copied") : "Copy manually", ok ? "ok" : "warn");
  }

  function closeModal() {
    const root = document.getElementById("modalRoot");
    if (root) root.innerHTML = "";
  }

  function openModal(options) {
    const root = document.getElementById("modalRoot");
    if (!root) return null;
    root.innerHTML = "";

    const backdrop = document.createElement("div");
    backdrop.className = "modal-backdrop";

    const card = document.createElement("div");
    card.className = "modal-card" + (options && options.small ? " small" : "");

    const head = document.createElement("div");
    head.className = "modal-head";

    const title = document.createElement("h3");
    title.textContent = (options && options.title) || "RK Studio Hub";

    const closeBtn = document.createElement("button");
    closeBtn.type = "button";
    closeBtn.className = "icon-btn";
    closeBtn.setAttribute("aria-label", "Close");
    closeBtn.innerHTML = RKIcons.get("close");
    closeBtn.addEventListener("click", closeModal);

    head.appendChild(title);
    head.appendChild(closeBtn);

    const body = document.createElement("div");
    body.className = "modal-body";
    if (options && typeof options.content === "string") {
      body.innerHTML = options.content;
    } else if (options && options.content instanceof Node) {
      body.appendChild(options.content);
    }

    card.appendChild(head);
    card.appendChild(body);
    backdrop.appendChild(card);

    backdrop.addEventListener("click", function (ev) {
      if (ev.target === backdrop) closeModal();
    });

    root.appendChild(backdrop);
    return card;
  }

  function confirmDialog(title, message, confirmText, dangerMode) {
    return new Promise(function (resolve) {
      const wrap = document.createElement("div");
      wrap.className = "form-stack";
      wrap.innerHTML =
        '<p style="color:var(--muted);font-weight:600;">' + escapeHtml(message) + "</p>" +
        '<div class="form-grid-2">' +
          '<button type="button" class="btn btn-secondary" id="cfmNo">Cancel</button>' +
          '<button type="button" class="btn ' + (dangerMode ? "btn-danger" : "btn-primary") + '" id="cfmYes">' + escapeHtml(confirmText || "Confirm") + "</button>" +
        "</div>";
      openModal({ title: title || "Confirm", content: wrap, small: true });
      wrap.querySelector("#cfmNo").addEventListener("click", function () { closeModal(); resolve(false); });
      wrap.querySelector("#cfmYes").addEventListener("click", function () { closeModal(); resolve(true); });
    });
  }

  async function computeSha256(file) {
    try {
      if (!window.crypto || !crypto.subtle) return "";
      const buf = await file.arrayBuffer();
      const digest = await crypto.subtle.digest("SHA-256", buf);
      return Array.from(new Uint8Array(digest)).map(function (b) {
        return b.toString(16).padStart(2, "0");
      }).join("");
    } catch (e) {
      return "";
    }
  }

  function compressIconFile(file) {
    return new Promise(function (resolve, reject) {
      if (!file || !/^image\//i.test(file.type || "")) {
        reject(new Error("Valid PNG/JPG/WebP image chuno."));
        return;
      }
      const reader = new FileReader();
      reader.onload = function () {
        const img = new Image();
        img.onload = function () {
          const canvas = document.createElement("canvas");
          canvas.width = 128;
          canvas.height = 128;
          const ctx = canvas.getContext("2d");
          const s = Math.min(img.width, img.height);
          ctx.drawImage(img, (img.width - s) / 2, (img.height - s) / 2, s, s, 0, 0, 128, 128);
          let out = canvas.toDataURL("image/webp", 0.85);
          if (!/^data:image\/webp/i.test(out)) out = canvas.toDataURL("image/png");
          resolve(out);
        };
        img.onerror = function () { reject(new Error("Icon load nahi ho paya.")); };
        img.src = reader.result;
      };
      reader.onerror = function () { reject(new Error("File read fail hui.")); };
      reader.readAsDataURL(file);
    });
  }

  function initTheme() {
    const saved = localStorage.getItem(THEME_KEY) || "dark";
    document.documentElement.setAttribute("data-theme", saved);
    return saved;
  }

  function toggleTheme() {
    const cur = document.documentElement.getAttribute("data-theme") || "dark";
    const next = cur === "dark" ? "light" : "dark";
    document.documentElement.setAttribute("data-theme", next);
    localStorage.setItem(THEME_KEY, next);
    toast(next === "dark" ? "Obsidian Dark Theme" : "Light Theme", "ok");
    return next;
  }

  document.addEventListener("keydown", function (ev) {
    if (ev.key === "Escape") closeModal();
  });

  return {
    escapeHtml: escapeHtml,
    safeUrl: safeUrl,
    safeIconSrc: safeIconSrc,
    formatBytes: formatBytes,
    formatDate: formatDate,
    toast: toast,
    copyText: copyText,
    openModal: openModal,
    closeModal: closeModal,
    confirmDialog: confirmDialog,
    computeSha256: computeSha256,
    compressIconFile: compressIconFile,
    initTheme: initTheme,
    toggleTheme: toggleTheme
  };
})();