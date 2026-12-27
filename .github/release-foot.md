### Which file

- **`second-show-{version}-arm64-v8a.apk`** is the one for your phone, unless it's very old. It needs Android 8 or newer and a 64-bit processor.
- `second-show-{version}-x86_64.apk` is for virtual phones, and for Chromebooks with an Intel or AMD chip. It hasn't been tried on a Chromebook.

Open the file on your phone. Android asks once whether your browser may install apps.

**To hear about updates,** add `https://github.com/wheezyturbo/second-show` in [Obtainium](https://github.com/ImranR98/Obtainium). The app itself never looks for them, but its settings have a link to this page.

### Checking the download

`sha256sum -c SHA256SUMS --ignore-missing` compares the file with the list. Every release is signed with the same certificate, and this is its SHA-256:

```
{certificate}
```

### Source code

Second Show is under the GNU GPL, version 3 or later, and its source is the tag `v{version}` of this repository. What's built into the app comes from here:

- [NextLib 1.11.1-0.19.0](https://github.com/anilbeesetti/nextlib/tree/v1.11.1-0.19.0). Its [`ffmpeg/setup.sh`](https://github.com/anilbeesetti/nextlib/blob/v1.11.1-0.19.0/ffmpeg/setup.sh) fetches and builds FFmpeg 9.0.1, dav1d 1.5.4, mbedTLS 3.6.7, libass 0.17.5, FreeType 2.14.1, FriBidi 1.0.16, HarfBuzz 14.4.0, Fontconfig 2.16.0, Expat 2.8.4 and libunibreak 7.0.
- [mpv-android 1.0.0](https://github.com/marlboro-advance/mpv-android/tree/v1.0.0), in the mpvEx project's build. Its [`buildscripts`](https://github.com/marlboro-advance/mpv-android/tree/v1.0.0/buildscripts) fetch and build [mpv 2a4eb8067](https://github.com/mpv-player/mpv/tree/2a4eb8067), [FFmpeg 28ab05da84](https://github.com/FFmpeg/FFmpeg/tree/28ab05da84), [dav1d bf5a8792](https://github.com/videolan/dav1d/tree/bf5a8792), [libass f61db567](https://github.com/libass/libass/tree/f61db567e6593df3470e91594bcd4ad2d0473aff), [libplacebo](https://github.com/haasn/libplacebo), mbedTLS 3.6.7, FreeType 2.14.3, FriBidi 1.0.16, HarfBuzz 14.4.0, Fontconfig 2.18.3, libunibreak 8.0, libxml2 2.15.4, curl 8.21.0, Lua 5.2.4, and the shaderc that comes with Android's NDK r30. Second Show's own [`build.gradle.kts`](https://github.com/wheezyturbo/second-show/blob/v{version}/app/build.gradle.kts) then gives this FFmpeg's files other names.
- [Anime4K](https://github.com/bloc97/Anime4K), whose shaders are in [`assets/shaders`](https://github.com/wheezyturbo/second-show/tree/v{version}/app/src/main/assets/shaders).
- [smbj 0.14.0](https://github.com/hierynomus/smbj/tree/v0.14.0), [dcerpc 0.12.13](https://github.com/rapid7/smbj-rpc), [Commons Net 3.13.0](https://github.com/apache/commons-net), [OkHttp 5.3.2](https://github.com/square/okhttp/tree/parent-5.3.2), [Media3 1.11.1](https://github.com/androidx/media/tree/1.11.1) and Jetpack Compose.

The licence texts are in the app's file and in [`third-party/licences`](https://github.com/wheezyturbo/second-show/tree/v{version}/third-party/licences).
