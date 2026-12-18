#!/usr/bin/env bash
# Builds Road Rage without Gradle, using only free tools:
#   aapt2, zipalign, apksigner and an Android platform android.jar (API 23 or later),
#   javac (JDK 11+), and D8 from Google's r8.jar.
# Settings (override with environment variables):
#   ANDROID_JAR  path to android.jar (default: Debian/Ubuntu android-sdk-platform-23 package)
#   R8_JAR       path to r8.jar (https://storage.googleapis.com/r8-releases/raw/8.5.35/r8.jar)
set -euo pipefail
cd "$(dirname "$0")"
ANDROID_JAR="${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}"
R8_JAR="${R8_JAR:-$HOME/dl/libs/r8.jar}"
# Phone types to include. arm64-v8a covers almost every phone from the last several years.
# Add x86_64 for a PC emulator, armeabi-v7a for old 32-bit phones (each makes the APK bigger).
ABIS="${ABIS:-arm64-v8a}"
OUT=build
# The version lives in one place, AndroidManifest.xml.
MIN_SDK=$(sed -n 's/.*android:minSdkVersion="\([0-9]*\)".*/\1/p' AndroidManifest.xml)
VERSION=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)
APK="$OUT/RoadRage-$VERSION-debug.apk"
rm -rf "$OUT" && mkdir -p "$OUT"/{res,gen,classes,dex,libs,apk}

echo "== Core tests"
mkdir -p "$OUT/test"
javac -nowarn -d "$OUT/test" $(find src/app/roadrage/core test -name '*.java') src/app/roadrage/android/FrameConverter.java
java -cp "$OUT/test" app.roadrage.core.CoreTests
java -cp "$OUT/test" app.roadrage.android.FrameConverterTest

echo "== Unpack LiteRT (TensorFlow Lite)"
for aar in libs/*.aar; do
  name=$(basename "$aar" .aar)
  mkdir -p "$OUT/libs/$name" && unzip -q -o "$aar" -d "$OUT/libs/$name"
done
CP=$(ls "$OUT"/libs/*/classes.jar | tr '\n' ':')

echo "== Resources"
aapt2 compile --dir res -o "$OUT/res/res.zip"
aapt2 link -I "$ANDROID_JAR" --manifest AndroidManifest.xml --java "$OUT/gen" \
  -A assets -o "$OUT/apk/base.apk" "$OUT/res/res.zip"

echo "== Compile"
javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 -bootclasspath "$ANDROID_JAR" -classpath "$CP" \
  -d "$OUT/classes" $(find src "$OUT/gen" -name '*.java')

echo "== Dex"
# D8 from r8.jar, or the d8 tool from the Android SDK build-tools when r8.jar isn't there.
if [ -f "$R8_JAR" ]; then D8=(java -cp "$R8_JAR" com.android.tools.r8.D8); else D8=(d8); fi
"${D8[@]}" --release --min-api "$MIN_SDK" --lib "$ANDROID_JAR" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') "$OUT"/libs/*/classes.jar

echo "== Package"
cp "$OUT/apk/base.apk" "$OUT/apk/unsigned.apk"
(cd "$OUT/dex" && zip -q -X "../apk/unsigned.apk" classes*.dex)
mkdir -p "$OUT/native/lib"
for abi in $ABIS; do
  mkdir -p "$OUT/native/lib/$abi"
  cp "$OUT"/libs/litert-1.4.0/jni/$abi/*.so "$OUT/native/lib/$abi/"
done
(cd "$OUT/native" && zip -q -X -r "../apk/unsigned.apk" lib)
# -P 16 lines native libraries up on 16 KB pages; older zipalign (before build-tools 35) lacks it.
if zipalign 2>&1 | grep -q -- '-P'; then PAGE=(-P 16); else PAGE=(); fi
zipalign -f "${PAGE[@]}" -p 4 "$OUT/apk/unsigned.apk" "$OUT/apk/aligned.apk"
# A throwaway debug key, made on first build and never shared. A release build needs a new, private key.
if [ ! -f keystore/debug.jks ]; then
  mkdir -p keystore
  keytool -genkeypair -keystore keystore/debug.jks -storepass android -keypass android -alias roadrage \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Road Rage debug" >/dev/null
fi
apksigner sign --ks keystore/debug.jks --ks-pass pass:android --key-pass pass:android \
  --out "$APK" "$OUT/apk/aligned.apk"
apksigner verify "$APK"
echo "Built $APK"
