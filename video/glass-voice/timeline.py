"""Everything that has a time. Pure numpy: read by the scene, the titles and the sound, so they can never drift apart.
The page is a phone lying flat, 9 x 19.5 units, centre at 0,0, up the page = +y. z is up, out of the glass."""
import math, os
import numpy as np

FPS, DUR = int(os.environ.get('FPS', 30)), 15.2
WIDE = os.environ.get('ASPECT') == 'wide'      # 1920x1080 for a website on a computer: the phone stands on the left, room for words on the right
SIZE = (1920, 1080) if WIDE else (1080, 1920)
W, H = 9.0, 19.5
R = 0.82                 # glass note
TOP = 0.88               # height of the top of a note
BALL = 0.46
YELLOW, INK, PAPER, SKY = '#FFC72E', '#17120E', '#FFFDF5', '#4E9DF0'

NOTES = [  # name, hand sign, x, y, frequency
    ('דו', 'do', -2.6, -6.3, 261.63), ('רה', 're', -0.2, -5.2, 293.66), ('מי', 'mi', 2.2, -4.1, 329.63), ('פה', 'fa', 2.7, -1.6, 349.23),
    ('סול', 'sol', 0.4, -0.1, 392.00), ('לה', 'la', -2.2, 1.1, 440.00), ('סי', 'si', -2.2, 3.7, 493.88), ('דו', 'do', 0.7, 5.3, 523.25)]
P = np.array([[n[2], n[3]] for n in NOTES])

HITS = [(0, 2.4), (1, 3.0), (2, 3.6), (3, 4.2), (4, 4.8), (5, 7.8), (6, 8.4), (7, 10.2)]
MISS, REST, AGAIN, NIGHT = 5.5, 6.5, 7.2, 10.2
RUN = [10.85 + 0.13 * i for i in range(8)]       # in the dark the whole scale lights up, one after the other

smooth = lambda u: (lambda v: v * v * (3 - 2 * v))(min(1.0, max(0.0, u)))
mix = lambda a, b, u: a + (b - a) * u

# ---------------------------------------------------------------- marble
SIDE = np.array([0.62, -0.78])                 # where the flat note slides off "la"
EDGE = P[5] + SIDE * R * 0.80
FLOOR = P[5] + SIDE * 1.72
STOP = P[5] + SIDE * 2.05
_on = lambda i: (P[i][0], P[i][1], TOP + BALL)
DROP = 1.45                                    # until then the marble hangs right in front of the lens
ARCS = [  # from, to, t0, t1, height
    (_on(0), _on(1), 2.4, 3.0, 1.35), (_on(1), _on(2), 3.0, 3.6, 1.35), (_on(2), _on(3), 3.6, 4.2, 1.35),
    (_on(3), _on(4), 4.2, 4.8, 1.35), (_on(4), (*EDGE, 0.60 + BALL), 4.8, MISS, 1.7),
    ((*EDGE, 0.60 + BALL), (*FLOOR, BALL), MISS, 5.8, 0.18), ((*FLOOR, BALL), (*mix(FLOOR, STOP, .55), BALL), 5.8, 6.02, 0.16),
    ((*STOP, BALL), _on(5), AGAIN, 7.8, 2.1), (_on(5), _on(6), 7.8, 8.4, 1.35), (_on(6), _on(7), 8.4, 10.2, 3.9),
    (_on(7), _on(7), 10.2, 10.52, 0.30), (_on(7), _on(7), 10.52, 10.68, 0.07)]

def press(i, t):
    """How far a note is pushed into the page, a small damped spring."""
    d = 0.0
    for n, at in HITS + [(5, MISS)]:
        if n == i and t >= at:
            s = t - at
            d -= (0.17 if at != MISS else 0.07) * math.exp(-7 * s) * math.sin(min(s * 26, 1e9) ) * 1.35
    return d

def marble(t):
    if t < 2.4:                                 # held in front of the lens, then dropped. Tied to the camera, so it never leaves the picture
        p, r, u, f, _, _ = pose(t)
        held = p + f * 5.6 + u * (0.30 + 0.05 * math.sin(2.1 * t)) + r * 0.02
        k = max(0.0, (t - DROP) / (2.4 - DROP))
        return held + (np.array(_on(0)) - held) * (0.25 * k + 0.75 * k ** 2.2)
    for a, b, t0, t1, h in ARCS:
        if t0 <= t < t1:
            u = (t - t0) / (t1 - t0)
            a, b = np.array(a), np.array(b)
            if t0 == 8.4:                       # the long leap hangs in the air
                u = u + 0.10 * math.sin(2 * math.pi * u)
            p = a + (b - a) * u
            p[2] += 4 * h * u * (1 - u)
            return p
    if t < AGAIN:
        u = 1 - (1 - min(1, (t - 6.02) / (REST - 6.02))) ** 2
        p = mix(mix(FLOOR, STOP, .55), STOP, u)
        return np.array([p[0], p[1], BALL])
    return np.array([P[7][0], P[7][1], TOP + BALL + press(7, t)])

def squash(i, t):
    """The glass gives a little under the marble and springs back."""
    return 1 + press(i, t) / TOP

# ---------------------------------------------------------------- light
def glow(i, t):
    """Light inside a note, 0 to 1."""
    g = 0.0
    for n, at in HITS:
        if n == i and t >= at:
            s = t - at
            g = max(g, min(1, s / 0.05) * (0.18 + 0.82 * math.exp(-3.0 * s)))
    if t >= NIGHT:
        g *= mix(1, 0, smooth((t - NIGHT) / 0.35)) if i != 7 else 1
        if i == 7: g = 1.0
        elif t >= RUN[i]: g = max(g, min(1, (t - RUN[i]) / 0.07) * (0.72 + 0.28 * math.exp(-4 * (t - RUN[i]))))
    return g

def too_low(t):
    """The sky-blue light of the note that was sung too low."""
    if t < MISS: return 0.0
    return min(1, (t - MISS) / 0.06) * (0.80 + 0.20 * math.exp(-2.5 * (t - MISS))) * (1 - smooth((t - 7.72) / 0.1))

def night(t):
    """Radius of the dark circle that opens from the last note."""
    return 0.0 if t < NIGHT else 26 * smooth((t - NIGHT) / 1.25) ** 1.3

def path(n=1400):
    """The line of the voice through all notes: points and their place along the way, 0 to 1."""
    k = np.vstack([[-4.3, -8.9], [-4.0, -7.28], P, [3.6, 6.7], [5.6, 8.3]])
    out = []
    for i in range(1, len(k) - 2):
        a, b, c, d = k[i - 1], k[i], k[i + 1], k[i + 2]
        u = np.linspace(0, 1, n // (len(k) - 3), endpoint=False)[:, None]
        out.append(.5 * (2 * b + (c - a) * u + (2 * a - 5 * b + 4 * c - d) * u ** 2 + (3 * b - a - 3 * c + d) * u ** 3))
    p = np.vstack(out)
    s = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
    return p, s / s[-1]

_p, _s = path()
AT = [float(_s[np.argmin(np.linalg.norm(_p - q, axis=1))]) for q in P]

def drawn(t):
    """How much of the line is on the page. It stops short of the note that was missed."""
    short = AT[5] - 0.075
    k = [(0, 0), (2.0, 0), (2.4, AT[0]), (3.0, AT[1]), (3.6, AT[2]), (4.2, AT[3]), (4.8, AT[4]), (MISS, short), (AGAIN, short), (7.8, AT[5]), (8.4, AT[6]), (10.2, AT[7]), (11.2, 1.02)]
    return float(np.interp(t, [a for a, _ in k], [b for _, b in k]))

# ---------------------------------------------------------------- camera
# time, how much it follows the marble, resting target (x, y, z), distance, around, height angle, roll, blur (radius of the lens)
CAM = [
    (0.0, 0, (1.9, 1.7, 0), 38, -22, 50, 3, .16), (1.5, 0, (1.8, 1.5, 0), 36.5, -20, 49, 3, .16),
    (2.4, 1, (0.2, 0.5, .3), 13.0, -28, 34, -12, .17), (3.6, 1, (0.1, 0.5, .3), 10.8, -18, 34, -11, .19), (4.8, 1, (0.0, 0.5, .2), 10.0, -4, 35, -6, .19),
    (5.7, .8, (0.2, 1.75, .1), 9.0, 14, 31, 5, .17), (7.0, .8, (-.1, 1.75, .4), 8.4, 24, 30, 8, .17), (7.9, 1, (0.1, 0.5, .2), 8.6, 26, 33, 10, .17),
    (8.6, 1, (0.1, 0.3, 0), 9.0, 22, 36, 8, .17), (9.35, 1, (0.0, 0.1, .75), 4.8, 0, 46, -4, .11), (10.1, 1, (0.0, 0.6, .3), 8.8, -16, 34, -8, .16),
    (10.9, 1, (0.0, 0.3, .3), 10.5, -16, 36, -8, .16), (12.6, 0, (-2.0, 2.7, 0), 40, 18, 53, 0, .10), (15.2, 0, (-2.0, 2.7, 0), 41.5, 24, 54, 1, .10)]

def _tracks():
    n = 240                                    # samples in a second, smoothed so that no turn is ever felt
    ts = np.arange(-2, DUR + 2, 1 / n)
    keys = np.array([[c[0], c[1], *c[2], *c[3:]] for c in CAM], float)
    cols = [np.interp(ts, keys[:, 0], keys[:, j]) for j in range(1, keys.shape[1])]
    ball = np.array([marble(max(2.4, min(DUR, t))) for t in ts])   # the camera waits at the first note
    def g(x, s):
        k = np.exp(-.5 * (np.arange(-int(3 * s * n), int(3 * s * n) + 1) / (s * n)) ** 2); k /= k.sum()
        return np.convolve(np.pad(x, len(k) // 2, mode='edge'), k, 'valid')
    cols = [g(c, .30) for c in cols]
    soft = np.stack([g(ball[:, 0], .26), g(ball[:, 1], .26), g(ball[:, 2], .30)], 1)
    return ts, cols, soft
_T, _C, _S = _tracks()

def pose(t):
    """Position, right, up, forward, how much it follows, lens radius."""
    f, x, y, z, dist, az, el, roll, blur = [float(np.interp(t, _T, c)) for c in _C]
    soft = np.array([np.interp(t, _T, _S[:, j]) for j in range(3)])
    soft[2] = soft[2] * 0.80
    rest = np.array([x, y, z])
    aim = rest * 1.0 + soft * f
    az, el, roll = map(math.radians, (az, el, roll))
    out = np.array([math.sin(az) * math.cos(el), -math.cos(az) * math.cos(el), math.sin(el)])
    pos = aim + out * dist
    fw = -out
    right = np.cross(fw, [0, 0, 1.0]); right /= np.linalg.norm(right)
    up = np.cross(right, fw)
    r2 = right * math.cos(roll) + up * math.sin(roll)
    u2 = -right * math.sin(roll) + up * math.cos(roll)
    return pos, r2, u2, fw, f, blur

def camera(t):
    """Position, right, up, forward, focus distance, lens radius."""
    pos, r, u, fw, f, blur = pose(t)
    at = lambda q: float(np.dot(np.asarray(q, float) - pos, fw))
    near = at(marble(t))
    if t < 2.4: focus = mix(near, at(_on(0)), smooth((t - DROP + .15) / .42))      # from the marble to the place where it will land
    else: focus = mix(at((0, 0, .3)), near, smooth(f * 1.4))
    return pos, r, u, fw, focus, blur

# ---------------------------------------------------------------- words on the film: text, from, to, size, centre y, colour
TITLES = [
    ('זה הקול שלך.', -1, 1.75, 190, 330, PAPER), ('קצת נמוך.', 5.75, 7.05, 190, 330, PAPER), ('מדויק.', 7.86, 8.70, 190, 330, PAPER),
    ('קול מפותח', 12.3, 99, 270, 330, YELLOW), ('מורה לשירה, בטלפון', 12.65, 99, 64, 510, PAPER)]
