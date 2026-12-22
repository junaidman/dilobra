# Brave ad blocking in Dilobra

Dilobra builds the Rust crate from [Brave adblock-rust v0.13.10](https://github.com/brave/adblock-rust/tree/v0.13.10) (commit `9f54c4b9a86600b89423e821f1166982ee2800f2`). Cargo.lock pins the crate archive and dependencies. `../src/main/assets/dilobra-lists.json` records the 25 bundled EasyList, EasyPrivacy, uBlock Origin and Brave filter lists, and `scriptlets/` holds 26 selected uBlock Origin scriptlets and their helper functions. See the packaged notices and licenses in `../src/main/assets/dilobra-adblock-notices.txt`.

## Integration design and API

The application passes the Android WebResourceRequest and the current page URI to the suspend function AdRequestBlocker.shouldBlock. The implementation is bound once at application scope. Both normal WebView requests and service-worker requests use this path. A match returns an empty HTTP 403 (`Blocked by Dilobra`) with caching disabled and `Cross-Origin-Resource-Policy: same-origin` / `X-Content-Type-Options: nosniff`. Traffic that passes the filter still goes through the browser's separate tracker checks. HTTPS upgrades, malicious site protection and user exceptions remain independent.

The engine only checks HTTP and HTTPS subresources. Navigation and requests without a web page context pass through. Browser preferences and per-site exceptions are checked before calling Rust. The WebView request headers and filename provide the resource type. One shared, thread-safe engine reads the cached updated snapshot or packaged rules on the first eligible request. This bridge never sends URLs over the network. If loading the native library or rules fails, `BraveEngine` falls back to the bundled `dilobra-fallback.txt` domain list so blocking stays active.

For pages where protection is enabled and not allow-listed, `AdRequestBlocker.pageScript` generates per-document cosmetic CSS rules and bundled uBlock Origin scriptlets injected via `BrowserWebViewClient`. A bounded selector scan (`class` and `id` names only) runs after checking protection and site exceptions. Executable scriptlets always stay bundled inside the app; daily unmetered background updates (`FilterUpdates`) fetch text filter lists only from `raw.githubusercontent.com` and `easylist-downloads.adblockplus.org`, validate and compile them in Rust, and keep the previous rules on any failure. Ad Blocking settings include a **Super AdBlock Test** link that opens `https://superadblocktest.com/` in a new normal tab only when tapped.

## Rebuilding and updating the list

Normal Android builds package the four prebuilt libraries from ../src/main/jniLibs and the compiled rules from ../src/main/assets. No Rust toolchain is needed for a normal Gradle build.

To regenerate them, use Rust with Cargo, Python 3 and an Android NDK. The tested build used Rust 1.100.1, NDK r30 and Android API 28. On a computer with rustup, install the Android targets first.

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/30.0.16248370"
sh build.sh
```

On Termux, use the matching Rust standard library packages for the four targets. The build script uses the Termux Clang driver with the configured Android NDK sysroot.

The script compiles EasyList on the host, runs the Rust tests, builds for ARM64, ARMv7, x86_64 and x86, then regenerates the attribution file. The JNI exports depend on the Kotlin package and class name of BraveNative. Keep the class protected from renaming.

Rules stay fixed until the next app update. To refresh them, replace easylist.txt with a reviewed copy of the official EasyList subscription and rerun the script. Ship the rebuilt data and libraries together. Never deserialize user-provided or downloaded binary rules.

## Verification

Run the module tests from the repository root with `./gradlew :ad-blocking-impl:testDebugUnitTest`. Check the browser's ad blocking switch and site exceptions with a real WebView. An ordinary article and its images should load, a matching ad request should receive HTTP 403, and disabling protection on the page should bypass both network filtering and page cleanup. A different tracker protection may still block a known tracker independently.
