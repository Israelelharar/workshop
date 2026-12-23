/**
 * The cloud account is optional. Without the two public values the app works fully on the phone
 * and says that signing in is not connected yet. Never put the service role key here.
 */
import { createClient, type SupabaseClient } from '@supabase/supabase-js';
import { AppState, Platform } from 'react-native';

import { deleteValue, getValue, setValue } from '@/data/store';

const url = process.env.EXPO_PUBLIC_SUPABASE_URL ?? '';
const key = process.env.EXPO_PUBLIC_SUPABASE_KEY ?? '';

export const cloud: SupabaseClient | null = url && key ? createClient(url, key, {
  auth: {
    // The app's private database. Android backup is off in app.json, so it never leaves the phone.
    storage: { getItem: (k) => getValue(`auth:${k}`), setItem: (k, v) => setValue(`auth:${k}`, v), removeItem: (k) => deleteValue(`auth:${k}`) },
    autoRefreshToken: true, persistSession: true, detectSessionInUrl: false, flowType: 'pkce',
  },
}) : null;

if (cloud && Platform.OS !== 'web') {
  AppState.addEventListener('change', (s) => { if (s === 'active') cloud.auth.startAutoRefresh(); else cloud.auth.stopAutoRefresh(); });
}

/** Google shows only when it is really switched on in the Supabase project. */
export async function googleReady(): Promise<boolean> {
  if (!cloud) return false;
  const r = await fetch(`${url}/auth/v1/settings`, { headers: { apikey: key } });
  if (!r.ok) return false;
  return !!((await r.json()) as { external?: { google?: boolean } }).external?.google;
}
