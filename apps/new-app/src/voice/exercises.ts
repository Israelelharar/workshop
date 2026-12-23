/** The exercises. Notes are built around the singer's own comfortable note. Pure. */
import type { Kind } from './analyze.ts';
import type { Tone } from './synth.ts';

export type Skill = 'warm' | 'pitch' | 'steady' | 'breath' | 'volume' | 'range' | 'tone' | 'speed' | 'memory';
/** What the notes are fitted to: the level (1-12) and the measured voice. */
export type Setting = { level: number; low: number | null; high: number | null };
export type Exercise = {
  id: string;
  title: string;
  skill: Skill;
  kind: Kind;
  /** One line: what it gives. */
  why: string;
  /** What to do, step by step. */
  how: string[];
  /** The common mistake, in one line. */
  avoid?: string;
  minutes: number;
  /** One round = listen, then sing. `sing` in seconds; null = until the singer stops. */
  rounds: (base: number, seed: number, set: Setting) => ExerciseRound[];
};
export type ExerciseRound = {
  guide: Tone[];
  targets: number[];
  /** When each target begins, seconds from the start of the phrase. Only where the rhythm counts. */
  starts?: number[];
  sing: number;
  open?: boolean;
  say: string;
  /** No frames, no line and no "higher" or "lower": the singer has to hear it alone. */
  hide?: boolean;
};

const scale = [0, 2, 4, 5, 7, 5, 4, 2, 0];
/** 0 for the first levels, 1 for the middle ones, 2 for the last. */
const step = (level: number) => (level <= 4 ? 0 : level <= 8 ? 1 : 2);
/** Held notes stay a little inside the edges of the voice. */
const roof = (base: number, s: Setting) => (s.high ?? base + 14) - 2;
const pattern = (from: number, halfTones: number[], dur: number, say: string): ExerciseRound => {
  const t = halfTones.map((h) => from + h);
  return { guide: seq(t, dur), targets: t, sing: t.length * dur * 1.15 + 1.4, say };
};
const seq = (midi: number[], dur: number): Tone[] => midi.map((m) => ({ midi: m, dur, gap: 0.02 }));

/** Same numbers for the same seed, so a round can be shown again. */
function random(seed: number) {
  let s = (Math.floor(seed) % 2147483646) + 1;
  return () => (s = (s * 16807) % 2147483647) / 2147483647;
}

export const EXERCISES: Exercise[] = [
  {
    id: 'match', title: 'לפגוע בצליל', skill: 'pitch', kind: 'notes', minutes: 1,
    why: 'מלמד את האוזן ואת הקול לפגוע בדיוק בצליל שומעים.',
    how: ['שומעים צליל אחד.', 'שרים אותו על "אה" עד שהפס נגמר.', 'חוזרים על זה חמש פעמים.'],
    rounds: (base, seed, s) => {
      const r = random(seed), out: number[] = [], wide = [8, 10, 13][step(s.level)];
      while (out.length < 5) { const n = Math.min(roof(base, s), base + Math.floor(r() * wide)); if (out[out.length - 1] !== n) out.push(n); }
      return out.map((n) => ({ guide: [{ midi: n, dur: 1.2 }], targets: [n], sing: 2.6, say: 'לשיר את אותו צליל' }));
    },
  },
  {
    id: 'five', title: 'סולם של חמישה צלילים', skill: 'pitch', kind: 'notes', minutes: 1,
    why: 'חימום קלאסי. בודק שכל מדרגה בסולם יושבת במקום.',
    how: ['שומעים את הסולם עולה ויורד.', 'שרים אותו על "אה" באותו קצב.', 'בכל סיבוב מתחילים חצי טון גבוה יותר.'],
    rounds: (base, _, s) => [0, 1, 2].map((k) => pattern(base + k, scale, s.level < 2 ? 0.6 : 0.45, 'לשיר את הסולם')),
  },
  {
    id: 'arpeggio', title: 'קפיצות באקורד', skill: 'pitch', kind: 'notes', minutes: 1,
    why: 'מתרגל קפיצה מצליל לצליל בלי להחליק ובלי לפספס.',
    how: ['שומעים את הקפיצות.', 'שרים אותן על "מה", כל צליל בנפרד.', 'בכל סיבוב מתחילים חצי טון גבוה יותר.'],
    rounds: (base) => [0, 1, 2].map((k) => {
      const t = [0, 4, 7, 12, 7, 4, 0].map((s) => base - 2 + k + s);
      return { guide: seq(t, 0.45), targets: t, sing: 5, say: 'לשיר את הקפיצות' };
    }),
  },
  {
    id: 'jumps', title: 'קפיצה וחזרה', skill: 'pitch', kind: 'notes', minutes: 1,
    why: 'קפיצות הן המקום שבו הכי קל לזייף. כאן מתרגלים אחת בכל פעם.',
    how: ['שומעים צליל, קפיצה וחזרה.', 'שרים את שלושת הצלילים.', 'הקפיצה גדלה מסיבוב לסיבוב.'],
    rounds: (base) => [4, 5, 7, 9].map((j) => {
      const t = [base, base + j, base];
      return { guide: seq(t, 0.6), targets: t, sing: 3.4, say: 'לשיר: צליל, קפיצה, חזרה' };
    }),
  },
  {
    id: 'long', title: 'צליל ארוך', skill: 'breath', kind: 'long', minutes: 1,
    why: 'מודד כמה זמן האוויר מספיק, ואם הצליל נשאר יציב עד הסוף.',
    how: ['נושמים עמוק לבטן, בלי להרים כתפיים.', 'שרים צליל אחד על "אה" כמה שנוח.', 'עוצרים לפני שהגרון מתאמץ.'],
    rounds: (base) => [{ guide: [{ midi: base + 2, dur: 1.4 }], targets: [base + 2], sing: 40, open: true, say: 'להחזיק את הצליל' }],
  },
  {
    id: 'steady', title: 'צליל יציב', skill: 'steady', kind: 'notes', minutes: 1,
    why: 'לומד להחזיק צליל ישר כמו קו, בלי רעד ובלי לגלוש.',
    how: ['שומעים צליל.', 'שרים אותו חמש שניות, בעוצמה נוחה וקבועה.', 'מנסים לשמור על קו ישר על המסך.'],
    rounds: (base, _, s) => [0, 4, 7].map((k) => ({ guide: [{ midi: base + k, dur: 1.2 }], targets: [base + k], sing: [5, 6, 7][step(s.level)], say: 'להחזיק קו ישר' })),
  },
  {
    id: 'swell', title: 'חלש, חזק, חלש', skill: 'volume', kind: 'swell', minutes: 1,
    why: 'שליטה בעוצמה: להתחזק ולהיחלש בלי שהצליל יזוז.',
    how: ['מתחילים את הצליל בשקט.', 'מגבירים לאט עד האמצע.', 'חוזרים לאט לשקט, על אותו צליל.'],
    rounds: (base, _, s) => [0, 3].map((k) => ({ guide: [{ midi: base + k, dur: 1.2 }], targets: [base + k], sing: [6, 8, 11][step(s.level)], say: 'חלש, חזק, חלש' })),
  },
  {
    id: 'siren', title: 'סירנה', skill: 'range', kind: 'siren', minutes: 1,
    why: 'מחמם את כל הקול ומחליק את המעבר בין נמוך לגבוה.',
    how: ['שרים "או" ועולים לאט מנמוך לגבוה.', 'יורדים בחזרה, בלי לעצור באמצע.', 'לא דוחפים. אם נשבר, מנסים חלש יותר.'],
    rounds: (base, _, s) => [0, 2].map((k) => ({ k, up: s.level >= 9 ? 12 : 10 })).map(({ k, up }) => ({
      guide: [{ midi: base - 3 + k, to: base + up + k, dur: 2 }, { midi: base + up + k, to: base - 3 + k, dur: 2 }],
      targets: [], sing: 6, say: 'לעלות ולרדת ברצף',
    })),
  },
  // ---- warm-up and cool-down
  {
    id: 'hum', title: 'זמזום', skill: 'warm', kind: 'notes', minutes: 1,
    why: 'חימום רך. פה סגור מקל על מיתרי הקול להתחיל לעבוד.',
    how: ['סוגרים שפתיים בעדינות, והשיניים קצת פתוחות.', 'מזמזמים "מממ" על הסולם, חלש.', 'מחפשים רטט נעים בשפתיים ובאף.'],
    avoid: 'ללחוץ את השפתיים או לזמזם חזק.',
    rounds: (base) => [0, 1, 2].map((k) => pattern(base + k, scale, 0.5, 'לזמזם את הסולם')),
  },
  {
    id: 'straw', title: 'שירה דרך קשית', skill: 'warm', kind: 'siren', minutes: 1,
    why: 'קשית מחזירה קצת לחץ לגרון, וזה עוזר לקול לעבוד בלי מאמץ. זה אחד החימומים הכי מקובלים.',
    how: ['שמים קשית דקה בין השפתיים. אין קשית? עושים "וו" עם פתח קטן מאוד.', 'שרים "וו" דרך הקשית, עולים לאט ויורדים.', 'כל האוויר יוצא מהקשית, לא מהאף.'],
    avoid: 'לנפח לחיים או לדחוף.',
    rounds: (base) => [0, 2].map((k) => ({ guide: [{ midi: base + k, to: base + 12 + k, dur: 2.4 }, { midi: base + 12 + k, to: base + k, dur: 2.4 }], targets: [], sing: 7, say: 'לעלות ולרדת דרך הקשית' })),
  },
  {
    id: 'cool', title: 'הרפיה', skill: 'warm', kind: 'notes', minutes: 1,
    why: 'מוריד את הקול בחזרה למקום רגוע אחרי שירה.',
    how: ['מזמזמים "מממ" חלש, כמעט מנומנם.', 'יורדים לאט, צליל אחרי צליל.', 'בכל סיבוב מתחילים נמוך יותר.'],
    avoid: 'לשיר את זה בקול מלא.',
    rounds: (base) => [2, 1, 0, -1].map((k) => pattern(base + k, [7, 5, 4, 2, 0], 0.6, 'לזמזם חלש כלפי מטה')),
  },
  // ---- starts and breath
  {
    id: 'starts', title: 'התחלות נקיות', skill: 'steady', kind: 'notes', minutes: 1,
    why: 'להתחיל ישר על הצליל, בלי לגלוש אליו מלמטה.',
    how: ['שומעים צליל, ושומעים אותו עוד פעם בראש.', 'שרים אותו חמש פעמים קצר על "מי", עם שקט קטן בין לבין.', 'כל התחלה רכה וישר במקום.'],
    avoid: 'להתחיל נמוך ולטפס, או להתחיל במכה מהגרון.',
    rounds: (base) => [0, 2, 4].map((k) => ({ guide: Array.from({ length: 5 }, () => ({ midi: base + k, dur: 0.5, gap: 0.45 })), targets: [base + k], sing: 6, say: 'חמש התחלות קצרות' })),
  },
  {
    id: 'ladder', title: 'סולם על נשימה אחת', skill: 'breath', kind: 'notes', minutes: 1,
    why: 'לחלק את האוויר נכון, כדי להגיע לסוף המשפט עם אוויר.',
    how: ['נושמים בשקט ונמוך, בלי להרים כתפיים.', 'שרים את המדרגות על "אה", בלי לנשום באמצע.', 'בכל סיבוב המשפט ארוך יותר.'],
    avoid: 'להוציא את רוב האוויר בצלילים הראשונים.',
    rounds: (base, _, s) => (s.level <= 4 ? [1, 2, 3] : [2, 3, 4]).map((n) => pattern(base + 1, [0, ...Array.from({ length: n }, () => [2, 4, 2, 0]).flat()], 0.5, 'הכול בנשימה אחת')),
  },
  // ---- scales
  {
    id: 'scale8', title: 'סולם שלם', skill: 'pitch', kind: 'notes', minutes: 2,
    why: 'שמונה צלילים למעלה ולמטה. זה הבסיס של רוב השירים.',
    how: ['שומעים את הסולם עולה ויורד.', 'שרים אותו על "אה", כל צליל ברור.', 'הצליל העליון קל וחלש, לא דחוף.'],
    avoid: 'להנמיך בירידה. גם למטה כל צליל צריך להיות במקום.',
    rounds: (base, _, s) => [-2, -1, 0].map((k) => pattern(Math.min(base + k, roof(base, s) - 12), [0, 2, 4, 5, 7, 9, 11, 12, 11, 9, 7, 5, 4, 2, 0], s.level <= 6 ? 0.5 : 0.4, 'לשיר את כל הסולם')),
  },
  {
    id: 'minor5', title: 'חמישה צלילים, צבע עצוב', skill: 'pitch', kind: 'notes', minutes: 1,
    why: 'רק הצליל השלישי נמוך יותר, והכול נשמע עצוב. הרבה שירים בנויים ככה.',
    how: ['מקשיבים טוב לצליל השלישי.', 'שרים על "לה", לאט.', 'שומרים שהצליל השלישי לא יעלה לבד.'],
    avoid: 'לשיר את הסולם השמח מתוך הרגל.',
    rounds: (base) => [0, 1, 2].map((k) => pattern(base + k, [0, 2, 3, 5, 7, 5, 3, 2, 0], 0.5, 'לשיר את הסולם העצוב')),
  },
  // ---- registers and high notes
  {
    id: 'down', title: 'מלמעלה למטה', skill: 'range', kind: 'notes', minutes: 1,
    why: 'מתחילים בקול קל וגבוה, ומורידים את הקלות הזאת גם לצלילים הנמוכים.',
    how: ['מתחילים קל על "וו", כמו ינשוף.', 'יורדים חמישה צלילים בלי להתחזק.', 'בכל סיבוב מתחילים חצי טון גבוה יותר.'],
    avoid: 'להוסיף משקל ולחץ בדרך למטה.',
    rounds: (base, _, s) => [0, 1, 2].map((k) => pattern(Math.min(base + 5 + k, roof(base, s) - 7), [7, 5, 4, 2, 0], 0.55, 'לרדת בקלות')),
  },
  {
    id: 'top', title: 'גבוה בשקט', skill: 'range', kind: 'notes', minutes: 1,
    why: 'להגיע לצלילים הגבוהים שלך ברכות, בלי לדחוף.',
    how: ['שרים על "או", חלש.', 'ככל שעולים, שרים חלש יותר ולא חזק יותר.', 'שני סיבובים למעלה, ואז יורדים לנוח.'],
    avoid: 'לצעוק את הצליל העליון. אם לוחץ, עוצרים.',
    rounds: (base, _, s) => [-3, -2, -1, -5].map((k) => pattern(roof(base, s) - 7 + k, [0, 4, 7, 4, 0], 0.45, 'לעלות חלש')),
  },
  // ---- colour of the voice
  {
    id: 'vowels', title: 'חמש תנועות, צליל אחד', skill: 'tone', kind: 'notes', minutes: 1,
    why: 'שהצליל יישאר במקום גם כשהמילים מתחלפות.',
    how: ['שומעים צליל אחד.', 'שרים עליו לאט: מִי, מָה, מוּ, מוֹ, מֶה, בלי הפסקה.', 'רק הפה זז. הגובה והעוצמה נשארים.'],
    avoid: 'לתת לצליל לרדת ב"אה" או לעלות ב"אי".',
    rounds: (base) => [0, 3, 5].map((k) => ({ guide: [{ midi: base + k, dur: 1.2 }], targets: [base + k], sing: 6, say: 'מִי, מָה, מוּ, מוֹ, מֶה' })),
  },
  {
    id: 'twang', title: 'טוונג', skill: 'tone', kind: 'notes', minutes: 2,
    why: 'צבע בהיר ומצלצל, כמו בפופ, קאנטרי ומחזות זמר. הוא עוזר לקול להישמע בלי לצעוק.',
    how: ['קודם מדברים "ניה, ניה" בקול של ברווז או מכשפה קטנה. שומעים את הצליל החד? זה טוונג.', 'שרים "אה" רגיל, ואז אותו צליל בדיוק עם הצבע החד.', 'אותו מרחק מהטלפון ואותה עוצמה. רק הצבע מתחלף.'],
    avoid: 'לשיר חזק יותר, או ללחוץ את הגרון. אם לוחץ, עוצרים. לא יותר משלוש דקות ביום.',
    rounds: (base) => [2, 4, 5].flatMap((k) => ['אה רגיל', 'אה חד, כמו ברווז'].map((say) => ({ guide: [{ midi: base + k, dur: 0.9 }], targets: [base + k], sing: 2.8, say }))),
  },
  {
    id: 'wave', title: 'לשחרר גל בקול', skill: 'tone', kind: 'notes', minutes: 1,
    why: 'ויברטו הוא גל קטן שבא לבד כשהקול רפוי. כאן נותנים לו מקום, בלי לייצר אותו בכוח.',
    how: ['מחזיקים צליל ישר שלוש שניות.', 'משחררים את הלסת ונותנים לצליל להתנדנד.', 'לא קרה כלום? זה בסדר. זה בא עם הזמן.'],
    avoid: 'לנענע את הלסת או את הבטן בכוונה.',
    rounds: (base) => [2, 5].map((k) => ({ guide: [{ midi: base + k, dur: 1.2 }], targets: [base + k], sing: 7, say: 'ישר, ואז לשחרר' })),
  },
  // ---- speed and memory
  {
    id: 'runs', title: 'ריצות מהירות', skill: 'speed', kind: 'notes', minutes: 1,
    why: 'לשיר מהר, וכל צליל עדיין ברור.',
    how: ['שומעים את הריצה.', 'שרים אותה על "אה", קל וחלש.', 'אם הצלילים נמרחים, חושבים עליהם אחד אחד.'],
    avoid: 'להוסיף "ה" לפני כל צליל.',
    rounds: (base, _, s) => [0, 1, 2, 3].map((k) => pattern(base + k, scale, s.level <= 7 ? 0.36 : s.level <= 10 ? 0.3 : 0.26, 'קל ומהיר')),
  },
  {
    id: 'echo', title: 'הד', skill: 'memory', kind: 'notes', minutes: 1,
    why: 'לשמוע מנגינה קצרה, לזכור אותה ולשיר אותה בלי עזרה על המסך.',
    how: ['מקשיבים למנגינה עד הסוף.', 'שומעים אותה עוד פעם בראש.', 'שרים אותה. המסך לא מראה כלום עד הסוף.'],
    avoid: 'להתחיל לשיר לפני שהמנגינה נגמרה.',
    rounds: (base, seed, s) => {
      const r = random(seed), notes = [0, 2, 4, 5, 7, 9, 11, 12], count = s.level <= 2 ? 3 : s.level <= 5 ? 4 : s.level <= 8 ? 5 : s.level <= 10 ? 6 : 8;
      return Array.from({ length: 4 }, () => {
        let at = [0, 2, 4][Math.floor(r() * 3)];
        const tune = [notes[at]];
        while (tune.length < count) {
          const by = (r() < 0.72 ? 1 : 2) * (r() < 0.5 ? -1 : 1), to = Math.max(0, Math.min(s.level <= 5 ? 4 : 7, at + by));
          if (to !== at) { at = to; tune.push(notes[at]); }
        }
        return { ...pattern(base, tune, 0.55, 'לשיר את מה ששמעת'), hide: true };
      });
    },
  },
  {
    id: 'range', title: 'מה הטווח שלך', skill: 'range', kind: 'range', minutes: 2,
    why: 'מוצא את הצליל הכי נמוך והכי גבוה שלך, ומתאים לך את כל התרגילים.',
    how: ['קודם יורדים צליל אחרי צליל, עד הנמוך ביותר שנוח.', 'אחר כך עולים עד הגבוה ביותר שנוח.', 'כל צליל מחזיקים בערך חצי שנייה. לא מתאמצים.'],
    rounds: (base) => [
      { guide: seq([4, 2, 0, -1, -3].map((s) => base + s), 0.5), targets: [], sing: 25, open: true, say: 'לרדת עד הנמוך ביותר שנוח' },
      { guide: seq([0, 2, 4, 5, 7].map((s) => base + s), 0.5), targets: [], sing: 25, open: true, say: 'לעלות עד הגבוה ביותר שנוח' },
    ],
  },
];

export const exerciseById = (id: string) => EXERCISES.find((e) => e.id === id);

/** Exercises on the ear only: no microphone. They have a page of their own (app/ear.tsx). */
export const EAR = { id: 'ear', title: 'שמח או עצוב?', why: 'שומעים כמה צלילים, ואומרים אם זה נשמע שמח או עצוב. רק מקשיבים, לא שרים.' };
/** Up and down the chord. From level 11 the order of the notes changes too, so the middle note has to be found. */
export function earTones(root: number, happy: boolean, level: number): Tone[] {
  const third = happy ? 4 : 3, order = level < 11 ? [0, third, 7, third, 0] : [[7, 0, third, 7], [third, 7, 12, third], [12, 7, third, 0]][root % 3];
  return seq(order.map((h) => root + h), 0.5);
}

/** The note all exercises start from. From the measured range when there is one. */
export function baseNote(voice: 'low' | 'high', range: { low: number; high: number } | null): number {
  if (range && range.high - range.low >= 8) return Math.round(range.low + Math.min(8, (range.high - range.low) * 0.3));
  return voice === 'low' ? 50 : 60;
}
