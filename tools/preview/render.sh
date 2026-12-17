#!/usr/bin/env bash
# Renders the game screen to PNGs on a desktop JVM (no phone or emulator needed).
# Usage: tools/preview/render.sh [out-dir]
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT=${1:-build/preview}
B=build/preview-classes
rm -rf "$B" && mkdir -p "$B" "$OUT"
SRC=$(find src/app/roadrage/core -name '*.java')
A=src/app/roadrage/android
VIEWS="$A/GameView.java $A/DemoTraffic.java $A/Skin.java $A/Scene.java $A/Buttons.java $A/MenuView.java $A/GarageView.java"
javac -nowarn -encoding UTF-8 -d "$B" $(find tools/preview/shim -name '*.java') $(find tools/preview/src -name '*.java') $SRC $VIEWS
java -Djava.awt.headless=true -cp "$B" app.roadrage.android.Preview "$OUT"
