# Contributing to pnifox / راهنمای مشارکت در pnifox

Thank you for helping improve **pnifox**! Contributions—bug fixes, protocol improvements, documentation updates, UI refinements, and tests—are very welcome.

## Development Setup / آماده‌سازی محیط توسعه

1. Fork the repository on GitHub and clone your fork:
   ```bash
   git clone https://github.com/hiddenpni-maker/pnifox.git
   cd pnifox
   ```
2. Install **JDK 17** and **Android SDK (API 35)** (`ANDROID_HOME` set, or use Android Studio).
3. *(Optional for Windows binaries / Go cores)*:
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts/fetch-windows-cores.ps1
   ```
4. Create a feature branch from `main`:
   ```bash
   git checkout -b fix/my-improvement
   ```

## Running Tests Before Submitting a PR / اجرای تست‌ها

Please ensure all relevant unit tests and compilations pass after your final edit:

```bash
# Shared JVM & Windows Desktop unit tests
./gradlew :core:model:test :core:shared:test :desktop:test --no-daemon

# Android unit tests & debug Kotlin compilation
./gradlew :core:network:testDebugUnitTest :core:vpn:testDebugUnitTest :app:compileDebugKotlin --no-daemon
```

## Guidelines / اصول کدنویسی و PR

- **Never commit secrets, API keys, tokens, keystore passwords, or binary core dumps.**
- Keep platform-neutral logic (`ShareLinkParser`, config builders, update checks, diagnostics scrubbing) inside `:core:shared` so Android and Windows share the same behavior and tests.
- Add unit tests for bug fixes or parser/config changes in `:core:shared:test` or `:desktop:test`.
- Keep PRs focused, use clear commit messages, and fill out the Pull Request template checklist.

## Release Signing (GitHub Actions) / امضای نسخه انتشار

`.github/workflows/build-pni.yml` builds both Android APKs and Windows packages and publishes one combined GitHub Release on `v*` tags. To sign release APKs permanently in CI, configure these repository Secrets (or legacy `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`):

- `ANDROID_KEYSTORE_BASE64`: Base64-encoded `.jks` keystore file
- `ANDROID_KEYSTORE_PASSWORD`: Keystore password
- `ANDROID_KEY_ALIAS`: Signing key alias
- `ANDROID_KEY_PASSWORD`: Signing key password
