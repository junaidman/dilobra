# Dilobra 1.2 browser design

Home, its editors and the reader share a full-screen page stack owned by the current browser fragment.
Back removes one page. Destroying the tab discards the stack, including article text.
The switcher sorts a copy of the current mode’s open tabs by access time. The strip keeps their underlying order
so the next and previous gestures are stable. Its height participates in the existing split navigation insets.

The browser samples visible text locally. A separate engine WebView only receives text batches, the packaged
Bergamot WebAssembly worker and verified model bytes. It cannot navigate to sites or fetch outside resources.
The browser never exposes a JavaScript interface to a website. Original text nodes remain in the page for Undo.
A document change cancels the current translation. No text, URL or detection result goes to a translation service.

The production workflow prepares Japanese to English with `python3 scripts/prepare_bergamot.py` before
`:app:assemblePlayRelease`. Additional packs are optional downloads from Mozilla. The manifest pins sizes and
SHA-256 hashes. Non-English pairs use English as an intermediate language. A pack can be reused offline.
The release job signs the resulting APK with the existing Dilobra key, verifies the public certificate and
package, and stores the APK and checksum as a build artifact. Publishing a release is a separate action.
