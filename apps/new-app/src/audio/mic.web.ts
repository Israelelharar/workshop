/** Browser version: Web Audio. The browser's own "voice call" cleaning is turned off, it bends singing. */
import { useCallback, useRef } from 'react';

import type { Mic, MicPermission, Sound } from './mic';

const WANT = { audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: false, channelCount: 1 } };

export async function askMic(): Promise<MicPermission> {
  if (!navigator.mediaDevices?.getUserMedia) return 'blocked';
  try {
    const s = await navigator.mediaDevices.getUserMedia(WANT);
    s.getTracks().forEach((t) => t.stop());
    return 'yes';
  } catch {
    return 'blocked';
  }
}

const WORKLET = `registerProcessor('tap', class extends AudioWorkletProcessor {
  constructor() { super(); this.b = new Float32Array(4096); this.n = 0; }
  process(i) { const x = i[0][0]; if (x) { this.b.set(x, this.n); this.n += x.length; if (this.n >= 4096) { this.port.postMessage(this.b.slice()); this.n = 0; } } return true; }
});`;

export function useMic(): Mic {
  const live = useRef<{ ctx: AudioContext; media: MediaStream } | null>(null);
  const stop = useCallback(() => {
    live.current?.media.getTracks().forEach((t) => t.stop());
    live.current?.ctx.close().catch(() => {});
    live.current = null;
  }, []);
  const start = useCallback(async (onSound: Sound) => {
    stop();
    const media = await navigator.mediaDevices.getUserMedia(WANT);
    const ctx = new AudioContext();
    live.current = { ctx, media };
    const url = URL.createObjectURL(new Blob([WORKLET], { type: 'text/javascript' }));
    await ctx.audioWorklet.addModule(url);
    URL.revokeObjectURL(url);
    const node = new AudioWorkletNode(ctx, 'tap', { numberOfOutputs: 0 });
    node.port.onmessage = (e: MessageEvent<Float32Array>) => onSound(e.data, ctx.sampleRate);
    ctx.createMediaStreamSource(media).connect(node);
    await ctx.resume();
  }, [stop]);
  return { start, stop };
}
