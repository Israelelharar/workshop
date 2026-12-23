/**
 * The teacher: turns numbers into what to do next. Fixed rules, all on the phone, no AI service.
 * Every sentence is backed by a number in the report. Pure.
 */
import type { Report } from './analyze.ts';
import type { Skill } from './exercises.ts';

export type Tip = {
  id: string;
  good: boolean;
  /** 0-100, how much it matters now. */
  weight: number;
  title: string;
  text: string;
  /** What to try. */
  todo?: string;
  exercise?: string;
};

/** 100 cents = half a tone. */
const semitoneShare = (cents: number) => {
  const a = Math.abs(cents);
  return a < 15 ? 'טיפה' : a < 38 ? 'קצת' : a < 65 ? 'בערך רבע טון' : 'בערך חצי טון';
};
export const direction = (cents: number) => (cents < 0 ? 'נמוך' : 'גבוה');
export const howFar = (cents: number) => `${semitoneShare(cents)} ${direction(cents)}`;

export const WARNINGS: Record<Report['warnings'][number], string> = {
  silent: 'לא שמעתי מספיק שירה כדי לתת ציון. כדאי לקרב את הטלפון ולנסות שוב.',
  quiet: 'ההקלטה חלשה, אז התוצאה פחות מדויקת. כדאי להחזיק את הטלפון במרחק כף יד מהפה.',
  clipped: 'ההקלטה חזקה מדי ונשמעת צרודה. כדאי להרחיק קצת את הטלפון.',
  noisy: 'יש רעש ברקע, אז התוצאה פחות מדויקת. כדאי לעבור למקום שקט.',
};

export function tips(r: Report): Tip[] {
  if (r.warnings.includes('silent')) return [];
  const out: Tip[] = [];
  const add = (t: Tip) => out.push(t);
  const { pitch, steady } = r.scores;

  // ---- pitch
  const sung = r.hits.filter((h) => h.cents !== null);
  const missed = r.hits.length - sung.length;
  if (r.hits.length) {
    const low = sung.filter((h) => h.cents! <= -20).length, high = sung.filter((h) => h.cents! >= 20).length;
    if (missed > 0) add({ id: 'missed', good: false, weight: 70 + Math.min(25, missed * 6), exercise: r.kind === 'notes' && r.hits.length > 9 ? 'match' : undefined,
      title: missed === 1 ? 'צליל אחד לא נשמע במקום' : `${missed} צלילים לא נשמעו במקום`,
      text: 'או שדילגת עליהם, או שהם היו רחוקים מדי מהצליל המבוקש.', todo: 'להקשיב שוב לדוגמה, לזמזם אותה בפה סגור, ורק אז לשיר.' });
    if (low >= 2 && low > high * 2) add({ id: 'flat', good: false, weight: 82, title: 'הנטייה שלך היא לשיר נמוך', text: `${low} מתוך ${sung.length} צלילים היו מתחת לצליל.`,
      todo: 'לדמיין שהצליל נמצא קצת מעל הראש, ולנסות עם קצת יותר אוויר. להקליט שוב ולבדוק אם זה עזר.', exercise: 'match' });
    else if (high >= 2 && high > low * 2) add({ id: 'sharp', good: false, weight: 80, title: 'הנטייה שלך היא לשיר גבוה', text: `${high} מתוך ${sung.length} צלילים היו מעל הצליל.`,
      todo: 'להוריד לחץ: לשחרר את הלסת ואת הכתפיים, ולנסות לשיר חלש יותר. להקליט שוב ולבדוק אם זה עזר.', exercise: 'match' });
    else if (r.hits.length === 1 && sung.length === 1 && Math.abs(sung[0].cents ?? 0) >= 25) add({ id: 'one', good: false, weight: 76, title: `הצליל היה ${direction(sung[0].cents!)}`, text: `שרת ${howFar(sung[0].cents!)} מהדוגמה.`,
      todo: 'לזמזם את הצליל בפה סגור לפני שמתחילים, ורק אז לפתוח.', exercise: 'match' });
    else if (r.hits.length > 1 && pitch !== null && pitch < 70 && sung.length) add({ id: 'pitch', good: false, weight: 76, title: 'הצלילים עוד לא יושבים במקום', text: `בממוצע היית ${howFar(r.error ?? 0).replace(/ (נמוך|גבוה)$/, '')} מהצליל, פעם מעל ופעם מתחת.`,
      todo: 'להאט, ולתת לכל צליל רגע להתייצב לפני שעוברים הלאה.', exercise: 'match' });
    const jump = biggestUp(r);
    if (jump && jump.cents < -28) add({ id: 'jump', good: false, weight: 74, title: 'הקפיצות למעלה לא מגיעות עד הסוף', text: `בקפיצה הכי גדולה נשארת ${howFar(jump.cents)}.`,
      todo: 'להכין את הצליל הגבוה בראש לפני שקופצים, ולא לעלות אליו במדרגות.', exercise: 'jumps' });
    if (pitch !== null && pitch >= 85) add({ id: 'pitch-good', good: true, weight: pitch, title: 'פגיעה יפה בצלילים', text: `ברוב הצלילים היית קרוב מאוד למרכז${r.error !== null ? `, בסטייה של ${r.error} מתוך 100 בין צליל לצליל` : ''}.` });
  } else if (r.kind === 'free' && pitch !== null) {
    if (pitch < 65) add({ id: 'grid', good: false, weight: 80, title: 'חלק מהצלילים נופלים בין לבין', text: 'הם לא יושבים על סולם אחד ברור. זה נשמע כמו זיוף קל.',
      todo: 'לשיר את השיר לאט, משפט אחד בכל פעם, ולהאזין למקומות המסומנים כאן למטה.', exercise: 'five' });
    if (pitch >= 80) add({ id: 'grid-good', good: true, weight: pitch, title: 'הצלילים נקיים', text: 'הם יושבים יפה על סולם אחד לאורך השיר.' });
  }
  if (r.sink !== null && r.sink <= -15) add({ id: 'sink', good: false, weight: 78, title: 'הקול יורד לאורך השיר', text: `בחצי השני שרת ${howFar(r.sink)} יותר מאשר בהתחלה.`,
    todo: 'לנשום לפני כל משפט, גם אם נדמה שיש עוד אוויר. עייפות בנשימה מורידה את הצליל.', exercise: 'long' });
  if (r.sink !== null && r.sink >= 15) add({ id: 'climb', good: false, weight: 66, title: 'הקול עולה לאורך השיר', text: `בחצי השני שרת ${howFar(r.sink)} יותר מאשר בהתחלה.`,
    todo: 'לבדוק שהגרון רפוי. מתח והתלהבות מעלים את הצליל.', exercise: 'steady' });

  // ---- steadiness
  if (steady !== null && r.kind !== 'siren') {
    if (steady < 62) add({ id: 'shake', good: false, weight: 60 + (62 - steady) / 3, title: 'הצליל רועד כשמחזיקים אותו', text: `הוא זז בערך ${r.shake} מתוך 100 בין צליל לצליל. קול יציב נשאר מתחת ל-15.`,
      todo: 'לשיר חלש יותר ולהוציא אוויר בקצב קבוע, כמו נשיפה איטית על נר בלי לכבות אותו.', exercise: 'steady' });
    if (steady >= 85) add({ id: 'steady-good', good: true, weight: steady - 5, title: 'צליל יציב', text: 'כשהחזקת צליל, הוא נשאר ישר.' });
  }
  if (r.scoops >= 3 && r.kind !== 'siren') add({ id: 'scoop', good: false, weight: 58, title: 'כניסה לצליל מלמטה', text: `ב-${r.scoops} צלילים התחלת נמוך וגלשת למעלה.`,
    todo: 'אם זה לא בכוונה: לשמוע את הצליל בראש לפני שפותחים את הפה, ולהתחיל ישר עליו.', exercise: 'arpeggio' });

  // ---- breath
  if (r.kind === 'long') {
    if (r.longest < 8) add({ id: 'short', good: false, weight: 84, title: `האוויר הספיק ל-${r.longest} שניות`, text: 'יעד טוב להתחלה הוא 10 שניות נוחות.',
      todo: 'לשאוף דרך האף לתוך הבטן, לעצור לשנייה, ואז להתחיל חלש. לא לזרוק את כל האוויר בהתחלה.', exercise: 'long' });
    else if (r.longest < 15) add({ id: 'mid', good: false, weight: 55, title: `${r.longest} שניות. בסיס טוב`, text: 'היעד הבא הוא 15 שניות.', todo: 'להוסיף שנייה או שתיים בכל שבוע, ולא יותר.', exercise: 'long' });
    else add({ id: 'long-good', good: true, weight: 92, title: `${r.longest} שניות על נשימה אחת`, text: 'זו נשימה חזקה.' });
  }
  if (r.fade !== null && r.fade > 6) add({ id: 'fade', good: false, weight: 62 + Math.min(14, r.fade), title: 'הקול נחלש בסוף הצליל', text: 'ההתחלה חזקה, ולקראת הסוף האוויר נגמר.',
    todo: 'להתחיל חלש יותר ולשמור אוויר לסוף. הבטן תומכת עד הרגע האחרון.', exercise: 'long' });
  if (r.kind === 'free' && r.phrase !== null && r.phrase < 2) add({ id: 'chopped', good: false, weight: 54, title: 'נשימות קצרות', text: `רוב המשפטים נמשכו בערך ${r.phrase} שניות.`,
    todo: 'לסמן מראש איפה נושמים בשיר, ולנסות לחבר שני משפטים קצרים לנשימה אחת.', exercise: 'long' });

  // ---- volume
  if (r.kind === 'swell' && r.swell !== null) {
    if (r.swell < 6) add({ id: 'swell', good: false, weight: 80, title: 'ההבדל בין חלש לחזק קטן', text: 'העוצמה כמעט לא השתנתה.', todo: 'להתחיל ממש בשקט, כמעט לחישה, כדי שיהיה לאן לגדול.', exercise: 'swell' });
    else if (r.swell >= 10) add({ id: 'swell-good', good: true, weight: 88, title: 'שליטה יפה בעוצמה', text: 'עלית וירדת בצורה ברורה.' });
  }

  // ---- siren and range
  if (r.kind === 'siren') {
    if (r.breaks > 0) add({ id: 'break', good: false, weight: 78, title: r.breaks === 1 ? 'הקול נשבר פעם אחת בדרך' : `הקול נשבר ${r.breaks} פעמים בדרך`, text: 'זה קורה במעבר בין הקול הנמוך לגבוה, ואצל כולם.',
      todo: 'לשיר על "או" חלש ורך, ולעבור את המקום הזה לאט. לא לדחוף.', exercise: 'siren' });
    else if (r.scores.total !== null) add({ id: 'siren-good', good: true, weight: 86, title: 'מעבר חלק', text: 'עלית וירדת בלי שבירה.' });
    if (r.range && r.range.high - r.range.low < 9) add({ id: 'narrow', good: false, weight: 60, title: 'אפשר לעלות עוד', text: `עברת ${Math.round(r.range.high - r.range.low)} חצאי טון. הדוגמה עולה 13.`, todo: 'להתחיל נמוך יותר ולתת לקול להיות דק וחלש למעלה.', exercise: 'siren' });
  }
  if (r.vibrato && r.kind !== 'siren' && r.kind !== 'range') {
    const ok = r.vibrato.hz >= 4.8 && r.vibrato.hz <= 7.2 && r.vibrato.cents <= 140;
    add(ok ? { id: 'vibrato', good: true, weight: 70, title: 'יש לך ויברטו', text: `${r.vibrato.hz} גלים בשנייה, בטווח הרגיל של זמרים.` }
      : { id: 'vibrato', good: false, weight: 45, title: r.vibrato.hz < 4.8 ? 'הוויברטו איטי' : r.vibrato.hz > 7.2 ? 'הוויברטו מהיר מאוד' : 'הוויברטו רחב מאוד', text: 'הוא נשמע יותר כמו רעד מאשר כמו גל.', todo: 'קודם להחזיק צליל ישר, ורק בסוף לתת לו להתנדנד לבד.', exercise: 'steady' });
  }
  return out.sort((a, b) => b.weight - a.weight);
}

function biggestUp(r: Report) {
  let worst: { target: number; cents: number } | null = null;
  for (let i = 1; i < r.hits.length; i++) {
    const h = r.hits[i];
    if (h.cents !== null && h.target - r.hits[i - 1].target >= 3 && (!worst || h.cents < worst.cents)) worst = { target: h.target, cents: h.cents };
  }
  return worst;
}

export const SKILLS: Record<Skill, { title: string; short: string }> = {
  pitch: { title: 'דיוק בצלילים', short: 'דיוק' },
  steady: { title: 'יציבות', short: 'יציבות' },
  breath: { title: 'נשימה', short: 'נשימה' },
  volume: { title: 'שליטה בעוצמה', short: 'עוצמה' },
  range: { title: 'טווח וצלילים גבוהים', short: 'טווח' },
  warm: { title: 'חימום והרפיה', short: 'חימום' },
  tone: { title: 'צבע הקול', short: 'צבע' },
  speed: { title: 'מהירות', short: 'מהירות' },
  memory: { title: 'שמיעה וזיכרון', short: 'זיכרון' },
};

export function grade(score: number): string {
  return score >= 90 ? 'מצוין' : score >= 78 ? 'טוב מאוד' : score >= 64 ? 'טוב' : score >= 45 ? 'בדרך הנכונה' : 'יש על מה לעבוד';
}

type Past = { exercise: string | null; scores: Report['scores']; at: number };

/** Average of the last results in each skill. null = not measured yet. */
export function skillLevels(past: readonly Past[]): Record<'pitch' | 'steady' | 'breath' | 'volume', number | null> {
  const out = { pitch: null, steady: null, breath: null, volume: null } as Record<'pitch' | 'steady' | 'breath' | 'volume', number | null>;
  const newest = [...past].sort((a, b) => b.at - a.at);
  for (const k of ['pitch', 'steady', 'breath', 'volume'] as const) {
    const v = newest.map((p) => p.scores[k]).filter((x): x is number => x !== null).slice(0, 5);
    if (v.length) out[k] = Math.round(v.reduce((a, b) => a + b, 0) / v.length);
  }
  return out;
}
