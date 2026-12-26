# VibeGram Patches

An independently developed patch bundle for Telegram Android (`org.telegram.messenger`, target `13.4.6`, build `74211`) compatible with Morphe tooling.

## Project layout

- `patches/` — Kotlin patch definitions packaged into an `.mpp` bundle.
- `extensions/` — Android extension module (`extensions/extension.mpe`) and ProGuard/R8 rules.
- `stubs/telegram-api/` — compile-only stubs for obfuscated Telegram classes (never packaged into the extension DEX).
- `docs/` — project context ([docs/CONTEXT.md](docs/CONTEXT.md)), architecture, roadmap, research, and reports.
- `.github/workflows/build-mpp.yml` — CI-only MPP build, SHA-256 generation, and artifact upload.

## Included patches (`main`)

- **VibeGram Settings** — adds a native multi-level VibeGram Settings section to Telegram Settings (`13.4.6`) with category screens, extensible settings registry, and full native Telegram theme inheritance.
- **AMOLED Theme** — applies a true-black (`#000000`) AMOLED palette with elevated dark cards (`#0E0E0E`) across Telegram and VibeGram Settings whenever a dark Telegram theme is active, with a live toggle under *VibeGram Settings → Оформление*.
- **Custom API Credentials** — lets users supply `api_id` and `api_hash` locally as patcher options without embedding credentials in the repository or bundle.
- **VibeGram Build Check** — metadata-only no-op patch (`default = false`) used to verify MPP packaging.

See [docs/CONTEXT.md](docs/CONTEXT.md) for verified readiness levels per patch.

## Pre-release source (Morphe Manager)

Pre-release builds are published on the `dev` branch:

- Direct manifest URL: `https://raw.githubusercontent.com/AlexRahvalov/VibeGram-Patches/dev/patches-bundle.json`
- Repository branch URL: `https://github.com/AlexRahvalov/VibeGram-Patches/tree/dev`

## CI artifact

The **Build MPP** workflow builds `patches/build/libs/patches-*.mpp`, writes a `SHA256SUMS` file, and uploads both as a workflow artifact. Documentation-only changes under `docs/**` are ignored.

Builds and tests are run only in GitHub Actions. Do not run Gradle, `javac`, JUnit, or Android SDK locally.

## License

This repository is licensed under the GNU General Public License, version 3.0 only (`GPL-3.0-only`). See [LICENSE](LICENSE). Third-party dependencies and external components may have separate licenses.
