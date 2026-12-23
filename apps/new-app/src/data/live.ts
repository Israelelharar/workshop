/** Screens read through useData: loading, error and data in one place, and a refresh after every change. */
import { useCallback, useEffect, useRef, useState } from 'react';
import { AppState } from 'react-native';

const listeners = new Set<() => void>();
export function changed() { for (const l of [...listeners]) l(); }

/** Back to the app, maybe on a new day: "today" is counted again. */
AppState.addEventListener('change', (s) => { if (s === 'active') changed(); });

export type Data<T> = { state: 'loading' } | { state: 'error'; retry: () => void } | { state: 'ready'; value: T };

export function useData<T>(load: () => Promise<T>, key = ''): Data<T> {
  const [data, setData] = useState<Data<T>>({ state: 'loading' });
  const [tick, setTick] = useState(0);
  const latest = useRef(load);
  useEffect(() => { latest.current = load; });
  const retry = useCallback(() => { setData({ state: 'loading' }); setTick((n) => n + 1); }, []);

  useEffect(() => {
    let run = 0;
    const refresh = () => {
      const mine = ++run;
      latest.current().then(
        (value) => { if (mine === run) setData({ state: 'ready', value }); },
        (e) => { console.warn('load failed', e); if (mine === run) setData({ state: 'error', retry }); },
      );
    };
    refresh();
    listeners.add(refresh);
    return () => { listeners.delete(refresh); run = Infinity; };
  }, [key, tick, retry]);
  return data;
}
