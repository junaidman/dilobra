# Dilobra for Android

**[♡ Sponsor Dilobra](https://github.com/sponsors/junaidman)** · [Website](https://dilobra.mohammadjunaid.site/) · [Download](https://dilobra.mohammadjunaid.site/download/) · [Help](https://dilobra.mohammadjunaid.site/help/) · [Send feedback](https://dilobra.mohammadjunaid.site/feedback/)

<p align="left">
  <a href="https://github.com/sponsors/junaidman"><img src="https://img.shields.io/badge/Sponsor-30363D?logo=githubsponsors&amp;logoColor=EA4AAA" alt="Sponsor junaidman on GitHub" /></a>
  <a href="https://github.com/junaidman/dilobra/actions/workflows/build-dilobra-apk.yml"><img src="https://github.com/junaidman/dilobra/actions/workflows/build-dilobra-apk.yml/badge.svg" alt="Build Dilobra APK" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0--only-green.svg" alt="License: GPL-3.0-only" /></a>
  <img src="https://img.shields.io/badge/Android-SDK%2036%20%7C%20Min%2028-3DDC84?logo=android&logoColor=white" alt="Android" />
  <a href="https://github.com/junaidman/dilobra/releases/tag/5.308.0"><img src="https://img.shields.io/badge/Release-5.308.0-blue.svg" alt="Release 5.308.0" /></a>
  <a href="ad-blocking/ad-blocking-impl/native/README.md"><img src="https://img.shields.io/badge/Native-Rust%20%2B%20NDK%20r30-orange.svg" alt="Rust + NDK r30" /></a>
  <a href="FDROID_SUBMISSION.md"><img src="https://img.shields.io/badge/F--Droid-FOSS%20Flavor-1976D2?logo=f-droid&logoColor=white" alt="F-Droid Flavor" /></a>
</p>

Dilobra is an independent fork of [DuckDuckGo for Android](https://github.com/duckduckgo/Android). It uses Android WebView and lets you choose Brave Search, Google, Bing or a custom search URL. Brave Search is the default.

## Screenshots

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/01-Dilobra-Private-Browser.png" width="31%" alt="Private Browser" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/02-Dilobra-Ad-Blocking.png" width="31%" alt="Ad Blocking" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/03-Dilobra-Video-Streaming.png" width="31%" alt="Video Streaming" />
</p>
<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/04-Dilobra-Voice-Search.png" width="31%" alt="Voice Search" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/05-Dilobra-App-Protection.png" width="31%" alt="App Protection" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/06-Dilobra-Offline-Game.png" width="31%" alt="Dilobra Roll" />
</p>

## Browser features

- Choose a search provider and set up protection during the five-screen introduction.
- Block ads and trackers with [Brave’s Rust engine](https://github.com/brave/adblock-rust), bundled EasyList, EasyPrivacy, uBlock Origin, Brave and [HaGeZi Multi LIGHT](https://github.com/hagezi/dns-blocklists) filter lists, cosmetic ad hiding, selected uBlock Origin scriptlets, daily unmetered list updates and a **Super AdBlock Test** link in Ad Blocking settings.
- Open a private tab on devices that support isolated WebView profiles. Leaving the app in private mode closes the private session.
- Use the 4×2 home screen widget to revisit recent pages. Adding this widget makes browsing history visible on your launcher.
- Play Dilobra Roll while offline and retry the page when you reconnect.
- Continue regular-tab audio in the background with system media controls and a privacy-safe notification (excluded from Fire/private tabs and stopped when the app is cleared).
- Open **Duck.ai** from Home for online chat. Turn the shortcut off in **Settings → AI Features**. The app no longer downloads a local chat model.
- Play videos directly on the original website. In addition to the Brave rules, Dilobra hides common YouTube ad cards and display overlays when blocking is enabled for that site. Video ads served inside the stream can still appear.
- Use Comfortaa for browser text and controls and Playfair Display for large headings. Both fonts are bundled with the app. Web pages keep their own fonts.

## Source and build

The Android application ID is `com.dilobra.app`. The project uses JDK 21, the Android SDK, Rust (with Android targets `aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`, `i686-linux-android`), and the Gradle wrapper. Install the SDK platform, CMake, and NDK (`30.0.16248370`) specified in [build.gradle](build.gradle) and [the ad-blocking module](ad-blocking/ad-blocking-impl/build.gradle), and set `ANDROID_HOME` to your SDK directory.

```sh
git clone https://github.com/junaidman/dilobra.git
cd dilobra
./gradlew :app:assembleFdroidRelease
```

This command selects the F-Droid flavor, disables Google APK dependency blocks, compiles the Rust ad blocker from source, and bundles the Comfortaa and Playfair Display fonts. See [the F-Droid checklist](FDROID_SUBMISSION.md) and [ad blocker guide](ad-blocking/ad-blocking-impl/native/README.md) for full details.

## License and attribution

Dilobra’s original code and the combined browser are distributed under the [GNU General Public License, version 3 only](LICENSE) (`GPL-3.0-only`), without warranty. The upstream DuckDuckGo code remains available under the [Apache License 2.0](licenses/Apache-2.0.txt). Third-party components and resources retain their respective licenses.

See [NOTICE](NOTICE), [modifications](MODIFICATIONS.md), [third-party notices](THIRD_PARTY_NOTICES.md) and [filter engine and rule licenses](ad-blocking/ad-blocking-impl/src/main/assets/dilobra-adblock-notices.txt). Dilobra is independent of DuckDuckGo and Brave.
