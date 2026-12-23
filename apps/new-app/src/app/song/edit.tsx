import { useLocalSearchParams, useRouter } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';

import { useData } from '@/data/live';
import { checkSong, deleteSong, getSong, saveSong, type SongInput } from '@/data/store';
import type { Song } from '@/data/types';
import { confirm, say } from '@/ui/confirm';
import { Button, Failed, Field, Loading, Pick, Say, Screen, T } from '@/ui/kit';

export default function EditSong() {
  const { id } = useLocalSearchParams<{ id?: string }>();
  const data = useData(async () => (id ? await getSong(id) : null), id);
  if (data.state === 'loading') return <Screen back><Loading /></Screen>;
  if (data.state === 'error') return <Screen back><Failed retry={data.retry} /></Screen>;
  if (id && !data.value) return <Screen back><Say pose="open" title="השיר לא נמצא" text="אולי הוא נמחק." /></Screen>;
  return <Form song={data.value} />;
}

function Form({ song }: { song: Song | null }) {
  const router = useRouter();
  const [f, setF] = useState<SongInput>({ title: song?.title ?? '', artist: song?.artist ?? '', note: song?.note ?? '', status: song?.status ?? 'learning' });
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const set = (patch: Partial<SongInput>) => { setF((old) => ({ ...old, ...patch })); setError(null); };
  const save = async () => {
    const wrong = checkSong(f);
    if (wrong) { setError(wrong); return; }
    setBusy(true);
    try {
      const id = await saveSong(f, song?.id);
      if (song && router.canGoBack()) router.back(); else router.replace(`/song/${id}`);
    } catch { say('לא נשמר', 'אפשר לנסות שוב.'); setBusy(false); }
  };
  const remove = async () => {
    if (!(await confirm('למחוק את השיר?', 'השיר יימחק. ההקלטות שלו יישארו ברשימת התרגולים.', 'למחוק'))) return;
    try { await deleteSong(song!.id); router.dismissTo('/songs'); } catch { say('לא נמחק', 'אפשר לנסות שוב.'); }
  };
  return (
    <Screen back title={song ? 'עריכת השיר' : 'שיר חדש'} footer={<Button title="לשמור" size="big" busy={busy} onPress={save} />}>
      <Field poster label="שם השיר" value={f.title} onChangeText={(title) => set({ title })} error={error} autoFocus={!song} maxLength={81} />
      <Field label="זמר או זמרת (לא חובה)" value={f.artist} onChangeText={(artist) => set({ artist })} maxLength={80} />
      <Field label="מילים, אקורדים והערות (לא חובה)" value={f.note} onChangeText={(note) => set({ note })} multiline maxLength={2000} placeholder="למשל: לנשום לפני הפזמון" />
      <View style={{ gap: 6 }}><T size="small" tone="soft">מצב</T><Pick label="מצב השיר" options={[{ id: 'learning', label: 'לומד עכשיו' }, { id: 'ready', label: 'מוכן' }] as const} value={f.status} onChange={(status) => set({ status })} /></View>
      {song ? <Button title="למחוק את השיר" kind="danger" onPress={remove} /> : null}
    </Screen>
  );
}
