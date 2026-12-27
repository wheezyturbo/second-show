"""Walks through the release build by touch: WMV and FLV through mpv, then a Windows share. The release build is shrunk, so what works in a test build can still be missing there."""
import re, subprocess, sys, time
prefix, app = sys.argv[1:3]
def adb(*a): return subprocess.run(["adb", *a], capture_output=True).stdout
def sh(c): return adb("shell", c).decode(errors="replace")
def shot(n): open(f"{prefix}-release-{n}.png", "wb").write(adb("exec-out", "screencap", "-p"))
def spot(text):
    sh("uiautomator dump /sdcard/ui.xml"); xml = sh("cat /sdcard/ui.xml")
    for node in re.findall(r"<node [^>]*>", xml):
        if re.search(r'(text|content-desc)="[^"]*' + re.escape(text), node):
            x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
            return (x1 + x2) // 2, (y1 + y2) // 2
def tap(text, tries=5):
    for _ in range(tries):
        at = spot(text)
        if at: sh("input tap %d %d" % at); time.sleep(1.5); return True
        time.sleep(2)
    print("not there:", text); return False
def fill(label, text):
    if tap(label): sh(f"input text {text}"); time.sleep(1)
films = sh("content query --uri content://media/external/video/media --projection _id:_display_name")
def lines(what): return [l for l in adb("logcat", "-d").decode(errors="replace").splitlines() if re.search(what, l)]
for name in ("wmv2-wma", "sorenson"):
    m = re.search(r"_id=(\d+), _display_name=" + name, films)
    if not m: print(name, "isn't listed here"); continue
    adb("logcat", "-c")
    sh(f"am start -a android.intent.action.VIEW -d content://media/external/video/media/{m[1]} -t video/mp4 -n {app}/app.secondshow.play.PlayerActivity"); time.sleep(9)
    shot(name); print(name, "played" if lines("playback-restart") else "DIDN'T PLAY", len(lines("FATAL")), "crashes")
sh(f"am force-stop {app}"); adb("logcat", "-c")
sh(f"am start -n {app}/app.secondshow.MainActivity --es page spot:"); time.sleep(4)
fill("Address", "10.0.2.2"); fill("Name (empty", "tester"); fill("Password", "thrown-away"); sh("input keyevent 111"); time.sleep(1)
shot("share-form"); tap("Connect"); time.sleep(6); shot("share")
tap("films"); time.sleep(4); shot("share-films"); tap("h264-aac"); time.sleep(9); shot("share-film")
print("share film", "played" if "h264-aac" in sh("dumpsys media_session") and "state=PLAYING" in sh("dumpsys media_session") else "NOT SEEN PLAYING", len(lines("FATAL")), "crashes")
for l in lines("FATAL|NoSuchMethod|ClassNotFound|NoClassDef|SecondShow: (Trouble|Couldn)")[:20]: print(l[:200])
