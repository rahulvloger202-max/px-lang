#!/usr/bin/env bash
set -e
PROJ="$1"
OUT_APK="$2"
NATIVE_BIN="${3:-}"
[ -n "$PROJ" ] && [ -n "$OUT_APK" ] || { echo "Usage: build_apk.sh <proj_dir> <out.apk> [libpxc_arm64]"; exit 1; }
SDK="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
[ -d "$SDK" ] || { echo "[ERROR] ANDROID_HOME not found"; exit 1; }
BT=$(ls -d "$SDK/build-tools/"* | sort -V | tail -n 1)
PJ=$(ls -d "$SDK/platforms/android-"*/android.jar | sort -V | tail -n 1)
mkdir -p "$(dirname "$OUT_APK")"
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
echo "[APK] build-tools=$(basename "$BT") platform=$(basename "$(dirname "$PJ")")"

if [ ! -f "$PROJ/res/mipmap-hdpi/ic_launcher.png" ]; then
  mkdir -p "$PROJ/res/mipmap-hdpi"
  python3 - "$PROJ/res/mipmap-hdpi/ic_launcher.png" << 'PNGPY'
import sys, struct, zlib
w, h = 96, 96
raw = bytearray()
for y in range(h):
  raw.append(0)
  for x in range(w):
    if 20 < x < 44 and 24 < y < 72: c = (56, 189, 248, 255)
    elif 52 < x < 76 and 24 < y < 72: c = (250, 204, 21, 255)
    else: c = (29, 78, 216, 255)
    raw.extend(c)
def ch(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
open(sys.argv[1], "wb").write(b"PNG

" + ch(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) + ch(b"IDAT", zlib.compress(bytes(raw), 6)) + ch(b"IEND", b""))
PNGPY
fi

RES_ZIP=""
if [ -d "$PROJ/res" ] && [ -n "$(find "$PROJ/res" -type f)" ]; then
  "$BT/aapt2" compile --dir "$PROJ/res" -o "$WORK/res.zip"
  RES_ZIP="$WORK/res.zip"
fi
"$BT/aapt2" link -o "$WORK/unsigned.apk" -I "$PJ" --manifest "$PROJ/AndroidManifest.xml" -A "$PROJ/assets" $RES_ZIP --auto-add-overlay
mkdir -p "$WORK/cls" "$WORK/dex"
javac -source 8 -target 8 -cp "$PJ" -d "$WORK/cls" "$PROJ/src/MainActivity.java"
"$BT/d8" --lib "$PJ" --output "$WORK/dex" $(find "$WORK/cls" -name '*.class')
(cd "$WORK/dex" && zip -q "$WORK/unsigned.apk" classes.dex)
if [ -n "$NATIVE_BIN" ] && [ -f "$NATIVE_BIN" ]; then
  mkdir -p "$WORK/jni/lib/arm64-v8a"
  cp "$NATIVE_BIN" "$WORK/jni/lib/arm64-v8a/libpxc.so"
  chmod 755 "$WORK/jni/lib/arm64-v8a/libpxc.so"
  (cd "$WORK/jni" && zip -q -0 "$WORK/unsigned.apk" lib/arm64-v8a/libpxc.so)
  echo "[APK] Embedded native ARM64 compiler -> lib/arm64-v8a/libpxc.so"
fi
"$BT/zipalign" -f -p 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"
keytool -genkeypair -noprompt -keystore "$WORK/px.jks" -storepass android -keypass android -alias pxkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=PX Compiler Studio,O=RK Studio,C=IN" >/dev/null 2>&1
"$BT/apksigner" sign --ks "$WORK/px.jks" --ks-pass pass:android --key-pass pass:android --out "$OUT_APK" "$WORK/aligned.apk"
"$BT/apksigner" verify "$OUT_APK"
echo "[APK OK] Signed APK -> $OUT_APK ($(wc -c < "$OUT_APK") bytes)"
