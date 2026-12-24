"""Pictures for a website opening that moves with the scroll. python web.py <frames dir> <out dir> <width> <last second>"""
import json, sys
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path
from PIL import Image
import timeline as T
from film import finish

def one(a):
    i, f, out, w = a
    im = Image.fromarray(finish(f, int(f.stem) / T.FPS, words=False))
    im.resize((w, w * im.height // im.width), Image.LANCZOS).save(out / f'{i:03d}.webp', quality=72, method=6)

if __name__ == '__main__':
    src, out, w, last = Path(sys.argv[1]), Path(sys.argv[2]), int(sys.argv[3]), float(sys.argv[4])
    out.mkdir(parents=True, exist_ok=True)
    files = [f for f in sorted(src.glob('*.png')) if int(f.stem) / T.FPS <= last]
    with ProcessPoolExecutor() as p: list(p.map(one, [(i, f, out, w) for i, f in enumerate(files)], chunksize=2))
    (out / 'frames.json').write_text(json.dumps({'count': len(files), 'fps': T.FPS, 'seconds': [round(int(f.stem) / T.FPS, 3) for f in files][-1]}))
    print(len(files), sum(f.stat().st_size for f in out.glob('*.webp')) // 1024, 'KB')
