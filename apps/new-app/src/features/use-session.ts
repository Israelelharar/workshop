/** Runs one recording: guide notes, microphone, live line, analysis, saving. Exercises and free singing use the same path. */
import { useKeepAwake } from 'expo-keep-awake';
import { useCallback, useEffect, useRef, useState } from 'react';
import { AppState } from 'react-native';

import { saveAudio } from '@/audio/files';
import { playGuide, stopGuide } from '@/audio/guide';
import { askMic, useMic } from '@/audio/mic';
import { addTake, newId } from '@/data/store';
import { analyze, type Kind, type Report, type Round } from '@/voice/analyze';
import type { ExerciseRound } from '@/voice/exercises';
import { hzToMidi } from '@/voice/music';
import { PitchTracker, type Frame } from '@/voice/pitch';
import { encodeWav, floatToInt16 } from '@/voice/synth';
import { packLine, type TracePoint } from '@/voice/trace';

import { isLive, move, type Status } from './session-machine';

export const MAX_FREE_SECONDS = 360;
export type Live = { points: TracePoint[]; now: number; midi: number | null; db: number };
export type Fault = 'mic-no' | 'mic-blocked' | 'mic-error' | 'left' | 'save';

const wait = (ms: number) => new Promise<void>((r) => setTimeout(r, ms));
const QUIET: Live = { points: [], now: 0, midi: null, db: -90 };

export function useSession({ exercise, songId, kind, rounds, mark, onSaved }: { exercise: string | null; songId: string | null; kind: Kind; rounds: ExerciseRound[]; /** was it good enough for the level */ mark?: (r: Report) => Report['mark']; onSaved: (id: string) => void }) {
  useKeepAwake();
  const mic = useMic();
  const [status, setStatus] = useState<Status>('ready');
  const [round, setRound] = useState(0);
  /** Time inside the recording when the current round began. */
  const [roundFrom, setRoundFrom] = useState(0);
  const [live, setLive] = useState<Live>(QUIET);
  /** When the guide notes of this round began to play, so the hand can show them. */
  const [guideAt, setGuideAt] = useState<number | null>(null);
  const [fault, setFault] = useState<Fault | null>(null);
  const at = useRef<Status>('ready');
  /** Everything about the running take. A new object per take, so an old one can never write into a new one. */
  const take = useRef<{ stop: () => void; cancel: () => void } | null>(null);

  const go = useCallback((to: Status) => { at.current = move(at.current, to); setStatus(to); }, []);

  const start = useCallback(async () => {
    if (at.current !== 'ready' && at.current !== 'failed') return;
    setFault(null); setRound(0); setRoundFrom(0); setLive(QUIET);
    go('asking');

    let tracker: PitchTracker | null = null, dead = false, open = false, finish: (() => void) | null = null;
    const frames: Frame[] = [], pcm: Int16Array[] = [], done: Round[] = [];
    let samples = 0, clipped = 0, total = 0, sang = 0, silentSince = 0, startedAt = 0;
    const seconds = () => (tracker ? samples / tracker.rate : 0);
    const end = () => { open = false; finish?.(); finish = null; };
    const fail = (why: Fault, e?: unknown) => {
      if (dead) return;
      if (e) console.warn('recording failed', e);
      dead = true; end(); stopGuide(); mic.stop();
      setFault(why); go('failed');
    };
    take.current = { stop: end, cancel: () => { dead = true; end(); stopGuide(); mic.stop(); if (isLive(at.current)) go('ready'); } };

    const permission = await askMic().catch(() => 'no' as const);
    if (dead) return;
    if (permission !== 'yes') { fail(permission === 'blocked' ? 'mic-blocked' : 'mic-no'); return; }

    try {
      await mic.start((x, rate) => {
        if (!open || dead) return;
        tracker ??= new PitchTracker(rate);
        for (let i = 0; i < x.length; i += 4) if (Math.abs(x[i]) > 0.985) clipped++;
        total += x.length / 4;
        const out = tracker.push(x);
        samples += out.pcm.length;
        pcm.push(floatToInt16(out.pcm));
        frames.push(...out.frames);
        const last = out.frames[out.frames.length - 1];
        if (!last) return;
        for (const f of out.frames) if (f.hz > 0 && f.clarity > 0.8 && f.db > -55) { sang += 0.02; silentSince = f.t; }
        const from = Math.max(0, frames.length - 400);
        const tail = frames.slice(from).filter((_, i) => (i + from) % 2 === 0).map((f) => ({ t: f.t, midi: f.hz > 0 && f.clarity > 0.78 && f.db > -55 ? hzToMidi(f.hz) : null }));
        setLive({ points: tail, now: last.t, midi: tail.length ? tail[tail.length - 1].midi : null, db: last.db });
      });
    } catch (e) { fail('mic-error', e); return; }
    if (dead) { mic.stop(); return; }

    const plan: (ExerciseRound | null)[] = rounds.length ? rounds : [null];
    for (let i = 0; i < plan.length && !dead; i++) {
      const r = plan[i];
      setRound(i);
      if (r) {
        setGuideAt(null);
        go('listening');
        try { await playGuide(r.guide, () => setGuideAt(Date.now())); } catch (e) { fail('mic-error', e); return; }
        // Let the speaker go quiet, so the guide note is not heard as singing.
        await wait(250);
        if (dead) return;
      }
      const from = seconds();
      setRoundFrom(from);
      go('singing');
      sang = 0; silentSince = from; startedAt = Date.now(); open = true;
      const limit = r ? r.sing : MAX_FREE_SECONDS;
      await new Promise<void>((ok) => {
        const timer = setInterval(() => {
          const passed = (Date.now() - startedAt) / 1000;
          // Open exercises end by themselves after the singer stops.
          const rest = kind === 'range' ? 4 : 1.6;
          const over = passed > limit || (r?.open && sang > 0.8 && seconds() - silentSince > rest);
          // The microphone went silent on us: no sound arrived at all.
          const stuck = passed > 3 && seconds() === from;
          if (stuck) fail('mic-error', 'no sound arrives');
          else if (over) end();
        }, 100);
        finish = () => { clearInterval(timer); ok(); };
      });
      open = false;
      if (dead) return;
      done.push({ targets: r?.targets ?? [], from, to: seconds(), starts: r?.starts });
    }
    if (dead) return;
    mic.stop();
    go('saving');
    // Let the screen show "checking" before the heavy work.
    await wait(60);
    try {
      const { report, line } = analyze(frames, kind, done, total ? clipped / total : 0);
      const id = newId();
      report.mark = mark?.(report);
      const audio = tracker ? await saveAudio(id, encodeWav(pcm, (tracker as PitchTracker).rate)).catch((e) => { console.warn('sound not saved', e); return null; }) : null;
      await addTake({ id, exercise, songId, report, line: packLine(line), audio });
      go('saved');
      onSaved(id);
    } catch (e) {
      console.warn('saving failed', e);
      setFault('save'); go('failed');
    }
  }, [exercise, songId, kind, rounds, mark, mic, go, onSaved]);

  /** Ends the current round (or the free singing) and goes on. */
  const stop = useCallback(() => take.current?.stop(), []);
  const cancel = useCallback(() => take.current?.cancel(), []);

  useEffect(() => {
    // Leaving the app: Android cuts the microphone. Free singing keeps what was sung.
    const sub = AppState.addEventListener('change', (s) => {
      if (s !== 'background' || !isLive(at.current)) return;
      if (at.current === 'singing' && !rounds.length) take.current?.stop();
      else { take.current?.cancel(); setFault('left'); }
    });
    return () => sub.remove();
  }, [rounds.length]);
  useEffect(() => () => take.current?.cancel(), []);

  return { status, round, roundFrom, live, guideAt, fault, start, stop, cancel };
}
