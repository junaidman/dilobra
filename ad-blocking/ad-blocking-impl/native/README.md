# Brave ad blocking in Dilobra

Dilobra builds the Rust crate from [Brave adblock-rust v0.13.10](https://github.com/brave/adblock-rust/tree/v0.13.10) (commit `9f54c4b9a86600b89423e821f1166982ee2800f2`). Cargo.lock pins the crate archive and dependencies. `../src/main/assets/dilobra-lists.json` records the 26 bundled EasyList, EasyPrivacy, uBlock Origin, Brave and HaGeZi filter lists, and `scriptlets/` holds 26 selected uBlock Origin scriptlets and their helper functions. See the packaged notices and licenses in `../src/main/assets/dilobra-adblock-notices.txt`.

## Integration design and API

The application passes the Android WebResourceRequest and the current page URI to the suspend function AdRequestBlocker.shouldBlock. The implementation is bound once at application scope. Both normal WebView requests and service-worker requests use this path. Matched subresources never go to the network. WebView gets a non-cacheable HTTP 403 for typed resources such as scripts and images. Fetch, HEAD and requests without destination metadata receive a failing stream so WebView cancels the request before it sends headers. An ordinary HTTP error can still resolve a fetch promise. Traffic that passes the filter still goes through the browser's separate tracker checks. HTTPS upgrades, malicious site protection and user exceptions remain independent.

The HaGeZi [Multi LIGHT](https://github.com/hagezi/dns-blocklists) supplement is limited to plain third-party domain rules. It supplies no executable code. The simpler fallback omits that supplement because it lacks third-party classification. The current cache uses v3 to avoid loading an older engine without these rules.

The engine only checks HTTP and HTTPS subresources. Navigation and requests without a web page context pass through. Browser preferences and per-site exceptions are checked before calling Rust. The WebView request headers and filename provide the resource type. One shared, thread-safe engine reads the cached updated snapshot or packaged rules on the first eligible request. This bridge never sends URLs over the network. If loading the native library or rules fails, `BraveEngine` falls back to the bundled `dilobra-fallback.txt` domain list so blocking stays active.

For pages where protection is enabled and not allow-listed, `AdRequestBlocker.pageScript` generates per-document cosmetic CSS rules and bundled uBlock Origin scriptlets injected via `BrowserWebViewClient`. A bounded selector scan (`class` and `id` names only) runs after checking protection and site exceptions. Executable scriptlets always stay bundled inside the app; daily unmetered background updates (`FilterUpdates`) fetch text filter lists only from `raw.githubusercontent.com` and `easylist-downloads.adblockplus.org`, validate and compile them in Rust, and keep the previous rules on any failure. Ad Blocking settings include a **Super AdBlock Test** link that opens `https://superadblocktest.com/` in a new normal tab only when tapped.

## Rebuilding and updating the list

Gradle builds the four native shared libraries and `dilobra-easylist.dat` from `ad-blocking/ad-blocking-impl/native` into `build/generated/adblock/` automatically via `:ad-blocking-impl:buildAdblockNative` when merging assets or JNI libraries. No prebuilt `.so` or `.dat` binaries are committed in source.

To run the build script directly, use Rust with Cargo, Python 3 and an Android NDK. The tested build used Rust 1.100.1, NDK r30 and Android API 28. On a computer with rustup, install the Android targets first.

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/30.0.16248370"
sh build.sh
```

On Termux, use the matching Rust standard library packages for the four targets. The build script uses the Termux Clang driver with the configured Android NDK sysroot.

The script compiles EasyList on the host, runs the Rust tests, builds for ARM64, ARMv7, x86_64 and x86, then regenerates the attribution file. The JNI exports depend on the Kotlin package and class name of BraveNative. Keep the class protected from renaming.

To update the bundled snapshot, refresh the source files, review their headers and byte counts in the manifest, then rerun the build script. The daily updater separately compiles validated list text for existing installations. Ship the rebuilt data and libraries together. Never deserialize user-provided or downloaded binary rules.

## Verification

Run the module tests from the repository root with `./gradlew :ad-blocking-impl:testDebugUnitTest`. Check the browser's ad blocking switch and site exceptions with a real WebView. An ordinary article and its images should load, a blocked cross-origin fetch should reject, a blocked image should receive HTTP 403, and disabling protection on the page should bypass both network filtering and page cleanup. A different tracker protection may still block a known tracker independently.

## App Ad Blocking

The local App Tracking Protection VPN can also block connections to dedicated advertising hosts. The VPN only supplies a host name and app identity. During the normal native build, the same Brave Rust compiler creates a second bundled snapshot, `dilobra-app-ads.dat`, from unconditional EasyList host rules, whole-host exceptions and the reviewed mobile endpoints in `filters/dilobra-app-ads.txt`. Website updates replace only the browser snapshot. App rules change with the APK. The VPN performs no TLS interception, URL reconstruction from packets, cosmetic filtering or script injection. Ads on shared content domains can still appear.

`AppAdNetworkMatcher` exposes the host check to the VPN. The VPN uses `AppAdBlocking` to share the user preference and running state with Ad Blocking settings. The default is enabled, subject to the user's App Tracking Protection setup and Android VPN permission. The App Ad Blocking page only affects ad filtering. The VPN's app exclusions, first-party classifications, and domain exceptions take precedence. A matching ad is counted once. If ad filtering is disabled, the original tracker detector still applies.

The app and VPN processes share local preferences for the master switch, per-package opt-outs and cumulative blocked request counts. Only the VPN writes counters. Counts represent network attempts, which may include retries. No domain history or request payloads are stored by this feature. The system shows a waiting state whenever the App Tracking Protection VPN is inactive.
