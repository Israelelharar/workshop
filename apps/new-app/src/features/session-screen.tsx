import { useEffect, useMemo, useState } from 'react';
import { Linking, StyleSheet, Text, useWindowDimensions, View } from 'react-native';
import Animated, { useAnimatedStyle, useReducedMotion, useSharedValue, withTiming } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import Svg from 'react-native-svg';

import { Boxes, Raise, VoiceLine, windowFor, type Target } from '@/ui/charts';
import { Hand, HandLoop } from '@/ui/hand';
import { degree, SIGNS, type Pose } from '@/ui/hand-poses';
import { Button, Loading, Screen, T, Word } from '@/ui/kit';
import { font, GUTTER, useTheme } from '@/ui/theme';
import { SKILLS } from '@/voice/coach';
import type { Report } from '@/voice/analyze';
import type { Exercise, ExerciseRound } from '@/voice/exercises';
import { median } from '@/voice/music';

import { targetName } from './bits';
import { isLive } from './session-machine';
import { MAX_FREE_SECONDS, useSession, type Fault } from './use-session';

const FAULTS: Record<Fault, { title: string; text: string }> = {
  'mic-no': { title: 'צריך את המיקרופון', text: 'בלי מיקרופון אי אפשר לשמוע אותך. ההקלטות נשארות בטלפון שלך ולא נשלחות לאף אחד.' },
  'mic-blocked': { title: 'המיקרופון חסום', text: 'צריך לאשר את המיקרופון בהגדרות, ואז לחזור לכאן.' },
  'mic-error': { title: 'המיקרופון לא עובד', text: 'אולי אפליקציה אחרת משתמשת בו, או שיש שיחה. כדאי לסגור אותה ולנסות שוב.' },
  left: { title: 'התרגיל נעצר', text: 'יצאת מהאפליקציה באמצע, אז ההקלטה בוטלה. אפשר להתחיל שוב.' },
  save: { title: 'לא הצלחתי לשמור', text: 'אולי אין מספיק מקום פנוי בטלפון. כדאי לפנות קצת מקום ולנסות שוב.' },
};
const TUNE_HOW = ['שומעים את המשפט עד הסוף.', 'שרים אותו על "נה" או עם המילים, בלי ליווי.', 'לא חייבים את אותו גובה: אוקטבה נמוך או גבוה יותר זה בסדר.'];
const FREE_HOW = ['לשיר בלי ליווי ובלי מוזיקה ברקע, אחרת אשמע גם אותם.', 'להחזיק את הטלפון במרחק כף יד מהפה.', 'ללחוץ על סיום כשגומרים.'];

type Props = { exercise: Exercise | null; /** saved instead of the exercise, for a part of a song */ code?: string; songId?: string | null; songTitle?: string; why?: string; rounds: ExerciseRound[]; mark?: (r: Report) => Report['mark']; /** one line above the title */ over?: string; onSaved: (id: string) => void };
export function SessionScreen({ exercise, code, songId = null, songTitle, why, rounds, mark, over, onSaved }: Props) {
  const { c } = useTheme();
  const s = useSession({ exercise: code ?? exercise?.id ?? null, songId, kind: exercise?.kind ?? (code ? 'notes' : 'free'), rounds, mark, onSaved });
  if (s.status === 'saving' || s.status === 'saved') return <Screen><View style={{ paddingTop: 60 }}><Loading text="מקשיב שוב ובודק" /></View></Screen>;
  if (isLive(s.status)) return <Stage s={s} exercise={exercise} rounds={rounds} title={exercise?.title ?? songTitle ?? 'שירה חופשית'} />;

  const f = s.fault ? FAULTS[s.fault] : null;
  const poses: Pose[] = f ? ['open'] : exercise ? SIGNS[exercise.id] ?? ['mi'] : ['mi', 'sol', 'up', 'sol'];
  return (
    <Screen back footer={<Button wide size="big" title={f ? 'לנסות שוב' : exercise ? 'להתחיל' : 'להתחיל לשיר'} onPress={s.start} />}>
      <View style={{ marginTop: -46 }}>
        <Raise style={{ alignSelf: 'flex-end', marginEnd: -6 }}><HandLoop poses={poses} alive scale={1.45} arm={62} /></Raise>
        <View style={{ height: 6, backgroundColor: c.ink, marginHorizontal: -GUTTER }} />
      </View>
      {f ? (
        <View role="alert" style={{ gap: 10 }}>
          <T size="huge">{f.title}</T><T>{f.text}</T>
          {s.fault === 'mic-blocked' && process.env.EXPO_OS !== 'web' ? <Button title="לפתוח הגדרות" kind="line" onPress={() => { Linking.openSettings(); }} /> : null}
        </View>
      ) : (
        <>
          <View style={{ gap: 6 }}>
            {over ? <T size="small">{over}</T> : null}
            <T size="huge" role="heading">{exercise?.title ?? songTitle ?? 'לשיר מה שרוצים'}</T>
            <T>{exercise?.why ?? why ?? 'שרים קטע מכל שיר, עד 6 דקות. בסוף אגיד מה היה מדויק, מה פחות, ומה לתרגל.'}</T>
          </View>
          <View style={{ gap: 10 }}>
            {(exercise?.how ?? (code ? TUNE_HOW : FREE_HOW)).map((x, i) => <View key={x} style={{ flexDirection: 'row', gap: 14 }}><T size="big" style={{ width: 20 }}>{i + 1}</T><T style={{ flex: 1, paddingTop: 9 }}>{x}</T></View>)}
          </View>
          {exercise?.avoid ? <View><T size="strong">מה לא לעשות</T><T>{exercise.avoid}</T></View> : null}
          {exercise && exercise.kind !== 'siren' && exercise.kind !== 'range' ? <T size="small" tone="soft">אפשר לשיר אוקטבה נמוך או גבוה יותר. זה נחשב אותו צליל. {SKILLS[exercise.skill].title}: זה מה שנמדד כאן.</T> : null}
        </>
      )}
    </Screen>
  );
}

type Session = ReturnType<typeof useSession>;
type Feel = 'free' | 'low' | 'high' | 'right';

/** The whole screen is the lesson: the hand stands where the voice is, and the ground says low, high or exactly. */
function Stage({ s, exercise, rounds, title }: { s: Session; exercise: Exercise | null; rounds: ExerciseRound[]; title: string }) {
  const { c, dark } = useTheme();
  const inset = useSafeAreaInsets(), win = useWindowDimensions();
  const w = Math.min(win.width, 760), singing = s.status === 'singing', now = rounds[s.round], live = s.live, blind = !!now?.hide;
  const [stage, setStage] = useState(0);

  const span = now && !now.open ? now.sing : 7;
  const from = now && !now.open ? s.roundFrom : Math.max(s.roundFrom, live.now - span * 0.8);
  const guide = useGuide(s, now);
  const heard = useMemo(() => live.points.filter((p) => p.t >= from), [live.points, from]);
  const voice = singing ? live.midi : null;

  // The singer may be an octave away: the boxes follow the voice.
  const all = useMemo(() => now?.targets ?? [], [now]);
  const octave = voice !== null && all.length ? Math.round((voice - median(all)) / 12) * 12 : 0;
  const near = voice === null || !all.length ? null : all.reduce((a, b) => (Math.abs(b + octave - voice) < Math.abs(a + octave - voice) ? b : a));
  const recent = heard.slice(-6).filter((p) => p.midi !== null).map((p) => p.midi!);
  const off = near === null || recent.length < 4 ? null : (median(recent) - near - octave) * 100;
  const feel = useSteady<Feel>(blind || off === null ? 'free' : Math.abs(off) <= 18 ? 'right' : off < 0 ? 'low' : 'high');

  const home = all.length > 2 ? all[0] : null;
  const boxes = useMemo<Target[]>(() => {
    const each = span / Math.max(1, all.length);
    // Notes of a tune have their own lengths, all others share the time.
    const s = now?.starts, whole = s && now ? now.guide.reduce((t, g) => t + g.dur + (g.gap ?? 0), 0) : 0, k = s ? (span * 0.86) / Math.max(whole, s[s.length - 1] + 0.4) : 0;
    return all.map((midi, i) => {
      const a = from + (s ? s[i] * k : i * each), b = s ? from + Math.min(span, (s[i + 1] ?? Math.max(whole, s[i] + 0.4)) * k) : a + each;
      const mine = heard.filter((p) => p.t >= a && p.t < b && p.midi !== null).map((p) => p.midi!);
      return { midi: midi + octave, from: a, to: b, name: targetName(exercise?.id ?? null, all, i), hit: singing ? mine.length >= 3 && Math.abs(median(mine) - midi - octave) < 0.3 : guide.index >= i && all.length > 1 };
    });
  }, [all, span, from, heard, octave, singing, exercise, guide.index, now]);

  const [lo, hi] = useMemo(() => windowFor(all.length ? all.map((m) => m + octave) : heard.flatMap((p) => (p.midi === null ? [] : [p.midi]))), [all, octave, heard]);
  const room = Math.max(120, stage), x = (t: number) => 12 + ((t - from) / span) * (w - 24), y = (m: number) => 96 + ((hi - m) / (hi - lo)) * (room - 170);
  const mid = singing ? voice : guide.midi;
  const pose: Pose = !singing ? guide.pose : home !== null && near !== null ? degree(near - home)?.pose ?? 'mi' : feel === 'right' ? 'ok' : feel === 'low' ? 'up' : feel === 'high' ? 'down' : 'mi';

  const ground = feel === 'low' ? c.low : feel === 'high' ? c.high : c.ground;
  const hint = !singing ? 'להקשיב...' : feel === 'right' ? 'בדיוק' : feel === 'low' ? (off !== null && off < -60 ? 'למעלה' : 'טיפה למעלה') : feel === 'high' ? (off !== null && off > 60 ? 'למטה' : 'טיפה למטה') : now?.say ?? 'שומע אותך';
  const passed = live.now - s.roundFrom, left = now && !now.open ? Math.max(0, Math.ceil(now.sing - passed)) : null;
  // In the dark look the ground stays ink, and the colour goes to the hand and the words.
  const ink = dark ? (feel === 'low' ? c.low : feel === 'high' ? c.high : c.ink) : c.ink;

  return (
    <Ground color={dark ? c.ground : ground}>
      <View style={{ flex: 1, width: '100%', maxWidth: 760, alignSelf: 'center' }}>
        <View style={{ paddingTop: inset.top + 18, paddingHorizontal: GUTTER, minHeight: inset.top + 206 }}>
          <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' }}>
            <T size="small" style={{ flexShrink: 1 }}>{rounds.length > 1 ? `סיבוב ${s.round + 1} מתוך ${rounds.length}` : title}</T>
            <T size="big" style={{ fontVariant: ['tabular-nums'] }} accessibilityLabel={left !== null ? `נשארו ${left} שניות` : undefined}>{!singing ? ' ' : left !== null ? left : clock(passed)}</T>
          </View>
          <View aria-live="polite"><T size="giant" numberOfLines={2} adjustsFontSizeToFit style={{ color: ink }}>{hint}</T></View>
        </View>
        <View style={{ flex: 1, direction: 'ltr', overflow: 'hidden', borderBottomWidth: 6, borderColor: ink }} onLayout={(e) => setStage(Math.round(e.nativeEvent.layout.height))} role="img" accessibilityLabel="היד נמצאת בגובה של הקול. מה שהיא מראה כתוב למעלה במילים.">
          {stage ? <>
            {blind ? null : <Boxes targets={boxes} x={x} y={y} height={Math.min(34, ((room - 170) / (hi - lo)) * 1.4)} />}
            {blind ? null : <Svg width={w} height={room} style={StyleSheet.absoluteFill}><VoiceLine points={heard} x={x} y={y} swing={12} color={ink} cut={dark ? c.ground : ground} /></Svg>}
            <LiveHand x={singing ? x(Math.max(from, live.now)) : x(from + guide.part * span)} y={mid === null || blind ? null : y(mid)} low={room - 90} pose={blind ? (singing ? 'mi' : 'open') : pose} color={ink} cut={dark ? c.ground : ground} arm={(room + 200) / 0.95} />
          </> : null}
        </View>
        <View style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingHorizontal: GUTTER, paddingTop: 12, paddingBottom: inset.bottom + 14, minHeight: 84 }}>
          {singing && (!now || now.open) ? <Button title="סיום" size="big" onPress={s.stop} /> : <View />}
          <Word title="ביטול" onPress={s.cancel} />
        </View>
        {!now && passed > MAX_FREE_SECONDS - 30 ? <Text style={{ position: 'absolute', bottom: 90, alignSelf: 'center', fontFamily: font.bold, color: c.ink }}>עוד רגע ההקלטה נגמרת. עד 6 דקות.</Text> : null}
      </View>
    </Ground>
  );
}

const clock = (t: number) => `${Math.floor(Math.max(0, t) / 60)}:${String(Math.floor(Math.max(0, t) % 60)).padStart(2, '0')}`;

function Ground({ color, children }: { color: string; children: React.ReactNode }) {
  const v = useSharedValue(color);
  useEffect(() => { v.set(withTiming(color, { duration: 220 })); }, [color, v]);
  const style = useAnimatedStyle(() => ({ backgroundColor: v.value }));
  return <Animated.View style={[{ flex: 1 }, style]}>{children}</Animated.View>;
}

/** The hand rests low when nobody sings, and rises to the voice. */
function LiveHand({ x, y, low, pose, color, cut, arm }: { x: number; y: number | null; low: number; pose: Pose; color: string; cut: string; arm: number }) {
  const S = 0.95, calm = useReducedMotion();
  const px = useSharedValue(x), py = useSharedValue(y ?? low);
  useEffect(() => { px.set(withTiming(x, { duration: 110 })); }, [x, px]);
  useEffect(() => { py.set(withTiming(y ?? low, { duration: calm ? 60 : y === null ? 420 : 110 })); }, [y, low, calm, py]);
  // The ribbon leaves the hand at the back of the palm.
  const style = useAnimatedStyle(() => ({ transform: [{ translateX: px.value - 58 * S }, { translateY: py.value - 120 * S }] }));
  return <Animated.View pointerEvents="none" style={[{ position: 'absolute', left: 0, top: 0 }, style]}><Hand pose={pose} scale={S} arm={arm} color={color} cut={cut} /></Animated.View>;
}

/** A feeling is shown for at least half a second, so the ground never flickers. */
function useSteady<V>(value: V): V {
  const [shown, set] = useState({ value, at: 0 });
  useEffect(() => {
    if (value === shown.value) return;
    const t = setTimeout(() => set({ value, at: Date.now() }), Math.max(120, 500 - (Date.now() - shown.at)));
    return () => clearTimeout(t);
  }, [value, shown]);
  return shown.value;
}

/** While the guide plays, the teacher shows each note with the hand. */
function useGuide(s: Session, now: ExerciseRound | undefined) {
  const [t, setT] = useState(-1);
  const at = s.status === 'listening' ? s.guideAt : null;
  useEffect(() => {
    if (at === null) return;
    const id = setInterval(() => setT((Date.now() - at) / 1000), 60);
    return () => { clearInterval(id); setT(-1); };
  }, [at]);
  const idle = { index: -1, midi: null as number | null, pose: 'open' as Pose, part: 0.42 };
  if (!now || at === null || t < 0) return idle;
  const total = now.guide.reduce((a, g) => a + g.dur + (g.gap ?? 0), 0);
  let run = 0;
  for (let i = 0; i < now.guide.length; i++) {
    const g = now.guide[i], len = g.dur + (g.gap ?? 0);
    if (t < run + len || i === now.guide.length - 1) {
      const k = Math.min(1, (t - run) / g.dur), midi = g.to === undefined ? g.midi : g.midi + (g.to - g.midi) * (0.5 - 0.5 * Math.cos(Math.PI * k));
      const sign = now.targets.length > 2 ? degree(g.midi - now.targets[0])?.pose : undefined;
      return { index: i, midi, pose: sign ?? (g.to !== undefined ? (g.to > g.midi ? 'up' : 'down') : 'mi') as Pose, part: now.guide.length === 1 ? 0.42 : Math.min(0.98, (i + 0.5) / now.guide.length || t / total) };
    }
    run += len;
  }
  return idle;
}
