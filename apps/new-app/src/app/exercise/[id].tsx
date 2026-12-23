import { useLocalSearchParams, useRouter } from 'expo-router';
import { useCallback, useMemo, useState } from 'react';

import { markOf } from '@/data/lesson';
import { getStudy } from '@/data/lesson-store';
import { useData } from '@/data/live';
import { getTake, saveProfile } from '@/data/store';
import type { Profile } from '@/data/types';
import { SessionScreen } from '@/features/session-screen';
import { Button, Failed, Loading, Say, Screen } from '@/ui/kit';
import type { Report } from '@/voice/analyze';
import { baseNote, exerciseById, type Exercise } from '@/voice/exercises';
import { levelOf, taskOf } from '@/voice/programme';

/** `level`: how hard, and for which level it counts. `exam`: it is a part of a test. */
export default function ExercisePage() {
  const { id, level, exam } = useLocalSearchParams<{ id: string; level?: string; exam?: string }>();
  const router = useRouter();
  const e = exerciseById(id);
  const data = useData(getStudy);
  if (!e) return <Screen back><Say pose="open" title="התרגיל לא נמצא" text="אולי הקישור ישן."><Button title="לכל התרגילים" onPress={() => router.replace('/exercises')} /></Say></Screen>;
  if (data.state === 'loading') return <Screen back><Loading /></Screen>;
  if (data.state === 'error') return <Screen back><Failed retry={data.retry} /></Screen>;
  return <Ready key={`${e.id}${level}${exam}`} e={e} profile={data.value.profile} level={levelOf(Number(level) || data.value.lesson.climb.level).n} exam={exam} />;
}

function Ready({ e, profile, level, exam }: { e: Exercise; profile: Profile; level: number; exam?: string }) {
  const router = useRouter();
  const [seed] = useState(() => Date.now());
  // The notes are fixed when the page opens, so saving a new range does not change them in the middle.
  const [voice] = useState(() => ({ low: profile.rangeLow, high: profile.rangeHigh }));
  const [base] = useState(() => baseNote(profile.voice, voice.low !== null && voice.high !== null ? { low: voice.low, high: voice.high } : null));
  // In a test the screen does not help.
  const rounds = useMemo(() => e.rounds(base, seed, { level, ...voice }).map((r) => (exam ? { ...r, hide: true } : r)), [e, base, seed, level, voice, exam]);
  const mark = useCallback((r: Report) => markOf(level, e.id, r, exam), [level, e.id, exam]);
  const onSaved = useCallback(async (id: string) => {
    if (e.kind === 'range') {
      const range = (await getTake(id))?.report.range;
      // Less than five half tones means it was not really a range test.
      if (range && range.high - range.low >= 5) await saveProfile({ rangeLow: range.low, rangeHigh: range.high });
    }
    router.replace(`/report/${id}`);
  }, [e, router]);
  const task = taskOf(level, e.id);
  return <SessionScreen exercise={e} rounds={rounds} mark={mark} over={exam ? `מבחן לרמה ${level}. המסך לא עוזר. צריך: ${task?.want ?? ''}` : task ? `רמה ${level}. צריך: ${task.want}` : undefined} onSaved={onSaved} />;
}
