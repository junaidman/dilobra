# Dilobra 1.3 browser design

Appearance owns the Home, wallpaper, quick action, toolbar and menu editors. They fill the activity
content area, with Back returning one level. The toolbar keeps its menu button even when all optional
buttons are hidden. Home and navigation preferences use stable keys shared with the browser.
Shortcut icons come from an open tab, a saved icon or a history visit. If favicon fetching is enabled,
the browser can also ask that website directly for its touch icon or favicon.

The regular browser strip holds one entry per distinct web URL in memory for this process. Home opens
a blank page without navigating the active website away. Blank pages and Duck Chat are excluded.
Tapping an entry switches to the live tab when possible, otherwise it revisits that URL. Closing
an entry also closes its matching live tab. Clearing history or burning regular browsing data clears
the list. The Fire strip only uses current Fire tabs and never reads or writes the regular list.

The website blocker exposes its existing process totals by request type. The VPN retains its tracker
detector. The separate app ad filter, screens, shared interfaces and native rules were removed.
YouTube and YouTube Music regular tabs defer window visibility changes during active playback.
The existing media session still handles explicit pause, stop and tab teardown.

The browser samples visible text locally. A separate engine WebView only receives text batches, the packaged
Bergamot WebAssembly worker and verified model bytes. It cannot navigate to sites or fetch outside resources.
The browser never exposes a JavaScript interface to a website. Original text nodes remain in the page for Undo.
A document change cancels the current translation. No text, URL or detection result goes to a translation service.

The production workflow prepares Japanese to English with `python3 scripts/prepare_bergamot.py` before
`:app:assemblePlayRelease`. Additional packs are optional downloads from Mozilla. The manifest pins sizes and
SHA-256 hashes. Non-English pairs use English as an intermediate language. A pack can be reused offline.
The release job signs the resulting APK with the existing Dilobra key, verifies the public certificate and
package, and stores the APK and checksum as a build artifact. Publishing a release is a separate action.
