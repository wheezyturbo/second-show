#!/bin/bash
# Starts a virtual phone, puts films on it, runs the tests, then the finished release app. Pictures and logs end up in out/.
set -u
API=$1; PART=$2; mkdir -p out; export ANDROID_HOME=${ANDROID_HOME:-$ANDROID_SDK_ROOT} ANDROID_AVD_HOME=$HOME/.android/avd; mkdir -p "$ANDROID_AVD_HOME"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
IMAGE="system-images;android-$API;google_apis;x86_64"; P=out/$API; ID=io.github.wheezyturbo.secondshow
bash tools/make-films.sh /tmp/films > /dev/null 2>&1 & MAKING=$!
{ yes | sdkmanager --licenses > /dev/null; sdkmanager --install emulator platform-tools "$IMAGE" | grep -v '%'; echo no | avdmanager create avd -n phone -k "$IMAGE" -d pixel_6 --force; } > "$P-$PART-setup.txt" 2>&1
printf 'hw.ramSize=4096\nhw.keyboard=yes\ndisk.dataPartition.size=6G\nhw.gpu.enabled=yes\n' >> "$ANDROID_AVD_HOME/phone.avd/config.ini" || { cat "$P-$PART-setup.txt"; exit 1; }
emulator -avd phone -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -cores 4 > "$P-$PART-emulator.log" 2>&1 &
timeout 400 adb wait-for-device shell 'while [ -z "$(getprop sys.boot_completed)" ]; do sleep 2; done' || { echo "Phone $API never started"; tail -20 "$P-$PART-emulator.log"; exit 1; }
for p in com.google.android.gms com.google.android.gm com.google.android.youtube com.google.android.googlequicksearchbox com.google.android.apps.photos com.android.vending com.android.chrome com.google.android.syncadapters.contacts com.google.android.apps.messaging com.google.android.apps.wellbeing; do adb shell pm disable-user --user 0 $p > /dev/null 2>&1; done
sleep 8; adb shell settings put global window_animation_scale 0; adb shell settings put system accelerometer_rotation 1; adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put global heads_up_notifications_enabled 0; adb shell settings put global hide_error_dialogs 1; adb logcat -G 16M
wait $MAKING; adb push -q /tmp/films/. /sdcard/Movies/ > /dev/null
if [ "$API" -ge 29 ]; then adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null
else adb shell 'find /sdcard/Movies -type f | while read f; do am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$f" > /dev/null; done'; fi
sleep 5
# Three other computers, all of them this one. A virtual phone reaches it at 10.0.2.2.
if :; then
  { sudo mkdir -p /srv/films && sudo cp -r "/tmp/films/Some Show" /srv/films/ && sudo cp /tmp/films/Formats/{wmv2-wma.wmv,hevc-hdr10-eac3.mkv,h264-aac.mp4} /srv/films/ && sudo chmod -R a+rX /srv/films
  sudo useradd -M tester; printf 'thrown-away\nthrown-away\n' | sudo smbpasswd -s -a tester
  printf '[global]\nserver min protocol = SMB2\nmap to guest = never\nlog level = 1\n[films]\npath = /srv/films\nread only = yes\nvalid users = tester\n' | sudo tee /etc/samba/smb.conf
  sudo systemctl restart smbd || sudo smbd -D
  openssl req -x509 -newkey rsa:2048 -nodes -keyout /tmp/tls.key -out /tmp/tls.crt -days 2 -subj /CN=10.0.2.2
  /usr/bin/python3 -m pyftpdlib -p 2121 -u tester -P thrown-away -d /srv/films -n 10.0.2.2 -r 30000-30050 &
  rclone serve webdav /srv/films --addr 0.0.0.0:8080 --user tester --pass thrown-away --read-only &
  rclone serve webdav /srv/films --addr 0.0.0.0:8443 --user tester --pass thrown-away --read-only --cert /tmp/tls.crt --key /tmp/tls.key & } > "$P-$PART-servers.txt" 2>&1
  sleep 2; curl -s -u tester:thrown-away http://127.0.0.1:8080/ | head -c 200 >> "$P-$PART-servers.txt"
fi
D=$(find apks/debug -name '*x86_64*.apk'); T=$(find apks/androidTest -name '*.apk'); R=$(find apks/release -name '*x86_64*.apk')
if [ "$PART" = tests ]; then
put() { for i in 1 2 3; do adb install -r -g "$1" 2>&1 | tail -1 | tee -a "$P-$PART-setup.txt" | grep -q Success && return; sleep 10; done; echo "couldn't install $1"; exit 1; }
put "$D"; put "$T"
timeout 1100 adb shell am instrument -w -r $ID.test/androidx.test.runner.AndroidJUnitRunner > "$P-tests.txt" 2>&1
adb logcat -d > "$P-log.txt"; grep -aE 'FATAL|AndroidRuntime|SecondShow|ANR in' "$P-log.txt" | head -200 > "$P-crashes.txt"; gzip -f "$P-log.txt"
adb pull -q /sdcard/Android/data/$ID/files/. "$P-pictures" > /dev/null 2>&1
grep -E 'OK \(|FAILURES' "$P-tests.txt" || true
! grep -q 'FAILURES\|crashed' "$P-tests.txt" && grep -q 'OK (' "$P-tests.txt"
exit
fi
# The release app, shrunk, with a key made here and thrown away.
keytool -genkeypair -keystore /tmp/k.jks -storepass thrown-away -alias k -keyalg RSA -dname CN=test -validity 1 2>/dev/null
"$(ls -d "$ANDROID_HOME"/build-tools/*/ | tail -1)apksigner" sign --ks /tmp/k.jks --ks-pass pass:thrown-away --out /tmp/r.apk "$R"
adb logcat -c; adb install -r -g /tmp/r.apk > /dev/null
for i in 1 2 3; do adb shell am force-stop $ID; sleep 1; adb shell am start -W -n $ID/app.secondshow.MainActivity | grep TotalTime; done > "$P-start.txt"
id() { adb shell content query --uri content://media/external/video/media --projection _id:_display_name | grep "$1" | sed -E 's/.*_id=([0-9]+).*/\1/' | head -1; }
for f in av1-hdr10 hevc-hdr10 xvid h264-10bit; do
  adb shell am start -a android.intent.action.VIEW -d "content://media/external/video/media/$(id $f)" -t video/mp4 -n $ID/app.secondshow.play.PlayerActivity > /dev/null; sleep 5
  adb exec-out screencap -p > "$P-release-$f.png"; adb shell dumpsys SurfaceFlinger > "$P-layers-$f.txt"
done
adb logcat -d | grep -aE 'FATAL|AndroidRuntime|SecondShow' | head -100 > "$P-release-crashes.txt"
timeout 400 python3 tools/release-check.py "$P" "$ID" > "$P-release-check.txt" 2>&1 || true
bash tools/compare.sh "$API" "$(id av1-hdr10)" "$(id S01E01)" || true
