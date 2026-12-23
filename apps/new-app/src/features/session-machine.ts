/**
 * One status for a recording, and the only moves allowed between them. Pure, tested.
 *
 *   ready -> asking -> listening -> singing -> (listening again | saving) -> saved
 *   free singing skips "listening". Any live status can go to ready (cancel) or failed.
 */
export type Status = 'ready' | 'asking' | 'listening' | 'singing' | 'saving' | 'saved' | 'failed';

const ALLOWED: Record<Status, readonly Status[]> = {
  ready: ['asking'],
  asking: ['listening', 'singing', 'failed', 'ready'],
  listening: ['singing', 'failed', 'ready'],
  singing: ['listening', 'saving', 'failed', 'ready'],
  saving: ['saved', 'failed'],
  saved: [],
  failed: ['asking', 'ready'],
};
export function move(from: Status, to: Status): Status {
  if (!ALLOWED[from].includes(to)) throw new Error(`recording: ${from} -> ${to} is not allowed`);
  return to;
}
export const isLive = (s: Status) => s === 'listening' || s === 'singing' || s === 'asking';
