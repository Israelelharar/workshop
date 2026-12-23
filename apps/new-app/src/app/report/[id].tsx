import { useAudioPlayer, useAudioPlayerStatus } from 'expo-audio';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { useEffect, useMemo, useRef, useState } from 'react';
import { Pressable, View, type HostInstance } from 'react-native';

import { audioUri } from '@/audio/files';
import { triesOf, type Lesson } from '@/data/lesson';
import { getReached, getStudy, reach } from '@/data/lesson-store';
import { useData } from '@/data/live';
import { dayKey, whenText } from '@/data/stats';
import { deleteTake, getSong, getTake, updateTake } from '@/data/store';
import type { TakeWithLine } from '@/data/types';
import { stepPath, stepTitle, targetName, takeTitle } from '@/features/bits';
import { Marks } from '@/features/level-parts';
import { sharePicture, shareRecording } from '@/features/share-take';
import { CountUp, Raise, RangeRibbon, SkillLine, TakeGraph, TakeShape } from '@/ui/charts';
import { confirm, say } from '@/ui/confirm';
import { Hand } from '@/ui/hand';
import type { Pose } from '@/ui/hand-poses';
import { Back, Button, Failed, Field, Loading, Say, Screen, Section, Slab, T, Word } from '@/ui/kit';
import { font, GUTTER, Swapped, useTheme } from '@/ui/theme';
import { grade, howFar, SKILLS, tips, WARNINGS, type Tip } from '@/voice/coach';
import { exerciseById } from '@/voice/exercises';
import { noteName } from '@/voice/music';
import { levelOf, needed, songCheck, taskOf, type Try } from '@/voice/programme';
import { TRACE_STEP, unpackLine } from '@/voice/trace';
import { partOf } from '@/voice/tunes';

export default function ReportPage() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const router = useRouter();
  const data = useData(async () => {
    const take = await getTake(id);
    if (!take) return null;
    const [song, uri] = await Promise.all([take.songId ? getSong(take.songId) : null, take.audio ? audioUri(take.audio).catch(() => null) : null]);
    // The way on is offered after the exercise that was just done, not in an old report that is opened again.
    const [study, reached] = await Promise.all([getStudy(), getReached()]);
    const fresh = !!take.exercise && study.takes[0]?.id === take.id && dayKey(take.createdAt) === dayKey(study.now);
    const run = take.report.mark?.exam, exam = run ? triesOf(study.takes).filter((t) => t.exam === run) : null;
    // A new level: seen once, on the report of the try that opened it.
    const up = fresh && study.lesson.climb.level > reached.now ? study.lesson.climb.level : null;
    return { take, song: song?.title ?? null, uri, lesson: study.lesson, fresh, exam, up, songs: study.songs };
  }, id);
  if (data.state === 'loading') return <Screen back><Loading /></Screen>;
  if (data.state === 'error') return <Screen back><Failed retry={data.retry} /></Screen>;
  if (!data.value) return <Screen back><Say pose="open" title="התרגול לא נמצא" text="אולי הוא נמחק."><Button title="למסך הבית" onPress={() => router.replace('/')} /></Say></Screen>;
  return <ReportView key={id} {...data.value} />;
}

type Shown = { take: TakeWithLine; song: string | null; uri: string | null; lesson: Lesson; /** the exercise that was just done */ fresh: boolean; exam: Try[] | null; up: number | null; songs: { id: string; title: string }[] };
function ReportView({ take, song, uri, lesson: study, fresh, exam, up: now, songs }: Shown) {
  const lesson = fresh ? study : null;
  // Saving the level loads the page again without it, so it is kept here.
  const [up] = useState(now);
  useEffect(() => { if (up) reach(up, !!exam).catch(() => {}); }, [up, exam]);
  const { c } = useTheme();
  const router = useRouter();
  const r = take.report, e = take.exercise ? exerciseById(take.exercise) : null, title = takeTitle(take, song);
  const all = useMemo(() => tips(r), [r]), fixes = all.filter((t) => !t.good), good = all.filter((t) => t.good);
  const points = useMemo(() => unpackLine(take.line), [take.line]);
  const targets = useMemo(() => r.hits.map((h, i) => ({ midi: h.target + h.octaves * 12, from: h.from, to: h.to, name: targetName(take.exercise, r.hits.map((x) => x.target), i), hit: h.cents !== null && Math.abs(h.cents) < 20 })).filter((t) => t.to > t.from), [r, take.exercise]);
  const player = useAudioPlayer(uri ? { uri } : null, { updateInterval: 80 });
  const play = useAudioPlayerStatus(player);
  const card = useRef<HostInstance>(null);
  const [note, setNote] = useState(take.note);
  const silent = r.warnings.includes('silent');

  const seek = async (t: number) => {
    if (!uri) return;
    await player.seekTo(Math.max(0, t));
    player.play();
  };
  const toggle = async () => {
    if (play.playing) { player.pause(); return; }
    if (play.didJustFinish || play.currentTime >= play.duration - 0.1) await player.seekTo(0);
    player.play();
  };
  const result = r.scores.total !== null ? `ציון ${r.scores.total} מתוך 100, ${grade(r.scores.total)}` : r.range ? `הטווח שלי מ${noteName(r.range.low)} עד ${noteName(r.range.high)}` : 'תרגול שירה';
  const share = async (run: () => Promise<'shared' | 'copied' | void>) => {
    try {
      if ((await run()) === 'copied') say('הועתק', 'התוצאה הועתקה. אפשר להדביק אותה בכל מקום.');
    } catch (x) {
      // Closing the share window is not an error.
      if ((x as Error).name === 'AbortError') return;
      console.warn('share', x);
      say('השיתוף לא עבד', 'אפשר לנסות שוב.');
    }
  };
  const remove = async () => {
    if (!(await confirm('למחוק את התרגול?', 'התוצאה וההקלטה יימחקו. אי אפשר לבטל.', 'למחוק'))) return;
    try {
      player.pause();
      await deleteTake(take.id);
      if (router.canGoBack()) router.back(); else router.replace('/');
    } catch { say('לא נמחק', 'אפשר לנסות שוב.'); }
  };
  const save = (patch: Parameters<typeof updateTake>[1]) => { updateTake(take.id, patch).catch(() => say('לא נשמר', 'אפשר לנסות שוב.')); };
  const part = take.exercise ? partOf(take.exercise) : null, mark = r.mark;
  const again = () => (r.kind === 'ear' || e ? router.replace(stepPath(take.exercise!, mark?.level ?? study.climb.level)) : part ? router.replace(`/tune/sing?id=${part.id}&part=${part.part}`) : router.replace(take.songId ? `/sing?song=${take.songId}` : '/sing'));

  const spotName = (t: number, midi: number) => { const i = r.hits.findIndex((h) => h.from === t); return i < 0 ? noteName(midi) : targetName(take.exercise, r.hits.map((h) => h.target), i); };
  const range = r.kind === 'range' && !silent ? r.range : null;
  // The hand says the same as the first line under it.
  const pose: Pose = silent ? 'open' : range ? 'si' : ['flat', 'sink'].includes(fixes[0]?.id) || (fixes[0]?.id === 'one' && (r.hits[0]?.cents ?? 0) < 0) ? 'up' : ['sharp', 'climb', 'one'].includes(fixes[0]?.id) ? 'down' : (r.scores.total ?? 0) >= 64 ? 'ok' : 'sol';

  const lead = (
    <Swapped>
      <Panel card={card} pose={pose} ribbon={silent || !points.length ? null : <TakeShape points={points} />}>
        <T size="small">{title}{title.endsWith('?') ? '' : '.'} {whenText(take.createdAt)}</T>
        {r.scores.total !== null && !range ? (
          <View accessible accessibilityLabel={`ציון ${r.scores.total} מתוך 100, ${grade(r.scores.total)}`}>
            <CountUp to={r.scores.total}>{(n) => <T style={{ fontFamily: font.poster, fontSize: 204, lineHeight: 172, alignSelf: 'flex-start' }} maxFontSizeMultiplier={1}>{n}</T>}</CountUp>
            <T size="big">{grade(r.scores.total)}</T>
          </View>
        ) : range ? <View><T style={{ fontFamily: font.poster, fontSize: 150, lineHeight: 130, alignSelf: 'flex-start' }} maxFontSizeMultiplier={1}>{Math.round(range.high - range.low)}</T><T size="big">חצאי טון</T></View>
          : <T size="huge">{silent ? 'לא שמעתי' : 'קצר מדי לציון'}</T>}
      </Panel>
    </Swapped>
  );

  return (
    <Screen lead={lead} top={c.ink} footer={exam && mark ? <ExamStep level={mark.level} run={mark.exam!} tries={exam} /> : lesson ? <NextStep lesson={lesson} songs={songs} /> : null}>
      {up ? <LevelUp level={up} finished={study.climb.finished} /> : null}
      {mark ? <Judged take={take} study={study} /> : null}
      {r.warnings.length ? <View style={{ gap: 8 }}>{r.warnings.map((w) => <T key={w} size="strong">{WARNINGS[w]}</T>)}</View> : null}
      {range ? (
        <View style={{ gap: 14 }}>
          <RangeRibbon low={range.low} high={range.high} />
          <T>{range.high - range.low >= 5 ? 'הטווח נשמר, וכל התרגילים מותאמים אליו מעכשיו.' : 'נשמעו מעט צלילים, אז הטווח לא נשמר. כדאי לנסות שוב, לרדת ולעלות יותר.'} מדדתי צלילים שהחזקת לפחות חצי שנייה.</T>
        </View>
      ) : null}

      {fixes.length ? <TipBlock tip={fixes[0]} main quiet={!!lesson} /> : null}
      {silent || !fixes[0]?.exercise ? <Button title={silent ? 'לנסות שוב' : 'עוד פעם'} kind={(lesson || exam) && !silent ? 'line' : 'full'} size="big" onPress={again} /> : null}
      {fixes.length > 1 ? <Section title="ואחר כך">{fixes.slice(1, 3).map((t) => <TipBlock key={t.id} tip={t} />)}</Section> : null}
      {good.length ? <Section title="מה הולך טוב">{good.slice(0, 3).map((t) => <View key={t.id}><T size="mid">{t.title}</T><T>{t.text}</T></View>)}</Section> : null}
      {!all.length && !silent && !range && r.kind !== 'ear' && !mark ? <T>ההקלטה קצרה מדי בשביל הסבר מפורט. כדאי לשיר לפחות חצי דקה.</T> : null}

      {points.length && !silent ? (
        <Section title="הקו של הקול">
          <View style={{ marginHorizontal: -8 }}><TakeGraph points={points} targets={targets} to={Math.max(4, points.length * TRACE_STEP)} now={uri ? play.currentTime : undefined} spots={r.spots} onSeek={seek} /></View>
          {uri ? (
            <>
              <Button title={play.playing ? 'לעצור' : 'להקשיב להקלטה'} onPress={toggle} />
              <T size="small" tone="soft">נגיעה בקו מנגנת משם.{r.spots.length ? ' המשולשים מסמנים מקומות שכדאי לשמוע שוב.' : ''}{targets.length ? ' צליל חיוור הוא צליל שזז מהמקום.' : ''}</T>
            </>
          ) : <T size="small" tone="soft">ההקלטה עצמה לא נמצאת בטלפון הזה, רק התוצאה.</T>}
        </Section>
      ) : null}

      {r.spots.length ? (
        <Section title="לשמוע שוב">
          <View>{r.spots.map((x) => <Spot key={x.t} time={clock(x.t)} text={`${spotName(x.t, x.midi)}: ${howFar(x.cents)}`} onPress={uri ? () => seek(x.t - 0.4) : undefined} />)}</View>
        </Section>
      ) : null}

      {(['pitch', 'steady', 'breath', 'volume'] as const).some((k) => r.scores[k] !== null) && !range ? <Section title="לפי נושא"><View style={{ gap: 8 }}>{(['pitch', 'steady', 'breath', 'volume'] as const).filter((k) => r.scores[k] !== null).map((k) => <SkillLine key={k} label={SKILLS[k].short} value={r.scores[k]!} />)}</View></Section> : null}

      <Field label="הערה לעצמי" value={note} onChangeText={setNote} multiline maxLength={2000} placeholder="למשל: היה קל יותר כשנשמתי לפני הפזמון" onBlur={() => { if (note !== take.note) save({ note }); }} />
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', columnGap: 28, rowGap: 10 }}>
        {!silent && fixes[0]?.exercise ? <Word title="עוד פעם" onPress={again} /> : null}
        <Word title={take.starred ? 'מסומן' : 'לסמן'} label={take.starred ? 'להוריד את הסימון' : 'לסמן את התרגול'} on={take.starred} onPress={() => save({ starred: !take.starred })} />
        <Word title="לשתף" label="לשתף את התוצאה" onPress={() => { share(() => sharePicture(card, `${title}: ${result}. נבדק באפליקציה קול מפותח.`)); }} />
        {take.audio && uri ? <Word title="לשמור הקלטה" label="לשתף או לשמור את ההקלטה" onPress={() => { share(() => shareRecording(take.audio!, title)); }} /> : null}
        <Word title="למחוק" label="למחוק את התרגול" tone="danger" onPress={() => { remove(); }} />
      </View>
    </Screen>
  );
}

const clock = (t: number) => `${Math.floor(t / 60)}:${String(Math.floor(t % 60)).padStart(2, '0')}`;

/** The dark top of the page. It is also the picture that is shared. */
function Panel({ card, pose, ribbon, children }: { card: React.RefObject<HostInstance | null>; pose: Pose; ribbon: React.ReactNode; children: React.ReactNode }) {
  const { c, dark } = useTheme();
  return (
    <View ref={card} collapsable={false} style={{ backgroundColor: c.ground, paddingTop: 18, overflow: 'hidden' }}>
      {/* The clock and the battery of the phone stand on this panel, so they change with it. */}
      <StatusBar style={dark ? 'light' : 'dark'} />
      <View style={{ width: '100%', maxWidth: 680, alignSelf: 'center', paddingHorizontal: GUTTER }}>
        <Back />
        {/* `end` and not `left`: Android turns left and right around in Hebrew, and the hand stood on the number. */}
        <Raise from={320} style={{ position: 'absolute', end: -22, bottom: -140 }}><Hand pose={pose} alive scale={1.16} arm={240} /></Raise>
        <View style={{ minHeight: 288, gap: 8, paddingTop: 6 }}>{children}</View>
      </View>
      <View style={{ width: '100%', maxWidth: 680, alignSelf: 'center', height: ribbon ? 108 : 24 }}>{ribbon}</View>
    </View>
  );
}

/** Was it enough for the level, and what is still missing. */
function Judged({ take, study }: { take: TakeWithLine; study: Lesson }) {
  const { level, ok } = take.report.mark!, tune = take.exercise!.startsWith('tune:'), task = tune ? null : taskOf(level, take.exercise!);
  const v = tune ? songCheck(take.report, levelOf(level).song) : task?.check(take.report), state = tune ? null : study.climb.tasks(level)[take.exercise!];
  if (!v) return null;
  return (
    <View style={{ gap: 6 }}>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: 14, flexWrap: 'wrap' }}><T size="huge" role="heading">{ok === null ? 'לא נספר' : ok ? 'עבר!' : 'עוד לא'}</T>{state ? <Marks n={state.dots} size={1.15} /> : null}</View>
      <T>{ok === null ? 'ההקלטה לא מספיק ברורה כדי לשפוט, אז היא לא נחשבת לטובה ולא לרעה.' : `${v.got}. צריך: ${task ? task.want : `רוב הצלילים במקום, ובסטייה של עד ${levelOf(level).song}`}.`}</T>
      {state?.done ? <T size="small" tone="soft">{`המשימה הזאת ברמה ${level} כבר שלך.`}</T> : state?.another ? <T size="small" tone="soft">שלוש פעמים טובות. עוד פעם אחת ביום אחר, וזה שלך.</T> : null}
    </View>
  );
}
function LevelUp({ level, finished }: { level: number; finished: boolean }) {
  const router = useRouter(), l = levelOf(level);
  return (
    <Slab seed={7} style={{ padding: 22, gap: 6, marginHorizontal: -8 }}>
      <Swapped>
        <View style={{ flexDirection: 'row', alignItems: 'flex-end', justifyContent: 'space-between' }}>
          <View style={{ flex: 1 }}><T size="small">{finished ? 'עברת את כל המסלול' : 'עלית רמה'}</T><T size="huge" role="alert">{finished ? 'איזה כיף לשמוע אותך' : `${l.n}. ${l.name}`}</T></View>
          <Hand pose="ok" alive scale={0.8} />
        </View>
        {finished ? null : <T>{l.goal}</T>}
        <Word title="למסלול" onPress={() => router.navigate('/practice')} />
      </Swapped>
    </Slab>
  );
}
/** A test: all the tasks of a level, one after the other. */
function ExamStep({ level, run, tries }: { level: number; run: string; tries: Try[] }) {
  const router = useRouter(), { c } = useTheme(), all = needed(level), did = new Set(tries.map((t) => t.id)), good = new Set(tries.filter((t) => t.ok).map((t) => t.id));
  const next = all.find((t) => !did.has(t.id)), failed = all.filter((t) => did.has(t.id) && !good.has(t.id));
  return (
    <View style={{ borderTopWidth: 4, borderColor: c.ink, marginHorizontal: -GUTTER, marginTop: -8, paddingHorizontal: GUTTER, paddingTop: 12, gap: 6 }}>
      <T size="small">{next ? `מבחן לרמה ${level}: ${did.size} מתוך ${all.length}. הבא: ${stepTitle(next.id, [])}` : failed.length ? `המבחן נגמר. כדאי לחזק: ${failed.map((t) => stepTitle(t.id, [])).join(', ')}` : `עברת את המבחן של רמה ${level}`}</T>
      <Button wide size="big" title={next ? 'לשלב הבא' : 'למסלול'} onPress={() => { if (next) router.replace(stepPath(next.id, level, run)); else router.dismissTo('/practice'); }} />
    </View>
  );
}

/** Always at the bottom of the screen after an exercise: on to the next one, without going home in between. */
function NextStep({ lesson: { steps, done, next }, songs }: { lesson: Lesson; songs: { id: string; title: string }[] }) {
  const router = useRouter();
  const { c } = useTheme();
  return (
    <View style={{ borderTopWidth: 4, borderColor: c.ink, marginHorizontal: -GUTTER, marginTop: -8, paddingHorizontal: GUTTER, paddingTop: 12, gap: 6 }}>
      <T size="small">{next ? `${done} מתוך ${steps.length} שלבים בוצעו. הבא: ${stepTitle(next.id, songs)}` : 'סיימת את האימון של היום'}</T>
      <Button wide title={next ? 'לשלב הבא' : 'למסך הבית'} size="big" onPress={() => { if (next) router.replace(stepPath(next.id, next.level)); else router.dismissTo('/'); }} />
    </View>
  );
}

function TipBlock({ tip, main, quiet }: { tip: Tip; main?: boolean; /** another button on the screen is the main one */ quiet?: boolean }) {
  const router = useRouter();
  const e = tip.exercise ? exerciseById(tip.exercise) : null;
  return (
    <View style={{ gap: main ? 12 : 4 }}>
      <T size={main ? 'huge' : 'mid'} role="heading">{tip.title}</T>
      <T>{tip.text}{tip.todo ? ` ${tip.todo}` : ''}</T>
      {e ? main ? <Button kind={quiet ? 'line' : 'full'} title={`לתרגל: ${e.title}`} onPress={() => router.replace(`/exercise/${e.id}`)} /> : <Word title={`לתרגל: ${e.title}`} onPress={() => router.replace(`/exercise/${e.id}`)} /> : null}
    </View>
  );
}

function Spot({ time, text, onPress }: { time: string; text: string; onPress?: () => void }) {
  return (
    <Pressable role={onPress ? 'button' : undefined} accessibilityLabel={`${text}, בזמן ${time}${onPress ? '. לנגן' : ''}`} disabled={!onPress} onPress={onPress} style={({ pressed }) => ({ flexDirection: 'row', alignItems: 'center', gap: 16, minHeight: 50, transform: [{ translateX: pressed ? -8 : 0 }] })}>
      <T size="big" style={{ width: 66 }}>{time}</T><T size="strong" style={{ flex: 1 }}>{text}</T>
    </Pressable>
  );
}
