"""Puts many screen pictures on one sheet. python -I scripts/sheet.py <folder> <out.png> <columns> [names...]"""
import sys, glob, os
from PIL import Image
folder, out, cols, *names = sys.argv[1:]
files = [f for f in sorted(glob.glob(os.path.join(folder, '*.png'))) if not names or any(n in os.path.basename(f) for n in names)]
cols, w = int(cols), 375
ims = [Image.open(f).convert('RGB') for f in files]
ims = [i.resize((w, round(i.height * w / i.width))) for i in ims]
rows = [ims[i:i + cols] for i in range(0, len(ims), cols)]
sheet = Image.new('RGB', (cols * (w + 16), sum(max(i.height for i in r) + 16 for r in rows)), '#888')
y = 0
for r in rows:
    for k, i in enumerate(r): sheet.paste(i, (k * (w + 16) + 8, y + 8))
    y += max(i.height for i in r) + 16
sheet.save(out)
print(len(files), sheet.size)
