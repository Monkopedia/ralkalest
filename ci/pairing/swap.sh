#!/bin/bash
# swap.sh <F-Droid's base.apk> <out dir> <keystore>: a trial, not a phone build.
# rebuilt.apk is F-Droid's Chromium 160 with its Java replaced by our own build of the same source (dex.tar.xz).
# original.apk is the same APK with F-Droid's own Java. Both are signed with a throwaway key, so they differ only in the dex.
set -euo pipefail
IN=$(realpath "$1"); mkdir -p "$2"; OUT=$(realpath "$2"); KS=$(realpath -m "$3"); HERE=$(realpath "$(dirname "$0")")
BT=$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1); T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
"${BT}aapt2" dump badging "$IN" | grep -E "^package: name='org.chromium.chrome.fdroid' versionCode='819506004'" || { echo "::error::not the APK this dex was built for"; exit 1; }
tar -C "$T" -xJf "$HERE/dex.tar.xz"; (cd "$T" && sha256sum -c "$HERE/dex.sha256")
[ -f "$KS" ] || { mkdir -p "$(dirname "$KS")"; keytool -genkeypair -keystore "$KS" -storetype PKCS12 -storepass throwaway -alias proof -keyalg RSA -keysize 3072 -validity 3650 -dname "CN=Throwaway" 2>/dev/null; }
for V in original rebuilt; do
  cp "$IN" "$T/a.apk"; zip -qd "$T/a.apk" 'META-INF/*.SF' 'META-INF/*.RSA' 'META-INF/MANIFEST.MF'
  [ $V = original ] || (cd "$T" && zip -q -0 -X a.apk classes.dex classes2.dex)
  "${BT}zipalign" -f -P 16 4 "$T/a.apk" "$T/b.apk"
  "${BT}apksigner" sign --ks "$KS" --ks-pass pass:throwaway --alignment-preserved --out "$OUT/$V.apk" "$T/b.apk"; rm -f "$OUT/$V.apk.idsig"
  "${BT}apksigner" verify "$OUT/$V.apk"; "${BT}zipalign" -c -P 16 4 "$OUT/$V.apk"; ls -l "$OUT/$V.apk"
done
