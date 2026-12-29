<div align="center">

# Frog Reader

**A modern, offline e-book reader and reading tracker for Android.**

Built natively with **Kotlin**, **Jetpack Compose**, **Material 3**, and a custom **Rust** reading engine — fast, distraction-free, and free of accounts or cloud lock-in.

<p>
  <a href="https://github.com/KNITIPKA/frog-reader/releases/tag/beta-4"><img src="https://img.shields.io/badge/Download-BETA%204-2f7356?style=for-the-badge&logo=github&logoColor=white" alt="Download Beta 4" height="32" /></a>
</p>
<p>
  <a href="https://developer.android.com/"><img src="https://img.shields.io/badge/Android-9.0%2B-6e7781?style=flat-square&logo=android&logoColor=white" alt="Android 9.0+" height="20" /></a>
  <a href="https://github.com/KNITIPKA/frog-reader/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/KNITIPKA/frog-reader/ci.yml?style=flat-square&branch=main&label=CI&logo=github" alt="CI" height="20" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0--only-6e7781?style=flat-square" alt="License GPL-3.0-only" height="20" /></a>
  <a href="https://kotlinlang.org/"><img src="https://img.shields.io/badge/Kotlin-6e7781?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" height="20" /></a>
  <a href="https://developer.android.com/compose"><img src="https://img.shields.io/badge/Jetpack%20Compose-6e7781?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" height="20" /></a>
  <a href="https://www.rust-lang.org/"><img src="https://img.shields.io/badge/Rust-6e7781?style=flat-square&logo=rust&logoColor=white" alt="Rust" height="20" /></a>
</p>

[Changelog](CHANGELOG.md) · [All Releases](https://github.com/KNITIPKA/frog-reader/releases) · [Report a Bug](https://github.com/KNITIPKA/frog-reader/issues)

</div>

<p align="center">
  <img src="assets/banners/frogreader-light.webp" alt="Frog Reader — Light & Beige Themes" width="100%" />
</p>

<p align="center">
  <img src="assets/banners/frogreader-dark.webp" alt="Frog Reader — Midnight & Dark Themes" width="100%" />
</p>

---

## Why Frog Reader

**Modern Material 3 UI**<br />
Clean, cover-first library with chapter progress, **Light / Beige / Midnight** themes with optional Material You dynamic colors, and switchable **Floating** or **Classic** reader controls.

**Native Rust Reading Engine**<br />
Renders books directly (not a WebView wrapper) while respecting publisher CSS, illustrations, tables, poetry, and footnotes. Supports paged (*Slide, Stack, Page curl*) and scroll modes, per-book typography, and custom TTF/OTF fonts.

**Offline Reading Tracker**<br />
Daily reading goals, streaks, quotes, and highlights, alongside a [Reading Queue](docs/reading-queue.md) and [Reading Log](docs/reading-log.md) for both digital and paper books — with statuses (*Reading, Finished, Abandoned*), reading dates, reviews, ratings, and rereads.

**Local-First & Easy Backups**<br />
No accounts, ads, or telemetry. Export full backups (with book files) or lightweight data-only snapshots, or schedule automatic backups to any local or synced folder (e.g., Google Drive or Dropbox).

---

## Supported Formats

| Format | Supported Variants |
| :--- | :--- |
| **EPUB** | `EPUB 2` `EPUB 3` |
| **FictionBook** | `FB2` `FB2 ZIP` |
| **Kindle & Mobipocket** | `MOBI` `KF8` `AZW3` `PalmDoc` |
| **PDF** | `PDF` |
| **Markdown** | `MD` |
| **Plain Text** | `TXT` |

> [!NOTE]
> **Current limitations:** DRM-protected books, Amazon KFX, and fixed-layout EPUB/KF8 are currently unsupported.

---

## Roadmap

- [ ] **Text-to-speech (TTS)** — built-in read-aloud functionality with optional on-device AI narration.
- [ ] **Reading analytics** — detailed statistics and insights into reading habits.
- [ ] **Achievements** — reading milestones and unlockable achievements.
- [ ] **OLED theme** — a true-black theme for OLED and AMOLED displays.
- [x] **RTL support** — full right-to-left text rendering, layout, and navigation for languages such as Arabic and Hebrew.
- [ ] **Localization** — multilingual interface with translations beyond English.
- [ ] **F-Droid release** — distribution through the F-Droid repository.

---

## Build from Source

**Prerequisites:**
* **JDK 21**
* **Android SDK 37** (`minSdk 28` / `targetSdk 36`)
* **rustup** (`frogreader-core` is compiled natively via Rust)

```sh
git clone [https://github.com/KNITIPKA/frog-reader.git](https://github.com/KNITIPKA/frog-reader.git)
cd frog-reader
rustup show
cargo install cargo-ndk --version 4.1.2 --locked
./gradlew test :app:assembleDebug
```

Engine internals, benchmarks, and release signing are documented in [rust/README.md](rust/README.md) and [CONTRIBUTING.md](CONTRIBUTING.md).

---

## Say Thanks

The app is free, with no ads. If you would like to say thanks, you can leave a tip. It is entirely optional.

<a href="https://send.monobank.ua/jar/25FVZDGSDN"><img src="https://img.shields.io/badge/Leave%20a%20tip-db5f64?style=for-the-badge&logo=githubsponsors&logoColor=white" alt="Leave a tip" height="32" /></a>

---

## Feedback & License

> [!TIP]
> Reporting a crash or broken layout? Go to <kbd>Settings</kbd> → <kbd>About</kbd> → <kbd>Copy diagnostic info</kbd> and attach it to your report (along with a sample file if possible).

<p align="center">
  <a href="https://github.com/KNITIPKA/frog-reader/issues"><img src="https://img.shields.io/badge/GitHub-Issues-181717?style=for-the-badge&logo=github&logoColor=white" alt="GitHub Issues" /></a>
  <a href="https://t.me/knitipka"><img src="https://img.shields.io/badge/Telegram-@knitipka-26A5E4?style=for-the-badge&logo=telegram&logoColor=white" alt="Telegram" /></a>
  <a href="https://signal.me/#eu/gXfCfTAgdX8qNuAaZ-L3ozxFAJ0qb1ObkD9t2TNTVr6iPYYMhVVOSrXw-5pjdEjb"><img src="https://img.shields.io/badge/Signal-Message-3A76F0?style=for-the-badge&logo=signal&logoColor=white" alt="Signal" /></a>
  <a href="mailto:knitipka@proton.me"><img src="https://img.shields.io/badge/Email-Proton-6D4AFF?style=for-the-badge&logo=protonmail&logoColor=white" alt="Email" /></a>
</p>

<p align="center">
  Licensed under <strong>GNU GPL-3.0-only</strong> (<a href="LICENSE">LICENSE</a>) · Third-party notices in <a href="THIRD_PARTY_NOTICES.md">THIRD_PARTY_NOTICES.md</a>
</p>
