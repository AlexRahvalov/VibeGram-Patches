# Changelog

## 1.3.0-dev.9 (2026-12-28)

### Added
- Automatic fallback to Telegram's native Keep-Alive NotificationsService (promoted to a quiet Foreground Service with AlarmManager restart) + Background Connection when Custom API Credentials are patched or when FCM registration is turned down by Telegram's server.
- Delivery mode selector (Auto / Keep-Alive / FCM only), background permission shortcuts, and live active transport status under Content -> Notifications.

## 1.3.0-dev.8 (2026-12-28)

### Changed
- Replace custom background service/wizard notification workarounds with native Google Firebase Push (FCM) registration repair (X-Android-Cert official SHA-1 restoration) and live FCM registration status under Content settings.

## 1.3.0-dev.7 (2026-12-28)

### Fixed
- Move VibeGramKeepAliveService into app.vibegram.extension and register its fully qualified class name in AndroidManifest.xml so Android resolves and starts the foreground service reliably.
- Separate VibeGramKeepAliveController for unnamed-package callers and log a warning if startForegroundService returns null.

## 1.3.0-dev.6 (2026-12-28)

### Added
- Dedicated top-level "Notifications" category in VibeGram Settings with delivery toggles, quick setup wizard, OEM permission shortcuts, and notification test.
- Out-of-the-box high-priority message channels (Lsm7.e0 hook) ensuring IMPORTANCE_HIGH (heads-up pop-up), sound, and vibration for newly created non-muted message channels, plus one-time rotation of degraded legacy channels.

### Fixed
- Fix post-login wizard detection (check La6c.h(i).o() across accounts instead of La6c.k() > 0 which evaluated 0 > 0 == false for primary account 0) and drive wizard from ActivityLifecycleCallbacks.onActivityResumed.

## 1.3.0-dev.5 (2026-12-28)

### Fixed
- Wait for Telegram account login completion inside LaunchActivity before starting the notification setup wizard.

## 1.3.0-dev.4 (2026-12-28)

### Added
- Run VibeGramKeepAliveService automatically when Background Notifications is enabled (independent of Edit History).
- Step-by-step post-login notification setup wizard (POST_NOTIFICATIONS -> Battery -> Autostart -> Channel/Silent Mode), opening specific muted channels and re-checking on return.
- "Test notification" button in Chats -> Notifications settings to verify sound & vibration.

### Fixed
- Apply Telegram pushService/pushConnection prefs once instead of overriding user choices on every launch, and disable/stop keep-alive service when toggled off.
- Open OEM Autostart settings directly without resolveActivity gating on Android 11+.

## 1.3.0-dev.3 (2026-12-28)

### Fixed
- Prompt Xiaomi/HyperOS users on clean install to check system Notification settings (Silent mode / sound & vibration) even before message channels exist, chaining after the battery/autostart setup dialog.

## 1.3.0-dev.2 (2026-12-28)

### Added
- Detect muted or disabled system message notification channels on launch and prompt to open Android notification settings.
- Add "System notifications (sound & vibration)" status and shortcut in VibeGram Chats -> Notifications settings.

## 1.3.0-dev.1 (2026-12-28)

### Added
- Added Background Notifications patch to keep Telegram's Restart on close (pushService) and Background connection (pushConnection) enabled for patched APKs without Google FCM.
- Added a one-time startup prompt (and settings actions under Content -> Notifications) to configure Unrestricted battery and OEM Autostart.

## 1.2.0 (2026-12-28)

### Added
- JSON settings export and import under VibeGram Settings -> About -> Backup, with an export choice dialog (Save to Download/Telegram/VibeGram/config or Share file via FileProvider cache), typed key allowlist validation, and live module reload.
- Actual Telegram version with mismatch warning, active module count, copy-on-tap patch version, Changelog/Repository links, and last backup timestamp in About.

## 1.1.0 (2026-12-27)

### Added
- Native chat-bubble Edit History screen showing previous message versions with centered date pills, corner timestamps, tap-to-copy, and Light/Dark/AMOLED theme support.
- Optional Keep alive in background foreground service toggle (off by default) and Background mode (battery) action under Edit History settings.

### Changed
- Shortened the message context menu item to "History" (placed before Delete) and simplified Edit History settings by removing the chat badge toggle and recent edits list.

### Fixed
- Darkened the cold-start splash screen and Theme.TMessages.Start resources (including values-night-v29) to true black #000000 when AMOLED theme is enabled.
- Hid avatar story rings and the Stories shelf by intercepting StoriesController.getStoryState, StoriesUtilities draw calls, and DialogsActivity shelf flags.
- Captured edit snapshots in MessagesStorage.putMessagesInternal, removed duplicate out-of-order entries, and stripped already-deleted (🗑) IDs before deleteMessages RPCs to prevent MESSAGE_ID_INVALID.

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
