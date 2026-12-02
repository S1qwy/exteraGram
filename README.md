<p align="center">
  <img src="TMessagesProj/src/main/res-appicons/mipmap-xxxhdpi/ic_launcher.webp" width="96" alt="exteraGram">
</p>

<h1 align="center">exteraGram</h1>

<p align="center">
  A third-party Telegram client for Android, built on the
  <a href="https://github.com/DrKLO/Telegram">official sources</a>.
</p>

<p align="center">
  <a href="https://t.me/exteraGram"><img src="https://img.shields.io/badge/Channel-Telegram-blue.svg" alt="Channel"></a>
  <a href="https://t.me/exteraChat"><img src="https://img.shields.io/badge/Chat-Telegram-blue.svg" alt="Chat"></a>
  <a href="https://t.me/exteraReleases"><img src="https://img.shields.io/badge/Download-Telegram-blue.svg" alt="Download"></a>
  <a href="https://crowdin.com/project/exteralocales"><img src="https://img.shields.io/badge/Translate-Crowdin-green.svg" alt="Crowdin"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-orange.svg" alt="License"></a>
</p>

## What it adds

- Plugins written in Python that can hook into the app, with their own settings and an SDK
  ([`plugins-pysdk`](plugins-pysdk/README.md)).
- Material You themes, icon packs and alternative app icons.
- A long list of interface and chat options that the official client does not have.

The app checks [GitHub Releases](https://github.com/S1qwy/exteraGram/releases) from **Settings → S1qwy Messenger → Check for updates**.

## Editions

| Flavor | What is inside                                              | ABIs                                  |
|--------|-------------------------------------------------------------|---------------------------------------|
| `full` | Everything, including the Python runtime and plugins        | `armeabi-v7a`, `arm64-v8a`            |
| `lite` | The same client without Python, plugins and method hooking  | `armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64` |

The second flavor dimension picks the ABI: `armv7`, `arm64`, `x86`, `x64`, or `afat` for a universal
ARM build. `beta` is a universal ARM build with beta naming.

## Building

### Requirements

- Android Studio with support for Android Gradle Plugin 9.5, or just JDK 17 and the command line
- Android SDK platforms 36 and 37.0, Build Tools 36.0.0, NDK 29.0.14206865, and NDK 28.2.13676358 for Media3
- Python 3.11 for the `full` flavor, on `PATH` as `python3.11` or set as `python.build` in
  `local.properties`

### Steps

1. Clone the repository with its submodules:
   ```bash
   git clone --recursive --shallow-submodules https://github.com/S1qwy/exteraGram.git
   ```
   If you cloned without `--recursive`:
   ```bash
   git submodule update --init --recursive --depth=1
   ```
2. Set `S1QWY_API_KEYS_FILE` to the path of a local properties file containing `APP_ID` and `APP_HASH`.
   Obtain your own pair from [Telegram](https://core.telegram.org/api/obtaining_api_id). `MAPS_V2_API` is optional.
   To enable Firebase services, place the configuration for `io.github.s1qwy.messenger` at `TMessagesProj/google-services.json`.
3. Set `S1QWY_KEYSTORE_FILE` and `S1QWY_KEYSTORE_PASSWORD` to the path and password of your release keystore.
   The signing alias is `s1qwy-release`. Keep the same keystore for subsequent app releases.
4. Build:
   ```bash
   ./gradlew :TMessagesProj:assembleFullArm64Debug
   ```
   The APK appears in `TMessagesProj/build/outputs/apk/`. Other variants follow the same pattern:
   `assembleLiteArm64Release`, `assembleFullAfatRelease`, `assembleFullBetaDebug`.

A `full` build compiles the plugins SDK from `plugins-pysdk/` and downloads a prebuilt plugin
analyzer from GitHub; the analyzer is cached in `Tools/temp` for offline builds.

## Publishing an update

Increase `APP_VERSION_CODE` in `gradle.properties`, build the release, then attach the APK to a published GitHub
Release with a tag such as `v13.4.0`. Keep the generated APK filename. It contains the build variant and the
installed Android version code, which the updater uses to find the matching APK. The app verifies the package,
version and signing certificate before handing the update to Android's installer.

## Translations

Telegram's own strings come from the
[official translations](https://translations.telegram.org/en/android/). Strings that exist only in
exteraGram are translated on [Crowdin](https://crowdin.com/project/exteralocales).

## Thanks

- [Telegram for Android](https://github.com/DrKLO/Telegram)
- [Catogram](https://github.com/Catogram/Catogram)
- [Nekogram](https://gitlab.com/Nekogram/Nekogram)
- [OwlGram](https://github.com/OwlGramDev/OwlGram)

## License

[GNU General Public License v3.0 or later](LICENSE), with [additional terms](ADDITIONAL_TERMS.md)
about attribution and the use of the exteraGram name and logo.
