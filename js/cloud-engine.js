window.RKCloud = (function () {
  "use strict";

  const CFG = window.RK_CONFIG || {};
  const FB = CFG.firebase || {};
  const API_KEY = String(FB.apiKey || "").trim();
  const PROJECT_ID = String(FB.projectId || "").trim();
  const MASTER_API = String(CFG.masterApi || "https://rk-studio-api.onrender.com").replace(/\/+$/, "");
  const FS_DOCS = "https://firestore.googleapis.com/v1/projects/" + encodeURIComponent(PROJECT_ID) + "/databases/(default)/documents";
  const ADMIN_EMAILS = (Array.isArray(CFG.adminEmails) && CFG.adminEmails.length
    ? CFG.adminEmails
    : [CFG.adminEmail || "r45774092@gmail.com"])
    .map(function (e) { return String(e || "").toLowerCase().trim(); })
    .filter(Boolean);

  const MAX_CLOUD_BYTES = 2 * 1024 * 1024 * 1024;
  const SESSION_KEY = "rk_cloud_rest_session_v1";
  const STARS_KEY = "rk_stars_v2";
  const AVATAR_KEY = "rk_user_avatar_v1";

  let userAvatarCache = {};
  try { userAvatarCache = JSON.parse(localStorage.getItem(AVATAR_KEY) || "{}"); } catch (e) {}

  let ready = false;
  let session = null;
  let currentUser = null;
  let listeners = [];
  let googleSdkPromise = null;

  function isAdminEmail(email) {
    return Boolean(email && ADMIN_EMAILS.indexOf(String(email).toLowerCase().trim()) !== -1);
  }

  function mapSessionUser(s) {
    if (!s || !s.uid) return null;
    return {
      uid: String(s.uid),
      email: String(s.email || ""),
      name: String(s.name || (s.email ? s.email.split("@")[0] : "Developer")),
      emailVerified: Boolean(s.emailVerified),
      avatarUrl: String(userAvatarCache[s.uid] || s.photoUrl || ""),
      isGoogleOnly: Boolean(s.isGoogleOnly),
      isAdmin: isAdminEmail(s.email)
    };
  }

  function saveSession(s) {
    session = s;
    currentUser = mapSessionUser(s);
    try {
      if (s) localStorage.setItem(SESSION_KEY, JSON.stringify(s));
      else localStorage.removeItem(SESSION_KEY);
    } catch (e) {}
    notify();
  }

  function loadSavedSession() {
    try {
      const raw = localStorage.getItem(SESSION_KEY);
      if (!raw) return null;
      const parsed = JSON.parse(raw);
      return (parsed && parsed.uid && parsed.refreshToken) ? parsed : null;
    } catch (e) {
      return null;
    }
  }

  function notify() {
    listeners.forEach(function (fn) {
      try { fn(currentUser); } catch (e) {}
    });
  }

  function friendlyError(code, fallback) {
    const c = String(code || "").toUpperCase();
    if (c.indexOf("INVALID_LOGIN_CREDENTIALS") !== -1 || c.indexOf("INVALID_PASSWORD") !== -1 || c.indexOf("EMAIL_NOT_FOUND") !== -1) {
      return "Email ya password galat hai (nayi ID ke liye Create Account tab chuno).";
    }
    if (c.indexOf("EMAIL_EXISTS") !== -1) return "Yeh email pehle se registered hai — Sign In karo.";
    if (c.indexOf("WEAK_PASSWORD") !== -1) return "Password kam se kam 6 characters ka rakho.";
    if (c.indexOf("INVALID_EMAIL") !== -1) return "Sahi email address daalo.";
    if (c.indexOf("TOO_MANY_ATTEMPTS") !== -1) return "Bahut zyada tries ho gaye — 2 minute baad try karo.";
    if (c.indexOf("OPERATION_NOT_ALLOWED") !== -1) return "Firebase Console mein Email/Password Sign-in enable nahi hai.";
    if (c.indexOf("USER_DISABLED") !== -1) return "Yeh account disabled hai.";
    if (c.indexOf("PERMISSION_DENIED") !== -1) return "Permission denied — dubara Sign In karke try karo.";
    return fallback || code || "Request failed";
  }

  async function fetchJson(url, opts, timeoutMs) {
    const ctrl = typeof AbortController !== "undefined" ? new AbortController() : null;
    const ms = timeoutMs || 30000;
    const timer = ctrl ? setTimeout(function () { ctrl.abort(); }, ms) : null;
    try {
      const initObj = Object.assign({ cache: "no-store" }, opts || {});
      if (ctrl) initObj.signal = ctrl.signal;
      const res = await fetch(url, initObj);
      const text = await res.text();
      let data = {};
      try { data = text ? JSON.parse(text) : {}; } catch (e) { data = { raw: text }; }
      if (!res.ok) {
        const errObj = data && data.error;
        const msg = typeof errObj === "string"
          ? errObj
          : ((errObj && errObj.message) || ("HTTP " + res.status));
        throw new Error(friendlyError(msg, msg));
      }
      return data;
    } catch (err) {
      if (err && err.name === "AbortError") {
        throw new Error("Network slow ya timeout ho gaya — dubara try karo.");
      }
      throw err;
    } finally {
      if (timer) clearTimeout(timer);
    }
  }

  async function authPost(endpoint, payload) {
    if (!API_KEY) throw new Error("Firebase API key missing in firebase-config.js");
    return fetchJson(
      "https://identitytoolkit.googleapis.com/v1/" + endpoint + "?key=" + encodeURIComponent(API_KEY),
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload || {})
      },
      25000
    );
  }

  async function getIdToken(forceRefresh) {
    if (!session || !session.refreshToken) return "";
    if (!forceRefresh && session.idToken && Date.now() < (session.expiresAt || 0) - 60000) {
      return session.idToken;
    }
    try {
      const body = "grant_type=refresh_token&refresh_token=" + encodeURIComponent(session.refreshToken);
      const j = await fetchJson(
        "https://securetoken.googleapis.com/v1/token?key=" + encodeURIComponent(API_KEY),
        {
          method: "POST",
          headers: { "Content-Type": "application/x-www-form-urlencoded" },
          body: body
        },
        25000
      );
      session.idToken = j.id_token || session.idToken;
      session.refreshToken = j.refresh_token || session.refreshToken;
      session.expiresAt = Date.now() + Number(j.expires_in || 3600) * 1000;
      saveSession(session);
      return session.idToken;
    } catch (e) {
      return session.idToken || "";
    }
  }

  async function lookupProfile(idToken) {
    try {
      const j = await authPost("accounts:lookup", { idToken: idToken });
      const u = j && Array.isArray(j.users) ? j.users[0] : null;
      if (u && session && session.uid === u.localId) {
        session.emailVerified = Boolean(u.emailVerified);
        if (u.displayName) session.name = u.displayName;
        if (u.photoUrl) session.photoUrl = u.photoUrl;
        const pIds = (u.providerUserInfo || []).map(function (p) { return p.providerId; });
        session.isGoogleOnly = pIds.indexOf("google.com") !== -1 && pIds.indexOf("password") === -1;
        saveSession(session);
      }
    } catch (e) {}
  }

  function toFsVal(v) {
    if (v === null || v === undefined) return { nullValue: null };
    if (typeof v === "boolean") return { booleanValue: v };
    if (typeof v === "number") {
      if (!isFinite(v)) return { integerValue: "0" };
      return Number.isInteger(v) ? { integerValue: String(v) } : { doubleValue: v };
    }
    if (typeof v === "string") return { stringValue: v };
    if (Array.isArray(v)) return { arrayValue: { values: v.map(toFsVal) } };
    if (typeof v === "object") return { mapValue: { fields: toFsFields(v) } };
    return { stringValue: String(v) };
  }

  function toFsFields(obj) {
    const out = {};
    Object.keys(obj || {}).forEach(function (k) {
      if (obj[k] !== undefined) out[k] = toFsVal(obj[k]);
    });
    return out;
  }

  function fromFsVal(v) {
    if (!v || typeof v !== "object") return null;
    if ("stringValue" in v) return String(v.stringValue);
    if ("booleanValue" in v) return Boolean(v.booleanValue);
    if ("integerValue" in v) return Number(v.integerValue);
    if ("doubleValue" in v) return Number(v.doubleValue);
    if ("timestampValue" in v) return v.timestampValue;
    if ("nullValue" in v) return null;
    if ("arrayValue" in v) {
      return Array.isArray(v.arrayValue && v.arrayValue.values)
        ? v.arrayValue.values.map(fromFsVal)
        : [];
    }
    if ("mapValue" in v) return fromFsFields(v.mapValue && v.mapValue.fields);
    return null;
  }

  function fromFsFields(fields) {
    const out = {};
    Object.keys(fields || {}).forEach(function (k) {
      out[k] = fromFsVal(fields[k]);
    });
    return out;
  }

  function docIdFromName(name) {
    return String(name || "").split("/").pop() || "";
  }

  async function fsReq(path, method, body, needAuth) {
    const hdrs = {};
    if (body !== undefined && body !== null) hdrs["Content-Type"] = "application/json";
    if (needAuth || session) {
      const tok = await getIdToken();
      if (tok) hdrs.Authorization = "Bearer " + tok;
      else if (needAuth) throw new Error("Sign in first.");
    }
    return fetchJson(FS_DOCS + path, {
      method: method || "GET",
      headers: hdrs,
      body: (body !== undefined && body !== null) ? JSON.stringify(body) : undefined
    }, 25000);
  }

  async function fsGetDoc(col, id) {
    try {
      const d = await fsReq("/" + col + "/" + encodeURIComponent(id), "GET", null, false);
      return d && d.fields ? Object.assign({ id: docIdFromName(d.name) }, fromFsFields(d.fields)) : null;
    } catch (e) {
      return null;
    }
  }

  async function fsSetDoc(col, id, data, merge) {
    let path = "/" + col + "/" + encodeURIComponent(id);
    if (merge) {
      const mask = Object.keys(data || {}).map(function (k) {
        return "updateMask.fieldPaths=" + encodeURIComponent(k);
      }).join("&");
      if (mask) path += "?" + mask;
    }
    return fsReq(path, "PATCH", { fields: toFsFields(data) }, true);
  }

  async function fsAddDoc(col, data) {
    const d = await fsReq("/" + col, "POST", { fields: toFsFields(data) }, true);
    return docIdFromName(d && d.name);
  }

  async function fsDeleteDoc(col, id) {
    return fsReq("/" + col + "/" + encodeURIComponent(id), "DELETE", null, true);
  }

  async function fsQuery(structuredQuery, needAuth) {
    const rows = await fsReq(":runQuery", "POST", { structuredQuery: structuredQuery }, Boolean(needAuth));
    const out = [];
    (Array.isArray(rows) ? rows : []).forEach(function (r) {
      if (r && r.document) {
        out.push({ id: docIdFromName(r.document.name), data: fromFsFields(r.document.fields) });
      }
    });
    return out;
  }

  async function fsIncrement(col, id, field, delta) {
    const docPath = "projects/" + PROJECT_ID + "/databases/(default)/documents/" + col + "/" + encodeURIComponent(id);
    await fsReq(":commit", "POST", {
      writes: [{
        transform: {
          document: docPath,
          fieldTransforms: [{ fieldPath: field, increment: { integerValue: String(delta) } }]
        }
      }]
    }, false);
  }

  async function hydrateUserProfile(uid) {
    if (!uid) return;
    const d = await fsGetDoc("users", uid);
    if (d && typeof d.avatarUrl === "string") {
      userAvatarCache[uid] = d.avatarUrl;
      try { localStorage.setItem(AVATAR_KEY, JSON.stringify(userAvatarCache)); } catch (e) {}
      if (currentUser && currentUser.uid === uid) {
        currentUser.avatarUrl = d.avatarUrl || (session && session.photoUrl) || "";
        notify();
      }
    }
  }

  function init() {
    if (!API_KEY || !PROJECT_ID) return false;
    if (!ready) {
      ready = true;
      const saved = loadSavedSession();
      if (saved) {
        session = saved;
        currentUser = mapSessionUser(saved);
        notify();
        getIdToken().then(function (tok) {
          if (tok) {
            lookupProfile(tok);
            hydrateUserProfile(saved.uid);
          }
        }).catch(function () {});
      }
    }
    return true;
  }

  function ensureSdk() {
    return Promise.resolve(init());
  }

  function isReady() {
    return ready || init();
  }

  function onAuthChange(fn) {
    if (typeof fn === "function") {
      listeners.push(fn);
      if (currentUser) setTimeout(function () { try { fn(currentUser); } catch (e) {} }, 0);
    }
  }

  function getUser() {
    return currentUser;
  }

  async function signIn(email, password) {
    init();
    const em = String(email || "").trim();
    const pw = String(password || "");
    if (!em || pw.length < 6) throw new Error("Sahi email aur kam se kam 6 character ka password daalo.");
    const j = await authPost("accounts:signInWithPassword", {
      email: em,
      password: pw,
      returnSecureToken: true
    });
    const s = {
      uid: j.localId,
      email: j.email || em,
      name: j.displayName || em.split("@")[0],
      emailVerified: false,
      photoUrl: j.profilePicture || "",
      isGoogleOnly: false,
      idToken: j.idToken,
      refreshToken: j.refreshToken,
      expiresAt: Date.now() + Number(j.expiresIn || 3600) * 1000
    };
    saveSession(s);
    lookupProfile(s.idToken);
    hydrateUserProfile(s.uid);
    return currentUser;
  }

  async function signUp(name, email, password) {
    init();
    const em = String(email || "").trim();
    const pw = String(password || "");
    const nm = String(name || "").trim();
    if (!em || pw.length < 6) throw new Error("Sahi email aur kam se kam 6 character ka password daalo.");
    const j = await authPost("accounts:signUp", {
      email: em,
      password: pw,
      returnSecureToken: true
    });
    if (nm) {
      authPost("accounts:update", {
        idToken: j.idToken,
        displayName: nm,
        returnSecureToken: false
      }).catch(function () {});
    }
    authPost("accounts:sendOobCode", {
      requestType: "VERIFY_EMAIL",
      idToken: j.idToken
    }).catch(function () {});
    const s = {
      uid: j.localId,
      email: j.email || em,
      name: nm || em.split("@")[0],
      emailVerified: false,
      photoUrl: "",
      isGoogleOnly: false,
      idToken: j.idToken,
      refreshToken: j.refreshToken,
      expiresAt: Date.now() + Number(j.expiresIn || 3600) * 1000
    };
    saveSession(s);
    return currentUser;
  }

  function loadScript(src) {
    return new Promise(function (resolve, reject) {
      const el = document.createElement("script");
      el.src = src;
      el.async = true;
      el.onload = function () { resolve(true); };
      el.onerror = function () { reject(new Error("Google SDK load nahi ho paya — Email/Password use karo.")); };
      document.head.appendChild(el);
    });
  }

  function ensureGoogleSdk() {
    if (typeof firebase !== "undefined" && firebase.auth) return Promise.resolve(true);
    if (googleSdkPromise) return googleSdkPromise;
    const base = "https://www.gstatic.com/firebasejs/10.12.2/";
    googleSdkPromise = loadScript(base + "firebase-app-compat.js")
      .then(function () { return loadScript(base + "firebase-auth-compat.js"); })
      .then(function () {
        if (!firebase.apps.length) firebase.initializeApp(FB);
        return true;
      })
      .catch(function (err) {
        googleSdkPromise = null;
        throw err;
      });
    return googleSdkPromise;
  }

  async function signInWithGoogle() {
    await ensureGoogleSdk();
    const fbAuth = firebase.auth();
    const provider = new firebase.auth.GoogleAuthProvider();
    const res = await fbAuth.signInWithPopup(provider);
    const u = res && res.user;
    if (!u) throw new Error("Google sign-in incomplete.");
    const tok = await u.getIdToken();
    const s = {
      uid: u.uid,
      email: u.email || "",
      name: u.displayName || (u.email ? u.email.split("@")[0] : "Developer"),
      emailVerified: Boolean(u.emailVerified),
      photoUrl: u.photoURL || "",
      isGoogleOnly: true,
      idToken: tok,
      refreshToken: u.refreshToken || "",
      expiresAt: Date.now() + 3500 * 1000
    };
    saveSession(s);
    hydrateUserProfile(s.uid);
    return currentUser;
  }

  async function sendPasswordReset(email) {
    const clean = String(email || "").trim();
    if (!clean) throw new Error("Enter your email address.");
    await authPost("accounts:sendOobCode", {
      requestType: "PASSWORD_RESET",
      email: clean
    });
  }

  async function updateDisplayName(newName) {
    if (!session) throw new Error("Sign in first.");
    const clean = String(newName || "").trim();
    if (!clean) throw new Error("Enter a valid name.");
    const tok = await getIdToken();
    await authPost("accounts:update", {
      idToken: tok,
      displayName: clean,
      returnSecureToken: false
    });
    session.name = clean;
    saveSession(session);
    return currentUser;
  }

  async function sendVerificationEmail() {
    if (!session) throw new Error("Sign in first.");
    const tok = await getIdToken();
    await authPost("accounts:sendOobCode", {
      requestType: "VERIFY_EMAIL",
      idToken: tok
    });
  }

  async function signOut() {
    saveSession(null);
    try {
      if (typeof firebase !== "undefined" && firebase.auth && firebase.apps && firebase.apps.length) {
        firebase.auth().signOut().catch(function () {});
      }
    } catch (e) {}
  }

  async function saveUserAvatar(avatarDataUrl) {
    if (!session || !currentUser) throw new Error("Sign in first.");
    const uid = currentUser.uid;
    const clean = String(avatarDataUrl || "").trim();
    userAvatarCache[uid] = clean;
    try { localStorage.setItem(AVATAR_KEY, JSON.stringify(userAvatarCache)); } catch (e) {}
    currentUser.avatarUrl = clean || session.photoUrl || "";
    notify();
    try {
      await fsSetDoc("users", uid, {
        avatarUrl: clean,
        name: currentUser.name,
        updatedAt: Date.now()
      }, true);
    } catch (e) {}
    return clean;
  }

  function normalizeCloudApp(docId, data) {
    const d = data || {};
    const ts = typeof d.updatedAt === "number" ? new Date(d.updatedAt).toISOString()
      : (typeof d.createdAt === "number" ? new Date(d.createdAt).toISOString() : String(d.updatedAt || ""));
    return {
      id: "cloud-" + docId,
      cloudId: docId,
      source: "cloud",
      name: String(d.name || "Untitled"),
      version: String(d.version || "v1.0"),
      category: String(d.category || "Tools"),
      fileType: String(d.fileType || "APK").toUpperCase(),
      size: String(d.size || ""),
      featured: Boolean(d.featured),
      isOfficial: Boolean(d.isOfficial),
      status: String(d.status || "approved"),
      iconUrl: String(d.iconUrl || ""),
      screenshots: Array.isArray(d.screenshots) ? d.screenshots : [],
      sha256: String(d.sha256 || ""),
      downloadUrl: String(d.downloadUrl || ""),
      githubRepo: String(d.githubRepo || ""),
      description: String(d.description || ""),
      changelog: String(d.changelog || ""),
      authorUid: String(d.authorUid || ""),
      authorName: String(d.authorName || "Developer"),
      track: String(d.track || "production"),
      rejectReason: String(d.rejectReason || ""),
      downloads: Number(d.downloads || 0),
      stars: Number(d.stars || 0),
      updatedAt: ts,
      versions: Array.isArray(d.versions) ? d.versions : []
    };
  }

  async function fetchCloudApps(includeAllForAdmin) {
    if (!isReady()) return [];
    const list = [];
    const seen = new Set();

    function addRows(rows) {
      (rows || []).forEach(function (r) {
        if (!r || !r.id || seen.has(r.id)) return;
        seen.add(r.id);
        list.push(normalizeCloudApp(r.id, r.data));
      });
    }

    try {
      if (includeAllForAdmin && currentUser && currentUser.isAdmin) {
        const res = await fsReq("/apps?pageSize=100", "GET", null, true);
        addRows((res.documents || []).map(function (d) {
          return { id: docIdFromName(d.name), data: fromFsFields(d.fields) };
        }));
      } else {
        const approved = await fsQuery({
          from: [{ collectionId: "apps" }],
          where: { fieldFilter: { field: { fieldPath: "status" }, op: "EQUAL", value: { stringValue: "approved" } } }
        }, false);
        addRows(approved);
        if (currentUser) {
          try {
            const mine = await fsQuery({
              from: [{ collectionId: "apps" }],
              where: { fieldFilter: { field: { fieldPath: "authorUid" }, op: "EQUAL", value: { stringValue: currentUser.uid } } }
            }, true);
            addRows(mine);
          } catch (e) {}
        }
      }
    } catch (e) {
      try {
        const json = await fetchJson(MASTER_API + "/api/v1/apps", { method: "GET" }, 20000);
        (Array.isArray(json.apps) ? json.apps : []).forEach(function (a) {
          if (a && a.id && !seen.has(a.id)) {
            seen.add(a.id);
            list.push(normalizeCloudApp(a.id, a));
          }
        });
      } catch (e2) {}
    }

    list.sort(function (a, b) { return (Date.parse(b.updatedAt) || 0) - (Date.parse(a.updatedAt) || 0); });
    return list;
  }

  async function saveCloudApp(item, existingCloudId) {
    if (!currentUser) throw new Error("Sign in to publish.");
    const now = Date.now();
    const record = {
      name: String(item.name || "").trim(),
      version: String(item.version || "v1.0").trim(),
      category: String(item.category || "APKs"),
      fileType: String(item.fileType || "APK").toUpperCase(),
      size: String(item.size || "").trim(),
      iconUrl: String(item.iconUrl || ""),
      screenshots: Array.isArray(item.screenshots) ? item.screenshots : [],
      sha256: String(item.sha256 || ""),
      downloadUrl: String(item.downloadUrl || "").trim(),
      githubRepo: String(item.githubRepo || "").trim(),
      description: String(item.description || "").trim(),
      changelog: String(item.changelog || "").trim(),
      track: String(item.track || "production"),
      versions: Array.isArray(item.versions) ? item.versions.slice(0, 12) : [],
      updatedAt: now
    };

    if (existingCloudId) {
      if (currentUser.isAdmin) {
        if (item.featured !== undefined) record.featured = Boolean(item.featured);
        if (item.isOfficial !== undefined) record.isOfficial = Boolean(item.isOfficial);
        if (item.status) record.status = item.status;
        if (item.rejectReason !== undefined) record.rejectReason = String(item.rejectReason || "");
      } else if (item.resubmit) {
        record.status = "pending";
        record.rejectReason = "";
      }
      await fsSetDoc("apps", existingCloudId, record, true);
      return existingCloudId;
    }

    record.authorUid = currentUser.uid;
    record.authorName = currentUser.name;
    record.authorEmail = currentUser.email;
    record.status = currentUser.isAdmin ? "approved" : "pending";
    record.featured = Boolean(currentUser.isAdmin && item.featured);
    record.isOfficial = Boolean(currentUser.isAdmin);
    record.downloads = 0;
    record.stars = 0;
    record.createdAt = now;
    return await fsAddDoc("apps", record);
  }

  async function moderateCloudApp(cloudId, patch) {
    if (!currentUser || !currentUser.isAdmin) throw new Error("Sign in with admin account to moderate.");
    await fsSetDoc("apps", cloudId, patch, true);
  }

  async function deleteCloudApp(cloudId) {
    if (!currentUser) throw new Error("Sign in required.");
    await fsDeleteDoc("apps", cloudId);
  }

  function incrementDownload(cloudId) {
    if (!isReady() || !cloudId) return;
    fsIncrement("apps", cloudId, "downloads", 1).catch(function () {});
  }

  function hasStarred(appId) {
    try { return Boolean(JSON.parse(localStorage.getItem(STARS_KEY) || "{}")[appId]); }
    catch (e) { return false; }
  }

  async function toggleStar(app) {
    let map = {};
    try { map = JSON.parse(localStorage.getItem(STARS_KEY) || "{}"); } catch (e) {}
    const was = Boolean(map[app.id]);
    if (was) delete map[app.id]; else map[app.id] = true;
    try { localStorage.setItem(STARS_KEY, JSON.stringify(map)); } catch (e) {}
    if (app.cloudId && isReady()) {
      fsIncrement("apps", app.cloudId, "stars", was ? -1 : 1).catch(function () {});
    }
    return !was;
  }

  async function fetchAppReviews(cloudId) {
    if (!isReady() || !cloudId) return [];
    try {
      const res = await fsReq("/apps/" + encodeURIComponent(cloudId) + "/reviews?pageSize=20", "GET", null, false);
      const out = (res.documents || []).map(function (d) {
        return Object.assign({ id: docIdFromName(d.name) }, fromFsFields(d.fields));
      });
      out.sort(function (a, b) { return (b.createdAt || 0) - (a.createdAt || 0); });
      return out;
    } catch (e) { return []; }
  }

  async function postAppReview(cloudId, rating, text) {
    if (!currentUser) throw new Error("Sign in to post a review.");
    const clean = String(text || "").trim().slice(0, 400);
    if (!clean) throw new Error("Write a short review first.");
    const entry = {
      uid: currentUser.uid,
      authorName: currentUser.name,
      avatarUrl: currentUser.avatarUrl || "",
      rating: Math.max(1, Math.min(5, Number(rating || 5))),
      text: clean,
      createdAt: Date.now()
    };
    await fsAddDoc("apps/" + encodeURIComponent(cloudId) + "/reviews", entry);
    return entry;
  }

  async function uploadViaMasterApi(file, onProgress, abortCtrl) {
    if (!file) throw new Error("Select a file first.");
    if (/\.idsig$/i.test(file.name || "")) throw new Error("Signature (.idsig) file nahi, asli .apk chuno.");
    if (file.size < 16) throw new Error("Empty ya corrupt file upload nahi ho sakti.");
    if (file.size > MAX_CLOUD_BYTES) throw new Error("File exceeds 2 GB limit.");
    const token = await getIdToken();
    if (!token) throw new Error("Sign in first to upload.");

    return new Promise(function (resolve, reject) {
      const xhr = new XMLHttpRequest();
      const startedAt = Date.now();
      xhr.open("POST", MASTER_API + "/api/v1/upload?filename=" + encodeURIComponent(file.name), true);
      xhr.setRequestHeader("Authorization", "Bearer " + token);
      xhr.setRequestHeader("Content-Type", "application/octet-stream");

      if (abortCtrl) {
        abortCtrl.cancel = function () {
          abortCtrl.aborted = true;
          try { xhr.abort(); } catch (e) {}
        };
      }
      if (xhr.upload && typeof onProgress === "function") {
        xhr.upload.onprogress = function (ev) {
          if (ev.lengthComputable && ev.total > 0) {
            const pct = Math.min(99, Math.round((ev.loaded / ev.total) * 100));
            const secs = Math.max(0.25, (Date.now() - startedAt) / 1000);
            const speed = RKUI.formatBytes(ev.loaded / secs) + "/s";
            onProgress({
              pct: pct,
              stage: pct < 99 ? (RKUI.formatBytes(ev.loaded) + " / " + RKUI.formatBytes(ev.total) + " • " + speed) : "Finalizing on RK Cloud..."
            });
          }
        };
      }
      xhr.onload = function () {
        let data = {};
        try { data = JSON.parse(xhr.responseText || "{}"); } catch (e) {}
        if (xhr.status >= 200 && xhr.status < 300 && data.ok) {
          if (onProgress) onProgress({ pct: 100, stage: "Hosted (" + data.size + ")" });
          resolve(data);
        } else {
          reject(new Error(data.error || ("Server error (" + xhr.status + ")")));
        }
      };
      xhr.onabort = function () {
        const ab = new Error("Upload cancelled");
        ab.name = "AbortError";
        reject(ab);
      };
      xhr.onerror = function () {
        reject(new Error("Render server is waking up or unreachable. Retry in 20s."));
      };
      xhr.send(file);
    });
  }

  let lastWarmPing = 0;
  function warmUpMasterApi() {
    if (navigator.onLine === false) return;
    const now = Date.now();
    if (now - lastWarmPing < 240000) return;
    lastWarmPing = now;
    fetch(MASTER_API + "/api/v1/health", { mode: "cors", cache: "no-store" }).catch(function () {});
  }

  async function checkMasterHealth() {
    const t0 = Date.now();
    const data = await fetchJson(MASTER_API + "/api/v1/health", { method: "GET" }, 60000);
    if (!data.ok) throw new Error("API unhealthy");
    return Object.assign({ latencyMs: Date.now() - t0 }, data);
  }

  async function submitAppReport(app, reason, details) {
    if (!currentUser) throw new Error("Sign in to report an issue.");
    const entry = {
      appId: String(app.id || ""),
      cloudId: String(app.cloudId || ""),
      appName: String(app.name || "App"),
      reason: String(reason || "Broken Link"),
      details: String(details || "").trim().slice(0, 400),
      reporterUid: currentUser.uid,
      reporterName: currentUser.name,
      createdAt: Date.now()
    };
    await fsAddDoc("reports", entry);
    return entry;
  }

  async function fetchAppReports() {
    if (!currentUser || !currentUser.isAdmin) return [];
    try {
      const res = await fsReq("/reports?pageSize=30", "GET", null, true);
      const out = (res.documents || []).map(function (d) {
        return Object.assign({ id: docIdFromName(d.name) }, fromFsFields(d.fields));
      });
      out.sort(function (a, b) { return (b.createdAt || 0) - (a.createdAt || 0); });
      return out;
    } catch (e) { return []; }
  }

  async function resolveAppReport(reportId) {
    if (!currentUser || !currentUser.isAdmin) throw new Error("Admin required.");
    await fsDeleteDoc("reports", reportId);
  }

  function randomHex(len) {
    const arr = new Uint8Array(len);
    crypto.getRandomValues(arr);
    return Array.from(arr).map(function (b) { return b.toString(16).padStart(2, "0"); }).join("");
  }

  function sha256JsFallback(ascii) {
    function rr(v, a) { return (v >>> a) | (v << (32 - a)); }
    const m = Math.pow(2, 32);
    let res = "", w = [], hash = [], k = [], pc = 0, comp = {};
    for (let c = 2; pc < 64; c++) {
      if (!comp[c]) {
        for (let i = 0; i < 313; i += c) comp[i] = c;
        hash[pc] = (Math.pow(c, 0.5) * m) | 0;
        k[pc++] = (Math.pow(c, 1 / 3) * m) | 0;
      }
    }
    const bytes = new TextEncoder().encode(ascii);
    let s = "";
    for (let i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i]);
    s += "\x80";
    while (s.length % 64 - 56) s += "\x00";
    const words = [];
    for (let i = 0; i < s.length; i++) words[i >> 2] |= s.charCodeAt(i) << ((3 - i) % 4) * 8;
    const bitLen = bytes.length * 8;
    words.push((bitLen / m) | 0, bitLen | 0);
    for (let j = 0; j < words.length;) {
      const ww = words.slice(j, j += 16), oh = hash.slice(0);
      for (let i = 0; i < 64; i++) {
        const w15 = ww[i - 15], w2 = ww[i - 2];
        const a = hash[0], e = hash[4];
        const t1 = hash[7] + (rr(e, 6) ^ rr(e, 11) ^ rr(e, 25)) + ((e & hash[5]) ^ ((~e) & hash[6])) + k[i] +
          (ww[i] = i < 16 ? ww[i] : (ww[i - 16] + (rr(w15, 7) ^ rr(w15, 18) ^ (w15 >>> 3)) + ww[i - 7] + (rr(w2, 17) ^ rr(w2, 19) ^ (w2 >>> 10))) | 0);
        const t2 = (rr(a, 2) ^ rr(a, 13) ^ rr(a, 22)) + ((a & hash[1]) ^ (a & hash[2]) ^ (hash[1] & hash[2]));
        hash = [(t1 + t2) | 0].concat(hash);
        hash[4] = (hash[4] + t1) | 0;
        hash.length = 8;
      }
      for (let i = 0; i < 8; i++) hash[i] = (hash[i] + oh[i]) | 0;
    }
    for (let i = 0; i < 8; i++) {
      for (let j = 3; j >= 0; j--) {
        const b = (hash[i] >> (j * 8)) & 255;
        res += (b < 16 ? "0" : "") + b.toString(16);
      }
    }
    return res;
  }

  async function sha256Hex(str) {
    const clean = String(str);
    if (window.crypto && crypto.subtle) {
      const buf = new TextEncoder().encode(clean);
      const hash = await crypto.subtle.digest("SHA-256", buf);
      return Array.from(new Uint8Array(hash)).map(function (b) { return b.toString(16).padStart(2, "0"); }).join("");
    }
    return sha256JsFallback(clean);
  }

  async function listCloudTokens() {
    if (!currentUser) return [];
    const rows = await fsQuery({
      from: [{ collectionId: "tokens" }],
      where: { fieldFilter: { field: { fieldPath: "ownerUid" }, op: "EQUAL", value: { stringValue: currentUser.uid } } }
    }, true);
    const list = rows.map(function (r) { return Object.assign({ id: r.id }, r.data); });
    list.sort(function (a, b) { return (b.createdAt || 0) - (a.createdAt || 0); });
    return list;
  }

  async function createCloudToken(label, scopes) {
    if (!currentUser) throw new Error("Sign in first.");
    const raw = "rk_pat_" + randomHex(20);
    const hash = await sha256Hex(raw);
    const entry = {
      ownerUid: currentUser.uid,
      ownerEmail: currentUser.email,
      label: String(label || "PrimX CLI").trim().slice(0, 50),
      prefix: raw.slice(0, 14) + "..." + raw.slice(-4),
      scopes: Array.isArray(scopes) && scopes.length ? scopes : ["read:catalog", "publish:releases"],
      revoked: false,
      createdAt: Date.now()
    };
    await fsSetDoc("tokens", hash, entry, false);
    return { id: hash, secret: raw, entry: entry };
  }

  async function revokeCloudToken(hashId) {
    if (!currentUser) throw new Error("Sign in required.");
    await fsDeleteDoc("tokens", hashId);
  }

  async function verifyPatOnServer(secret) {
    const data = await fetchJson(MASTER_API + "/api/v1/whoami", {
      method: "POST",
      headers: { Authorization: "Bearer " + String(secret || "").trim() }
    }, 65000);
    if (!data.ok) throw new Error(data.error || "Verify failed");
    return data;
  }

  function channelDocId(slug) {
    return String(slug || "").toLowerCase().trim().replace(/[^a-z0-9._-]+/g, "__");
  }

  async function fetchCloudChannels() {
    if (!isReady()) return [];
    try {
      const res = await fsReq("/channels?pageSize=40", "GET", null, false);
      const out = (res.documents || []).map(function (d) {
        return Object.assign({ id: docIdFromName(d.name) }, fromFsFields(d.fields));
      }).filter(function (c) { return Boolean(c.slug); });
      out.sort(function (a, b) { return (b.updatedAt || 0) - (a.updatedAt || 0); });
      return out;
    } catch (e) { return []; }
  }

  async function saveCloudChannel(ch) {
    if (!currentUser || !ch || !ch.slug) return false;
    try {
      await fsSetDoc("channels", channelDocId(ch.slug), {
        slug: String(ch.slug).trim(),
        name: String(ch.name || ch.slug.split("/")[1] || ch.slug).trim(),
        owner: String(ch.owner || ch.slug.split("/")[0] || "").trim(),
        avatar: String(ch.avatar || ""),
        description: String(ch.description || "").slice(0, 240),
        category: String(ch.category || "Open Source"),
        stars: Number(ch.stars || 0),
        forks: Number(ch.forks || 0),
        language: String(ch.language || ""),
        branch: String(ch.branch || "main"),
        htmlUrl: String(ch.htmlUrl || ("https://github.com/" + ch.slug)),
        addedByUid: currentUser.uid,
        addedByName: currentUser.name,
        updatedAt: Date.now()
      }, true);
      return true;
    } catch (e) { return false; }
  }

  async function deleteCloudChannel(slug) {
    if (!currentUser || !slug) return false;
    try {
      await fsDeleteDoc("channels", channelDocId(slug));
      return true;
    } catch (e) { return false; }
  }

  return {
    MASTER_API: MASTER_API,
    MAX_CLOUD_BYTES: MAX_CLOUD_BYTES,
    init: init,
    ensureSdk: ensureSdk,
    isReady: isReady,
    onAuthChange: onAuthChange,
    getUser: getUser,
    getIdToken: getIdToken,
    signIn: signIn,
    signUp: signUp,
    signInWithGoogle: signInWithGoogle,
    sendPasswordReset: sendPasswordReset,
    updateDisplayName: updateDisplayName,
    sendVerificationEmail: sendVerificationEmail,
    signOut: signOut,
    fetchCloudApps: fetchCloudApps,
    saveCloudApp: saveCloudApp,
    moderateCloudApp: moderateCloudApp,
    deleteCloudApp: deleteCloudApp,
    incrementDownload: incrementDownload,
    hasStarred: hasStarred,
    toggleStar: toggleStar,
    uploadViaMasterApi: uploadViaMasterApi,
    checkMasterHealth: checkMasterHealth,
    listCloudTokens: listCloudTokens,
    createCloudToken: createCloudToken,
    revokeCloudToken: revokeCloudToken,
    warmUpMasterApi: warmUpMasterApi,
    verifyPatOnServer: verifyPatOnServer,
    saveUserAvatar: saveUserAvatar,
    fetchAppReviews: fetchAppReviews,
    postAppReview: postAppReview,
    submitAppReport: submitAppReport,
    fetchAppReports: fetchAppReports,
    resolveAppReport: resolveAppReport,
    fetchCloudChannels: fetchCloudChannels,
    saveCloudChannel: saveCloudChannel,
    deleteCloudChannel: deleteCloudChannel
  };
})();
