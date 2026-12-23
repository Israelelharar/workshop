import { useRouter } from 'expo-router';
import { View } from 'react-native';

import { useData } from '@/data/live';
import { getStudy } from '@/data/lesson-store';
import { LevelBody, LevelList } from '@/features/level-parts';
import { Hand } from '@/ui/hand';
import type { Pose } from '@/ui/hand-poses';
import { Button, Loaded, Screen, Section, T } from '@/ui/kit';
import { font } from '@/ui/theme';
import { levelOf } from '@/voice/programme';
import { TUNES } from '@/voice/tunes';

const SIGN: Pose[] = ['do', 're', 'mi', 'fa', 'sol', 'la', 'si'];

/** The way up: where the singer stands now, what is missing, and all the levels. */
export default function Path() {
  const router = useRouter();
  const data = useData(getStudy);
  return (
    <Screen title="המסלול">
      <Loaded data={data}>{({ lesson: { climb } }) => {
        const l = levelOf(climb.level);
        return (
          <>
            <View style={{ minHeight: 170, justifyContent: 'flex-end' }}>
              <Hand pose={climb.finished ? 'ok' : SIGN[(l.n - 1) % 7]} alive scale={1.05} arm={56} style={{ position: 'absolute', end: -12, bottom: -10 }} />
              <T size="small">{climb.finished ? 'עברת את כל הרמות' : 'הרמה שלך'}</T>
              <T maxFontSizeMultiplier={1} style={{ fontFamily: font.poster, fontSize: 118, lineHeight: 104, alignSelf: 'flex-start' }}>{l.n}</T>
              <T size="big" role="heading" style={{ maxWidth: '62%' }}>{l.name}</T>
            </View>
            <LevelBody n={l.n} climb={climb} song={TUNES.filter((t) => t.level === l.n)} />
            <Section title="כל הרמות"><LevelList climb={climb} /></Section>
            <Section title="תרגול חופשי">
              <T>כל התרגילים פתוחים תמיד, גם של רמות גבוהות.</T>
              <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 12 }}>
                <Button title="כל התרגילים" kind="line" onPress={() => router.push('/exercises')} />
                <Button title="לשיר מה שרוצים" kind="line" onPress={() => router.push('/sing')} />
              </View>
            </Section>
          </>
        );
      }}</Loaded>
    </Screen>
  );
}
