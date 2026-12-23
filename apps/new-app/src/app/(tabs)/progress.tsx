import { useRouter } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';

import { useData } from '@/data/live';
import { lastDays, minutesOf, streak, trend } from '@/data/stats';
import { getProfile, getSongs, getTakes } from '@/data/store';
import { TakeRow } from '@/features/bits';
import { ArmsChart, RangeRibbon, ScoreRibbon, SkillHand } from '@/ui/charts';
import { Button, Loaded, Pick, Say, Screen, Section, T } from '@/ui/kit';
import { skillLevels, SKILLS } from '@/voice/coach';

const SPANS = [{ id: 7, label: 'שבוע' }, { id: 30, label: 'חודש' }] as const;
const NAMES = { pitch: SKILLS.pitch.short, steady: SKILLS.steady.short, breath: SKILLS.breath.short, volume: SKILLS.volume.short };

export default function Progress() {
  const router = useRouter();
  const [span, setSpan] = useState<7 | 30>(7);
  const [all, setAll] = useState(false);
  const data = useData(async () => { const [takes, profile, songs] = await Promise.all([getTakes(), getProfile(), getSongs()]); return { takes, profile, songs, now: Date.now() }; });
  return (
    <Screen title="התקדמות">
      <Loaded data={data}>{({ takes, profile, songs, now }) => {
        if (!takes.length) return <Say pose="do" title="היד הזאת תיפתח" text="כל אצבע היא יכולת: דיוק, יציבות, נשימה ועוצמה. הן גדלות עם התרגול. עוד אין תרגולים."><Button title="לתרגיל הראשון" onPress={() => router.push('/exercise/match')} /></Say>;
        const days = lastDays(takes, now, span), first = new Date(days[0].day + 'T00:00').getTime();
        const inside = takes.filter((t) => t.createdAt >= first), minutes = Math.round(minutesOf(inside)), row = streak(takes, now);
        const scores = inside.filter((t) => t.report.scores.total !== null).map((t) => t.report.scores.total!).reverse();
        const change = trend(scores), levels = skillLevels(takes.map((t) => ({ exercise: t.exercise, scores: t.report.scores, at: t.createdAt })));
        const list = all ? takes : takes.slice(0, 6);
        return (
          <>
            <View style={{ gap: 14 }}>
              <SkillHand levels={levels} names={NAMES} />
              <T size="small" tone="soft">היד גדלה עם התרגול. כל אצבע היא הממוצע של חמש התוצאות האחרונות.</T>
            </View>
            <View style={{ gap: 12 }}>
              <Pick label="תקופה" options={SPANS} value={span} onChange={setSpan} size="big" />
              <T>{`${minutes === 1 ? 'דקה אחת' : `${minutes} דקות`}, ${inside.length === 1 ? 'תרגול אחד' : `${inside.length} תרגולים`}${row > 1 ? `, ${row} ימים ברצף` : ''}.`}</T>
              <ArmsChart days={days} goal={profile.goalMinutes} />
              <T size="small" tone="soft">הקו המקווקו הוא היעד שלך: {profile.goalMinutes} דקות ביום.</T>
            </View>
            <Section title="הציונים">
              {scores.length > 1 ? <><ScoreRibbon points={scores.slice(-40)} /><T>{change === null ? 'אחרי שישה תרגולים אראה אם יש שיפור.' : change > 2 ? `עלית ב-${change} נקודות לעומת התרגולים שלפני כן.` : change < -2 ? `ירדת ב-${-change} נקודות. זה קורה, במיוחד בתרגילים חדשים.` : 'הציונים יציבים.'}</T></> : <T>צריך שני תרגולים עם ציון בתקופה הזאת כדי למתוח סרט ביניהם.</T>}
            </Section>
            <Section title="הטווח">
              {profile.rangeLow !== null && profile.rangeHigh !== null ? <RangeRibbon low={profile.rangeLow} high={profile.rangeHigh} /> : <><T>עוד לא מדדנו מה הצליל הכי נמוך והכי גבוה שלך.</T><Button title="למדוד את הטווח" onPress={() => router.push('/exercise/range')} /></>}
            </Section>
            <Section title="כל התרגולים">
              <View style={{ gap: 12 }}>{list.map((t) => <TakeRow key={t.id} take={t} song={songs.find((x) => x.id === t.songId)?.title} />)}</View>
              {takes.length > list.length ? <Button title={`להראות את כל ה-${takes.length}`} kind="line" onPress={() => setAll(true)} /> : null}
            </Section>
          </>
        );
      }}</Loaded>
    </Screen>
  );
}
