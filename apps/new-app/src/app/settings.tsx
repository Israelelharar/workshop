import Constants from 'expo-constants';
import { useRouter } from 'expo-router';
import { useState } from 'react';
import { Linking, View } from 'react-native';

import { useAccount } from '@/cloud/account';
import { useData } from '@/data/live';
import { getValue, setValue, wipe } from '@/data/store';
import { canRemind, clearReminder, setReminder } from '@/features/reminder';
import { confirm, say } from '@/ui/confirm';
import { Button, Loaded, Pick, Screen, Section, T, Word } from '@/ui/kit';
import { useTheme, type ThemeMode } from '@/ui/theme';

const MODES: readonly { id: ThemeMode; label: string }[] = [{ id: 'system', label: 'כמו בטלפון' }, { id: 'light', label: 'בהיר' }, { id: 'dark', label: 'כהה' }];
const HOURS = [8, 12, 16, 18, 20, 22];

export default function Settings() {
  const router = useRouter();
  const t = useTheme();
  const a = useAccount();
  const data = useData(async () => { const v = await getValue('reminder'); return v ? Number(v) : null; });
  const wipeAll = async () => {
    if (!(await confirm('למחוק את כל הנתונים?', 'כל התרגולים, השירים וההקלטות יימחקו מהטלפון הזה. אי אפשר לבטל.', 'למחוק הכול'))) return;
    try { if (a.email) await a.signOut(); await wipe(); router.dismissTo('/'); } catch { say('לא נמחק', 'אפשר לנסות שוב.'); }
  };
  const removeAccount = async () => {
    if (!(await confirm('למחוק את החשבון?', 'החשבון וכל מה ששמור בו בענן יימחקו לתמיד. מה שבטלפון נשאר.', 'למחוק את החשבון'))) return;
    try { await a.deleteAccount(); say('החשבון נמחק', 'התרגולים שבטלפון נשארו.'); } catch { say('החשבון לא נמחק', 'צריך אינטרנט בשביל זה. אפשר לנסות שוב.'); }
  };
  return (
    <Screen back title="הגדרות">
      <Section title="מראה"><Pick label="מראה" options={MODES} value={t.mode} onChange={t.setMode} /></Section>
      {canRemind ? <Section title="תזכורת יומית"><Loaded data={data}>{(hour) => <Reminder first={hour} />}</Loaded></Section> : null}
      <Section title="הנתונים שלי">
        <T>מוחק מהטלפון הזה את כל התרגולים, השירים וההקלטות.{a.email ? ' מה ששמור בחשבון בענן נשאר.' : ' אין עותק אחר.'}</T>
          <Button title="למחוק הכול מהטלפון" kind="danger" onPress={wipeAll} />
          {a.email ? <Button title="למחוק את החשבון בענן" kind="danger" onPress={removeAccount} /> : null}
      </Section>
      <Word title="פרטיות ונגישות" onPress={() => router.push('/about')} />
      <T size="small" tone="soft">קול מפותח, גרסה {Constants.expoConfig?.version}</T>
    </Screen>
  );
}

function Reminder({ first }: { first: number | null }) {
  const [hour, setHour] = useState(first);
  const [blocked, setBlocked] = useState(false);
  const pick = async (h: number | null) => {
    const before = hour;
    setHour(h); setBlocked(false);
    try {
      if (h === null) await clearReminder();
      else if (!(await setReminder(h))) { setHour(null); setBlocked(true); await setValue('reminder', ''); return; }
      await setValue('reminder', h === null ? '' : String(h));
    } catch (e) { console.warn('reminder', e); setHour(before); say('התזכורת לא נשמרה', 'אפשר לנסות שוב.'); }
  };
  const options = [{ id: -1, label: 'בלי' }, ...HOURS.map((h) => ({ id: h, label: `${h}:00` }))];
  return (
    <View style={{ gap: 8 }}>
      <Pick label="שעת התזכורת" options={options} value={hour ?? -1} onChange={(h) => { pick(h < 0 ? null : h); }} />
      {hour !== null ? <T size="small" tone="soft">התזכורת יכולה להגיע כמה דקות אחרי השעה.</T> : null}
      {blocked ? <><T tone="danger" role="alert">ההתראות חסומות לאפליקציה הזאת. צריך לאשר אותן בהגדרות הטלפון.</T><Button title="לפתוח הגדרות" kind="line" onPress={() => { Linking.openSettings(); }} /></> : null}
    </View>
  );
}
