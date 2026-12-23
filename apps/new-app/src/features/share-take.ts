import { File, Paths } from 'expo-file-system';
import * as Sharing from 'expo-sharing';
import type { RefObject } from 'react';
import type { HostInstance } from 'react-native';
import { captureRef } from 'react-native-view-shot';

import { audioUri } from '@/audio/files';

export async function sharePicture(card: RefObject<HostInstance | null>, _text: string): Promise<'shared' | 'copied'> {
  const uri = await captureRef(card, { format: 'png', quality: 1 });
  await Sharing.shareAsync(uri.startsWith('file://') ? uri : `file://${uri}`, { mimeType: 'image/png', dialogTitle: 'לשתף את התוצאה' });
  return 'shared';
}
export async function shareRecording(audio: string, name: string) {
  const uri = await audioUri(audio);
  if (!uri) throw new Error('no file');
  // A copy with a readable name, instead of a long code.
  const copy = new File(Paths.cache, `${name.replace(/[^\p{L}\p{N} -]/gu, '').trim() || 'הקלטה'}.wav`);
  if (copy.exists) copy.delete();
  await new File(uri).copy(copy);
  await Sharing.shareAsync(copy.uri, { mimeType: 'audio/wav', dialogTitle: 'לשתף את ההקלטה' });
}
