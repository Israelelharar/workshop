import { Redirect, useRouter } from 'expo-router';
import { Pressable, useWindowDimensions, View } from 'react-native';
import Svg from 'react-native-svg';

import { getStudy } from '@/data/lesson-store';
import { useData } from '@/data/live';
import { dayKey, minutesOf, streak } from '@/data/stats';
import { getValue } from '@/data/store';
import { stepPath, stepTitle, TakeRow } from '@/features/bits';
import { PulledRibbon } from '@/ui/charts';
import { Hand } from '@/ui/hand';
import { Button, Loaded, Screen, Section, T, Word } from '@/ui/kit';
import { GUTTER } from '@/ui/theme';
import { tips } from '@/voice/coach';
import { levelOf } from '@/voice/programme';

/** Height of one loop of the ribbon. One step of the lesson lies in each loop. */
const LOOP = 72, RIB = 18, BELOW = 200;
/** After so many minutes of singing in one day the voice needs a rest (docs/research/voice-methods.md, part 4). */
const ENOUGH = 17;

/** The ribbon turns around the steps, down to the hand on the left. The last line always runs to the left, so an even number begins on the left. */
function ribbon(w: number, n: number): { d: string; length: number; toLeft: (i: number) => boolean } {
  const L = 22, R = w - 22, r = LOOP / 2, toLeft = (i: number) => (n - 1 - i) % 2 === 0;
  let x = toLeft(0) ? w + 20 : -20, d = `M${x} 16`, length = 0;
  for (let i = 0; i < n; i++) {
    const y = 16 + i * LOOP, last = i === n - 1, to = last ? L + 98 : toLeft(i) ? L + r : R - r;
    d += `H${to}`;
    length += Math.abs(to - x);
    x = to;
    if (!last) { d += `A${r} ${r} 0 0 ${toLeft(i) ? 0 : 1} ${to} ${y + LOOP}`; length += Math.PI * r; }
  }
  return { d, length, toLeft };
}

export default function Home() {
  const router = useRouter();
  const win = useWindowDimensions();
  const w = Math.min(win.width, 680);
  const data = useData(async () => { const [seen, study] = await Promise.all([getValue('seen-intro'), getStudy()]); return { seen: seen === '1', ...study }; });
  if (data.state === 'ready' && !data.value.seen) return <Redirect href="/welcome" />;

  return (
    <Screen still={data.state === 'ready' && !data.value.takes.length}>
      <Loaded data={data}>{({ profile, takes, songs, lesson: { steps, done, next, climb }, now }) => {
        const hour = new Date(now).getHours();
        const hello = hour < 5 ? 'לילה טוב' : hour < 12 ? 'בוקר טוב' : hour < 18 ? 'צהריים טובים' : 'ערב טוב';
        // On one line, as big as it goes. A long name moves to a second line.
        const greeting = `${hello}${profile.name ? `, ${profile.name}` : ''}`, big = Math.max(56, Math.min(80, (w - GUTTER * 2) / (greeting.length * 0.36)));
        const today = takes.filter((t) => dayKey(t.createdAt) === dayKey(now));
        const minutes = Math.round(minutesOf(today)), days = streak(takes, now), last = takes[0];
        const sung = today.reduce((t, x) => t + x.report.sungSeconds, 0) / 60;
        const main = last ? tips(last.report).find((t) => !t.good) : undefined;
        const { d, length, toLeft } = ribbon(w, steps.length), l = levelOf(climb.level);

        return (
          <>
            <View style={{ gap: 4 }}>
              <T size="giant" role="heading" maxFontSizeMultiplier={1} style={{ fontSize: big, lineHeight: big * 0.96 }}>{greeting}</T>
              <T size="small">{[`${minutes} מתוך ${profile.goalMinutes} דקות היום`, days > 1 ? `${days} ימים ברצף` : ''].filter(Boolean).join('. ')}</T>
              <Word title={climb.finished ? 'עברת את כל הרמות' : `רמה ${l.n}: ${l.name}`} onPress={() => router.navigate('/practice')} />
            </View>
            {sung >= ENOUGH ? <View style={{ gap: 4 }}><T size="mid">מספיק להיום</T><T>{`שרת היום ${Math.round(sung)} דקות. הקול מתחזק גם במנוחה, אז עדיף להמשיך מחר.`}</T></View> : null}
            <View style={{ marginHorizontal: -GUTTER, minHeight: 16 + LOOP * steps.length + BELOW }}>
              <View style={{ position: 'absolute', end: 0, top: 0, direction: 'ltr' }} aria-hidden>
                <Svg width={w} height={LOOP * steps.length + 20}><PulledRibbon d={d} length={length} part={done / steps.length} width={RIB} /></Svg>
              </View>
              {steps.map((p, i) => {
                const title = stepTitle(p.id, songs);
                return (
                  <Pressable key={p.id} role="button" accessibilityLabel={`${title}. ${p.done ? 'בוצע היום' : p.reason}`} onPress={() => router.push(stepPath(p.id, p.level))}
                    style={({ pressed }) => ({ position: 'absolute', top: 16 + RIB / 2 + 3 + i * LOOP, height: LOOP - RIB - 6, start: toLeft(i) ? GUTTER : 62, maxWidth: i >= steps.length - 2 ? w - 184 : w - 110, justifyContent: 'center', transform: [{ translateX: pressed ? -8 : 0 }] })}>
                    <T size="word" numberOfLines={1} style={{ lineHeight: 29 }}>{title}{p.done ? ' ✓' : ''}</T>
                    <T size="small" numberOfLines={1} style={{ lineHeight: 18, fontSize: 14 }}>{p.done ? 'בוצע היום' : p.reason}</T>
                  </Pressable>
                );
              })}
              {/* `end` and not `left`: Android turns left and right around in Hebrew, and the hand stood on the button. */}
              <Hand pose={next ? 'open' : 'ok'} alive scale={1.42} arm={96} style={{ position: 'absolute', end: 0, bottom: -14 }} />
              <View style={{ position: 'absolute', start: GUTTER, bottom: 24, maxWidth: w - 210, gap: 4 }}>
                {next ? <><Button title={done ? 'ממשיכים' : 'מתחילים'} size="big" onPress={() => router.push(stepPath(next.id, next.level))} /><Word title="לשיר חופשי" onPress={() => router.push('/sing')} /></>
                  : <><T size="mid">סיימת את האימון של היום</T><Button title="עוד תרגול" onPress={() => router.navigate('/practice')} /></>}
              </View>
            </View>
            {last ? (
              <Section title={main ? 'מה זוכרים מהפעם הקודמת' : 'הפעם הקודמת'}>
                {main ? <T>{main.title}. {main.todo ?? main.text}</T> : null}
                <View style={{ gap: 12 }}>{takes.slice(0, 3).map((t) => <TakeRow key={t.id} take={t} song={songs.find((x) => x.id === t.songId)?.title} />)}</View>
              </Section>
            ) : null}
            {last ? <Word title="הגרון כואב או עייף?" onPress={() => router.push('/care')} /> : null}
          </>
        );
      }}</Loaded>
    </Screen>
  );
}
