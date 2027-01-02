# External dictionary, translation, and search

FrogReader hands selected text to installed Android apps. The selection menu has **Translate**,
**Define** and **Search**, and the settings keep a separate choice of app for each:
**Default translator**, **Default dictionary** and **Default search app**.

## Architecture

`data/translation/TranslationApps.kt` finds the apps, `ui/translation/` has the picker and the launch:

- `ExternalTextAction` identifies the three independently configured roles.
- `TextIntentMechanism` identifies the contract an activity actually advertises.
- `ExternalTextApp` retains the activity component, application label, activity label, contract,
  MIME variant, alternate advertised routes, and persistent choice ID. Different compatible
  activities in one package remain distinct.
- `queryExternalTextApps` discovers and validates available activities through `PackageManager`.
  When one activity supports several contracts for a role, the first supported contract is its
  primary choice and the remaining routes are retained, avoiding duplicate activity rows.
- `resolveExternalTextApp` restores the exact saved route, including one now listed among an
  activity's alternatives. Discovering a higher-priority contract does not overwrite or
  invalidate the user's existing choice.
- `externalTextIntent` creates an explicit Intent for the discovered component and puts the
  selected text into that contract's documented extra.
- `ExternalTextCoordinator` rechecks availability before dispatch and shares the original
  choose/save/launch flow among the three actions.

The picker is one bottom sheet for all three roles, with **Reset choice** and **Ask every time**.
The list refreshes when the screen resumes, and availability is checked again before every launch.
An app that is gone stays visible as unavailable, so that it can be replaced. After a failed launch
the picker returns with the text kept. The selection in the book is cleared only after a
successful launch.
All three actions share a reader-level `Mutex` request guard so rapid taps cannot enqueue
simultaneous external launches while discovery or preference saving is suspended.
Settings app-choice changes also await persistence before closing the picker. A failed write
keeps the picker open and reports the error through the existing snackbar; unrelated generic
settings updates retain their existing behavior.

External handoff uses `Context.startActivity` with `Intent.FLAG_ACTIVITY_NEW_TASK`. This requests the destination
app's Android task, allowing FrogReader and the external app to be switched independently in
Recents. No `CLEAR_TASK`, `CLEAR_TOP`, or other stack-clearing flag is added. The destination
still controls its own activities and Back navigation. Returning successfully from
`startActivity` establishes only that Android accepted the launch; FrogReader does not infer
that the destination displayed results or automatically try another contract afterward.

## Supported contracts

| Role | Contract | Selected-text payload |
| --- | --- | --- |
| Translate | `android.intent.action.PROCESS_TEXT`, MIME `text/plain` | `Intent.EXTRA_PROCESS_TEXT` and `Intent.EXTRA_PROCESS_TEXT_READONLY = true` |
| Translate | `android.intent.action.TRANSLATE` | `Intent.EXTRA_TEXT` |
| Define | `android.intent.action.DEFINE` | `Intent.EXTRA_TEXT` |
| Define | `aard2.lookup` | `SearchManager.QUERY` |
| Define | `colordict.intent.action.SEARCH` | `"EXTRA_QUERY"` |
| Define | `com.hughes.action.ACTION_SEARCH_DICT` (QuickDic) | `SearchManager.QUERY` |
| Define | `com.ngc.fora.action.LOOKUP` (Fora Dictionary) | `"HEADWORD"` |
| Search | `android.intent.action.WEB_SEARCH` | `SearchManager.QUERY` |
| Define / Search | Kiwix selected-text adapter using `PROCESS_TEXT`, MIME `text/plain` | `Intent.EXTRA_PROCESS_TEXT` and read-only flag |

Standard `DEFINE` and `TRANSLATE` handlers are discovered both without a MIME type and with
`text/plain`; dispatch preserves the variant that actually resolved. These standard contracts
do not require the caller to assume a MIME type. Search discovery uses `WEB_SEARCH` plus the
Kiwix adapter rather than `ACTION_SEARCH`, because `ACTION_SEARCH` is Android's internal in-app
`SearchView` contract and pulls in unrelated apps (Contacts, Messages, Tasks, Keep, media
players, Play Services, CTS shims) as well as duplicate browser activities. `TextIntentMechanism.SEARCH`
remains in the model for compatibility with existing intent tests and saved-route handling.

`PROCESS_TEXT` is a general text-processing contract. Existing translator choices continue to
use it, but arbitrary text processors are not automatically classified as dictionaries or
search applications. Likewise, accepting `ACTION_SEND` does not establish lookup or search
support; generic share destinations are not offered in those categories. For the translator
picker, non-translation system utilities (Android Accessibility "Read aloud", Dialer, Maps,
Contacts, Messages, Calculator) are excluded, while `PROCESS_TEXT`-only apps whose packages
already advertise dedicated dictionary/search roles or Wikipedia are collapsed under a
secondary **Other apps** section so real translators stay upfront without breaking saved choices.

All pickers exclude FrogReader itself, instrumentation test APKs (including `.test` packages
and Android CTS shims), and collapse indistinguishable duplicate activities within the same
package (same app and action label) into a single row while retaining sibling targets for saved
preferences. Android instrumentation fixtures in `app/src/androidTest/AndroidManifest.xml` are
disabled by default and enabled only while `ExternalTextDiscoveryTest` executes.

The Kiwix adapter discovers `ACTION_VIEW` handlers for `kiwix://search`, then intersects their
**activity components** with the components advertising `PROCESS_TEXT`. The same activity must
support both signatures. The adapter launches the verified `PROCESS_TEXT` contract. It neither
classifies applications by their names nor assumes every activity in a matching package is
compatible. This adapter is isolated in the resolver.

Selected text is passed unchanged in extras: Unicode, Cyrillic, Arabic, Hebrew, newlines, quotes,
and URI-looking characters are not parsed as an Intent or interpolated into a URL. No URL
encoding is necessary because FrogReader constructs no web-search URL. Empty selections are
rejected. Selections over 200,000 UTF-16 code units are rejected with an explanation rather than
silently truncated; this leaves room below Android's shared Binder transaction limit.

## Preference compatibility

All choices are in DataStore through `SettingsRepository`:

| Setting field | Key |
| --- | --- |
| `defaultTranslator` | `default_translator` |
| `defaultDictionary` | `default_dictionary` |
| `defaultSearchApp` | `default_search_app` |

Each nullable field defaults to `null`, allowing old stored settings and backups to decode.
`null` means no saved choice: the next use opens the picker and can save a default. The `"ask"`
sentinel means **Ask every time**: selection opens for each use without replacing that preference.
Reset removes only the chosen role's preference. Choices in the other roles are unaffected.

Legacy translator IDs remain the exact flattened `PROCESS_TEXT` activity component strings.
Other contracts use a mechanism prefix plus the component, so their dispatch contract is not
lost. All advertised routes survive activity-row grouping, so a saved prefixed ID still resolves
when its contract becomes an alternative to a newly preferred contract. Existing translator
users do not need to configure the same app again. These fields are part of the existing app
settings model and do not change the backup archive format.

## Android compatibility and privacy

The resolver uses the legacy integer-flags
`PackageManager` query overload available throughout the supported range. `TRANSLATE` and
`DEFINE` became framework constants in API 29; FrogReader uses their literal action strings,
which can safely be queried and sent on Android 9 without invoking newer framework APIs. A handler
is offered only if the installed app advertises that contract.

Narrow intent signatures in `AndroidManifest.xml` make compatible handlers discoverable under
Android 11+ package visibility rules. The feature adds no permission and does not request
`QUERY_ALL_PACKAGES`. Resolution filters out disabled applications and activities, unexported
activities, FrogReader itself, and components requiring a permission FrogReader does not hold.
Installation/removal races and launch exceptions must be handled by the UI even after a query
succeeds; discovery is not a guarantee that another app will complete the operation.

FrogReader sends text only after the user invokes an action and chooses an application or has
configured one. It performs no search network requests and adds no analytics. A destination
application may use its own network access and privacy settings.

## Third-party compatibility and limitations

- **OSS Dict / Aard 2:** the actual exported dictionary activity advertises `aard2.lookup` and
  ColorDict search. OSS Dict's lookup implementation reads `SearchManager.QUERY` and
  `"EXTRA_QUERY"`. Its own imported dictionaries determine whether a definition exists.
- **QuickDic:** its exported dictionary activity advertises
  `com.hughes.action.ACTION_SEARCH_DICT`; its implementation reads `SearchManager.QUERY`.
  Optional source/destination language extras are not required for a basic lookup. Discovery
  uses that dictionary-specific action rather than classifying every generic `SEARCH` or
  `PROCESS_TEXT` handler as a dictionary.
- **Fora Dictionary:** its documented Android launch API uses `com.ngc.fora.action.LOOKUP`
  with the string extra `"HEADWORD"`. This activity launch does not require its separate
  service-based definition-query API, new permissions, or an embedded definition renderer.
- **ColorDict / NGHS Offline Dictionaries:** ColorDict-compatible handlers receive
  `colordict.intent.action.SEARCH` and `"EXTRA_QUERY"`. NGHS explicitly documents this
  interoperable contract, so its separate application-specific action is unnecessary.
- **Kiwix:** current upstream `PROCESS_TEXT` handling opens search with the supplied text.
  Define therefore searches Kiwix content rather than guaranteeing a dictionary entry;
  downloaded ZIMs determine the available results. Its advertised `kiwix://search` URI is used
  only for discovery because the current `ACTION_VIEW` parser rejects that scheme in its
  selected-text search path. Installed versions must expose both required signatures to appear.
  Back inside Kiwix can reload the article instead of leaving it. That is Kiwix's own behavior;
  Android Recents always leads back to FrogReader.
- **IronFox / Firefox-derived browsers:** current Fenix source advertises `WEB_SEARCH`, reads
  `SearchManager.QUERY`, and sends non-URL text to its selected/default search engine. The
  installed build's advertised capability determines whether it appears.
- **Vanadium / Chromium-derived browsers:** current Chromium source advertises `WEB_SEARCH`
  and places the supplied query in its search activity. The browser may require the user to
  confirm the populated query. Its search engine selection remains owned by the browser.
- **URL-only browsers:** merely accepting HTTP(S) `ACTION_VIEW` is insufficient to perform a
  search. There is no universal Android API for discovering such a browser's configured search
  URL. FrogReader supplies no guessed URL and silently forces no provider. A browser without a
  supported search contract will not appear.
- The selected destination owns query interpretation. For example, a browser may navigate to
  selected text it recognizes as a URL. FrogReader does not override destination behavior.

## Choosing and setting up an offline dictionary

An installed dictionary app and its local dictionary data are separate requirements. Install
one of the following compatible viewers, add suitable data in that app, and confirm that a
word lookup works there before choosing it in FrogReader's **Default dictionary** setting.
The chosen data determines the languages, definitions, spelling variants, and phrase coverage.

| Dictionary app | Local data and setup | FrogReader launch contract |
| --- | --- | --- |
| [OSS Dict](https://github.com/Akylas/OSS-Dict/blob/master/README.md) | Add SLOB, MDict or StarDict files through the system document chooser. [DSL support](https://github.com/Akylas/OSS-Dict/releases/tag/v2.1.0/80) is also available in newer builds. | `aard2.lookup` + `query`; ColorDict is also advertised. |
| [Aard 2](https://github.com/itkach/aard2-android/blob/master/README.md) | Download `.slob` dictionaries separately and add them through the document chooser. The app itself does not download dictionary data. | `aard2.lookup` + `query`; ColorDict is also advertised. |
| [QuickDic](https://github.com/rdoeffinger/Dictionary) | Download and open compatible `.quickdic` dictionaries; the project provides Wiktionary-based data and tools for generating other dictionaries. Dictionary selection and an optional default remain in QuickDic. | `com.hughes.action.ACTION_SEARCH_DICT` + `query`. |
| [Fora Dictionary](https://fora-dictionary.com/) | Use **Import** in Dictionary Manager for a StarDict, DSL, XDXF, Dictd or TSV/plain dictionary index or archive. It also supports ZIM files and MediaWiki dumps. | `com.ngc.fora.action.LOOKUP` + `HEADWORD`. |
| [ColorDict](https://play.google.com/store/apps/details?id=com.socialnmobile.colordict) | Use its WordNet data or import compatible StarDict dictionaries. Follow the installed app's storage instructions; its dictionary location changed on Android 11+. | `colordict.intent.action.SEARCH` + `EXTRA_QUERY`. |
| [NGHS Offline Dictionaries](https://nghs.fr/en/api) | Use the app's dictionaries, or supply a custom `.ddb` SQLite database following its documented dictionary schema. | Existing ColorDict contract + `EXTRA_QUERY`. |

These choices use their advertised dictionary contracts; no application name or package-name
heuristic is needed. The QuickDic and Fora actions have narrowly scoped package-visibility
queries and do not use a MIME type. A handler is still validated on the installed device before
dispatch, and a compatible app can return no definition when its data lacks the selected word.

**DictTango** supports [MDX and TangoDict data](https://github.com/Jimex/DictTango-Android), but
its public release/documentation repository did not establish an exported lookup action and
payload contract for this integration. Its [Tap Anywhere feature](https://github.com/Jimex/DictTango-Android/wiki/Tap-Anywhere)
uses Accessibility access; that does not establish compatibility with FrogReader's explicit
Intent handoff. No guessed adapter or guaranteed DictTango support is provided. Likewise,
**GoldenDict Android** has no independently verified current launch contract here; any installed
build that genuinely advertises the supported ColorDict contract can be discovered, but named
GoldenDict compatibility remains unverified.

## Tests

Unit tests cover discovery, saved choices and launching (`TranslationCoordinatorTest`,
`ExternalAppPreferencesTest`). `ExternalTextIntentTest` and `ExternalTextDiscoveryTest` need a device
and use the fixture activities in `app/src/androidTest/AndroidManifest.xml`, which are switched
off outside that test. They check the contracts, not real dictionary apps.

## Primary sources

Contracts come from these sources. Links to branches can change over time.

- [Android Intent API reference](https://developer.android.com/reference/android/content/Intent):
  `PROCESS_TEXT`, `TRANSLATE`, `DEFINE`, `WEB_SEARCH`, `SEARCH`, and their extras/API introduction levels.
- [Android package visibility declarations](https://developer.android.com/training/package-visibility/declaring):
  narrow intent-based `<queries>` declarations.
- [OSS Dict manifest](https://github.com/Akylas/OSS-Dict/blob/master/AndroidManifest.xml) and
  [lookup implementation](https://github.com/Akylas/OSS-Dict/blob/master/src/itkach/aard2/article/ArticleCollectionViewModel.java).
- [Aard 2 manifest](https://github.com/itkach/aard2-android/blob/master/AndroidManifest.xml) and
  [documented lookup API and dictionary setup](https://github.com/itkach/aard2-android/blob/master/README.md).
- [QuickDic manifest](https://github.com/rdoeffinger/Dictionary/blob/main/AndroidManifest.xml)
  and [dictionary Intent parser](https://github.com/rdoeffinger/Dictionary/blob/main/src/com/hughes/android/dictionary/DictionaryActivity.kt):
  `com.hughes.action.ACTION_SEARCH_DICT` and `SearchManager.QUERY`.
- [Fora Dictionary official documentation](https://fora-dictionary.com/), including its embedded
  `integration.txt` Android Launch API: `com.ngc.fora.action.LOOKUP` and `HEADWORD`.
- [NGHS Offline Dictionaries developer API](https://nghs.fr/en/api): ColorDict-compatible
  action, accepted query extras, and custom SQLite dictionary format.
- [ColorDict official listing](https://play.google.com/store/apps/details?id=com.socialnmobile.colordict):
  supported dictionary data, ebook-reader integration, and Android 11+ storage changes.
- [Kiwix manifest](https://github.com/kiwix/kiwix-android/blob/main/app/src/main/AndroidManifest.xml)
  and [reader Intent parser](https://github.com/kiwix/kiwix-android/blob/main/core/src/main/java/org/kiwix/kiwixmobile/core/main/reader/helper/intent/PendingIntentParser.kt).
- [Fenix manifest](https://github.com/mozilla-firefox/firefox/blob/main/mobile/android/fenix/app/src/main/AndroidManifest.xml),
  [Intent processor](https://github.com/mozilla-firefox/firefox/blob/main/mobile/android/android-components/components/feature/intent/src/main/java/mozilla/components/feature/intent/processing/TabIntentProcessor.kt),
  and [selected/default search engine dispatch](https://github.com/mozilla-firefox/firefox/blob/main/mobile/android/android-components/components/feature/search/src/main/java/mozilla/components/feature/search/SearchUseCases.kt).
- [IronFox project](https://github.com/ironfox-oss/IronFox) and
  [Vanadium project](https://github.com/GrapheneOS/Vanadium): upstream browser foundations.
- [Chromium manifest](https://github.com/chromium/chromium/blob/main/chrome/android/java/AndroidManifest.xml),
  [search Intent utility](https://github.com/chromium/chromium/blob/main/chrome/android/java/src/org/chromium/chrome/browser/searchwidget/SearchActivityUtils.java),
  and [search UI coordinator](https://github.com/chromium/chromium/blob/main/chrome/android/java/src/org/chromium/chrome/browser/searchwidget/SearchUiCoordinator.java).
