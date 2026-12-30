#!/bin/bash
# Start a headless emulator on a GitHub runner and wait for it. Usage: emulator.sh <api>
set -e
API=$1
export ANDROID_AVD_HOME=$HOME/avd; mkdir -p $ANDROID_AVD_HOME
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm.rules >/dev/null
sudo udevadm control --reload-rules; sudo udevadm trigger --name-match=kvm
sudo rm -rf /usr/share/dotnet /opt/ghc /usr/local/.ghcup /opt/hostedtoolcache/CodeQL /usr/local/share/powershell; df -h / | tail -1
export PATH=$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH
IMG=$(sdkmanager --list 2>/dev/null | grep -oE "system-images;android-$API(\.0)?;google_apis(_ps16k)?;x86_64" | sort -u | head -1)
[ -n "$IMG" ] || { echo "no image for $API; there are:"; sdkmanager --list 2>/dev/null | grep -oE "system-images;android-[^ ]*x86_64" | sort -u | tail -40; exit 1; }
echo "image: $IMG"
yes | sdkmanager --install emulator platform-tools "$IMG" >/tmp/sdk.log 2>&1 || { tr "\r" "\n" < /tmp/sdk.log | tail -5; exit 1; }
echo no | avdmanager create avd -n t -k "$IMG" -d pixel_6 --force >/dev/null
printf 'hw.keyboard=no\ndisk.dataPartition.size=6G\n' >> $ANDROID_AVD_HOME/t.avd/config.ini
nohup emulator -avd t -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics -gpu swiftshader_indirect -memory 4096 -cores $(nproc) >/tmp/emu.log 2>&1 &
timeout 300 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'
adb root >/dev/null 2>&1 || true; sleep 2; adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global hide_error_dialogs 1
adb shell wm size 720x1600; adb shell wm density 280
adb shell svc power stayon false
echo "abis: $(adb shell getprop ro.product.cpu.abilist)  release: $(adb shell getprop ro.build.version.release)  type: $(adb shell getprop ro.build.type)"
