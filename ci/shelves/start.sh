# fresh start
if [ "$1" = same ]; then adb shell pm clear $P; adb shell pm grant $P android.permission.POST_NOTIFICATIONS; else adb uninstall $P >/dev/null 2>&1; adb shell sync; sleep 5; adb install --no-incremental -g "$1" | tail -1; fi
adb shell "echo '_ --disable-fre --no-first-run $2' > /data/local/tmp/chrome-command-line"; adb shell am set-debug-app --persistent $P
adb reverse tcp:8000 tcp:18766 >/dev/null; adb logcat -G 8M; adb logcat -c
adb shell am start -W -n $P/com.google.android.apps.chrome.Main 2>&1 | grep -E "Status|TotalTime|Error"
timeout 60 bash -c 'until adb shell cat /proc/net/unix | grep -q chrome_devtools_remote; do sleep 1; done'; adb forward tcp:19582 localabstract:chrome_devtools_remote >/dev/null; sleep 4
curl -s -m 10 http://127.0.0.1:19582/json/version
