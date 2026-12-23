/**
 * Walks the whole app in a private Chrome, with a singer made of code instead of a microphone.
 * Reports console errors, sideways scroll and buttons too small for a finger, and saves a picture of every screen.
 *
 *   npx expo export --platform web --output-dir dist-web
 *   node scripts/serve-web.mjs 8098
 *   node scripts/walk.mjs <folder for pictures> [phone|desktop] [dark]
 */
import { spawn } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const [out, size = 'phone', theme = 'light'] = process.argv.slice(2);
if (!out) throw new Error('usage: walk.mjs <folder> [phone|desktop] [dark]');
mkdirSync(out, { recursive: true });
const BASE = process.env.BASE ?? 'http://127.0.0.1:8098';
const CHROME = process.env.CHROME ?? 'C:/Program Files/Google/Chrome/Application/chrome.exe';
const [W, H, DPR] = size === 'desktop' ? [1440, 900, 1] : (process.env.PHONE ?? '375x812x2').split('x').map(Number);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/** Replaces the microphone. __sing(notes) sings [{midi, dur, gap}] with harmonics; cents moves all of them. */
const SINGER = `(() => {
  let ctx, dest;
  navigator.mediaDevices.getUserMedia = async () => {
    if (window.__noMic) throw new DOMException('denied', 'NotAllowedError');
    ctx ??= new AudioContext(); dest ??= ctx.createMediaStreamDestination(); await ctx.resume();
    return dest.stream.clone();
  };
  window.__sing = (notes, { cents = 0, shake = 0 } = {}) => {
    let t = ctx.currentTime + 0.35;
    const wave = ctx.createPeriodicWave(new Float32Array(9), new Float32Array([0, 1, .7, .5, .4, .2, .12, .08, .05]));
    for (const n of notes) {
      const o = ctx.createOscillator(), g = ctx.createGain();
      o.setPeriodicWave(wave);
      const hz = (m) => 440 * 2 ** ((m + cents / 100 - 69) / 12);
      o.frequency.setValueAtTime(hz(n.midi), t);
      if (n.to) o.frequency.exponentialRampToValueAtTime(hz(n.to), t + n.dur);
      if (shake) for (let i = 0.1; i < n.dur; i += 0.12) o.frequency.linearRampToValueAtTime(hz(n.midi + (Math.random() - 0.5) * shake / 50), t + i);
      g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(0.3, t + 0.03); g.gain.setValueAtTime(0.3, t + n.dur - 0.04); g.gain.linearRampToValueAtTime(0, t + n.dur);
      o.connect(g).connect(dest); o.start(t); o.stop(t + n.dur);
      t += n.dur + (n.gap ?? 0);
    }
  };
})()`;
const CHECK = `(() => {
  const see = (e) => { const r = e.getBoundingClientRect(); return r.width > 0 && r.height > 0 && r.top < innerHeight * 3 && getComputedStyle(e).visibility !== 'hidden'; };
  const name = (e) => (e.getAttribute('aria-label') || e.innerText || e.tagName).trim().slice(0, 30);
  const press = [...document.querySelectorAll('[role=button],[role=radio],[role=tab],a[href],input,textarea,[role=switch]')].filter(see);
  return { sideways: document.documentElement.scrollWidth - innerWidth,
    small: press.filter((e) => { const r = e.getBoundingClientRect(); return (r.height < 43.5 || r.width < 40) && !(e.type === 'checkbox'); }).map((e) => name(e) + ' ' + Math.round(e.getBoundingClientRect().width) + 'x' + Math.round(e.getBoundingClientRect().height)),
    nameless: press.filter((e) => !name(e) || name(e) === e.tagName).length,
    cut: [...document.querySelectorAll('div[dir=auto],span')].filter((e) => see(e) && e.scrollWidth > e.clientWidth + 2 && getComputedStyle(e).overflow === 'hidden').map((e) => e.innerText.slice(0, 30)) };
})()`;

const dir = mkdtempSync(join(tmpdir(), 'kol-walk-'));
const chrome = spawn(CHROME, ['--headless=new', '--remote-debugging-port=0', `--user-data-dir=${dir}`, '--no-first-run', '--hide-scrollbars', '--autoplay-policy=no-user-gesture-required', '--mute-audio', 'about:blank'], { stdio: 'ignore' });
let bad = 0;
try {
  const pf = join(dir, 'DevToolsActivePort');
  for (let i = 0; i < 150 && !existsSync(pf); i++) await sleep(100);
  await sleep(300);
  const tab = (await (await fetch(`http://127.0.0.1:${readFileSync(pf, 'utf8').split('\n')[0]}/json`)).json()).find((t) => t.type === 'page');
  const ws = new WebSocket(tab.webSocketDebuggerUrl);
  await new Promise((r) => (ws.onopen = r));
  let id = 0, errors = [];
  const waiting = new Map();
  ws.onmessage = (m) => {
    const d = JSON.parse(m.data);
    if (d.id) { waiting.get(d.id)?.(d); waiting.delete(d.id); }
    else if (d.method === 'Runtime.exceptionThrown') errors.push((d.params.exceptionDetails.exception?.description ?? 'exception').slice(0, 400));
    else if (d.method === 'Runtime.consoleAPICalled' && ['error', 'warning'].includes(d.params.type)) errors.push(`${d.params.type}: ${d.params.args.map((a) => a.value ?? a.description ?? '').join(' ').slice(0, 300)}`);
    // Every confirm is answered with yes; what it asked is printed.
    else if (d.method === 'Page.javascriptDialogOpening') { console.log('  dialog:', d.params.message.split('\n')[0]); send('Page.handleJavaScriptDialog', { accept: true }); }
  };
  const send = (method, params = {}) => new Promise((r) => { waiting.set(++id, r); ws.send(JSON.stringify({ id, method, params })); });
  const js = async (expression) => {
    const r = (await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true })).result;
    if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? 'js failed');
    return r.result.value;
  };
  await send('Runtime.enable');
  await send('Page.enable');
  await send('Emulation.setDeviceMetricsOverride', { width: W, height: H, deviceScaleFactor: DPR, mobile: size === 'phone' });
  await send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: theme === 'dark' ? 'dark' : 'light' }] });
  await send('Page.addScriptToEvaluateOnNewDocument', { source: SINGER });

  /** The visible page only: the stack keeps older pages in the document, hidden. */
  const FIND = (text) => `[...document.querySelectorAll('[role=button],[role=radio],[role=tab],a,input,textarea,[role=switch]')].filter((e) => { const r = e.getBoundingClientRect(); return r.width && !e.closest('[aria-hidden=true],[inert]') && getComputedStyle(e).visibility !== 'hidden' && ((e.getAttribute('aria-label') ?? '') + '\\n' + (e.innerText ?? '')).includes(${JSON.stringify(text)}); }).at(-1)`;
  const until = async (expr, what, ms = 40000) => {
    for (let t = 0; t < ms; t += 100) { if (await js(`!!(${expr})`)) return; await sleep(100); }
    writeFileSync(join(out, 'stuck.png'), Buffer.from((await send('Page.captureScreenshot')).result.data, 'base64'));
    throw new Error(`waited for: ${what}. On screen: ${(await js('document.body.innerText')).slice(-700)}\n${errors.join('\n')}`);
  };
  const text = (t, ms) => until(`document.body.innerText.includes(${JSON.stringify(t)})`, t, ms);
  const tap = async (label) => {
    await until(FIND(label), `button ${label}`);
    const at = await js(`(async () => { const e = ${FIND(label)}; e.scrollIntoView({ block: 'center' }); await new Promise((r) => setTimeout(r, 120)); const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2]; })()`);
    for (const type of ['mousePressed', 'mouseReleased']) await send('Input.dispatchMouseEvent', { type, x: at[0], y: at[1], button: 'left', clickCount: 1 });
    await sleep(350);
  };
  const type = async (label, value) => { await tap(label); await send('Input.insertText', { text: value }); await sleep(100); };
  let n = 0;
  const shot = async (name, full = true) => {
    await sleep(500);
    const file = `${String(++n).padStart(2, '0')}-${name}.png`;
    // The page scrolls inside itself, so the window is made as tall as the content for the picture.
    const tall = full ? await js(`Math.max(innerHeight, ...[...document.querySelectorAll('div')].filter((e) => e.scrollHeight > e.clientHeight + 4 && ['auto','scroll'].includes(getComputedStyle(e).overflowY) && e.getBoundingClientRect().width > 300 && !e.closest('[aria-hidden=true],[inert]')).map((e) => innerHeight + e.scrollHeight - e.clientHeight))`) : H;
    const c = await js(CHECK);
    if (tall > H) { await send('Emulation.setDeviceMetricsOverride', { width: W, height: Math.min(tall, 5000), deviceScaleFactor: DPR, mobile: size === 'phone' }); await sleep(350); }
    writeFileSync(join(out, file), Buffer.from((await send('Page.captureScreenshot')).result.data, 'base64'));
    if (tall > H) { await send('Emulation.setDeviceMetricsOverride', { width: W, height: H, deviceScaleFactor: DPR, mobile: size === 'phone' }); await sleep(200); }
    const problems = [c.sideways > 0 && `sideways ${c.sideways}`, c.small.length && `small: ${c.small.join(' | ')}`, c.nameless && `nameless: ${c.nameless}`, c.cut.length && `cut: ${c.cut.join(' | ')}`, ...errors].filter(Boolean);
    errors = [];
    if (problems.length) bad++;
    console.log(problems.length ? 'BAD ' : 'ok  ', file, problems.join('\n       '));
  };
  const open = async (path) => { await send('Page.navigate', { url: BASE + path }); await sleep(900); };
  const back = async () => { await js('history.back()'); await sleep(600); };
  const sing = (notes, o = {}) => js(`__sing(${JSON.stringify(notes)}, ${JSON.stringify(o)})`);
  const report = async () => { await until(`location.pathname.startsWith('/report/')`, 'the report', 60000); await text('לפי נושא', 8000).catch(() => {}); };

  // ---- first time
  await open('/');
  await text('זאת היד של המורה');
  await shot('welcome-1'); await tap('הלאה'); await shot('welcome-2'); await tap('הלאה');
  await type('איך לקרוא לך', 'דנה'); await shot('welcome-3'); await tap('מתחילים');
  await text('לשיר חופשי'); await shot('home-empty');
  await open('/songs'); await text('שירים לאימון'); await shot('songs-empty');
  await open('/progress'); await text('היד הזאת תיפתח'); await shot('progress-empty');

  // QUICK=1: without the long singing part.
  if (!process.env.QUICK) {
  // ---- microphone refused, then allowed
  await open('/exercise/five'); await text('להתחיל'); await shot('exercise');
  await js('window.__noMic = true'); await tap('להתחיל'); await text('המיקרופון חסום'); await shot('mic-blocked');
  await js('window.__noMic = false'); await tap('לנסות שוב');

  // ---- a five note scale, a third of a half tone low
  const five = [0, 2, 4, 5, 7, 5, 4, 2, 0];
  for (let r = 0; r < 3; r++) {
    await until(`document.body.innerText.includes('סיבוב ${r + 1} מתוך 3') && document.body.innerText.includes('להקשיב...')`, `round ${r + 1}`, 20000);
    if (r === 0) await shot('listening', false);
    await text('לשיר את הסולם', 20000);
    await sing(five.map((s) => ({ midi: 50 + r + s, dur: 0.5 })), { cents: -35 });
    if (r === 0) { await sleep(3200); await shot('singing', false); }
  }
  await report();
  const flat = await js('document.body.innerText');
  console.log(flat.includes('הנטייה שלך היא לשיר נמוך') ? 'ok   the teacher heard: low' : `BAD  the teacher missed the fault: ${flat.slice(-900)}`);
  await shot('report-flat');
  await tap('להקשיב להקלטה'); await sleep(1500);
  console.log((await js(`!!(${FIND('לעצור')})`)) ? 'ok   the recording plays' : 'BAD  the recording does not play');
  await type('הערה לעצמי', 'לנשום לפני'); await tap('לסמן את התרגול'); await shot('report-note');

  // ---- range: down, then up
  await open('/exercise/range'); await tap('להתחיל');
  await text('לרדת עד הנמוך ביותר', 20000); await sing([50, 48, 46, 44, 42].map((midi) => ({ midi, dur: 0.7, gap: 0.1 })));
  await text('לעלות עד הגבוה ביותר', 30000); await sing([50, 54, 58, 62, 66].map((midi) => ({ midi, dur: 0.7, gap: 0.1 })));
  await report(); await text('הטווח נשמר'); await shot('report-range'); await shot('report-range-screen', false);
  await tap('לשלב הבא'); await until(`location.pathname === '/exercise/match'`, 'the next step'); await text('להתחיל'); await shot('next-step'); console.log('ok   on to the next step');

  // ---- a long note, and silence
  await open('/exercise/long'); await tap('להתחיל'); await text('להחזיק את הצליל', 20000);
  await sing([{ midi: 52, dur: 6 }], { shake: 60 }); await sleep(3000); await shot('singing-long', false); await report(); await shot('report-long');
  await open('/exercise/steady'); await tap('להתחיל'); await report(); await text('לא שמעתי מספיק שירה'); await shot('report-silent');

  // ---- a song
  await open('/song/edit'); await tap('לשמור'); await text('צריך לכתוב שם'); await shot('song-form-error');
  await type('שם השיר', 'ירושלים של זהב'); await type('הערות', 'לאט בבית הראשון'); await tap('לשמור'); await text('עוד אין הקלטות'); await shot('song-new');
  await tap('להקליט את השיר'); await text('להתחיל לשיר'); await shot('sing'); await tap('להתחיל לשיר'); await text('סיום');
  const tune = [57, 59, 60, 62, 64, 62, 60, 59, 57, 64, 65, 64, 62, 60, 59, 57];
  await sing(tune.map((midi) => ({ midi, dur: 0.45, gap: 0.06 }))); await sleep(5000); await shot('singing-free', false); await sleep(3800); await tap('סיום');
  await report(); await shot('report-song');
  // ---- the app learns the tune from that recording, and it is practised
  await back(); await text('ללמוד מההקלטה'); await shot('song-can-learn'); await tap('ללמוד מההקלטה'); await text('זה מה ששמעתי');
  await tap('צליל 2'); await text('גבוה יותר'); await shot('tune-fix'); await tap('לשמור ולהתאמן'); await text('משפט אחרי משפט'); await shot('tune-mine');
  await tap('לשיר את משפט 1'); await text('להתחיל'); await shot('tune-start'); await tap('להתחיל');
  for (let i = 0; i < 3; i++) { await text(i ? 'עוד פעם' : 'לשיר את המשפט', 30000); await sing(tune.map((midi) => ({ midi, dur: 0.45, gap: 0.06 }))); if (i === 0) { await sleep(4000); await shot('tune-singing', false); } await until(`!document.body.innerText.includes(${JSON.stringify('סיבוב ')} + ${i + 1} + ' ')`, 'the next round', 30000); }
  await report(); await shot('tune-report'); await tap('למחוק את התרגול'); await sleep(2500);
  await open('/songs'); await tap('ירושלים של זהב'); await text('המנגינה אצלי'); await shot('song-learned');
  await tap('לערוך את השיר'); await text('למחוק את השיר'); await shot('song-edit'); await back();
  }
  // ---- the library, the levels, the ear, a test
  await open('/tune/may'); await text('משפט אחרי משפט'); await shot('tune-mozart'); await tap('להקשיב לשיר'); await text('לעצור'); await tap('לעצור');
  await open('/level/8'); await text('טוונג'); await shot('level'); await open('/exercises'); await text('חימום והרפיה'); await shot('exercises'); await open('/care'); await text('לרופא'); await shot('care');
  await open('/ear'); await text('להתחיל'); await shot('ear'); await tap('להתחיל'); await sleep(3500); await tap('שמח'); await shot('ear-answer');
  for (let i = 1; i < 10; i++) { await tap('לשאלה הבאה'); await tap('שמח'); }
  await tap('לתוצאה'); await report(); await text('מתוך 10'); await shot('ear-report');
  await open('/level/1'); await tap('לבחון אותי'); await text('מבחן לרמה 1'); await shot('exam');

  // ---- with data
  await open('/'); await text('הפעם הקודמת'); await shot('home');
  await tap('מסלול'); await text('כל הרמות'); await shot('path');
  await tap('שירים'); await text(process.env.QUICK ? 'שירים לאימון' : 'לומדים עכשיו'); await shot('songs');
  await tap('התקדמות'); await text('היד גדלה'); await shot('progress'); await tap('חודש'); await shot('progress-month');
  await tap('פרופיל'); await text('איך לקרוא לך'); await shot('profile');
  await open('/settings'); await text('מראה'); await tap(theme === 'dark' ? 'בהיר' : 'כהה'); await shot('settings-other-look'); await tap('כמו בטלפון');
  await open('/about'); await text('מה נשמר'); await shot('about');
  await open('/sign-in'); await sleep(800); await shot('sign-in');
  await open('/no/such/page'); await text('המסך הזה לא קיים'); await shot('not-found');
  await open('/report/nothing'); await text('התרגול לא נמצא'); await shot('report-missing');
  // ---- erase everything
  await open('/settings'); await tap('למחוק הכול מהטלפון'); await sleep(800); await open('/progress'); await text('היד הזאת תיפתח');
  console.log('ok   everything erased');
} catch (e) {
  bad++;
  console.log('STOPPED', e.message);
} finally {
  chrome.kill();
  await sleep(600);
  try { rmSync(dir, { recursive: true, force: true }); } catch { /* Chrome may hold a file for a moment */ }
}
console.log(bad ? `${bad} problems` : 'all good');
process.exit(bad ? 1 : 0);
