"""Draws the two flat pictures of the scene: the page of the app, and the seven hand signs (joints from the app itself)."""
import json, re, sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import timeline as T

HERE = Path(__file__).parent
APP = HERE / '../../apps/new-app'
FONT = str(APP / 'assets/fonts/Karantina-Bold.ttf')
heb = lambda s: s[::-1]                        # letters only, no digits. BASIC: some machines turn Hebrew around by themselves
face = lambda size: ImageFont.truetype(FONT, int(size), layout_engine=ImageFont.Layout.BASIC)

def joints():
    """Reads the poses out of the app's own file, so the film and the app show the same hands."""
    src = (APP / 'src/ui/hand-poses.ts').read_text('utf-8')
    out = {}
    for name, body in re.findall(r'^  (\w+): (\{ p: \[\[.*?\]\] \}),$', src, re.S | re.M):
        js = re.sub(r'\b(p|f|th):', r'"\1":', body)
        out[name] = json.loads(js)
    return out

def stroke(d, pts, w, fill):
    d.line([tuple(p) for p in pts], fill=fill, width=int(w), joint='curve')
    for p in pts: d.ellipse([p[0] - w / 2, p[1] - w / 2, p[0] + w / 2, p[1] + w / 2], fill=fill)

def bez(pts, n=40):
    pts, u = np.array(pts, float), np.linspace(0, 1, n)[:, None]
    if len(pts) == 3: return (1 - u) ** 2 * pts[0] + 2 * u * (1 - u) * pts[1] + u * u * pts[2]
    return (1 - u) ** 3 * pts[0] + 3 * u * (1 - u) ** 2 * pts[1] + 3 * u * u * (1 - u) * pts[2] + u ** 3 * pts[3]

def sign(pose, size=1024):
    """Red = the hand, green = the white cuff. Fingers are cut out of each other like in the app."""
    k = size / 230
    at = lambda p: np.array([(np.asarray(p, float)[..., 0] - 38) * k + size / 2, (np.asarray(p, float)[..., 1] + 34) * k + size / 2]).T
    hand, cuff = Image.new('L', (size, size)), Image.new('L', (size, size))
    d = ImageDraw.Draw(hand)
    d.polygon([tuple(p) for p in at([[-13, 14], [-14, -8], [13, -8], [12, 12]])], fill=255)
    def finger(pts, w):
        stroke(d, at(bez(pts)), (w + 7) * k, 0); stroke(d, at(bez(pts)), w * k, 255)
    for i in (3, 2, 1, 0): finger(pose['f'][i], [15, 15.5, 15, 13][i])
    p = np.array(pose['p'], float); mid = (p + np.roll(p, -1, 0)) / 2
    d.polygon([tuple(q) for q in at(np.vstack([bez([mid[i - 1], p[i], mid[i]], 14) for i in range(7)]))], fill=255)
    finger(pose['th'], 16)
    d.polygon([tuple(q) for q in at([[-16, 34], [15, 31], [18, 52], [-19, 54]])], fill=255)
    ImageDraw.Draw(cuff).polygon([tuple(q) for q in at([[-19, 15], [17, 12], [18, 27], [-19, 31]])], fill=255)
    return Image.merge('RGB', (hand, cuff, Image.new('L', (size, size)))).resize((size // 2, size // 2), Image.LANCZOS)

def page(px=300):
    """Red = ink that is always there, green = the line of the voice, blue = place along that line."""
    s = 2; w, h = int(T.W * px / s) * s, int(T.H * px / s) * s
    xy = lambda p: np.array([(np.asarray(p)[..., 0] + T.W / 2) * px, (T.H / 2 - np.asarray(p)[..., 1]) * px]).T
    ink, line, place = Image.new('L', (w, h)), Image.new('L', (w, h)), Image.new('L', (w, h))
    di, dl, dp = map(ImageDraw.Draw, (ink, line, place))
    back = sign(joints()['open'], 4096).split()[0]        # the teacher's hand, very large and faint, as the ground of the page
    big = int(17.5 * px); back = back.resize((big, big), Image.LANCZOS).rotate(-8, Image.BICUBIC)
    c = xy([2.0, -1.2]); faint = Image.new('L', (w, h)); faint.paste(back, (int(c[0] - big / 2), int(c[1] - big / 2)))
    f = np.asarray(faint, float) / 255                    # a layer of cut paper: a little darker, with a soft shadow that falls to one side
    small = faint.resize((w // 8, h // 8))
    sh = Image.new('L', small.size); sh.paste(small, (int(px * .028), int(px * .034)))
    sh = np.asarray(sh.filter(ImageFilter.GaussianBlur(px * .05)).resize((w, h), Image.BICUBIC), float) / 255
    ground = Image.merge('RGB', (Image.fromarray((f * 255).astype('uint8')), Image.fromarray(np.clip((1 - f) * sh * 255, 0, 255).astype('uint8')), Image.new('L', (w, h)))).resize((w // 2, h // 2), Image.LANCZOS)
    for i, (name, _, x, y, _) in enumerate(T.NOTES):      # one level for each note, with its name on the free side
        a, b = xy([-T.W / 2, y]), xy([T.W / 2, y])
        di.rectangle([a[0], a[1] - px * .024, b[0], b[1] + px * .024], fill=255)
        q = xy([-3.75 if x > 0 else 3.75, y + .04])
        di.text(tuple(q), heb(name), font=face(px * 1.05), fill=255, anchor='ms')
    di.text(tuple(xy([0, 8.0])), heb('קול מפותח'), font=face(px * 1.55), fill=255, anchor='mm')
    a, b = xy([-3.9, -7.75]), xy([3.9, -9.05])            # the big button of the app, a slab cut by hand
    di.polygon([(a[0], a[1] + 20), (b[0] - 12, a[1]), (b[0], b[1] - 16), (a[0] + 18, b[1])], fill=255)
    di.text(tuple(xy([0, -8.4])), heb('שרים'), font=face(px * 1.05), fill=0, anchor='mm')
    p, u = T.path(5200)
    stroke(dl, xy(p)[::12], px * 1.7, 255)               # the line itself is a real tube in the scene, this only says where it may show
    q = xy(p)
    for i in range(0, len(q) - 8, 8): stroke(dp, q[i:i + 9], px * 1.6, int(round(u[i] * 255)))
    for x, y in T.P:                                      # the paper is cut around every note
        c = xy([x, y]); r = px * T.R * 1.04
        dl.ellipse([c[0] - r, c[1] - r, c[0] + r, c[1] + r], fill=0)
    place = place.filter(ImageFilter.GaussianBlur(px * .06))
    return Image.merge('RGB', (ink, line, place)), ground

if __name__ == '__main__':
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    J = joints()
    for n in {n[1] for n in T.NOTES}: sign(J[n]).save(out / f'sign-{n}.png')
    p, g = page(); p.save(out / 'page.png'); g.save(out / 'ground.png')
