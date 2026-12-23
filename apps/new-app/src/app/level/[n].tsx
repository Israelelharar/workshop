import { useLocalSearchParams } from 'expo-router';

import { useData } from '@/data/live';
import { getStudy } from '@/data/lesson-store';
import { LevelBody } from '@/features/level-parts';
import { Loaded, Screen, T } from '@/ui/kit';
import { levelOf } from '@/voice/programme';
import { TUNES } from '@/voice/tunes';

export default function LevelPage() {
  const l = levelOf(Number(useLocalSearchParams<{ n: string }>().n) || 1);
  const data = useData(getStudy);
  return (
    <Screen back>
      <T size="giant" role="heading">{`${l.n}. ${l.name}`}</T>
      <Loaded data={data}>{({ lesson }) => <LevelBody n={l.n} climb={lesson.climb} song={TUNES.filter((t) => t.level === l.n)} />}</Loaded>
    </Screen>
  );
}
