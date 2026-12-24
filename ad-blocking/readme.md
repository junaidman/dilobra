# How Dilobra blocks ads

The browser makes two different decisions on a page. Should it fetch a resource? Should it display an element? This distinction helps explain what the shield counts.

## Follow a request

1. [BrowserWebViewClient](../app/src/main/java/com/duckduckgo/app/browser/BrowserWebViewClient.kt) handles WebView requests. Requests from service workers can also reach the filtering path.
2. [BraveAdBlocker](ad-blocking-impl/src/main/java/com/duckduckgo/adblocking/impl/BraveAdBlocker.kt) checks the page context, settings and site exceptions. It passes eligible HTTP and HTTPS subresources to the local [adblock-rust](https://github.com/brave/adblock-rust) engine.
3. A matching network rule can stop a request before it leaves the device. A separate tracker check can still apply when ad blocking is off.
4. Cosmetic rules and bundled scriptlets can hide page elements. For example, hiding an empty banner container can remove a blank space without blocking another network request.

## Where the rules come from

The [list manifest](ad-blocking-impl/src/main/assets/dilobra-lists.json) records sources including EasyList, EasyPrivacy, uBlock Origin, Brave and [HaGeZi Multi LIGHT](https://github.com/hagezi/dns-blocklists). Scriptlets ship with the app. [FilterUpdates](ad-blocking-impl/src/main/java/com/duckduckgo/adblocking/impl/FilterUpdates.kt) checks for text list updates on an unmetered connection. The app keeps the previous rules if an update fails.

## Test a page

Use a public test page you can describe without sharing browsing history. Compare the same page with the site switch enabled and disabled, then restore the original setting. Note whether the issue concerns a request, a visible element or a page control. **Settings → Ad Blocking → Super AdBlock Test** opens an external test site. A score describes that site's checks at the time of the run.

For the implementation details, test commands, build process and fallback rules, see the [native guide](ad-blocking-impl/native/README.md). Read the [filter and scriptlet notices](ad-blocking-impl/src/main/assets/dilobra-adblock-notices.txt) before changing bundled rules.
