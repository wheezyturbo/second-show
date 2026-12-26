#!/bin/bash
# The same films in mpvEx and in Second Show's release build, on the same virtual phone, one after the other.
set -u
API=$1; HDR=$2; FILM=$3; P=out/$API; SS=io.github.wheezyturbo.secondshow; MX=app.marlboroadvance.mpvex; O=$P-compare.txt
mkdir -p /tmp/mx; URL=$(curl -sfL -H "Authorization: Bearer ${GH_TOKEN:-}" https://api.github.com/repos/marlboro-advance/mpvEx/releases/tags/v1.3.1 | jq -r '.assets[].browser_download_url' | grep x86_64 | head -1)
[ -n "$URL" ] || URL=$(curl -sfL https://api.github.com/repos/marlboro-advance/mpvEx/releases/latest | jq -r '.assets[].browser_download_url' | grep x86_64 | head -1)
echo "mpvEx from $URL" > "$O"; curl -sfL -o /tmp/mx/a.apk "$URL" && adb install -r -g /tmp/mx/a.apk >> "$O" 2>&1 || exit 0
adb shell appops set $MX MANAGE_EXTERNAL_STORAGE allow
busy() { adb shell 'read _ u n s i w q sq st r < /proc/stat; echo $((u+n+s+q+sq)) $((i+w))'; }
measure() { # name package activity
  local n=$1 p=$2 a=$3
  adb shell pm path "$p" | sed 's/package://' | while read -r f; do echo "$n apk $(adb shell stat -c %s "$f" < /dev/null)"; done
  for i in 1 2 3; do adb shell am force-stop $p; sleep 1; echo "$n cold start $(adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$(adb shell cmd package resolve-activity --brief $p | tail -1)" | grep TotalTime)"; done
  sleep 4; adb exec-out screencap -p > "$P-$n-home.png"
  adb shell am force-stop $p; adb logcat -c
  adb shell am start -a android.intent.action.VIEW -d "content://media/external/video/media/$FILM" -t video/x-matroska -n "$p/$a" > /dev/null; sleep 9
  read -r b0 i0 < <(busy); local c0; c0=$(adb shell "cat /proc/\$(pidof $p)/stat" | awk '{print $14+$15}'); sleep 20; read -r b1 i1 < <(busy); local c1; c1=$(adb shell "cat /proc/\$(pidof $p)/stat" | awk '{print $14+$15}')
  echo "$n plays 640x360 H.264 for 20 s: app $((c1 - c0)) ticks, whole phone $((b1 - b0)) busy of $((b1 - b0 + i1 - i0))"
  adb exec-out screencap -p > "$P-$n-film.png"
  adb shell am force-stop $p; sleep 1
  adb shell am start -a android.intent.action.VIEW -d "content://media/external/video/media/$HDR" -t video/x-matroska -n "$p/$a" > /dev/null; sleep 12
  adb exec-out screencap -p > "$P-$n-hdr.png"
  echo "$n HDR10 film, what reaches the screen:"; adb shell dumpsys SurfaceFlinger > "$P-$n-hdr-layers.txt"
  grep -aoiE 'dataspace=[A-Za-z0-9_ ]*(2020|2100|HLG|PQ|2084)[A-Za-z0-9_ ]*' "$P-$n-hdr-layers.txt" | sort | uniq -c
  adb shell am force-stop $p
}
{ measure second-show $SS app.secondshow.play.PlayerActivity; measure mpvex $MX app.marlboroadvance.mpvex.ui.player.PlayerActivity; } >> "$O" 2>&1
# A phone with 1,500 more videos in 30 folders.
adb shell 'cd /sdcard/Movies; f=$(ls Formats/tall.mp4); for d in $(seq 30); do mkdir -p "Season $d"; for i in $(seq 50); do head -c 90000 "$f" > "Season $d/Show $d - $i.mp4"; done; done' < /dev/null
[ "$API" -ge 29 ] && adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null; sleep 4
echo "videos on the phone: $(adb shell content query --uri content://media/external/video/media --projection _id | wc -l)" >> "$O"
for p in $SS $MX; do
  adb shell am force-stop $p; sleep 2
  echo "$p, 1,500 videos: $(adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$(adb shell cmd package resolve-activity --brief $p | tail -1)" | grep TotalTime)" >> "$O"
  # How long until the folders themselves are on the screen, not just the first frame.
  w=0; until adb shell uiautomator dump /sdcard/w.xml > /dev/null 2>&1 && adb shell cat /sdcard/w.xml | grep -q "Season 1" || [ $w -ge 12 ]; do w=$((w + 1)); done; echo "  folders seen at look $w" >> "$O"
  adb exec-out screencap -p > "$P-many-${p##*.}.png"
  sleep 4; echo "  memory $(adb shell dumpsys meminfo $p | grep -m1 'TOTAL PSS')" >> "$O"; adb shell am force-stop $p
done
cat "$O"
adb logcat -d | grep -a "SecondShow: Library" | tail -3 | tee -a "$O"
