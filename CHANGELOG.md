# Changelog

What changed for people who use Second Show, newest first. Version numbers follow [Semantic Versioning](https://semver.org).

## 0.2.0 (December 27, 2026)

An early version. It passed its tests on virtual phones with Android 9, 12, 14 and 16, but **it hasn't been tried on a real phone yet**. If a film stutters, looks wrong or won't open on yours, [please tell us](https://github.com/wheezyturbo/second-show/issues/new/choose). **More › Playback check** in the player has a **Copy it** button for that.

- **Playing:** films go from the phone's video chip straight to the screen. When the chip can't take one, Android's own decoders try, then FFmpeg, then mpv. That covers WMV, old Flash video, MJPEG, ProRes and Theora too.
- **Films on other computers:** Windows shares (SMB), FTP and WebDAV.
- **Subtitles:** SRT, ASS and VTT, from inside the film, beside it, or picked by hand, and two languages at once.
- **Sound:** DTS, TrueHD, Dolby Digital and Dolby Digital Plus, clearer voices, a night mode, bass and treble.
- **mpv's effects:** Anime4K, colours and filters, and your own `mpv.conf`, keys and scripts.
- **Gestures:** swipe to move through the film, for brightness and for volume. Double tap to skip, hold for speed, pinch to zoom. The buttons go where you want them.
- **Library:** films you're part way through wait on top as torn tickets, series are sorted from their file names, and there are playlists.
- **Private:** no ads, no accounts, no tracking.

### Known limits

- Whether HDR colours come out right is unproven, because virtual phones can't show it. When FFmpeg has to play an HDR film on an ordinary screen, its colours can look flat.
- mpv's effects take more battery, and an HDR film is shown as an ordinary one while they're on.
- On virtual Android 14, the app opened about half a second slower than mpvEx.
- Android 9 itself doesn't list WMV and a few other old kinds, so they're missing from the library there. They play from a network folder.

## 0.1.0

The first test version, from the day before.
