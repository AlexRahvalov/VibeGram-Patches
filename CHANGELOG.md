# Changelog

## 1.1.0-dev.11 (2026-12-27)

### Fixed
- Stripped already-deleted (🗑) message IDs before sending deleteMessages RPCs so deleting preserved messages with 'Also delete for everyone' checked no longer fails with MESSAGE_ID_INVALID, and cleaned up removed markers from the local store.

## 1.1.0-dev.10 (2026-12-27)

### Fixed
- Allowed deleting messages that were already preserved with the Anti-Delete trash mark when the 'Also delete for everyone' checkbox is checked.

## 1.1.0-dev.9 (2026-12-27)

### Added
- Added an optional Keep alive in background toggle (off by default) backed by a minimal silent foreground service so Android keeps Telegram alive for local edit history capture.

## 1.1.0-dev.8 (2026-12-27)

### Changed
- Simplified Edit History settings by removing the chat badge icon toggle and the View recent edits list (open history directly from each message's History menu item).

## 1.1.0-dev.7 (2026-12-27)

### Added
- Added a Background mode (battery) action under Edit History settings to check and request unrestricted battery usage via the system dialog (with fallback to app settings).

## 1.1.0-dev.6 (2026-12-27)

### Fixed
- Prevented duplicate edit history entries when older message snapshots are re-saved out of order, and sorted versions chronologically.

## 1.1.0-dev.5 (2026-12-27)

### Fixed
- Captured message edit snapshots in MessagesStorage.putMessagesInternal so messages received during background push wake-ups, getDifference, and history sync are recorded even when the chat is not open.

## 1.1.0-dev.4 (2026-12-27)

### Changed
- Redesigned the Edit History screen to display previous message versions as Telegram-themed chat bubbles with centered date pills and corner timestamps (supporting Light, Dark, and AMOLED themes).
- Placed the History option before Delete/Report in the message context menu.

## 1.1.0-dev.3 (2026-12-27)

### Fixed
- Patched res/values-night-v29/styles.xml (where Telegram stores the #1f2732 dark splash background and windowSplashScreenBackground) to true black #000000.

## 1.1.0-dev.2 (2026-12-27)

### Fixed
- Set Theme.TMessages.Start window, system bars, and Android 12+ splash background resources to pure black so the cold-start screen is dark before LaunchActivity runs.
- Hid the Stories shelf and avatar story rings by intercepting StoriesController.getStoryState, StoriesUtilities ring/badge/segments draw calls, and DialogsActivity shelf visibility flags.

## 1.1.0-dev.1 (2026-12-27)

### Added
- Native Edit History screen showing previous message versions only, with tap-to-copy and Telegram/AMOLED theme support.
- Optional toggle to show the edit badge icon next to message timestamps (off by default).

### Changed
- Shortened the message context menu item to "History" and kept it available regardless of the badge toggle.

### Fixed
- Darkened the LaunchActivity startup window and system bars to true black when AMOLED theme and dark mode are active.
- Hid avatar story rings when Hide Stories is enabled by intercepting StoriesUtilities.hasStories and additional StoriesController checks.

## 1.0.0 (2026-12-27)

### Added
- VibeGram Settings: native multi-level settings hub (Ghost Mode, Content, Appearance, About) with live EN/RU localization, patch version display, prefilled GitHub bug report, feature request link, safe technical diagnostics copy, and settings reset with confirmation dialog.
- AMOLED Theme: true-black (#000000) palette, dark cards, and pure-black chat wallpaper with a subtle neutral doodle pattern when a dark Telegram theme is active, with automatic light-theme protection.
- Ghost Mode (off by default): blocks read receipts, typing status, story views, and online status; cascades dependent toggles off and restores online status immediately when disabled; shows real last seen time in self profile; optional deferred sending (10s, 15s, or 30s delay picker shown when enabled) that keeps the account offline without leaving the chat.
- Ghost Mode Indicator: independent patch showing a live ghost indicator in Chats, Contacts, Settings, and self Profile without replacing custom emoji statuses (toggle under Appearance).
- Hide Sponsored Messages: hides channel sponsored messages, video ads, and feed ads with a live toggle under Content.
- Unlock Content Restrictions (off by default): optionally lifts copy/forward/save limits and screenshot locks in protected chats and channels while keeping the Passcode lock screen and Secret Chats protected.
- Hide Stories (off by default): optionally hides the Stories bar in Chats and avatar story rings under Content.
- Anti-Delete (off by default): keeps deleted messages (yours and others') in non-secret chats and channels using a separate bounded database, marks them with a trash icon, and adds a clear-log action with confirmation under Content.
- Edit History (off by default): records local versions of edited messages in non-secret chats and channels, marks them with a pencil icon, adds an Edit history item to the message context menu with a chronological version dialog, and adds a recent-edits viewer and clear-history action under Content.
- Custom API Credentials (optional, off by default): supports supplying custom api_id and api_hash locally as patcher options without embedding secrets.
