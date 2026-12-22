# Dilobra for Android

Dilobra is an independent fork of [DuckDuckGo for Android](https://github.com/duckduckgo/Android). It uses Android WebView and lets you choose Brave Search, Google, Bing or a custom search URL. Brave Search is the default.

## Browser features

- Choose a search provider and set up protection during the five-screen introduction.
- Block ads and trackers with [Brave’s Rust engine](https://github.com/brave/adblock-rust), bundled EasyList, EasyPrivacy, uBlock Origin and Brave filter lists, cosmetic ad hiding, selected uBlock Origin scriptlets, daily unmetered list updates and a **Super AdBlock Test** link in Ad Blocking settings.
- Open a private tab on devices that support isolated WebView profiles. Leaving the app in private mode closes the private session.
- Use the 4×2 home screen widget to revisit recent pages. Adding this widget makes browsing history visible on your launcher.
- Play Dilobra Roll while offline and retry the page when you reconnect.
- Continue regular-tab audio in the background with system media controls and a privacy-safe notification (excluded from Fire/private tabs and stopped when the app is cleared).
- Ask **Dilobra AI** from the Home AI pill or any website’s top-bar sparkle icon (page summaries, local chat history, streaming Markdown/tables, live dated web search with source pills). Targets `LiquidAI/LFM2.5-350M-GGUF` (`LFM2.5-350M-Q4_K_M.gguf`, 219 MB, SHA-256 verified) downloaded on demand from Hugging Face; run `app/src/main/cpp/build-llama.sh` with the Android NDK to bundle `libdilobra_llama.so`.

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
