/**
 * The teacher's hand. Singing teachers show each note of the scale with a hand sign (the Curwen-Kodaly signs):
 * a fist for do, a level hand for mi, an open palm for sol. The same hand also says "up", "down" and "exactly".
 * Wrist at 0,0, forearm down, fingers to the right. Every pose has the same joints, so any pose can move into any other.
 */
type Pt = [number, number];
/** p: palm outline (7). f: four fingers, knuckle to tip (4 each). th: thumb (3). */
type Joints = { p: Pt[]; f: Pt[][]; th: Pt[] };

const JOINTS: Record<string, Joints> = {
  // do: a closed fist, palm down
  do: { p: [[-15, 4], [-14, -26], [6, -38], [34, -36], [40, -12], [34, 12], [10, 16]],
    f: [[[34, -30], [47, -30], [50, -24], [42, -22]], [[36, -18], [51, -18], [54, -12], [44, -10]], [[34, -6], [49, -6], [52, 0], [42, 2]], [[30, 6], [43, 6], [46, 11], [36, 13]]],
    th: [[2, -2], [16, 6], [30, 0]] },
  // re: flat hand climbing
  re: { p: [[-15, 4], [-17, -18], [-2, -36], [26, -52], [38, -38], [24, -8], [10, 8]],
    f: [[[22, -44], [44, -62], [62, -77], [78, -90]], [[27, -39], [50, -57], [69, -72], [86, -85]], [[30, -33], [52, -50], [69, -64], [84, -76]], [[31, -26], [50, -40], [64, -51], [76, -61]]],
    th: [[6, -8], [26, -10], [42, -20]] },
  // mi: flat and level
  mi: { p: [[-15, 4], [-16, -20], [-4, -32], [30, -32], [40, -18], [32, -6], [12, 6]],
    f: [[[30, -26], [56, -28], [80, -28], [100, -27]], [[32, -22], [60, -23], [85, -23], [107, -22]], [[32, -17], [58, -17], [82, -16], [102, -15]], [[30, -12], [52, -11], [72, -10], [88, -9]]],
    th: [[6, -4], [26, 2], [44, 0]] },
  // fa: level, thumb pointing down
  fa: { p: [[-15, 4], [-16, -20], [-4, -34], [28, -36], [38, -22], [30, -8], [10, 6]],
    f: [[[28, -30], [54, -34], [77, -35], [97, -33]], [[30, -25], [58, -28], [83, -28], [104, -26]], [[31, -19], [57, -21], [81, -20], [101, -18]], [[29, -13], [51, -13], [71, -12], [87, -10]]],
    th: [[16, -8], [25, 14], [27, 38]] },
  // sol: open palm facing the singer, fingers sideways
  sol: { p: [[-15, 4], [-18, -24], [-6, -46], [30, -52], [42, -30], [40, 2], [14, 12]],
    f: [[[30, -46], [56, -50], [80, -51], [98, -50]], [[36, -33], [64, -35], [89, -35], [109, -34]], [[37, -20], [64, -20], [87, -19], [105, -18]], [[34, -7], [56, -5], [74, -3], [88, 0]]],
    th: [[-6, -34], [6, -58], [26, -68]] },
  // la: hanging from the wrist
  la: { p: [[-15, 4], [-17, -24], [-4, -42], [26, -46], [42, -34], [34, -16], [10, -2]],
    f: [[[30, -40], [56, -40], [72, -22], [76, 4]], [[31, -35], [52, -32], [64, -12], [66, 14]], [[29, -29], [44, -25], [53, -6], [54, 16]], [[25, -23], [35, -17], [42, 0], [43, 16]]],
    th: [[8, -14], [20, 2], [24, 20]] },
  // si: one finger up
  si: { p: [[-15, 4], [-16, -24], [2, -40], [28, -42], [38, -22], [34, 4], [10, 14]],
    f: [[[22, -36], [36, -62], [48, -84], [59, -104]], [[33, -26], [48, -28], [50, -20], [38, -17]], [[34, -13], [48, -14], [50, -7], [38, -4]], [[31, 0], [43, 0], [45, 6], [34, 8]]],
    th: [[4, -10], [20, -6], [36, -20]] },
  // hello / stop: five fingers open
  open: { p: [[-15, 4], [-24, -28], [-20, -56], [10, -64], [32, -52], [30, -20], [12, 6]],
    f: [[[-14, -54], [-22, -78], [-28, -98], [-32, -114]], [[-2, -60], [-4, -86], [-5, -108], [-6, -126]], [[12, -60], [18, -84], [23, -104], [27, -120]], [[24, -52], [36, -70], [46, -84], [54, -96]]],
    th: [[-10, -14], [-34, -26], [-52, -42]] },
  // exactly there: thumb and first finger close a ring
  ok: { p: [[-15, 4], [-20, -26], [-12, -50], [18, -56], [34, -40], [30, -12], [12, 8]],
    f: [[[24, -46], [48, -58], [66, -46], [64, -28]], [[14, -54], [28, -80], [38, -101], [46, -119]], [[2, -54], [8, -82], [12, -105], [15, -123]], [[-9, -50], [-12, -74], [-14, -94], [-15, -110]]],
    th: [[12, -12], [40, -6], [62, -24]] },
};
JOINTS.up = { p: JOINTS.mi.p, th: [[2, -22], [14, -44], [30, -54]], f: [[[30, -26], [56, -30], [78, -44], [90, -64]], [[32, -20], [60, -22], [84, -36], [97, -57]], [[32, -14], [59, -14], [82, -26], [95, -46]], [[30, -8], [52, -6], [71, -15], [83, -31]]] };
JOINTS.down = JOINTS.la;


export type Pose = 'do' | 're' | 'mi' | 'fa' | 'sol' | 'la' | 'si' | 'open' | 'ok' | 'up' | 'down';
export const FINGER_W = [15, 15.5, 15, 13];
export const THUMB_W = 16;

/** One flat list of numbers for each pose: palm, fingers, thumb. */
export const POSES = Object.fromEntries(Object.entries(JOINTS).map(([k, h]) => [k, [...h.p, ...h.f.flat(), ...h.th].flat()])) as Record<Pose, number[]>;

const r = (n: number) => { 'worklet'; return Math.round(n * 10) / 10; };
export function palmPath(v: readonly number[]): string {
  'worklet';
  const mid = (i: number) => { const j = (i + 1) % 7; return `${r((v[i * 2] + v[j * 2]) / 2)} ${r((v[i * 2 + 1] + v[j * 2 + 1]) / 2)}`; };
  let d = `M${mid(6)}`;
  for (let i = 0; i < 7; i++) d += `Q${r(v[i * 2])} ${r(v[i * 2 + 1])} ${mid(i)}`;
  return `${d}Z`;
}
/** `long`: 1 is the drawn length. A finger grows from its knuckle. */
export function fingerPath(v: readonly number[], finger: number, long = 1): string {
  'worklet';
  const at = 14 + finger * 8, x = v[at], y = v[at + 1];
  const p = (i: number) => `${r(x + (v[at + i * 2] - x) * long)} ${r(y + (v[at + i * 2 + 1] - y) * long)}`;
  return `M${p(0)}C${p(1)} ${p(2)} ${p(3)}`;
}
export function thumbPath(v: readonly number[]): string {
  'worklet';
  return `M${r(v[46])} ${r(v[47])}Q${r(v[48])} ${r(v[49])} ${r(v[50])} ${r(v[51])}`;
}

/** Half tones above the do of the exercise. */
const DEGREES: Record<number, { name: string; pose: Pose }> = {
  0: { name: 'דו', pose: 'do' }, 2: { name: 'רה', pose: 're' }, 4: { name: 'מי', pose: 'mi' }, 5: { name: 'פה', pose: 'fa' },
  // The lowered notes of the minor scale.
  3: { name: 'מי במול', pose: 'mi' }, 8: { name: 'לה במול', pose: 'la' }, 10: { name: 'סי במול', pose: 'si' },
  7: { name: 'סול', pose: 'sol' }, 9: { name: 'לה', pose: 'la' }, 11: { name: 'סי', pose: 'si' },
};
export const degree = (halfTones: number) => DEGREES[((halfTones % 12) + 12) % 12] ?? null;

/** Exercises that have a do of their own: how many notes one round has, and which of them is the do. */
const SCALE_ROUNDS: Record<string, [number, number]> = {
  five: [9, 0], arpeggio: [7, 0], jumps: [3, 0], hum: [9, 0], cool: [5, 4], ladder: [999, 0], scale8: [15, 0], minor5: [9, 0], down: [5, 4], top: [5, 0], runs: [9, 0],
};
/** The do of the round this note belongs to, or null when the exercise has none. */
export function homeNote(exercise: string | null, targets: readonly number[], index: number): number | null {
  const r = exercise ? SCALE_ROUNDS[exercise] : undefined;
  return r ? targets[Math.floor(index / r[0]) * r[0] + r[1]] ?? null : null;
}

/** The hands drawn next to each exercise. */
export const SIGNS: Record<string, Pose[]> = {
  match: ['sol'], five: ['do', 're', 'mi', 'fa', 'sol'], arpeggio: ['do', 'mi', 'sol'], jumps: ['do', 'sol', 'do'],
  long: ['mi'], steady: ['ok'], swell: ['down', 'open', 'down'], siren: ['down', 'mi', 'up'], range: ['do', 'si'],
  hum: ['do', 're', 'mi'], straw: ['do', 'up', 'do'], cool: ['sol', 'mi', 'do'], starts: ['si', 'si', 'si'], ladder: ['do', 'mi', 'do'], scale8: ['do', 'mi', 'sol', 'si'], minor5: ['do', 're', 'mi'],
  down: ['sol', 'mi', 'do'], top: ['do', 'mi', 'sol'], vowels: ['mi', 'open', 'fa'], twang: ['open', 'ok'], wave: ['mi', 'la'], runs: ['do', 'mi', 'sol', 'mi'], echo: ['open', 'mi', 'sol'], ear: ['up', 'down'],
};
