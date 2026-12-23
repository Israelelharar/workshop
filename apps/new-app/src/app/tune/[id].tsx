import { useLocalSearchParams, useRouter } from 'expo-router';
import { useEffect, useRef, useState } from 'react';
import { Pressable, View } from 'react-native';
import Svg, { Path } from 'react-native-svg';

import { playGuide, stopGuide } from '@/audio/guide';
import { getMelody, getStudy } from '@/data/lesson-store';
import { useData } from '@/data/live';
import { getValue, setValue } from '@/data/store';
import { useWidth } from '@/ui/charts';
import { say } from '@/ui/confirm';
import { Button, Failed, Loading, Pick, Say, Screen, Section, T, Word } from '@/ui/kit';
import { useTheme } from '@/ui/theme';
import { baseNote } from '@/voice/exercises';
import { rangeOf, roundOf, secondsOf, type MelodyNote } from '@/voice/melody';
import { noteName } from '@/voice/music';
import { firstSettings, mySong, partOf, SPEEDS, tuneById, type Settings, type Tune } from '@/voice/tunes';

type Loaded = { tune: Tune; own: string | null; set: Settings; best: Record<string, number>; voice: { low: number; high: number } | null };
/** A song is learned as with a teacher: listen, one phrase after the other, slowly, and only then all of it. */
export default function TunePage() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const router = useRouter();
  const data = useData(async (): Promise<Loaded | null> => {
    const own = mySong(id), study = await getStudy(), song = own ? study.songs.find((s) => s.id === own) : undefined, melody = own ? await getMelody(own) : null;
    const tune = own ? (song && melody ? { id, title: song.title, by: song.artist, how: song.note, level: 1, melody } : undefined) : tuneById(id);
    if (!tune) return null;
    const { rangeLow: low, rangeHigh: high } = study.profile, voice = low !== null && high !== null ? { low, high } : null, base = baseNote(study.profile.voice, null);
    const saved = await getValue(`tune:${id}`), first = firstSettings(tune.melody, !!own, voice ?? { low: base - 4, high: base + 13 });
    const best: Record<string, number> = {};
    for (const t of study.takes) { const p = t.exercise ? partOf(t.exercise) : null; if (p?.id === id && t.report.scores.total !== null) best[p.part] = Math.max(best[p.part] ?? 0, t.report.scores.total); }
    let set = first;
    try { if (saved) set = { ...first, ...JSON.parse(saved) }; } catch { /* the first settings are fine */ }
    return { tune, own, set, best, voice };
  }, id);
  if (data.state === 'loading') return <Screen back><Loading /></Screen>;
  if (data.state === 'error') return <Screen back><Failed retry={data.retry} /></Screen>;
  if (!data.value) return <Screen back><Say pose="open" title="השיר לא נמצא" text="אולי הוא נמחק."><Button title="לכל השירים" onPress={() => router.replace('/songs')} /></Say></Screen>;
  return <TuneView key={id} {...data.value} />;
}

function TuneView({ tune, own, set: first, best, voice }: Loaded) {
  const router = useRouter();
  const [set, setSet] = useState(first), [playing, setPlaying] = useState<number | 'all' | null>(null);
  const run = useRef(0), m = tune.melody, r = rangeOf(m)!, low = r.low + set.move, high = r.high + set.move;
  useEffect(() => () => { run.current = -1; stopGuide(); }, []);
  const change = (patch: Partial<Settings>) => { const v = { ...set, ...patch }; setSet(v); setValue(`tune:${tune.id}`, JSON.stringify(v)).catch(() => {}); };
  const listen = async (what: number | 'all') => {
    if (playing === what) { run.current++; stopGuide(); setPlaying(null); return; }
    const mine = ++run.current;
    setPlaying(what);
    try { for (const p of what === 'all' ? m : [m[what]]) { await playGuide(roundOf(p, { ...set, help: 'all' }, '').guide); if (run.current !== mine) return; } } catch { say('אין צליל', 'לא הצלחתי לנגן. אפשר לנסות שוב.'); }
    if (run.current === mine) setPlaying(null);
  };
  const go = (part: number | 'all', alone = false) => { run.current++; stopGuide(); router.push(`/tune/sing?id=${tune.id}&part=${part}${alone ? '&alone=1' : ''}`); };
  const out = voice && (low < voice.low || high > voice.high);
  return (
    <Screen back footer={<Button wide size="big" title="לשיר את כל השיר" onPress={() => go('all')} />}>
      <View style={{ gap: 6 }}><T size="giant" role="heading" adjustsFontSizeToFit numberOfLines={2}>{tune.title}</T>{tune.by ? <T size="strong">{tune.by}</T> : null}{tune.how ? <T>{tune.how}</T> : null}</View>
      <Button title={playing === 'all' ? 'לעצור' : 'להקשיב לשיר'} kind="line" onPress={() => { listen('all'); }} />
      <Section title="משפט אחרי משפט">
        <T size="small" tone="soft">מתחילים מהראשון. לוחצים על משפט ושרים אותו שלוש פעמים. כשכולם יושבים טוב, שרים את הכול.</T>
        <View style={{ gap: 10 }}>{m.map((p, i) => (
          <View key={i} style={{ flexDirection: 'row', alignItems: 'center', gap: 12 }}>
            <Pressable role="button" accessibilityLabel={`לשיר את משפט ${i + 1}${best[i] !== undefined ? `. השיא ${best[i]}` : ''}`} onPress={() => go(i)} style={({ pressed }) => ({ flex: 1, flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 68, transform: [{ translateX: pressed ? -8 : 0 }] })}>
              <T size="huge" style={{ width: 34 }}>{i + 1}</T>
              <Shape phrase={p} low={r.low} high={r.high} />
              <T size="mid" style={{ width: 40 }}>{best[i] ?? ''}</T>
            </Pressable>
            <Word title={playing === i ? 'לעצור' : 'לשמוע'} label={`לשמוע את משפט ${i + 1}`} onPress={() => { listen(i); }} />
          </View>
        ))}</View>
      </Section>
      <Section title="מהירות וגובה">
        <Pick label="מהירות" options={SPEEDS} value={set.speed} onChange={(speed) => change({ speed })} />
        <T>{`השיר בין ${noteName(low)} ל-${noteName(high)}. ${out ? 'חלק ממנו מחוץ לטווח שמדדנו, אז לא לדחוף.' : voice ? 'זה בתוך הטווח שלך.' : 'אחרי מדידת הטווח אתאים אותו לקול שלך.'}`}</T>
        <View style={{ flexDirection: 'row', gap: 28 }}><Word title="נמוך יותר" onPress={() => change({ move: set.move - 1 })} /><Word title="גבוה יותר" onPress={() => change({ move: set.move + 1 })} /></View>
      </Section>
      <Section title="לבד"><T>האפליקציה נותנת רק את הצליל הראשון, ושרים את כל השיר בלי עזרה.</T><Button title="לשיר לבד" kind="line" onPress={() => go('all', true)} /></Section>
      {own ? <Word title="לתקן צלילים במנגינה" onPress={() => router.push(`/tune/fix?id=${own}`)} /> : null}
    </Screen>
  );
}

/** The phrase as steps: length is time, height is the note. */
function Shape({ phrase, low, high }: { phrase: readonly MelodyNote[]; low: number; high: number }) {
  const { c } = useTheme();
  const [w, onLayout] = useWidth();
  const H = 52, all = secondsOf(phrase);
  let at = 0, d = '';
  for (const n of phrase) { const a = 3 + (at / all) * (w - 6), b = 3 + ((at + n.dur) / all) * (w - 6) - 2; at += n.dur; if (n.midi !== null) d += `M${a.toFixed(1)} ${(6 + ((high - n.midi) / Math.max(5, high - low)) * (H - 12)).toFixed(1)}H${Math.max(a + 2, b).toFixed(1)}`; }
  return <View onLayout={onLayout} aria-hidden style={{ flex: 1, height: H, direction: 'ltr' }}>{w ? <Svg width={w} height={H}><Path d={d} stroke={c.ink} strokeWidth={6} fill="none" /></Svg> : null}</View>;
}
