import { useRouter } from 'expo-router';
import { Pressable, View } from 'react-native';

import { useData } from '@/data/live';
import { getStudy } from '@/data/lesson-store';
import { Button, Loaded, Screen, Section, T } from '@/ui/kit';
import { stepId } from '@/data/lesson';
import { TUNES } from '@/voice/tunes';

/** The list of songs, as it would hang on a wall before a show. */
export default function Songs() {
  const router = useRouter();
  const data = useData(getStudy);
  const add = <Button title="להוסיף שיר" onPress={() => router.push('/song/edit')} />;
  return (
    <Screen title="שירים">
      <Loaded data={data}>{({ songs, mine, takes, lesson }) => {
        const part = (title: string, status: string) => {
          const list = songs.filter((s) => s.status === status);
          return list.length ? (
            <View key={status} style={{ gap: 18 }}>
              <T size="small" role="heading">{title}</T>
              {list.map((s) => {
                const sub = [s.artist, mine.has(s.id) ? 'מוכן לאימון' : s.takes === 0 ? 'עוד לא הוקלט' : s.takes === 1 ? 'הקלטה אחת' : `${s.takes} הקלטות`].filter(Boolean).join(', ');
                return (
                  <Pressable key={s.id} role="button" accessibilityLabel={`${s.title}. ${sub}${s.best !== null ? `. השיא ${s.best}` : ''}`} onPress={() => router.push(`/song/${s.id}`)} style={({ pressed }) => ({ flexDirection: 'row', gap: 14, transform: [{ translateX: pressed ? -8 : 0 }] })}>
                    <View style={{ flex: 1 }}><T size="huge">{s.title}</T><T size="small" tone="soft">{sub}</T></View>
                    {s.best !== null ? <T size="huge" style={{ opacity: 0.999 }}>{s.best}</T> : null}
                  </Pressable>
                );
              })}
            </View>
          ) : null;
        };
        const good = new Set(takes.filter((t) => t.report.mark?.ok).map((t) => stepId(t.exercise!)));
        return (
          <>
            <Section title="השירים שלי">
              {songs.length ? <>{part('לומדים עכשיו', 'learning')}{part('מוכנים', 'ready')}</> : <T>אפשר ללמד אותי כל שיר: שרים אותו פעם אחת בלי ליווי, ואני הופך אותו לאימון, משפט אחרי משפט.</T>}
              {add}
            </Section>
            <Section title="שירים לאימון">
              <T>מהקל לקשה. כל שיר זז לגובה שנוח לקול שלך.</T>
              <View style={{ gap: 6 }}>{TUNES.map((t) => (
                <Pressable key={t.id} role="button" accessibilityLabel={`${t.title}, ${t.by}. רמה ${t.level}${good.has(`tune:${t.id}`) ? '. עבר' : ''}`} onPress={() => router.push(`/tune/${t.id}`)} style={({ pressed }) => ({ flexDirection: 'row', alignItems: 'center', gap: 14, minHeight: 62, transform: [{ translateX: pressed ? -8 : 0 }] })}>
                  <T size="big" style={{ width: 40, opacity: t.level <= lesson.climb.level ? 1 : 0.5 }}>{t.level}</T>
                  <View style={{ flex: 1 }}><T size="mid">{t.title}{good.has(`tune:${t.id}`) ? ' ✓' : ''}</T><T size="small" tone="soft">{t.by}</T></View>
                </Pressable>
              ))}</View>
              <T size="small" tone="soft">המספר הוא הרמה שהשיר מתאים לה. מותר לשיר גם שירים קשים יותר.</T>
            </Section>
          </>
        );
      }}</Loaded>
    </Screen>
  );
}
