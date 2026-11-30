<div align="center">

# 🐸 FrogReader

**A modern, offline e-book reader and reading tracker for Android.**

Built natively with **Kotlin**, **Jetpack Compose**, **Material 3**, and a custom **Rust** reading engine — fast, distraction-free, and free of accounts or cloud lock-in.

[![Release](https://img.shields.io/badge/Release-BETA%203-2f7356?style=for-the-badge&logo=android&logoColor=white)](https://github.com/KNITIPKA/frog-reader/releases/tag/beta-3)
[![Android](https://img.shields.io/badge/Android-9.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com/)
[![CI](https://img.shields.io/github/actions/workflow/status/KNITIPKA/frog-reader/ci.yml?branch=main&label=CI&logo=github&style=for-the-badge)](https://github.com/KNITIPKA/frog-reader/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-GPL--3.0--only-blue?style=for-the-badge)](LICENSE)

<br />

[![Download BETA 3](https://img.shields.io/badge/⬇%20Download%20BETA%203%20(Android%209.0%2B)-2f7356?style=for-the-badge)](https://github.com/KNITIPKA/frog-reader/releases/tag/beta-3)

[Changelog](CHANGELOG.md) · [All Releases](https://github.com/KNITIPKA/frog-reader/releases) · [Formats](#-supported-formats) · [Roadmap](#-roadmap) · [Build](#-build-from-source) · [Report a Bug](https://github.com/KNITIPKA/frog-reader/issues)

</div>

> [!WARNING]
> **Beta software:** FrogReader is not on Google Play yet, and bugs remain. Export a backup before upgrading.

<p align="center">
  <img src="assets/banners/frogreader-light.webp" alt="FrogReader — Light & Beige Themes" width="100%" />
  <br />
  <sub><i>Light &amp; Beige themes</i></sub>
</p>

<p align="center">
  <img src="assets/banners/frogreader-dark.webp" alt="FrogReader — Midnight & Dark Themes" width="100%" />
  <br />
  <sub><i>Midnight &amp; Dark themes</i></sub>
</p>

---

## ✨ Why FrogReader

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>🎨 Modern Material 3 UI</h3>
      Clean, cover-first library with chapter progress, <strong>Light / Beige / Midnight</strong> themes with optional Material You dynamic colors, and switchable <strong>Floating</strong> or <strong>Classic</strong> reader controls.
    </td>
    <td width="50%" valign="top">
      <h3>🦀 Native Rust Reading Engine</h3>
      Renders books directly (not a WebView wrapper) while respecting publisher CSS, illustrations, tables, poetry, and footnotes. Supports paged (<em>Slide, Stack, Page curl</em>) and scroll modes, per-book typography, and custom TTF/OTF fonts.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>📚 Offline Reading Tracker</h3>
      Daily reading goals, streaks, quotes, and highlights, alongside a <a href="docs/reading-queue.md">Reading Queue</a> and <a href="docs/reading-log.md">Reading Log</a> for both digital and paper books — with statuses (<em>Reading, Finished, Abandoned</em>), reading dates, reviews, ratings, and rereads.
    </td>
    <td width="50%" valign="top">
      <h3>🔒 Local-First &amp; Easy Backups</h3>
      No accounts, ads, or telemetry. Export full backups (with book files) or lightweight data-only snapshots, or schedule automatic backups to any local or synced folder (e.g., Google Drive or Dropbox).
    </td>
  </tr>
</table>

---

## 📖 Supported Formats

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

## 🗺️ Roadmap

- [ ] **Text-to-speech (TTS)** — built-in read-aloud functionality with optional on-device AI narration.
- [ ] **Reading analytics** — detailed statistics and insights into reading habits.
- [ ] **Achievements** — reading milestones and unlockable achievements.
- [ ] **OLED theme** — a true-black theme for OLED and AMOLED displays.
- [ ] **RTL support** — full right-to-left text rendering, layout, and navigation for languages such as Arabic and Hebrew.
- [ ] **Localization** — multilingual interface with translations beyond English.
- [ ] **F-Droid release** — distribution through the F-Droid repository.

---

## 🛠️ Build from Source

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

## 💬 Feedback & License

> [!TIP]
> Reporting a crash or broken layout? Go to <kbd>Settings</kbd> → <kbd>About</kbd> → <kbd>Copy diagnostic info</kbd> and attach it to your report (along with a sample file if possible).

<p align="center">
  <a href="https://github.com/KNITIPKA/frog-reader/issues">
    <img src="https://img.shields.io/badge/GitHub-Issues-181717?style=for-the-badge&logo=github&logoColor=white" alt="GitHub Issues" />
  </a>
  <a href="https://t.me/knitipka">
    <img src="https://img.shields.io/badge/Telegram-@knitipka-26A5E4?style=for-the-badge&logo=telegram&logoColor=white" alt="Telegram" />
  </a>
  <a href="https://signal.me/#eu/gXfCfTAgdX8qNuAaZ-L3ozxFAJ0qb1ObkD9t2TNTVr6iPYYMhVVOSrXw-5pjdEjb">
    <img src="https://img.shields.io/badge/Signal-Message-3A76F0?style=for-the-badge&logo=signal&logoColor=white" alt="Signal" />
  </a>
  <a href="mailto:knitipka@proton.me">
    <img src="https://img.shields.io/badge/Email-Proton-6D4AFF?style=for-the-badge&logo=protonmail&logoColor=white" alt="Email" />
  </a>
</p>

<p align="center">
  Licensed under <strong>GNU GPL-3.0-only</strong> (<a href="LICENSE">LICENSE</a>) · Third-party notices in <a href="THIRD_PARTY_NOTICES.md">THIRD_PARTY_NOTICES.md</a>
</p>
