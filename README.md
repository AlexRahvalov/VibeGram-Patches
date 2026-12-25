# VibeGram Patches

An independently developed patch bundle for Morphe-compatible tooling.

## Project layout

- `patches/` — patch definitions packaged into an `.mpp` bundle.
- `extensions/` — extension modules; the initial module is an empty build scaffold.
- `.github/workflows/build-mpp.yml` — CI-only MPP build, SHA-256 generation, and artifact upload.

## Build check

`VibeGram Build Check` is intentionally a no-op metadata patch. It has no execution block and does not change the target application. Its purpose is to verify the patch metadata and MPP packaging pipeline.

## CI artifact

The **Build MPP** workflow builds `patches/build/libs/patches-*.mpp`, writes a `SHA256SUMS` file, and uploads both as a workflow artifact. No GitHub Release, tag, APK, signing key, or Manager catalogue is produced.

Builds and tests are run only in GitHub Actions. Do not run Gradle, javac, JUnit, or Android SDK locally.
