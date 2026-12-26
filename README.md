# Second Show

A video player for Android. Films go from the phone's own video chip straight to the screen, so HDR stays HDR and the battery lasts. When the chip can't take a film, FFmpeg does it instead, without being asked.

- `app/src/main/kotlin/app/secondshow/play`: playback, sound, gestures, the player screen
- `.../library`: finding videos, stills, subtitle files
- `.../ui`: the look. Plain Compose with no Android in it, so it can be drawn on a computer

Build with `./gradlew assembleRelease`. Release builds come out unsigned, and no signing key belongs in this repository. A commit message with `[phone]` tests on one virtual phone and `[phones]` on four.

GNU GPL 3 or later. NextLib, which carries FFmpeg, is GPL 3, so this has to be too.
