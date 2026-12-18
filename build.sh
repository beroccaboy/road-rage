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
VERSION_CODE=$(sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' AndroidManifest.xml)
APK="$OUT/RoadRage-$VERSION-debug.apk"
SURVEY_APK="$OUT/RoadRageSurvey-$VERSION-debug.apk"
rm -rf "$OUT" && mkdir -p "$OUT"/{res,gen,classes,dex,libs,apk}

echo "== Core tests"
mkdir -p "$OUT/test"
javac -nowarn -d "$OUT/test" $(find src/app/roadrage/core test -name '*.java') src/app/roadrage/android/FrameConverter.java \
  src/app/roadrage/android/SurveyStore.java
java -cp "$OUT/test" app.roadrage.core.CoreTests
java -cp "$OUT/test" app.roadrage.android.FrameConverterTest
java -cp "$OUT/test" app.roadrage.android.SurveyStoreTest

echo "== Unpack LiteRT (TensorFlow Lite)"
for aar in libs/*.aar; do
  name=$(basename "$aar" .aar)
  mkdir -p "$OUT/libs/$name" && unzip -q -o "$aar" -d "$OUT/libs/$name"
done
CP=$(ls "$OUT"/libs/*/classes.jar | tr '\n' ':')

echo "== Resources"
aapt2 compile --dir res -o "$OUT/res/res.zip"
aapt2 link -I "$ANDROID_JAR" --manifest AndroidManifest.xml --java "$OUT/gen" --emit-ids "$OUT/ids.txt" \
  -A assets -o "$OUT/apk/base.apk" "$OUT/res/res.zip"
# The colour survey is a separate test app built from the same code and resources. Its resource
# ids are pinned to the game's, so the one compiled R class serves both (checked below).
mkdir -p "$OUT/survey/gen"
sed -e "s/VERSION_CODE/$VERSION_CODE/" -e "s/VERSION_NAME/$VERSION/" AndroidManifest-survey.xml > "$OUT/survey/AndroidManifest.xml"
sed 's/^app\.roadrage:/app.roadrage.survey:/' "$OUT/ids.txt" > "$OUT/survey/ids.txt"
aapt2 link -I "$ANDROID_JAR" --manifest "$OUT/survey/AndroidManifest.xml" --java "$OUT/survey/gen" \
  --custom-package app.roadrage --stable-ids "$OUT/survey/ids.txt" \
  -A assets -o "$OUT/apk/survey-base.apk" "$OUT/res/res.zip"
cmp -s "$OUT/gen/app/roadrage/R.java" "$OUT/survey/gen/app/roadrage/R.java" \
  || { echo "Survey resource ids differ from the game's"; exit 1; }

echo "== Compile"
javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 -bootclasspath "$ANDROID_JAR" -classpath "$CP" \
  -d "$OUT/classes" $(find src "$OUT/gen" -name '*.java')

echo "== Dex"
# D8 from r8.jar, or the d8 tool from the Android SDK build-tools when r8.jar isn't there.
if [ -f "$R8_JAR" ]; then D8=(java -cp "$R8_JAR" com.android.tools.r8.D8); else D8=(d8); fi
"${D8[@]}" --release --min-api "$MIN_SDK" --lib "$ANDROID_JAR" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') "$OUT"/libs/*/classes.jar

echo "== Package"
mkdir -p "$OUT/native/lib"
for abi in $ABIS; do
  mkdir -p "$OUT/native/lib/$abi"
  cp "$OUT"/libs/litert-1.4.0/jni/$abi/*.so "$OUT/native/lib/$abi/"
done
# A throwaway debug key, made on first build and never shared. A release build needs a new, private key.
if [ ! -f keystore/debug.jks ]; then
  mkdir -p keystore
  keytool -genkeypair -keystore keystore/debug.jks -storepass android -keypass android -alias roadrage \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Road Rage debug" >/dev/null
fi
# -P 16 lines native libraries up on 16 KB pages; older zipalign (before build-tools 35) lacks it.
if zipalign 2>&1 | grep -q -- '-P'; then PAGE=(-P 16); else PAGE=(); fi
pack() { # base.apk out.apk
  local name; name=$(basename "$2" .apk)
  cp "$1" "$OUT/apk/$name-unsigned.apk"
  (cd "$OUT/dex" && zip -q -X "../apk/$name-unsigned.apk" classes*.dex)
  (cd "$OUT/native" && zip -q -X -r "../apk/$name-unsigned.apk" lib)
  zipalign -f "${PAGE[@]}" -p 4 "$OUT/apk/$name-unsigned.apk" "$OUT/apk/$name-aligned.apk"
  apksigner sign --ks keystore/debug.jks --ks-pass pass:android --key-pass pass:android \
    --out "$2" "$OUT/apk/$name-aligned.apk"
  apksigner verify "$2"
}
pack "$OUT/apk/base.apk" "$APK"
pack "$OUT/apk/survey-base.apk" "$SURVEY_APK"
echo "Built $SURVEY_APK"
echo "Built $APK"
