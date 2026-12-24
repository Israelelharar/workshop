"""Pictures for a website opening that moves with the scroll. python web.py <frames dir> <out dir> <width> <last second>"""
import json, subprocess, sys
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path
from PIL import Image
import timeline as T
from film import finish

def one(a):
    i, f, out, w, last = a
    im = Image.fromarray(finish(f, int(f.stem) / T.FPS, words=False))
    im = im.resize((w, w * im.height // im.width), Image.LANCZOS)
    if i in (0, last): im.save(out / ('first.webp' if i == 0 else 'last.webp'), quality=92, method=6)      # stills for a page without JavaScript
    tmp = out / f'small-{i:03d}.png'; im.save(tmp)
    # AVIF: webp leaves faint squares on the smooth yellow, even at 90. This is as light as webp 72 and has none
    subprocess.run(['avifenc', '-q', '75', '-s', '4', '-y', '420', '-j', '1', str(tmp), str(out / f'{i:03d}.avif')], check=True, stdout=subprocess.DEVNULL); tmp.unlink()

if __name__ == '__main__':
    src, out, w, last = Path(sys.argv[1]), Path(sys.argv[2]), int(sys.argv[3]), float(sys.argv[4])
    out.mkdir(parents=True, exist_ok=True)
    files = [f for f in sorted(src.glob('*.png')) if int(f.stem) / T.FPS <= last]
    with ProcessPoolExecutor() as p: list(p.map(one, [(i, f, out, w, len(files) - 1) for i, f in enumerate(files)], chunksize=2))
    (out / 'frames.json').write_text(json.dumps({'count': len(files), 'fps': T.FPS, 'type': 'avif', 'seconds': [round(int(f.stem) / T.FPS, 3) for f in files][-1]}))
    print(len(files), sum(f.stat().st_size for f in out.glob('*.avif')) // 1024, 'KB')
