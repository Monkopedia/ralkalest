#!/bin/bash
# make.sh <F-Droid's base.apk> <out.apk> <keystore>: the app with our own build of Chromium's Java, for tests only. It has the
# harness in it and is signed with a throwaway key.
set -euo pipefail
HERE=$(dirname "$(realpath "$0")"); BT=$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1); mkdir -p "$(dirname "$2")"
"${BT}aapt2" dump badging "$1" | grep -E "^package: name='org.chromium.chrome.fdroid' versionCode='819506004'" || { echo "::error::not the APK this was built for"; exit 1; }
python3 "$HERE/app.py" unpack "$1" "$HERE/app.zst" "$2.unsigned"
[ -f "$3" ] || { mkdir -p "$(dirname "$3")"; keytool -genkeypair -keystore "$3" -storetype PKCS12 -storepass throwaway -alias proof -keyalg RSA -keysize 3072 -validity 3650 -dname "CN=Throwaway" 2>/dev/null; }
"${BT}apksigner" sign --ks "$3" --ks-pass pass:throwaway --alignment-preserved --out "$2" "$2.unsigned"; rm -f "$2.unsigned" "$2.idsig"
"${BT}apksigner" verify "$2"; "${BT}zipalign" -c -P 16 4 "$2"; "${BT}aapt2" dump badging "$2" | grep "^package:"; ls -l "$2"
