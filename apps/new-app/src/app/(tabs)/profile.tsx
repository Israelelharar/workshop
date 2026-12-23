import { useRouter } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';

import { useAccount } from '@/cloud/account';
import { useData } from '@/data/live';
import { getProfile, saveProfile } from '@/data/store';
import type { Profile as P } from '@/data/types';
import { RangeRibbon } from '@/ui/charts';
import { confirm, say } from '@/ui/confirm';
import { Button, Field, Loaded, Pick, Screen, Section, T, Word } from '@/ui/kit';

export default function Profile() {
  const router = useRouter();
  const data = useData(getProfile);
  return (
    <Screen title="הקול שלי">
      <Loaded data={data}>{(p) => <Form key={p.name} p={p} />}</Loaded>
      <AccountPart />
      <View style={{ flexDirection: 'row', gap: 30, flexWrap: 'wrap' }}>
        <Word title="הגדרות ותזכורת" onPress={() => router.push('/settings')} />
        <Word title="לשמור על הגרון" onPress={() => router.push('/care')} />
        <Word title="פרטיות ונגישות" onPress={() => router.push('/about')} />
      </View>
    </Screen>
  );
}

function Form({ p }: { p: P }) {
  const router = useRouter();
  const [name, setName] = useState(p.name);
  const save = (patch: Partial<P>) => { saveProfile(patch).catch(() => say('לא נשמר', 'אפשר לנסות שוב.')); };
  return (
    <>
      <Field poster label="איך לקרוא לך?" value={name} onChangeText={setName} maxLength={60} autoComplete="name" placeholder="שם" onBlur={() => { if (name.trim() !== p.name) save({ name }); }} returnKeyType="done" />
      <View style={{ gap: 6 }}><T size="small" tone="soft">הקול שלך</T><Pick size="big" label="הקול שלך" options={[{ id: 'low', label: 'נמוך' }, { id: 'high', label: 'גבוה' }] as const} value={p.voice} onChange={(voice) => save({ voice })} /></View>
      <View style={{ gap: 6 }}><T size="small" tone="soft">כמה דקות ביום?</T><Pick size="big" label="יעד יומי בדקות" options={[5, 10, 15, 20, 30].map((n) => ({ id: n, label: String(n) }))} value={p.goalMinutes} onChange={(goalMinutes) => save({ goalMinutes })} /></View>
      <Section title="הטווח">
        {p.rangeLow !== null && p.rangeHigh !== null ? <><RangeRibbon low={p.rangeLow} high={p.rangeHigh} /><T>{Math.round(p.rangeHigh - p.rangeLow)} חצאי טון. התרגילים מותאמים לטווח הזה.</T></> : <T>אחרי מדידה, כל התרגילים יתאימו לקול שלך.</T>}
        <Button title={p.rangeLow !== null ? 'למדוד שוב' : 'למדוד את הטווח'} kind="line" onPress={() => router.push('/exercise/range')} />
      </Section>
    </>
  );
}

function AccountPart() {
  const router = useRouter();
  const a = useAccount();
  const [busy, setBusy] = useState(false);
  if (!a.available) return <Section title="חשבון"><T>התרגולים נשמרים בטלפון הזה. הכניסה לחשבון וגיבוי בענן עוד לא מחוברים בגרסה הזאת.</T></Section>;
  if (!a.email) return <Section title="חשבון"><T>התרגולים נשמרים רק בטלפון הזה. עם חשבון הם נשמרים גם בענן, ועוברים איתך לטלפון חדש. ההקלטות עצמן נשארות בטלפון.</T><Button title="כניסה לחשבון" onPress={() => router.push('/sign-in')} /></Section>;
  const text = { off: '', syncing: 'שומר בענן...', done: 'הכול שמור בענן.', failed: 'לא הצלחתי לשמור בענן. אנסה שוב כשיהיה אינטרנט.', 'other-account': 'בטלפון הזה יש תרגולים של חשבון אחר, ולכן לא מערבבים ביניהם.' }[a.sync];
  const replace = async () => { if (await confirm('למחוק את התרגולים שבטלפון?', 'התרגולים, השירים וההקלטות של החשבון הקודם יימחקו מהטלפון הזה. אי אפשר לבטל.', 'למחוק')) a.replaceLocal(); };
  return (
    <Section title="חשבון">
      <T style={{ writingDirection: 'ltr' }}>{a.email}</T>
      <View aria-live="polite"><T>{text}</T></View>
      {a.sync === 'failed' ? <Button title="לנסות שוב" onPress={() => { a.syncNow(); }} /> : null}
      {a.sync === 'other-account' ? <Button title="למחוק אותם ולהביא את שלי" kind="danger" onPress={() => { replace(); }} /> : null}
      <Button title="יציאה מהחשבון" kind="line" busy={busy} onPress={async () => { setBusy(true); try { await a.signOut(); } catch { say('לא יצאת', 'אפשר לנסות שוב.'); } finally { setBusy(false); } }} />
    </Section>
  );
}
