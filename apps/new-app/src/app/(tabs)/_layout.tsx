import { Tabs } from 'expo-router';

import { TabBar } from '@/features/tab-bar';
import { useTheme } from '@/ui/theme';

export default function TabLayout() {
  const { c } = useTheme();
  return (
    <Tabs tabBar={(p) => <TabBar {...p} />} screenOptions={{ headerShown: false, sceneStyle: { backgroundColor: c.ground } }}>
      {(['index', 'practice', 'songs', 'progress', 'profile'] as const).map((name) => <Tabs.Screen key={name} name={name} />)}
    </Tabs>
  );
}
