#!/bin/bash
# stub.sh <out.apk> <key.p12> [package name] [locked]: the stand-in for an AI app, or with another name for Rouse Context an F-Droid app or another browser, signed with the test build's throwaway key. A locked one doesn't let others open it.
set -e
T=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1); J=$(ls -d "$ANDROID_HOME"/platforms/android-* | sort -V | tail -1)/android.jar
D=$(mktemp -d); cd "$(dirname "$0")/stub"
"$T/aapt2" compile --dir res -o "$D/res.zip"
case "$3" in org.fdroid.fdroid) M=fdroid.xml ;; org.example.browser) M=browser.xml ;; *) M=AndroidManifest.xml ;; esac
[ "$4" = locked ] && sed 's/android:exported="true"/& android:permission="com.monkopedia.ralkalest.NOBODY"/' $M > "$D/locked.xml" && M="$D/locked.xml"
"$T/aapt2" link -I "$J" --manifest "$M" ${3:+--rename-manifest-package "$3" --rename-resources-package "$3"} -o "$D/u.apk" "$D/res.zip"
"$T/zipalign" -f 4 "$D/u.apk" "$D/a.apk"
"$T/apksigner" sign --ks "$2" --ks-pass pass:throwaway --out "$1" "$D/a.apk"; rm -rf "$D"; ls -l "$1"
