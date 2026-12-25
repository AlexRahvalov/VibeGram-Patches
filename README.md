# VibeGram Patches

An independently developed patch bundle for Morphe-compatible tooling.

## Project layout

- `patches/` — patch definitions packaged into an `.mpp` bundle.
- `extensions/` — extension modules; the initial module is an empty build scaffold.
- `docs/` — project context, architecture, roadmap, research, and short reports.
- `.github/workflows/build-mpp.yml` — CI-only MPP build, SHA-256 generation, and artifact upload.

## Build check

`VibeGram Build Check` is a metadata-only no-op patch. It has no execution block and does not change the target application. The owner confirmed that the corrected MPP imports into Morphe Manager and that this single build-check patch is listed.

## CI artifact

The **Build MPP** workflow builds `patches/build/libs/patches-*.mpp`, writes a `SHA256SUMS` file, and uploads both as a workflow artifact. It runs on configured pushes and pull requests; documentation-only changes under `docs/**` are ignored. Manual workflow dispatch remains available.

No GitHub Release, tag, APK, signing key, or Manager catalogue is produced. Building an MPP does not prove that a patch can be applied to an APK.

Builds and tests are run only in GitHub Actions. Do not run Gradle, javac, JUnit, or Android SDK locally.

## License

This repository is licensed under the GNU General Public License, version 3.0 only (`GPL-3.0-only`). See [LICENSE](LICENSE). Third-party dependencies and external components may have separate licenses.
