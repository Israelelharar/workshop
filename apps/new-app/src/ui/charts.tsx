/** Everything measured is drawn with the same two things: the hand, and the ribbon it leaves in the air. Time runs left to right, as in sheet music, also in Hebrew. */
import { memo, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { Pressable, Text, View, type LayoutChangeEvent } from 'react-native';
import Animated, { Easing, useAnimatedProps, useAnimatedStyle, useReducedMotion, useSharedValue, withDelay, withTiming } from 'react-native-reanimated';
import Svg, { Circle, Ellipse, G, Path } from 'react-native-svg';

import type { DayStat } from '@/data/stats';
import { noteName } from '@/voice/music';
import type { TracePoint } from '@/voice/trace';
import { withoutSilence, zigzag } from '@/voice/zigzag';

import { Hand } from './hand';
import { T } from './kit';
import { font, useTheme } from './theme';

const APath = Animated.createAnimatedComponent(Path);

export function useWidth() {
  const [w, setW] = useState(0);
  return [w, (e: LayoutChangeEvent) => setW(Math.round(e.nativeEvent.layout.width))] as const;
}

// ---------------------------------------------------------------- the ribbon
/** The voice: a zigzag with a note head where every phrase begins. `cut` is the ground behind it, so it also reads on top of the hand and of a filled note. */
export function VoiceLine({ points, x, y, tooth = 4, swing = 12, width = 2.5, color, cut }: { points: readonly TracePoint[]; x: (t: number) => number; y: (m: number) => number; tooth?: number; swing?: number; width?: number; color?: string; cut?: string }) {
  const { c } = useTheme();
  const { line, heads } = zigzag(points, { x, y, tooth, swing }), ink = color ?? c.ink, r = 4 + swing * 0.36;
  if (!line) return null;
  const at = (h: { x: number; y: number }) => `translate(${h.x.toFixed(1)} ${h.y.toFixed(1)}) rotate(-22)`;
  return (
    <G>
      <Path d={line} fill="none" stroke={cut ?? c.ground} strokeWidth={width + 5} strokeLinejoin="round" strokeLinecap="round" />
      {heads.map((h, i) => <Ellipse key={i} transform={at(h)} rx={r + 2.5} ry={r * 0.7 + 2.5} fill={cut ?? c.ground} />)}
      <Path d={line} fill="none" stroke={ink} strokeWidth={width} strokeLinejoin="round" strokeLinecap="round" />
      {heads.map((h, i) => <Ellipse key={i} transform={at(h)} rx={r} ry={r * 0.7} fill={ink} />)}
    </G>
  );
}
/** White, with an ink edge, so it is seen on every ground. */
export function Ribbon({ d, width = 10, edge }: { d: string; width?: number; edge?: string }) {
  const { c, dark } = useTheme();
  return (
    <G>
      <Path d={d} fill="none" stroke={edge ?? (dark ? c.ground : c.ink)} strokeWidth={width + 6} strokeLinejoin="round" strokeLinecap="round" />
      <Path d={d} fill="none" stroke={c.paper} strokeWidth={width} strokeLinejoin="round" strokeLinecap="round" />
    </G>
  );
}
/** A ribbon that is pulled out from its beginning. `part` 0-1 of `length`. */
export function PulledRibbon({ d, length, part, width }: { d: string; length: number; part: number; width: number }) {
  const { c, dark } = useTheme();
  const calm = useReducedMotion(), at = useSharedValue(calm ? part : 0);
  useEffect(() => { at.set(calm ? part : withDelay(200, withTiming(part, { duration: 1100, easing: Easing.inOut(Easing.cubic) }))); }, [part, calm, at]);
  const props = useAnimatedProps(() => ({ strokeDashoffset: length * (1 - at.value) }));
  const edge = dark ? c.ground : c.ink;
  return (
    <>
      <Path d={d} fill="none" stroke={c.ink} strokeWidth={width + 6} strokeLinejoin="round" />
      <Path d={d} fill="none" stroke={c.ground} strokeWidth={width} strokeLinejoin="round" />
      <APath animatedProps={props} d={d} fill="none" stroke={edge} strokeWidth={dark ? 0 : width + 6} strokeDasharray={[length, length]} strokeLinejoin="round" />
      <APath animatedProps={props} d={d} fill="none" stroke={c.paper} strokeWidth={width} strokeDasharray={[length, length]} strokeLinejoin="round" />
    </>
  );
}

/** Which notes the picture shows: enough for the voice and the targets, at least 10 half tones. */
export function windowFor(midis: readonly number[]): [number, number] {
  if (!midis.length) return [52, 66];
  let lo = Math.min(...midis) - 1.5, hi = Math.max(...midis) + 1.5;
  const miss = 10 - (hi - lo);
  if (miss > 0) { lo -= miss / 2; hi += miss / 2; }
  return [lo, hi];
}

export type Target = { from: number; to: number; midi: number; name: string; /** sung in place */ hit?: boolean };
/** The notes to sing: frames that the ribbon has to pass through, each with its name on top. A note that was sung in place is filled. */
export function Boxes({ targets, x, y, height, quiet }: { targets: readonly Target[]; x: (t: number) => number; y: (m: number) => number; height: number; /** without a frame: pale until it is sung in place */ quiet?: boolean }) {
  const { c } = useTheme();
  return <>{targets.map((t, i) => {
    const left = x(t.from) + 1.5, w = Math.max(10, x(t.to) - x(t.from) - 3), top = y(t.midi) - height / 2;
    return (
      <View key={i}>
        <Text allowFontScaling={false} numberOfLines={1} style={{ position: 'absolute', left: left - 12, width: Math.min(w, 110) + 24, top: top - 25, textAlign: 'center', fontFamily: font.poster, fontSize: 22, lineHeight: 25, includeFontPadding: false, color: c.ink }}>{t.name}</Text>
        <View style={{ position: 'absolute', left, width: w, top, height, borderWidth: quiet ? 0 : 3, borderColor: c.ink, backgroundColor: t.hit ? c.ink : quiet ? c.faint : 'transparent' }} />
      </View>
    );
  })}</>;
}

const NAMES_W = 40, NATURAL = [0, 2, 4, 5, 7, 9, 11];
type RowProps = { points: readonly TracePoint[]; targets: readonly Target[]; spots: readonly { t: number }[]; from: number; to: number; lo: number; hi: number; width: number; height: number; names: readonly number[]; now: number | null; onSeek: (t: number) => void };
/** One line of the page. Under it a faint line for every natural note, as in sheet music. */
const TakeRow = memo(function TakeRow({ points, targets, spots, from, to, lo, hi, width, height, names, now, onSeek }: RowProps) {
  const { c } = useTheme();
  const left = names.length ? NAMES_W : 0, room = width - left, top = targets.length ? 34 : 18;
  const x = (t: number) => 12 + ((t - from) / (to - from)) * (room - 24), y = (m: number) => top + ((hi - m) / (hi - lo)) * (height - top - 18);
  const box = Math.min(24, ((height - 44) / (hi - lo)) * 1.6);
  return (
    <View style={{ height, flexDirection: 'row' }}>
      {names.length ? <View style={{ width: left, height }}>{names.map((m) => <Text key={m} allowFontScaling={false} style={{ position: 'absolute', left: 0, top: y(m) - 11, height: 22, lineHeight: 22, fontSize: 20, includeFontPadding: false, fontFamily: font.poster, color: c.soft }}>{noteName(m, false)}</Text>)}</View> : null}
      <Pressable accessible={false} tabIndex={-1} onPress={(e) => onSeek(Math.max(from, Math.min(to, from + ((e.nativeEvent.locationX - 12) / (room - 24)) * (to - from))))}>
        <View style={{ width: room, height, overflow: 'hidden' }} pointerEvents="none">
          <Svg width={room} height={height} style={{ position: 'absolute', left: 0, top: 0 }}>
            {names.map((m) => <Path key={m} d={`M0 ${y(m)}H${room}`} stroke={c.faint} strokeWidth={2} />)}
            <Path d={`M0 ${height - 2}H${room}`} stroke={c.ink} strokeWidth={3} />
          </Svg>
          <Boxes quiet targets={targets} x={x} y={y} height={box} />
          <Svg width={room} height={height}>
            <VoiceLine points={points} x={x} y={y} swing={targets.length ? 7 : 9} />
            {spots.map((p, i) => <Path key={i} d={`M${x(p.t)} ${height - 18}l8 14h-16z`} fill={c.ink} />)}
            {now !== null ? <G><Path d={`M${x(now)} 4V${height - 4}`} stroke={c.ink} strokeWidth={4} /><Circle cx={x(now)} cy={8} r={8} fill={c.ink} /></G> : null}
          </Svg>
          <Text allowFontScaling={false} style={{ position: 'absolute', right: 2, bottom: 5, fontFamily: font.medium, fontSize: 12, lineHeight: 15, color: c.soft }}>{clock(to)}</Text>
        </View>
      </Pressable>
    </View>
  );
});
const clock = (t: number) => `${Math.floor(t / 60)}:${String(Math.floor(t % 60)).padStart(2, '0')}`;

/** A whole recording, written in lines from top to bottom like a page of music, so nothing hides at the side. Touching it plays from there. */
export function TakeGraph({ points, targets, to, now, spots, onSeek }: { points: readonly TracePoint[]; targets: readonly Target[]; to: number; now?: number; spots: readonly { t: number }[]; onSeek: (t: number) => void }) {
  const [w, onLayout] = useWidth();
  const seek = useRef(onSeek);
  useEffect(() => { seek.current = onSeek; });
  const [press] = useState(() => (t: number) => seek.current(t));
  const { rows, lo, hi, height, names } = useMemo(() => {
    const sung = points.flatMap((p) => (p.midi === null ? [] : [p.midi])), [lo, hi] = windowFor([...sung, ...targets.map((t) => t.midi)]);
    // An exercise has one line for each round. Everything else is cut into equal lines.
    const starts = targets.filter((t, i) => !i || t.from - targets[i - 1].to > 0.35).map((t) => Math.max(0, t.from - 0.3));
    const lines = Math.max(1, Math.min(7, Math.ceil(to / 7))), rounds = starts.length > 1 && starts.length <= 7;
    const each = rounds ? Math.max(...starts.map((s, i) => (starts[i + 1] ?? to) - s)) : to / lines;
    const rows = Array.from({ length: rounds ? starts.length : lines }, (_, i) => {
      const from = rounds ? starts[i] : i * each, end = rounds ? starts[i + 1] ?? to : from + each, inside = <P extends { t: number }>(list: readonly P[]) => list.filter((p) => p.t >= from && p.t < end);
      return { from, to: from + each, points: inside(points), spots: inside(spots), targets: targets.filter((t) => t.to > from + 0.05 && t.from < end - 0.05) };
    }).filter((r) => r.targets.length || r.points.some((p) => p.midi !== null)); // a line of silence says nothing
    const height = targets.length ? 168 : Math.round(Math.max(104, Math.min(170, (hi - lo) * 7)));
    // Names only of notes without a sharp, and never closer than a line of text.
    const apart = 22 / ((height - 36) / (hi - lo)), names: number[] = [];
    if (!targets.length) for (let m = Math.ceil(lo + 0.5); m <= hi - 0.5; m++) if (NATURAL.includes(((m % 12) + 12) % 12) && (!names.length || m - names[names.length - 1] >= apart)) names.push(m);
    return { rows, lo, hi, height, names };
  }, [points, targets, to, spots]);
  return (
    <View onLayout={onLayout} style={{ direction: 'ltr', gap: 14 }} role="img" accessibilityLabel="הקו של הקול: למעלה גבוה, למטה נמוך, משמאל לימין לפי הזמן, שורה אחרי שורה">
      {w > 0 ? rows.map((r, i) => <TakeRow key={r.from} {...r} lo={lo} hi={hi} width={w} height={height} names={names} now={now !== undefined && now > 0 && now >= r.from && now < (rows[i + 1]?.from ?? to + 1) ? now : null} onSeek={press} />) : null}
    </View>
  );
}
/** The same recording, small and whole: only its shape, without the silences. */
export function TakeShape({ points, height = 90 }: { points: readonly TracePoint[]; height?: number }) {
  const [w, onLayout] = useWidth();
  const sung = useMemo(() => withoutSilence(points), [points]);
  const end = Math.max(2, sung[sung.length - 1]?.t ?? 0), [lo, hi] = useMemo(() => windowFor(sung.map((p) => p.midi!)), [sung]);
  return <View onLayout={onLayout} style={{ height, direction: 'ltr' }} aria-hidden>{w ? <Svg width={w} height={height}><VoiceLine points={sung} x={(t) => 18 + (t / end) * (w - 32)} y={(m) => 16 + ((hi - m) / (hi - lo)) * (height - 32)} swing={11} /></Svg> : null}</View>;
}

// ---------------------------------------------------------------- progress
/** Raised arms, as high as the time that was practised. */
export function ArmsChart({ days, goal }: { days: DayStat[]; goal: number }) {
  const { c } = useTheme();
  const [w, onLayout] = useWidth();
  const H = 210, floor = H - 28, top = Math.max(goal * 1.15, ...days.map((d) => d.minutes), 1), few = days.length <= 7;
  const step = w / days.length, wide = few ? 17 : Math.max(3, step * 0.55), y = (m: number) => floor - (m / top) * (floor - 40);
  return (
    <View onLayout={onLayout} role="img" accessibilityLabel={`דקות תרגול: ${days.filter((d) => d.minutes > 0).map((d) => `${d.label} ${Math.round(d.minutes)}`).join(', ') || 'עוד אין'}. היעד ${goal} דקות ביום`} style={{ height: H, direction: 'ltr' }}>
      {w > 0 ? (
        <>
          <Svg width={w} height={H}>
            <Path d={`M0 ${y(goal)}H${w}`} stroke={c.ink} strokeWidth={3} strokeDasharray="10 8" />
            <Path d={`M0 ${floor}H${w}`} stroke={c.ink} strokeWidth={5} />
            {days.map((d, i) => { const x = i * step + step / 2, h = Math.max(0, floor - y(d.minutes)); return d.minutes > 0 ? <G key={d.day}><Path d={`M${x - wide / 2} ${floor - h}L${x + wide / 2} ${floor - h}L${x + wide * 0.75} ${floor}L${x - wide * 0.75} ${floor}Z`} fill={c.ink} />{few ? null : <Circle cx={x} cy={floor - h} r={wide * 0.75} fill={c.ink} />}</G> : null; })}
          </Svg>
          {few ? days.map((d, i) => d.minutes > 0 ? <Hand key={d.day} pose={d.minutes >= goal ? 'ok' : 'do'} scale={0.44} style={{ position: 'absolute', left: i * step + step / 2 - 62 * 0.44, top: y(d.minutes) - 136 * 0.44 - 3 }} /> : null) : null}
          {days.map((d, i) => few || i % 6 === 5 ? <Text key={d.day} allowFontScaling={false} style={{ position: 'absolute', width: 50, left: i * step + step / 2 - 25, top: floor + 4, textAlign: 'center', fontFamily: font.poster, fontSize: 21, lineHeight: 24, color: c.ink }}>{d.label}</Text> : null)}
        </>
      ) : null}
    </View>
  );
}

/** Scores in their order, as one ribbon. */
export function ScoreRibbon({ points }: { points: number[] }) {
  const { c } = useTheme();
  const [w, onLayout] = useWidth();
  const H = 170, x = (i: number) => 14 + (points.length === 1 ? 0.5 : i / (points.length - 1)) * (w - 76), y = (v: number) => 16 + ((100 - v) / 100) * (H - 32);
  const last = points[points.length - 1];
  return (
    <View onLayout={onLayout} role="img" accessibilityLabel={`הציונים לפי הסדר: ${points.join(', ')}`} style={{ height: H, direction: 'ltr' }}>
      {w > 0 ? <>
        <Svg width={w} height={H}><Path d={`M0 ${y(0) + 10}H${w}`} stroke={c.ink} strokeWidth={5} /><Ribbon width={9} d={points.map((v, i) => `${i ? 'L' : 'M'}${x(i)} ${y(v)}`).join('')} /></Svg>
        <Text allowFontScaling={false} style={{ position: 'absolute', left: x(points.length - 1) + 14, top: Math.max(0, y(last) - 24), fontFamily: font.poster, fontSize: 46, lineHeight: 47, color: c.ink }}>{last}</Text>
      </> : null}
    </View>
  );
}

/** The four skills are the four fingers. They grow with the scores. */
const FINGERS = [{ k: 'pitch', x: -32, y: -114 }, { k: 'steady', x: -6, y: -126 }, { k: 'breath', x: 27, y: -120 }, { k: 'volume', x: 54, y: -96 }] as const;
export function SkillHand({ levels, names }: { levels: Record<'pitch' | 'steady' | 'breath' | 'volume', number | null>; names: Record<'pitch' | 'steady' | 'breath' | 'volume', string> }) {
  const [w, onLayout] = useWidth();
  const scale = Math.min(2.15, w / 178), grow = (v: number | null) => 0.42 + 0.58 * ((v ?? 0) / 100);
  return (
    <View onLayout={onLayout} accessible role="img" accessibilityLabel={FINGERS.map((f) => `${names[f.k]}: ${levels[f.k] ?? 'עוד לא נמדד'}`).join(', ')} style={{ gap: 20 }}>
      {w ? <Hand pose="open" scale={scale} arm={44} fingers={FINGERS.map((f) => grow(levels[f.k]))} style={{ alignSelf: 'center', marginTop: -10 * scale }} /> : null}
      {/* The fingers stand from left to right, so the words do too. */}
      <View style={{ flexDirection: 'row', direction: 'ltr', justifyContent: 'space-between' }}>
        {FINGERS.map((f) => <View key={f.k} style={{ alignItems: 'center', flex: 1 }}><T size="big">{levels[f.k] ?? '?'}</T><T size="small">{names[f.k]}</T></View>)}
      </View>
    </View>
  );
}

/** Every half tone of the human voice is a bar. The ones you reached stand up, and their ends carry their names. */
export function RangeRibbon({ low, high }: { low: number; high: number }) {
  const { c } = useTheme();
  const [w, onLayout] = useWidth();
  const A = 36, B = 84, H = 92, from = Math.round(low), to = Math.max(from, Math.round(high));
  const step = w / (B - A + 1), mid = (m: number) => (Math.max(A, Math.min(B, m)) - A + 0.5) * step;
  // The two names stand under the ends of the range, but never on top of each other.
  const wide = 104, a0 = mid(from) - wide / 2, b0 = mid(to) - wide / 2, push = Math.max(0, wide + 4 - (b0 - a0)) / 2;
  const a = Math.max(0, Math.min(w - wide * 2 - 4, a0 - push)), b = Math.min(w - wide, Math.max(a + wide + 4, b0 + push));
  const name = (m: number, left: number) => <Text maxFontSizeMultiplier={1} numberOfLines={1} style={{ position: 'absolute', left, width: wide, top: H + 26, textAlign: 'center', fontFamily: font.poster, fontSize: 30, lineHeight: 34, includeFontPadding: false, color: c.ink }}>{noteName(m)}</Text>;
  return (
    <View accessible accessibilityLabel={`הטווח שלך: מ${noteName(low)} עד ${noteName(high)}`} onLayout={onLayout} style={{ height: H + 64, direction: 'ltr' }}>
      {w ? <>
        <Svg width={w} height={H + 28}>
          {Array.from({ length: B - A + 1 }, (_, i) => A + i).map((m) => {
            const mine = m >= from && m <= to, k = to > from ? (m - from) / (to - from) : 0.5;
            // The middle of the range is where it is easiest to sing, so it stands tallest.
            const tall = mine ? 46 + 42 * Math.sin(Math.PI * k) : m % 12 === 0 ? 20 : 10;
            return <Path key={m} d={`M${mid(m)} ${H}V${H - tall}`} stroke={mine ? c.ink : c.soft} strokeWidth={Math.max(3, step * (mine ? 0.68 : 0.36))} />;
          })}
          <Path d={`M0 ${H + 2}H${w}`} stroke={c.ink} strokeWidth={4} />
          <Path d={`M${mid(from)} ${H + 2}L${a + wide / 2} ${H + 24}M${mid(to)} ${H + 2}L${b + wide / 2} ${H + 24}`} stroke={c.ink} strokeWidth={3} />
        </Svg>
        {name(low, a)}{name(high, b)}
      </> : null}
    </View>
  );
}
/** One skill in one recording. */
export function SkillLine({ label, value }: { label: string; value: number }) {
  const { c } = useTheme();
  return (
    <View accessible accessibilityLabel={`${label}: ${value}`} style={{ flexDirection: 'row', alignItems: 'center', gap: 12 }}>
      <T size="word" style={{ width: 62 }}>{label}</T>
      <View style={{ flex: 1, height: 4, backgroundColor: c.ink, justifyContent: 'center' }}><View style={{ width: `${Math.max(3, value)}%`, height: 18, backgroundColor: c.paper, borderWidth: 3, borderColor: c.ink }} /></View>
      <T size="mid" style={{ width: 46 }}>{value}</T>
    </View>
  );
}

// ---------------------------------------------------------------- a number that arrives
export function CountUp({ to, children }: { to: number; children: (n: number) => ReactNode }) {
  const calm = useReducedMotion();
  const [n, setN] = useState(calm ? to : 0);
  const raf = useRef(0);
  useEffect(() => {
    if (calm) return;
    const start = Date.now();
    const tick = () => { const k = Math.min(1, (Date.now() - start) / 800); setN(Math.round(to * (1 - (1 - k) ** 3))); if (k < 1) raf.current = requestAnimationFrame(tick); };
    raf.current = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf.current);
  }, [to, calm]);
  return <>{children(calm ? to : n)}</>;
}
/** Comes up from the edge of the screen, as an arm is raised. */
export function Raise({ children, from = 180, style }: { children: ReactNode; from?: number; style?: object }) {
  const calm = useReducedMotion(), y = useSharedValue(calm ? 0 : from);
  useEffect(() => { y.set(withTiming(0, { duration: calm ? 0 : 620, easing: Easing.out(Easing.back(1.2)) })); }, [calm, y]);
  const up = useAnimatedStyle(() => ({ transform: [{ translateY: y.value }] }));
  return <Animated.View style={[style, up]}>{children}</Animated.View>;
}
