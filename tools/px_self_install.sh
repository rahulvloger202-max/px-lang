#!/system/bin/sh
set -e

PROJ="/storage/emulated/0/PX-lang"
PX_HOME="$HOME/.px-lang"
PX_BIN="$PX_HOME/bin"
PX_BUILD="$PX_HOME/build"
BIN_DIR="$PX_BIN"
[ -n "$PREFIX" ] && [ -w "$PREFIX/bin" ] && BIN_DIR="$PREFIX/bin"

mkdir -p "$PX_BIN" "$PX_BUILD/cls" "$PX_BUILD/dex" "$PX_BUILD/empty_jdk"

TOOLS_DIR=""
for c in "$(dirname "$HOME")/build_tools" "$HOME/build_tools" "/data/data/com.primx/files/build_tools" "/storage/emulated/0/build_tools"; do
  [ -f "$c/ecj.jar" ] && [ -f "$c/android.jar" ] && TOOLS_DIR="$c" && break
done
[ -z "$TOOLS_DIR" ] && echo "[ERR] ecj.jar/android.jar nahi mila" && exit 1
echo "[OK] Tools: $TOOLS_DIR | Bin: $BIN_DIR"

DALVIK="/system/bin/dalvikvm"
[ ! -x "$DALVIK" ] && DALVIK="dalvikvm"

STAGE0_DEX="$PX_HOME/stage0.dex"
if [ ! -f "$STAGE0_DEX" ]; then
  echo "[1/4] Compiling Stage-0 Java bootstrap..."
  rm -rf "$PX_BUILD/cls" "$PX_BUILD/dex"
  mkdir -p "$PX_BUILD/cls" "$PX_BUILD/dex"
  find "$PROJ/stage0" -name "*.java" > "$PX_BUILD/sources.txt"
  echo "      Sources: $(wc -l < "$PX_BUILD/sources.txt") files"

  CP="$TOOLS_DIR/android.jar"
  [ -f "$TOOLS_DIR/core-lambda-stubs.jar" ] && CP="$CP:$TOOLS_DIR/core-lambda-stubs.jar"

  env -u LD_PRELOAD -u LD_LIBRARY_PATH "$DALVIK" -Xmx512m \
    -Djava.home="$PX_BUILD/empty_jdk" \
    -cp "$TOOLS_DIR/ecj.jar" \
    org.eclipse.jdt.internal.compiler.batch.Main \
    -proc:none -source 1.8 -target 1.8 -nowarn -encoding UTF-8 \
    -bootclasspath "$CP" -classpath "$CP" \
    -d "$PX_BUILD/cls" @"$PX_BUILD/sources.txt"

  D8_CP="$TOOLS_DIR/d8_1.dex:$TOOLS_DIR/d8_2.dex"
  [ ! -f "$TOOLS_DIR/d8_1.dex" ] && D8_CP="$TOOLS_DIR/d8.jar"

  echo "[2/4] Dexing Stage-0 -> stage0.dex..."
  find "$PX_BUILD/cls" -name "*.class" > "$PX_BUILD/classes.txt"
  env -u LD_PRELOAD -u LD_LIBRARY_PATH "$DALVIK" -Xmx512m \
    -cp "$D8_CP" com.android.tools.r8.D8 \
    --min-api 21 --lib "$TOOLS_DIR/android.jar" \
    --output "$PX_BUILD/dex" $(cat "$PX_BUILD/classes.txt")

  cp "$PX_BUILD/dex/classes.dex" "$STAGE0_DEX"
  echo "[OK] stage0.dex ready ($(wc -c < "$STAGE0_DEX") bytes)"
else
  echo "[OK] stage0.dex cached"
fi

echo "[3/4] Building Stage-1 from compiler/pxc.px..."
STAGE1_MODE="pxb"
if command -v clang++ >/dev/null 2>&1 || command -v g++ >/dev/null 2>&1; then
  if env -u LD_PRELOAD "$DALVIK" -Xmx512m -cp "$STAGE0_DEX" com.primx.px.PxCli build "$PROJ/compiler/pxc.px" "$PX_BIN/pxc_stage1"; then
    chmod 755 "$PX_BIN/pxc_stage1"
    STAGE1_MODE="native"
    echo "[OK] Native ARM64 Stage-1: $PX_BIN/pxc_stage1"
  fi
fi

if [ "$STAGE1_MODE" = "pxb" ]; then
  env -u LD_PRELOAD "$DALVIK" -Xmx512m -cp "$STAGE0_DEX" com.primx.px.PxCli pxb "$PROJ/compiler/pxc.px" "$PX_BIN/pxc.pxb"
  echo "[OK] Bytecode Stage-1: $PX_BIN/pxc.pxb ($(wc -c < "$PX_BIN/pxc.pxb") bytes)"
fi

echo "[4/4] Installing pxc & px-upgrade -> $BIN_DIR..."
cat << 'W1' > "$BIN_DIR/pxc"
#!/system/bin/sh
PX_HOME="$HOME/.px-lang"
if [ -x "$PX_HOME/bin/pxc_native" ]; then
  exec "$PX_HOME/bin/pxc_native" "$@"
elif [ -x "$PX_HOME/bin/pxc_stage1" ]; then
  exec "$PX_HOME/bin/pxc_stage1" "$@"
else
  exec env -u LD_PRELOAD /system/bin/dalvikvm -Xmx512m -cp "$PX_HOME/stage0.dex" com.primx.px.PxCli runb "$PX_HOME/bin/pxc.pxb" "$@"
fi
W1
chmod 755 "$BIN_DIR/pxc"

cat << 'W2' > "$BIN_DIR/px-upgrade"
#!/system/bin/sh
set -e
PX_HOME="$HOME/.px-lang"
SRC="/storage/emulated/0/PX-lang/compiler/pxc.px"
echo "=== PX Self-Upgrade ==="
if command -v clang >/dev/null 2>&1 && [ -x "$PX_HOME/bin/pxc_native" -o -x "$PX_HOME/bin/pxc_stage1" ]; then
  CUR="$PX_HOME/bin/pxc_native"; [ ! -x "$CUR" ] && CUR="$PX_HOME/bin/pxc_stage1"
  if "$CUR" build "$SRC" "$PX_HOME/bin/pxc_new" || "$CUR" native "$SRC" "$PX_HOME/bin/pxc_new"; then
    chmod 755 "$PX_HOME/bin/pxc_new"
    [ -f "$PX_HOME/bin/pxc_native" ] && cp "$PX_HOME/bin/pxc_native" "$PX_HOME/bin/pxc_native.bak"
    mv "$PX_HOME/bin/pxc_new" "$PX_HOME/bin/pxc_native"
    echo "[OK] Native Stage-2 upgraded: $PX_HOME/bin/pxc_native"
    exit 0
  fi
fi
env -u LD_PRELOAD /system/bin/dalvikvm -Xmx512m -cp "$PX_HOME/stage0.dex" com.primx.px.PxCli pxb "$SRC" "$PX_HOME/bin/pxc.new.pxb"
[ -f "$PX_HOME/bin/pxc.pxb" ] && cp "$PX_HOME/bin/pxc.pxb" "$PX_HOME/bin/pxc.pxb.bak"
mv "$PX_HOME/bin/pxc.new.pxb" "$PX_HOME/bin/pxc.pxb"
echo "[OK] Upgraded: $PX_HOME/bin/pxc.pxb"
W2
chmod 755 "$BIN_DIR/px-upgrade"

echo "=== LIVE TEST ==="
pxc --help 2>&1 | head -n 30 || true
