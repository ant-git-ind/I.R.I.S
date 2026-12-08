#!/usr/bin/env bash
# Downloads the two neural-net models into the APK's assets (YuNet face detector + SFace recogniser).
set -e
DIR="$(cd "$(dirname "$0")" && pwd)/app/src/main/assets/models"
mkdir -p "$DIR"
get() { # name url1 url2
  local name=$1; shift
  for url in "$@"; do
    echo "Downloading $name from $url"
    if curl -fsSL --retry 3 -o "$DIR/$name" "$url" && [ "$(wc -c < "$DIR/$name")" -gt 100000 ]; then return 0; fi
  done
  echo "FAILED to download $name" >&2; rm -f "$DIR/$name"; return 1
}
get face_detection_yunet_2023mar.onnx \
  https://github.com/opencv/opencv_zoo/raw/main/models/face_detection_yunet/face_detection_yunet_2023mar.onnx \
  https://huggingface.co/opencv/face_detection_yunet/resolve/main/face_detection_yunet_2023mar.onnx
get face_recognition_sface_2021dec.onnx \
  https://github.com/opencv/opencv_zoo/raw/main/models/face_recognition_sface/face_recognition_sface_2021dec.onnx \
  https://huggingface.co/opencv/face_recognition_sface/resolve/main/face_recognition_sface_2021dec.onnx
ls -la "$DIR"
