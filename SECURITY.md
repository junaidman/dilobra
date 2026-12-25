# Dilobra Android security

## Report a concern privately

Email [bug@mohammadjunaid.site](mailto:bug@mohammadjunaid.site) with the Dilobra version, Android version and a short description of what you observed. Use a test page and dummy data where possible. Keep sensitive details out of public issues. Leave passwords, tokens, browsing history, private conversations and unredacted logs out of your report.

## Review upstream changes

Dilobra started from a source snapshot. The [original file inventory](MODIFICATIONS.md) records where it came from. The [review baseline](.github/duckduckgo-android-base) is the upstream commit used for the next comparison.

[Security checks](https://github.com/junaidman/dilobra/actions/workflows/dilobra-checks.yml) run on Mondays and on demand. Open the upstream job summary for the comparison. A green job means GitHub could compare the revisions. A nonzero count needs review and does not tell you how many changes relate to security.

1. Check [upstream releases](https://github.com/duckduckgo/Android/releases) and the changes since the baseline. Prioritize fixes affecting navigation, WebView, permissions, storage, autofill and bundled scripts. Review urgent fixes as soon as they are published.
2. Port applicable changes on a branch. Record the upstream commit, the affected Dilobra code and the tests in the pull request. Note why any change can be skipped.
3. Run the checks below. Test the affected feature on Android, including private tabs and site exceptions where relevant.
4. Advance the baseline to a full upstream commit ID only after reviewing the entire range and landing the required fixes. The workflow never merges code or updates the baseline.

## Run the checks

From the repository root, use Python 3 and the [native build prerequisites](ad-blocking/ad-blocking-impl/native/README.md). Install [cargo-audit](https://github.com/rustsec/rustsec/tree/main/cargo-audit) for the advisory check.

```sh
python3 scripts/test_android_policy.py
python3 scripts/offline_game_policy.py
(
  cd ad-blocking/ad-blocking-impl/native
  cargo audit
  cargo test --locked --lib -- --test-threads=1
)
```

The Android policy tests check the Play and F-Droid trust anchors, the cloud backup exclusions and the bundled filter manifest. The browser permits HTTP navigation. The filter updater has its own HTTPS host restrictions and declines redirects. Android device transfers can include history, site settings and WebView data. The cloud backup exclusions and device transfer rules are separate.

The offline game uses a content security policy that pins the inline scripts and style by hash. After reviewing an intentional change, run `python3 scripts/offline_game_policy.py --write` and inspect the resulting HTML diff. Check that the game loads offline in both normal and private tabs.

Choose **Run workflow** to include the Android unit tests for setup, ad blocking, bookmark import, sync and authentication. The scheduled jobs run the source checks, compare upstream and check the native engine against the RustSec advisory database. These checks cover specific controls. They do not verify every Android library, runtime permission or network request.

## Before releasing

Check the [release notes](https://github.com/junaidman/dilobra/releases) for the expected signing certificate. Verify the APK with Android SDK Build Tools and compare the certificate fingerprint separately from the file checksum.

```sh
apksigner verify --verbose --print-certs Dilobra.apk
sha256sum Dilobra.apk
```

If the signing identity changes unexpectedly, pause distribution and investigate. Keep signing material outside the repository.
