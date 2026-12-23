/**
 * The long programme: twelve levels, what each one trains, and what has to be heard before going up.
 * The order and the marks come from docs/research/ (most are the judgement of teachers and ours, not proven numbers). Pure.
 */
import type { Report } from './analyze.ts';

export type Verdict = { ok: boolean; /** what was measured, in words */ got: string };
export type Task = { id: string; /** what is asked, in words */ want: string; /** does not hold the singer back */ extra?: boolean; check: (r: Report) => Verdict };
export type Level = { n: number; name: string; goal: string; learn: string; weeks: string; /** middle error that a song of this level may have */ song: number; tasks: Task[] };

const share = (r: Report, cents: number) => (r.hits.length ? r.hits.filter((h) => h.cents !== null && Math.abs(h.cents) <= cents).length / r.hits.length : 0);
const missed = (r: Report) => r.hits.filter((h) => h.cents === null).length;
const count = (r: Report, cents: number) => `${Math.round(share(r, cents) * r.hits.length)} מתוך ${r.hits.length} צלילים במקום`;

/** So many of the notes near enough to their middle. */
const most = (id: string, part: number, cents: number): Task => ({ id, want: `לפחות ${Math.round(part * 10)} מכל 10 צלילים במקום`, check: (r) => ({ ok: share(r, cents) >= part - 1e-9, got: count(r, cents) }) });
/** The middle error is small, and no note was skipped. */
const near = (id: string, cents: number, extra?: (r: Report) => string | null): Task => ({
  id, want: `כל הצלילים, בסטייה של עד ${cents}`,
  check: (r) => {
    const m = missed(r), more = extra?.(r) ?? null, e = r.error;
    return { ok: m === 0 && e !== null && e <= cents && !more, got: m ? (m === 1 ? 'צליל אחד חסר' : `${m} צלילים חסרים`) : more ?? (e === null ? 'לא נמדד' : `סטייה של ${e}`) };
  },
});
const steady = (id: string, shake: number, cents: number): Task => ({
  id, want: `קו ישר: תזוזה של עד ${shake}`,
  check: (r) => ({ ok: r.shake !== null && r.shake <= shake && r.error !== null && r.error <= cents, got: r.shake === null ? 'לא נמדד' : r.shake > shake ? `תזוזה של ${r.shake}` : r.error === null || r.error > cents ? `ישר, אבל בסטייה של ${r.error ?? '?'}` : `תזוזה של ${r.shake}` }),
});
const starts = (scoops: number): Task => ({
  id: 'starts', want: scoops ? `עד ${scoops} התחלות מלמטה` : 'כל ההתחלות נקיות',
  check: (r) => ({ ok: r.noteCount >= 12 && r.scoops <= scoops, got: r.noteCount < 12 ? `שמעתי רק ${r.noteCount} התחלות מתוך 15` : r.scoops === 0 ? 'כל ההתחלות נקיות' : r.scoops === 1 ? 'התחלה אחת מלמטה' : `${r.scoops} התחלות מלמטה` }),
});
const long = (seconds: number, shake: number): Task => ({
  id: 'long', want: `${seconds} שניות, בלי שהקול נחלש או רועד`,
  check: (r) => ({ ok: r.longest >= seconds && (r.fade ?? 0) <= 6 && (r.shake ?? 99) <= shake, got: r.longest < seconds ? `${r.longest} שניות` : (r.fade ?? 0) > 6 ? 'מספיק ארוך, אבל נחלש בסוף' : (r.shake ?? 99) > shake ? 'מספיק ארוך, אבל רועד' : `${r.longest} שניות` }),
});
const swell = (db: number): Task => ({
  id: 'swell', want: 'הבדל ברור בין חלש לחזק, והצליל לא זז',
  check: (r) => ({ ok: (r.swell ?? 0) >= db && r.error !== null && r.error <= 30, got: (r.swell ?? 0) < db ? `ההבדל קטן: ${Math.round(r.swell ?? 0)} מתוך ${db}` : r.error === null || r.error > 30 ? 'העוצמה טובה, אבל הצליל זז' : 'הבדל ברור, והצליל במקום' }),
});
const glide = (id: string, width: number, breaks: number): Task => ({
  id, want: `לעבור ${width} חצאי טון${breaks ? `, ועד ${breaks === 1 ? 'שבירה אחת' : `${breaks} שבירות`}` : ' בלי שבירה'}`,
  check: (r) => { const w = r.range ? Math.round(r.range.high - r.range.low) : 0; return { ok: w >= width && r.breaks <= breaks, got: w < width ? `${w} חצאי טון` : r.breaks === 0 ? 'חלק לגמרי' : r.breaks === 1 ? 'שבירה אחת' : `${r.breaks} שבירות` }; },
});
/** No breath in the middle: every round is one phrase. */
const oneBreath = (cents: number): Task => ({
  id: 'ladder', want: 'כל סיבוב בנשימה אחת, והצלילים במקום',
  check: (r) => ({ ok: r.longest >= 5 && share(r, 50) >= 0.8 && (r.error ?? 99) <= cents, got: r.longest < 5 ? `המשפט הארוך נמשך ${r.longest} שניות` : count(r, 50) }),
});

/** Bright against plain on the same note. A louder note is also a brighter one, so one dB of loudness takes one dB off. */
export function twangGains(r: Report): number[] {
  const out: number[] = [], ring = r.ring ?? [], loud = r.loud ?? [];
  for (let i = 0; i + 1 < ring.length; i += 2) {
    const a = ring[i], b = ring[i + 1], x = loud[i], y = loud[i + 1];
    if (a === null || b === null || x === null || y === null || x === undefined || y === undefined) continue;
    out.push(b - a - Math.max(0, y - x));
  }
  return out;
}
const twang = (db: number): Task => ({
  id: 'twang', extra: true, want: 'הצליל החד מצלצל יותר מהרגיל',
  check: (r) => { const g = twangGains(r), good = g.filter((x) => x >= db).length; return { ok: good >= 2, got: g.length ? `${good} מתוך ${g.length} פעמים היה יותר צלצול` : 'לא נמדד' }; },
});
const ear = (part: number): Task => ({ id: 'ear', want: `לפחות ${part} תשובות נכונות מתוך 10`, check: (r) => ({ ok: (r.scores.total ?? 0) >= part * 10, got: `${Math.round((r.scores.total ?? 0) / 10)} מתוך 10` }) });

export const LEVELS: Level[] = [
  { n: 1, name: 'מוצאים את הצליל', goal: 'לשמוע צליל ולשיר אותו.', weeks: 'שבוע או שבועיים', song: 50,
    learn: 'קודם האוזן ואז הקול: מקשיבים עד הסוף, שומעים את הצליל בראש, ורק אז פותחים את הפה.',
    tasks: [most('match', 0.8, 50), most('hum', 0.8, 50), glide('siren', 7, 3)] },
  { n: 2, name: 'מדרגה אחרי מדרגה', goal: 'לעלות ולרדת חמישה צלילים בלי להתבלבל.', weeks: 'שבועיים או שלושה', song: 45,
    learn: 'סולם הוא מדרגות. כל צליל מקבל רגע משלו, ולא מחליקים ביניהם.',
    tasks: [near('five', 40), starts(4), most('echo', 0.8, 50)] },
  { n: 3, name: 'קו ישר', goal: 'להחזיק צליל בלי שיזוז.', weeks: 'שבועיים עד ארבעה', song: 40,
    learn: 'צליל יציב בא מאוויר שיוצא בקצב קבוע, לא מגרון חזק.',
    tasks: [steady('steady', 18, 35), starts(2), steady('vowels', 28, 40)] },
  { n: 4, name: 'נשימה ארוכה', goal: 'להגיע לסוף המשפט עם אוויר.', weeks: 'שלושה עד חמישה שבועות', song: 40,
    learn: 'לא צריך הרבה אוויר, צריך לחלק אותו. מתחילים חלש, ושומרים לסוף.',
    tasks: [long(10, 20), oneBreath(40), glide('straw', 11, 2)] },
  { n: 5, name: 'קפיצות קטנות', goal: 'לקפוץ לצליל ולנחות עליו.', weeks: 'שלושה עד ארבעה שבועות', song: 35,
    learn: 'שומעים את הצליל הגבוה בראש לפני שקופצים. הקול הולך לאן שהאוזן כבר נמצאת.',
    tasks: [most('jumps', 0.8, 35), near('arpeggio', 38), most('down', 0.85, 45)] },
  { n: 6, name: 'סולם שלם', goal: 'לשיר שמונה צלילים למעלה ולמטה.', weeks: 'שלושה עד חמישה שבועות', song: 32,
    learn: 'למעלה שרים קל יותר, ולמטה שומרים שהצלילים לא ישקעו.',
    tasks: [near('scale8', 32), most('echo', 0.8, 40), steady('vowels', 20, 32)] },
  { n: 7, name: 'שמח ועצוב', goal: 'לשמוע ולשיר את שני הצבעים של המוזיקה.', weeks: 'שלושה עד ארבעה שבועות', song: 32,
    learn: 'הצליל השלישי בסולם קובע אם זה נשמע שמח או עצוב. חצי טון אחד משנה הכול.',
    tasks: [ear(8), near('minor5', 32), most('echo', 0.8, 40)] },
  { n: 8, name: 'חלש וחזק', goal: 'לשנות עוצמה וצבע בלי שהצליל יזוז.', weeks: 'ארבעה עד שישה שבועות', song: 30,
    learn: 'כשמתחזקים הצליל נוטה לעלות, וכשנחלשים הוא נוטה לרדת. לומדים להחזיק אותו במקום.',
    tasks: [swell(8), oneBreath(32), steady('steady', 14, 28), twang(3)] },
  { n: 9, name: 'גבוה בלי לדחוף', goal: 'לעלות גבוה, ברכות.', weeks: 'חודש עד חודשיים', song: 30,
    learn: 'צליל גבוה לא צריך יותר כוח. שרים חלש, על "או", ונותנים לקול להיות דק.',
    tasks: [glide('siren', 13, 1), near('top', 35), most('down', 0.9, 35), twang(4)] },
  { n: 10, name: 'מהר ומדויק', goal: 'לשיר מהר, וכל צליל ברור.', weeks: 'ארבעה עד שישה שבועות', song: 30,
    learn: 'מהירות באה מקלות. מתחילים לאט ונקי, ומאיצים רק כשכל הצלילים במקום.',
    tasks: [most('runs', 0.85, 40), near('arpeggio', 28), near('scale8', 28)] },
  { n: 11, name: 'לבד, בלי עזרה', goal: 'לזכור מנגינה ולשמור על הגובה עד הסוף.', weeks: 'ארבעה עד שישה שבועות', song: 28,
    learn: 'בלי ליווי הקול נוטה לשקוע לאט. לומדים לשמוע את הצליל הראשון בראש גם בסוף השיר.',
    tasks: [most('echo', 0.8, 40), ear(9), long(15, 16)] },
  { n: 12, name: 'שיר שלם, מהלב', goal: 'לשיר שיר מההתחלה ועד הסוף, מדויק ועם רגש.', weeks: 'חודש וחצי עד חודשיים', song: 26,
    learn: 'הטכניקה כבר בידיים. עכשיו מחליטים איפה חלש, איפה חזק, ומה השיר רוצה להגיד.',
    tasks: [near('scale8', 25), swell(11), long(18, 14), twang(5)] },
];
export const levelOf = (n: number): Level => LEVELS[Math.max(1, Math.min(LEVELS.length, n)) - 1];
export const taskOf = (n: number, id: string): Task | undefined => levelOf(n).tasks.find((t) => t.id === id);

/** A whole song with its notes. `cents` = Level.song. */
export function songCheck(r: Report, cents: number): Verdict {
  return { ok: share(r, 50) >= 0.8 && r.error !== null && r.error <= cents, got: `${count(r, 50)}, סטייה של ${r.error ?? '?'}` };
}

// ---------------------------------------------------------------- climbing
/** Saved with every report: which level it was sung for, and if it was good enough. null = could not be judged, counts neither way. */
export type Mark = { level: number; ok: boolean | null; /** the number of the test it belongs to */ exam?: string };
export type Try = { id: string; at: number; day: string } & Mark;
export type TaskState = { /** 0-3 */ dots: number; done: boolean; /** three good ones, all on one day */ another: boolean; tries: number; last: number };
export type Climb = { level: number; finished: boolean; tasks: (n: number) => Record<string, TaskState>; song: (n: number) => boolean };

const NEED = 3, OF = 4;
/** Three good tries out of the last four, on two different days. What was reached once stays. */
function stateOf(tries: readonly Try[]): TaskState {
  const v = tries.filter((t) => t.ok !== null);
  let done = false, another = false, dots = 0;
  const days = new Set<string>();
  v.forEach((t, i) => {
    if (t.ok) days.add(t.day);
    dots = v.slice(Math.max(0, i - OF + 1), i + 1).filter((x) => x.ok).length;
    if (dots >= NEED && days.size >= 2) done = true;
    another = dots >= NEED && days.size < 2;
  });
  return { dots: done ? NEED : Math.min(NEED, dots), done, another: another && !done, tries: v.length, last: v[v.length - 1]?.at ?? 0 };
}

/** `songs`: the levels that have a song of their own. `floor`: the highest level ever reached, it never goes down. */
export function climb(tries: readonly Try[], songs: ReadonlySet<number>, floor = 1): Climb {
  const old = [...tries].sort((a, b) => a.at - b.at);
  const tasks = (n: number) => Object.fromEntries(levelOf(n).tasks.map((t) => [t.id, stateOf(old.filter((x) => x.level === n && x.id === t.id))]));
  const song = (n: number) => !songs.has(n) || old.some((x) => x.level === n && x.ok && x.id.startsWith('tune:'));
  let level = Math.max(1, floor);
  const exams = new Map<string, { n: number; ok: Set<string> }>();
  for (const t of old) if (t.exam) { const e = exams.get(t.exam) ?? { n: t.level, ok: new Set() }; if (t.ok) e.ok.add(t.id); exams.set(t.exam, e); }
  for (const e of exams.values()) if (needed(e.n).every((t) => e.ok.has(t.id))) level = Math.max(level, e.n + 1);
  while (level <= LEVELS.length && song(level) && needed(level).every((t) => tasks(level)[t.id].done)) level++;
  return { level: Math.min(level, LEVELS.length), finished: level > LEVELS.length, tasks, song };
}
export const needed = (n: number) => levelOf(n).tasks.filter((t) => !t.extra);

// ---------------------------------------------------------------- what to do today
export type Step = { id: string; level: number; reason: string };
const WARM = ['hum', 'siren', 'straw'];

/**
 * Warm-up, what holds the singer back most, one more thing, a song, and when there is time also something old and a cool-down.
 * `tune`: the song to work on. `day`: a number that grows by one every day.
 */
export function planOf(c: Climb, day: number, minutes: number, hasRange: boolean, tune: { id: string; title: string; mine?: boolean } | null): Step[] {
  const n = c.level, song: Step[] = tune ? [{ id: `tune:${tune.id}`, level: n, reason: tune.mine ? 'השיר שלך' : 'שיר לרמה שלך' }] : [];
  if (!hasRange) return [{ id: 'range', level: 1, reason: 'כדי להתאים לך את הצלילים' }, { id: 'match', level: 1, reason: 'לראות מאיפה מתחילים' }, { id: 'five', level: 1, reason: 'להכיר את הסולם' }, ...song];
  const state = c.tasks(n), warm = WARM[day % WARM.length];
  const open = levelOf(n).tasks.filter((t) => !state[t.id].done && t.id !== warm)
    // First what was tried and did not work yet, then what is closest to done, and what waited longest.
    .sort((a, b) => Number(!!a.extra) - Number(!!b.extra) || Number(state[b.id].tries > 0 && state[b.id].dots < 2) - Number(state[a.id].tries > 0 && state[a.id].dots < 2) || state[a.id].last - state[b.id].last);
  const why = (id: string) => { const s = state[id]; return s.another ? 'עוד פעם אחת, ביום אחר, וזה שלך' : !s.tries ? 'חדש ברמה הזאת' : s.dots >= 2 ? 'כמעט שם' : s.dots ? 'מתקדם, צריך עוד קצת' : 'זה מה שהכי כדאי לחזק'; };
  const old = Array.from({ length: n - 1 }, (_, i) => i + 1).flatMap((k) => { const s = c.tasks(k); return needed(k).map((t) => ({ id: t.id, level: k, last: s[t.id].last })); })
    .sort((a, b) => a.last - b.last || b.level - a.level);
  const steps: Step[] = [{ id: warm, level: n, reason: 'חימום עדין לקול' }], have = new Set([warm]);
  const add = (s: Step | undefined) => { if (s && !have.has(s.id)) { have.add(s.id); steps.push(s); } };
  const take = () => { const t = open.find((x) => !have.has(x.id)); add(t && { id: t.id, level: n, reason: why(t.id) }); };
  const review = () => { const o = old.find((x) => !have.has(x.id)); add(o && { id: o.id, level: o.level, reason: 'לשמור על מה שכבר למדת' }); };
  take();
  if (minutes > 5) { if (day % 3 === 2 && old.length) review(); else take(); }
  if (steps.length < 3) review();
  if (minutes >= 20) { take(); review(); }
  steps.push(...song);
  if (minutes >= 20) add({ id: 'cool', level: n, reason: 'להוריד את הקול לאט' });
  return steps;
}
