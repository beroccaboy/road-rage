#!/usr/bin/env bash
# Makes the Google Play store art from the game's own drawing code, on a desktop JVM:
#   icon-512.png, feature-1024x500.png and 16:9 phone screenshots (1920x1080).
# Usage: tools/store/make-store-art.sh [out-dir]
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT=${1:-build/store}
B=build/store-classes
rm -rf "$B" "$OUT/shots" && mkdir -p "$B" "$OUT/shots"
A=src/app/roadrage/android
VIEWS="$A/GameView.java $A/DemoTraffic.java $A/Skin.java $A/Scene.java $A/Buttons.java $A/MenuView.java $A/GarageView.java"
javac -nowarn -encoding UTF-8 -d "$B" $(find tools/preview/shim -name '*.java') $(find tools/preview/src -name '*.java') \
  $(find src/app/roadrage/core -name '*.java') $VIEWS
java -Djava.awt.headless=true -Dicon.size=768 -cp "$B" app.roadrage.android.StoreArt "$OUT"
java -Djava.awt.headless=true -Dpreview.size=1920x1080 -Dpreview.inset=0 -cp "$B" app.roadrage.android.Preview "$OUT/all"
# Play shows up to 8; these tell the story in order.
i=1
for n in 8-menu 1-play 2-catch-b 3-golden 6-results; do
  cp "$OUT/all/$n.png" "$OUT/shots/$i-$n.png"; i=$((i + 1))
done
echo "Store art in $OUT"
