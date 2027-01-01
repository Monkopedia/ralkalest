#!/bin/bash
# settle.sh <package>: wait until Android leaves the app alone that was just installed. Or with "log", show what it did to its windows.
# When Android changes its overlays while the app is open, the app's window is made anew (80000000, asset paths), and that turned
# runs red that had nothing wrong. It saves their list each time. That happens once after every install, mostly within a second,
# but it can take half a minute. And on a slow start the system's own interface can hang. Then Android restarts that, and it sets the
# theme's colours again, 15 to 28 seconds later in the runs we looked at.
if [ "$2" = log ]; then
  adb logcat -b events -d -v threadtime | grep -E "wm_relaunch.*$1/|wm_(create|destroy)_activity.*$1/|commit_sys_config_file: \[overlays|configuration_changed|am_(anr|proc_start).*com.android.systemui,"; exit 0
fi
for i in $(seq 90); do
  adb logcat -b main -b system -b events -v epoch -d | awk -v p="restoreAtInstall pkg=$1 " -v now="$(adb shell date +%s)" '
    index($0, p) { installed = 1 }
    installed && /commit_sys_config_file: \[overlays/ { saved = 1 }
    /am_proc_start.*com.android.systemui,/ { starts++; at = $1; hangs = 0 }
    /am_anr.*com.android.systemui,/ { hangs = 1 }
    END { exit !(saved && !hangs && (starts < 2 || now - at > 35)) }' &&
    { sleep 2; echo "Android was done with the install after about $((i - 1)) s"; exit 0; }
  sleep 1
done
echo "::warning::Android didn't say within 90 s that it was done with the install"
