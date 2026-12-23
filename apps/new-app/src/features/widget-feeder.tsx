import { useEffect } from 'react';

import { useData } from '@/data/live';
import { dayKey, minutesOf } from '@/data/stats';
import { getTakes } from '@/data/store';

import { updateWidget } from './home-widget';

/** Keeps the home screen widget up to date after every practice. Draws nothing. */
export function WidgetFeeder() {
  const data = useData(async () => {
    const takes = await getTakes({ limit: 60 }), last = takes[0];
    if (!last) return 'עוד לא תרגלת';
    const d = new Date(last.createdAt), minutes = Math.max(1, Math.round(minutesOf(takes.filter((t) => dayKey(t.createdAt) === dayKey(last.createdAt)))));
    return `תרגול אחרון: ${d.getDate()}.${d.getMonth() + 1}, ${minutes === 1 ? 'דקה' : `${minutes} דקות`}`;
  });
  useEffect(() => {
    if (data.state !== 'ready') return;
    try { updateWidget({ line: data.value }); } catch (e) { console.warn('widget', e); }
  }, [data]);
  return null;
}
