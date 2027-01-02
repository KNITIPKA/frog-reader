# Reader engine

`frogreader-core` is the native part of the app, called from Kotlin over JNI. It reads
archives, parses books, stores and searches parsed text, and draws the background grain.

## Build

Install rustup and put Cargo on `PATH`. `rust-toolchain.toml` pins Rust 1.90.0, the
Android targets, rustfmt and Clippy. Install the pinned Android builder:

```sh
rustup show
cargo install cargo-ndk --version 4.1.2 --locked
```

The Android SDK must contain NDK `30.0.16248370` and CMake `3.22.1`. Rust is required for
every APK and for unit tests. Gradle selects the NDK, API 28, four ABIs and 16 KiB ELF
alignment.

```sh
cargo test --workspace --manifest-path rust/Cargo.toml --locked
JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew test :app:assembleDebug
```

On Linux use the installed JDK 21 instead of the macOS `JAVA_HOME` above.
`-PcargoExecutable=/absolute/path/to/cargo` selects a nonstandard Cargo install; its
toolchain and cargo-ndk must be available in the build environment.

`cargoBuildHost` builds the library for unit tests into `app/build/rust/host`. Its
`test-hooks` feature adds a deliberate panic for those tests and must never be in an APK.
`cargoNdkBuild` builds without it and publishes to `app/build/generated/rustJniLibs`.

## Reading a book

- **EPUB**: `epub_frb.rs` reads the package, maps XHTML and CSS, finds notes and writes the
  finished book into the cache. Kotlin (`EpubParser`, `HtmlMapper`, `CssResolver`) maps the
  first document shown while the book is being prepared, and takes over when the native
  path refuses a book. Both must give the same result, so change them together.
- **FB2, TXT and single Markdown files** are written into the cache by Rust. Vaults are put
  together in Kotlin. **MOBI** records are unpacked by Rust and mapped by Kotlin.
- The ZIP reader checks entry checksums and sizes. Kotlin checks safe paths, size, the
  compression ratio and the total budget of one opening. Images go to temporary files and
  are published only when complete.

## Cache

- [FRB_FORMAT.md](FRB_FORMAT.md) describes the container, its limits and who owns a native
  session. `ChunkedContentCache` is the Kotlin side.
- [PAGE_INDEX_FORMAT.md](PAGE_INDEX_FORMAT.md) describes saved page positions.
- `openIndexed` reads chapters and navigation without the text. `readChapter` reads one
  chapter, search goes chapter by chapter, and notes are read when one is opened.
- A reader keeps its file open, so a cache replaced meanwhile cannot mix with the old one.
  Files are published atomically.
- Sizes and eviction are in [large-books.md](../docs/large-books.md).

A failed cache call is only a cache miss: the book is parsed again from its file. Panics are
caught at the JNI border; cancellation and fatal JVM errors go through.
