const CACHE_NAME = "rk-hub-v42";
const SHELL_ASSETS = [
  "./",
  "./index.html",
  "./manifest.json",
  "./assets/rk-logo.svg",
  "./assets/rk-logo.svg?v=42",
  "./css/rk2.css?v=42",
  "./js/firebase-config.js?v=42",
  "./js/icons.js?v=42",
  "./js/ui.js?v=42",
  "./js/media-tools.js?v=42",
  "./js/downloader.js?v=42",
  "./js/cloud-engine.js?v=42",
  "./js/github-engine.js?v=42",
  "./js/gh-explore.js?v=42",
  "./js/maven.js?v=42",
  "./js/studio-panel.js?v=42",
  "./js/primx-pkgs.js?v=42",
  "./js/omni-search.js?v=42",
  "./js/hub-views.js?v=42",
  "./js/store.js?v=42",
  "./data/catalog.json",
  "./data/maven-catalog.json"
];

self.addEventListener("install", (ev) => {
  ev.waitUntil(
    caches.open(CACHE_NAME).then((c) => Promise.allSettled(SHELL_ASSETS.map((u) => c.add(u)))).catch(() => {})
  );
  self.skipWaiting();
});

self.addEventListener("activate", (ev) => {
  ev.waitUntil(
    caches.keys().then((keys) => Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k))))
  );
  self.clients.claim();
});

function fetchWithTimeout(req, ms) {
  return new Promise((resolve, reject) => {
    const t = setTimeout(() => reject(new Error("timeout")), ms);
    fetch(req).then((r) => { clearTimeout(t); resolve(r); }, (e) => { clearTimeout(t); reject(e); });
  });
}

self.addEventListener("fetch", (ev) => {
  const req = ev.request;
  if (req.method !== "GET") return;
  const url = new URL(req.url);
  if (url.origin !== self.location.origin) return;

  // Data JSON: quick network (3.5s) then instant cache fallback
  if (url.pathname.indexOf("/data/") !== -1 && url.pathname.endsWith(".json")) {
    const cleanKey = new Request(url.origin + url.pathname);
    ev.respondWith(
      fetchWithTimeout(req, 3500).then((res) => {
        if (res && res.status === 200) {
          const copy = res.clone();
          caches.open(CACHE_NAME).then((c) => c.put(cleanKey, copy)).catch(() => {});
        }
        return res;
      }).catch(() => caches.match(cleanKey, { ignoreSearch: true }))
    );
    return;
  }

  // HTML navigation: fast 2.5s network with instant cache fallback
  if (req.mode === "navigate" || url.pathname.endsWith("/") || url.pathname.endsWith("/index.html")) {
    ev.respondWith(
      fetchWithTimeout(req, 2500).then((res) => {
        if (res && res.status === 200) {
          const copy = res.clone();
          caches.open(CACHE_NAME).then((c) => c.put(req, copy)).catch(() => {});
        }
        return res;
      }).catch(() => caches.match(req, { ignoreSearch: true }).then((m) => m || caches.match("./index.html")))
    );
    return;
  }

  // Versioned Shell Assets (CSS/JS/SVG): Instant Cache-First + silent revalidate
  ev.respondWith(
    caches.match(req).then((hit) => {
      if (hit) return hit;
      return fetch(req).then((res) => {
        if (res && res.status === 200) {
          const copy = res.clone();
          caches.open(CACHE_NAME).then((c) => c.put(req, copy)).catch(() => {});
        }
        return res;
      }).catch(() => caches.match(url.origin + url.pathname, { ignoreSearch: true }));
    })
  );
});
