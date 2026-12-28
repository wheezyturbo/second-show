# Contributing to Second Show

Thank you for looking. Reports from real phones help most right now, then fixes, then new things.

## A film won't play, or plays badly

1. Open the film, then **More › Playback check**, and press **Copy it**.
2. [Open an issue](https://github.com/wheezyturbo/second-show/issues/new/choose) and paste it.
3. If you can, say where the film came from or attach a few seconds that show the problem. Only share what you're allowed to share.

## Changing the code

For anything bigger than a small fix, open an issue first, so that two people don't build the same thing.

You need the Android SDK and Java 17 or newer.

```bash
./gradlew testDebugUnitTest   # tests that need no phone
./gradlew installDebug        # onto the phone that's plugged in
```

`tools/make-films.sh DIR` makes the test films with FFmpeg: one of every common kind, and a few broken ones. `tools/virtual-phone.sh` runs the app against them.

On this repository, a commit to `main` whose message contains `[phone]` is tested on one virtual phone, and `[phones]` on four.

What we look for:

- **The picture stays alone.** Ordinary films go from the chip to the screen. A feature that has to redraw frames is off until someone asks for it.
- **Claims come with a test.** If a change is about speed or battery, say how you measured.
- **Few permissions.** The app asks for videos, never for all files.
- **Plain words.** Messages say what happened and what to do, without codes.
- **Films stay private.** No analytics, and no network use that the person didn't start.

## Making a release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`. Write what changed in `CHANGELOG.md`, and the same in a few words in `fastlane/metadata/android/en-US/changelogs/` under the new `versionCode`. If a built-in library changed, correct `.github/release-foot.md`, `app/src/main/assets/licences.txt` and the full texts in `third-party/licences`, which the build puts in the app.
2. Run **Build and test** by hand with `[phones]`, and wait until it passes on that very commit.
3. Run **Release** by hand. That's a rehearsal: it builds and signs with a throwaway key, shows the release notes, and publishes nothing.
4. Push a tag such as `v0.2.0`. [`release.yml`](.github/workflows/release.yml) then signs that commit with the real key and puts it on the releases page.

The key was made once with [`tools/make-key.sh`](tools/make-key.sh) and is kept as two secrets of this repository. Its certificate is in [`.github/certificate.sha256`](.github/certificate.sha256), and a release signed with any other key stops. If you publish your own version, change `applicationId`, make your own key with `REPO=you/your-repository RELEASED= bash tools/make-key.sh`, and put its certificate in that file.

## The website

It's the [`site`](site) folder: plain HTML, CSS and JavaScript. Open it with any small web server, for example `python3 -m http.server -d site`. A change on `main` puts it online through [`website.yml`](.github/workflows/website.yml).

When the app gains or loses something, change three places: *What it does* and *Not there yet* in the README, and *Tonight's programme* and *Not showing yet* in `site/index.html`. After the app's look changes, run the **Take pictures** workflow for new screenshots.

## Licence

What you contribute is shared under the GNU GPL, version 3 or later, like the rest. Keys, passwords and other people's films don't belong in a commit.
