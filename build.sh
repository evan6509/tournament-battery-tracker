#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_JAR:=${ANDROID_HOME:-}/platforms/android-35/android.jar}"
: "${BUILD_TOOLS:=${ANDROID_HOME:-}/build-tools/35.0.0}"
: "${SIGNING_KEYSTORE:?Set SIGNING_KEYSTORE to a private Android signing keystore}"
: "${SIGNING_ALIAS:=tournament}"
qr_jar="$(bash scripts/qr-dependency.sh)"
mkdir -p build
rm -rf build/classes build/dex
mkdir -p build/classes build/dex
"$BUILD_TOOLS/aapt2" compile --dir res -o build/resources.zip
"$BUILD_TOOLS/aapt2" link -o build/base.apk -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
    --java build/generated build/resources.zip
javac --release 8 -classpath "$ANDROID_JAR:$qr_jar" -d build/classes $(find src build/generated -name '*.java' | sort)
# javac reads the verified JAR. Stage its bytecode alongside our compiled classes
# so D8 only receives class files, not a cached archive path.
unzip -q "$qr_jar" 'com/google/zxing/*.class' -d build/classes
"$BUILD_TOOLS/d8" --min-api 26 --lib "$ANDROID_JAR" --output build/dex $(find build/classes -name '*.class' | sort)
cp build/base.apk build/unaligned.apk
(cd build/dex && zip -q -X ../unaligned.apk classes*.dex)
mkdir -p build/assets
cp third_party/ZXing-{NOTICE,LICENSE}.txt build/assets/
(cd build && zip -q -X unaligned.apk assets/ZXing-{NOTICE,LICENSE}.txt)
"$BUILD_TOOLS/zipalign" -f 4 build/unaligned.apk build/aligned.apk
"$BUILD_TOOLS/apksigner" sign --ks "$SIGNING_KEYSTORE" --ks-key-alias "$SIGNING_ALIAS" --out build/Tournament-Battery.apk build/aligned.apk
"$BUILD_TOOLS/apksigner" verify --verbose build/Tournament-Battery.apk
