#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

AJ=/usr/lib/android-sdk/platforms/android-23/android.jar
BT=/usr/lib/android-sdk/build-tools/debian
OUT=build/zvmusic-v1.59.apk

rm -rf build
mkdir -p build/classes build/dex build/gen

"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$AJ" --manifest AndroidManifest.xml \
     -R build/res.zip -A assets --auto-add-overlay --java build/gen

javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$AJ" -classpath "$AJ" \
      -d build/classes $(find src build/gen -name '*.java')
java -cp tools/r8.jar com.android.tools.r8.D8 --min-api 21 --lib "$AJ" \
     --output build/dex $(find build/classes -name '*.class')

(cd build/dex && zip -q -j -0 ../base.apk classes.dex)
"$BT/zipalign" -f -p 4 build/base.apk build/aligned.apk

if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
    -alias zvmusic -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=ZVMusic Debug,O=XiaoRuan,C=CN"
fi
"$BT/apksigner" sign --ks debug.keystore --ks-key-alias zvmusic \
  --ks-pass pass:android --key-pass pass:android --min-sdk-version 21 \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled false \
  --out "$OUT" build/aligned.apk

"$BT/apksigner" verify --verbose "$OUT"
"$BT/aapt2" dump badging "$OUT" | head -3 || true
echo "OK: $OUT"
