# Contributing to Dilobra for Android

You can help with a phone, a documentation edit or a code change. This is an independent fork. Open issues and pull requests in [junaidman/dilobra](https://github.com/junaidman/dilobra) against **main**.

## Choose a small task

| What you have | A place to start | A useful result |
| --- | --- | --- |
| Android phone | [History search after deletion](https://github.com/junaidman/dilobra/issues/49) | Steps, Android and app versions, and whether the deleted row stayed gone |
| Android phone and a test page | [Retry after reconnecting](https://github.com/junaidman/dilobra/issues/89) | Whether one tap loads the correct section and Back avoids a loop |
| A text editor | [Screenshot descriptions](https://github.com/junaidman/dilobra/issues/104) | A text companion for the six images in display order |
| Kotlin test setup | [Bookmark round trips](https://github.com/junaidman/dilobra/issues/44) | A small fixture with nested folders, duplicate titles and non-Latin characters |

Check the issue for recent activity before starting. If a task is taken, browse [other starter issues](https://github.com/junaidman/dilobra/contribute). For a new idea, [describe the problem](https://github.com/junaidman/dilobra/discussions/categories/ideas) before investing in a large implementation.

## A first contribution from your phone

Try [issue #49](https://github.com/junaidman/dilobra/issues/49) with disposable test data.

1. In a regular tab, open `https://example.org/`. Open a second, unrelated test page.
2. Open History, search for `example.org` and delete only the matching test visit. Leave your other visits alone.
3. Clear the search, open the unrelated test page from History, then return to History. Search again.
4. Comment on the issue with the Dilobra version, Android version, expected result and what you saw. The removed entry should stay gone and the unrelated entry should remain.

Avoid posting screenshots of your real history. A short written result is enough. If you can reproduce a new problem, [file a bug](https://github.com/junaidman/dilobra/issues/new?template=bug_report.yaml).

## Your first pull request

For example, to work on the bookmark task, fork the repository on GitHub. Replace `YOUR_HANDLE` with your GitHub username.

```sh
git clone https://github.com/YOUR_HANDLE/dilobra.git
cd dilobra
git remote add upstream https://github.com/junaidman/dilobra.git
git fetch upstream main
git switch -c "test/YOUR_HANDLE/bookmark-round-trip" upstream/main
git grep -in 'import\|export' -- saved-sites/saved-sites-impl/src/test | head
```

Look at the existing [saved-sites tests](saved-sites/saved-sites-impl/src/test/java). Add a small, synthetic bookmark fixture with a nested folder, two identical titles and an accented name. Assert that a round trip preserves the hierarchy and escapes characters once. Run the relevant tests, review your diff and commit only the files you intended to change.

```sh
./gradlew :saved-sites-impl:testDebugUnitTest
git diff --check
git add -p
# Stage any new test files separately with git add before committing.
git status --short
git commit -m "Test bookmark round trips with repeated and accented titles"
git push -u origin HEAD
```

Use `git add <path>` for new files, since `git add -p` covers tracked files. Open a PR from your fork to `junaidman/dilobra:main`. Link the issue and include your test results. Public contributors can leave internal tracker fields blank. If a change affects a public API or several modules, discuss the design with maintainers first.

## Android build

For a documentation change, preview the Markdown and follow its links. For issue forms, validate the YAML. Neither task requires the Android SDK.

For Android work, use JDK 21, Python 3, the Android SDK command-line tools, Rust with Cargo and rustup, and the included Gradle wrapper. Set `ANDROID_HOME` to your SDK directory and put `sdkmanager` on your path. See the [APK build workflow](.github/workflows/build-dilobra-apk.yml) for the reference environment.

```sh
sdkmanager "platforms;android-36" "build-tools;36.0.0" "cmake;3.22.1" "ndk;30.0.16248370"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/30.0.16248370"
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
chmod +x gradlew
./gradlew :app:assemblePlayDebug
```

Use `./gradlew :app:assembleFdroidRelease` for the F-Droid flavor. The native build compiles the Rust filter engine. A local build uses a different signing setup from the published release. Use an emulator or separate test device to keep personal browsing data out of development.

## Find the relevant code

| Area | Start here |
| --- | --- |
| Request filtering | [Request flow](ad-blocking/readme.md) and [native build and tests](ad-blocking/ad-blocking-impl/native/README.md) |
| Navigation and tabs | [Browser code](app/src/main/java/com/duckduckgo/app/browser) |
| History | [History implementation](history/history-impl) and [tests](history/history-impl/src/test/java) |
| Bookmarks | [Saved sites](saved-sites) |
| Protection across apps | [App Tracking Protection](app-tracking-protection) |
| Language corrections | [Translation guide](TRANSLATIONS.md) |
| Screenshots | [Android store assets](fastlane/metadata/android/en-US/images/phoneScreenshots) |

Run focused tests first, for example `./gradlew :ad-blocking-impl:testDebugUnitTest`. For broader changes, use `./gradlew spotlessCheck` and `./gradlew jvm_checks`. Follow the [style guide](STYLEGUIDE.md). Explain what you tested and mention any checks you could not run.

## Protect personal information

Use fake bookmarks and test pages. Do not attach unredacted logs, account details, tokens, or browsing history. For a sensitive report, use [private feedback](https://dilobra.mohammadjunaid.site/feedback/) or email [bug@mohammadjunaid.site](mailto:bug@mohammadjunaid.site) with a brief description first.

Dilobra is distributed under the [project license](LICENSE). Preserve third-party notices and submit only work you have permission to share.
