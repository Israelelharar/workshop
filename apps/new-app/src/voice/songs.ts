/** Old melodies that belong to everybody, to sing one breath at a time. Melody only, no words. Pure.
 *  Where every note came from and how it was checked: docs/research/songs.md */

/** Semitones above the home note (null = rest), length in quarter notes. */
export type SongNote = [semitones: number | null, quarters: number];
/** One breath. `score` is the written line it was made from, with its bar lines: the test counts every bar. */
export type Phrase = { name?: string; score?: string; notes: SongNote[] };
export type Song = {
  id: string;
  title: string;
  by: string;
  year: number;
  /** The year is only known roughly. */
  about?: boolean;
  /** 1 easy, 12 hard. */
  level: number;
  /** Quarter notes in a minute. */
  beat: number;
  /** Like "3/4". */
  meter: string;
  /** The home note as midi, in the key of the source. */
  key: number;
  /** One thing to watch for. */
  how: string;
  phrases: Phrase[];
  source: string;
  licence: string;
};

/**
 * Reads a written line: `7:.5` is 7 semitones above home for half a quarter note, no length = one quarter,
 * `r` is a rest, `|` is a bar line, and `12:4~ | 12` is one note held over the bar line.
 */
export function phrase(score: string): Phrase {
  const notes: SongNote[] = [];
  let held = false;
  for (const token of score.split(/\s+/)) {
    if (token === '' || token === '|') continue;
    const [pitch, length = '1'] = token.replace('~', '').split(':');
    const [top, bottom = '1'] = length.split('/');
    const semitones = pitch === 'r' ? null : Number(pitch), quarters = Number(top) / Number(bottom);
    if (Number.isNaN(semitones) || !(quarters > 0)) throw new Error(`Bad note "${token}"`);
    if (held) notes[notes.length - 1][1] += quarters;
    else notes.push([semitones, quarters]);
    held = token.endsWith('~');
  }
  return { score, notes };
}
const lines = (...scores: string[]) => scores.map(phrase);

const MOZART = 'וולפגנג אמדאוס מוצרט', ARCHIVE = 'https://archive.org/details/';
const OPENSCORE = 'https://github.com/OpenScore/Lieder/tree/main/scores/', MUTOPIA = 'https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=';

/** From easy to hard. */
export const SONGS: Song[] = [
  {
    id: 'yonatan', title: 'יונתן הקטן', by: 'שיר עם גרמני', year: 1784, about: true,
    level: 1, beat: 88, meter: '2/4', key: 67,
    how: 'מתחילים מלמעלה ויורדים: להתחיל רך, בלי לתקוף את הצליל הראשון.',
    phrases: lines(
      '7:.5 4:.5 4 | 5:.5 2:.5 2 | 0:.5 2:.5 4:.5 5:.5 | 7:.5 7:.5 7 |', '7:.5 4:.5 4 | 5:.5 2:.5 2 | 0:.5 4:.5 7:.5 7:.5 | 0 r |',
      '2:.5 2:.5 2:.5 2:.5 | 2:.5 4:.5 5 | 4:.5 4:.5 4:.5 4:.5 | 4:.5 5:.5 7 |', '7:.5 4:.5 4 | 5:.5 2:.5 2 | 0:.5 4:.5 7:.5 7:.5 | 0 r |',
    ),
    source: `${ARCHIVE}unserliederbuchd02merc`, licence: 'Public domain',
  },
  {
    id: 'twinkle', title: 'נצנץ, כוכב קטן', by: 'מנגינה צרפתית, מוצרט כתב עליה וריאציות', year: 1761, about: true,
    level: 2, beat: 96, meter: '2/4', key: 60,
    how: 'הקפיצה בהתחלה: לנחות ישר על הצליל הגבוה, בלי להחליק אליו.',
    phrases: lines(
      '0 0 | 7 7 | 9 9 | 7:2 |', '5 5 | 4 4 | 2 2 | 0:2 |',
      '7 7 | 5 5 | 4 4 | 4 2 |', '7 7 | 5 5 | 4 4 | 4 2 |',
      '0 0 | 7 7 | 9 9 | 7:2 |', '5 5 | 4 4 | 2 2 | 0:2 |',
    ),
    source: `${ARCHIVE}oldsongsroundsfo00wido`, licence: 'Public domain',
  },
  {
    id: 'moonlight', title: 'לאור הירח', by: 'שיר עם צרפתי', year: 1780, about: true,
    level: 3, beat: 108, meter: '4/4', key: 67,
    how: 'בחלק השלישי יורדים נמוך: לא ללחוץ למטה, לתת לצליל להישאר רגוע.',
    phrases: lines(
      '0 0 0 2 | 4:2 2:2 | 0 4 2 2 | 0:3 r |', '0 0 0 2 | 4:2 2:2 | 0 4 2 2 | 0:3 r |',
      '2 2 2 2 | -3:2 -3:2 | 2 0 -1 -3 | -5:4 |', '0 0 0 2 | 4:2 2:2 | 0 4 2 2 | 0:3 r |',
    ),
    source: `${ARCHIVE}oldsongsroundsfo00wido`, licence: 'Public domain',
  },
  {
    id: 'jacques', title: 'אחינו יעקב', by: 'שיר עם צרפתי', year: 1780, about: true,
    level: 4, beat: 100, meter: '4/4', key: 67,
    how: 'בסוף יורדים לצליל נמוך וחוזרים: לא ללחוץ עליו, לתת לו להיות רך.',
    phrases: lines(
      '0 2 | 4 0 0 2 | 4 0', '4 5 | 7:2 4 5 | 7:2',
      '7:.5 9:.5 7:.5 5:.5 | 4 0 7:.5 9:.5 7:.5 5:.5 | 4 0', '0 -5 | 0:2 0 -5 | 0:2',
    ),
    source: `${ARCHIVE}oldsongsroundsfo00wido`, licence: 'Public domain',
  },
  {
    id: 'joy', title: 'אודה לשמחה', by: 'לודוויג ואן בטהובן', year: 1824,
    level: 5, beat: 108, meter: '4/4', key: 67,
    how: 'המנגינה הולכת צעד אחרי צעד: לחבר את הצלילים זה לזה, כמו משפט אחד.',
    phrases: lines(
      '4 4 5 7 | 7 5 4 2 | 0 0 2 4 | 4:1.5 2:.5 2:2 |', '4 4 5 7 | 7 5 4 2 | 0 0 2 4 | 2:1.5 0:.5 0:2 |',
      '2 2 4 0 | 2 4:.5 5:.5 4 0 | 2 4:.5 5:.5 4 2 | 0 2 -5:2 |', '4 4 5 7 | 7 5 4 2 | 0 0 2 4 | 2:1.5 0:.5 0:2 |',
    ),
    source: `${MUTOPIA}528`, licence: 'Public domain',
  },
  {
    id: 'bells', title: 'הפעמונים, מתוך "חליל הקסם"', by: MOZART, year: 1791,
    level: 5, beat: 120, meter: '4/4', key: 67,
    how: 'צלילים קצרים וקלים כמו פעמון, ולשמור על השקט הקטן שביניהם.',
    phrases: lines(
      '7:.5 5:.5 | 4 4 r 4 | 5 5 r 5:.5 4:.5 | 2 2 r 2 | 4:2 r',
      '7:.5 5:.5 | 4:2 4 4 | 5:1.5 7:.5 9 5 | 4:2 2:1.5 2:.5 | 0:2 r',
      '5:.5 4:.5 | 2 2 r 2 | 4 4 r 4 | 5 r 5:1.5 7:.5 | 4:2 r',
      '4:.5 5:.5 | 7:2 7 7 | 9:1.5 11:.5 12 5 | 4:2 2:1.5 2:.5 | 0:2 r',
    ),
    source: `${ARCHIVE}diezauberflteilf00moza`, licence: 'Public domain',
  },
  {
    id: 'may', title: 'בוא, חודש מאי', by: MOZART, year: 1791,
    level: 6, beat: 108, meter: '6/8', key: 65,
    how: 'המנגינה מטפסת מהר למעלה: להתחיל בקלילות, כדי שיישאר אוויר לצליל הגבוה.',
    phrases: lines(
      '0:.5 | 0 4:.5 7 12:.5 | 7:2 4:.5 0:.5 | 5 5:.5 5:.5 7:.5 5:.5 | 4:1.5 r',
      '0:.5 | 0 4:.5 7 12:.5 | 7:2 4:.5 0:.5 | 2 2:.5 2:.5 4:.5 2:.5 | 0:1.5 r',
      '4:.5 | 5 1:.5 2:.5 4:.5 5:.5 | 7 4:.5 12:.5 r:.5 12:.5 | 12:.5 11:.5 9:.5 9:.5 7:.5 6:.5 | 7:1.5 r',
      '0:.5 | 0 4:.5 7 12:.5 | 12:.5 9:.5 5:.5 2 9:.5 | 7:.5 4:.5 7:.5 5:.5 4:.5 2:.5 | 0 r:1.5',
    ),
    source: 'https://commons.wikimedia.org/wiki/File:Mozart,_Sehnsucht_nach_dem_Fr%C3%BChling_(KV_596).jpg', licence: 'Public domain',
  },
  {
    id: 'greensleeves', title: 'גרינסליבס', by: 'שיר עם אנגלי', year: 1580, about: true,
    level: 7, beat: 132, meter: '3/4', key: 69,
    how: 'החלק השני מתחיל גבוה: לקחת לפניו אוויר עמוק ולהתחיל בלי לדחוף.',
    phrases: lines(
      '0 | 3:2 5 | 7:1.5 8:.5 7 | 5:2 2 | -2:1.5 0:.5 2 |', '3:2 0 | 0:1.5 -1:.5 0 | 2:2 -1 | -5:2',
      '0 | 3:2 5 | 7:1.5 8:.5 7 | 5:2 2 | -2:1.5 0:.5 2 |', '3:1.5 2:.5 0 | -1:1.5 -3:.5 -1 | 0:3 | 0:3 |',
      '10:3 | 10:1.5 8:.5 7 | 5:2 2 | -2:1.5 0:.5 2 |', '3:2 0 | 0:1.5 -1:.5 0 | 2:2 -1 | -5:3 |',
      '10:3 | 10:1.5 8:.5 7 | 5:2 2 | -2:1.5 0:.5 2 |', '3:1.5 2:.5 0 | -1:1.5 -3:.5 -1 | 0:3 | 0:3 |',
    ),
    source: `${MUTOPIA}109`, licence: 'Public domain',
  },
  {
    id: 'linden', title: 'עץ התרזה', by: 'פרנץ שוברט', year: 1827,
    level: 7, beat: 76, meter: '3/4', key: 64,
    how: 'הרבה פעמים אותו צליל חוזר ברצף: לשים לב שהוא לא יורד קצת בכל פעם.',
    phrases: lines(
      '7:.5 | 7:1.5 4:.5 4:.5 4:.5 | 4 0 r:.5', '0:.5 | 2:1.5 4:.5 5:1/3 4:1/3 2:1/3 | 0:2 r:.5',
      '7:.5 | 7:1.5 4:.5 4:.5 4:.5 | 4 0 r:.5', '0:.5 | 2:1.5 4:.5 5:1/3 4:1/3 2:1/3 | 0:2 r:.5',
      '0:.5 | 2:1.5 2:.5 2:.5 2:.5 | 4:.75 5:.25 7:1.5', '7:.5 | 9:1.5 7:.5 4:.5 0:.5 | 2:2 r:.5',
      '2:.5 | 2:1.5 2:.5 2:.5 2:.5 | 4:.75 5:.25 7 r:.5', '7:.5 | 12 7:.5 4:.5 5:.75 2:.25 | 0:2 r:.5',
    ),
    source: `${OPENSCORE}Schubert%2C_Franz/Winterreise%2C_D.911/05_Der_Lindenbaum`, licence: 'CC0',
  },
  {
    id: 'lullaby', title: 'שיר ערש', by: 'יוהנס ברהמס', year: 1868,
    level: 8, beat: 76, meter: '3/4', key: 63,
    how: 'באמצע יש קפיצה גדולה למעלה: לשיר אותה חלש ורך, כמו לילד שנרדם.',
    phrases: lines(
      '4:.5 4:.5 | 7:1.5 4:.5 4 | 7 r', '4:.5 7:.5 | 12 11:1.5 9:.5 | 9 7',
      '2:.5 4:.5 | 5 2 2:.5 4:.5 | 5 r', '2:.5 5:.5 | 11:.5 9:.5 7 11 | 12 r',
      '0:.5 0:.5 | 12:2 9:.5 5:.5 | 7:2 4:.5 0:.5 | 5 7 9 | 7:2', '0:.5 0:.5 | 12:2 9:.5 5:.5 | 7:2 4:.5 0:.5 | 5 4 2 | 0:2',
    ),
    source: `${OPENSCORE}Brahms%2C_Johannes/5_Lieder%2C_Op.49/4_Wiegenlied`, licence: 'CC0',
  },
  {
    id: 'hand', title: 'תני לי יד, מתוך "דון ג\'ובאני"', by: MOZART, year: 1787,
    level: 9, beat: 60, meter: '2/4', key: 57,
    how: 'לשיר בנחת, כמו מי שמבקש בעדינות. הקפיצות קטנות, אבל כל אחת צריכה להיות נקייה.',
    phrases: lines(
      '0:.5 0:.25 2:.25 4:.5 0:.5 | -3:.5 2:1.5 |', '-1:.5 -1:.25 -1:.25 0:.5 2:.5 | -5 r |',
      '0:.5 0:.25 2:.25 4:.5 0:.5 | -3:.5 2', '0:.5 | -1:.5 -3:.25 -5:.25 -5:.5 -3:.25 -1:.25 | 0 r:.75',
      '-5:.25 | 0:.75 2:.25 4:.5 0:.5 | -3:.5 2', '0:.5 | -1:.75 -1:.25 0:.5 2:.5 | -5 r:.75',
      '-5:.25 | 0:.75 2:.25 4:.5 0:.5 | -3:.5 2 0:.5 |', '0:.25 -1:.25 -3:.25 -5:.25 -5:.5 -3:.25 -1:.25 | 0:.25 4:.25 7',
      '2:.5 | 5:.25 4:.25 2:.25 0:.25 0:.5 4:.25 2:.25 | 0 r |',
    ),
    source: `${ARCHIVE}dongiovanniopera00moza`, licence: 'Public domain',
  },
  {
    id: 'birds', title: 'לוכד הציפורים, מתוך "חליל הקסם"', by: MOZART, year: 1791,
    level: 10, beat: 66, meter: '2/4', key: 55,
    how: 'צלילים קצרים ומהירים: להתחיל לאט, ולהאיץ רק כשכל צליל יוצא ברור.',
    phrases: lines(
      '4:.25 2:.25 | 0:.5 0:.5 2:.25 0:.25 -1:.25 0:.25 | 2:.5 4:.5 2:.5 2:.25 -1:.25 | -5:.75 -5:.25 7:.75 7:.25 | 4:.5 2:.5 0:.5',
      '4:.5 | 2:.25 0:.25 -1:.25 0:.25 2:.25 0:.25 -1:.25 0:.25 | 2:.5 4:.5 2:.5 r:.25 2:.25 | 7:.75 7:.25 2:.75 2:.25 | -1:.5 -3:.5 -5:.5',
      '-5:.25 -1:.25 | 2:.5 2:.5 4:.25 2:.25 0:.25 2:.25 | 4:.5 2:.5 0:.5 7:.5 | -1:.75 -1:.25 2:.25 0:.25 -1:.25 0:.25 | 2:.5 4:.5 2:.5',
      '0:.25 2:.25 | 4:.75 4:.25 5:.25 4:.25 2:.25 4:.25 | 5:.5 7:.5 9:.5 5:.25 2:.25 | -1:.75 -1:.25 0:.25 -1:.25 -3:.25 -1:.25 | 0:.5 2:.25 -1:.25 0:.5',
    ),
    source: `${ARCHIVE}diezauberflteilf00moza`, licence: 'Public domain',
  },
  {
    id: 'rose', title: 'ורד הבר', by: 'פרנץ שוברט', year: 1815,
    level: 11, beat: 69, meter: '2/4', key: 67,
    how: 'הצלילים הגבוהים באים מהר וקלים: לגעת בהם ולהמשיך, לא להחזיק אותם חזק.',
    phrases: lines(
      '4:.5 4:.5 4:.5 4:.5 | 7:.25 5:.25 5:.25 4:.25 2 |', '2:.5 2:.5 4:.5 5:.5 | 7 12:.5 r:.5 |',
      '4:.5 4:.5 4:.5 4:.5 | 7:.25 6:.25 6:.25 4:.25 2 |', '7:.5 7:.5 9:.75 7:.25 | 6:.25 7:.25 9:.25 11:.25 7 |',
      '7:.25 11:.25 9:.25 7:.25 6:.25 4:.25 3:.25 4:.25 | 12:.75 6:.25 7 |',
      '2:.5 2:.5 4:.5 5:.5 | 7:.5 9:.25 11:.25 12 |', '9:.5 12:.5 5:.5 9:.5 | 0:.5 4:.25 2:.25 0 |',
    ),
    source: `${OPENSCORE}Schubert%2C_Franz/Op.3/3_Heidenr%C3%B6slein%2C_D.257`, licence: 'CC0',
  },
  {
    id: 'voi', title: 'אתן שיודעות מהי אהבה, מתוך "נישואי פיגרו"', by: MOZART, year: 1786,
    level: 12, beat: 69, meter: '2/4', key: 70,
    how: 'באמצע יש צלילים צמודים מאוד: לשמוע כל אחד בראש, ולא להחליק ביניהם.',
    phrases: lines(
      '0 -5:.5 -5:.5 | 2 -5 | 4 0:.375 2:.125 4:.375 5:.125 | 2 r |',
      '4 5:.5 6:.5 | 7:.75 4:.25 0:.5 r:.5 | 2 3:.5 4:.5 | 5 r |',
      '7:.5 4:.5 7:.5 4:.5 | 2:.5 5:.5 2:.5 5:.5 | 0 -1:.375 0:.125 2:.375 4:.125 | 0 r |',
    ),
    source: `${ARCHIVE}voichesapetetell00moza`, licence: 'Public domain',
  },
];
