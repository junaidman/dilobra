# Dilobra for Android

Dilobra is an independent fork of [DuckDuckGo for Android](https://github.com/duckduckgo/Android). It uses Android WebView and lets you choose Brave Search, Google, Bing or a custom search URL. Brave Search is the default.

## Browser features

- Choose a search provider and set up protection during the five-screen introduction.
- Block network requests with [Brave’s Rust engine](https://github.com/brave/adblock-rust) and bundled EasyList rules.
- Open a private tab on devices that support isolated WebView profiles. Leaving the app in private mode closes the private session.
- Use the 4×2 home screen widget to revisit recent pages. Adding this widget makes browsing history visible on your launcher.
- Play Dilobra Roll while offline and retry the page when you reconnect.

## Source and build

The Android application ID is `com.dilobra.app`. The project uses JDK 21, the Android SDK and the Gradle wrapper. Install the SDK platform specified in [build.gradle](build.gradle), plus CMake and the NDK version in [the HTTPS module](httpsupgrade/httpsupgrade-impl/build.gradle). Set `ANDROID_HOME` to your SDK directory.

```sh
git clone https://github.com/junaidman/dilobra.git
cd dilobra
./gradlew :app:assembleFdroidRelease -PuseProprietaryFont=false
```

This command selects the F-Droid flavor and the project’s fallback fonts. A clean release build and on-device behavior have yet to be verified for this snapshot. The source includes the native HTTPS dependency, browser resources and the ad blocker’s Rust sources. See the [ad blocker guide](ad-blocking/ad-blocking-impl/native/README.md) to regenerate the native libraries and filter data.

## License and attribution

Dilobra’s original code and the combined browser are distributed under the [GNU General Public License, version 3 only](LICENSE) (`GPL-3.0-only`), without warranty. The upstream DuckDuckGo code remains available under the [Apache License 2.0](licenses/Apache-2.0.txt). Third-party components and resources retain their respective licenses.

See [NOTICE](NOTICE), [modifications](MODIFICATIONS.md), [third-party notices](THIRD_PARTY_NOTICES.md) and [filter engine and rule licenses](ad-blocking/ad-blocking-impl/src/main/assets/dilobra-adblock-notices.txt). Dilobra is independent of DuckDuckGo and Brave.
