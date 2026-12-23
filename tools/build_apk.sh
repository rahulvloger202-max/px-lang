#!/usr/bin/env bash
set -e
PROJ="$1"
OUT_APK="$2"
[ -n "$PROJ" ] && [ -n "$OUT_APK" ] || { echo "Usage: build_apk.sh <proj_dir> <out.apk>"; exit 1; }
SDK="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
[ -d "$SDK" ] || { echo "[ERROR] ANDROID_HOME not found"; exit 1; }
BT=$(ls -d "$SDK/build-tools/"* | sort -V | tail -n 1)
PJ=$(ls -d "$SDK/platforms/android-"*/android.jar | sort -V | tail -n 1)
mkdir -p "$(dirname "$OUT_APK")"
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
echo "[APK] build-tools=$(basename "$BT") platform=$(basename "$(dirname "$PJ")")"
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
"$BT/zipalign" -f 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"
keytool -genkeypair -noprompt -keystore "$WORK/px.jks" -storepass android -keypass android -alias pxkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=PX Multiverse,O=RK Studio,C=IN" >/dev/null 2>&1
"$BT/apksigner" sign --ks "$WORK/px.jks" --ks-pass pass:android --key-pass pass:android --out "$OUT_APK" "$WORK/aligned.apk"
"$BT/apksigner" verify "$OUT_APK"
echo "[APK OK] Signed installable APK -> $OUT_APK ($(wc -c < "$OUT_APK") bytes)"
