/** Recordings live in the app's private folder on the phone. The database keeps only the file name. */
import { Directory, File, Paths } from 'expo-file-system';

const folder = () => {
  const d = new Directory(Paths.document, 'takes');
  if (!d.exists) d.create({ intermediates: true });
  return d;
};

export async function saveAudio(id: string, wav: Uint8Array): Promise<string> {
  const f = new File(folder(), `${id}.wav`);
  f.create({ overwrite: true });
  f.write(wav);
  return f.name;
}
/** Address to play from, or null when the file is gone. */
export async function audioUri(name: string): Promise<string | null> {
  const f = new File(folder(), name);
  return f.exists ? f.uri : null;
}
export async function removeAudio(name: string) {
  const f = new File(folder(), name);
  if (f.exists) f.delete();
}
export async function tempWav(name: string, wav: Uint8Array): Promise<string> {
  const f = new File(Paths.cache, name);
  f.create({ overwrite: true });
  f.write(wav);
  return f.uri;
}
