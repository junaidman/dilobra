# Brave network ad blocking in Dilobra

Dilobra builds the Rust crate from [Brave adblock-rust v0.13.10](https://github.com/brave/adblock-rust/tree/v0.13.10) (commit `9f54c4b9a86600b89423e821f1166982ee2800f2`). Cargo.lock pins the crate archive and dependencies. The first lines of easylist.txt identify the exact [EasyList](https://easylist.to/easylist/easylist.txt) snapshot. See [the EasyList license](https://easylist.to/pages/licence.html) and the packaged notices in ../src/main/assets/dilobra-adblock-notices.txt.

## Integration design and API

The application passes the Android WebResourceRequest and the current page URI to the suspend function AdRequestBlocker.shouldBlock. The implementation is bound once at application scope. Both normal WebView requests and service-worker requests use this path. A match returns an empty HTTP 204 with caching disabled. Traffic that passes the filter still goes through the browser's separate tracker checks. HTTPS upgrades, malicious site protection and user exceptions remain independent.

The engine only checks HTTP and HTTPS subresources. Navigation and requests without a web page context pass through. Browser preferences and per-site exceptions are checked before calling Rust. The WebView request headers and filename provide the resource type. One shared, thread-safe engine reads the packaged rules on the first eligible request. This bridge never sends URLs over the network. If loading the native library or rules fails, the page can still load.

This integration uses network blocking and exception rules. It does not inject scripts, apply cosmetic CSS, rewrite URLs, implement Brave Shields, or guarantee removal of in-stream video ads. The scriptlet downloader and JavaScript injector from the previous video extension are no longer registered. User preferences are retained.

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

Run the module tests from the repository root with `./gradlew :ad-blocking-impl:testDebugUnitTest`. Check the browser's ad blocking switch and site exceptions with a real WebView. An ordinary article and its images should load, a matching ad request should receive HTTP 204, and disabling protection on the page should bypass this filter. A different tracker protection may still block a known tracker independently.
