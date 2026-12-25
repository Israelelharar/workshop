# keyboard - מקלדת שלי

A personal Android keyboard. Read this before working on it, and keep the decisions log.

## Basics
- **Android package:** `il.elharar.keyboard` (never change) | **Now:** 5.3.0 (versionCode 39)
- **Place of work:** the public repository `Israelelharar/workshop`, folder `apps/keyboard` (since 2026-12-23)
- **Stack:** pure Kotlin `InputMethodService` with views drawn by hand. minSdk 26, target 34. No AndroidX in the APK, no libraries.

## Rules
- Fast typing comes first. No feature may slow a key down.
- AI is off until the user connects a key of their own. Keys are typed only in the settings screen and kept encrypted (Android Keystore). Never ask for one in chat, never write one to code or logs.
- AI results are applied only after a tap and a preview. The translate box is the one exception, after a disclosure.
- Every new feature goes through the sensitive-field gate: in password and private fields nothing is suggested, learned, saved or sent.
- The key order was chosen by the user. Only the order: no pictures, fonts or icons of another keyboard.
- The manifest meta-data name must be exactly `android.view.im`.
- Every fix comes with a test that fails without it. Report honestly at which level something was checked: unit, JVM behavior, render or device.
- Each release: raise `versionCode` and `versionName` in `app/build.gradle.kts`, `WHATS_NEW` in `HelpData.kt`, and `docs/status.md`.

## Build and test
Needs JDK 21 (with 17, three emoji tests fail: its `BreakIterator` splits emoji, Android's does not) and the Android SDK (`ANDROID_HOME`).
```sh
./gradlew testDebugUnitTest       # 735 tests, about 5 minutes. Pictures of the screens: app/build/screenshots
./gradlew assembleRelease
```
In the cloud: workflow `keyboard-apk` (tests and APK).

**The signing key is not here and must never be added.** `assembleRelease` signs with the debug key of the machine it runs on, so an APK from GitHub does not install over the user's version. It has to be signed again with the real key, whose certificate SHA-256 starts with `589d6690`.

## Where things live (`app/src/main/java/il/elharar/keyboard`)
| What | Where |
|---|---|
| The service: keys, fields, strip, translate | `MyKeyboardService.kt` |
| Drawing and touch | `KeyboardView.kt`, `KeyPaint.kt`, `PreviewOverlay.kt` |
| Layouts, long-press signs | `Layouts.kt` |
| Suggestions, autocorrect, learned words | `Suggester.kt`, `WordEngine.kt`, `TouchModel.kt` |
| Themes | `Themes.kt`, `ThemeArt*.kt` |
| AI providers and recommended models | `Ai.kt` |
| Tools with a panel of their own (one class each) | `Feature.kt` (contract and list) |
| Text actions, replies, reading a screenshot, own buttons | `Magic.kt`, `Answers.kt`, `See.kt`, `MyActions.kt` |
| Stickers, pictures, cards, saved works | `DrawFeature.kt`, `StickerArt.kt`, `Svg.kt`, `Works.kt` |
| Photo editor | `EditActivity.kt`, `EditView.kt`, `Photo*.kt` |
| Small apps and the walls around them | `AppsActivity.kt`, `RunActivity.kt`, `SafeWeb.kt`; `scripts/apps/walls.js` tries to break out |
| Worlds: scenes, key materials, theme from a description | `ThemeWorlds.kt`, `KeyMaterials.kt`, `ThemeMaker.kt` |
| Press effects, sounds, companion | `KeyFx.kt`, `KeySound.kt`, `Buddy.kt` |
| Nothing gets lost: photo draft, unsent wish, backup file, same field | `EditDraft.kt`, `Unsent.kt`, `AppBackup.kt`, `Place.kt` |
| Settings | `Settings*.kt`, `LookScreen.kt`, `HelpData.kt` |
| How the word lists were made | `scripts/dict` |

## Decisions
- 2026-12-23: every version whose checks pass in GitHub Actions goes to the `main` branch without asking. Decided by the user. The APK itself is always sent to them in the chat.
- 2026-12-23: moved here as a clean copy, without the earlier git history. The checks and decisions of every version are in `docs/status.md`.
- 2026-12-23 (4.3.0): the microphone starts with one tap, without an explanation screen. If the phone can't recognize the language, the phone's regular (online) speech service takes over, with a short one-time note. Decided by the user.
- 2026-12-23 (4.3.0): "ask AI" also sends the text in the field and the messages sent since the field was opened. They are kept in memory only, and the answer says what was sent.
- 2026-12-23 (4.3.0): copied text goes to the AI only after the user sees it and agrees, and anything that looks like a key is never sent (`Secrets`, checked again in `AiClient.run`). Keep both checks.
- 2026-12-23 (4.4.0): the toolbar is arranged by the user (`Toolbar`). The tools button can't be hidden: every hidden button is in its panel.
- 2026-12-23 (4.4.0): dictation goes on after each sentence until silence, "stop" or typing. It can be turned off in the settings.
- 2026-12-23 (4.4.0): "large and clear" (`Prefs.easy`) remembers what it changed and puts it back. High contrast is a layer over any theme (`Themes.strong`), not a theme of its own.
- 2026-12-23 (4.4.1): applying an AI answer compares only the text, not the cursor. If the text itself changed, the panel asks. Messages go through `toast()` in the service: without notification permission Android drops toasts, so they are shown on the strip.
- 2026-12-24 (5.0.0): new tools are `Feature` classes outside the service. Models draw as SVG (`Svg.kt`: no scripts, no network) and write small apps as one HTML page.
- 2026-12-24 (5.0.0): all worlds, characters and sounds are original and made in code. No names or looks of games, films or brands, also not in comments.
- 2026-12-24 (5.0.0): small apps run in their own process without network, files or a way into the keyboard. Don't loosen `SafeWeb` without running `scripts/apps/walls.js`.
- 2026-12-24 (5.0.0): pictures like photographs come from Google with a separate key. Off until turned on, because each one costs the user money; the price is shown.
- 2026-12-24 (5.1.0): the backup is a file with the small apps and invented themes. Restoring only adds. What was typed inside the small apps and the saved pictures are not in it, and the screen says so.
- 2026-12-24 (5.1.0): the keys keep their pictures while a panel is open, and everything of other themes is released when the keyboard hides. `LightTouchTest` counts paints and pictures, so a slower reopening fails a test.
- 2026-12-24 (5.1.0): prompts for drawings and small apps were tried on a Haiku model before the release. After changing `DrawPrompts` or `AppPrompt`, look at real answers again, not only at the tests.
- 2026-12-24 (5.1.1): what the AI says to the user is in the language of the setting (Hebrew by default); what is written for others keeps its own. `Ask.ANSWER` stands at the end of the instructions, because in the middle a model overlooked it.
- 2026-12-24 (5.1.1): a finished picture leads straight to what was asked: a keyboard made of it that opens at once, or the chat with the picture open. No "it is saved somewhere".
- 2026-12-24 (5.1.1): on the pages of signs the globe goes to the Hebrew letters; on the letters it switches between the two languages.
- 2026-12-24 (5.2.0): the credit meter counts by itself from the tokens each answer reports, because a normal Claude key can't read the balance, and an Admin key is too strong to ask for. It always says "about". New Claude models need a line in `Credit.PRICES`; without one they are reported as not counted, never guessed.
- 2026-12-24 (5.2.1): a space after a sign typed on the signs page goes back to the letters (asked for by the owner). A space before the sign stays, because the owner writes " , ". A finger that lands while that space is still held is read on the letters.
- 2026-12-25 (5.3.0): a word typed in the wrong language is only offered, never replaced by itself, and while it is on offer nothing is corrected or learned. The touches are forgotten when the language changes, because they were on the letters of the other one. After changing `WrongLang`, look at the rates `WrongLangTest` prints: typos must not be offered.
- 2026-12-25 (5.3.0): signs said out loud are words too, so `Spoken` leaves a doubtful one as a word.
