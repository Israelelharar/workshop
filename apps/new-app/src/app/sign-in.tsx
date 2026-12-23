import { useRouter } from 'expo-router';
import { useEffect, useState } from 'react';
import { View } from 'react-native';

import { authMessage, useAccount } from '@/cloud/account';
import { googleReady } from '@/cloud/client';
import { Button, Field, Say, Screen, T } from '@/ui/kit';

const EMAIL = /^\S+@\S+\.\S{2,}$/;

export default function SignIn() {
  const router = useRouter();
  const a = useAccount();
  const [email, setEmail] = useState('');
  const [code, setCode] = useState('');
  const [step, setStep] = useState<'email' | 'code'>('email');
  const [busy, setBusy] = useState<'mail' | 'google' | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [google, setGoogle] = useState(false);
  useEffect(() => {
    let on = true;
    googleReady().then((x) => { if (on) setGoogle(x); }, () => {});
    return () => { on = false; };
  }, []);
  useEffect(() => {
    if (!a.email) return;
    if (router.canGoBack()) router.back(); else router.replace('/profile');
  }, [a.email, router]);

  if (!a.available) return <Screen back><Say pose="open" title="הכניסה לחשבון עוד לא מחוברת" text="בינתיים הכול עובד ונשמר בטלפון הזה." /></Screen>;

  const run = async (what: 'mail' | 'google', fn: () => Promise<unknown>) => {
    setBusy(what); setError(null);
    try { await fn(); } catch (e) { console.warn('sign in', e); setError(authMessage(e)); } finally { setBusy(null); }
  };
  const send = () => {
    if (!EMAIL.test(email.trim())) { setError('כתובת המייל לא נראית נכונה.'); return; }
    run('mail', async () => { await a.sendCode(email); setStep('code'); });
  };
  const check = () => {
    if (!/^\d{6,8}$/.test(code.trim())) { setError('הקוד הוא מספר בן 6 ספרות לפחות.'); return; }
    run('mail', () => a.checkCode(email, code));
  };

  return (
    <Screen back title={step === 'email' ? 'לשמור את ההתקדמות' : 'הקוד נשלח'}>
      <View>
        <T>{step === 'email' ? 'עם חשבון, התרגולים והשירים נשמרים גם בענן. ההקלטות עצמן נשארות בטלפון.' : `שלחתי קוד אל ${email.trim()}. אם הוא לא מגיע, כדאי לבדוק בדואר הזבל.`}</T>
      </View>
      {google && step === 'email' ? <><Button title="כניסה עם Google" busy={busy === 'google'} disabled={!!busy} onPress={() => { run('google', a.google); }} /><T size="small" tone="soft">או עם קוד במייל</T></> : null}
      <View style={{ gap: 20 }}>
        {step === 'email' ? <>
          <Field label="כתובת מייל" value={email} onChangeText={setEmail} error={error} keyboardType="email-address" autoCapitalize="none" autoComplete="email" autoCorrect={false} style={{ direction: 'ltr', textAlign: 'left' }} onSubmitEditing={send} returnKeyType="send" />
          <Button title="לשלוח לי קוד" kind={google ? 'line' : 'full'} busy={busy === 'mail'} disabled={!!busy} onPress={send} />
        </> : <>
          <Field label="הקוד מהמייל" value={code} onChangeText={setCode} error={error} keyboardType="number-pad" autoComplete="one-time-code" maxLength={8} autoFocus style={{ direction: 'ltr', textAlign: 'center', fontSize: 26, letterSpacing: 6 }} onSubmitEditing={check} />
          <Button title="כניסה" busy={busy === 'mail'} disabled={!!busy} onPress={check} />
          <Button title="להחליף מייל או לבקש קוד חדש" kind="line" onPress={() => { setStep('email'); setCode(''); setError(null); }} />
        </>}
      </View>
    </Screen>
  );
}
