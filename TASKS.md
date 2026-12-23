<div dir="rtl">

# משימות לסוכנים בענן

**איך מפעילים:** פותחים את Claude בטלפון או ב-claude.ai/code, בוחרים את המאגר `Israelelharar/workshop`, וכותבים:

**"תעשה את כל המשימות ב-TASKS.md, סוכן נפרד לכל משימה."**

אפשר גם לבקש רק אחת: "תעשה משימה 3".

</div>

## For Claude

Read `CLAUDE.md` here and in `apps/new-app` first. Talk to the user only in simple Hebrew. This repository is public.

- One agent for each task, several at the same time. Each agent works in its own git worktree and on its own files, listed in the table. When a fix is needed in a file of another task, tell that task's agent.
- Join everything into **one** branch and **one** pull request to `main`, with one commit for each task. Do not merge.
- Prove a bug with a failing test where the code is pure, then make the smallest fix. No new features, no change of the look, no new dependencies, no new version number.
- Before the pull request, in `apps/new-app`: `npm ci`, `npm test`, `npm run typecheck`, `npm run lint`. Then run the workflow `new-app-apk` on the branch.
- At the end: one Hebrew message with a line for each task: what was found, what was fixed, what cannot be checked without a phone.

## The singing app, `apps/new-app` (1.3.0)

| # | Task | Files |
|---|---|---|
| 1 | Bugs in hearing and measuring: pitch, notes, fitting to the exercise, marks | `src/voice/pitch.ts`, `notes.ts`, `align.ts`, `analyze.ts` |
| 2 | Bugs in the programme: tasks, going up a level, the exam, today's plan, the button to the next step. A level must never get stuck or open wrongly | `src/voice/programme.ts`, `src/data/lesson*.ts`, `src/features/level-parts.tsx`, `src/app/level/`, `src/app/report/` |
| 3 | Bugs in learning a song from a recording, and in the ear exercise | `src/voice/tunes.ts`, `melody.ts`, `songs.ts`, `src/app/tune/`, `src/app/ear.tsx` |
| 4 | Recording and playing: leaving the screen in the middle, a call, no microphone permission, a full phone, two quick presses | `src/audio/`, `src/features/use-session.ts`, `session-*` |
| 5 | Update from 1.0 and 1.1 with real data: nothing may be lost and no screen may crash on old rows. Tests with old databases | `src/data/db.ts`, `store.ts`, `types.ts`, `stats.ts` |
| 6 | Singers that sound more like people: breath, noise, vibrato, sliding, a room, a phone that changes the volume by itself. Run all 12 levels with a beginner, a middle and a good singer, and report which marks are too easy or too hard. Suggest numbers, do not change them | `tests/voice-kit.ts`, new tests |
| 7 | Hebrew and accessibility: mistakes, unclear sentences, buttons without a name for a screen reader, texts cut on 384x747. Never `left` or `right` in styles | texts in `src/app/` and `src/voice/coach.ts`, `src/ui/` |
| 8 | A last check of everything together, after the others: read the joined change as a stranger, and walk all screens with `scripts/walk.mjs` | read only, small fixes |
