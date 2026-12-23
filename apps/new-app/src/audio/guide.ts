/** Plays the guide notes. The file is made on the phone, so it works with no internet. */
import { createAudioPlayer, type AudioPlayer } from 'expo-audio';

import { encodeWav, floatToInt16, GUIDE_RATE, renderTones, type Tone } from '@/voice/synth';

import { tempWav } from './files';

let player: AudioPlayer | null = null;
let ending: (() => void) | null = null;

export function stopGuide() {
  ending?.();
  ending = null;
  player?.remove();
  player = null;
}

/** Resolves when the notes ended, or when stopGuide was called. */
export async function playGuide(tones: readonly Tone[], onStart?: () => void): Promise<void> {
  stopGuide();
  const sound = renderTones(tones);
  const uri = await tempWav('guide.wav', encodeWav([floatToInt16(sound)], GUIDE_RATE));
  const p = createAudioPlayer({ uri }, { updateInterval: 100 });
  player = p;
  await new Promise<void>((done) => {
    ending = done;
    const sub = p.addListener('playbackStatusUpdate', (s) => { if (s.didJustFinish) end(); });
    // If the phone never reports the end, the length is known anyway.
    const timer = setTimeout(end, (sound.length / GUIDE_RATE) * 1000 + 1500);
    function end() { clearTimeout(timer); sub.remove(); done(); }
    p.play();
    onStart?.();
  });
  if (player === p) stopGuide();
}
