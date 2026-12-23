import { useLocalSearchParams, useRouter } from 'expo-router';
import { View } from 'react-native';

import { useData } from '@/data/live';
import { getMelody, saveMelody } from '@/data/lesson-store';
import { getSong, getTake, getTakes, saveSong } from '@/data/store';
import { TakeRow } from '@/features/bits';
import { ScoreRibbon } from '@/ui/charts';
import { confirm, say } from '@/ui/confirm';
import { Button, Failed, Loading, Pick, Say, Screen, Section, T, Word } from '@/ui/kit';
import { melodyFrom } from '@/voice/melody';
import { unpackLine } from '@/voice/trace';

export default function SongPage() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const router = useRouter();
  const data = useData(async () => { const [song, takes, melody] = await Promise.all([getSong(id), getTakes({ songId: id }), getMelody(id)]); return song && { song, takes, melody }; }, id);
  if (data.state === 'loading') return <Screen back><Loading /></Screen>;
  if (data.state === 'error') return <Screen back><Failed retry={data.retry} /></Screen>;
  if (!data.value) return <Screen back><Say pose="open" title="השיר לא נמצא" text="אולי הוא נמחק."><Button title="לכל השירים" onPress={() => router.replace('/songs')} /></Say></Screen>;
  const { song, takes, melody } = data.value;
  // Only a recording of the whole song can teach the tune, not a practice of one phrase.
  const source = takes.find((t) => !t.exercise && t.report.sungSeconds >= 4);
  const learn = async () => {
    try {
      const m = melodyFrom(unpackLine((await getTake(source!.id))?.line ?? ''));
      if (!m.length) { say('לא הצלחתי למצוא מנגינה', 'כדאי להקליט שוב: לאט, בלי מוזיקה ברקע, ועל "נה" במקום מילים.'); return; }
      await saveMelody(song.id, m);
      router.push(`/tune/fix?id=${song.id}`);
    } catch { say('משהו נתקע', 'אפשר לנסות שוב.'); }
  };
  const scores = takes.map((t) => t.report.scores.total).filter((x): x is number => x !== null).reverse();
  return (
    <Screen back title={song.title} footer={<Button wide title="להקליט את השיר" size="big" onPress={() => router.push(`/sing?song=${song.id}`)} />}>
      {song.artist || song.note ? <View style={{ gap: 6 }}>{song.artist ? <T size="strong">{song.artist}</T> : null}{song.note ? <T>{song.note}</T> : null}</View> : null}
      <Section title="ללמוד את השיר">
        {melody ? <><T>{`המנגינה אצלי, ב-${melody.length === 1 ? 'משפט אחד' : `${melody.length} משפטים`}. שרים משפט אחרי משפט, ואז את הכול.`}</T><Button title="להתאמן על השיר" onPress={() => router.push(`/tune/my-${song.id}`)} /></>
          : source ? <><T>יש כבר הקלטה. אני יכול להוציא ממנה את המנגינה ולחלק אותה למשפטים. אלמד בדיוק מה ששרת, אז אחר כך מקשיבים ומתקנים.</T><Button title="ללמוד מההקלטה" onPress={() => { learn(); }} /></>
            : <T>שרים את השיר פעם אחת מההתחלה ועד הסוף: לאט, בלי ליווי ובלי מוזיקה ברקע, הכי טוב על &quot;נה&quot;. בין משפט למשפט עוצרים לרגע. מזה אבנה לך אימון.</T>}
        {melody && source ? <Word title="ללמוד מחדש מההקלטה האחרונה" onPress={() => { confirm('להחליף את המנגינה?', 'התיקונים שעשית במנגינה יימחקו.', 'להחליף').then((yes) => { if (yes) learn(); }); }} /> : null}
      </Section>
      <Pick label="מצב השיר" options={[{ id: 'learning', label: 'לומד עכשיו' }, { id: 'ready', label: 'מוכן' }] as const} value={song.status} onChange={(status) => { saveSong({ ...song, status }, song.id).catch(() => say('לא נשמר', 'אפשר לנסות שוב.')); }} />
      {scores.length > 1 ? <Section title="איך הוא מתקדם"><ScoreRibbon points={scores.slice(-40)} /></Section> : null}
      <Section title="הקלטות">
        {takes.length ? <View style={{ gap: 12 }}>{takes.map((t) => <TakeRow key={t.id} take={t} song={song.title} />)}</View> : <T>עוד אין הקלטות. שרים את השיר בלי ליווי, ומקבלים בדיקה מלאה.</T>}
      </Section>
      <Word title="לערוך את השיר" onPress={() => router.push(`/song/edit?id=${song.id}`)} />
    </Screen>
  );
}
