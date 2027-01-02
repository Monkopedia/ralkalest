#!/bin/bash
# apps.sh <unsigned test build> <out folder> <key.p12> <F-Droid's base.apk>: everything the tests install, signed with a throwaway key. Needs the last
# release's source in old/.
set -euo pipefail
mkdir -p "$2"; OUT=$(realpath "$2"); KEY=$(realpath -m "$3"); BT=$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)
[ -f "$KEY" ] || keytool -genkeypair -keystore "$KEY" -storetype PKCS12 -storepass throwaway -alias proof -keyalg RSA -keysize 3072 -validity 3650 -dname "CN=Throwaway" 2>/dev/null
"${BT}apksigner" sign --ks "$KEY" --ks-pass pass:throwaway --alignment-preserved --v4-signing-enabled false --out "$OUT/test.apk" "$1"
"${BT}apksigner" verify "$OUT/test.apk"; "${BT}zipalign" -c -P 16 4 "$OUT/test.apk"
ci/stub.sh "$OUT/stub.apk" "$KEY"; for p in rouse:com.rousecontext fdroid:org.fdroid.fdroid browser:org.example.browser; do ci/stub.sh "$OUT/${p%%:*}.apk" "$KEY" "${p#*:}"; done
for p in rouse:com.rousecontext fdroid:org.fdroid.fdroid; do ci/stub.sh "$OUT/${p%%:*}-locked.apk" "$KEY" "${p#*:}" locked; done
# F-Droid's own app, for the test that compares where the toolbar at the bottom is.
"${BT}apksigner" sign --ks "$KEY" --ks-pass pass:throwaway --alignment-preserved --v4-signing-enabled false --out "$OUT/unchanged.apk" "$4"
ci/app/shelves/picker/make.sh "$OUT/picker.apk" "$KEY"; ci/app/update/make.sh "$OUT" "$KEY" "$(realpath "$4")"; ls -l "$OUT"
