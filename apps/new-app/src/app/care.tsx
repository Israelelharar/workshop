import { useRouter } from 'expo-router';
import { View } from 'react-native';

import { Button, Screen, Section, T } from '@/ui/kit';

/** What to do when the throat hurts. Sources: docs/research/voice-methods.md, part 5. */
const PARTS = [
  { title: 'היום לא שרים אם', text: ['הקול צרוד, הגרון כואב, או שיש מחלה.', 'כואב או צורב בזמן שירה. עוצרים מיד, לא "עוד פעם אחת".', 'הקול כבר עייף מדיבור רב או מצעקות.'] },
  { title: 'מה עוזר', text: ['לשתות מים לאורך היום.', 'לתת לקול לנוח. גם לחישה חזקה מעייפת אותו.', 'לשיר מעט בכל פעם. עדיף עשר דקות ביום מאשר שעה פעם בשבוע.', 'יום או יומיים מנוחה בשבוע הם חלק מהאימון.'] },
  { title: 'לרופא אף אוזן גרון', text: ['אם הצרידות נמשכת יותר משלושה שבועות.', 'אם הצלילים הגבוהים נעלמו, או שצריך לכחכח כל הזמן.', 'מיד: אם יש דם, קושי לבלוע, גוש בצוואר, או שהקול נעלם פתאום בזמן שירה. קושי לנשום הוא מקרה חירום.'] },
  { title: 'מה האפליקציה לא יודעת', text: ['היא לא יכולה לשמוע אם יש פציעה. ציון גבוה לא אומר שהקול בריא.', 'זה מידע כללי, ולא ייעוץ רפואי.'] },
];
export default function Care() {
  const router = useRouter();
  return (
    <Screen back title="לשמור על הגרון">
      {PARTS.map((p) => <Section key={p.title} title={p.title}><View style={{ gap: 6 }}>{p.text.map((x) => <T key={x}>{x}</T>)}</View></Section>)}
      <View style={{ gap: 10 }}><T>רוצים להתאמן בלי לשיר? אפשר לאמן את האוזן.</T><Button title="שמח או עצוב?" onPress={() => router.push('/ear')} /></View>
    </Screen>
  );
}
