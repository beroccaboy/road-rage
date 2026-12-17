#!/usr/bin/env bash
# Downloads the two bundled third-party parts, which are left out of the source zip to keep it small.
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p libs assets
M=https://repo.maven.apache.org/maven2/org/tensorflow
curl -fsSLo libs/tensorflow-lite-2.16.1.aar $M/tensorflow-lite/2.16.1/tensorflow-lite-2.16.1.aar
curl -fsSLo libs/tensorflow-lite-api-2.16.1.aar $M/tensorflow-lite-api/2.16.1/tensorflow-lite-api-2.16.1.aar
curl -fsSLo assets/vehicle_detector.tflite \
  https://storage.googleapis.com/download.tensorflow.org/models/tflite/task_library/object_detection/android/lite-model_efficientdet_lite1_detection_metadata_1.tflite
sha256sum -c deps.sha256
