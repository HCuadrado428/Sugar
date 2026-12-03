"""Temas de los jefes para orquesta. Composición propia, tocada con el banco GeneralUser GS (libre para
música propia) a través de tinysoundfont, con reverberación de sala. Tres capas por jefe, una por fase:
cada fase es el mismo bucle con más instrumentos. Cada bucle se toca dos veces y se guarda la segunda
vuelta, para que las colas enlacen sin corte. Uso: gen_music.py <repo> <GeneralUser-GS.sf2>"""
import os, subprocess, sys, wave
import numpy as np
from scipy.signal import fftconvolve, butter, lfilter
import tinysoundfont
SR = 44100
OUT = os.path.join(sys.argv[1], "src/main/resources/assets/sugar/sounds/music")
SF2 = sys.argv[2]
os.makedirs(OUT, exist_ok=True)
# canal: (programa, volumen, pan)
TAIKO, TIMP, BASS, TREM, HORN, TBN, CHOIR, STR, TOM, KIT, ORCH, TUBA, BRASS, PIZZ, BELL, TPT = range(16)
INST = {TAIKO: (116, 127, 64), TIMP: (47, 120, 80), BASS: (43, 115, 90), TREM: (44, 85, 50), HORN: (60, 115, 45), TBN: (57, 110, 85),
        CHOIR: (52, 95, 64), STR: (48, 105, 40), TOM: (117, 115, 70), TUBA: (58, 115, 80), BRASS: (61, 105, 75), PIZZ: (45, 110, 45),
        BELL: (14, 100, 64), TPT: (56, 100, 70)}
BONGO_H, BONGO_L, CONGA_M, CONGA_H, CONGA_L, SHAKER, TAMB, CRASH = 60, 61, 62, 63, 64, 70, 54, 49
C_BD, C_SD, C_CYM = 36, 38, 57          # kit orquestal: bombo de concierto, caja, platos

class Score:
    def __init__(self, beat, beats):
        self.beat, self.beats, self.ev = beat, beats, []
        self.rng = np.random.default_rng(11)
    def note(self, ch, at, key, dur, vel, late=0.0):
        """Toque humano: cada nota entra unas milésimas antes o después y con algo más o menos de fuerza."""
        drum = ch in (TAIKO, TIMP, TOM, KIT, ORCH)
        jit = self.rng.normal(0, .006 if drum else .012) + late       # igual en las dos vueltas, para que el bucle enlace
        if at * self.beat + jit < 0: jit = abs(jit)                   # nada entra antes del primer pulso
        v = vel if vel < 2 else vel * (1 + self.rng.normal(0, .09 if drum else .05))
        for rep in (0, 1):
            t0 = (at + rep * self.beats) * self.beat + jit
            self.ev.append((t0, 1, ch, key, int(max(1, min(127, v)))))
            self.ev.append((t0 + max(.05, dur * self.beat - .005), 0, ch, key, 0))
    def chord(self, ch, at, keys, dur, vel):
        for i, k in enumerate(sorted(keys)): self.note(ch, at, k, dur, vel, late=i * .012)   # las voces no entran a la vez
    def breathe(self):
        """Dinámica: cuerdas, metales y coro crecen hacia el centro de cada frase de 4 compases y se relajan al final."""
        for ch in (BASS, TREM, HORN, TBN, CHOIR, STR, TUBA, BRASS, TPT):
            drift = self.rng.uniform(0, 6.28)
            for i in range(int(self.beats * 2 * 2)):
                at = i / 2
                x = (at % 16) / 16
                val = 88 + 34 * np.sin(np.pi * x) ** 1.5 + 5 * np.sin(at * .37 + drift)
                self.ev.append((at * self.beat, -1, ch, 11, int(max(40, min(127, val)))))
    def hits(self, ch, key, pattern, step, bars, bar_beats, vel=100):
        """pattern: 'X' fuerte, 'x' medio, 'o' suave, '.' silencio; un carácter por paso."""
        roll = ch == TOM                                # los redobles crecen hacia el golpe final
        for b in bars:
            for i, c in enumerate(pattern):
                v = {"X": 1.0, "x": .72, "o": .45}.get(c)
                if v and roll: v *= .6 + .5 * i / max(1, len(pattern) - 1)
                if v: self.note(ch, b * bar_beats + i * step, key, step * .9, vel * v)
    def render(self, name):
        s = tinysoundfont.Synth(samplerate=SR); sf = s.sfload(SF2)
        for ch, (prog, vol, pan) in INST.items():
            s.program_select(ch, sf, 0, prog); s.control_change(ch, 7, vol); s.control_change(ch, 10, pan)
        s.program_select(KIT, sf, 128, 0, True); s.control_change(KIT, 7, 120)
        s.program_select(ORCH, sf, 128, 48, True); s.control_change(ORCH, 7, 127)
        self.breathe()
        n = int(round(self.beats * self.beat * SR)); total = 2 * n + 4 * SR
        out = np.zeros((total, 2), np.float32); pos = 0
        for t0, on, ch, key, vel in sorted(self.ev, key=lambda e: (e[0], e[1])):
            i = min(total, int(t0 * SR))
            if i > pos: out[pos:i] = np.frombuffer(s.generate(i - pos), np.float32).reshape(-1, 2); pos = i
            if on < 0: s.control_change(ch, key, vel)
            elif on: s.noteon(ch, key, vel)
            else: s.noteoff(ch, key)
        if pos < total: out[pos:] = np.frombuffer(s.generate(total - pos), np.float32).reshape(-1, 2)
        # Sala de conciertos: respuesta de ruido que se apaga en 2,4 s, más oscura que el sonido directo
        rng = np.random.default_rng(3); m = int(2.4 * SR); b, a = butter(2, 3500 / (SR / 2))
        wet = np.zeros_like(out)
        for c in (0, 1):
            ir = lfilter(b, a, rng.standard_normal(m)) * np.exp(-np.arange(m) / SR * 2.6); ir[:int(.02 * SR)] = 0
            wet[:, c] = fftconvolve(out[:, c], ir / np.sqrt((ir ** 2).sum()))[:total]
        x = (out + .33 * wet)[n:2 * n]
        x = np.tanh(x * 1.15 / max(1e-9, np.percentile(np.abs(x), 99.8))) * .9
        wav = f"/tmp/{name}.wav"
        with wave.open(wav, "wb") as w:
            w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes((x * 32767).astype("<i2").tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "2", os.path.join(OUT, name + ".ogg")], check=True)
        os.remove(wav); print(name, round(n / SR, 1), "s")

# ============ El Tamborilero: 12/8, re menor. Tambores, bongos y congas por delante ============
def drummer(stage):
    lvl, stage = stage, 3                                              # el tema completo suena desde la fase 1
    S = Score(.5 if lvl < 3 else .44, 64); T = 1 / 3; H = 1 / 6; B = range(16)                       # 16 compases de 4 pulsos en tresillos, 32 s
    prog = [38, 38, 34, 36, 38, 38, 34, 33] * 2                        # Re Re Sib Do | Re Re Sib La
    S.hits(TAIKO, 45, "X.....x..x..", T, B, 4, 120); S.hits(ORCH, C_BD, "X.....x.....", T, B, 4, 115)
    S.hits(KIT, BONGO_H, "..xo.x..xo.x", T, B, 4, 105); S.hits(KIT, BONGO_L, "o....o.o...o", T, B, 4, 100)
    S.hits(KIT, CONGA_L, "...x.....x..", T, B, 4, 95)
    for b in range(0, 16, 2): S.note(TIMP, b * 4, 38, 2, 95)
    for b in B:
        S.chord(BASS, b * 4, [prog[b] - 12], 4, 85); S.chord(TREM, b * 4, [prog[b] + 12, prog[b] + 19], 4, 50)
    if stage >= 2:
        S.hits(KIT, CONGA_H, "x.ox.oxxox.o", T, B, 4, 105); S.hits(KIT, CONGA_M, ".x..x....x..", T, B, 4, 90)
        S.hits(KIT, SHAKER, "xoxxoxxoxxox", T, B, 4, 70); S.hits(TAIKO, 50, "..x..x.....x", T, B, 4, 105)
        S.hits(KIT, BONGO_H, "XxXxXxxXxXXX", T, (3, 7, 11, 15), 4, 110)                 # redobles de bongo
        S.hits(TOM, 43, ".........xXX", T, (1, 5, 9, 13), 4, 110)
        for b in B:
            S.hits(TIMP, prog[b], "X.....x..x..", T, (b,), 4, 100)
            S.chord(TBN, b * 4, [prog[b]], 4, 80); S.chord(TUBA, b * 4, [prog[b] - 12], 4, 85)
            S.chord(CHOIR, b * 4, [prog[b] + 12, prog[b] + 19], 4, 55)
    if stage >= 3:
        S.hits(TAIKO, 41, "X.xX.xX.xX.x", T, B, 4, 127); S.hits(ORCH, C_SD, "...x.....x.x", T, B, 4, 100)
        S.hits(TOM, 48, "x..x..x.xx.x", T, (2, 6, 10, 14), 4, 105); S.hits(TOM, 40, "XxXxXxXXXXXX", T, (7, 15), 4, 120)
        S.hits(KIT, TAMB, "..x..x..x..x", T, B, 4, 85)
        for b in (0, 4, 8, 12): S.note(ORCH, b * 4, C_CYM, 4, 115)
        for b in B: S.hits(STR, prog[b] + 12, "x.xx.xx.xx.x", T, (b,), 4, 85)   # cuerdas en ostinato
        mel = [(0, 62, 3), (3, 65, 1), (4, 69, 4), (8, 70, 3), (11, 69, 1), (12, 67, 2), (14, 65, 2),
               (16, 69, 3), (19, 67, 1), (20, 65, 4), (24, 62, 2), (26, 65, 2), (28, 64, 4)]
        for rep, top in ((0, 0), (32, 1)):
            for at, k, d in mel:
                S.note(HORN, at + rep, k, d, 110); S.note(TBN, at + rep, k - 12, d, 95)
                if top: S.note(CHOIR, at + rep, k + 12, d, 85); S.note(TPT, at + rep, k, d, 90)
    if lvl >= 2:                                                       # fase 2: bongos y congas al doble (seisillos)
        S.hits(KIT, BONGO_H, "x.xoxox.xoxox.xoxox.xoxo", H, B, 4, 100); S.hits(KIT, CONGA_H, "..x...x.x...x.x...x.x.x.", H, B, 4, 95)
        S.hits(TAIKO, 50, "x..x.x..x.xx", T, B, 4, 110)
    if lvl >= 3:                                                       # fase 3: más rápido y con todos los tambores doblando
        S.hits(TAIKO, 43, "X.xxX.xxX.xxX.xxX.xxXxXx", H, B, 4, 122); S.hits(KIT, BONGO_L, "o.xo.xo.xo.xo.xo.xo.xoxx", H, B, 4, 100)
        S.hits(TOM, 45, "x.x.xxx.x.xxXxXxXxXXXXXX", H, (3, 7, 11, 15), 4, 118); S.hits(TIMP, 38, "X..x..X..xxx", T, B, 4, 105)
        for b in (2, 6, 10, 14): S.note(ORCH, b * 4, C_CYM, 4, 105)
    S.render(f"echo_drummer_{lvl}")

# ============ Sierpe de Magma: 4/4 rápido, mi frigio. Cuerdas en ostinato, metales y timbales ============
def serpent(stage):
    lvl, stage = stage, 3
    S = Score(.4 if lvl < 3 else .37, 64); B = range(16)                                   # 150 pulsos/min, 16 compases, 25,6 s
    prog = [40, 40, 41, 40, 40, 40, 43, 41, 45, 45, 43, 41, 40, 41, 43, 47]
    minor = lambda r: [r, r + 3, r + 7] if r in (40, 45, 47) else [r, r + 4, r + 7]
    for b, r in enumerate(prog):
        for i in range(8):                                             # ostinato de violonchelos y contrabajos
            k = r + (7 if i in (3, 6) else 12 if i == 5 else 0)
            S.note(STR, b * 4 + i * .5, k, .4, 95 if i % 2 == 0 else 75); S.note(BASS, b * 4 + i * .5, k - 12, .4, 90 if i % 4 == 0 else 60)
        S.chord(TREM, b * 4, [k + 12 for k in minor(r)], 4, 55)
    S.hits(TIMP, 40, "X.....x.x.......", .25, B, 4, 105); S.hits(ORCH, C_BD, "X.......x.......", .25, B, 4, 110)
    S.hits(KIT, BONGO_H, "..x.x..x..x.x.xx", .25, B, 4, 80); S.hits(KIT, BONGO_L, "x.....x..x......", .25, B, 4, 80)
    if stage >= 2:
        S.hits(ORCH, C_SD, "x.xxx.xxx.xxxxxx", .25, B, 4, 80); S.hits(TAIKO, 45, "X.....x...X..x..", .25, B, 4, 115)
        for b, r in enumerate(prog):
            for at in (0, 1.5, 3):
                S.chord(BRASS, b * 4 + at, [k + 12 for k in minor(r)], .45, 105); S.note(TUBA, b * 4 + at, r - 12, .45, 100)
            S.chord(HORN, b * 4, [r + 12, r + 19], 4, 75)
        for b in (0, 8): S.note(ORCH, b * 4, C_CYM, 4, 110)
        S.hits(TOM, 45, "........x.x.XXXX", .25, (7, 15), 4, 115)
    if stage >= 3:
        S.hits(TIMP, 40, "x.x.x.x.x.x.xxxx", .25, (3, 7, 11, 15), 4, 110); S.hits(TAIKO, 41, "x.x.x.x.x.x.x.x.", .25, B, 4, 100)
        for b in (4, 12): S.note(ORCH, b * 4, C_CYM, 4, 110)
        mel = [(0, 64, 3), (3, 65, 1), (4, 64, 2), (6, 62, 2), (8, 64, 4), (12, 59, 4),
               (16, 65, 3), (19, 67, 1), (20, 65, 2), (22, 64, 2), (24, 67, 3), (27, 65, 1), (28, 65, 4),
               (32, 69, 3), (35, 71, 1), (36, 72, 4), (40, 71, 3), (43, 69, 1), (44, 69, 4),
               (48, 71, 3), (51, 72, 1), (52, 69, 2), (54, 67, 2), (56, 67, 2), (58, 69, 2), (60, 71, 4)]
        for at, k, d in mel:
            S.note(HORN, at, k, d, 115); S.note(TPT, at, k + 12, d, 100 if at >= 32 else 0.1)
            S.note(CHOIR, at, k + 12, d, 85)
    if lvl >= 2:                                                       # fase 2: bongos y timbales doblan
        S.hits(KIT, BONGO_H, "xoxxxoxxxoxxxoxx", .25, B, 4, 90); S.hits(KIT, CONGA_H, "..x...x...x..x.x", .25, B, 4, 90)
        S.hits(TIMP, 40, "x.x.x.x.x.x.x.xx", .25, (1, 5, 9, 13), 4, 105)
    if lvl >= 3:                                                       # fase 3: más rápido, taikos a semicorcheas y platos
        S.hits(TAIKO, 45, "XxxxXxxxXxxxXxXx", .25, B, 4, 112); S.hits(TOM, 47, "x.xxx.xxXxXxXXXX", .25, (3, 11), 4, 115)
        for b in (2, 6, 10, 14): S.note(ORCH, b * 4, C_CYM, 4, 105)
    S.render(f"magma_serpent_{lvl}")

# ============ Gran Bestia de Ceniza: marcha lenta y pesada, do menor. Metales graves y pisotones ============
def beast(stage):
    lvl, stage = stage, 3
    S = Score(.625 if lvl < 3 else .56, 64); B = range(16)                                 # 96 pulsos/min, 16 compases, 40 s
    prog = [36, 36, 32, 34] * 4                                        # Do Do Lab Sib
    riff = [(0, 0, .75), (1, 0, .5), (1.5, 3, .5), (2, 0, .75), (3, 6, .5), (3.5, 5, .5)]
    for b, r in enumerate(prog):
        for at, k, d in riff:
            S.note(TUBA, b * 4 + at, r - 12 + k, d, 115); S.note(TBN, b * 4 + at, r + k, d, 105); S.note(BASS, b * 4 + at, r - 12 + k, d, 100)
        S.chord(TREM, b * 4, [r + 12, r + 19], 4, 45)
    S.hits(TAIKO, 41, "X.........X.....", .25, B, 4, 127); S.hits(ORCH, C_BD, "X.........x.....", .25, B, 4, 120)   # pisotones
    S.hits(TIMP, 36, "X...............", .25, B, 4, 105)
    S.hits(KIT, CONGA_L, "....x.......x.x.", .25, B, 4, 90); S.hits(KIT, BONGO_L, "......x.......x.", .25, B, 4, 80)
    if stage >= 2:
        S.hits(ORCH, C_SD, "....X..x....X.xx", .25, B, 4, 95); S.hits(KIT, BONGO_H, "..x...x..x...xx.", .25, B, 4, 85)
        S.hits(TIMP, 43, "..........x...x.", .25, B, 4, 95)
        for b, r in enumerate(prog):
            S.chord(HORN, b * 4, [r + 12, r + 15 if r == 36 else r + 16, r + 19], 4, 80)
            if b % 2 == 1:                                             # pizzicatos y campanas: los rebotes
                for i, k in enumerate([0, 7, 12, 15, 12, 7]):
                    S.note(PIZZ, b * 4 + .5 + i * .5, r + 24 + k, .4, 95); S.note(BELL, b * 4 + .5 + i * .5, r + 24 + k, .5, 70 if i % 2 == 0 else 0.1)
        S.hits(TOM, 41, "............x.XX", .25, (3, 7, 11, 15), 4, 115)
    if stage >= 3:
        S.hits(TAIKO, 47, "..x.x...x.....x.", .25, B, 4, 105); S.hits(KIT, TAMB, "x.x.x.x.x.x.x.x.", .25, B, 4, 70)
        for b in (0, 4, 8, 12): S.note(ORCH, b * 4, C_CYM, 4, 115)
        for b, r in enumerate(prog): S.hits(STR, r + 12, "x.xxx.xxx.xxx.xx", .25, (b,), 4, 80)
        mel = [(0, 60, 3), (3, 63, 1), (4, 62, 2), (6, 60, 2), (8, 63, 3), (11, 60, 1), (12, 62, 4),
               (16, 67, 3), (19, 65, 1), (20, 63, 2), (22, 62, 2), (24, 63, 2), (26, 65, 2), (28, 67, 4)]
        for rep in (0, 32):
            for at, k, d in mel:
                S.note(BRASS, at + rep, k, d, 110); S.note(HORN, at + rep, k, d, 105)
                if rep: S.note(CHOIR, at + rep, k + 12, d, 90); S.note(TPT, at + rep, k + 12, d, 90)
        S.hits(TOM, 38, "X.x.X.x.XxXxXXXX", .25, (15,), 4, 120)
    if lvl >= 2:                                                       # fase 2: bongos y congas a semicorcheas
        S.hits(KIT, BONGO_H, "x.xxx.xxx.xxxxxx", .25, B, 4, 92); S.hits(KIT, CONGA_H, "..x..x....x..x.x", .25, B, 4, 92)
        S.hits(TAIKO, 45, "....x..x....x.xx", .25, B, 4, 108)
    if lvl >= 3:                                                       # fase 3: más rápido, tambores doblando y más timbal
        S.hits(TAIKO, 43, "X.xxX.xxX.xxXxXx", .25, B, 4, 118); S.hits(TIMP, 36, "X..x..x.X..x.xxx", .25, B, 4, 108)
        S.hits(TOM, 43, "x.xxx.xxXxXxXXXX", .25, (3, 7, 11), 4, 115)
        for b in (2, 6, 10, 14): S.note(ORCH, b * 4, C_CYM, 4, 105)
    S.render(f"ash_beast_{lvl}")

for st in (1, 2, 3): drummer(st); serpent(st); beast(st)
