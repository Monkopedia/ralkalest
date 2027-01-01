#!/bin/bash
# make.sh <out.apk> <key.p12>: the stand-in file picker
set -e; cd "$(dirname "$0")"; T=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1); J=$(ls -d "$ANDROID_HOME"/platforms/android-3[5-9] | sort -V | tail -1)/android.jar; W=$(mktemp -d)
javac -nowarn --release 17 -cp "$J" -d "$W/c" src/test/picker/*.java; "$T/d8" --min-api 29 --lib "$J" --output "$W" "$W"/c/test/picker/*.class
"$T/aapt2" link -I "$J" --manifest AndroidManifest.xml -o "$W/u.apk"; (cd "$W" && zip -q u.apk classes.dex); "$T/zipalign" -f 4 "$W/u.apk" "$W/a.apk"
"$T/apksigner" sign --ks "$2" --ks-pass pass:throwaway --v4-signing-enabled false --out "$1" "$W/a.apk"; rm -rf "$W"; ls -l "$1"
