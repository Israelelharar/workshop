/** Small pieces used by several screens. */
import { useRouter, type Href } from 'expo-router';
import { Pressable, View } from 'react-native';

import { lengthText, whenText } from '@/data/stats';
import type { Take } from '@/data/types';
import { degree, homeNote, SIGNS } from '@/ui/hand-poses';
import { Signs } from '@/ui/hand';
import { T } from '@/ui/kit';
import { EAR, exerciseById } from '@/voice/exercises';
import { noteName } from '@/voice/music';
import { partOf, tuneById } from '@/voice/tunes';

export function takeTitle(t: Pick<Take, 'exercise'>, song?: string | null): string {
  if (!t.exercise) return song ?? 'שירה חופשית';
  if (t.exercise === EAR.id) return EAR.title;
  const tune = partOf(t.exercise);
  if (!tune) return exerciseById(t.exercise)?.title ?? 'תרגיל';
  return `${song ?? tuneById(tune.id)?.title ?? 'שיר'}${tune.part === 'all' ? '' : `, משפט ${tune.part + 1}`}`;
}
/** The name of a step of the lesson. */
export const stepTitle = (id: string, songs: readonly { id: string; title: string }[]) => takeTitle({ exercise: id.startsWith('tune:') ? `${id}:all` : id }, songs.find((s) => id === `tune:my-${s.id}`)?.title);
/** Where a step of the lesson, or one more try, happens. */
export const stepPath = (id: string, level: number, exam?: string): Href => (id.startsWith('tune:') ? `/tune/${id.slice(5)}` : `/${id === EAR.id ? 'ear' : `exercise/${id}`}?level=${level}${exam ? `&exam=${exam}` : ''}`) as Href;

/** A scale is sung as do-re-mi from its own first note. Everything else has the name of the note itself. */
export function targetName(exercise: string | null, targets: readonly number[], index: number): string {
  const home = homeNote(exercise, targets, index);
  return (home !== null && degree(targets[index] - home)?.name) || noteName(targets[index], false);
}

/** One recording in a list: the result is the picture. */
export function TakeRow({ take, song }: { take: Take; song?: string | null }) {
  const router = useRouter();
  const { total } = take.report.scores, range = take.report.kind === 'range' ? take.report.range : null, title = takeTitle(take, song);
  const sub = (take.starred ? 'מסומן. ' : '') + (range ? `מ${noteName(range.low)} עד ${noteName(range.high)}` : `${whenText(take.createdAt)}, ${lengthText(take.report.seconds)}`);
  return (
    <Pressable role="button" accessibilityLabel={`${title}, ${total === null ? 'בלי ציון' : `ציון ${total}`}, ${sub}`} onPress={() => router.push(`/report/${take.id}`)} style={({ pressed }) => ({ flexDirection: 'row', alignItems: 'center', gap: 16, minHeight: 64, transform: [{ translateX: pressed ? -8 : 0 }] })}>
      <View style={{ width: 62, alignItems: 'center' }}>{total !== null ? <T size="huge">{total}</T> : range ? <Signs poses={['do', 'si']} scale={0.24} /> : <T size="huge">–</T>}</View>
      <View style={{ flex: 1 }}><T size="mid">{title}</T><T size="small" tone="soft">{sub}</T></View>
    </Pressable>
  );
}

/** One exercise in a list, with the signs the teacher will show. */
export function ExerciseRow({ id, sub, onPress }: { id: string; sub: string; onPress: () => void }) {
  const e = id === EAR.id ? EAR : exerciseById(id)!, poses = SIGNS[id];
  return (
    <Pressable role="button" accessibilityLabel={`${e.title}. ${sub}`} onPress={onPress} style={({ pressed }) => ({ gap: 2, transform: [{ translateX: pressed ? -8 : 0 }] })}>
      <View style={{ flexDirection: 'row', alignItems: 'flex-end', justifyContent: 'space-between', gap: 10 }}>
        <T size="big" style={{ flexShrink: 1 }}>{e.title}</T>
        <Signs poses={poses} scale={poses.length > 3 ? 0.16 : poses.length > 2 ? 0.23 : 0.3} />
      </View>
      <T size="small" tone="soft">{sub}</T>
    </Pressable>
  );
}
