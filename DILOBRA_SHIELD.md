# Dilobra shield and browser links

The primary privacy dashboard uses the public AdBlockerControls interface. The ad-blocking implementation owns the settings repository, temporary pause state and a process-scoped counter. Both the settings screen and the shield use the same preference. Enabling from the shield grants no additional telemetry consent. A site exception still takes priority. Reloading applies the choice to scripts already injected into the current page.

Only positive network filtering decisions increment the counter. The four totals cover all tabs in the current app process, including private tabs. They contain no URLs, domains, tab identifiers or event timestamps. Cosmetic changes and skipped video segments do not increment the totals. The counters reset on process death.

The bundled web dashboard exposes a report link even when its web form is disabled. The primary screen hides that link and skips the prompt after changing protection. Check the protectionHeader and link-action--rounded selectors when updating the dashboard package. The separate browser menu report flow remains available.

## Review checklist

- Open Settings, then check desktop download, feedback, terms, privacy and the AI help link. The pages should open without identifiers or survey parameters.
- Open the shield on a protected page. Switch Ad blocker off and on, reload and verify the setting in both screens. Check an excluded site and a temporary pause.
- Confirm that scripts, images, media and other network requests update separately. Reopening the shield should preserve totals. A fresh app process should start at zero.
- Check large text, landscape, dark mode and TalkBack. Verify the learn-more button and that changing site protection does not open a report.
- Search, account management, subscription terms, chat processing and sync still rely on their original service providers.
