#!/usr/bin/env bash
# 不用 Gradle，直接用 Android SDK build-tools 打包签名 APK。
# 需要：JDK 17、Android SDK（platforms;android-36 + build-tools;36.0.0）、bundletool.jar（打 AAB 用）
# 产出：jumpTo.apk（直接安装）+ jumpTo.aab（Google Play 上架，target API 36）
# SDK 路径：优先 $ANDROID_SDK_ROOT，其次 ~/workspace/tools/android-sdk
set -euo pipefail

cd "$(dirname "$0")"
# 优先用工作区里持久保存的 JDK（系统 apt 装的会随环境重置消失）
if [ -x "$HOME/workspace/tools/jdk17/bin/javac" ]; then
  export JAVA_HOME="$HOME/workspace/tools/jdk17"
  export PATH="$JAVA_HOME/bin:$PATH"
fi
SDK="${ANDROID_SDK_ROOT:-$HOME/workspace/tools/android-sdk}"
SDK_VER="${SDK_VER:-36}"
BT="$SDK/build-tools/$SDK_VER.0.0"
ANDROID_JAR="$SDK/platforms/android-$SDK_VER/android.jar"
BUNDLETOOL="${BUNDLETOOL:-$HOME/workspace/tools/bundletool.jar}"
APP_DIR="app/src/main"
BUILD="build"
OUT="jumpTo.apk"
KEYSTORE="jumpTo-release.keystore"
# 签名密码通过环境变量传入，不要写进代码仓库：
#   JUMPTO_KS_PASS=你的密码 ./build.sh
# keystore 文件不要外发/不要提交到 Git，以后出新版必须用同一个 keystore 签名。
KS_PASS="${JUMPTO_KS_PASS:-}"
if [ -z "$KS_PASS" ]; then
  echo "请先设置签名密码：JUMPTO_KS_PASS=你的密码 ./build.sh" >&2
  exit 1
fi

rm -rf "$BUILD"
mkdir -p "$BUILD/classes" "$BUILD/dex" "$BUILD/gen"

echo "== 编译资源 =="
"$BT/aapt2" compile --dir "$APP_DIR/res" -o "$BUILD/compiled-res.zip"
"$BT/aapt2" link \
  -o "$BUILD/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$APP_DIR/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  "$BUILD/compiled-res.zip"

echo "== 编译 Java =="
find "$APP_DIR/java" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 \
  -bootclasspath "$ANDROID_JAR" \
  -classpath "$ANDROID_JAR" \
  -d "$BUILD/classes" \
  @"$BUILD/sources.txt"

echo "== 转 dex =="
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 \
  --output "$BUILD/dex" \
  $(find "$BUILD/classes" -name '*.class')

(cd "$BUILD/dex" && zip -q "../unsigned.apk" classes.dex)

echo "== 对齐 + 签名 =="
"$BT/zipalign" -f 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"

if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" -alias jumpto \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=jumpTo, O=Logan, C=AU"
fi

"$BT/apksigner" sign \
  --ks "$KEYSTORE" --ks-key-alias jumpto \
  --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --out "$OUT" "$BUILD/aligned.apk"


echo "== 打 AAB（Google Play） =="
if [ -f "$BUNDLETOOL" ]; then
  "$BT/aapt2" link --proto-format \
    -o "$BUILD/base-proto.apk" \
    -I "$ANDROID_JAR" \
    --manifest "$APP_DIR/AndroidManifest.xml" \
    --java "$BUILD/gen" \
    "$BUILD/compiled-res.zip"
  rm -rf "$BUILD/proto" "$BUILD/module"
  mkdir -p "$BUILD/proto" "$BUILD/module/manifest" "$BUILD/module/dex"
  (cd "$BUILD/proto" && unzip -q "../base-proto.apk")
  cp "$BUILD/proto/AndroidManifest.xml" "$BUILD/module/manifest/"
  cp "$BUILD/proto/resources.pb" "$BUILD/module/"
  cp -r "$BUILD/proto/res" "$BUILD/module/"
  cp "$BUILD/dex/classes.dex" "$BUILD/module/dex/"
  (cd "$BUILD/module" && zip -qr "../base.zip" .)
  java -jar "$BUNDLETOOL" build-bundle \
    --modules="$BUILD/base.zip" \
    --output="jumpTo.aab" \
    --overwrite
  jarsigner -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" \
    jumpTo.aab jumpto >/dev/null
  jarsigner -verify jumpTo.aab >/dev/null && echo "AAB 签名验证通过"
  ls -lh jumpTo.aab
else
  echo "未找到 bundletool.jar，跳过 AAB（上架 Play 需要 AAB）"
fi

echo "== 验证 =="
"$BT/apksigner" verify --verbose "$OUT" | head -8
"$BT/aapt2" dump badging "$OUT" | head -6
ls -lh "$OUT"
echo "OK: $OUT"
