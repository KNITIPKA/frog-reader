# FrogReader — Release Signing Guide for AI Agents

## 1. Where the Release Key Lives (Local Machine — Outside Git)

- **Keystore**: `~/.frogreader-signing/frogreader-release.p12` (PKCS12, RSA-4096, alias `frogreader-release`, `CN=KNITIPKA, O=KNITIPKA`, valid until `2054-04-14`)
- **Credentials file**: `~/.frogreader-signing/signing.properties` (`chmod 600`)
  - Keys: `FROGREADER_KEYSTORE_PATH`, `FROGREADER_KEYSTORE_PASSWORD`, `FROGREADER_KEY_ALIAS`, `FROGREADER_KEY_PASSWORD`
- **Expected public certificate SHA-256**:
  - Colon-separated: `27:FA:5C:18:99:1F:E9:53:AC:25:BE:BD:7A:64:61:99:4A:90:42:AA:BA:93:E8:95:6A:AC:99:DA:6B:B9:A7:70`
  - Lowercase without colons: `27fa5c18991fe953ac25bebd7a6461994a9042aaba93e8956aac99da6bb9a770`

## 2. How to Build Signed Release Artifacts

The APK for GitHub is the `githubRelease` build: only it has the updater. Google Play gets the AAB and
F-Droid the APK of the ordinary `release` build. All release steps are in [releasing.md](releasing.md).

- **macOS `JAVA_HOME`**: `"/Applications/Android Studio.app/Contents/jbr/Contents/Home"`
- **Signed GitHub APK + Play AAB**:
  ```sh
  JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" \
    ./gradlew :app:assembleGithubRelease :app:bundleRelease \
    -PsigningProperties="$HOME/.frogreader-signing/signing.properties"
  ```
- **Outputs**:
  - `app/build/outputs/apk/githubRelease/app-githubRelease.apk`
  - `app/build/outputs/bundle/release/app-release.aab`
- **Alternative credential sources** supported by `app/build.gradle.kts`:
  - Environment variables (`FROGREADER_KEYSTORE_PATH`, `FROGREADER_KEYSTORE_PASSWORD`, `FROGREADER_KEY_ALIAS`, `FROGREADER_KEY_PASSWORD`)
  - A gitignored `signing.properties` at the repository root
- **Unsigned F-Droid / CI release build**:
  - Run `./gradlew :app:assembleRelease` with **no** signing properties or environment variables (`signingConfig = null`; `dependenciesInfo` is disabled in `app/build.gradle.kts`).

- **R8 test app for the owner's phone** (own id `knitipka.frogreader.r8`, release key, about 3 minutes):
  ```sh
  JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" \
    ./gradlew -PabiFilter=arm64-v8a :app:assembleR8Test \
    -PsigningProperties="$HOME/.frogreader-signing/signing.properties"
  adb install -r app/build/outputs/apk/r8Test/app-r8Test.apk
  adb shell cmd package compile -m speed-profile -f knitipka.frogreader.r8
  ```
  It is not for publishing. It never replaces the release or the debug app.

## 3. Mandatory Post-Build Verification Commands

Run these checks on every release APK before installing or uploading:

1. **Verify 16 KB page alignment (`zipalign`)**:
   ```sh
   zipalign -c -P 16 -v 4 app/build/outputs/apk/githubRelease/app-githubRelease.apk
   ```
2. **Verify signature & public certificate SHA-256 (`apksigner`)**:
   ```sh
   apksigner verify --verbose --print-certs app/build/outputs/apk/githubRelease/app-githubRelease.apk
   ```
   Confirm **V2 verified** AND that the certificate SHA-256 matches `27fa5c18991fe953ac25bebd7a6461994a9042aaba93e8956aac99da6bb9a770`.
3. **Verify manifest & metadata (`aapt2`)**:
   ```sh
   aapt2 dump badging app/build/outputs/apk/githubRelease/app-githubRelease.apk
   ```
   Confirm `package: name='knitipka.frogreader'`, `application-label:'Frog Reader'`, non-debuggable, and the expected `versionCode` / `versionName`.
4. **Name the APK and generate checksums for GitHub Releases** (installed apps look for exactly this name):
   ```sh
   cp app/build/outputs/apk/githubRelease/app-githubRelease.apk FrogReader-GitHub-<versionCode>-sdk<minSdk>.apk
   shasum -a 256 FrogReader-GitHub-<versionCode>-sdk<minSdk>.apk > SHA256SUMS.txt
   ```

## 4. Hard Rules for AI Agents (NEVER Violate)

- **NEVER** commit `*.p12`, `*.jks`, `*.keystore`, or `signing.properties` to Git.
- **NEVER** print, log, or echo keystore passwords into chat, commit messages, logs, or docs.
- **NEVER** overwrite or regenerate `~/.frogreader-signing/frogreader-release.p12` (changing the key breaks in-place updates for all installed users).
- **NEVER** sign a release APK/AAB with `debug.keystore` or reintroduce any debug-signing fallback.
- **ALWAYS** monotonically bump `code` in `version.properties` for each new release and verify with `apksigner` before installing or uploading.
- **ALWAYS** remind the developer to keep an offline backup of `~/.frogreader-signing/`.
