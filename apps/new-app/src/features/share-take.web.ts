import type { RefObject } from 'react';
import type { HostInstance } from 'react-native';

import { audioUri } from '@/audio/files';

/** The browser shares words: through its share window when it has one, else to the clipboard. */
export async function sharePicture(_card: RefObject<HostInstance | null>, text: string): Promise<'shared' | 'copied'> {
  if (navigator.share) { await navigator.share({ text }); return 'shared'; }
  await navigator.clipboard.writeText(text);
  return 'copied';
}
export async function shareRecording(audio: string, name: string) {
  const uri = await audioUri(audio);
  if (!uri) throw new Error('no file');
  const a = document.createElement('a');
  a.href = uri;
  a.download = `${name}.wav`;
  a.click();
}
