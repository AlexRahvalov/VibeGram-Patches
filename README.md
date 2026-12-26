# VibeGram Patches

An independently developed, modular Morphe patch suite for Telegram Android (`org.telegram.messenger`, target `13.4.6`, build `74211`).

## Included patches

| Patch | Default | Summary |
|---|---|---|
| **VibeGram Settings** | On | Native multi-level settings hub (*Privacy*, *Chats*, *Appearance*, *About*) with automatic EN/RU localization following Telegram's in-app language, live version display, module counter, prefilled GitHub bug report & safe diagnostics copy, and live settings reset. |
| **AMOLED Theme** | On | True-black (`#000000`) AMOLED palette with elevated OLED cards (`#0E0E0E`) and pure-black chat wallpaper (`#000000`) with a subtle neutral doodle pattern across Telegram and VibeGram Settings whenever a dark Telegram theme is active. |
| **Ghost Mode** | On *(toggle off)* | Blocks outgoing read receipts, typing status, story views, and online status, pushes immediate `offline=true` on enable, displays actual last seen activity time in self profile, supports deferred message sending (`10 / 15 / 30s`) without leaving the active chat, and shows a live `👻` indicator in Chats, Contacts, Settings, and self Profile without replacing custom emoji statuses. |
| **Hide Sponsored Messages** | On | Hides channel sponsored messages, video ads, and feed ads with a live toggle under *VibeGram Settings → Чаты*. |
| **Unlock Content Restrictions** | On | Bypasses chat/peer `noforwards` copy/save limits and `FLAG_SECURE` screenshot locks with separate live toggles under *VibeGram Settings → Чаты*. |
| **Hide Stories** | On *(toggle off)* | Optionally hides the Stories shelf in Chats and avatar story rings under *VibeGram Settings → Чаты*. |
| **Custom API Credentials** | Off | Supplies custom `api_id` and `api_hash` locally as patcher options without embedding secrets in the bundle. |
| **VibeGram Build Check** | Off | Metadata-only no-op patch used to verify `.mpp` packaging. |

See [docs/CONTEXT.md](docs/CONTEXT.md) for verified readiness levels and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for architectural details.

## Morphe Manager sources

- **Stable channel (`main`):**
  - Manifest URL: `https://raw.githubusercontent.com/AlexRahvalov/VibeGram-Patches/main/patches-bundle.json`
  - Repository URL: `https://github.com/AlexRahvalov/VibeGram-Patches`
- **Pre-release channel (`dev`):**
  - Manifest URL: `https://raw.githubusercontent.com/AlexRahvalov/VibeGram-Patches/dev/patches-bundle.json`
  - Repository branch URL: `https://github.com/AlexRahvalov/VibeGram-Patches/tree/dev`

## Project layout & CI

- `patches/` — Kotlin Morphe patch definitions.
- `extensions/` — Android extension (`extensions/extension.mpe`) and R8 keep rules (`extensions/proguard-rules.pro`).
- `stubs/telegram-api/` — compile-only stubs for Telegram `13.4.6 (74211)` classes (never packaged into `.mpe`).
- `scripts/verify_mpp.py` — automated `.mpp` integrity verifier (manifest version, DEX classes, 0 stub leaks, 0 class collisions, `patches-list.json` generation).
- `.github/workflows/build-mpp.yml` — CI build, integrity verification, SHA-256 checksum, and artifact upload.
- `.github/workflows/release.yml` — automated SemVer release pipeline (`dev` prereleases and `stable` releases, GitHub Release creation, and `patches-bundle.json` / `patches-list.json` / `CHANGELOG.md` updates).

Builds and tests run only in GitHub Actions. Do not run Gradle, `javac`, JUnit, or Android SDK locally.

## License

GNU General Public License, version 3.0 only (`GPL-3.0-only`). See [LICENSE](LICENSE). Third-party dependencies and external components may carry their own licenses.
