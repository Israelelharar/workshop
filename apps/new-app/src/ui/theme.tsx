/**
 * The look: a cut-paper poster in two colours. Everything is ink on yellow, or in the dark yellow on ink.
 * Sky and coral are not decoration: they mean "too low" and "too high" while singing, and nothing else.
 */
import { createContext, use, useEffect, useMemo, useState, type ReactNode } from 'react';
import { useColorScheme } from 'react-native';

import { getValue, setValue } from '@/data/store';

const YELLOW = '#FFC72E', INK = '#17120E', PAPER = '#FFFDF5';
const light = { ground: YELLOW, ink: INK, soft: '#4A390A', paper: PAPER, low: '#86B8F0', high: '#FF8F73', danger: '#97001C', faint: 'rgba(23,18,14,.16)' };
export type Colors = typeof light;
const dark: Colors = { ground: INK, ink: YELLOW, soft: '#D8C79B', paper: PAPER, low: '#86B8F0', high: '#FF8F73', danger: '#FF9C85', faint: 'rgba(255,199,46,.22)' };

export const font = { poster: 'Karantina-Bold', thin: 'Karantina-Regular', body: 'Plex-Regular', medium: 'Plex-Medium', bold: 'Plex-Bold' } as const;
export const GUTTER = 22;

export type ThemeMode = 'system' | 'light' | 'dark';
type Theme = { c: Colors; dark: boolean; mode: ThemeMode; setMode: (m: ThemeMode) => void };
const Ctx = createContext<Theme | null>(null);
export function useTheme(): Theme {
  const t = use(Ctx);
  if (!t) throw new Error('ThemeProvider is missing');
  return t;
}
/** The same page with ink and ground changed places, for the dark panel of the report. */
export function Swapped({ children }: { children: ReactNode }) {
  const t = useTheme();
  const value = useMemo(() => ({ ...t, dark: !t.dark, c: t.dark ? light : dark }), [t]);
  return <Ctx value={value}>{children}</Ctx>;
}

/** Renders nothing until the saved choice is known, so the screen never flashes in the wrong colours. */
export function ThemeProvider({ children }: { children: ReactNode }) {
  const system = useColorScheme();
  const [mode, set] = useState<ThemeMode | null>(null);
  useEffect(() => {
    getValue('theme').then((v) => set(v === 'light' || v === 'dark' ? v : 'system'), () => set('system'));
  }, []);
  const isDark = mode === 'dark' || (mode !== 'light' && system === 'dark');
  const value = useMemo<Theme>(() => ({
    c: isDark ? dark : light, dark: isDark, mode: mode ?? 'system',
    setMode: (m) => { set(m); setValue('theme', m).catch(() => {}); },
  }), [isDark, mode]);
  return mode === null ? null : <Ctx value={value}>{children}</Ctx>;
}
