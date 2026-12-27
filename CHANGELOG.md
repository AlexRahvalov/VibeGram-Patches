# Changelog

## 1.6.3-dev.2 (2026-12-27)

### Fixed
- Always show the History context menu item when a message has saved previous versions even with the chat pencil badge disabled.

## 1.6.3-dev.1 (2026-12-27)

### Changed
- Replaced the Edit History popup dialog with a native themed screen showing previous message versions with tap-to-copy (AyuGram-style).
- Shortened the message context menu label to History.
- Made the pencil badge in chat bubbles optional (off by default).

## 1.6.2 (2026-12-27)

### Fixed
- Fixed Edit history option not appearing in the chat message context menu by hooking ChatActivity.createMenu right after fillMessageMenu with the exact icons, items, and options parameter order.

## 1.6.1 (2026-12-26)

### Added
- Added Edit history option directly in the chat message context menu (AyuGram-style) when a message has saved previous versions.
- Labeled versions as Original and Edit #N with timestamps in the native dialog.

## 1.6.0 (2026-12-26)

### Added
- Added Edit History patch (off by default) to record local versions of edited messages in non-secret chats and channels and mark them with a pencil icon.
- Added recent edits viewer and clear history action under VibeGram Settings -> Content.

## 1.5.0 (2026-12-26)

### Added
- Added Anti-Delete patch (off by default) to keep deleted messages in non-secret chats and channels and mark them with a trash icon.
- Added clear deleted log action with confirmation dialog under VibeGram Settings -> Content.

### Fixed
- Avoid opening the Anti-Delete database in isolated background processes.

## 1.4.0 (2026-12-26)

### Changed
- Reorganized VibeGram settings into Ghost Mode, Content, Appearance, and About categories.
- Removed redundant status sections and simplified About details.
- Updated Content subtitle to list active features.

### Added
- Added deferred send delay picker (10s, 15s, 30s) visible only when deferred sending is enabled.
- Added confirmation dialog before resetting VibeGram settings.

## 1.3.2 (2026-12-26)

### Fixed
- Turn off all dependent Ghost Mode sub-toggles when the master Ghost Mode switch is disabled, preserving the user's selection to restore on re-enable.
- Synchronize master and dependent Ghost Mode switches in both directions and migrate stale sub-toggles on startup.

### Changed
- Move the Ghost Mode 👻 indicator toggle from Privacy to Appearance (Theme -> Indicator -> Status).

## 1.3.1 (2026-12-26)

### Fixed
- Restore normal online status immediately when Ghost Mode or Hide Online is turned off by resetting MessagesController status state and pushing online status (#35).
- Scope FLAG_SECURE screenshot bypass so Telegram's Passcode lock screen and Secret Chats stay protected, and remove invalid status bar hook.
- Keep Ghost Mode master switch first in Privacy settings and refresh Chats 👻 header after cold start and network reconnects.
- Skip SharedPreferences access in isolated child processes to avoid spurious log warnings.

### Changed
- Split Ghost Mode 👻 header and profile indicator into an independent Ghost Mode Indicator patch.
- Default Unlock Content Restrictions toggles to off for safer defaults.
- Add privacy-safe VibeGramLog warning logger across extension error handlers and resolve R.string.Online and R.string.Contacts dynamically.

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
