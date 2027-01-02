#!/bin/bash
# make.sh <folder with the rebuilt test.apk> <key.p12> <F-Droid's base.apk>: what the update test installs, all signed with the same throwaway key.
#   old.apk      the release itself, proof-a-16, with its signature replaced and nothing else
#   oldh.apk     the same source with the tests' stand-in for Rouse, so that an AI can use it
#   higher.apk   the rebuilt app with a version code one higher
set -euo pipefail
OUT=$1; KEY=$2; BASE=$3; HERE=$(dirname "$(realpath "$0")"); BT=$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)
CERT=7cc8d2d568eb3d20a5e190e77baa97b3bde80782dd2576f29088a16c4ce47850; T=$(mktemp -d)
sign() { "${BT}apksigner" sign --ks "$KEY" --ks-pass pass:throwaway --alignment-preserved --v4-signing-enabled false --out "$2" "$1"; "${BT}aapt2" dump badging "$2" | grep "^package:"; }
curl -fsSL -o "$T/release.apk" "https://github.com/$GITHUB_REPOSITORY/releases/download/proof-a-16/ralkalest-proof-a.apk"
grep -q "certificate SHA-256 digest: $CERT" <<< "$("${BT}apksigner" verify --print-certs "$T/release.apk")" || { echo "::error::proof-a-16 isn't signed with the release key"; exit 1; }
sign "$T/release.apk" "$OUT/old.apk"
(cd old && tools/build.sh "$BASE" "$OUT/oldh.apk" "$KEY" --harness)
python3 "$HERE/higher.py" "$OUT/test.apk" "$T/higher.apk"; "${BT}zipalign" -f -P 16 4 "$T/higher.apk" "$T/aligned.apk"; sign "$T/aligned.apk" "$OUT/higher.apk"; rm -rf "$T"
