# First launch

A new reader goes through four short screens, with no scrolling on an ordinary
phone (from 360×640 dp):

1. **Welcome**: the frog, the name of the release and one line about the app.
2. **Choose your look**: the four themes, Follow the system and, on Android 12 or later,
   Material You colours. The whole app changes at once.
3. **How you read**: Floating or Classic bars, Pages or Scroll, paging with the volume keys.
4. **This is Beta 5** (the name of the release): how to reach the author, GitHub Issues, the Telegram channel
   and, once there is a link, Support the project.

The steps are pages of one pager: they turn with the buttons and with a finger, and
the back gesture returns to the previous one. There is no Skip. Everything chosen here
stays editable in Settings and in the reader. Large text, landscape and very short
screens make a page scroll instead of cutting it. The paper texture and
Library or Last book are left to Settings on purpose, so that the first launch stays short.

New installations start with Floating controls, Library on opening the app,
Follow the system enabled, Beige for the system light appearance and Material You
disabled. Keep screen on, volume-key page turning, automatic return-button hiding
and vibration are enabled. Brightness follows the system (Auto).

The initial reading layout uses Literata at 18 sp, line spacing 1.5, 34 dp side
margins, Pages mode and the Stack animation. Publisher formatting is enabled;
explicit styles in the book take priority, while unspecified properties use the
reader defaults. Justification and hyphenation are disabled, decorated initials
are enabled, image inversion and automatic image inversion are disabled, chapters
start on a new page, footnotes remain visible and the page counter shows the page
number.

A one-time DataStore migration preserves the previous values for existing
installations, including settings that were never explicitly saved. Its internal
marker does not count as prior use when deciding whether to show Welcome.

The release name comes from `version.properties` through the generated
`welcome_release_label` string. Changing it updates Welcome, Settings and About
together; it does not replay the setup.

## The buttons are the dock

Back and Continue are tiles of the app's own dock (`ScreenDock`, page
`WelcomeDockPage`), not a copy of it. Library is laid out under the setup from the
start, inactive, hidden from TalkBack and out of reach of touches. Finishing closes the
dock page, so Back turns into Library, Open library into Profile, and the plus grows out
of the seam between them while the setup leaves. Setup always ends in Library.
`DockMotionTest.firstSetupHandsItsButtonsToTheLibrary` guards this.

## Keeping it smooth

The setup changes the theme of the whole app over a library that is already there, so work nobody
can see is kept out of the frames people can:

- The library under the setup, and the steps to the sides, sit in `ThemeWhenSeen`. They take a new theme once
  the screen has rested, one after another, or at once when they come into view.
- The library is ready but not painted, and neither are the backgrounds under the setup.
- The other steps are built one by one while nothing moves, not in the middle of the first swipe.
- The pictures of the themes are drawn once and scaled. In the reader pictures only the page is drawn again as it
  moves; the bars are a layer of their own.

To measure, use a release-like build: debug builds are several times slower. A software GPU, as on an emulator
without a window, makes the UI thread wait, so compare the CPU time of the threads and the number of frames.

## Contacts and the donate link

`ui/settings/ContactLinks.kt` keeps every address once, for the last screen and for
Settings → About. `DonateUrl` is null until the page exists: release builds then show no
donate row, debug builds show it and say that the link is missing. Setting the constant
is all it takes to turn it on in both places.

## Saving

Completion is an atomic, device-local `welcome_state.json` under
`Context.noBackupFilesDir`, separate from serialized preferences and backup data.
A new installation records pending before any choices are persisted. An unfinished setup
starts again at the next launch. Updating the version never resets that state.

The activity reads preferences and checks the marker before resolving startup
navigation. It waits for the setup to finish before handling file-manager or widget
intents, and keeps pending intent state across activity recreation. App lock stays ahead
of the setup. Choices are a draft until Open library, which writes only what the setup
asks about (bars, theme with its day and night pair, Material You, volume keys, and the reading mode if
it was touched) in one DataStore edit and then completes the marker. If saving fails, the
screen and the draft stay, a message appears over the buttons and the same button tries again.

## Checking

`scripts/screens.sh welcome,welcome-sizes all` walks through the setup in the four themes,
films the buttons turning into the dock, checks what was saved, and fails if a step needs
scrolling on 360×640 or 393×852 dp. Previews live in `ui/onboarding/WelcomePreviews.kt`.
`FirstLaunchRepositoryTest` covers migration, interruption, completion, merge behavior and
recovery from a failed save.
