import * as Linking from 'expo-linking';
import * as WebBrowser from 'expo-web-browser';
import { createContext, use, useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { AppState, Platform } from 'react-native';

import { changed } from '@/data/live';
import { getValue, hasOwnData, setValue, wipe } from '@/data/store';

import { cloud } from './client';
import { localRows, remoteRows } from './rows';
import { syncAll } from './sync';

export type SyncState = 'off' | 'syncing' | 'done' | 'failed' | 'other-account';
type Account = {
  /** False when the build has no cloud at all. */
  available: boolean;
  email: string | null;
  sync: SyncState;
  syncNow: () => Promise<void>;
  sendCode: (email: string) => Promise<void>;
  checkCode: (email: string, code: string) => Promise<void>;
  google: () => Promise<boolean>;
  signOut: () => Promise<void>;
  /** The phone holds another account's practice: erase it and bring this account's. */
  replaceLocal: () => Promise<void>;
  deleteAccount: () => Promise<void>;
};

const Ctx = createContext<Account | null>(null);
export function useAccount(): Account {
  const a = use(Ctx);
  if (!a) throw new Error('AccountProvider is missing');
  return a;
}

/** Errors from Supabase, in words. */
export function authMessage(e: unknown): string {
  const code = (e as { code?: string }).code ?? '', text = String((e as Error)?.message ?? e);
  if (/network|fetch/i.test(text)) return 'אין חיבור לאינטרנט. אפשר לנסות שוב כשיש.';
  if (code === 'otp_expired' || /expired|invalid.*token|token.*invalid/i.test(text)) return 'הקוד לא נכון או שפג הזמן שלו. אפשר לבקש קוד חדש.';
  if (/rate|seconds/i.test(`${code} ${text}`)) return 'ביקשת יותר מדי קודים. כדאי לחכות דקה ולנסות שוב.';
  if (/email/i.test(code)) return 'כתובת המייל לא נראית נכונה.';
  return 'משהו לא עבד. אפשר לנסות שוב.';
}

export function AccountProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<{ id: string; email: string } | null>(null);
  const [sync, setSync] = useState<SyncState>('off');
  const running = useRef<Promise<void> | null>(null);

  const syncNow = useCallback(async () => {
    if (!cloud || !user) return;
    running.current ??= (async () => {
      try {
        const owner = await getValue('sync-user');
        if (owner && owner !== user.id && (await hasOwnData())) { setSync('other-account'); return; }
        if (owner !== user.id) {
          for (const t of ['profiles', 'songs', 'takes']) await setValue(`cursor:${t}`, '');
          await setValue('sync-user', user.id);
        }
        setSync('syncing');
        const { down } = await syncAll(localRows, remoteRows(cloud));
        if (down) changed();
        setSync('done');
      } catch (e) {
        console.warn('sync failed', e);
        setSync('failed');
      } finally {
        running.current = null;
      }
    })();
    await running.current;
  }, [user]);

  useEffect(() => {
    if (!cloud) return;
    const { data } = cloud.auth.onAuthStateChange((_e, session) => {
      const u = session?.user;
      setUser((old) => (u ? (old?.id === u.id ? old : { id: u.id, email: u.email ?? '' }) : null));
      if (!u) setSync('off');
    });
    return () => data.subscription.unsubscribe();
  }, []);

  useEffect(() => {
    if (!user) return;
    const t = setTimeout(syncNow, 0);
    const sub = AppState.addEventListener('change', (s) => { if (s === 'active') syncNow(); });
    return () => { clearTimeout(t); sub.remove(); };
  }, [user, syncNow]);

  const value = useMemo<Account>(() => ({
    available: !!cloud,
    email: user?.email ?? null,
    sync, syncNow,
    sendCode: async (email) => {
      const { error } = await cloud!.auth.signInWithOtp({ email: email.trim(), options: { shouldCreateUser: true } });
      if (error) throw error;
    },
    checkCode: async (email, code) => {
      const { error } = await cloud!.auth.verifyOtp({ email: email.trim(), token: code.trim(), type: 'email' });
      if (error) throw error;
    },
    google: async () => {
      const redirectTo = Linking.createURL('sign-in');
      const { data, error } = await cloud!.auth.signInWithOAuth({ provider: 'google', options: { redirectTo, skipBrowserRedirect: true } });
      if (error) throw error;
      if (Platform.OS === 'web') { window.location.assign(data.url); return true; }
      const r = await WebBrowser.openAuthSessionAsync(data.url, redirectTo);
      if (r.type !== 'success') return false;
      const code = Linking.parse(r.url).queryParams?.code;
      if (typeof code !== 'string') throw new Error('no code');
      const done = await cloud!.auth.exchangeCodeForSession(code);
      if (done.error) throw done.error;
      return true;
    },
    signOut: async () => {
      await syncNow();
      await cloud?.auth.signOut({ scope: 'local' });
    },
    replaceLocal: async () => {
      await wipe();
      await setValue('sync-user', '');
      await syncNow();
    },
    deleteAccount: async () => {
      const { error } = await cloud!.rpc('delete_my_account');
      if (error) throw error;
      await setValue('sync-user', '');
      await cloud!.auth.signOut({ scope: 'local' });
    },
  }), [user, sync, syncNow]);

  return <Ctx value={value}>{children}</Ctx>;
}
