import { useRouter } from 'expo-router';
import { View } from 'react-native';

import { useData } from '@/data/live';
import { getStudy } from '@/data/lesson-store';
import { ExerciseRow, stepPath } from '@/features/bits';
import { Loaded, Screen, Slab, T } from '@/ui/kit';
import { SKILLS } from '@/voice/coach';
import { EAR, EXERCISES, type Skill } from '@/voice/exercises';

const ORDER: Skill[] = ['warm', 'pitch', 'steady', 'breath', 'range', 'volume', 'tone', 'speed', 'memory'];

/** All the exercises, fitted to the level of the singer. */
export default function Exercises() {
  const router = useRouter();
  const data = useData(getStudy);
  return (
    <Screen back title="כל התרגילים">
      <Loaded data={data}>{({ takes, lesson }) => ORDER.map((skill) => (
        <View key={skill} style={{ gap: 20 }}>
          <Slab seed={skill.length} style={{ alignSelf: 'flex-start', paddingHorizontal: 12, paddingVertical: 4 }}><T size="word" tone="ground" role="heading">{SKILLS[skill].title}</T></Slab>
          {[...EXERCISES.filter((e) => e.skill === skill), ...(skill === 'memory' ? [EAR] : [])].map((e) => {
            const best = Math.max(-1, ...takes.filter((t) => t.exercise === e.id).map((t) => t.report.scores.total ?? -1));
            return <ExerciseRow key={e.id} id={e.id} sub={best >= 0 ? `${e.why} השיא שלך: ${best}.` : e.why} onPress={() => router.push(stepPath(e.id, lesson.climb.level))} />;
          })}
        </View>
      ))}</Loaded>
    </Screen>
  );
}
