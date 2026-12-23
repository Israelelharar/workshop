import { useLocalSearchParams, useRouter } from 'expo-router';
import { useCallback, useEffect, useRef, useState } from 'react';
import { View } from 'react-native';

import { playGuide, stopGuide } from '@/audio/guide';
import { markOf } from '@/data/lesson';
import { addTake, newId } from '@/data/store';
import { Hand } from '@/ui/hand';
import { Button, Screen, T, Word } from '@/ui/kit';
import { say } from '@/ui/confirm';
import { earReport } from '@/voice/analyze';
import { EAR, earTones } from '@/voice/exercises';
import { levelOf } from '@/voice/programme';

const COUNT = 10;

/** Ten questions for the ear. Nothing is sung and nothing is recorded, so it also fits a day when the throat hurts. */
export default function Ear() {
  const params = useLocalSearchParams<{ level?: string; exam?: string }>(), level = levelOf(Number(params.level) || 7).n;
  const router = useRouter();
  const [at, setAt] = useState(-1), [right, setRight] = useState(0), [answer, setAnswer] = useState<boolean | null>(null), [playing, setPlaying] = useState(false);
  const [questions] = useState(() => Array.from({ length: COUNT }, () => ({ happy: Math.random() < 0.5, root: 52 + Math.floor(Math.random() * 10) })));
  const began = useRef(0), gone = useRef(false);
  useEffect(() => () => { gone.current = true; stopGuide(); }, []);
  const play = useCallback(async (i: number) => {
    setPlaying(true);
    try { await playGuide(earTones(questions[i].root, questions[i].happy, level)); } catch { say('אין צליל', 'לא הצלחתי לנגן. אפשר לנסות שוב.'); }
    if (!gone.current) setPlaying(false);
  }, [questions, level]);
  const start = () => { began.current = Date.now(); setAt(0); play(0); };
  const pick = (happy: boolean) => { if (answer !== null) return; stopGuide(); setAnswer(happy); if (happy === questions[at].happy) setRight((n) => n + 1); };
  const next = async () => {
    if (at + 1 < COUNT) { setAnswer(null); setAt(at + 1); play(at + 1); return; }
    const report = earReport(right, COUNT, (Date.now() - began.current) / 1000), id = newId();
    report.mark = markOf(level, EAR.id, report, params.exam);
    try { await addTake({ id, exercise: EAR.id, songId: null, report, line: '', audio: null }); router.replace(`/report/${id}`); } catch { say('לא נשמר', 'אפשר לנסות שוב.'); }
  };

  if (at < 0) return (
    <Screen back footer={<Button wide size="big" title="להתחיל" onPress={start} />}>
      <Hand pose="up" alive scale={1.35} arm={60} style={{ alignSelf: 'flex-end' }} />
      <View style={{ gap: 8 }}><T size="huge" role="heading">{EAR.title}</T><T>{EAR.why}</T><T>שמח נקרא במוזיקה מז׳ור, ועצוב נקרא מינור. ההבדל הוא רק חצי טון, בצליל האמצעי.</T></View>
    </Screen>
  );
  const q = questions[at], good = answer === q.happy;
  return (
    <Screen still footer={answer === null
      ? <View style={{ flexDirection: 'row', gap: 14 }}><Button title="שמח" size="big" onPress={() => pick(true)} /><Button title="עצוב" size="big" onPress={() => pick(false)} /></View>
      : <Button wide size="big" title={at + 1 < COUNT ? 'לשאלה הבאה' : 'לתוצאה'} onPress={() => { next(); }} />}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' }}><T size="small">{`שאלה ${at + 1} מתוך ${COUNT}`}</T><Word title="ביטול" onPress={() => (router.canGoBack() ? router.back() : router.replace('/'))} /></View>
      <View aria-live="polite" style={{ gap: 6 }}>
        <T size="giant" role="heading">{answer === null ? (playing ? 'להקשיב...' : 'שמח או עצוב?') : good ? 'נכון!' : 'לא הפעם'}</T>
        {answer !== null ? <T>{q.happy ? 'זה היה שמח: הצליל האמצעי גבוה יותר.' : 'זה היה עצוב: הצליל האמצעי נמוך יותר.'}</T> : null}
      </View>
      <Hand pose={answer === null ? (playing ? 'mi' : 'open') : good ? 'ok' : 'down'} alive scale={1.5} arm={70} style={{ alignSelf: 'center' }} />
      <Word title="לשמוע שוב" onPress={() => { play(at); }} />
    </Screen>
  );
}
