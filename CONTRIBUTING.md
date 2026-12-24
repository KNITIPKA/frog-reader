# Contributing to FrogReader

Fixes for parsers and typography, interface improvements, tests and documentation are welcome.

## Set up

1. Install Android Studio with SDK Platform 37, Build Tools 37.0.0, NDK 30.0.16248370 and CMake 3.22.1.
2. Install [rustup](https://rustup.rs), then run `rustup show` in the project folder and `cargo install cargo-ndk --version 4.1.2 --locked`.
3. For the command line, point `JAVA_HOME` at a JDK 21. On macOS the one in Android Studio works:

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :app:assembleDebug
```

Add `-PabiFilter=arm64-v8a` to build for one processor type and save time.

## Before you write code

Read [ARCHITECTURE.md](ARCHITECTURE.md) and, for interface work, [docs/design-system.md](docs/design-system.md). Please keep to these rules:

- Keep `minSdk` at 28 and guard newer platform calls.
- Write library data through `BookRepository` in a transaction. Database changes need a migration, an exported schema and a test.
- Give every new field of a `@Serializable` model a default value.
- Keep old backups restorable.
- Take colors from theme roles.

## Check your change

```sh
./gradlew :app:testDebugUnitTest
cargo test --manifest-path rust/Cargo.toml --workspace --locked   # if you changed Rust
scripts/screens.sh library,stats all                              # if you changed the interface
./gradlew :app:lintDebug
```

Checks on your own books are optional: pass `-PtestBookDir=/path/to/books`. Test fixtures in the repository must be small and free to redistribute.

## Send it

1. Fork the repository and create a branch such as `fix/landscape-clipping`.
2. Use [Conventional Commits](https://www.conventionalcommits.org), for example `fix(reader): keep the last line visible in landscape`.
3. Open a pull request against `main`. For interface changes, attach before and after screenshots.

Do not commit books, book covers, signing keys, local settings, built APKs or screenshots with personal data.

FrogReader is licensed under [GPL-3.0-only](LICENSE), and contributions must be compatible with it. Keep the notices of third-party code and assets, see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Release steps are in [docs/releasing.md](docs/releasing.md).
