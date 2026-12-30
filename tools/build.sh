#!/bin/bash
# Build an APK. Usage: build.sh <in.apk> <out.apk> <keystore>|unsigned [--harness]
# A keystore here is a throwaway for tests, made if missing. Phone builds are "unsigned": the release key signs them in phone.yml.
# Needs ANDROID_HOME. PACKAGE and LABEL can be overridden.
set -euo pipefail
IN=$(realpath "$1"); OUT=$(realpath -m "$2"); KS=$3; [ "$KS" = unsigned ] || KS=$(realpath -m "$KS"); shift 3
PACKAGE=${PACKAGE:-com.monkopedia.ralkalest}; LABEL=${LABEL:-Ralkalest}
cd "$(dirname "$0")/.."
BT=$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)
T=$(mktemp -d); mkdir -p "$(dirname "$OUT")"
if [ "$KS" != unsigned ] && [ ! -f "$KS" ]; then
  echo "making a new throwaway signing key"
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -keystore "$KS" -storetype PKCS12 -storepass throwaway -alias proof -keyalg RSA -keysize 3072 \
    -validity 3650 -dname "CN=Ralkalest throwaway proof key" 2>/dev/null
fi
gradle -q --console=plain :agent:dex :repack:installDist 2>&1 | grep -vE "^\s+at |kotlin.?[mM]etadata|kotlin metadata|internal.xb4|^$" || true
[ -s agent/build/dex/agentDex/classes.dex ] && [ -x repack/build/install/repack/bin/repack ]
repack/build/install/repack/bin/repack "$IN" "$T/a.apk" "$PACKAGE" "$LABEL" agent/build/dex/bootDex agent/build/dex/agentDex "$@"
"${BT}zipalign" -f -P 16 4 "$T/a.apk" "$T/b.apk"
if [ "$KS" = unsigned ]; then cp "$T/b.apk" "$OUT"; else
  "${BT}apksigner" sign --ks "$KS" --ks-pass pass:throwaway --alignment-preserved --out "$OUT" "$T/b.apk"
  "${BT}apksigner" verify --print-certs "$OUT" 2>/dev/null
fi
"${BT}zipalign" -c -P 16 4 "$OUT" && echo "aligned"
"${BT}aapt2" dump badging "$OUT" | grep -E '^(package|sdk|target|application-label:|launchable|native)' || true
ls -l "$OUT"; sha256sum "$OUT"; rm -rf "$T"
