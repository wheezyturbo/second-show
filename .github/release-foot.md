### Which file

- **`second-show-{version}-arm64-v8a.apk`** is the one for your phone, unless it's very old. It needs Android 8 or newer and a 64-bit processor.
- `second-show-{version}-x86_64.apk` is for virtual phones, and for Chromebooks with an Intel or AMD chip. It hasn't been tried on a Chromebook.

Open the file on your phone. Android asks once whether your browser may install apps.

**To hear about updates,** add `https://github.com/wheezyturbo/second-show` in [Obtainium](https://github.com/ImranR98/Obtainium). The app itself never looks for them.

### Checking the download

`sha256sum -c SHA256SUMS --ignore-missing` compares the file with the list. Every release is signed with the same certificate, and this is its SHA-256:

```
{certificate}
```

### Source code

Second Show is under the GNU GPL, version 3 or later, and its source is the tag `v{version}` of this repository. What's built into the app comes from here:

- [NextLib 1.11.1-0.19.0](https://github.com/anilbeesetti/nextlib/tree/v1.11.1-0.19.0). Its [`ffmpeg/setup.sh`](https://github.com/anilbeesetti/nextlib/blob/v1.11.1-0.19.0/ffmpeg/setup.sh) fetches and builds FFmpeg 9.0.1, dav1d 1.5.4, mbedTLS 3.6.7, libass 0.17.5, FreeType 2.14.1, FriBidi 1.0.16, HarfBuzz 14.4.0, Fontconfig 2.16.0, Expat 2.8.4 and libunibreak 7.0.
- [Media3 1.11.1](https://github.com/androidx/media/tree/1.11.1) and Jetpack Compose.

The licence texts are in the app's file and in [`assets`](https://github.com/wheezyturbo/second-show/tree/v{version}/app/src/main/assets).
