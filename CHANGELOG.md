# Changelog

What changed for people who use Second Show, newest first. Version numbers follow [Semantic Versioning](https://semver.org).

## 0.1.0 (December 27, 2026)

The first release, and an early one. It passed its tests on virtual phones with Android 9, 12, 14 and 16, but **it hasn't been tried on a real phone yet**. If a film stutters, looks wrong or won't open on yours, [please tell us](https://github.com/wheezyturbo/second-show/issues/new/choose). **More › Playback check** in the player has a **Copy it** button for that.

- **Playing:** films go from the phone's video chip straight to the screen. When the chip can't take one, Android's own decoders try, then FFmpeg.
- **Sound:** DTS, TrueHD, Dolby Digital and Dolby Digital Plus, clearer voices, a night mode, bass and treble.
- **Subtitles:** SRT, ASS and VTT, from inside the film, beside it, or picked by hand.
- **Gestures:** swipe to move through the film, for brightness and for volume. Double tap to skip, hold for speed, pinch to zoom.
- **Library:** films you're part way through wait on top as torn tickets, and series are sorted from their file names.
- **Private:** no ads, no accounts, no tracking.

### Known gaps

- WMV and old Flash video don't play.
- When FFmpeg has to play an HDR film on an ordinary screen, its colours can look flat.
- There are no network folders, no second subtitle and no Anime4K. They're being worked on for 0.2.
