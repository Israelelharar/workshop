import type { Tabs } from 'expo-router';
import type { ComponentProps } from 'react';
import { Pressable, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { T } from '@/ui/kit';
import { useTheme } from '@/ui/theme';

const NAMES: Record<string, string> = { index: 'בית', practice: 'מסלול', songs: 'שירים', progress: 'התקדמות', profile: 'פרופיל' };
type Props = Parameters<NonNullable<ComponentProps<typeof Tabs>['tabBar']>>[0];

/** Five words. The ribbon lies under the one that is open. */
export function TabBar({ state, emitter, navigateToTab }: Props) {
  const { c, dark } = useTheme();
  const inset = useSafeAreaInsets();
  return (
    <View role="tablist" style={{ backgroundColor: c.ink, paddingBottom: inset.bottom, flexDirection: 'row', justifyContent: 'center' }}>
      <View style={{ flexDirection: 'row', width: '100%', maxWidth: 680, paddingHorizontal: 8 }}>
        {state.routes.map((r, i) => {
          const on = i === state.index;
          return (
            <Pressable key={r.key} role="tab" aria-selected={on} accessibilityLabel={NAMES[r.name]} style={{ flex: r.name === 'progress' ? 1.35 : 1, height: 62, alignItems: 'center', justifyContent: 'center' }}
              onPress={() => { if (!emitter.emit({ type: 'tabPress', target: r.key, canPreventDefault: true }).defaultPrevented && !on) navigateToTab(r.key); }}>
              <T size="word" tone="ground">{NAMES[r.name]}</T>
              <View style={{ height: 7, alignSelf: 'stretch', marginHorizontal: 10, marginTop: 1, backgroundColor: on ? (dark ? c.ground : c.paper) : 'transparent' }} />
            </Pressable>
          );
        })}
      </View>
    </View>
  );
}
