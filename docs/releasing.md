# Releasing Frog Reader

The currently published version is **Beta 5**, tag `beta-5`, `versionName = Beta 5`,
`versionCode = 9`, unified application ID `knitipka.frogreader`, display name
**Frog Reader**, requiring Android 9.0+ (`minSdk = 28`, `targetSdk = 36`,
`compileSdk = 37`). The source is licensed under GPL-3.0-only.

**BETA 4** is the first release shipping the built-in GitHub updater
(`FrogReader-GitHub-8-sdk28.apk`), upgrading seamlessly over **BETA 3**. Every
published build since then checks GitHub Releases in **Settings → Updates** and
offers an update whenever a newer compatible release is published.

## Prepare and verify

1. Compare the previous release tag with the complete source tree. Update
   `CHANGELOG.md`, `README.md`, and release notes without rewriting history.
2. Set the release `code` and `name` in `version.properties` deliberately. Android
   version codes must monotonically increase (BETA 2 used `code = 6`).
   Rebuilding must not mutate tracked files.
3. Review every staged path. Keep signing material (`*.p12`, `*.jks`,
   `*.keystore`, `signing.properties`), local books, generated reports, and
   APKs/AABs out of Git. Check `git diff --cached --check`.
4. Run all Rust and Android verification checks matching CI:
   ```sh
   cargo fmt --manifest-path rust/Cargo.toml --all -- --check
   cargo clippy --manifest-path rust/Cargo.toml --workspace --all-targets --all-features --locked -- -D warnings
   cargo test --workspace --manifest-path rust/Cargo.toml --locked
   JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" \
     ./gradlew test :app:assembleDebug :app:assembleGithubRelease :app:assembleRelease :app:lintDebug :app:lintGithubRelease :app:lintRelease :app:compileDebugAndroidTestKotlin --max-workers=2
   ```
   (On Linux, use the installed JDK 21 instead of the macOS `JAVA_HOME` above.)
5. To build signed release artifacts (GitHub APK and Play Store AAB), supply signing
   credentials outside Git via environment variables, `-PsigningProperties=<file>`,
   or a gitignored root `signing.properties` file, then run
   `:app:assembleGithubRelease :app:bundleRelease`. Omit ABI filters and splits
   so the GitHub APK contains all supported ABIs.
6. Verify the signed release APK with `apksigner verify --verbose --print-certs`
   and `zipalign -c -P 16 -v 4`. Confirm `applicationId = knitipka.frogreader`,
   display label `Frog Reader`, the `versionCode` and `versionName` from `version.properties`,
   `minSdk = 28`, `debuggable = false`, and that `dependenciesInfo` is absent.
   Record the APK and AAB SHA-256 digests.
7. Ensure the signing certificate matches the permanent production release key
   before distributing updates. Keep the private keystore backed up safely
   outside the repository.
8. Push reviewed commits to `main`, wait for CI, tag the verified commit
   and upload the signed APK plus `SHA256SUMS.txt` using the naming convention
   below. Mark beta releases as prereleases and link directly to their tag.

## Signing and F-Droid / Play Store readiness

A normal `:app:assembleRelease` or `:app:bundleRelease` without credentials
produces an **unsigned**, R8-optimized APK/AAB (`signingConfig = null`).
`dependenciesInfo` is disabled for both APKs and bundles (`includeInApk = false`,
`includeInBundle = false`) so Google's encrypted dependency metadata block is
omitted, supporting reproducible builds and F-Droid inclusion.

To produce a signed release build, provide these four credentials outside Git:

- `FROGREADER_KEYSTORE_PATH` (absolute path or path relative to the repo root)
- `FROGREADER_KEYSTORE_PASSWORD`
- `FROGREADER_KEY_ALIAS`
- `FROGREADER_KEY_PASSWORD`

Credentials can be supplied via:

1. Environment variables (`FROGREADER_KEYSTORE_*`),
2. `-PsigningProperties=/path/to/signing.properties`, or
3. A gitignored `signing.properties` file in the repository root.

No signing password or keystore belongs in source control. An incomplete
signing configuration fails the build loudly rather than silently emitting an
unsigned artifact.

### Production key transition (BETA 3)

Earlier alpha and beta builds (Alpha 3 through BETA 2) were signed with a
temporary local debug certificate (SHA-256
`a93ff3d583a37246449213a267e9e4f4f4d78adb878e0202fb5b3abdf5458603`). Starting
with **BETA 3**, Frog Reader uses a permanent external **PKCS12 RSA-4096**
production release keystore (`CN=KNITIPKA`) compatible with Google Play and
future in-place updates. Because Android enforces certificate continuity and
BETA 3 switches from pre-SQLite storage/backups to Room 3 + SQLite backup
format v4, moving from BETA 2 or earlier to BETA 3 requires a clean reinstall:
uninstall the older debug-signed beta, install BETA 3, and re-import your
original ebook/PDF files (pre-SQLite BETA 2 format v2 backups cannot be
restored directly into BETA 3). From BETA 3 onward, both in-place updates and
format v4 SQLite backup restores work seamlessly. See
[Android app signing](https://developer.android.com/studio/publish/app-signing).

## Distribution

### GitHub APK and in-app updates

1. Increase the release `code` and set the release `name` in `version.properties`.
   Build the universal APK with `:app:assembleGithubRelease` and the permanent
   release signing configuration documented in [the signing guide](signing-for-agents.md).
   The APK is under `app/build/outputs/apk/githubRelease/`.
2. Verify the APK with `apksigner` and `zipalign`. Take `versionCode` and `minSdk`
   from `aapt2 dump badging`, and copy the verified APK to
   `FrogReader-GitHub-<versionCode>-sdk<minSdk>.apk`. For example, a release with
   `versionCode=8` and `minSdk=28` uses `FrogReader-GitHub-8-sdk28.apk`.
   Verify that the APK contains `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`.
   Installed apps look for exactly this name, so never publish without it. Publish
   only this APK: a renamed copy makes update managers such as Obtainium ask people
   which file to install. Put the friendly name in the download link of the release
   notes instead, such as `[Frog Reader Beta 5](<APK URL>)`.
3. Generate `SHA256SUMS.txt` from the APK and upload both files to the draft
   release. Confirm GitHub's release asset API reports an `uploaded` asset with
   the same SHA-256 digest and byte count after publication. The updater uses
   the asset digest from the API and the APK's Android signing certificate.
   It offers the highest compatible `versionCode` from published beta and stable releases.
   [Immutable releases](https://docs.github.com/en/code-security/how-tos/secure-your-supply-chain/establish-provenance-and-integrity/prevent-release-changes)
   can lock the assets and tag against changes after publication.
4. Use the release title and the start of its notes for the version and changes
   people will see in FrogReader. Include installation requirements, known
   limitations, verification performed, licensing and the source tag. A BETA 3
   user installs the first updater-enabled GitHub APK over BETA 3 once. Later
   releases appear in **Settings → Updates**.

Publish store artifacts from the ordinary `release` build. Its Play Store AAB
uses `:app:bundleRelease`, and the F-Droid APK uses `:app:assembleRelease`.
Keep historical release tags, notes and asset names intact.
