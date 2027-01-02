# Build quality

Dependency versions are in `gradle/libs.versions.toml`, the Gradle version is in
`gradle/wrapper/gradle-wrapper.properties`, SDK levels are in `app/build.gradle.kts`.

## Check a build

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew test :app:assembleDebug :app:assembleRelease :app:lintDebug :app:lintRelease --warning-mode all
```

There is no lint baseline and no global warning suppression. Keep it that way: fix a
warning, or exempt one check in one file and write down why.

## Exemptions in `app/lint.xml`

- `OldTargetApi` for `build.gradle.kts`: the app compiles with SDK 37 and targets 36 on purpose.
- `AndroidGradlePluginVersion` for the Gradle wrapper: Gradle 9.8 reported a deprecation
  inside the Android plugin (`BasePlugin.createAndroidJdkImageConfiguration`), so the wrapper
  stays on 9.7. Check again when either of them is updated.

## Decisions to keep

- Memory-pressure signals that Android 14 stopped sending are still used on Android 9–13,
  behind a version guard and a narrow deprecation suppression. See the
  [platform callbacks](https://developer.android.com/reference/android/content/ComponentCallbacks2).
- The camera and its autofocus are optional in the manifest, because a cover can also be
  picked from the gallery. See the
  [feature declaration guidance](https://developer.android.com/guide/topics/manifest/uses-feature-element).
- Unit tests attach Mockito at startup and turn off class data sharing, because inline
  mocking adds bootstrap classes.
- Native libraries of AndroidX are packaged as supplied, with their symbols.
- Material 3 Expressive comes from an alpha channel. Check sliders, sheets and the reader
  panels by eye after updating it: tests and lint do not see them.
- Navigation has separate callbacks for the Back button and for the Back gesture. Both must
  use the same transition.
