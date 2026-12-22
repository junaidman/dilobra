# F-Droid Submission Checklist for Dilobra Browser

This repository is configured for F-Droid's `fdroid` flavor (`com.dilobra.app`), building native Rust ad-blocking libraries from source and excluding Google Play Services, Google Play Billing, Play Install Referrer, and APK dependency metadata blocks.

## Completed in this repo

1. **Pure-source Rust ad blocker (`:ad-blocking-impl:buildAdblockNative`)**:
   - Prebuilt `.so` libraries and `dilobra-easylist.dat` were removed from `ad-blocking/ad-blocking-impl/src/main/`.
   - `ad-blocking/ad-blocking-impl/build.gradle` compiles `libdilobra_adblock.so` (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) and `dilobra-easylist.dat` from `ad-blocking/ad-blocking-impl/native/` into `build/generated/adblock/` automatically when assets and JNI libraries are merged.
   - `.github/workflows/build-dilobra-apk.yml` installs the stable Rust toolchain and the four Android targets (`aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`, `i686-linux-android`).
2. **APK `dependenciesInfo` disabled**:
   - `app/build.gradle` sets `dependenciesInfo { includeInApk = false; includeInBundle = false }` so AGP does not embed Google's encrypted `DEPENDENCY_INFO_BLOCK`.
3. **FOSS flavor dependencies**:
   - `fdroid` flavor uses `:credential-exchange-dummy-impl`, `:persistent-storage-dummy-impl`, and `:subscriptions-dummy-impl` with no GMS/Play/Billing/MLKit artifacts.
4. **Store metadata, screenshots & licensing**:
   - `LICENSE` (GPL-3.0-only), `NOTICE`, `MODIFICATIONS.md`, and `fastlane/metadata/android/en-US/` (`title.txt`, `short_description.txt`, `full_description.txt`, `changelogs/default.txt`, `images/icon.png`, `images/featureGraphic.png`, plus 6 screenshots in `images/phoneScreenshots/`) are included.

## Remaining manual steps before opening the `fdroiddata` MR

1. **Push your commit & release tag (`5.308.0`) to GitHub**:
   - Ensure all local commits and tag `5.308.0` are pushed to `https://github.com/junaidman/dilobra` (`git push origin main --tags`).
2. **Review telemetry / network AntiFeatures**:
   - `fdroidRelease` keeps upstream DuckDuckGo optional network services (`Duck.ai`, remote config/filter updates) and upstream anonymous ATB/pixel pings (`improving.duckduckgo.com` in `common-utils`/`statistics-impl`).
   - F-Droid reviewers will normally require `NonFreeNet` (and potentially `Tracking` if telemetry pixels remain enabled in `fdroid` flavor). If you want zero upstream telemetry in `fdroid`, gate `RxPixelSender`/`PixelWideEventSender` off for `BuildFlavor.FDROID` before tagging.
3. **Provenance check for `node_modules/@duckduckgo/*` JS bundles**:
   - Like upstream DuckDuckGo Android, `app/build.gradle` bundles JS/CSS/HTML files from `node_modules/@duckduckgo/{autofill,content-scope-scripts,privacy-dashboard}`. If `fdroiddata` review requests building those JS packages from raw JS source, either point to their upstream source releases (`19.2.1`, `26.0.0`, `9.12.0` in `package.json`) or include JS source build steps.

## `fdroiddata` recipe template (`metadata/com.dilobra.app.yml`)

```yaml
Categories:
  - Internet
License: GPL-3.0-only
AuthorName: junaidman
SourceCode: https://github.com/junaidman/dilobra
IssueTracker: https://github.com/junaidman/dilobra/issues

AutoName: Dilobra Browser
Description: |-
  Dilobra is an independent Android browser based on DuckDuckGo for Android.

  Choose a search engine, block ads on websites and open links in private tabs.
  Videos play on their original websites. If a page fails to load while offline,
  play Dilobra Roll.

RepoType: git
Repo: https://github.com/junaidman/dilobra.git

Builds:
  - versionName: '5.308.0'
    versionCode: 53080000
    commit: 5.308.0
    subdir: app
    submodules: false
    gradle:
      - fdroid
    output: build/outputs/apk/fdroid/release/dilobra-5.308.0-fdroid-release-unsigned.apk
    rm:
      - app/src/play
      - app/src/androidTest/resources/reference_tests/https/https_bloomfilter_reference.bin
    prebuild:
      - curl --proto '=https' --tlsv1.2 -sSf https://sh.rustup.rs | sh -s -- -y --default-toolchain 1.100.1
      - $HOME/.cargo/bin/rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
    ndk: 30.0.16248370

AntiFeatures:
  NonFreeNet:
    description: Connects to DuckDuckGo search/remote config endpoints and optional Duck.ai web chat, plus EasyList/HaGeZi filter updates.

AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: '5.308.0'
CurrentVersionCode: 53080000
```

Before opening the MR in `fdroiddata`, run `fdroid readmeta`, `fdroid lint com.dilobra.app`, `fdroid scanner`, and `fdroid build --test com.dilobra.app` in an F-Droid build environment.
