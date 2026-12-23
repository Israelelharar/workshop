// Right-to-left must be set before anything renders.
import '@/lib/rtl';

import { useFonts } from 'expo-font';
import { DarkTheme, DefaultTheme, Stack, ThemeProvider as NavTheme } from 'expo-router';
import * as SplashScreen from 'expo-splash-screen';
import { StatusBar } from 'expo-status-bar';
import { useEffect, useMemo } from 'react';
import { Platform, View } from 'react-native';
import 'react-native-reanimated';

import { AccountProvider } from '@/cloud/account';
import { WidgetFeeder } from '@/features/widget-feeder';
import { ThemeProvider, useTheme } from '@/ui/theme';

export { ErrorBoundary } from '@/ui/crash';

SplashScreen.preventAutoHideAsync();

/** The browser version lays out by this; the phone by lib/rtl.ts. */
const WEB_RTL = (Platform.OS === 'web' ? { dir: 'rtl', lang: 'he' } : {}) as object;

export default function RootLayout() {
  const [loaded, error] = useFonts({
    'Karantina-Bold': require('../../assets/fonts/Karantina-Bold.ttf'),
    'Karantina-Regular': require('../../assets/fonts/Karantina-Regular.ttf'),
    'Plex-Regular': require('../../assets/fonts/IBMPlexSansHebrew-Regular.ttf'),
    'Plex-Medium': require('../../assets/fonts/IBMPlexSansHebrew-Medium.ttf'),
    'Plex-Bold': require('../../assets/fonts/IBMPlexSansHebrew-Bold.ttf'),
  });
  // A missing font is not a reason to stop: the phone's own font takes over.
  if (!loaded && !error) return null;
  return (
    <View style={{ flex: 1 }} {...WEB_RTL}>
      <ThemeProvider>
        <AccountProvider>
          <Pages />
          <WidgetFeeder />
        </AccountProvider>
      </ThemeProvider>
    </View>
  );
}

/** No title bars: every page says its own name in big letters, and a hand points back. */
function Pages() {
  const { c, dark } = useTheme();
  useEffect(() => { SplashScreen.hideAsync(); }, []);
  const nav = useMemo(() => {
    const base = dark ? DarkTheme : DefaultTheme;
    return { ...base, colors: { ...base.colors, primary: c.ink, background: c.ground, card: c.ground, text: c.ink, border: c.ink, notification: c.danger } };
  }, [c, dark]);
  return (
    <NavTheme value={nav}>
      <StatusBar style={dark ? 'light' : 'dark'} />
      <Stack screenOptions={{ headerShown: false, contentStyle: { backgroundColor: c.ground } }}>
        <Stack.Screen name="(tabs)" />
        <Stack.Screen name="welcome" options={{ gestureEnabled: false }} />
      </Stack>
    </NavTheme>
  );
}
