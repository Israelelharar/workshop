import { useRouter } from 'expo-router';
import { useState } from 'react';
import { useWindowDimensions, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { changed } from '@/data/live';
import { saveProfile, setValue } from '@/data/store';
import type { Voice } from '@/data/types';
import { Raise } from '@/ui/charts';
import { Hand, HandLoop, Signs } from '@/ui/hand';
import { Button, Field, Pick, Screen, T, Word } from '@/ui/kit';
import { GUTTER, useTheme } from '@/ui/theme';

export default function Welcome() {
  const router = useRouter();
  const { c } = useTheme();
  // The first two pages fit the phone without scrolling: the hand takes the height that is left.
  const win = useWindowDimensions(), inset = useSafeAreaInsets(), room = win.height - inset.top - inset.bottom;
  const hand = Math.max(0.7, Math.min(1.75, (room - 470) / 182));
  const [step, setStep] = useState(0);
  const [name, setName] = useState('');
  const [voice, setVoice] = useState<Voice>('low');
  const [failed, setFailed] = useState(false);

  const done = async () => {
    try {
      await saveProfile({ name, voice });
      await setValue('seen-intro', '1');
      changed();
      router.replace('/');
    } catch { setFailed(true); }
  };

  return (
    <Screen still={step < 2} footer={
      <View style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' }}>
        <Button title={step < 2 ? 'הלאה' : 'מתחילים'} size="big" onPress={() => (step < 2 ? setStep(step + 1) : done())} />
        {step > 0 ? <Word title="חזרה" onPress={() => setStep(step - 1)} /> : <View />}
      </View>
    }>
      {step === 0 ? <>
        <T size="giant" role="heading" maxFontSizeMultiplier={1} style={{ fontSize: 112, lineHeight: 98 }}>{'קול\nמפותח'}</T>
        <View>
          <Raise style={{ alignSelf: 'center' }}><HandLoop poses={['do', 're', 'mi', 'fa', 'sol', 'open']} every={700} alive scale={hand} arm={46} /></Raise>
          <View style={{ height: 6, backgroundColor: c.ink, marginHorizontal: -GUTTER }} />
        </View>
        <T>זאת היד של המורה. מורים לשירה מראים ככה כל צליל: אגרוף הוא דו, כף יד פתוחה היא סול. שרים, והיא מראה אם לעלות, לרדת או להישאר.</T>
      </> : null}
      {step === 1 ? <>
        <T size="giant" role="heading">מה היא יודעת</T>
        {([['ok', 'שומעת כל צליל', 'הרקע מתחלף בזמן השירה: כחול כשנמוך מדי, אדום כשגבוה מדי. זה כתוב גם במילים.'], ['up', 'אומרת מה לתקן', 'אחרי כל תרגיל מקבלים דבר אחד לעבוד עליו, ואיך.'], ['do', 'שומרת סוד', 'הבדיקה נעשית בטלפון, גם בלי אינטרנט. ההקלטות לא נשלחות לאף אחד.']] as const).map(([pose, title, text]) => (
          <View key={title} style={{ flexDirection: 'row', gap: 14, alignItems: 'flex-end' }}>
            <View style={{ flex: 1 }}><T size="big">{title}</T><T>{text}</T></View>
            <Hand pose={pose} scale={0.5} />
          </View>
        ))}
        <T size="small" tone="soft">היא מודדת גובה, יציבות, נשימה ועוצמה, ולא צבע של קול או רגש. אם כואב לשיר, עוצרים ופונים לרופא.</T>
      </> : null}
      {step === 2 ? <>
        <T size="giant" role="heading">נעים להכיר</T>
        <Field poster label="איך לקרוא לך? (לא חובה)" value={name} onChangeText={setName} maxLength={60} autoComplete="name" placeholder="שם" returnKeyType="done" />
        <View style={{ gap: 6 }}>
          <T size="small" tone="soft">הקול שלך</T>
          <View style={{ flexDirection: 'row', alignItems: 'flex-end', justifyContent: 'space-between' }}>
            <Pick size="big" label="הקול שלך" options={[{ id: 'low', label: 'נמוך' }, { id: 'high', label: 'גבוה' }] as const} value={voice} onChange={setVoice} />
            <Signs poses={[voice === 'low' ? 'down' : 'up']} scale={0.55} />
          </View>
          <T size="small" tone="soft">לא בטוח? לבחור מה שנראה קרוב. התרגיל הראשון ימדוד את זה במדויק.</T>
        </View>
        {failed ? <T tone="danger" role="alert">לא הצלחתי לשמור. אפשר לנסות שוב.</T> : null}
      </> : null}
    </Screen>
  );
}
