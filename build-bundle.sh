#!/usr/bin/env bash
# Builds the Google Play app bundle (.aab) from the parts that build.sh made.
# Run ./build.sh first. Needs bundletool (https://github.com/google/bundletool, Apache 2.0).
# Settings (override with environment variables):
#   ANDROID_JAR     the same android.jar that build.sh used
#   BUNDLETOOL_JAR  path to bundletool-all-<version>.jar
#   BUNDLE_ABIS     phone types in the bundle; Play gives each phone only its own
# The bundle comes out unsigned. Sign it with your private upload key (never kept in this repository):
#   jarsigner -keystore <upload.jks> build/RoadRage-<version>.aab <alias>
set -euo pipefail
cd "$(dirname "$0")"
ANDROID_JAR="${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}"
BUNDLETOOL_JAR="${BUNDLETOOL_JAR:-$HOME/dl/libs/bundletool-all.jar}"
BUNDLE_ABIS="${BUNDLE_ABIS:-arm64-v8a armeabi-v7a x86_64}"
OUT=build
VERSION=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)
AAB="$OUT/RoadRage-$VERSION.aab"
[ -d "$OUT/dex" ] && [ -f "$OUT/res/res.zip" ] || { echo "Run ./build.sh first"; exit 1; }

echo "== Resources in Play's format"
rm -rf "$OUT/bundle" && mkdir -p "$OUT/bundle/base"/{manifest,dex,lib}
aapt2 link --proto-format -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
  -A assets -o "$OUT/bundle/proto.apk" "$OUT/res/res.zip"
(cd "$OUT/bundle/base" && unzip -q ../proto.apk)
mv "$OUT/bundle/base/AndroidManifest.xml" "$OUT/bundle/base/manifest/"

echo "== Code and native libraries"
cp "$OUT"/dex/classes*.dex "$OUT/bundle/base/dex/"
for abi in $BUNDLE_ABIS; do
  mkdir -p "$OUT/bundle/base/lib/$abi"
  cp "$OUT"/libs/tensorflow-lite-2.16.1/jni/$abi/*.so "$OUT/bundle/base/lib/$abi/"
done
rm -f "$OUT/bundle/base.zip"
(cd "$OUT/bundle/base" && zip -q -X -r ../base.zip .)

echo "== Bundle"
rm -f "$AAB"
java -jar "$BUNDLETOOL_JAR" build-bundle --modules="$OUT/bundle/base.zip" --output="$AAB"
java -jar "$BUNDLETOOL_JAR" validate --bundle="$AAB" > /dev/null
echo "Built $AAB (unsigned)"
