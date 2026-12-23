import { useEffect, useRef, useState } from 'react';
import { View, type StyleProp, type ViewStyle } from 'react-native';
import Animated, { cancelAnimation, Easing, useAnimatedProps, useAnimatedStyle, useDerivedValue, useReducedMotion, useSharedValue, withRepeat, withSequence, withTiming, type SharedValue } from 'react-native-reanimated';
import Svg, { G, Path } from 'react-native-svg';

import { FINGER_W, fingerPath, palmPath, POSES, THUMB_W, thumbPath, type Pose } from './hand-poses';
import { useTheme } from './theme';

const APath = Animated.createAnimatedComponent(Path);
/** Drawing space of one hand, in its own units: from x -62 to 122, and 136 above the wrist. */
const LEFT = 62, WIDE = 184, UP = 136;

type Props = {
  pose: Pose;
  /** Size of one unit in pixels. 1 = a hand about 120 px wide. */
  scale?: number;
  /** Length of the arm below the wrist, in units. 0 = only the hand. */
  arm?: number;
  color?: string;
  /** What shows between the fingers: the ground behind the hand. */
  cut?: string;
  /** Length of each finger, 1 = as drawn. */
  fingers?: readonly number[];
  /** A small sway, for a hand that waits. */
  alive?: boolean;
  style?: StyleProp<ViewStyle>;
};

/** Decoration for screen readers: everything the hand says is also written in words. */
export function Hand({ pose, scale = 1, arm = 0, color, cut, fingers, alive, style }: Props) {
  const { c } = useTheme();
  const ink = color ?? c.ink, gap = cut ?? c.ground, calm = useReducedMotion();
  const [first] = useState(pose);
  const shown = useRef(pose);
  const from = useSharedValue(POSES[first]), to = useSharedValue(POSES[first]), t = useSharedValue(1);
  const now = useDerivedValue(() => { const a = from.value, b = to.value, k = t.value; return k === 1 ? b : a.map((x, i) => x + (b[i] - x) * k); });
  useEffect(() => {
    if (shown.current === pose) return;
    shown.current = pose;
    from.set(now.get());
    to.set(POSES[pose]);
    t.set(calm ? 1 : 0);
    if (!calm) t.set(withTiming(1, { duration: 260, easing: Easing.out(Easing.back(1.4)) }));
  }, [pose, calm, from, to, t, now]);

  const sway = useSharedValue(0);
  useEffect(() => {
    if (!alive || calm) return;
    sway.set(withRepeat(withSequence(withTiming(3, { duration: 1500, easing: Easing.inOut(Easing.quad) }), withTiming(-3, { duration: 1900, easing: Easing.inOut(Easing.quad) })), -1, true));
    return () => { cancelAnimation(sway); sway.set(0); };
  }, [alive, calm, sway]);
  const lean = useAnimatedStyle(() => ({ transform: [{ rotate: `${sway.value}deg` }] }));

  const down = arm ? arm : 20, w = WIDE * scale, h = (UP + down) * scale;
  return (
    <View aria-hidden pointerEvents="none" importantForAccessibility="no-hide-descendants" style={[{ width: w, height: h }, style]}>
      {/* Turns around the elbow, not around the middle of the picture. */}
      <Animated.View style={[{ width: w, height: h, transformOrigin: [LEFT * scale, h, 0] }, lean]}>
        <Svg width={w} height={h} viewBox={`${-LEFT} ${-UP} ${WIDE} ${UP + down}`}>
          {arm ? (
            <G>
              <Path d={`M-16 34L15 31L${20 + arm * 0.05} ${arm + 2}L${-22 - arm * 0.05} ${arm + 2}Z`} fill={ink} />
              <Path d="M-19 15L17 12L18 27L-19 31Z" fill={c.paper} stroke={ink} strokeWidth={3} />
            </G>
          ) : null}
          <Path d="M-13 14L-14 -8L13 -8L12 12Z" fill={ink} />
          {[3, 2, 1, 0].map((i) => <Stroke key={i} at={now} finger={i} long={fingers?.[i] ?? 1} ink={ink} cut={gap} />)}
          <Palm at={now} ink={ink} />
          <Stroke at={now} finger={-1} long={1} ink={ink} cut={gap} />
        </Svg>
      </Animated.View>
    </View>
  );
}

function Palm({ at, ink }: { at: SharedValue<number[]>; ink: string }) {
  const props = useAnimatedProps(() => ({ d: palmPath(at.value) }));
  return <APath animatedProps={props} fill={ink} />;
}
/** A finger, drawn twice: a wider one in the colour of the ground, so it looks cut out of its neighbour. */
function Stroke({ at, finger, long, ink, cut }: { at: SharedValue<number[]>; finger: number; long: number; ink: string; cut: string }) {
  const size = useSharedValue(long), calm = useReducedMotion();
  useEffect(() => { size.set(calm ? long : withTiming(long, { duration: 700, easing: Easing.out(Easing.cubic) })); }, [long, calm, size]);
  const props = useAnimatedProps(() => ({ d: finger < 0 ? thumbPath(at.value) : fingerPath(at.value, finger, size.value) }));
  const w = finger < 0 ? THUMB_W : FINGER_W[finger];
  return (
    <>
      <APath animatedProps={props} fill="none" stroke={cut} strokeWidth={w + 7} strokeLinecap="round" strokeLinejoin="round" />
      <APath animatedProps={props} fill="none" stroke={ink} strokeWidth={w} strokeLinecap="round" strokeLinejoin="round" />
    </>
  );
}

/** A row of small still hands: the signs of an exercise, first note on the left. */
export function Signs({ poses, scale = 0.3, color, cut }: { poses: readonly Pose[]; scale?: number; color?: string; cut?: string }) {
  const { c } = useTheme();
  const ink = color ?? c.ink, gap = cut ?? c.ground, each = 150;
  return (
    <View aria-hidden importantForAccessibility="no-hide-descendants">
      <Svg width={each * poses.length * scale} height={136 * scale} viewBox={`-24 -116 ${each * poses.length} 136`}>
        {poses.map((p, i) => {
          const v = POSES[p];
          return (
            <G key={i} transform={`translate(${i * each} 0)`}>
              <Path d="M-13 18L-14 -8L13 -8L12 16Z" fill={ink} />
              {[3, 2, 1, 0].map((f) => <G key={f}><Path d={fingerPath(v, f)} fill="none" stroke={gap} strokeWidth={FINGER_W[f] + 8} strokeLinecap="round" /><Path d={fingerPath(v, f)} fill="none" stroke={ink} strokeWidth={FINGER_W[f]} strokeLinecap="round" /></G>)}
              <Path d={palmPath(v)} fill={ink} />
              <Path d={thumbPath(v)} fill="none" stroke={gap} strokeWidth={THUMB_W + 8} strokeLinecap="round" /><Path d={thumbPath(v)} fill="none" stroke={ink} strokeWidth={THUMB_W} strokeLinecap="round" />
            </G>
          );
        })}
      </Svg>
    </View>
  );
}

/** Goes through the signs again and again, like a teacher who waits for you to join. */
export function HandLoop({ poses, every = 620, ...rest }: Omit<Props, 'pose'> & { poses: readonly Pose[]; every?: number }) {
  const calm = useReducedMotion();
  const [i, setI] = useState(0);
  useEffect(() => {
    if (calm || poses.length < 2) return;
    const t = setInterval(() => setI((n) => n + 1), every);
    return () => clearInterval(t);
  }, [calm, poses.length, every]);
  return <Hand pose={poses[i % poses.length]} {...rest} />;
}
