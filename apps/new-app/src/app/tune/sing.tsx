import { useLocalSearchParams, useRouter } from 'expo-router';
import { useCallback, useMemo, useState } from 'react';

import { markOf } from '@/data/lesson';
import { getMelody, getStudy } from '@/data/lesson-store';
import { useData } from '@/data/live';
import { getValue } from '@/data/store';
import { SessionScreen } from '@/features/session-screen';
import { Button, Failed, Loading, Say, Screen } from '@/ui/kit';
import type { Report } from '@/voice/analyze';
import { baseNote } from '@/voice/exercises';
import type { Melody } from '@/voice/melody';
import { firstSettings, mySong, tuneById, tuneRounds, type Settings } from '@/voice/tunes';

type Ready = { melody: Melody; title: string; level: number; own: string | null; set: Settings };
/** Sings one phrase, or the whole song. Settings (speed, height) come from the page of the song. */
export default function TuneSing() {
  const { id, part, alone } = useLocalSearchParams<{ id: string; part?: string; alone?: string }>();
  const router = useRouter();
  const data = useData(async (): Promise<Ready | null> => {
    const own = mySong(id), study = await getStudy(), song = own ? study.songs.find((s) => s.id === own) : undefined, lib = tuneById(id), melody = own ? await getMelody(own) : lib?.melody;
    if (!melody || (own && !song)) return null;
    const { rangeLow: low, rangeHigh: high } = study.profile, base = baseNote(study.profile.voice, null);
    let set = firstSettings(melody, !!own, low !== null && high !== null ? { low, high } : { low: base - 4, high: base + 13 });
    try { set = { ...set, ...JSON.parse((await getValue(`tune:${id}`)) ?? '{}') }; } catch { /* the first settings are fine */ }
    // A song of the singer has no level of its own, so it is judged by the level the singer is in.
    return { melody, title: song?.title ?? lib!.title, level: lib?.level ?? study.lesson.climb.level, own, set };
  }, id);
  if (data.state === 'loading') return <Screen back><Loading /></Screen>;
  if (data.state === 'error') return <Screen back><Failed retry={data.retry} /></Screen>;
  if (!data.value) return <Screen back><Say pose="open" title="השיר לא נמצא" text="אולי הוא נמחק."><Button title="לכל השירים" onPress={() => router.replace('/songs')} /></Say></Screen>;
  return <Sing key={`${id}${part}${alone}`} id={id} part={part === undefined || part === 'all' ? 'all' : Number(part)} alone={!!alone} {...data.value} />;
}

function Sing({ id, part, alone, ...now }: Ready & { id: string; part: number | 'all'; alone: boolean }) {
  const router = useRouter();
  // Fixed when the page opens: saving a take must not change the song in the middle.
  const [{ melody, title, level, own, set }] = useState(now);
  const rounds = useMemo(() => tuneRounds(melody, part, set, alone), [melody, part, set, alone]);
  const mark = useCallback((r: Report) => (part === 'all' && !own ? markOf(level, `tune:${id}`, r) : undefined), [part, own, level, id]);
  const onSaved = useCallback((take: string) => router.replace(`/report/${take}`), [router]);
  return <SessionScreen exercise={null} code={`tune:${id}:${part}`} songId={own} rounds={rounds} mark={mark} over={title} songTitle={part === 'all' ? (alone ? 'כל השיר, לבד' : 'כל השיר') : `משפט ${part + 1}`}
    why={part === 'all' ? (alone ? 'שומעים רק את הצליל הראשון, ושרים את כל השיר ברצף. המסך לא עוזר.' : 'שומעים משפט ושרים אותו, ואז את הבא, עד סוף השיר.') : 'שומעים את המשפט ושרים אותו, שלוש פעמים.'} onSaved={onSaved} />;
}
