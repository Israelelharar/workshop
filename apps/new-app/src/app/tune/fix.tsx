import { useLocalSearchParams, useRouter } from 'expo-router';
import { useEffect, useState } from 'react';
import { Pressable, View } from 'react-native';

import { playGuide, stopGuide } from '@/audio/guide';
import { getMelody, saveMelody } from '@/data/lesson-store';
import { useData } from '@/data/live';
import { getSong } from '@/data/store';
import { confirm, say } from '@/ui/confirm';
import { Button, Loaded, Say, Screen, Slab, T, Word } from '@/ui/kit';
import { roundOf, sungOf, type Melody } from '@/voice/melody';
import { noteName } from '@/voice/music';

/** The tune was taken from a recording, so it can have mistakes. Here they are put right, note by note. */
export default function FixTune() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const router = useRouter();
  const data = useData(async () => ({ song: await getSong(id), melody: await getMelody(id) }), id);
  return (
    <Screen back title="המנגינה">
      <Loaded data={data}>{({ song, melody }) => song && melody ? <Fix key={id} id={id} first={melody} /> : <Say pose="open" title="עוד אין מנגינה" text="קודם מקליטים את השיר, ואז לומדים ממנו את המנגינה."><Button title="לכל השירים" onPress={() => router.replace('/songs')} /></Say>}</Loaded>
    </Screen>
  );
}

function Fix({ id, first }: { id: string; first: Melody }) {
  const router = useRouter();
  const [m, setM] = useState(first), [at, setAt] = useState<[number, number] | null>(null), [busy, setBusy] = useState(false);
  useEffect(() => () => stopGuide(), []);
  const play = (p: number, notes = m) => { playGuide(roundOf(notes[p], { move: 0, speed: 1, help: 'all' }, '').guide).catch(() => say('אין צליל', 'לא הצלחתי לנגן. אפשר לנסות שוב.')); };
  const edit = (run: (phrase: Melody[number], n: number) => Melody[number]) => {
    if (!at) return;
    const [p, n] = at, phrase = run(m[p], n), next = m.map((x, i) => (i === p ? phrase : x)).filter((x) => sungOf(x).length);
    setM(next);
    if (next.length !== m.length || !phrase[n]) setAt(null); else play(p, next);
  };
  const by = (d: number) => edit((x, n) => x.map((v, i) => (i === n && v.midi !== null ? { ...v, midi: v.midi + d } : v)));
  const drop = async (p: number) => { if (m.length > 1 && (await confirm('למחוק את המשפט?', 'רק מהאימון. ההקלטה נשארת.', 'למחוק'))) { setAt(null); setM(m.filter((_, i) => i !== p)); } };
  const save = async () => { setBusy(true); try { await saveMelody(id, m); router.dismissTo(`/tune/my-${id}`); } catch { say('לא נשמר', 'אפשר לנסות שוב.'); setBusy(false); } };
  return (
    <>
      <T>זה מה ששמעתי בהקלטה. מקשיבים לכל משפט. אם צליל לא נכון, לוחצים עליו ומתקנים.</T>
      {m.map((phrase, p) => (
        <View key={p} style={{ gap: 8 }}>
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: 24 }}><T size="big">{`משפט ${p + 1}`}</T><Word title="לשמוע" label={`לשמוע את משפט ${p + 1}`} onPress={() => play(p)} />{m.length > 1 ? <Word title="למחוק" label={`למחוק את משפט ${p + 1}`} tone="danger" onPress={() => { drop(p); }} /> : null}</View>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6, direction: 'ltr' }}>{phrase.map((n, i) => {
            if (n.midi === null) return null;
            const on = at?.[0] === p && at[1] === i, name = noteName(n.midi, false);
            return <Pressable key={i} role="button" aria-pressed={on} accessibilityLabel={`צליל ${i + 1}: ${name}`} onPress={() => setAt(on ? null : [p, i])}><Slab seed={i + 1} line={!on} style={{ minWidth: 44, minHeight: 46, paddingHorizontal: 9, justifyContent: 'center', alignItems: 'center' }}><T size="word" tone={on ? 'ground' : 'ink'}>{name}</T></Slab></Pressable>;
          })}</View>
          {at?.[0] === p ? <View style={{ flexDirection: 'row', flexWrap: 'wrap', columnGap: 26 }}><Word title="גבוה יותר" onPress={() => by(1)} /><Word title="נמוך יותר" onPress={() => by(-1)} /><Word title="ארוך יותר" onPress={() => edit((x, n) => x.map((v, i) => (i === n ? { ...v, dur: Math.min(8, v.dur * 1.3) } : v)))} /><Word title="קצר יותר" onPress={() => edit((x, n) => x.map((v, i) => (i === n ? { ...v, dur: Math.max(0.12, v.dur / 1.3) } : v)))} /><Word title="למחוק צליל" tone="danger" onPress={() => { setAt(null); edit((x, n) => x.filter((_, i) => i !== n)); }} /></View> : null}
        </View>
      ))}
      <Button title="לשמור ולהתאמן" size="big" busy={busy} onPress={() => { save(); }} />
    </>
  );
}
