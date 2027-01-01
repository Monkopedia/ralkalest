#!/bin/bash
# settle.sh <package>: wait until Android is done with the package that was just installed. Or with "log", show what it did to its windows.
# After an install, Android saves its list of overlays once. Mostly that takes a second, but it can take half a minute, and if the
# app is open by then, its window is made anew (the change is 80000000, asset paths). That turned runs red that had nothing wrong.
if [ "$2" = log ]; then
  adb logcat -b events -d -v threadtime | grep -E "wm_relaunch.*$1/|wm_(create|destroy)_activity.*$1/|commit_sys_config_file: \[overlays|configuration_changed"; exit 0
fi
for i in $(seq 60); do
  adb logcat -b main -b system -b events -d | awk -v p="restoreAtInstall pkg=$1 " 'index($0, p) { i = 1 } i && /commit_sys_config_file: \[overlays/ { found = 1 } END { exit !found }' &&
    { sleep 2; echo "Android was done with the install after about $((i - 1)) s"; exit 0; }
  sleep 1
done
echo "Android didn't say within a minute that it was done with the install"
