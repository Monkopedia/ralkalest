#!/bin/bash
# What the installed app takes on the device, in KB. usage: size.sh <package>
D=$(adb shell pm path "$1" | head -1 | sed 's/^package://;s|/base.apk.*||' | tr -d '\r')
echo "installed size, KB:"; adb shell "du -sk $D; find $D -type f -exec du -k {} +"; echo "app data, KB:"; adb shell "su 0 du -k -d 2 /data/user/0/$1 2>/dev/null || du -k -d 2 /data/user/0/$1" | sort -n | tail -12
