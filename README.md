# FrogReader 🐸📖

**A modern, offline e-book reader and reading tracker for Android.**

Built natively with **Kotlin, Jetpack Compose, Material 3**, and a custom **Rust reading engine** — fast, distraction-free, and free of accounts or cloud lock-in.

[![Release](https://img.shields.io/badge/Release-BETA%203-2f7356?style=for-the-badge&logo=android&logoColor=white)](https://github.com/KNITIPKA/frog-reader/releases/tag/beta-3)
[![Android](https://img.shields.io/badge/Android-9.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com/)
[![CI](https://img.shields.io/github/actions/workflow/status/KNITIPKA/frog-reader/ci.yml?branch=main&label=CI&logo=github&style=for-the-badge)](https://github.com/KNITIPKA/frog-reader/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-GPL--3.0--only-blue?style=for-the-badge)](LICENSE)

### [Download BETA 3 (Android 9.0+)](https://github.com/KNITIPKA/frog-reader/releases/tag/beta-3)

[Changelog](CHANGELOG.md) · [All Releases](https://github.com/KNITIPKA/frog-reader/releases) · [Report a Bug](https://github.com/KNITIPKA/frog-reader/issues)

> **Beta software:** Not on Google Play yet, and bugs remain. Export a backup before upgrading.

<p align="center">
  <img src="assets/banners/frogreader-light.webp" alt="FrogReader — Light & Beige Themes" width="100%" />
</p>

<p align="center">
  <img src="assets/banners/frogreader-dark.webp" alt="FrogReader — Midnight & Dark Themes" width="100%" />
</p>

## Why FrogReader

- **Modern Material 3 UI** — Clean, cover-first library with chapter progress, Light/Beige/Midnight themes with optional Material You colors, and switchable Floating or Classic reader controls.
- **Native Rust reading engine** — Renders books directly (not a WebView wrapper) while respecting publisher CSS, illustrations, tables, poetry, and footnotes. Supports paged (Slide, Stack, Page curl) and scroll modes, per-book typography, and custom TTF/OTF fonts.
- **Offline reading tracker** — Daily reading goals, streaks, quotes, and highlights, alongside a [Reading Queue](docs/reading-queue.md) and [Reading Log](docs/reading-log.md) for digital and paper books — with statuses (Reading, Finished, Abandoned), reading dates, reviews, ratings, and rereads.
- **Local-first & easy to back up** — No accounts, ads, or telemetry. Export full backups (with book files) or lightweight data-only snapshots, or schedule automatic backups to any local or synced folder (e.g. Google Drive or Dropbox).

## Formats

**Supported:** EPUB 2/3 · FB2 / FB2 ZIP · MOBI / KF8 / AZW3 / PalmDoc · PDF · Markdown · TXT  
**Not supported:** DRM-protected books, KFX, and fixed-layout EPUB/KF8.

Technical details: [PDF support](docs/pdf-support.md) · [EPUB rendering audit](docs/epub-standard-ebooks-audit.md)

## Coming next

- **TTS & optional on-device AI narration**
- **Detailed reading statistics, achievements, and profile-wide search**
- **True-black OLED theme**

## Build from source

Requires **JDK 21**, **Android SDK 37** (`minSdk` 28 / `targetSdk` 36), and **rustup** (`frogreader-core` is built natively via Rust).

```sh
git clone [https://github.com/KNITIPKA/frog-reader.git](https://github.com/KNITIPKA/frog-reader.git)
cd frog-reader
rustup show
cargo install cargo-ndk --version 4.1.2 --locked
./gradlew test :app:assembleDebug
```

Engine internals, benchmarks, and release signing are documented in [rust/README.md](rust/README.md) and [CONTRIBUTING.md](CONTRIBUTING.md).

## Feedback & license

Reporting a crash or broken layout? Use **Settings → About → Copy diagnostic info** and attach it to your report (with a sample file if possible).

[GitHub Issues](https://github.com/KNITIPKA/frog-reader/issues) · [Telegram](https://t.me/knitipka) · [Signal](https://signal.me/#eu/gXfCfTAgdX8qNuAaZ-L3ozxFAJ0qb1ObkD9t2TNTVr6iPYYMhVVOSrXw-5pjdEjb) · [Email](mailto:knitipka@proton.me)

Licensed under **GNU GPL-3.0-only** ([LICENSE](LICENSE)). Third-party notices in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
