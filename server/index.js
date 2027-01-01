const http = require("http");
const crypto = require("crypto");

const PORT = Number(process.env.PORT || 3000);
const GH_OWNER = process.env.GH_OWNER || "rahulvloger202-max";
const GH_REPO = process.env.GH_REPO || "RK-Studio";
const GH_TOKEN = process.env.GH_TOKEN || "";
const PROJECT_ID = process.env.FIREBASE_PROJECT_ID || "rk-studio-dev";
const FB_API_KEY = process.env.FIREBASE_API_KEY || "AIzaSyBD3c8of7HO8aE4Orvvf-9enR6aGULQygc";
const MAX_UPLOAD_BYTES = 100 * 1024 * 1024;

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization, X-File-Name"
};

function sendJson(res, status, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(status, {
    ...CORS_HEADERS,
    "Content-Type": "application/json; charset=utf-8",
    "Content-Length": Buffer.byteLength(body)
  });
  res.end(body);
}

function sha256Text(text) {
  return crypto.createHash("sha256").update(String(text)).digest("hex");
}

function unwrapValue(v) {
  if (!v || typeof v !== "object") return null;
  if ("stringValue" in v) return v.stringValue;
  if ("integerValue" in v) return Number(v.integerValue);
  if ("doubleValue" in v) return Number(v.doubleValue);
  if ("booleanValue" in v) return Boolean(v.booleanValue);
  if ("timestampValue" in v) return v.timestampValue;
  if ("arrayValue" in v) return (v.arrayValue.values || []).map(unwrapValue);
  if ("mapValue" in v) return unwrapFields(v.mapValue.fields || {});
  return null;
}

function unwrapFields(fields) {
  const out = {};
  for (const [k, v] of Object.entries(fields || {})) out[k] = unwrapValue(v);
  return out;
}

async function verifyAuth(req) {
  const header = String(req.headers.authorization || "");
  if (!header.startsWith("Bearer ")) return null;
  const token = header.slice(7).trim();
  if (!token) return null;

  if (token.startsWith("rk_pat_")) {
    const hash = sha256Text(token);
    const url = `https://firestore.googleapis.com/v1/projects/${PROJECT_ID}/databases/(default)/documents/tokens/${hash}`;
    const r = await fetch(url);
    if (!r.ok) return null;
    const doc = await r.json();
    const data = unwrapFields(doc.fields || {});
    if (!data.ownerUid || data.revoked) return null;
    return {
      uid: data.ownerUid,
      email: data.ownerEmail || "",
      label: data.label || "PAT Token",
      scopes: Array.isArray(data.scopes) ? data.scopes : [],
      authType: "pat"
    };
  }

  const r = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${FB_API_KEY}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ idToken: token })
  });
  if (!r.ok) return null;
  const data = await r.json();
  const user = data.users && data.users[0];
  if (!user) return null;
  return {
    uid: user.localId,
    email: user.email || "",
    name: user.displayName || "",
    scopes: ["read:catalog", "publish:releases", "write:codebase"],
    authType: "firebase"
  };
}

function readBinaryWithHash(req, maxBytes) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    const hash = crypto.createHash("sha256");
    let total = 0;
    let rejected = false;

    req.on("data", (chunk) => {
      if (rejected) return;
      total += chunk.length;
      if (total > maxBytes) {
        rejected = true;
        const err = new Error("File 100 MB limit se badi hai.");
        err.statusCode = 413;
        reject(err);
        req.resume();
        return;
      }
      chunks.push(chunk);
      hash.update(chunk);
    });

    req.on("end", () => {
      if (rejected) return;
      resolve({ buffer: Buffer.concat(chunks), sizeBytes: total, sha256: hash.digest("hex") });
    });

    req.on("error", (err) => { if (!rejected) reject(err); });
  });
}

async function uploadToImmutableSafeRelease(safeName, buffer) {
  const ghHeaders = {
    Authorization: `Bearer ${GH_TOKEN}`,
    Accept: "application/vnd.github+json",
    "User-Agent": "RK-Studio-Dev-Master-API"
  };
  const uniqueTag = `rk-up-${Date.now()}-${crypto.randomBytes(2).toString("hex")}`;

  const createRes = await fetch(`https://api.github.com/repos/${GH_OWNER}/${GH_REPO}/releases`, {
    method: "POST",
    headers: { ...ghHeaders, "Content-Type": "application/json" },
    body: JSON.stringify({
      tag_name: uniqueTag,
      name: safeName,
      body: "Uploaded via RK Studio Dev Master API",
      draft: true
    })
  });
  const rel = await createRes.json().catch(() => ({}));
  if (!createRes.ok || !rel.id) {
    throw new Error(rel.message || `Draft release failed (${createRes.status})`);
  }

  const upRes = await fetch(
    `https://uploads.github.com/repos/${GH_OWNER}/${GH_REPO}/releases/${rel.id}/assets?name=${encodeURIComponent(safeName)}`,
    {
      method: "POST",
      headers: { ...ghHeaders, "Content-Type": "application/octet-stream" },
      body: buffer
    }
  );
  const asset = await upRes.json().catch(() => ({}));
  if (!upRes.ok || !asset.browser_download_url) {
    throw new Error(asset.message || `Asset upload failed (${upRes.status})`);
  }

  await fetch(`https://api.github.com/repos/${GH_OWNER}/${GH_REPO}/releases/${rel.id}`, {
    method: "PATCH",
    headers: { ...ghHeaders, "Content-Type": "application/json" },
    body: JSON.stringify({ draft: false })
  });

  return asset.browser_download_url;
}

async function fetchCollection(name) {
  const url = `https://firestore.googleapis.com/v1/projects/${PROJECT_ID}/databases/(default)/documents/${name}?pageSize=100`;
  const r = await fetch(url);
  if (!r.ok) return [];
  const data = await r.json();
  return (data.documents || []).map((doc) => ({ id: doc.name.split("/").pop(), ...unwrapFields(doc.fields || {}) }));
}

async function fetchDoc(collection, docId) {
  const url = `https://firestore.googleapis.com/v1/projects/${PROJECT_ID}/databases/(default)/documents/${collection}/${encodeURIComponent(docId)}`;
  const r = await fetch(url);
  if (!r.ok) return null;
  const doc = await r.json();
  return { id: docId, ...unwrapFields(doc.fields || {}) };
}

async function handleRequest(req, res) {
  if (req.method === "OPTIONS") {
    res.writeHead(204, CORS_HEADERS);
    res.end();
    return;
  }

  const parsed = new URL(req.url, `http://${req.headers.host || "localhost"}`);
  const path = parsed.pathname;

  if ((path === "/" || path === "/health" || path === "/api/v1/health") && req.method === "GET") {
    return sendJson(res, 200, {
      ok: true,
      service: "RK Studio Dev Master API",
      version: "1.1.0",
      projectId: PROJECT_ID,
      storageReady: Boolean(GH_TOKEN),
      maxUploadMB: MAX_UPLOAD_BYTES / (1024 * 1024)
    });
  }

  if ((path === "/api/v1/whoami" || path === "/api/verify-token") && (req.method === "GET" || req.method === "POST")) {
    const user = await verifyAuth(req);
    if (!user) return sendJson(res, 401, { ok: false, error: "Invalid, expired, or revoked token" });
    return sendJson(res, 200, { ok: true, user });
  }

  if ((path === "/api/v1/apps" || path === "/api/catalog") && req.method === "GET") {
    const all = await fetchCollection("apps");
    const apps = all.filter((a) => a.status === "approved");
    return sendJson(res, 200, { ok: true, count: apps.length, apps });
  }

  if (path.startsWith("/api/v1/apps/") && req.method === "GET") {
    const app = await fetchDoc("apps", decodeURIComponent(path.slice("/api/v1/apps/".length)));
    if (!app) return sendJson(res, 404, { ok: false, error: "App not found" });
    return sendJson(res, 200, { ok: true, app });
  }

  if (path === "/api/v1/repos" && req.method === "GET") {
    const repos = await fetchCollection("repos");
    return sendJson(res, 200, { ok: true, count: repos.length, repos });
  }

  if (path.startsWith("/api/v1/repos/") && req.method === "GET") {
    const repo = await fetchDoc("repos", decodeURIComponent(path.slice("/api/v1/repos/".length)));
    if (!repo) return sendJson(res, 404, { ok: false, error: "Repository not found" });
    return sendJson(res, 200, { ok: true, repo });
  }

  if ((path === "/api/v1/upload" || path === "/api/upload") && req.method === "POST") {
    if (!GH_TOKEN) return sendJson(res, 500, { ok: false, error: "GH_TOKEN server par set nahi hai." });
    const user = await verifyAuth(req);
    if (!user) return sendJson(res, 401, { ok: false, error: "Unauthorized: Login ya valid rk_pat token zaroori hai." });
    if (user.authType === "pat" && !user.scopes.includes("publish:releases")) {
      return sendJson(res, 403, { ok: false, error: "Token mein publish:releases scope nahi hai." });
    }

    const rawName = parsed.searchParams.get("filename") || String(req.headers["x-file-name"] || "release.apk");
    const cleanName = rawName.replace(/[^a-zA-Z0-9._-]/g, "_").slice(0, 90) || "release.apk";
    const safeName = `${Date.now()}_${cleanName}`;

    const fileData = await readBinaryWithHash(req, MAX_UPLOAD_BYTES);
    if (!fileData.sizeBytes) return sendJson(res, 400, { ok: false, error: "Empty file upload nahi ho sakti." });

    const downloadUrl = await uploadToImmutableSafeRelease(safeName, fileData.buffer);

    return sendJson(res, 200, {
      ok: true,
      fileName: safeName,
      sizeBytes: fileData.sizeBytes,
      size: (fileData.sizeBytes / (1024 * 1024)).toFixed(2) + " MB",
      sha256: fileData.sha256,
      downloadUrl,
      uploaderUid: user.uid,
      authType: user.authType
    });
  }

  return sendJson(res, 404, { ok: false, error: "Endpoint not found" });
}

const server = http.createServer((req, res) => {
  handleRequest(req, res).catch((err) => {
    const code = err && err.statusCode ? err.statusCode : 500;
    sendJson(res, code, { ok: false, error: (err && err.message) || "Internal server error" });
  });
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`RK Studio Dev Master API running on port ${PORT}`);
});
