import { useRouter } from 'expo-router';

import { Button, Say, Screen } from '@/ui/kit';

export default function NotFound() {
  const router = useRouter();
  return <Screen back><Say pose="open" title="המסך הזה לא קיים" text="אולי הקישור ישן."><Button title="למסך הבית" onPress={() => router.replace('/')} /></Say></Screen>;
}
