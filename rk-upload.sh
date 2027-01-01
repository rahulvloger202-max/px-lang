#!/usr/bin/env bash
set -e

FILE="$1"
APP_NAME="$2"
APP_VER="${3:-v1.0}"
APP_CAT="${4:-APKs}"
TAG="rk-uploads-v6.1"

if [ -z "$FILE" ] || [ ! -f "$FILE" ]; then
  echo "Usage: bash rk-upload.sh /path/to/file.apk [AppName] [Version] [Category]"
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
REMOTE_URL="$(git -C "$SCRIPT_DIR" remote get-url origin 2>/dev/null || true)"
OWNER="rahulvloger202-max"
REPO="RK-Studio"
if [ -n "$REMOTE_URL" ]; then
  SLUG="$(printf "%s" "$REMOTE_URL" | sed -E 's|.*github\.com[:/]([^/]+/[^/.]+)(\.git)?$|\1|')"
  if printf "%s" "$SLUG" | grep -q '/'; then
    OWNER="${SLUG%%/*}"
    REPO="${SLUG##*/}"
  fi
fi

TOKEN="${GITHUB_TOKEN:-$(grep 'github.com' "$HOME/.git-credentials" 2>/dev/null | head -n 1 | sed -E 's|https://[^:]+:([^@]+)@github\.com.*|\1|')}"
if [ -z "$TOKEN" ]; then
  echo "Error: GITHUB_TOKEN ya ~/.git-credentials mein GitHub token nahi mila."
  exit 1
fi

RAW_NAME="$(basename "$FILE")"
[ -z "$APP_NAME" ] && APP_NAME="${RAW_NAME%.*}"
SAFE_NAME="$(date +%s)_${RAW_NAME//[^a-zA-Z0-9._-]/_}"
SIZE_MB="$(awk "BEGIN {printf \"%.2f MB\", $(wc -c < "$FILE")/1048576}")"
SHA256="$(sha256sum "$FILE" | awk '{print $1}')"

EXT_LOWER="$(printf "%s" "${RAW_NAME##*.}" | tr '[:upper:]' '[:lower:]')"
FILE_TYPE="BIN"
case "$EXT_LOWER" in
  apk) FILE_TYPE="APK" ;;
  zip) FILE_TYPE="ZIP" ;;
  jar) FILE_TYPE="JAR" ;;
  sh)  FILE_TYPE="SCRIPT" ;;
esac

if [ "$EXT_LOWER" = "idsig" ]; then
  echo "Error: .idsig signature file nahi, asli .apk file do."
  exit 1
fi

DRAFT_TAG="rk-rel-$(date +%s)"
echo "[1/4] Creating Draft Release ($OWNER/$REPO -> $DRAFT_TAG)..."
REL_JSON="$(curl -sS -X POST \
  -H "Authorization: Bearer $TOKEN" \
  -H "Accept: application/vnd.github+json" \
  -d "{\"tag_name\":\"$DRAFT_TAG\",\"name\":\"$APP_NAME $APP_VER\",\"draft\":true,\"body\":\"Direct RK-Studio upload ($SIZE_MB)\"}" \
  "https://api.github.com/repos/$OWNER/$REPO/releases")"
REL_ID="$(printf "%s" "$REL_JSON" | sed -n 's/.*"id":[[:space:]]*\([0-9]*\).*/\1/p' | head -n 1)"

if [ -z "$REL_ID" ]; then
  echo "Error: Draft release nahi ban saka. Token 'repo' scope check karo."
  echo "$REL_JSON"
  exit 1
fi

echo "[2/4] Uploading $RAW_NAME ($SIZE_MB) to Draft Release..."
UP_JSON="$(curl --progress-bar -X POST \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/octet-stream" \
  --data-binary @"$FILE" \
  "https://uploads.github.com/repos/$OWNER/$REPO/releases/$REL_ID/assets?name=$SAFE_NAME")"

DL_URL="$(printf "%s" "$UP_JSON" | sed -n 's/.*"browser_download_url":[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)"
if [ -z "$DL_URL" ]; then
  echo "Upload failed (deleting empty draft):"
  echo "$UP_JSON"
  curl -sS -X DELETE -H "Authorization: Bearer $TOKEN" \
    "https://api.github.com/repos/$OWNER/$REPO/releases/$REL_ID" >/dev/null || true
  exit 1
fi

echo "[2.5/4] Publishing Release $DRAFT_TAG..."
PUB_JSON="$(curl -sS -X PATCH \
  -H "Authorization: Bearer $TOKEN" \
  -H "Accept: application/vnd.github+json" \
  -d '{"draft":false}' \
  "https://api.github.com/repos/$OWNER/$REPO/releases/$REL_ID")"
PUB_URL="$(printf "%s" "$PUB_JSON" | sed -n 's/.*"browser_download_url":[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)"
[ -n "$PUB_URL" ] && DL_URL="$PUB_URL"

CATALOG="$SCRIPT_DIR/data/catalog.json"
if [ -f "$CATALOG" ] && command -v python3 >/dev/null 2>&1; then
  echo "[3/4] Updating data/catalog.json (python3)..."
  python3 - "$CATALOG" "$APP_NAME" "$APP_VER" "$APP_CAT" "$FILE_TYPE" "$SIZE_MB" "$SHA256" "$DL_URL" "$OWNER/$REPO" <<'PY'
import json, re, sys, datetime
path, name, ver, cat, ftype, size, sha, url, gh_slug = sys.argv[1:10]
now = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
try:
    with open(path, "r", encoding="utf-8") as f:
        data = json.load(f)
except Exception:
    data = {"updatedAt": now, "apps": []}
apps = data.get("apps", [])
slug = re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-") or "tool"
idx = next((i for i, a in enumerate(apps) if a.get("id") == slug or a.get("name", "").lower() == name.lower()), -1)
prev = apps[idx] if idx >= 0 else None
versions = list(prev.get("versions", []))[:8] if prev else []
if prev and prev.get("version") != ver and prev.get("downloadUrl"):
    versions.insert(0, {"version": prev["version"], "size": prev.get("size", ""), "downloadUrl": prev["downloadUrl"], "updatedAt": prev.get("updatedAt", now)})
entry = {
    "id": prev["id"] if prev else slug,
    "name": name,
    "version": ver,
    "category": cat,
    "fileType": ftype,
    "size": size,
    "featured": bool(prev.get("featured", False)) if prev else (slug == "primx-ide"),
    "isOfficial": True,
    "iconUrl": prev.get("iconUrl", "") if prev else ("builtin:primx" if slug == "primx-ide" else ""),
    "screenshots": prev.get("screenshots", []) if prev else [],
    "sha256": sha,
    "downloadUrl": url,
    "githubRepo": prev.get("githubRepo", gh_slug) if prev else gh_slug,
    "description": prev.get("description", f"{name} ({ftype}) hosted on RKStudio.") if prev else f"{name} ({ftype}) hosted on RKStudio.",
    "changelog": f"Uploaded {ver} ({size}) via rk-upload.sh",
    "updatedAt": now,
    "versions": versions
}
if idx >= 0:
    apps[idx] = entry
else:
    apps.insert(0, entry)
data["updatedAt"] = now
data["apps"] = apps
with open(path, "w", encoding="utf-8") as f:
    json.dump(data, f, indent=2)
    f.write("\n")
PY
else
  echo "[3/4] Writing data/catalog.json (bash mode)..."
  NOW_UTC="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  SLUG="$(printf "%s" "$APP_NAME" | tr '[:upper:]' '[:lower:]' | sed -E 's/[^a-z0-9]+/-/g; s/^-|-$//g')"
  [ -z "$SLUG" ] && SLUG="tool"
  ICON_VAL=""
  FEAT_VAL="false"
  if [ "$SLUG" = "primx-ide" ]; then ICON_VAL="builtin:primx"; FEAT_VAL="true"; fi
  cat <<EOF > "$CATALOG"
{
  "updatedAt": "$NOW_UTC",
  "apps": [
    {
      "id": "$SLUG",
      "name": "$APP_NAME",
      "version": "$APP_VER",
      "category": "$APP_CAT",
      "fileType": "$FILE_TYPE",
      "size": "$SIZE_MB",
      "featured": $FEAT_VAL,
      "isOfficial": true,
      "iconUrl": "$ICON_VAL",
      "screenshots": [],
      "sha256": "$SHA256",
      "downloadUrl": "$DL_URL",
      "githubRepo": "$OWNER/$REPO",
      "description": "$APP_NAME ($FILE_TYPE) official release on RKStudio.",
      "changelog": "Published $APP_VER ($SIZE_MB)",
      "updatedAt": "$NOW_UTC",
      "versions": []
    }
  ]
}
EOF
fi

echo "[4/4] Syncing & pushing data/catalog.json..."
git -C "$SCRIPT_DIR" add data/catalog.json && \
  git -C "$SCRIPT_DIR" commit -m "Release $APP_NAME $APP_VER" && \
  (git -C "$SCRIPT_DIR" push origin main || (git -C "$SCRIPT_DIR" pull --no-rebase --no-edit -X ours origin main && git -C "$SCRIPT_DIR" push origin main)) || \
  echo "Note: Manual git push kar lo."

echo ""
echo "========================================="
echo "UPLOAD COMPLETE!"
echo "Size      : $SIZE_MB"
echo "SHA-256   : $SHA256"
echo "Direct URL: $DL_URL"
echo "========================================="