"""Temas de los jefes, compuestos y sintetizados aquí (numpy). Tres capas por jefe, una por fase:
cada fase es el mismo bucle con más instrumentos. Salida: OGG mono en assets/sugar/sounds/music/.
Cada bucle se renderiza dos veces seguidas y se guarda la segunda vuelta, para que las colas
(reverberación, platos, gong) enlacen sin corte al repetirse."""
import os, subprocess, sys
import numpy as np
from scipy.signal import lfilter, butter
SR = 44100
rng = np.random.default_rng(7)
OUT = os.path.join(sys.argv[1], "src/main/resources/assets/sugar/sounds/music")
PREV = "/home/claude/music"
os.makedirs(OUT, exist_ok=True)

def t(n): return np.arange(n) / SR
def dec(n, k): return np.exp(-t(n) * k)
def lp(x, hz): b, a = butter(2, hz / (SR / 2)); return lfilter(b, a, x)
def hp(x, hz): b, a = butter(2, hz / (SR / 2), "high"); return lfilter(b, a, x)
def hz(m): return 440.0 * 2 ** ((m - 69) / 12)
def sweep(n, f0, f1, k): return np.sin(2 * np.pi * np.cumsum(f1 + (f0 - f1) * np.exp(-t(n) * k)) / SR)
def noise(n): return rng.uniform(-1, 1, n)

# ---------- percusión ----------
def kick(v=1):    n = int(SR * .35); return v * sweep(n, 150, 45, 30) * dec(n, 9)
def taiko(v=1, f=70):
    n = int(SR * .7); body = sweep(n, f * 2.2, f, 25) * dec(n, 5.5)
    return v * (body + .35 * lp(noise(n), 900) * dec(n, 40))
def tom(v=1, f=120): n = int(SR * .4); return v * (sweep(n, f * 1.6, f, 20) * dec(n, 9) + .15 * lp(noise(n), 2000) * dec(n, 50))
def snare(v=1):   n = int(SR * .25); return v * (.7 * hp(noise(n), 1500) * dec(n, 22) + .5 * np.sin(2 * np.pi * 190 * t(n)) * dec(n, 30))
def frame(v=1):   n = int(SR * .3); return v * (.6 * lp(hp(noise(n), 300), 3000) * dec(n, 18) + .6 * sweep(n, 260, 170, 30) * dec(n, 16))
def hat(v=1):     n = int(SR * .06); return v * .5 * hp(noise(n), 7000) * dec(n, 70)
def shaker(v=1):  n = int(SR * .09); e = np.minimum(1, t(n) * 80) * dec(n, 45); return v * .4 * hp(noise(n), 5000) * e
def wood(v=1, f=900): n = int(SR * .08); return v * .7 * np.sin(2 * np.pi * f * t(n)) * dec(n, 60)
def stone(v=1):   n = int(SR * .12); return v * (.6 * np.sin(2 * np.pi * 420 * t(n)) * dec(n, 50) + .5 * lp(hp(noise(n), 800), 4000) * dec(n, 60))
def clap(v=1):
    n = int(SR * .2); x = np.zeros(n)
    for d in (0, .011, .023): i = int(d * SR); x[i:] += hp(noise(n - i), 1200) * dec(n - i, 35)
    return v * .45 * lp(x, 6000)
def anvil(v=1):   n = int(SR * .5); return v * .3 * sum(np.sin(2 * np.pi * f * t(n)) for f in (1210, 1873, 2954, 4120)) * dec(n, 9) / 2
def gong(v=1):    n = int(SR * 4); return v * .35 * sum(np.sin(2 * np.pi * f * t(n) + i) * dec(n, 1.1 + i * .3) for i, f in enumerate((98, 147.5, 203, 266, 351, 478)))
def crash(v=1):   n = int(SR * 1.6); return v * .35 * hp(noise(n), 4000) * dec(n, 3.5)
def bell(m, v=1): n = int(SR * .9); f = hz(m); return v * .3 * (np.sin(2 * np.pi * f * t(n)) + .5 * np.sin(2 * np.pi * f * 2.76 * t(n)) * dec(n, 6) + .25 * np.sin(2 * np.pi * f * 5.4 * t(n)) * dec(n, 12)) * dec(n, 5)

# ---------- notas ----------
def saw(f, n, harm=14): x = np.zeros(n); tt = t(n); [x.__iadd__(np.sin(2 * np.pi * f * k * tt) / k) for k in range(1, harm + 1) if f * k < 9000]; return x
def bass(m, dur, v=1):
    n = int(SR * dur); e = np.minimum(1, t(n) * 200) * dec(n, 2.5) * np.minimum(1, (n - np.arange(n)) / (SR * .01))
    return v * .5 * lp(saw(hz(m), n, 10), 500) * e
def brass(m, dur, v=1):
    n = int(SR * dur); e = np.minimum(1, t(n) * 30) * (0.75 + .25 * dec(n, 6)) * np.minimum(1, (n - np.arange(n)) / (SR * .04))
    return v * .22 * lp(saw(hz(m), n) + saw(hz(m) * 1.006, n), 1800) * e
def lead(m, dur, v=1):
    n = int(SR * dur); tt = t(n); f = hz(m) * (1 + .006 * np.sin(2 * np.pi * 5.5 * tt) * np.minimum(1, tt * 4))
    ph = 2 * np.pi * np.cumsum(f) / SR; x = np.sin(ph) + .5 * np.sin(2 * ph) + .33 * np.sin(3 * ph) + .2 * np.sin(5 * ph)
    return v * .2 * x * np.minimum(1, tt * 60) * np.minimum(1, (n - np.arange(n)) / (SR * .05))
def pad(ms, dur, v=1):
    n = int(SR * dur); x = sum(saw(hz(m) * d, n, 8) for m in ms for d in (.996, 1.004))
    e = np.minimum(1, t(n) * 1.5) * np.minimum(1, (n - np.arange(n)) / (SR * .6))
    return v * .07 * lp(x, 700) * e

class Loop:
    def __init__(self, step, steps):
        self.step, self.steps, self.n = step, steps, int(round(step * steps * SR))
        self.buf = np.zeros(self.n * 2 + SR * 6)
    def add(self, pos, snd):                       # pos en pasos; se escribe en las dos vueltas
        for rep in (0, 1):
            i = int(round(pos * self.step * SR)) + rep * self.n
            self.buf[i:i + len(snd)] += snd[:len(self.buf) - i]
    def pat(self, pattern, fn, bars=None, per_bar=None):
        """pattern: texto por compás; 'X' fuerte, 'x' medio, 'o' suave, '.' silencio."""
        per_bar = per_bar or len(pattern)
        for bar in (bars if bars is not None else range(self.steps // per_bar)):
            for i, ch in enumerate(pattern):
                v = {"X": 1.0, "x": .7, "o": .4}.get(ch)
                if v: self.add(bar * per_bar + i, fn(v))
    def notes(self, seq, fn, v=1):                  # seq: (paso, nota midi, duración en pasos)
        for pos, m, d in seq: self.add(pos, fn(m, d * self.step, v))
    def render(self, name):
        x = self.buf
        d = int(.19 * SR); wet = np.zeros_like(x)   # eco corto con realimentación = sala
        fb = lp(x, 2500) * .22
        for k in range(1, 5): wet[d * k:] += fb[:-d * k] * (.55 ** (k - 1))
        x = (x + wet)[self.n:self.n * 2]
        x = np.tanh(x * 1.1 / max(1e-9, np.percentile(np.abs(x), 99.7))) * .89
        wav = os.path.join(PREV, name + ".wav")
        import wave
        with wave.open(wav, "wb") as w:
            w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((x * 32767).astype("<i2").tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "4", os.path.join(OUT, name + ".ogg")], check=True)
        os.remove(wav)
        print(name, round(self.n / SR, 2), "s")

# ============ El Tamborilero: 12/8, casi todo percusión ============
def drummer(stage):
    L = Loop(1 / 6, 96)                             # 8 compases de 12 pasos, 16 s
    L.pat("X.....x..o..", lambda v: taiko(v, 62))                       # el gran tambor
    L.pat("......X.....", lambda v: kick(v * .9))                       # latido
    L.pat("...o.....o.o", lambda v: wood(v, 760), bars=(1, 3, 5, 7))
    L.add(0, gong(1)); L.add(48, gong(.6))
    L.add(0, pad([26, 33], 16, 1.0))                                    # zumbido grave de fondo
    if stage >= 2:
        L.pat("xoxxoxxoxxox", shaker)
        L.pat("...x.....x..", frame)
        L.pat("........o.xX", lambda v: tom(v, 110), bars=(1, 5)); L.pat("......x.x.XX", lambda v: tom(v, 95), bars=(3, 7))
        L.pat("..x..o......", lambda v: taiko(v * .8, 80))
        L.notes([(b * 12 + s, 38, 1.5) for b in range(8) for s in (0, 6)], bass, .9)
    if stage >= 3:
        L.pat("x.ox.ox.ox.o", lambda v: taiko(v * .75, 95))                 # tambores a doble tiempo
        L.pat("...X.....X..", clap)
        L.pat("..o..x..o..x", anvil, bars=(0, 2, 4, 6)); L.pat(".x..x..x.x.x", lambda v: wood(v, 1150), bars=(1, 3, 5, 7))
        L.pat("XxXxXxXxXXXX", lambda v: tom(v, 140), bars=(7,))
        L.add(0, crash(1)); L.add(48, crash(.8))
        L.notes([(b * 12 + s, m, 1.2) for b in range(8) for s, m in ((3, 38), (4, 41), (9, 44), (10, 43))], bass, .8)
        mot = [(0, 62, 5), (6, 65, 2.5), (9, 63, 2.5), (12, 62, 9), (24, 62, 5), (30, 68, 2.5), (33, 67, 2.5), (36, 65, 9)]
        L.notes(mot + [(p + 48, m, d) for p, m, d in mot], lead, .55)        # motivo corto y lejano
    L.render(f"echo_drummer_{stage}")

# ============ Sierpe de Magma: 4/4 rápido, mi frigio ============
def serpent(stage):
    L = Loop(.1, 128)                               # 150 pulsos/min, 8 compases, 12,8 s
    roots = [28, 28, 29, 28, 28, 28, 31, 29]        # Mi Mi Fa Mi | Mi Mi Sol Fa
    for b, r in enumerate(roots):
        L.notes([(b * 16 + s, r + (12 if s in (6, 14) else 0), 1.6) for s in range(0, 16, 2)], bass, 1.0)
        L.add(b * 16, pad([r + 24, r + 31, r + 36], 1.6, 1.0))
    L.pat("X.....x.X.......", kick); L.pat("..o...o...o...o.", hat)
    if stage >= 2:
        L.pat("....X.......X...", snare); L.pat("o.o.o.o.o.o.o.o.", hat)
        L.pat("..........x...x.", kick)
        for b, r in enumerate(roots):
            for s in (0, 6, 10):
                for m in (r + 24, r + 27, r + 31): L.add(b * 16 + s, brass(m, .28, .9))
        L.pat("..............xX", lambda v: tom(v, 130), bars=(3, 7))
    if stage >= 3:
        L.pat("x.x.x.x.x.x.x.x.", lambda v: kick(v * .7)); L.pat("xoxoxoxoxoxoxoxo", hat)
        L.add(0, crash(1)); L.add(64, crash(.9))
        mel = [(0, 76, 6), (6, 77, 2), (8, 76, 4), (12, 74, 4), (16, 76, 8), (24, 71, 8),
               (32, 77, 6), (38, 79, 2), (40, 77, 4), (44, 76, 4), (48, 74, 6), (54, 72, 2), (56, 71, 8),
               (64, 76, 6), (70, 77, 2), (72, 79, 4), (76, 81, 4), (80, 83, 8), (88, 79, 8),
               (96, 79, 6), (102, 77, 2), (104, 76, 4), (108, 74, 4), (112, 77, 6), (118, 76, 2), (120, 76, 8)]
        L.notes(mel, lead, 1.0)
        L.pat("X.x.X.xxX.x.XxXX", lambda v: tom(v, 150), bars=(7,))
    L.render(f"magma_serpent_{stage}")

# ============ Gran Bestia de Ceniza: lento y pesado, do menor, golpes de piedra ============
def beast(stage):
    L = Loop(.15625, 128)                           # 96 pulsos/min, 8 compases, 20 s
    riff = [(0, 24, 3), (4, 24, 2), (6, 27, 2), (8, 24, 3), (12, 30, 2), (14, 29, 2)]
    riff2 = [(0, 24, 3), (4, 24, 2), (6, 27, 2), (8, 31, 3), (12, 32, 2), (14, 31, 2)]
    for b in range(8):
        L.notes([(b * 16 + p, m, d) for p, m, d in (riff2 if b in (3, 7) else riff)], bass, 1.1)
        L.notes([(b * 16 + p, m + 12, d) for p, m, d in (riff2 if b in (3, 7) else riff)], brass, .9)
    L.pat("X.........X.....", lambda v: taiko(v, 55)); L.pat("X.........x.....", kick)   # pisotones
    L.pat("....x.......x.o.", stone)
    L.add(0, pad([36, 43], 20, .9))
    if stage >= 2:
        L.pat("....X.......X...", snare); L.pat("..o...o...o...o.", lambda v: stone(v * .7))
        L.pat("......o.......o.", anvil)
        arp = [60, 63, 67, 72, 67, 63]                                   # campanitas: los rebotes
        L.notes([(b * 16 + 2 + i * 2, arp[i % 6] + (0 if b % 4 < 2 else -2), 1) for b in (1, 3, 5, 7) for i in range(6)], lambda m, d, v: bell(m, v), .9)
        L.pat("............x.xX", lambda v: tom(v, 100), bars=(3, 7))
    if stage >= 3:
        L.pat("x.x.x.x.x.x.x.x.", hat); L.pat("......x.x.....x.", lambda v: taiko(v * .7, 75))
        L.add(0, crash(1)); L.add(64, crash(.8)); L.add(0, gong(.7))
        mel = [(0, 60, 6), (6, 63, 2), (8, 62, 4), (12, 60, 4), (16, 67, 8), (24, 66, 4), (28, 65, 4),
               (32, 60, 6), (38, 63, 2), (40, 65, 4), (44, 67, 4), (48, 68, 6), (54, 67, 2), (56, 67, 8)]
        L.notes(mel + [(p + 64, m + (12 if p >= 32 else 0), d) for p, m, d in mel], brass, 1.5)
        L.pat("X.x.X.x.X.xxXXXX", lambda v: tom(v, 85), bars=(7,))
    L.render(f"ash_beast_{stage}")

for s in (1, 2, 3): drummer(s); serpent(s); beast(s)
