/** Draws the app icon, the splash and the notification mark from the same hand the app uses. node scripts/icons.mjs */
import { createRequire } from 'node:module';
import { FINGER_W, fingerPath, palmPath, POSES, THUMB_W, thumbPath } from '../src/ui/hand-poses.ts';

const sharp = createRequire('file:///C:/Projects/HQ/platform/apps/web/')('sharp');
const YELLOW = '#FFC72E', INK = '#17120E', PAPER = '#FFFDF5';

/** x, y: where the wrist stands, in a 1024 square. */
function hand(pose, { x, y, s, ink, cut, arm = 0, cuff = PAPER }) {
  const v = POSES[pose];
  const two = (d, w) => `<path d="${d}" fill="none" stroke="${cut}" stroke-width="${w + 7}" stroke-linecap="round"/><path d="${d}" fill="none" stroke="${ink}" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round"/>`;
  const sleeve = arm ? `<path d="M-16 34L15 31L${20 + arm * 0.05} ${arm}L${-22 - arm * 0.05} ${arm}Z" fill="${ink}"/><path d="M-19 15L17 12L18 27L-19 31Z" fill="${cuff}" stroke="${ink}" stroke-width="3"/>` : '';
  return `<g transform="translate(${x} ${y}) scale(${s})">${sleeve}<path d="M-13 14L-14 -8L13 -8L12 12Z" fill="${ink}"/>${[3, 2, 1, 0].map((i) => two(fingerPath(v, i), FINGER_W[i])).join('')}<path d="${palmPath(v)}" fill="${ink}"/>${two(thumbPath(v), THUMB_W)}</g>`;
}
const save = (body, file, size = 1024) => sharp(Buffer.from(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024" width="${size}" height="${size}">${body}</svg>`)).png().toFile(new URL(`../assets/images/${file}`, import.meta.url).pathname.replace(/^\/([A-Z]:)/i, '$1'));
const full = (c) => `<rect width="1024" height="1024" fill="${c}"/>`;

await save(full(YELLOW) + hand('ok', { x: 430, y: 760, s: 5, ink: INK, cut: YELLOW, arm: 70 }), 'icon.png');
// Android cuts the picture to a circle or a square, so the hand stays inside the middle two thirds.
await save(hand('ok', { x: 440, y: 715, s: 4.1, ink: INK, cut: YELLOW, arm: 130 }), 'android-icon-foreground.png');
await save(hand('ok', { x: 440, y: 715, s: 4.1, ink: '#FFFFFF', cut: 'rgba(0,0,0,0)', arm: 0 }), 'android-icon-monochrome.png');
await save(hand('ok', { x: 450, y: 800, s: 5, ink: INK, cut: YELLOW, arm: 45 }), 'splash-icon.png');
await save(hand('ok', { x: 450, y: 800, s: 5, ink: YELLOW, cut: INK, arm: 45 }), 'splash-icon-dark.png');
await save(hand('sol', { x: 330, y: 700, s: 6, ink: '#FFFFFF', cut: 'rgba(0,0,0,0)' }), 'notification.png', 96);
await save(full(YELLOW) + hand('ok', { x: 430, y: 900, s: 6.2, ink: INK, cut: YELLOW }), 'favicon.png', 64);
