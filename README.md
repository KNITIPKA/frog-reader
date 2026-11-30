# FrogReader 🐸📖

**A free, open-source e-book reader for Android.**

Built with **Kotlin, Jetpack Compose, and Material 3**, FrogReader pairs a native interface with a custom Rust reading engine, a personal library, and reading tracking tools — completely offline, with no account or cloud dependency.

[![Release](https://img.shields.io/badge/Release-BETA%203-2f7356?style=for-the-badge&logo=android&logoColor=white)](https://github.com/KNITIPKA/frog-reader/releases/tag/beta-3)
[![Android](https://img.shields.io/badge/Android-9.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0%2B-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Material 3](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![CI](https://img.shields.io/github/actions/workflow/status/KNITIPKA/frog-reader/ci.yml?branch=main&label=CI&logo=github&style=for-the-badge)](https://github.com/KNITIPKA/frog-reader/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-GPL--3.0--only-blue?style=for-the-badge)](LICENSE)

### [Download FrogReader BETA 3](https://github.com/KNITIPKA/frog-reader/releases/tag/beta-3)

[Changelog](CHANGELOG.md) · [All Releases](https://github.com/KNITIPKA/frog-reader/releases) · [Report a Bug](https://github.com/KNITIPKA/frog-reader/issues)

**Requires Android 9.0 or later.** Download the APK from the release assets and install it on your device.

> **Beta software:** Bugs and unfinished features remain, and FrogReader is not on Google Play yet. Export a backup before upgrading or testing development builds.

<p align="center">
  <img src="assets/banners/frogreader-light.webp" alt="FrogReader — Light & Beige Theme Showcase" width="100%" />
</p>

<p align="center">
  <img src="assets/banners/frogreader-dark.webp" alt="FrogReader — Midnight & Dark Theme Showcase" width="100%" />
</p>

## Features

- **Native Material 3 UI:** Light, Beige, and Midnight themes with optional Material You dynamic colors, smooth transitions, and Floating or Classic reader controls.
- **Customizable reading:** Paged (Slide, Stack, Page curl, None) or continuous scrolling, volume-key navigation, brightness control, screen wake lock, and per-book typography (bundled **Literata** and **IBM Plex Sans**, TTF/OTF import, spacing, margins, alignment, hyphenation, and RTL support).
- **Publisher-respecting engine:** Native rendering for publisher CSS, illustrations, tables, poetry, embedded fonts, expandable TOC, in-book search, rich footnotes, and jump-back history.
- **Library management:** Cover or list views, custom shelves, search, metadata editing, and ratings.
- **Reading hub:** Track streaks, daily goals, colored highlights, notes, and bookmarks alongside a [Reading Queue](docs/reading-queue.md) and [Reading Log](docs/reading-log.md) for both digital and physical books (including rereads and reviews).
- **Offline & private:** No accounts or telemetry. Supports full or data-only manual backups and scheduled automatic backups.

## Supported formats

| Format | Support |
| --- | --- |
| **EPUB 2 / 3** | Reflowable books, TOC, publisher CSS, images, embedded fonts, and selected advanced layouts |
| **FB2 / FB2 ZIP** | Sections, notes, poetry, formatting, and embedded images |
| **MOBI / KF8 / AZW3 / PalmDoc** | Kindle text and resource structures |
| **TXT** | UTF-8, marked UTF-16, and legacy Cyrillic encodings |
| **Markdown** | CommonMark, GFM tables, strikethrough, and heading navigation |
| **PDF** | Native rendering, zoom, outline, exact position, bookmarks, text search, selection, and highlights |

FrogReader renders books natively rather than via a full browser engine, so complex publisher layouts may have limitations. **KFX, DRM-protected books, and full fixed-layout EPUB/KF8 are not supported.** See [PDF support](docs/pdf-support.md) and the [EPUB rendering audit](docs/epub-standard-ebooks-audit.md) for technical details.

## Roadmap

- **Text-to-Speech:** Android TTS engines plus an optional on-device AI narration model.
- **Achievements & detailed statistics:** Reading milestones, streaks, time tracking, and personal records.
- **Profile-wide search:** Search across reading history, queue, quotes, and bookmarks.
- **True-black OLED theme.**
- **Ongoing engine & UI polish:** Better rendering fidelity, performance, and format compatibility.

## Build from source

Requires **JDK 21**, Android SDK **37** (`minSdk` 28, `targetSdk` 36), and **rustup** with Cargo on `PATH` (for the native `frogreader-core` Rust engine).

```sh
git clone [https://github.com/KNITIPKA/frog-reader.git](https://github.com/KNITIPKA/frog-reader.git)
cd frog-reader
rustup show
cargo install cargo-ndk --version 4.1.2 --locked
./gradlew test :app:assembleDebug
```

For native engine internals, pinned `cargo-ndk` setup, and benchmarks, see [rust/README.md](rust/README.md).

<details>
<summary>Release builds & signing (F-Droid / Play Store)</summary>

Release builds (`./gradlew :app:assembleRelease` or `:app:bundleRelease`) run R8 optimization and omit Google's encrypted `dependenciesInfo` block (`includeInApk = false`, `includeInBundle = false`) for reproducible F-Droid builds. Artifacts are unsigned by default.

To sign a release, set `FROGREADER_KEYSTORE_PATH`, `FROGREADER_KEYSTORE_PASSWORD`, `FROGREADER_KEY_ALIAS`, and `FROGREADER_KEY_PASSWORD` via:

- environment variables,
- `-PsigningProperties=/path/to/signing.properties`, or
- a gitignored `signing.properties` file in the repository root.

</details>

## Feedback & contributing

Found a crash or a book that renders incorrectly? Go to **Settings → About → Copy diagnostic info** and attach it to your report (along with a reproducible sample file if you can share it).

[GitHub Issues](https://github.com/KNITIPKA/frog-reader/issues) · [Telegram](https://t.me/knitipka) · [Signal](https://signal.me/#eu/gXfCfTAgdX8qNuAaZ-L3ozxFAJ0qb1ObkD9t2TNTVr6iPYYMhVVOSrXw-5pjdEjb) · [Email](mailto:knitipka@proton.me)

Pull requests, parser fixes, translations, and documentation improvements are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Licensed under **GNU GPL-3.0-only** — see [LICENSE](LICENSE). Third-party fonts, libraries, and assets retain their respective licenses; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
