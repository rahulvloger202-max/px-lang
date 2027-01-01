window.RKMaven = (function () {
  "use strict";

  const CACHE_KEY = "rk_maven_cache_v2";
  const REPOS = {
    central: { label: "Maven Central", base: "https://repo1.maven.org/maven2" },
    google: { label: "Google Maven", base: "https://dl.google.com/dl/android/maven2" },
    jitpack: { label: "JitPack", base: "https://jitpack.io" }
  };

  const CORE_PACKAGES = [
    { id: "ecj-compiler", name: "Eclipse ECJ Compiler", group: "org.eclipse.jdt", artifact: "ecj", version: "3.39.0", repo: "central", packaging: "jar", category: "Compilers", description: "Standalone Java compiler JAR for on-device Android IDE builds.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "android-r8", name: "Android D8 / R8 Compiler", group: "com.android.tools", artifact: "r8", version: "8.7.18", repo: "google", packaging: "jar", category: "Compilers", description: "Official Android DEX bytecode compiler (D8) and shrinker (R8).", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "android-apksig", name: "Android ApkSig", group: "com.android.tools.build", artifact: "apksig", version: "8.7.3", repo: "google", packaging: "jar", category: "Compilers", description: "Official APK v1/v2/v3/v4 signing and verification library.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "ow2-asm", name: "OW2 ASM Bytecode", group: "org.ow2.asm", artifact: "asm", version: "9.7.1", repo: "central", packaging: "jar", category: "Compilers", description: "Fast Java bytecode analysis and class-file generation library.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "proguard-base", name: "ProGuard Optimizer", group: "com.guardsquare", artifact: "proguard-base", version: "7.6.1", repo: "central", packaging: "jar", category: "Compilers", description: "Java class file shrinker, optimizer, and obfuscator JAR.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "javaparser-core", name: "JavaParser AST", group: "com.github.javaparser", artifact: "javaparser-core", version: "3.26.2", repo: "central", packaging: "jar", category: "Compilers", description: "Java source code parser & AST analyzer for IDE autocomplete.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "antlr4-runtime", name: "ANTLR4 Parser Runtime", group: "org.antlr", artifact: "antlr4-runtime", version: "4.13.2", repo: "central", packaging: "jar", category: "Compilers", description: "Runtime library for custom programming languages & lexers.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "androidx-core", name: "AndroidX Core", group: "androidx.core", artifact: "core", version: "1.15.0", repo: "google", packaging: "aar", category: "AndroidX", description: "Backward-compatible Android core APIs and Jetpack utilities.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "androidx-appcompat", name: "AndroidX AppCompat", group: "androidx.appcompat", artifact: "appcompat", version: "1.7.0", repo: "google", packaging: "aar", category: "AndroidX", description: "AppCompatActivity, Toolbar, and Material theme compatibility.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "androidx-recyclerview", name: "AndroidX RecyclerView", group: "androidx.recyclerview", artifact: "recyclerview", version: "1.3.2", repo: "google", packaging: "aar", category: "AndroidX", description: "High-performance scrollable lists and grids for Android.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "androidx-constraintlayout", name: "ConstraintLayout", group: "androidx.constraintlayout", artifact: "constraintlayout", version: "2.2.0", repo: "google", packaging: "aar", category: "AndroidX", description: "Flat view hierarchy layout manager for responsive Android UIs.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "androidx-activity", name: "AndroidX Activity", group: "androidx.activity", artifact: "activity", version: "1.9.3", repo: "google", packaging: "aar", category: "AndroidX", description: "ComponentActivity, ActivityResultContracts, and edge-to-edge.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "androidx-fragment", name: "AndroidX Fragment", group: "androidx.fragment", artifact: "fragment", version: "1.8.5", repo: "google", packaging: "aar", category: "AndroidX", description: "Modular UI fragments and lifecycle management.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "androidx-webkit", name: "AndroidX WebKit", group: "androidx.webkit", artifact: "webkit", version: "1.12.1", repo: "google", packaging: "aar", category: "AndroidX", description: "Modern WebView APIs, dark mode, and local asset loaders.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "androidx-swipe", name: "SwipeRefreshLayout", group: "androidx.swiperefreshlayout", artifact: "swiperefreshlayout", version: "1.1.0", repo: "google", packaging: "aar", category: "AndroidX", description: "Pull-to-refresh gesture container for Android views.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "material-components", name: "Material Components", group: "com.google.android.material", artifact: "material", version: "1.12.0", repo: "google", packaging: "aar", category: "Kotlin", description: "Material Design 3 buttons, dialogs, sheets, and themes.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "kotlin-stdlib", name: "Kotlin Stdlib", group: "org.jetbrains.kotlin", artifact: "kotlin-stdlib", version: "2.1.0", repo: "central", packaging: "jar", category: "Kotlin", description: "Kotlin standard runtime library for JVM and Android.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "kotlinx-coroutines", name: "Kotlinx Coroutines", group: "org.jetbrains.kotlinx", artifact: "kotlinx-coroutines-android", version: "1.9.0", repo: "central", packaging: "jar", category: "Kotlin", description: "Async coroutines and Main dispatcher for Android.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "glide", name: "Glide Image Loader", group: "com.github.bumptech.glide", artifact: "glide", version: "4.16.0", repo: "central", packaging: "aar", category: "Kotlin", description: "Fast media decoding and image caching for Android.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "okhttp3", name: "OkHttp 3", group: "com.squareup.okhttp3", artifact: "okhttp", version: "4.12.0", repo: "central", packaging: "jar", category: "Networking", description: "Modern HTTP and HTTP/2 client for Android and Java.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "okio", name: "Okio I/O Library", group: "com.squareup.okio", artifact: "okio", version: "3.9.1", repo: "central", packaging: "jar", category: "Networking", description: "Fast ByteString and Buffer I/O engine powering OkHttp.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "retrofit2", name: "Retrofit 2", group: "com.squareup.retrofit2", artifact: "retrofit", version: "2.11.0", repo: "central", packaging: "jar", category: "Networking", description: "Type-safe REST API client built on top of OkHttp.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "retrofit-gson", name: "Retrofit Gson Converter", group: "com.squareup.retrofit2", artifact: "converter-gson", version: "2.11.0", repo: "central", packaging: "jar", category: "Networking", description: "Automatic Gson JSON serialization adapter for Retrofit.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "jsoup", name: "Jsoup HTML Parser", group: "org.jsoup", artifact: "jsoup", version: "1.18.3", repo: "central", packaging: "jar", category: "Utils", description: "Java HTML parser and CSS selector scraper library.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "google-gson", name: "Google Gson", group: "com.google.code.gson", artifact: "gson", version: "2.11.0", repo: "central", packaging: "jar", category: "Utils", description: "Lightweight Java JSON parser and serializer.", updatedAt: "2026-12-16T00:00:00Z" },
    { id: "org-json", name: "JSON-Java (org.json)", group: "org.json", artifact: "json", version: "20240303", repo: "central", packaging: "jar", category: "Utils", description: "Zero-dependency reference JSON parser for Java.", updatedAt: "2026-12-16T00:00:00Z" }
  ];

  const state = {
    packages: loadInitialPackages(),
    updatedAt: "",
    category: "All",
    search: "",
    selRepo: "central",
    selExt: "jar"
  };

  function loadInitialPackages() {
    try {
      const raw = localStorage.getItem(CACHE_KEY);
      if (raw) {
        const parsed = JSON.parse(raw);
        if (Array.isArray(parsed.packages) && parsed.packages.length >= CORE_PACKAGES.length) {
          return parsed.packages;
        }
      }
    } catch (e) {}
    return CORE_PACKAGES.slice();
  }

  function mergePackages(remoteList) {
    const map = new Map();
    CORE_PACKAGES.forEach(function (p) { map.set(p.group + ":" + p.artifact, Object.assign({}, p)); });
    (remoteList || []).forEach(function (p) {
      if (p && p.group && p.artifact) {
        const key = p.group + ":" + p.artifact;
        const prev = map.get(key) || {};
        map.set(key, Object.assign({}, prev, p));
      }
    });
    return Array.from(map.values());
  }

  function buildUrls(pkg, forcedExt) {
    const repoInfo = REPOS[pkg.repo] || REPOS.central;
    const gPath = String(pkg.group || "").trim().replace(/\./g, "/");
    const a = String(pkg.artifact || "").trim();
    const v = String(pkg.version || "").trim();
    const ext = forcedExt || pkg.packaging || "jar";
    const prefix = repoInfo.base + "/" + gPath + "/" + a + "/" + v + "/" + a + "-" + v;
    return {
      repoLabel: repoInfo.label,
      primaryExt: ext,
      primary: prefix + "." + ext,
      pom: prefix + ".pom",
      sources: prefix + "-sources.jar",
      gradle: 'implementation "' + pkg.group + ":" + a + ":" + v + '"',
      xml: "<dependency>\n  <groupId>" + pkg.group + "</groupId>\n  <artifactId>" + a + "</artifactId>\n  <version>" + v + "</version>\n</dependency>"
    };
  }

  async function syncRemote(onDone) {
    try {
      const res = await fetch("./data/maven-catalog.json?t=" + Date.now(), { cache: "no-store" });
      if (!res.ok) throw new Error("HTTP " + res.status);
      const data = await res.json();
      if (Array.isArray(data.packages) && data.packages.length) {
        state.packages = mergePackages(data.packages);
        state.updatedAt = data.updatedAt || "";
        try { localStorage.setItem(CACHE_KEY, JSON.stringify({ updatedAt: state.updatedAt, packages: state.packages })); } catch (e) {}
        render();
        if (typeof onDone === "function") onDone();
      }
    } catch (e) {}
    return state.packages;
  }

  function openPackageModal(pkg) {
    const u = buildUrls(pkg);
    const curlCmd = 'curl -fSL -O "' + u.primary + '"';
    const box = document.createElement("div");
    box.className = "form-stack";
    box.innerHTML =
      '<div class="badge-row">' +
        '<span class="pill-badge cobalt">' + RKUI.escapeHtml(pkg.version) + "</span>" +
        '<span class="pill-badge ok">' + RKUI.escapeHtml(u.repoLabel) + "</span>" +
        '<span class="pill-badge orange">.' + RKUI.escapeHtml(u.primaryExt) + "</span>" +
      "</div>" +
      '<p style="color:var(--muted);font-weight:600;">' + RKUI.escapeHtml(pkg.description || (pkg.group + ":" + pkg.artifact)) + "</p>" +
      '<div class="card-actions">' +
        '<button type="button" class="btn btn-primary btn-grow" id="mvnDlPri">' + RKIcons.get("download") + "<span>Download ." + RKUI.escapeHtml(u.primaryExt.toUpperCase()) + "</span></button>" +
        '<button type="button" class="btn btn-secondary" id="mvnDlPom"><span>.POM</span></button>' +
        '<button type="button" class="btn btn-secondary" id="mvnDlSrc"><span>Sources</span></button>' +
      "</div>" +
      '<div class="field"><label>Gradle Dependency</label><pre class="code-box">' + RKUI.escapeHtml(u.gradle) + '</pre><button type="button" class="btn btn-secondary btn-sm" id="cpMvnGradle">' + RKIcons.get("copy") + "<span>Copy Gradle</span></button></div>" +
      '<div class="field"><label>Termux Direct Download</label><pre class="code-box">' + RKUI.escapeHtml(curlCmd) + '</pre><button type="button" class="btn btn-secondary btn-sm" id="cpMvnCurl">' + RKIcons.get("terminal") + "<span>Copy Termux cURL</span></button></div>" +
      '<div class="field"><label>Maven XML</label><pre class="code-box">' + RKUI.escapeHtml(u.xml) + "</pre></div>";

    box.querySelector("#mvnDlPri").addEventListener("click", function () { RKDownloader.start({ name: pkg.name || pkg.artifact, version: pkg.version, url: u.primary, type: u.primaryExt.toUpperCase() }); });
    box.querySelector("#mvnDlPom").addEventListener("click", function () { RKDownloader.start({ name: (pkg.name || pkg.artifact) + " POM", version: pkg.version, url: u.pom, type: "POM" }); });
    box.querySelector("#mvnDlSrc").addEventListener("click", function () { RKDownloader.start({ name: (pkg.name || pkg.artifact) + " Sources", version: pkg.version, url: u.sources, type: "JAR" }); });
    box.querySelector("#cpMvnGradle").addEventListener("click", function () { RKUI.copyText(u.gradle, "Gradle copied"); });
    box.querySelector("#cpMvnCurl").addEventListener("click", function () { RKUI.copyText(curlCmd, "Termux cURL copied"); });
    RKUI.openModal({ title: pkg.name || pkg.artifact, content: box });
  }

  function render() {
    const grid = document.getElementById("mavenGrid");
    if (!grid) return;
    const q = state.search.trim().toLowerCase();
    const list = state.packages.filter(function (p) {
      const catOk = state.category === "All" || String(p.category || "").toLowerCase() === state.category.toLowerCase();
      const hay = [p.name, p.group, p.artifact, p.version, p.category, p.description].join(" ").toLowerCase();
      return catOk && (!q || hay.indexOf(q) !== -1);
    });

    if (!list.length) {
      grid.innerHTML = '<div class="empty-box">No matching Maven package. Use Direct Maven Downloader above for any group:artifact:version.</div>';
      return;
    }

    grid.innerHTML = list.map(function (p) {
      const ext = String(p.packaging || "jar").toUpperCase();
      return (
        '<article class="fd-row" data-mvn-det="' + RKUI.escapeHtml(p.id) + '">' +
          '<div class="fd-app-ico">' + RKIcons.generateAppLogo(p.name || p.artifact, p.category) + "</div>" +
          '<div class="fd-row-body">' +
            '<div class="fd-row-title">' + RKUI.escapeHtml(p.name || p.artifact) + "</div>" +
            '<div class="fd-row-desc mono">' + RKUI.escapeHtml(p.group + ":" + p.artifact) + "</div>" +
            '<div class="fd-row-meta">' + RKUI.escapeHtml(p.version) + " • ." + RKUI.escapeHtml(ext.toLowerCase()) + " • " + RKUI.escapeHtml(p.category || "Maven") + "</div>" +
          "</div>" +
          '<div class="fd-row-act">' +
            '<button type="button" class="fd-get-btn" data-mvn-dl="' + RKUI.escapeHtml(p.id) + '">' + RKIcons.get("download") + "<span>Get</span></button>" +
          "</div>" +
        "</article>"
      );
    }).join("");

    grid.querySelectorAll("[data-mvn-det]").forEach(function (row) {
      row.addEventListener("click", function () {
        const pkg = state.packages.find(function (x) { return x.id === row.getAttribute("data-mvn-det"); });
        if (pkg) openPackageModal(pkg);
      });
    });
    grid.querySelectorAll("[data-mvn-dl]").forEach(function (b) {
      b.addEventListener("click", function (ev) {
        ev.stopPropagation();
        const pkg = state.packages.find(function (x) { return x.id === b.getAttribute("data-mvn-dl"); });
        if (!pkg) return;
        const u = buildUrls(pkg);
        RKDownloader.start({ name: pkg.name || pkg.artifact, version: pkg.version, url: u.primary, type: u.primaryExt.toUpperCase() });
      });
    });
  }

  async function resolveInput() {
    const raw = (document.getElementById("mvnCoordInput").value || "").trim();
    const out = document.getElementById("mvnResolverResult");
    if (!raw) { RKUI.toast("Enter groupId:artifactId or library name", "warn"); return; }

    out.classList.remove("hidden");
    const parts = raw.split(":").map(function (s) { return s.trim(); }).filter(Boolean);
    if (parts.length >= 3) {
      const pkg = { name: parts[1], group: parts[0], artifact: parts[1], version: parts[2], repo: state.selRepo, packaging: state.selExt };
      const u = buildUrls(pkg, state.selExt);
      out.innerHTML =
        '<div class="badge-row"><span class="pill-badge ok">Direct Link Ready</span><span class="pill-badge cobalt">' + RKUI.escapeHtml(parts[0] + ":" + parts[1] + ":" + parts[2]) + "</span></div>" +
        '<pre class="code-box">' + RKUI.escapeHtml(u.primary) + "</pre>" +
        '<div class="card-actions">' +
          '<button type="button" class="btn btn-primary" id="resDlPri">' + RKIcons.get("download") + "<span>Download ." + RKUI.escapeHtml(state.selExt.toUpperCase()) + "</span></button>" +
          '<button type="button" class="btn btn-secondary" id="resDlPom">.POM</button>' +
          '<button type="button" class="btn btn-secondary" id="resCpGrad">Gradle</button>' +
        "</div>";
      out.querySelector("#resDlPri").addEventListener("click", function () { RKDownloader.start({ name: pkg.artifact, version: pkg.version, url: u.primary, type: state.selExt.toUpperCase() }); });
      out.querySelector("#resDlPom").addEventListener("click", function () { RKDownloader.start({ name: pkg.artifact + " POM", version: pkg.version, url: u.pom, type: "POM" }); });
      out.querySelector("#resCpGrad").addEventListener("click", function () { RKUI.copyText(u.gradle, "Gradle copied"); });
      return;
    }

    out.innerHTML = '<div class="card-sub">Searching Maven Central...</div>';
    try {
      const q = parts.length === 2 ? ('g:"' + parts[0] + '" AND a:"' + parts[1] + '"') : raw;
      const res = await fetch("https://search.maven.org/solrsearch/select?q=" + encodeURIComponent(q) + "&rows=6&wt=json");
      if (!res.ok) throw new Error("HTTP " + res.status);
      const data = await res.json();
      const docs = (data.response && data.response.docs) || [];
      if (!docs.length) {
        out.innerHTML = '<div class="card-sub">No match on Maven Central. For Google/JitPack, enter full <code>group:artifact:version</code>.</div>';
        return;
      }
      const mapped = docs.map(function (d) {
        const rawP = String(d.p || state.selExt || "jar").toLowerCase();
        const normP = (rawP === "aar" || rawP === "pom" || rawP === "jar") ? rawP : "jar";
        const pkg = { group: d.g, artifact: d.a, version: d.latestVersion || d.v, repo: "central", packaging: normP };
        return { pkg: pkg, u: buildUrls(pkg) };
      });
      out.innerHTML = mapped.map(function (m, i) {
        return (
          '<div class="update-row">' +
            '<div style="min-width:0;flex:1;"><strong class="mono">' + RKUI.escapeHtml(m.pkg.group + ":" + m.pkg.artifact) + '</strong><div class="card-sub">Latest: ' + RKUI.escapeHtml(m.pkg.version) + " • ." + RKUI.escapeHtml(m.pkg.packaging) + "</div></div>" +
            '<div class="card-actions">' +
              '<button type="button" class="btn btn-primary btn-sm" data-res-dl="' + i + '">Download</button>' +
              '<button type="button" class="btn btn-secondary btn-sm" data-res-g="' + i + '">Gradle</button>' +
            "</div>" +
          "</div>"
        );
      }).join("");
      out.querySelectorAll("[data-res-dl]").forEach(function (b) {
        b.addEventListener("click", function () {
          const m = mapped[Number(b.getAttribute("data-res-dl"))];
          RKDownloader.start({ name: m.pkg.artifact, version: m.pkg.version, url: m.u.primary, type: m.pkg.packaging.toUpperCase() });
        });
      });
      out.querySelectorAll("[data-res-g]").forEach(function (b) {
        b.addEventListener("click", function () { RKUI.copyText(mapped[Number(b.getAttribute("data-res-g"))].u.gradle, "Gradle copied"); });
      });
    } catch (err) {
      out.innerHTML = '<div class="card-sub">Slow network or CORS blocked search. Enter full <code>group:artifact:version</code> to build instant CDN links.</div>';
    }
  }

  function wire() {
    document.querySelectorAll("#mvnCatStrip .fd-chip").forEach(function (btn) {
      btn.addEventListener("click", function () {
        document.querySelectorAll("#mvnCatStrip .fd-chip").forEach(function (c) { c.classList.remove("active"); });
        btn.classList.add("active");
        state.category = btn.getAttribute("data-mcat") || "All";
        render();
      });
    });
    document.querySelectorAll("#mvnRepoPick .pick-chip").forEach(function (btn) {
      btn.addEventListener("click", function () {
        document.querySelectorAll("#mvnRepoPick .pick-chip").forEach(function (c) { c.classList.remove("active"); });
        btn.classList.add("active");
        state.selRepo = btn.getAttribute("data-val") || "central";
      });
    });
    document.querySelectorAll("#mvnExtPick .pick-chip").forEach(function (btn) {
      btn.addEventListener("click", function () {
        document.querySelectorAll("#mvnExtPick .pick-chip").forEach(function (c) { c.classList.remove("active"); });
        btn.classList.add("active");
        state.selExt = btn.getAttribute("data-val") || "jar";
      });
    });
    const toggleBtn = document.getElementById("mvnCoordToggleBtn");
    const resBox = document.getElementById("mvnResolverBox");
    if (toggleBtn && resBox) {
      toggleBtn.addEventListener("click", function () {
        const hidden = resBox.classList.toggle("hidden");
        if (!hidden && document.getElementById("mvnCoordInput")) document.getElementById("mvnCoordInput").focus();
      });
    }
    const searchBtn = document.getElementById("mvnSearchBtn");
    const coordIn = document.getElementById("mvnCoordInput");
    if (searchBtn) searchBtn.addEventListener("click", resolveInput);
    if (coordIn) coordIn.addEventListener("keydown", function (ev) { if (ev.key === "Enter") { ev.preventDefault(); resolveInput(); } });
    render();
  }

  return {
    wire: wire,
    syncRemote: syncRemote,
    render: render,
    buildUrls: buildUrls,
    openPackageModal: openPackageModal,
    setSearch: function (q) { state.search = String(q || ""); render(); },
    getPackages: function () { return state.packages.slice(); },
    getUpdatedAt: function () { return state.updatedAt; }
  };
})();