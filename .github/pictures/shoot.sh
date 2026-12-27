#!/bin/bash
# Real pictures of the app for the README and the website: the release build, on a virtual phone, playing the paper films.
# Usage: shoot.sh APK FILMS OUT
set -u
APK=$1; FILMS=$2; OUT=$3; API=34; mkdir -p "$OUT"
export ANDROID_HOME=${ANDROID_HOME:-$ANDROID_SDK_ROOT} ANDROID_AVD_HOME=$HOME/.android/avd; mkdir -p "$ANDROID_AVD_HOME"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
ID=io.github.wheezyturbo.secondshow; IMAGE="system-images;android-$API;google_apis;x86_64"
{ yes | sdkmanager --licenses; sdkmanager --install emulator platform-tools "$IMAGE"; echo no | avdmanager create avd -n phone -k "$IMAGE" -d pixel_6 --force; } > "$OUT/setup.txt" 2>&1
printf 'hw.ramSize=4096\nhw.keyboard=yes\ndisk.dataPartition.size=6G\nhw.gpu.enabled=yes\n' >> "$ANDROID_AVD_HOME/phone.avd/config.ini"
emulator -avd phone -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -cores 4 > "$OUT/emulator.txt" 2>&1 &
timeout 240 adb wait-for-device shell 'while [ -z "$(getprop sys.boot_completed)" ]; do sleep 2; done' || { tail -20 "$OUT/emulator.txt"; exit 1; }
for p in com.google.android.gms com.google.android.gm com.google.android.youtube com.google.android.googlequicksearchbox com.google.android.apps.photos com.android.vending com.android.chrome com.google.android.apps.messaging com.google.android.apps.wellbeing; do adb shell pm disable-user --user 0 $p > /dev/null 2>&1; done
sleep 8
set_() { adb shell settings put "$@"; }
set_ global window_animation_scale 0; set_ secure immersive_mode_confirmations confirmed; set_ global heads_up_notifications_enabled 0; set_ global hide_error_dialogs 1; set_ global sysui_demo_allowed 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" > /dev/null; }
adb shell cmd alarm set-timezone America/New_York > /dev/null 2>&1; demo enter; demo clock -e hhmm 2130; demo battery -e level 100 -e plugged false; demo network -e wifi show -e level 4 -e fully true -e mobile hide; demo notifications -e visible false
adb push -q "$FILMS"/. /sdcard/Movies/ > /dev/null
adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null; sleep 5

# Signed with a key made here and thrown away.
keytool -genkeypair -keystore /tmp/k.jks -storepass thrown-away -alias k -keyalg RSA -dname CN=test -validity 1 2> /dev/null
"$(ls -d "$ANDROID_HOME"/build-tools/*/ | tail -1)apksigner" sign --ks /tmp/k.jks --ks-pass pass:thrown-away --out /tmp/r.apk "$APK"
adb install -r -g /tmp/r.apk

shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
film() { adb shell content query --uri content://media/external/video/media --projection _id:_display_name | grep "$1" | sed -E 's/.*_id=([0-9]+).*/\1/' | head -1; }
play() { adb shell am start -a android.intent.action.VIEW -d "content://media/external/video/media/$(film "$1")" -t video/x-matroska -n $ID/app.secondshow.play.PlayerActivity > /dev/null; sleep "${2:-7}"; }
home() { adb shell am force-stop $ID; adb shell am start -W -n $ID/app.secondshow.MainActivity > /dev/null; sleep "${1:-7}"; }
key() { for _ in $(seq "${2:-1}"); do adb shell input keyevent "$1"; sleep .4; done; }
tap() { adb shell input tap "$1" "$2"; }
# Presses whatever has these words on it, on a screen that holds still.
press() {
  adb shell uiautomator dump /sdcard/w.xml > /dev/null 2>&1
  local b; b=$(adb exec-out cat /sdcard/w.xml | tr '>' '\n' | grep -E "(text|content-desc)=\"$1" | sed -nE '1s/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/p')
  [ -n "$b" ] || { echo "nothing called $1"; return 1; }
  read -r a b c d <<< "$b"; tap $(((a + c) / 2)) $(((b + d) / 2)); sleep 1.5
}
# Opens a panel beside a paused film, because nothing can be found by name while the picture moves. NAME WORDS...
panel() {
  local name=$1 word; shift
  adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 1.5
  for word in "$@"; do press "$word" || { tap 1200 300; sleep 1; press "$word"; } || return; done
  sleep 1; shot "panel-$name"; for word in "$@"; do adb shell input keyevent KEYCODE_BACK; sleep 1; done
}

# Someone part way through a few things.
play S01E02 6; key KEYCODE_L 3; sleep 2; key KEYCODE_BACK
play Slow.Balloon 6; key KEYCODE_L 4; sleep 2; key KEYCODE_BACK
play Paper.Boat 6; key KEYCODE_L 5; tap 1200 300; sleep 5; for i in 1 2 3 4; do shot film-$i; sleep .7; done
tap 1200 300; sleep .4; shot controls-1; sleep 5; tap 1200 300; sleep .4; shot controls-2; sleep 4
for p in subtitles:Subtitles sound:Sound speed:Speed more:More "picture:More:Picture and Anime4K"; do
  IFS=: read -r -a w <<< "$p"; play Paper.Boat 5; panel "${w[@]}"
done
play Paper.Boat 5; key KEYCODE_L 1; tap 1200 300; sleep 5; shot storm; adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell cmd uimode night no; home; tap 540 1900; sleep 1; shot library-light
press "Night Train" && { sleep 4; shot folder-light; }; adb shell input keyevent KEYCODE_BACK; sleep 1; tap 540 1900
press Settings && { shot settings-light; press Looks && shot looks-light; }
adb shell cmd uimode night yes; home; tap 540 1900; sleep 1; shot library-dark
press "Night Train" && { sleep 4; shot folder-dark; }; adb shell input keyevent KEYCODE_BACK; sleep 1; tap 540 1900
press Settings && { press Looks && shot looks-dark; }
adb logcat -d | grep -aE 'FATAL|AndroidRuntime' | head -40 > "$OUT/crashes.txt"
ls -la "$OUT"
