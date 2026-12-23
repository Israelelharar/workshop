import { useRouter, useSegments } from 'expo-router';
import { useMemo, useState, type ReactNode } from 'react';
import { ActivityIndicator, KeyboardAvoidingView, Pressable, ScrollView, StyleSheet, Text, TextInput, View, type StyleProp, type TextInputProps, type TextProps, type ViewStyle } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import Svg, { Path } from 'react-native-svg';

import type { Data } from '@/data/live';

import { Hand, HandLoop } from './hand';
import type { Pose } from './hand-poses';
import { font, GUTTER, useTheme } from './theme';

// ---------------------------------------------------------------- text
/** Poster letters are narrow and tall, so they are used big. Small text is always the plain face. */
const SIZES = {
  giant: { fontSize: 88, lineHeight: 82, fontFamily: font.poster },
  huge: { fontSize: 64, lineHeight: 62, fontFamily: font.poster },
  big: { fontSize: 46, lineHeight: 47, fontFamily: font.poster },
  mid: { fontSize: 34, lineHeight: 37, fontFamily: font.poster },
  word: { fontSize: 27, lineHeight: 31, fontFamily: font.poster },
  body: { fontSize: 17, lineHeight: 26, fontFamily: font.body },
  strong: { fontSize: 17, lineHeight: 26, fontFamily: font.bold },
  small: { fontSize: 15, lineHeight: 22, fontFamily: font.medium },
} as const;
export type Size = keyof typeof SIZES;
export type Tone = 'ink' | 'soft' | 'ground' | 'paper' | 'danger';

/** No textAlign: text follows the right-to-left layout by itself. */
export function T({ size = 'body', tone = 'ink', style, ...rest }: TextProps & { size?: Size; tone?: Tone }) {
  const { c } = useTheme();
  const poster = size !== 'body' && size !== 'strong' && size !== 'small';
  return <Text maxFontSizeMultiplier={poster ? 1.15 : 1.6} {...rest} style={[SIZES[size], { color: c[tone], includeFontPadding: false }, style]} />;
}

// ---------------------------------------------------------------- page
/** The hand points the way back. In Hebrew that is to the right, where the fingers of the "mi" sign point. */
export function Back() {
  const router = useRouter();
  return (
    <Pressable role="button" accessibilityLabel="חזרה" onPress={() => { if (router.canGoBack()) router.back(); else router.replace('/'); }} style={({ pressed }) => [s.back, pressed && { transform: [{ translateX: 6 }] }]}>
      <T size="word">חזרה</T>
      <Hand pose="mi" scale={0.42} style={{ height: 40, marginTop: -26, marginEnd: -12 }} />
    </Pressable>
  );
}
/**
 * `lead`: a block that touches the edges of the screen, above the page. `top` is the colour behind the clock of the phone.
 * `still`: a page that is built to fit. It moves only if the letters of the phone are so big that it cannot.
 */
export function Screen({ children, title, back = false, action, footer, lead, top, still }: { children: ReactNode; title?: string; back?: boolean; action?: ReactNode; footer?: ReactNode; lead?: ReactNode; top?: string; still?: boolean }) {
  const { c } = useTheme();
  const inset = useSafeAreaInsets(), tabs = useSegments()[0] === '(tabs)';
  const [room, setRoom] = useState(0), [need, setNeed] = useState(0);
  return (
    <KeyboardAvoidingView behavior="padding" style={{ flex: 1, backgroundColor: c.ground }}>
      {/* The page passes under this strip and not under the clock and the battery. */}
      <View style={{ height: inset.top, backgroundColor: top ?? c.ground }} />
      <ScrollView keyboardShouldPersistTaps="handled" scrollEnabled={!still || need > room + 1} onLayout={(e) => setRoom(e.nativeEvent.layout.height)} onContentSizeChange={(_, h) => setNeed(h)} contentContainerStyle={{ flexGrow: 1, paddingBottom: still ? 0 : 48 }}>
        {lead}
        <View style={[s.page, { paddingTop: lead ? 28 : 18 }, still && { flexGrow: 1, gap: 18, justifyContent: 'space-between' }]}>
          {back && !lead ? <Back /> : null}
          {title ? <View style={s.head}><T size="giant" role="heading" style={{ flex: 1 }}>{title}</T>{action}</View> : null}
          {children}
        </View>
      </ScrollView>
      {footer ? <View style={{ paddingBottom: inset.bottom + 16, paddingTop: 8 }}><View style={[s.page, { gap: 4 }]}>{footer}</View></View> : tabs ? null : <View style={{ height: inset.bottom }} />}
    </KeyboardAvoidingView>
  );
}
export function Section({ title, children }: { title: string; children: ReactNode }) {
  return <View style={{ gap: 14 }}><T size="big" role="heading">{title}</T>{children}</View>;
}

// ---------------------------------------------------------------- shapes
/** Four corners cut by hand: never quite square, and always the same for the same seed. */
function cutBox(w: number, h: number, seed: number) {
  const n = (k: number, max: number) => ((Math.sin(seed * 12.9 + k * 78.2) * 43758.5) % 1 + 1) % 1 * max;
  return `M${n(1, 4)} ${n(2, 5)}L${w - n(3, 5)} ${n(4, 4)}L${w - n(5, 3)} ${h - n(6, 5)}L${n(7, 5)} ${h - n(8, 4)}Z`;
}
export function Slab({ children, color, seed = 1, line, style }: { children: ReactNode; color?: string; seed?: number; /** only an outline */ line?: boolean; style?: StyleProp<ViewStyle> }) {
  const { c } = useTheme();
  const [box, setBox] = useState({ w: 0, h: 0 });
  const d = useMemo(() => cutBox(box.w, box.h, seed), [box, seed]);
  const fill = color ?? c.ink;
  return (
    <View style={style} onLayout={(e) => { const { width: w, height: h } = e.nativeEvent.layout; setBox((o) => (o.w === w && o.h === h ? o : { w, h })); }}>
      {box.w ? <Svg width={box.w} height={box.h} style={StyleSheet.absoluteFill} aria-hidden><Path d={d} fill={line ? 'none' : fill} stroke={fill} strokeWidth={line ? 3 : 0} /></Svg> : null}
      {children}
    </View>
  );
}

// ---------------------------------------------------------------- controls
export function Button({ title, onPress, kind = 'full', size = 'mid', disabled, busy, wide }: { title: string; onPress: () => void; kind?: 'full' | 'line' | 'danger'; size?: 'mid' | 'big'; disabled?: boolean; busy?: boolean; wide?: boolean }) {
  const { c } = useTheme();
  const color = kind === 'danger' ? c.danger : c.ink, text = kind === 'full' ? c.ground : color;
  return (
    <Pressable role="button" accessibilityLabel={title} aria-busy={busy} disabled={disabled || busy} onPress={onPress}
      style={({ pressed }) => [{ alignSelf: wide ? 'stretch' : 'flex-start', opacity: disabled ? 0.45 : 1, transform: [{ rotate: pressed ? '-1.6deg' : '0deg' }, { scale: pressed ? 0.97 : 1 }] }]}>
      <Slab seed={title.length} color={color} line={kind !== 'full'} style={[s.button, size === 'big' && { paddingHorizontal: 30, paddingVertical: 14 }]}>
        {busy ? <ActivityIndicator color={text} /> : null}
        <Text maxFontSizeMultiplier={1.15} style={[SIZES[size], { color: text, includeFontPadding: false, textAlign: 'center' }]}>{title}</Text>
      </Slab>
    </Pressable>
  );
}
/** A word that can be pressed. The ribbon under it says so. */
export function Word({ title, onPress, on, tone = 'ink', label }: { title: string; onPress: () => void; on?: boolean; tone?: Tone; label?: string }) {
  const { c } = useTheme();
  return (
    <Pressable role="button" accessibilityLabel={label ?? title} aria-pressed={on} onPress={onPress} style={({ pressed }) => [s.word, pressed && { opacity: 0.6 }]}>
      <T size="word" tone={tone}>{title}</T>
      <View style={{ height: on ? 9 : 3, backgroundColor: on ? c.paper : c[tone], borderWidth: on ? 2 : 0, borderColor: c[tone], marginTop: 2 }} />
    </Pressable>
  );
}
/** One of a few. The chosen one is cut out of ink. */
export function Pick<V extends string | number>({ options, value, onChange, label, size = 'mid' }: { options: readonly { id: V; label: string }[]; value: V; onChange: (v: V) => void; label: string; size?: 'mid' | 'big' }) {
  return (
    <View role="radiogroup" accessibilityLabel={label} style={s.pick}>
      {options.map((o, i) => {
        const on = o.id === value;
        const text = <T size={size} tone={on ? 'ground' : 'ink'}>{o.label}</T>;
        return (
          <Pressable key={o.id} role="radio" accessibilityLabel={o.label} aria-checked={on} onPress={() => onChange(o.id)}>
            {on ? <Slab seed={i + 3} style={s.option}>{text}</Slab> : <View style={s.option}>{text}</View>}
          </Pressable>
        );
      })}
    </View>
  );
}
export function Field({ label, error, hint, multiline, poster, style, ...rest }: TextInputProps & { label: string; error?: string | null; hint?: string; /** written in the big letters */ poster?: boolean }) {
  const { c } = useTheme();
  return (
    <View style={{ gap: 2 }}>
      <T size="small" tone="soft">{label}</T>
      <TextInput accessibilityLabel={label} aria-invalid={!!error} multiline={multiline} placeholderTextColor={c.soft} {...rest}
        style={[{ color: c.ink, borderBottomWidth: 5, borderColor: error ? c.danger : c.ink, paddingHorizontal: 0, paddingVertical: 6, minHeight: multiline ? 92 : 52, textAlignVertical: multiline ? 'top' : 'center', fontFamily: poster ? font.poster : font.body, fontSize: poster ? 46 : 18, outlineColor: c.paper }, style]} />
      {error ? <T size="small" tone="danger" role="alert">{error}</T> : hint ? <T size="small" tone="soft">{hint}</T> : null}
    </View>
  );
}

// ---------------------------------------------------------------- the three states every screen has
export function Loading({ text = 'רגע...' }: { text?: string }) {
  return <View style={s.state} role="status" accessibilityLabel={text}><HandLoop poses={['do', 're', 'mi', 'fa', 'sol']} every={320} scale={1.1} arm={90} /><T size="big">{text}</T></View>;
}
export function Say({ pose, title, text, children }: { pose: Pose; title: string; text: string; children?: ReactNode }) {
  return (
    <View style={{ gap: 14 }}>
      <Hand pose={pose} alive scale={1.35} arm={86} style={{ alignSelf: 'flex-end', marginBottom: 4 }} />
      <T size="huge" role="heading">{title}</T>
      <T>{text}</T>
      {children}
    </View>
  );
}
export function Failed({ retry }: { retry?: () => void }) {
  return <View role="alert"><Say pose="open" title="משהו נתקע" text="לא הצלחתי לקרוא את הנתונים מהטלפון.">{retry ? <Button title="לנסות שוב" onPress={retry} /> : null}</Say></View>;
}
/** Loading and error are handled once, here. */
export function Loaded<V>({ data, children }: { data: Data<V>; children: (value: V) => ReactNode }) {
  if (data.state === 'loading') return <Loading />;
  if (data.state === 'error') return <Failed retry={data.retry} />;
  return <>{children(data.value)}</>;
}

const s = StyleSheet.create({
  page: { paddingHorizontal: GUTTER, gap: 34, width: '100%', maxWidth: 680, alignSelf: 'center' },
  head: { flexDirection: 'row', alignItems: 'flex-end', gap: 12 },
  back: { height: 48, flexDirection: 'row-reverse', alignSelf: 'flex-start', alignItems: 'center' },
  button: { flexDirection: 'row', gap: 10, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 22, paddingVertical: 10, minHeight: 54 },
  word: { minHeight: 48, minWidth: 48, justifyContent: 'center', alignSelf: 'flex-start' },
  pick: { flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginHorizontal: -12 },
  option: { paddingHorizontal: 16, paddingVertical: 8, minHeight: 52, minWidth: 52, alignItems: 'center', justifyContent: 'center' },
  state: { gap: 14, paddingVertical: 60 },
});
