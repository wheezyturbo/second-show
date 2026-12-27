<div align="center">

<img src="site/img/banner.png" alt="Second Show: ten paper letters watching a film about a paper boat" width="840">

# Second Show

**A free video player for Android that leaves the picture alone.**

Films go from the phone's own video chip straight to the screen, with nothing redrawn on the way.<br>
When the chip can't take a film, FFmpeg steps in by itself and carries on from the same second.

[Website](https://wheezyturbo.github.io/second-show/) · [Install](#install) · [What it does](#what-it-does) · [Compared with mpvEx](#compared-with-mpvex) · [Contribute](#contribute)

[![Newest release](https://img.shields.io/github/v/release/wheezyturbo/second-show?label=release&color=1e5c40)](https://github.com/wheezyturbo/second-show/releases/latest)
[![Licence: GPL 3.0 or later](https://img.shields.io/badge/licence-GPL--3.0--or--later-1e5c40)](LICENSE)
![Android 8 or newer](https://img.shields.io/badge/Android-8%20or%20newer-1e5c40)

</div>

> [!NOTE]
> Second Show is young. [Version 0.1.0](https://github.com/wheezyturbo/second-show/releases/latest) is the first release. It passed its tests on virtual phones with Android 9, 12, 14 and 16. It hasn't been tried on a real phone yet, so if it does something odd on yours, [we'd like to know](https://github.com/wheezyturbo/second-show/issues/new/choose).

<p align="center">
  <img src="site/img/controls.webp" alt="The player with its controls showing" width="820">
</p>
<p align="center">
  <img src="site/img/library-light.webp" alt="The library, light theme" width="24%">
  <img src="site/img/library-dark.webp" alt="The library, dark theme" width="24%">
  <img src="site/img/folder-dark.webp" alt="A series, episode by episode" width="24%">
  <img src="site/img/settings-light.webp" alt="Settings" width="24%">
</p>

## What it does

**Playing**
- Hands films to the video chip first, then to Android's own decoders, then to FFmpeg. You never have to choose.
- Passes HDR10 and HLG to the screen as they are when the chip plays the film.
- Plays the sound that phones often can't: DTS, TrueHD, Dolby Digital and Dolby Digital Plus.
- Speeds from 0.25× to 4×, chapters, loops, a sleep timer, and the next episode by itself.
- Goes on in a small window, or as sound alone, when you leave.
- Shows what the phone is doing with a film under **More › Playback check**: which decoder, frames dropped, power drawn.

**Under your fingers**
- Swipe across to move through the film, with the picture following your finger.
- Swipe up the left side for brightness, down to darker than the phone's own lowest. Swipe up the right side for volume, up to double.
- Double tap to skip. Hold to speed up, and slide to change how much. Pinch to zoom. Each can be switched off or adjusted.

**Subtitles and sound**
- SRT, ASS and VTT, whether they're inside the film, lying beside it, or picked by hand. Styled and picture subtitles keep the look their film gave them.
- Size, height, a dark box, bold, and timing in steps of a twentieth of a second.
- Recognises old text encodings, so *é* doesn't turn into *Ã©*.
- **Clear voices** brings speech forward, and **Night** lifts whispers and calms explosions. Bass, treble, sound timing and skipping of silence too.

**The library**
- Films you're part way through wait on top as torn cinema tickets. What's left of the paper is what's left of the film.
- `Night.Train.S01E02.720p.mkv` becomes *Night Train, S1 E2*, and a series plays in order.
- Search, hidden folders, folders you pick yourself, and links, including HLS and DASH streams.

**Your privacy**
- No ads, no accounts, no tracking.
- Asks for your videos, not for all your files. Uses the internet only when you open a link.

### Which films it plays

These are the 17 test films, and what played them on a virtual Android 14 phone. A real phone's chip knows more kinds, so more of them should end up there.

| Played by | Films |
|---|---|
| The video chip | H.264 up to 1080p at 60, VP9 |
| Android, in software | AV1 10-bit, MPEG-4 (Xvid) |
| FFmpeg, in the app | AV1 HDR10, HEVC 10-bit, HEVC HDR10, HEVC HLG, H.264 10-bit, MPEG-2 |
| Not yet | WMV, old Flash video (Sorenson) |

### Not there yet

Everything above is in version 0.1.0. The code here has moved on, and version 0.2 is being tested. It adds:

- WMV, old Flash video and other rarities, through mpv's engine as a second one
- Films on a network drive (SMB, FTP, WebDAV)
- Two subtitles at once, and Anime4K

After that come tests on real phones. One known flaw in 0.1.0: when FFmpeg has to play an HDR film on an ordinary screen, its colours can look flat.

## Install

1. On your phone, open the [newest release](https://github.com/wheezyturbo/second-show/releases/latest) and download the file that ends in `arm64-v8a.apk`.
2. Open it. Android asks once whether your browser may install apps.

It needs Android 8 or newer and a 64-bit phone. Releases are on that page only. What changed is in the [changelog](CHANGELOG.md).

**Updates:** the app never looks for them itself. [Obtainium](https://github.com/ImranR98/Obtainium) can do it for you: press **Add App** there and paste `https://github.com/wheezyturbo/second-show`.

### Build it yourself

You need the [Android SDK](https://developer.android.com/studio) and Java 17 or newer. Plug in your phone with USB debugging on, then:

```bash
git clone --depth 1 --branch v0.1.0 https://github.com/wheezyturbo/second-show
cd second-show
./gradlew installDebug
```

That's the released version. `main` is where the next one is being made, and it can be broken. Android won't install your own build over a downloaded one, or the other way round, because they're signed with different keys. Uninstall one first.

## Compared with mpvEx

[mpvEx](https://github.com/marlboro-advance/mpvEx) is a good open source player built on mpv, and the one we measure against. The two draw films differently. mpvEx redraws every frame with the graphics chip, which makes its shaders and filters possible. Second Show lets the video chip put frames on the screen directly, which is less work.

The same 20 seconds of H.264 film (640×360), Second Show 0.1.0 and mpvEx 1.3.1, one run each on virtual phones, December 26, 2026:

| Processor time | Android 9 | Android 12 | Android 14 | Android 16 |
|---|---|---|---|---|
| Second Show | 14.7 s | 21.4 s | 2.7 s | 2.2 s |
| mpvEx | 19.6 s | 28.0 s | 10.1 s | 5.2 s |

Please read these with care:

- Virtual phones have no real video chip and no battery. The numbers don't tell you how long a real one will last.
- They count each app's own work. Counting the whole phone, Second Show was lighter on Android 9, 14 and 16, and heavier on Android 12.
- Both apps start in about the same time.
- On virtual Android 12, an HDR10 film reached the screen still marked as HDR10. In mpvEx with its settings untouched, it arrived as ordinary video.

**Take mpvEx if you need** a player that real phones have proven, or one with network drives, WMV, two subtitles at once, Anime4K, or your own `mpv.conf` and scripts.

You can repeat the comparison with [`tools/compare.sh`](tools/compare.sh). It runs in this repository's own [workflow](.github/workflows/build.yml).

## How it's put together

Kotlin and Jetpack Compose, on top of [Media3](https://github.com/androidx/media) and [NextLib](https://github.com/anilbeesetti/nextlib).

| Where | What |
|---|---|
| [`app/…/play`](app/src/main/kotlin/app/secondshow/play) | Playback, sound, gestures, the player screen |
| [`app/…/library`](app/src/main/kotlin/app/secondshow/library) | Finding videos, stills and subtitle files |
| [`app/…/net`](app/src/main/kotlin/app/secondshow/net) | Films on other computers |
| [`app/…/ui`](app/src/main/kotlin/app/secondshow/ui) | The look: plain Compose, no Android in it |
| [`tools`](tools) | Test films, the virtual phone, the comparison |
| [`site`](site) | The website. Plain HTML, CSS and JavaScript, nothing to build |

```bash
./gradlew testDebugUnitTest   # quick tests, no phone needed
./gradlew assembleRelease     # the small, fast version. It comes out unsigned
```

No signing key belongs in this repository.

## Contribute

Bug reports are the most useful thing right now, above all from real phones. If a film won't play, open **More › Playback check** in the player, press **Copy it**, and paste that into [an issue](https://github.com/wheezyturbo/second-show/issues/new/choose).

For code, see [CONTRIBUTING.md](CONTRIBUTING.md).

## Licence and thanks

Second Show is free software under the [GNU General Public License](LICENSE), version 3 or later. You may use it, study it, change it and share it. If you share a changed version, its source has to be open too.

It stands on other people's work:

- [NextLib](https://github.com/anilbeesetti/nextlib) by Anil Kumar Beesetti (GPL 3.0), which connects FFmpeg and libass to Media3
- [FFmpeg](https://ffmpeg.org) (LGPL), [libass](https://github.com/libass/libass) (ISC) and [dav1d](https://code.videolan.org/videolan/dav1d) (BSD 2-Clause)
- [mpv](https://mpv.io) (LGPL 2.1 or later), as built by the mpvEx project, and [Anime4K](https://github.com/bloc97/Anime4K) by bloc97 (MIT)
- [smbj](https://github.com/hierynomus/smbj), [Commons Net](https://commons.apache.org/proper/commons-net/) and [OkHttp](https://github.com/square/okhttp) (Apache 2.0), and [dcerpc](https://github.com/rapid7/smbj-rpc) (BSD 3-Clause), for network drives
- [Media3 and Jetpack Compose](https://github.com/androidx/media) by the Android Open Source Project (Apache 2.0)
- [League Gothic](https://github.com/theleagueof/league-gothic), [Hanken Grotesk](https://github.com/marcologous/hanken-grotesk) and, on the website, [Shantell Sans](https://github.com/arrowtype/shantell-sans) (SIL Open Font License 1.1)

The app has its list under **Settings › Made with**, which is [`licences.txt`](app/src/main/assets/licences.txt).
