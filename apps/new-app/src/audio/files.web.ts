/** Browser version: recordings are kept in IndexedDB. */
function store<T>(mode: IDBTransactionMode, run: (s: IDBObjectStore) => IDBRequest<T>): Promise<T> {
  return new Promise((ok, no) => {
    const open = indexedDB.open('kol-audio', 1);
    open.onupgradeneeded = () => open.result.createObjectStore('takes');
    open.onerror = () => no(open.error);
    open.onsuccess = () => {
      const r = run(open.result.transaction('takes', mode).objectStore('takes'));
      r.onsuccess = () => ok(r.result);
      r.onerror = () => no(r.error);
    };
  });
}
const blob = (wav: Uint8Array) => new Blob([wav as Uint8Array<ArrayBuffer>], { type: 'audio/wav' });
const urls = new Map<string, string>();

export async function saveAudio(id: string, wav: Uint8Array): Promise<string> {
  await store('readwrite', (s) => s.put(blob(wav), `${id}.wav`));
  return `${id}.wav`;
}
export async function audioUri(name: string): Promise<string | null> {
  if (!urls.has(name)) {
    const b = await store<Blob | undefined>('readonly', (s) => s.get(name));
    if (!b) return null;
    urls.set(name, URL.createObjectURL(b));
  }
  return urls.get(name)!;
}
export async function removeAudio(name: string) {
  const u = urls.get(name);
  if (u) URL.revokeObjectURL(u);
  urls.delete(name);
  await store('readwrite', (s) => s.delete(name));
}
export async function tempWav(name: string, wav: Uint8Array): Promise<string> {
  const old = urls.get(`tmp:${name}`);
  if (old) URL.revokeObjectURL(old);
  const u = URL.createObjectURL(blob(wav));
  urls.set(`tmp:${name}`, u);
  return u;
}
