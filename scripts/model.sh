#!/usr/bin/env bash
# Holt das Sprachmodell (Whisper small, MIT-Lizenz) in die App. Mit rund 360 MB ist es für Git zu groß.
# Die Prüfsummen stellen sicher, dass es immer genau dieses Modell ist.
set -euo pipefail
OUT=app/src/main/assets/model
sums() { cat <<S
4cbe7b22fa9026b843b60a68640c747de05bafb1a11b57edc0e66c232d9f33a9  $OUT/encoder.onnx
acad50b5c782696e91b55914cc5ab4f756f1532f76e22aa6fc615f39fb69a8ee  $OUT/decoder.onnx
b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126  $OUT/tokens.txt
S
}
if ! sums | sha256sum -c --quiet 2>/dev/null; then
  mkdir -p "$OUT" build/model
  curl -fsSL --retry 5 -o build/model.tar.bz2 https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-small.tar.bz2
  tar xf build/model.tar.bz2 -C build/model --strip-components=1
  mv build/model/small-encoder.int8.onnx "$OUT/encoder.onnx"; mv build/model/small-decoder.int8.onnx "$OUT/decoder.onnx"; mv build/model/small-tokens.txt "$OUT/tokens.txt"
  rm -rf build/model build/model.tar.bz2
fi
sums | sha256sum -c
