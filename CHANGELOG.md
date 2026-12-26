# Changelog

## 1.3.0-dev.3 (2026-12-26)

- Fix protected BaseFragment field access so 👻 badge renders cleanly in Chats (Telegram 👻) and self Profile without replacing custom emoji status.

## 1.3.0-dev.2 (2026-12-26)

- Fix ART VerifyError in Settings and update Chats DialogStoriesCell header for Telegram 👻 indicator.

## 1.3.0-dev.1 (2026-12-26)

- Show a 👻 indicator when Ghost Mode is enabled in Chats (Telegram 👻), Contacts (Contacts 👻), Settings, and self Profile without replacing the user's custom emoji status.

## 1.2.1-dev.1 (2026-12-26)

- Show actual last seen activity time in self profile when Ghost Mode is enabled instead of a static label.

## 1.2.0-dev.1 (2026-12-26)

- Auto-switch VibeGram UI between Russian and English based on Telegram's active in-app language.
- Add Feedback section under VibeGram Settings -> About with prefilled GitHub bug report, feature request link, and safe diagnostics copy.

## 1.1.0-dev.2 (2026-12-26)

- Add optional deferred sending in Ghost Mode (10s / 15s / 30s delay) without leaving the active chat.

## 1.1.0-dev.1 (2026-12-26)

### Added
- Add automatic deferred scheduled send when Ghost Mode is enabled so outgoing messages do not expose online status.
- Add native toggle and configurable delay (10s / 15s / 30s) under VibeGram Settings -> Privacy.

## 1.0.1-dev.1 (2026-12-26)

### Fixed
- Darken chat wallpaper canvas to true black (#000000) in AMOLED mode with a softly visible lighter pattern.

## 0.2.0-dev.6 (2026-12-26)

### Added
- Add Hide Stories patch to optionally hide the Stories shelf and avatar story rings via VibeGram Settings -> Chats -> Stories.

## 0.2.0-dev.5 (2026-12-26)

### Added
- Add Unlock Content Restrictions patch to allow copying, saving, and screenshots in protected chats and channels.
- Add live toggles under VibeGram Settings -> Chats -> Content Restrictions.

## 0.2.0-dev.4 (2026-12-26)

### Added
- Add Hide Sponsored Messages patch to hide channel ads, video ads, and feed ads.
- Add Chats category screen to VibeGram Settings with a live toggle for sponsored messages.

## 0.2.0-dev.3 (2026-12-26)

### Fixed
- Override ProfileActivity self-profile Online lookup so local Profile displays Ghost Mode status when active.

## 0.2.0-dev.2 (2026-12-26)

### Changed
- Enable VibeGram Settings, AMOLED Theme, and Ghost Mode by default so Morphe Manager quick updates apply all core patches automatically.

## 0.2.0-dev.1 (2026-12-26)

### Added
- Push immediate offline status when enabling Ghost Mode.
- Add toggle to display Ghost Mode status in the local Profile screen.
- Add module count and live reset-all-settings action in About.
- Add shared Chats category foundation and deterministic category ordering.

## 0.1.0-dev.6 (2026-12-26)

### Added
- Add Ghost Mode patch to block outgoing read receipts, typing status, story views, and online status.
- Add Privacy category screen to VibeGram Settings with a master toggle, four individual filters, and live status summary.

## 0.1.0-dev.5 (2026-12-26)

### Added
- Display the patch bundle version automatically inside VibeGram Settings under About and in the About category subtitle.

## 0.1.0-dev.4 (2026-12-26)

### Added
- Reorganize VibeGram Settings into a multi-level hierarchy with dedicated group screens for Appearance and About.

### Fixed
- Prevent SharedPreferences crashes in isolated Android background processes during app startup.

## 0.1.0-dev.3 (2026-12-26)

### Fixed
- Embed the real bundle version in the MPP manifest so Morphe Manager displays the patch version instead of unspecified.

## 0.1.0-dev.2 (2026-12-26)

### Added
- Add AMOLED Theme patch with true-black surfaces across Telegram and VibeGram Settings.
- Add live AMOLED theme toggle under VibeGram Settings.

### Fixed
- Shorten target version text in VibeGram Settings so the build number fits without truncation.

## 0.1.0-dev.1 (2026-12-26)

### Added
- Add VibeGram Settings section to Telegram 13.4.6 settings.
- Match Telegram's native settings layout and active theme.
- Add an extensible settings registry for future patches.
