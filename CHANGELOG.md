# Changelog

## 1.3.1-dev.3 (2026-12-26)

- Fix Ghost Mode disable leaving account offline: immediately reset MessagesController status state and push online status when Ghost Mode or Hide Online is turned off.

## 1.3.1-dev.2 (2026-12-26)

- Keep Ghost Mode master section first in Privacy settings.
- Skip SharedPreferences access in isolated child processes to avoid spurious warnings.
- Refresh Chats 👻 header automatically after cold start and network reconnects.

## 1.3.1-dev.1 (2026-12-26)

- Split Ghost Mode 👻 indicator into an independent Ghost Mode Indicator patch.
- Scope FLAG_SECURE bypass so Passcode lock screen and Secret Chats stay protected, and remove invalid status-bar hook.
- Default Unlock Content Restrictions toggles to off and add privacy-safe VibeGramLog error logging.
- Resolve R.string.Online and R.string.Contacts dynamically without hardcoded resource IDs.

## 1.3.0 (2026-12-26)

- Show a live 👻 indicator when Ghost Mode is enabled in Chats (Telegram 👻), Contacts (Contacts 👻), Settings, and self Profile.
- Place the profile 👻 indicator in a separate spaced slot without replacing the user's custom emoji status.
- Hide the 👻 indicator immediately across all tabs when Ghost Mode or the badge toggle is turned off.

## 1.2.1 (2026-12-26)

- Show actual last seen activity time in self profile when Ghost Mode is enabled instead of a static label.
- Update the Ghost Mode profile status toggle label in VibeGram Settings -> Privacy.

## 1.2.0 (2026-12-26)

- Auto-switch VibeGram Settings UI between Russian and English based on Telegram's selected in-app language without restarting.
- Add Feedback section under VibeGram Settings -> About with prefilled GitHub bug report, feature request link, and safe technical diagnostics copy.
- Add structured GitHub Issue Forms templates for bug reports and feature requests.

## 1.1.0 (2026-12-26)

- Add optional deferred message sending in Ghost Mode (10s, 15s, or 30s delay) so sending messages keeps your account offline.
- Keep you inside the active chat after a Ghost Mode deferred send instead of jumping to Scheduled Messages.
- Add native Deferred Send toggle and delay selector under VibeGram Settings -> Privacy.

## 1.0.1 (2026-12-26)

### Fixed
- Darken chat wallpaper canvas to true black (#000000) in AMOLED mode with a softly visible lighter doodle pattern.
- Darken chat service date pills in AMOLED mode and reload wallpaper automatically on live toggle.

## 1.0.0 (2026-12-26)

### Added
- Native multi-level VibeGram Settings hub (Privacy, Chats, Appearance, About) with live version display, module count, and live reset.
- True-black AMOLED Theme across Telegram and VibeGram Settings with live toggle and light-theme protection.
- Ghost Mode blocking read receipts, typing status, story views, and online status, with immediate offline push and local Profile status label.
- Hide Sponsored Messages for channel ads, video ads, and feed ads.
- Unlock Content Restrictions for copy/forward/save (noforwards) and screenshots (FLAG_SECURE).
- Hide Stories to optionally hide the Stories shelf and avatar story rings.
- Automated MPP integrity verification and SemVer release pipeline.

<!--
No release entries exist yet. Do not invent a version or date.
Add an entry only as part of an explicitly authorized release.

Required entry format:
## X.Y.Z (YYYY-MM-DD)

### Added
- Short, simple English sentence.

### Fixed
- Short, simple English sentence.

### Changed
- Short, simple English sentence.
-->
