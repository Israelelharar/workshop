/** The long programme on the screen: marks, tasks, and the way up. */
import { useRouter } from 'expo-router';
import { Pressable, View } from 'react-native';
import Svg, { Ellipse } from 'react-native-svg';

import { newId } from '@/data/store';
import { Button, T, Word } from '@/ui/kit';
import { useTheme } from '@/ui/theme';
import { levelOf, LEVELS, needed, type Climb, type Task, type TaskState } from '@/voice/programme';

import { stepPath, stepTitle } from './bits';

/** Three note heads. Each good try fills one. */
export function Marks({ n, size = 1 }: { n: number; size?: number }) {
  const { c } = useTheme();
  return (
    <View aria-hidden style={{ direction: 'ltr' }}>
      <Svg width={78 * size} height={24 * size} viewBox="0 0 78 24">
        {[0, 1, 2].map((i) => <Ellipse key={i} cx={66 - i * 26} cy={12} rx={9.5} ry={6.8} transform={`rotate(-22 ${66 - i * 26} 12)`} fill={i < n ? c.ink : 'none'} stroke={c.ink} strokeWidth={2.6} />)}
      </Svg>
    </View>
  );
}

export function TaskRow({ task, state, level }: { task: Task; state: TaskState; level: number }) {
  const router = useRouter(), title = stepTitle(task.id, []);
  const note = state.done ? 'שלך' : state.another ? 'עוד פעם, ביום אחר' : task.extra ? 'לא חובה' : null;
  return (
    <Pressable role="button" accessibilityLabel={`${title}. ${task.want}. ${state.done ? 'עבר' : `${state.dots} מתוך 3`}`} onPress={() => router.push(stepPath(task.id, level))} style={({ pressed }) => ({ flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 64, transform: [{ translateX: pressed ? -8 : 0 }] })}>
      <View style={{ flex: 1 }}><T size="mid">{title}</T><T size="small" tone="soft">{task.want}</T></View>
      <View style={{ alignItems: 'center' }}><Marks n={state.dots} />{note ? <T size="small" tone="soft" style={{ fontSize: 13 }}>{note}</T> : null}</View>
    </Pressable>
  );
}

/** Everything about one level. */
export function LevelBody({ n, climb, song }: { n: number; climb: Climb; /** the songs of this level */ song: { id: string; title: string }[] }) {
  const router = useRouter(), l = levelOf(n), state = climb.tasks(n), past = n < climb.level || climb.finished;
  const open = l.tasks.find((t) => !state[t.id].done && !t.extra) ?? l.tasks[0];
  return (
    <>
      <View style={{ gap: 8 }}><T size="strong">{l.goal}</T><T>{l.learn}</T></View>
      <View style={{ gap: 14 }}>
        <T size="small" tone="soft">{past ? 'את הרמה הזאת כבר עברת. אפשר לחזור עליה מתי שרוצים.' : `עוברים כל משימה 3 פעמים, לפחות ביומיים. בדרך כלל זה לוקח ${l.weeks}.`}</T>
        {l.tasks.map((t) => <TaskRow key={t.id} task={t} state={state[t.id]} level={n} />)}
        {song.map((s) => (
          <Pressable key={s.id} role="button" accessibilityLabel={`השיר של הרמה: ${s.title}`} onPress={() => router.push(`/tune/${s.id}`)} style={({ pressed }) => ({ flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 64, transform: [{ translateX: pressed ? -8 : 0 }] })}>
            <View style={{ flex: 1 }}><T size="mid">{s.title}</T><T size="small" tone="soft">{song.length > 1 ? 'אחד מהשירים, מההתחלה ועד הסוף' : 'השיר של הרמה, מההתחלה ועד הסוף'}</T></View>
            {climb.song(n) ? <T size="word">✓</T> : null}
          </Pressable>
        ))}
      </View>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', columnGap: 26, rowGap: 8 }}>
        <Button title="להתאמן" size="big" onPress={() => router.push(stepPath(open.id, n))} />
        {past ? null : <Word title="קל לי, לבחון אותי" onPress={() => router.push(stepPath(needed(n)[0].id, n, newId()))} />}
      </View>
    </>
  );
}

export function LevelList({ climb }: { climb: Climb }) {
  const router = useRouter();
  return (
    <View style={{ gap: 4 }}>
      {LEVELS.map((l) => {
        const done = l.n < climb.level || climb.finished, here = l.n === climb.level && !climb.finished;
        return (
          <Pressable key={l.n} role="button" accessibilityLabel={`רמה ${l.n}, ${l.name}. ${done ? 'עברת' : here ? 'כאן נמצאים עכשיו' : l.goal}`} onPress={() => router.push(`/level/${l.n}`)} style={({ pressed }) => ({ flexDirection: 'row', alignItems: 'center', gap: 14, minHeight: 62, transform: [{ translateX: pressed ? -8 : 0 }] })}>
            <T size="huge" style={{ width: 58, opacity: done || here ? 1 : 0.5 }}>{l.n}</T>
            <View style={{ flex: 1 }}><T size="mid" style={{ opacity: done || here ? 1 : 0.72 }}>{l.name}{done ? ' ✓' : ''}</T><T size="small" tone="soft">{here ? 'כאן נמצאים עכשיו' : l.goal}</T></View>
          </Pressable>
        );
      })}
    </View>
  );
}
