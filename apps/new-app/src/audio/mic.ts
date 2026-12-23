/** Raw sound from the microphone. Phone version (expo-audio stream). The browser version is mic.web.ts. */
import { getRecordingPermissionsAsync, requestRecordingPermissionsAsync, setAudioModeAsync, useAudioStream } from 'expo-audio';
import { useCallback, useRef } from 'react';

export type Sound = (samples: Float32Array, rate: number) => void;
export type Mic = { start: (onSound: Sound) => Promise<void>; stop: () => void };
export type MicPermission = 'yes' | 'no' | 'blocked';

export async function askMic(): Promise<MicPermission> {
  const now = await getRecordingPermissionsAsync();
  if (now.granted) return 'yes';
  const p = await requestRecordingPermissionsAsync();
  return p.granted ? 'yes' : p.canAskAgain ? 'no' : 'blocked';
}

export function useMic(): Mic {
  const listener = useRef<Sound | null>(null);
  const { stream } = useAudioStream({
    sampleRate: 48000, channels: 1, encoding: 'float32',
    onBuffer: (b) => listener.current?.(new Float32Array(b.data), b.sampleRate),
  });
  const start = useCallback(async (onSound: Sound) => {
    await setAudioModeAsync({ allowsRecording: true, playsInSilentMode: true, interruptionMode: 'doNotMix' });
    listener.current = onSound;
    await stream.start();
  }, [stream]);
  const stop = useCallback(() => {
    listener.current = null;
    try { stream.stop(); } catch { /* already released with the screen */ }
    setAudioModeAsync({ allowsRecording: false, playsInSilentMode: true }).catch(() => {});
  }, [stream]);
  return { start, stop };
}
