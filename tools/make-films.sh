#!/bin/bash
# Makes the test films: one of everything people keep on a phone, a few it can't have seen before, and some broken ones.
set -u
O=$1; mkdir -p "$O/Formats" "$O/Broken" "$O/Some Show"; T=$(mktemp -d); cd "$T" || exit 1
F="ffmpeg -hide_banner -loglevel error -nostdin -y"
pic() { echo "-f lavfi -i testsrc2=s=$1:r=${2:-24}:d=${3:-15}"; }
snd="-f lavfi -i sine=440:r=48000:d=15"
x265="-c:v libx265 -preset ultrafast -pix_fmt yuv420p10le"
pq="colorprim=bt2020:transfer=smpte2084:colormatrix=bt2020nc:log-level=none"
W="$O/Formats"

cat > a.srt <<'S'
1
00:00:01,000 --> 00:00:09,000
First line, in plain words

2
00:00:09,000 --> 00:00:14,000
Second line
S
sed 's/First line, in plain words/Où étés-vous, mon ami?/' a.srt | iconv -f utf-8 -t windows-1252 > old.srt
cat > a.ass <<'S'
[Script Info]
PlayResX: 640
PlayResY: 360
[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: Sign,Arial,34,&H0000E5FF,&H000000FF,&H00201008,&H00000000,1,0,0,0,100,100,0,0,1,3,0,5,10,10,10,1
[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
Dialogue: 0,0:00:01.00,0:00:14.00,Sign,,0,0,0,,{\pos(470,90)\frz12}TILTED SIGN
Dialogue: 0,0:00:01.00,0:00:14.00,Sign,,0,0,0,,{\an2\fs24\k40}Styled {\c&H3030FF&}words
S
cat > ch.txt <<'S'
;FFMETADATA1
[CHAPTER]
TIMEBASE=1/1000
START=0
END=4000
title=Opening
[CHAPTER]
TIMEBASE=1/1000
START=4000
END=9000
title=The letter
[CHAPTER]
TIMEBASE=1/1000
START=9000
END=15000
title=Home
S

(
$F $(pic 1280x720) $snd -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac "$W/h264-aac.mp4"
$F $(pic 1280x720) $snd -c:v libx264 -preset veryfast -pix_fmt yuv420p10le -c:a flac "$W/h264-10bit-flac.mkv"
$F $(pic 360x640) $snd -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac "$W/tall.mp4"
$F $(pic 1920x1080 60 10) $snd -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -shortest "$W/h264-1080p60.mp4"
) & (
$F $(pic 1280x720) $snd $x265 -x265-params "$pq:hdr10=1:master-display=G(13250,34500)B(7500,3000)R(34000,16000)WP(15635,16450)L(10000000,1):max-cll=1000,400" -c:a eac3 "$W/hevc-hdr10-eac3.mkv"
$F $(pic 1280x720) $snd $x265 -tag:v hvc1 -x265-params "colorprim=bt2020:transfer=arib-std-b67:colormatrix=bt2020nc:log-level=none" -c:a aac "$W/hevc-hlg.mp4"
$F $(pic 1280x720) $snd $x265 -x265-params log-level=none -c:a dca -strict -2 "$W/hevc-10bit-dts.mkv"
) & (
$F $(pic 1280x720) $snd -c:v libsvtav1 -preset 12 -pix_fmt yuv420p10le -c:a libopus "$W/av1-10bit-opus.mkv" 2>/dev/null
$F $(pic 1280x720) $snd -c:v libsvtav1 -preset 12 -pix_fmt yuv420p10le -color_primaries bt2020 -color_trc smpte2084 -colorspace bt2020nc -svtav1-params "color-primaries=9:transfer-characteristics=16:matrix-coefficients=9" -c:a libopus "$W/av1-hdr10.mp4" 2>/dev/null
$F $(pic 1280x720) $snd -c:v libvpx-vp9 -deadline realtime -cpu-used 8 -c:a libopus "$W/vp9-opus.webm"
) & (
$F $(pic 640x360 25) $snd -c:v mpeg4 -vtag XVID -q:v 4 -c:a libmp3lame "$W/xvid-mp3.avi"
$F $(pic 640x360 25) $snd -c:v wmv2 -q:v 4 -c:a wmav2 "$W/wmv2-wma.wmv"
$F $(pic 720x576 25) $snd -c:v mpeg2video -q:v 4 -c:a ac3 "$W/mpeg2-ac3.mpg"
$F $(pic 1280x720 25) $snd -c:v mpeg2video -q:v 4 -c:a ac3 "$W/mpeg2-ac3.ts"
$F $(pic 640x360 25) $snd -ar 44100 -c:v flv -q:v 4 -c:a libmp3lame "$W/sorenson.flv"
$F $(pic 640x360 25) $snd -c:v wmv1 -q:v 4 -c:a wmav1 "$W/wmv1-wma.asf"
$F $(pic 352x288 25) -f lavfi -i "sine=440:r=22050:d=20" -c:v rv10 -q:v 5 -c:a ac3 -ar 44100 "$W/realvideo.rm"
$F $(pic 640x360 25) $snd -c:v libtheora -q:v 6 -c:a libvorbis "$W/theora-vorbis.ogv"
$F $(pic 640x360 25) $snd -c:v mjpeg -q:v 5 -pix_fmt yuvj420p -c:a pcm_s16le "$W/mjpeg-pcm.avi"
$F $(pic 640x360 25) $snd -c:v prores_ks -profile:v 1 -c:a pcm_s16le "$W/prores.mov"
$F $(pic 640x360 25) $snd -c:v libx264 -preset veryfast -g 50 -pix_fmt yuv420p -c:a truehd -strict -2 "$W/h264-truehd.mkv"
$F $(pic 640x360 25) -f lavfi -i "sine=440:r=48000:d=15" -f lavfi -i "sine=660:r=48000:d=15" -i a.srt -i a.ass -i ch.txt \
  -map 0:v -map 1:a -map 2:a -map 3:s -map 4:s -map_metadata 5 -c:v libx264 -preset veryfast -g 50 -pix_fmt yuv420p -c:a:0 aac -c:a:1 ac3 -c:s:0 srt -c:s:1 ass \
  -metadata:s:a:0 language=mal -metadata:s:a:1 language=eng -metadata:s:a:1 title="Director's commentary" -metadata:s:s:0 language=eng -metadata:s:s:1 language=eng -metadata:s:s:1 title=Signs \
  -disposition:s:0 0 -disposition:s:1 default "$W/two-audio-subs-chapters.mkv"
# Long enough to be worth remembering, with subtitles lying beside them.
for e in 1 2 3; do
  $F -f lavfi -i "mandelbrot=s=640x360:r=24:start_scale=$e:end_pts=900" -f lavfi -i "sine=$((300 + e * 100)):r=48000" -t 90 -c:v libx264 -preset veryfast -g 48 -pix_fmt yuv420p -c:a aac "$O/Some Show/Some.Show.S01E0$e.720p.WEB.x264-GRP.mkv"
done
cp a.srt "$O/Some Show/Some.Show.S01E01.720p.WEB.x264-GRP.en.srt"; cp old.srt "$O/Some Show/Some.Show.S01E02.720p.WEB.x264-GRP.fr.srt"
) & wait

B="$O/Broken"
$F $(pic 640x360) $snd -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac whole.mp4
$F -i whole.mp4 -c copy whole.mkv
S=$(stat -c %s whole.mp4)
head -c $((S * 6 / 10)) whole.mp4 > "$B/no-index.mp4"                 # download that never finished: can't be played by anyone
head -c $((S * 6 / 10)) whole.mkv > "$B/half-a-film.mkv"              # plays up to the point where it stops
cp whole.mkv "$B/scratched.mkv"; dd if=/dev/urandom of="$B/scratched.mkv" bs=1000 seek=$((S / 2500)) count=20 conv=notrunc 2>/dev/null
head -c 300000 /dev/urandom > "$B/not-a-film.mkv"
$F -i whole.mkv -c copy -f matroska "$B/really-an-mkv.mp4"            # wrong ending
rm -rf "$T"; find "$O" -type f | wc -l
