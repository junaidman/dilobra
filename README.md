<p align="center">
  <img src="icon.png" width="96" height="96" alt="Dilobra app icon">
</p>

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/featureGraphic.png" width="430" alt="Dilobra private browser and its armadillo mascot">
</p>

# Dilobra Browser for Android

**Block ads and trackers, then fine-tune protection for each site.** Tap the shield to see what Dilobra blocked. If a page needs an exception, turn off ad blocking for that site and keep it on everywhere else.

**[Download the Android APK](https://github.com/junaidman/dilobra/releases/download/1.1.1/Dilobra-1.1.1.apk)** · [Release notes and checksums](https://github.com/junaidman/dilobra/releases/tag/1.1.1) · [Website](https://dilobra.mohammadjunaid.site/) · [Sponsor Dilobra](https://github.com/sponsors/junaidman)

Android 9+ · Version 1.1.1 · 123 MiB · [GPL-3.0-only](LICENSE)

<p>
  <a href="https://github.com/sponsors/junaidman"><img src="https://img.shields.io/badge/Sponsor-30363D?logo=githubsponsors&amp;logoColor=EA4AAA" alt="Sponsor junaidman on GitHub"></a>
  <a href="https://github.com/junaidman/dilobra/releases/latest"><img src="https://img.shields.io/github/v/release/junaidman/dilobra?color=08796b" alt="Latest Dilobra release"></a>
  <a href="https://github.com/junaidman/dilobra/contribute"><img src="https://img.shields.io/github/issues/junaidman/dilobra/good%20first%20issue?label=good%20first%20issues" alt="Find a first issue"></a>
</p>

Dilobra is a free, open-source fork of [DuckDuckGo for Android](https://github.com/duckduckgo/Android). It combines Android WebView, a Kotlin browser interface and a Rust ad blocker. [See what changed from upstream](MODIFICATIONS.md).

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/02-Dilobra-Ad-Blocking.png" width="31%" alt="A sports page with Dilobra ad blocking enabled">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/03-Dilobra-Video-Streaming.png" width="31%" alt="Video playback on the original website in Dilobra">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/05-Dilobra-App-Protection.png" width="31%" alt="App Tracking Protection showing attempts blocked across Android apps">
</p>

[All six screenshots](fastlane/metadata/android/en-US/images/phoneScreenshots) · [How filtering works](ad-blocking/readme.md) · [Build from source](#build-from-source) · [First contribution](CONTRIBUTING.md)

## Try it on your phone

1. Install the [signed APK](https://github.com/junaidman/dilobra/releases/download/1.1.1/Dilobra-1.1.1.apk). The Android package is `com.dilobra.app`. Version 1.1.1 uses a new signing certificate. If Android reports a signature conflict, back up your data before uninstalling an older build.
2. Open a page, tap the shield and inspect the blocked requests. Change the ad blocker for that site, reload and compare. Restore the setting after the test.
3. Try **App Tracking Protection** if you want to block known trackers in other Android apps. It uses the local VPN slot. Review excluded apps before comparing the seven-day totals.

**What changed in 1.1.1?** Back now takes you home before the browser exits, and History shows website icons.

<details>
<summary>Check the APK before installing</summary>

Download the [SHA-256 file](https://github.com/junaidman/dilobra/releases/download/1.1.1/Dilobra-1.1.1.apk.sha256) alongside the APK. On Linux, run the following command in the download directory and compare its output with the checksum and [release notes](https://github.com/junaidman/dilobra/releases/tag/1.1.1).

```sh
sha256sum Dilobra-1.1.1.apk
```

The release notes also list the signing certificate fingerprint separately.

</details>

## What you can control

| Feature | How it works |
| --- | --- |
| Ads and trackers | The Rust engine checks page requests on your device. Cosmetic rules hide matching page elements. The network counter and the number of hidden elements can differ. |
| Video and audio | Watch videos on the original site. Filtering includes YouTube ad cards and overlays. Regular tabs support background audio and system media controls. Fire and private tabs are excluded. |
| Private tabs | On devices with isolated WebView profiles, leaving the app in private mode ends the private session. |
| Search and chat | Brave Search is the default. Choose another provider or a custom URL in setup. Duck.ai is an online service. Hide its Home shortcut in **Settings → AI Features**. |
| Home and offline browsing | The optional 4×2 widget shows recent pages on your launcher. Offline, play Dilobra Roll and retry the page when you reconnect. |

The browser bundles Comfortaa and Playfair Display for its own interface. Websites keep their own fonts.

## Help improve Dilobra

**Have an Android phone?** Try the [offline retry test](https://github.com/junaidman/dilobra/issues/89) or [check history after deletion](https://github.com/junaidman/dilobra/issues/49). Use a test page and share only the steps and result.

**Prefer code or documentation?** Explore [good first issues](https://github.com/junaidman/dilobra/contribute) and the [contributor walkthrough](CONTRIBUTING.md). For a larger idea, [start a discussion](https://github.com/junaidman/dilobra/discussions/categories/ideas).

[Report a bug](https://github.com/junaidman/dilobra/issues/new?template=bug_report.yaml) · [Private feedback](https://dilobra.mohammadjunaid.site/feedback/) · [Security](SECURITY.md) · [Help](https://dilobra.mohammadjunaid.site/help/) · [Sponsor the project](https://github.com/sponsors/junaidman)

## Build from source

Install JDK 21, the Android SDK, CMake, the NDK and Rust with the four Android targets. The [setup guide](CONTRIBUTING.md#android-build) lists the versions and commands.

```sh
git clone https://github.com/junaidman/dilobra.git
cd dilobra
./gradlew :app:assembleFdroidRelease
```

This builds the F-Droid flavor with the native filter engine compiled from source. For a debug APK, use `./gradlew :app:assemblePlayDebug`. See the [build workflow](.github/workflows/build-dilobra-apk.yml), [native build guide](ad-blocking/ad-blocking-impl/native/README.md) and [F-Droid submission checklist](FDROID_SUBMISSION.md). The signed APK linked above is distributed through GitHub Releases.

## License and attribution

Dilobra’s original code and the combined browser are distributed under the [GNU General Public License, version 3 only](LICENSE) (`GPL-3.0-only`), without warranty. The upstream DuckDuckGo code remains available under the [Apache License 2.0](licenses/Apache-2.0.txt). Third-party components and resources retain their respective licenses.

See [NOTICE](NOTICE), [modifications](MODIFICATIONS.md), [third-party notices](THIRD_PARTY_NOTICES.md) and [filter engine and rule licenses](ad-blocking/ad-blocking-impl/src/main/assets/dilobra-adblock-notices.txt). Dilobra is independent of DuckDuckGo and Brave.
