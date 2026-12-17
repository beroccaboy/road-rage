#!/usr/bin/env bash
# Downloads the bundled third-party parts, which are left out of the source zip to keep it small.
# LiteRT is TensorFlow Lite's new name (same org.tensorflow.lite classes); 1.4.0 is built for
# phones with 16 KB memory pages, which Google Play requires.
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p libs assets
M=https://dl.google.com/android/maven2/com/google/ai/edge/litert
curl -fsSLo libs/litert-1.4.0.aar $M/litert/1.4.0/litert-1.4.0.aar
curl -fsSLo libs/litert-api-1.4.0.aar $M/litert-api/1.4.0/litert-api-1.4.0.aar
curl -fsSLo assets/vehicle_detector.tflite \
  https://storage.googleapis.com/download.tensorflow.org/models/tflite/task_library/object_detection/android/lite-model_efficientdet_lite1_detection_metadata_1.tflite
sha256sum -c deps.sha256
