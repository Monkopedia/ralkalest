#!/bin/bash
# run.sh <package> <folder with the apps> <out folder> drive|pictures|shelves|update <cases...>: one group of tests on the phone that adb has.
export P=$1 RUNNER_TEMP=${RUNNER_TEMP:-$(dirname "$2")}; IN=$2 R=$3 KIND=$4; shift 4; mkdir -p "$R"; cd "$(dirname "$0")/../.." || exit
ends() { adb logcat -d | grep -E "F DEBUG|E AndroidRuntime|FATAL|Ralkalest" | tail -120; }
adb logcat -G 8M
if [ "$KIND" = update ]; then timeout 2700 python3 ci/app/update/update.py "$P" "$IN" "$R" "$@"; RC=$?; ends; exit $RC; fi
adb install -g "$IN/test.apk" | tail -1; bash ci/settle.sh "$P"; bash ci/size.sh "$P"
# Without SurfaceControl, as Chromium itself does on emulators it knows by name: the container's graphics driver can't make the fence that tells
# Android a picture is finished, and then the page is sometimes black there. A phone keeps it on. phone_ready.sh refuses an app that turns it off.
# "pictures" is drive with it on: our pictures of a page that isn't showing go past SurfaceControl, and that has to work as on a phone.
export FLAGS="--disable-fre --no-first-run"; [ "$KIND" = pictures ] && KIND=drive || FLAGS="$FLAGS --disable-features=AndroidSurfaceControl"
adb shell "echo '_ $FLAGS' > /data/local/tmp/chrome-command-line"; adb shell am set-debug-app --persistent "$P"
python3 -m http.server 8000 -d ci/site >/dev/null 2>&1 & adb reverse tcp:8000 tcp:8000
adb logcat -c; adb shell am start -W -n "$P/org.chromium.chrome.browser.ChromeTabbedActivity" | grep -E 'Status|Total'
for i in $(seq 30); do adb shell cat /proc/net/unix | grep -q chrome_devtools_remote && break; sleep 2; done; echo "socket after about $((i*2)) s"
case "$KIND" in
  shelves) bash ci/app/shelves/run.sh "$@"; exit ;;
  drive) timeout 2700 python3 ci/app/drive.py "$P" "$R" "$@"; RC=$? ;;
  *) echo "::error::There's no group $KIND, only drive, pictures, shelves and update"; exit 1 ;;
esac
[ $RC = 124 ] && echo "::error::drive.py didn't finish in 45 minutes"
bash ci/settle.sh "$P" log > "$R/windows.txt"; bash ci/size.sh "$P"; ends; exit $RC
