"""The sound of the film, made from nothing but numbers. Every hit takes its time and its pitch from timeline.py. python sound.py out.wav"""
import sys, wave
import numpy as np
import timeline as T

SR = 48000
N = int((T.DUR + .02) * SR)
rng = np.random.default_rng(7)
dry, wet = np.zeros((N, 2)), np.zeros((N, 2))

def put(x, at, gain=1.0, pan=0.0, send=.4):
    i = int(at * SR)
    if i < 0: x, i = x[-i:], 0
    x = x[:max(0, N - i)]
    l, r = np.cos((pan + 1) * np.pi / 4), np.sin((pan + 1) * np.pi / 4)
    st = np.stack([x * l, x * r], 1) * gain
    dry[i:i + len(x)] += st; wet[i:i + len(x)] += st * send

t_ = lambda s: np.arange(int(s * SR)) / SR
fade = lambda x, a, b: x * np.minimum(1, np.minimum(np.arange(len(x)) / max(1, a * SR), np.arange(len(x))[::-1] / max(1, b * SR)))

def glass(f, long=1.0):
    """A small glass bell: partials that are not in line, the high ones die first, and the tick of the touch."""
    t = t_(3.2 * long); x = 0
    for k, a, d in ((1, 1, 1.9), (2.0, .34, 2.6), (2.76, .30, 4.2), (5.40, .16, 8), (8.93, .07, 15), (13.3, .03, 26)):
        if f * k < 18000: x = x + a * np.sin(2 * np.pi * f * k * t + rng.random() * 6) * np.exp(-d * t / long) * (1 + .25 * np.sin(2 * np.pi * (1.3 + k * .2) * t))
    tick = rng.standard_normal(int(.012 * SR)) * np.exp(-np.arange(int(.012 * SR)) / 90)
    x[:len(tick)] += np.convolve(tick, [1, -.95], 'same') * .35
    return fade(x, .0008, .25)

def voice(f, s, a=.06, b=.35, bend=None, people=4):
    """A soft sung "ah": harmonics shaped by the mouth, slightly apart, with a vibrato that comes in late."""
    t = t_(s); out = np.zeros(len(t))
    form = lambda q: np.exp(-((q - 720) / 160) ** 2) + .62 * np.exp(-((q - 1180) / 190) ** 2) + .24 * np.exp(-((q - 2750) / 330) ** 2) + .10 * np.exp(-((q - 3600) / 500) ** 2) + .05
    for _ in range(people):
        cents = rng.normal(0, 5) + (bend(t) if bend else 0) + 16 * np.clip((t - .25) / .5, 0, 1) * np.sin(2 * np.pi * (5.2 + rng.normal(0, .2)) * t + rng.random() * 6)
        ph = 2 * np.pi * np.cumsum(f * 2 ** (cents / 1200)) / SR
        for h in range(1, int(min(30, 7000 / f))): out += form(f * h) / h ** .75 * np.sin(h * ph + rng.random() * 6)
    return fade(out / people, a, b)

def band(x, lo, hi):
    F = np.fft.rfft(x); q = np.fft.rfftfreq(len(x), 1 / SR)
    return np.fft.irfft(F * (1 / (1 + (lo / np.maximum(q, 1)) ** 4)) * (1 / (1 + (q / hi) ** 4)), len(x))

def air(s, lo, hi, peak):
    """Wind of something that passes."""
    n = band(rng.standard_normal(int(s * SR)), lo, hi); t = np.linspace(0, 1, len(n))
    return n * np.where(t < peak, (t / peak) ** 2.2, ((1 - t) / (1 - peak)) ** 1.4)

def pad(notes, s, a, b, bright=900):
    t = t_(s); x = np.zeros((len(t), 2))
    for f in notes:
        for k in range(5):
            d = 2 ** (rng.normal(0, 6) / 1200); saw = 0
            for h in range(1, 14): saw = saw + np.sin(2 * np.pi * f * d * h * t + rng.random() * 6) / h * np.exp(-f * h / bright)
            p = rng.uniform(.2, .8); x += np.stack([saw * (1 - p), saw * p], 1)
    e = np.minimum(1, t / a) * np.minimum(1, t[::-1] / b)
    return x * e[:, None] / len(notes) / 5

def lay(x, at, gain, send=.5):
    i = int(at * SR); x = x[:N - i]; dry[i:i + len(x)] += x * gain; wet[i:i + len(x)] += x * gain * send

F = [n[4] for n in T.NOTES]
pan = lambda i: float(T.P[i][0] / 5)
LEAP = T.NIGHT - 8.4
# a room that hums quietly, then the harmony follows the climb
lay(pad([65.41, 130.81, 196.0], 5.2, 1.2, 1.2, 520), 0, .30)
lay(pad([87.31, 130.81, 174.61], 1.9, .5, .7, 620), 4.0, .26)
lay(pad([92.5, 138.59, 220.0], 2.6, .25, .5, 480), T.MISS, .20)            # the ground is not quite right under the flat note
lay(pad([87.31, 174.61, 220.0, 261.63], 1.1, .08, .5, 1100), 7.8, .34)
lay(pad([98.0, 196.0, 246.94, 293.66], LEAP + .2, .5, .12, 1500), 8.3, .36)
put(air(1.15, 250, 2600, .82), 1.36, .30, .1, .3)                          # the marble falls
for i, at in T.HITS:
    last, right = i == 7, i == 5
    put(glass(F[i] * 2, 1.7 if last else 1.0), at, .30 if not last else .42, pan(i), .6)
    put(voice(F[i], .62 if not last and not right else (.85 if right else 3.6), .03, .22 if not last else 1.8), at + .01, .20 if not last else .26, pan(i), .55)
    thud = t_(.18); put(np.sin(2 * np.pi * (70 * thud + 9 * np.exp(-thud * 40))) * np.exp(-thud * 26), at, .22, 0, .1)
# "la", sung too low: starts under the note and sinks
flat = lambda t: -62 - 26 * np.clip(t / .8, 0, 1)
put(glass(F[5] * 2 * 2 ** (-62 / 1200), .5), T.MISS, .20, pan(5), .4)
put(voice(F[5], 1.05, .03, .45, flat), T.MISS + .01, .24, pan(5), .4)
for at, g in ((5.8, .12), (6.02, .06)):
    k = t_(.09); put(np.sin(2 * np.pi * 420 * k) * np.exp(-k * 60) + .3 * np.sin(2 * np.pi * 2300 * k) * np.exp(-k * 140), at, g, -.2, .3)
put(voice(F[5], .66, .30, .06, lambda t: -88 * (1 - np.clip(t / .55, 0, 1)) ** 1.5), T.AGAIN, .15, pan(5), .5)      # and climbs back to the right place
# the long leap
put(voice(F[6], LEAP - .1, .4, .12), 8.45, .13, -.3, .7)
put(air(LEAP + .05, 300, 5200, .97), 8.35, .34, 0, .4)
rise = t_(LEAP - .1); sw = np.sin(2 * np.pi * np.cumsum(F[6] * 2 ** (rise / (LEAP - .1) * 100 / 1200)) / SR) * (rise / (LEAP - .1)) ** 2; put(sw, 8.5, .06, 0, .8)
# night: the ground opens, then the whole scale answers
low = t_(2.6); put(np.sin(2 * np.pi * np.cumsum(52 + 58 * np.exp(-low * 9)) / SR) * np.exp(-low * 1.7), T.NIGHT, .62, 0, .15)
put(air(1.6, 120, 1500, .06), T.NIGHT, .30, 0, .6)
lay(pad([65.41, 130.81, 196.0, 329.63, 392.0], T.DUR - T.NIGHT, .05, 2.6, 1500), T.NIGHT, .46, .6)
for i, at in enumerate(T.RUN):
    put(glass(F[i] * 2, 1.3), at, .20 + .012 * i, pan(i), .8); put(voice(F[i], 1.3, .02, .9, people=2), at, .07, pan(i), .8)
END = T.TITLES[-2][1]
put(glass(1046.5, 2), END, .16, 0, .9); put(glass(1568, 2), END + .06, .10, .3, .9)

# the room
s = t_(2.8); ir = np.stack([band(rng.standard_normal(len(s)), 180, 6500) * np.exp(-s * 2.5) for _ in (0, 1)], 1); ir[:int(.018 * SR)] = 0
size = 1 << int(np.ceil(np.log2(N + len(s))))
rev = np.stack([np.fft.irfft(np.fft.rfft(wet[:, c], size) * np.fft.rfft(ir[:, c], size), size)[:N] for c in (0, 1)], 1)
mix = dry + rev * (np.sqrt(np.mean(dry ** 2)) / np.sqrt(np.mean(rev ** 2))) * .52
mix -= mix.mean(0); mix *= np.minimum(1, np.arange(N)[::-1] / (.9 * SR))[:, None]
mix = np.tanh(mix / np.percentile(np.abs(mix), 99.9) * .95) * .84
with wave.open(sys.argv[1], 'wb') as w:
    w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes((mix * 32767).astype('<i2').tobytes())
