# new-app — קול מפותח

> קובץ זה הוא ה"מוח" של הפרויקט. Claude קורא אותו לפני כל עבודה בפרויקט ומעדכן את יומן ההחלטות.

## Basics
- **ID:** `new-app` | **Type:** android | **Category:** apps | **Created:** 2026-12-22
- **Android package:** `il.elharar.kolmefutach` (never change) | **Scheme:** `kolmefutach://`
- **Repo:** the public shared repository `Israelelharar/workshop`, folder `apps/new-app` (since 2026-12-23). This is the place to work. The older local repository in HQ keeps the history up to 1.3.0 and the signing key
- **Deploy target:** APK built by GitHub Actions, signed on the PC

## What is this? (מה זה)
מורה לשירה בטלפון, למתאמנים בשירה. שרים תרגיל או שיר, האפליקציה שומעת, מודדת ואומרת מה לתקן ואיך. הכול רץ על הטלפון, בלי אינטרנט ובלי שירות AI.

## Stack
Expo SDK 58, React Native 0.88, TypeScript, expo-router, expo-audio (raw microphone stream), expo-sqlite, react-native-svg, expo-widgets, Supabase (optional account). Docs: `https://docs.expo.dev/versions/v58.0.0/`. Expo changes a lot, so check there and not from memory.

## Where things live
| What | Where |
|---|---|
| Pitch tracking (YIN, 50 frames a second, two-stage search) | `src/voice/pitch.ts` |
| Notes, phrases, vibrato, scoops | `src/voice/notes.ts` |
| Fitting singing to the asked notes, at any speed or octave | `src/voice/align.ts` |
| Scores and measurements | `src/voice/analyze.ts` (curves at the top) |
| The teacher's words | `src/voice/coach.ts` |
| The 23 exercises and the ear exercise | `src/voice/exercises.ts` (add one here, it appears by itself; signs in `hand-poses.ts`). Notes depend on the level and the measured range |
| **The long programme**: 12 levels, tasks, marks, going up, tests, today's plan | `src/voice/programme.ts` (pure), `src/data/lesson.ts` (today), `src/data/lesson-store.ts` (reads the phone) |
| Songs: library, a tune out of a recording, rounds, rhythm | `src/voice/songs.ts` (data), `tunes.ts`, `melody.ts` |
| Ring of the voice, 2-4 kHz (for twang) | `Ring` in `src/voice/pitch.ts`, `twangGains` in `programme.ts` |
| What it is all based on | `docs/research/` (methods, programme, songs), with sources |
| Guide tones and WAV | `src/voice/synth.ts`, `src/audio/guide.ts` |
| Microphone | `src/audio/mic.ts` (phone), `mic.web.ts` (browser) |
| One recording from start to save | `src/features/use-session.ts`, statuses in `session-machine.ts` |
| Saving on the phone | `src/data/` (`db.ts` = tables, `store.ts` = all reads and writes) |
| Account and cloud copy | `src/cloud/`, SQL in `supabase/migrations/` |
| Screens | `src/app/` (every file is a screen) |
| Look | `src/ui/theme.tsx` (colours, fonts), `hand-poses.ts` (the joints of every sign), `hand.tsx`, `kit.tsx`, `charts.tsx` (ribbon, arms, fingers) |
| Icons and splash | `scripts/icons.mjs`, drawn from the same hand |
| Widget, reminder, sharing | `src/features/home-widget.android.tsx`, `reminder.ts`, `share-take.ts` |

`src/voice`, `src/data/stats.ts`, `src/cloud/sync.ts` and the machine are pure and tested in Node. Files named `*.web.ts` replace the phone version in the browser.

## Design: the teacher's hand (rule: nothing here may look like the first thing an AI makes)
Singing teachers show each note with a hand sign (Curwen-Kodaly: a fist is do, a level hand is mi, an open palm is sol). So the app has one character, the teacher's hand, and one line, the zigzag the voice leaves in the air.
- **Two colours, a cut-paper poster:** ink `#17120E` on yellow `#FFC72E`. Dark mode is the same page with the two swapped. White is only for the cuff and for bars that fill up (today's path, a skill). The voice itself is never white (user, 2026-12-23).
- **Sky and coral are not decoration.** They mean "too low" and "too high" while singing, always together with words. Do not use them for anything else.
- **The hand carries data:** while singing it stands where the voice is and shows the note. In the report it says what to do (up, down, exactly). In progress the four fingers are the four skills, and they grow. Minutes a day are raised arms.
- **The voice is a zigzag** (`src/voice/zigzag.ts`, `VoiceLine`): a note head where a phrase begins, teeth like a sound wave, a point where it ends. Teeth stand on fixed moments, so they do not run while the picture moves.
- **A whole recording is written in lines**, one under the other, like a page of music. No sideways scrolling: on Android in Hebrew the picture was empty.
- **Type:** Karantina Bold, big and tight, for titles and numbers (never under 22). IBM Plex Sans Hebrew for reading. No icon font: words instead of icons.
- **Shapes:** `Slab`, four corners cut by hand. No cards, no rounded boxes, no shadows, no gradients.
- **Signs are by degree.** `five`, `arpeggio` and `jumps` have a do of their own (`homeNote`), so their notes are named do-re-mi from it. All other notes have fixed names. Never show a hand sign next to a fixed name.
- **Motion:** poses move into each other (Reanimated, on the UI thread), the arm is raised, the ribbon is pulled out. With reduced motion everything stands in place.
- Hebrew text is never put inside SVG (it comes out backwards on Android), only in `Text`.
- The three directions that were drawn are in `docs/design/`. Chosen: the hand. Not chosen: stitched thread, and a building with a floor for each half tone.

## How to run
```powershell
npm install
npm test            # 53 tests: synthetic singers, the teacher, sync, a real Postgres with a break-in attempt
npm run typecheck
npm run lint
npm run web         # in the browser
```
The widget and forced right-to-left do not work in Expo Go. Use an APK.

Walk through all screens with a singer made of code, with pictures and a problem list:
```powershell
npx expo export --platform web --output-dir dist-web
node scripts/serve-web.mjs 8098
node scripts/walk.mjs .expo/walk phone        # or: desktop, or: phone dark
```

## How to build the APK
In the cloud: `gh workflow run new-app-apk.yml`, then `gh run download <id> -n new-app-apk`, then on the PC `scripts/sign-apk.ps1 -Apk <file>`.
On the PC (slow, and it takes the whole machine):
```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/build-apk.ps1
```
Uses `C:\Android` (SDK and JDK 17 are there), and builds in a copy at `C:\k`, because Windows refuses the long paths of the C++ files. Result in `dist\`. Before a new version: raise `expo.version` and `android.versionCode` in `app.json`.
**The signing key is only on the PC, outside this repository. Never add it here. If it is lost, a new version cannot be installed over the old one.**

## Turning the account on (not done yet)
1. A Supabase project of its own. It may cost money, so ask the user first.
2. `npx supabase@3.7.0 link --project-ref <ref>` and `db push`.
3. Email: the "Magic Link" template must contain `{{ .Token }}`, or the mail has a link and no code. Real use needs an SMTP sender, the built-in one sends only a few mails an hour.
4. Google: an OAuth client in Google Cloud, its id and secret in Supabase (Auth, Providers, Google), and `kolmefutach://sign-in` in Redirect URLs. The Google button appears by itself once it is on.
5. `.env` here with the two public values below, then build again.
6. Test user A against user B on the real project.

## Environment variables (names only)
- `EXPO_PUBLIC_SUPABASE_URL`, `EXPO_PUBLIC_SUPABASE_KEY` (the public key only). Never the service role key.

## Rules for this project
- **The programme:** a task is done after 3 good tries of the last 4, on 2 different days. A level is done when its tasks are done and one of its songs was sung whole. A test (`exam`) passes a level at once, without help on the screen. What was reached never goes down. Nothing is ever locked.
- `report.mark` (level, ok, exam) is written when a take is saved. `ok: null` = a bad recording, counts neither way. The level itself is in kv `level`, tunes of the user's own songs in kv `melody:<song>`, speed and height of a song in kv `tune:<id>`. None of the kv values go to the cloud copy yet.
- Songs in the library: only music free of rights, notes checked against a printed source (`docs/research/songs.md`). No lyrics. No church music. A protected song comes in only from the user's own recording.
- Do not say "correct twang", "healthy voice", or how long a level takes as a fact: see `docs/research/voice-methods.md`.
- Recordings never leave the phone, except when the user presses share. The privacy page promises this.
- No score without a measurement: `null` and an explanation, never a guess.
- The app does not know the melody of a free song. It checks whether notes sit on one scale. Do not claim more.
- Every new sentence of the teacher needs a number behind it and a test in `tests/coach.test.ts`.
- Time in graphs runs left to right, also in Hebrew.
- **Never `left` or `right` in a style outside a `direction: 'ltr'` drawing. Use `start` and `end`.** Android swaps them in Hebrew and the browser does not, so the browser looks right and the phone is wrong. `tests/zigzag.test.ts` checks this.
- A page that is built to fit gets `<Screen still>`. The two opening pages and the empty home must not scroll on 384x747 (the user's phone without its bars): `PHONE=384x747x2 node scripts/walk.mjs ...`.
- `android/` is generated. Change `app.json`, not the folder.

## Decisions log (יומן החלטות)
| Date | Decision | Why |
|---|---|---|
| 2026-12-22 | Project created from starter `android` | new-project.ps1 |
| 2026-12-22 | The teacher is fixed rules on measured numbers, not an AI service | Works with no internet, costs nothing, the voice stays private, and each remark can be tested |
| 2026-12-22 | Listen first, then sing (never both at once) | The microphone would hear the guide tone |
| 2026-12-22 | Phone first, account optional | Asked for offline. Without Supabase values the app says the account is not connected and hides nothing broken |
| 2026-12-22 | Both Google and email code in the sign-in | The request named both |
| 2026-12-22 | Migration takes away `delete` from signed-in users | The break-in test found that Supabase gives it by default |
| 2026-12-22 | The widget says "last practice: date", not "today" | Android redraws a widget only when the app asks, so "today" would be wrong the next morning |
| 2026-12-22 | APK built here with Gradle, arm64 only | SDK is on the PC, no Expo account needed. All recent phones are arm64 |
| 2026-12-22 | The whole look was replaced: from the active HQ style (Apple Clean) to the teacher's hand | The first version looked like what every AI makes first |
| 2026-12-22 | Fonts are files in `assets/fonts`, from google/fonts at commit `ba5b6e57` | Fixed version, works offline, OFL |
| 2026-12-22 | `react-native-gesture-handler` stays out of the native build (`react-native.config.js`) | It only comes along with expo-router, nothing here calls it, and its long file names break the build on Windows |
| 2026-12-22 | Build with `expo.android.cmakeObjectPathMax=0` | Lets CMake shorten names that are too long for Windows. Without it the build fails at the last C++ step |
| 2026-12-22 | `npm audit` reports 18, left as is | All in build tools (`plist`, `minimatch`) and in the CSS part of react-native-svg that the app does not use |
| 2026-12-23 | 1.1.0 after the first round on a real phone | Opening pages without scrolling, hand moved to the left where it hides nothing, zigzag voice instead of white blobs, new range chart and recording chart, nothing passes under the clock |
| 2026-12-23 | 1.2.0: after every exercise a button at the bottom of the report goes on to the next step (`src/data/lesson.ts`) | The user asked for it. Before, the only way on was through the home page |
| 2026-12-23 | 1.3.0: the long programme with 12 levels, 14 new exercises, an ear exercise, 14 songs, and learning any song from a recording | The user asked for a long-term plan with levels, songs and twang. Built on three research reports |
| 2026-12-23 | Moved to the shared public repository, APK built by GitHub Actions | The PC is slow and busy with other work |
| 2026-12-23 | "רוקד עם הכאב" is not in the app | Protected. Chords do not hold the melody. The user can record it and the app learns the tune from the recording |

## Open tasks
- [ ] Supabase project, Google and email (needs the user)
- [x] First round on a real phone: installs, opens, hears the microphone, gives a report (user's pictures, 2026-12-23)
- [ ] Still to check on the phone: 1.1.0 itself, reminder, widget, sharing
- [ ] Compare with recordings of real singers (tests use synthetic voices only)
- [ ] Marks of the levels were tested only with synthetic singers. Tune them on the user's own recordings
- [ ] `expo-audio` records with `AudioSource.MIC`: automatic volume or noise removal of the phone may flatten swells and ring. Try `VOICE_RECOGNITION` on the phone
- [ ] The guide note could be a human voice: easier to match than a synthetic one (research)
