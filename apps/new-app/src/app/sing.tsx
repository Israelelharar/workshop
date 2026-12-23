import { useLocalSearchParams, useRouter } from 'expo-router';
import { useCallback } from 'react';

import { useData } from '@/data/live';
import { getSong } from '@/data/store';
import { SessionScreen } from '@/features/session-screen';
import { Failed, Loading, Screen } from '@/ui/kit';
import type { ExerciseRound } from '@/voice/exercises';

const FREE: ExerciseRound[] = [];

export default function Sing() {
  const { song: id } = useLocalSearchParams<{ song?: string }>();
  const router = useRouter();
  const song = useData(async () => (id ? await getSong(id) : null), id);
  const onSaved = useCallback((take: string) => router.replace(`/report/${take}`), [router]);
  if (song.state === 'loading') return <Screen back><Loading /></Screen>;
  if (song.state === 'error') return <Screen back><Failed retry={song.retry} /></Screen>;
  return <SessionScreen exercise={null} songId={song.value?.id ?? null} songTitle={song.value?.title} rounds={FREE} onSaved={onSaved} />;
}
