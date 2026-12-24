"""Joins the drawn frames, the words and the sound. python film.py <frames dir> <sound.wav> <out.mp4> [one frame number: writes a png instead]"""
import subprocess, sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import timeline as T
from art import APP, heb

W, H = T.SIZE
POSTER, READ = str(APP / 'assets/fonts/Karantina-Bold.ttf'), str(APP / 'assets/fonts/IBMPlexSansHebrew-Medium.ttf')
hexc = lambda c: np.array([int(c[i:i + 2], 16) for i in (1, 3, 5)], float) / 255
yy, xx = np.mgrid[0:H, 0:W]
corner = 1 - .20 * np.clip(np.hypot((xx - W / 2) / W, (yy - H * .52) / H) - .42, 0, 1)[..., None] * 1.6

def words():
    out = []
    for text, a, b, size, y, col in T.TITLES:
        m = Image.new('L', (W, 520)); d = ImageDraw.Draw(m)
        f = ImageFont.truetype(POSTER if size > 100 else READ, size, layout_engine=ImageFont.Layout.BASIC)
        d.text((W / 2, 260), heb(text.strip('.')) if text[-1] != '.' else '.' + heb(text[:-1]), font=f, fill=255, anchor='mm')
        out.append((m, a, b, y, hexc(col)))
    return out
WORDS = words()

def bloom(x):
    """Light that spills over: only what is really bright, in three sizes."""
    hot = np.clip(x - .80, 0, None) * 2.2
    small = Image.fromarray((np.clip(hot, 0, 1) * 255).astype('uint8')).resize((W // 4, H // 4), Image.BILINEAR)
    s = 0
    for r, k in ((3, .22), (10, .20), (34, .20)): s = s + np.asarray(small.filter(ImageFilter.GaussianBlur(r)).resize((W, H), Image.BICUBIC), float) / 255 * k
    return s

def finish(png, t, words=True):
    im = Image.open(png)
    x = np.asarray(im.convert('RGB').resize((W, H), Image.LANCZOS) if im.size != (W, H) else im.convert('RGB'), float) / 255
    night = T.smooth((t - T.NIGHT) / 1.0)
    x = 1 - (1 - x) * (1 - bloom(x) * T.mix(.55, 1.5, night))
    x = x * corner
    x = np.clip(x, 0, 1); x = x + .10 * (x * x * (3 - 2 * x) - x)            # a little more contrast
    for m, a, b, y, col in WORDS if words else ():
        if a - .05 <= t <= b + .05:
            on = T.smooth((t - a) / .38); off = 1 - T.smooth((t - b + .32) / .32); k = min(on, off)
            if k <= 0: continue
            g = m.filter(ImageFilter.GaussianBlur((1 - k) * 22)) if k < 1 else m
            al = np.asarray(g, float)[..., None] / 255 * k
            top = int(y - 260 + (1 - on) * 16); y0, y1 = max(0, top), min(H, top + 520)
            al = al[y0 - top:y1 - top]; x[y0:y1] = x[y0:y1] * (1 - al) + col * al
    if not words: return (np.clip(x, 0, 1) * 255 + .5).astype('uint8')
    x *= T.smooth((T.DUR - t) / .45)
    x += np.random.default_rng(int(t * 1000)).normal(0, .0055, (H, W, 1)) * (x.max(2, keepdims=True) > .004)      # keeps dark areas from breaking into bands
    return (np.clip(x, 0, 1) * 255 + .5).astype('uint8')

if __name__ == '__main__':
    src, wav, out = sys.argv[1:4]
    if len(sys.argv) > 4:
        n = int(sys.argv[4]); Image.fromarray(finish(Path(src) / f'{n:04d}.png', n / T.FPS)).save(out); sys.exit()
    files = sorted(Path(src).glob('*.png')); want = round(T.DUR * T.FPS)
    if len(files) != want: sys.exit(f'{len(files)} frames instead of {want}')
    p = subprocess.Popen(['ffmpeg', '-y', '-v', 'error', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-s', f'{W}x{H}', '-r', str(T.FPS), '-i', '-', '-i', wav,
        '-af', 'loudnorm=I=-15:TP=-1.2:LRA=11', '-ar', '48000', '-c:v', 'libx264', '-preset', 'slow', '-crf', '15', '-pix_fmt', 'yuv420p', '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709',
        '-vf', 'scale=out_color_matrix=bt709:out_range=tv', '-c:a', 'aac', '-b:a', '256k', '-shortest', '-movflags', '+faststart', out], stdin=subprocess.PIPE)
    from concurrent.futures import ProcessPoolExecutor
    with ProcessPoolExecutor() as pool:
        for a in pool.map(finish, files, [int(f.stem) / T.FPS for f in files], chunksize=4): p.stdin.write(a.tobytes())
    p.stdin.close(); sys.exit(p.wait())
