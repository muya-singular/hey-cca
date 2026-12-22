#!/usr/bin/env bash
# Downloads the Apache-2.0 sherpa-onnx keyword model and checks the phrase files against it.
set -euo pipefail
cd "$(dirname "$0")/.."
NAME=sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01
SHA256=f170013b4716e41b62b9bfd809687c207cef798ef9bc6534d524e17af9b6561a
ASSETS=app/src/main/assets/wakeword
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
curl -fsSL --retry 3 -o "$WORK/model.tar.bz2" \
  "https://github.com/k2-fsa/sherpa-onnx/releases/download/kws-models/$NAME.tar.bz2"
echo "$SHA256  $WORK/model.tar.bz2" | sha256sum -c -
tar -xjf "$WORK/model.tar.bz2" -C "$WORK"
mkdir -p "$ASSETS/model"
for part in encoder decoder joiner; do
  cp "$WORK/$NAME/$part-epoch-12-avg-2-chunk-16-left-64.onnx" "$ASSETS/model/$part.onnx"
done
cp "$WORK/$NAME/tokens.txt" "$ASSETS/model/tokens.txt"

# One keyword per line, and every token must exist in the model, or the engine cannot hear it.
awk 'NR==FNR { known[$1]=1; next }
     { if (NF < 2 || $NF !~ /^@[A-Z_]+$/) { print FILENAME ": bad line: " $0; bad=1 }
       for (i=1; i<NF; i++) if (!($i in known)) { print FILENAME ": unknown token " $i; bad=1 } }
     END { exit bad }' "$ASSETS/model/tokens.txt" "$ASSETS"/*.txt
echo "Wake phrases are valid for this model."
