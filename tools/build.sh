#!/usr/bin/env bash
# Compila a Forja de APK sem Gradle: aapt2 + javac + d8 + zipalign + apksigner.
# 1) template WebView -> app/assets/template.apk (embutido no gerador)
# 2) app gerador assinado -> dist/forja-de-apk-v<versão>.apk
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SDK="${ANDROID_HOME:-$HOME/workspace/.toolchains/android-sdk}"
BT="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/35.0.0}"
PLATFORM="${ANDROID_PLATFORM:-$SDK/platforms/android-35/android.jar}"
export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/.toolchains/jdk21}"
export PATH="$JAVA_HOME/bin:$PATH"
VERSION_NAME="${VERSION_NAME:-2.0.8}"
VERSION_CODE="${VERSION_CODE:-10}"
BUILD="$ROOT/build"
KEYSTORE="$ROOT/.signing/forja-sem-nome.keystore"

for tool in aapt2 d8 zipalign apksigner; do
  test -x "$BT/$tool" || { echo "Ferramenta ausente: $BT/$tool" >&2; exit 1; }
done
test -f "$PLATFORM" || { echo "android.jar ausente: $PLATFORM" >&2; exit 1; }

build_unsigned() {
  # $1 = pasta do módulo (AndroidManifest.xml, res/, assets/, java/), $2 = apk de saída
  local module="$1" out="$2"
  local work="$BUILD/$(basename "$module")"
  rm -rf "$work"
  mkdir -p "$work/compiled-res" "$work/classes" "$work/dex"
  "$BT/aapt2" compile --dir "$module/res" -o "$work/compiled-res/resources.zip"
  "$BT/aapt2" link \
    -o "$work/base.apk" \
    -I "$PLATFORM" \
    --manifest "$module/AndroidManifest.xml" \
    -A "$module/assets" \
    --min-sdk-version 26 \
    --target-sdk-version 35 \
    "$work/compiled-res/resources.zip"
  find "$module/java" -name '*.java' -print0 |
    xargs -0 javac -encoding UTF-8 -source 17 -target 17 -classpath "$PLATFORM" -d "$work/classes"
  "$BT/d8" --lib "$PLATFORM" --min-api 26 --output "$work/dex" \
    $(find "$work/classes" -name '*.class' -print)
  cp "$work/base.apk" "$out"
  (cd "$work/dex" && zip -q "$out" classes.dex)
}

mkdir -p "$BUILD" "$ROOT/dist" "$ROOT/app/assets" "$(dirname "$KEYSTORE")"

# ícones do launcher (gerados, fora do repositório)
if [ ! -f "$ROOT/app/res/mipmap-xxxhdpi/ic_launcher.png" ] \
   || [ ! -f "$ROOT/runtime/res/mipmap-xxxhdpi/ic_launcher.png" ]; then
  python3 "$ROOT/tools/make-icons.py"
fi

echo "== Template WebView =="
build_unsigned "$ROOT/runtime" "$BUILD/template-raw.apk"
"$BT/zipalign" -f -p 4 "$BUILD/template-raw.apk" "$ROOT/app/assets/template.apk"
"$BT/aapt2" dump badging "$ROOT/app/assets/template.apk" | sed -n '1,4p'

# fontes do runtime embutidas para exportar projeto Gradle
cp "$ROOT/runtime/java/br/com/forja/runtime/MainActivity.java" "$ROOT/app/assets/runtime-main.txt"
cp "$ROOT/runtime/java/br/com/forja/runtime/ReminderReceiver.java" "$ROOT/app/assets/runtime-receiver.txt"

echo "== App gerador =="
build_unsigned "$ROOT/app" "$BUILD/forja-raw.apk"
"$BT/zipalign" -f -p 4 "$BUILD/forja-raw.apk" "$BUILD/forja-aligned.apk"

if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass forja-apk-local -keypass forja-apk-local \
    -alias forja \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Forja de APK,O=Forja de APK,C=BR" >/dev/null
  chmod 600 "$KEYSTORE"
fi

FINAL="$ROOT/dist/forja-de-apk-v$VERSION_NAME.apk"
"$BT/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass pass:forja-apk-local \
  --key-pass pass:forja-apk-local \
  --out "$FINAL" \
  "$BUILD/forja-aligned.apk"

"$BT/apksigner" verify --verbose "$FINAL"
"$BT/aapt2" dump badging "$FINAL" | grep -E "^package|launchable-activity|application:|uses-permission|sdkVersion|targetSdkVersion"
echo "APK gerado: $FINAL"
ls -lh "$FINAL"
