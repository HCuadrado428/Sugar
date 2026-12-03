"""Temas de los jefes para orquesta (versión 2, compuestos desde cero). Composición propia, tocada con el
banco GeneralUser GS (libre para música propia) mediante tinysoundfont, con reverberación de sala.
Cada pieza tiene secciones (tema, repetición ampliada, contraste y final a toda orquesta) y tres versiones,
una por fase: 1 = la pieza; 2 = con la percusión doblada; 3 = además, más rápida.
Las melodías se tocan ligadas, con vibrato y con el volumen creciendo dentro de cada nota.
Cada bucle se toca dos veces y se guarda la segunda vuelta para que enlace sin corte.
Uso: gen_music.py <repo> <GeneralUser-GS.sf2> [jefe]"""
import os, subprocess, sys, wave
import numpy as np
from scipy.signal import fftconvolve, butter, lfilter
import tinysoundfont
SR = 44100
OUT = os.path.join(sys.argv[1], "src/main/resources/assets/sugar/sounds/music")
SF2 = sys.argv[2]
os.makedirs(OUT, exist_ok=True)
# percusión del kit estándar y del kit orquestal
BONGO_H, BONGO_L, CONGA_M, CONGA_H, CONGA_L, TIMB_H, TIMB_L, AGOGO, SHAKER, TAMB, WOOD_H, WOOD_L, TRI = 60, 61, 62, 63, 64, 65, 66, 67, 70, 54, 76, 77, 81
C_BD, C_SD, C_CYM = 36, 38, 57
VEL = {"X": 1.0, "x": .72, "o": .45}

class Score:
    def __init__(self, beat, beats, inst, pads=(), kit=118, orch=127, wet=.36, tail=2.4):
        """inst: nombre -> (programa GM, volumen, pan). 'kit' y 'orch' son los dos kits de percusión."""
        self.beat, self.beats, self.ev, self.rng = beat, beats, [], np.random.default_rng(11)
        self.inst, self.ch, free = inst, {"kit": 9}, [c for c in range(16) if c != 9]
        for name in list(inst) + ["orch"]: self.ch[name] = free.pop(0)
        self.kitvol, self.orchvol, self.wet, self.tail = kit, orch, wet, tail
        self.pads, self.drums = pads, ("kit", "orch", "taiko", "timp", "tom")
    def _ev(self, t, kind, ch, a, b):
        for rep in (0, 1): self.ev.append((t + rep * self.beats * self.beat, kind, self.ch[ch], a, b))
    def note(self, ch, at, key, dur, vel, late=0.0):
        drum = ch in self.drums
        jit = self.rng.normal(0, .005 if drum else .010) + late
        if at * self.beat + jit < 0: jit = abs(jit)
        v = int(max(1, min(127, vel * (1 + self.rng.normal(0, .09 if drum else .05)))))
        self._ev(at * self.beat + jit, 1, ch, key, v)
        self._ev(at * self.beat + jit + max(.05, dur * self.beat - .005), 0, ch, key, 0)
    def chord(self, ch, at, keys, dur, vel):
        for i, k in enumerate(sorted(keys)): self.note(ch, at, k, dur, vel, late=i * .012)
    def pat(self, ch, key, pattern, step, at, vel=100, cresc=None):
        """Golpes: un carácter por paso ('X' fuerte, 'x' medio, 'o' suave). cresc=(desde, hasta) escala la fuerza."""
        for i, c in enumerate(pattern):
            v = VEL.get(c)
            if not v: continue
            if cresc: v *= cresc[0] + (cresc[1] - cresc[0]) * i / max(1, len(pattern) - 1)
            self.note(ch, at + i * step, key, step * .9, vel * v)
    def bars(self, ch, key, pattern, step, bars, vel=100, bar_beats=4):
        for b in bars: self.pat(ch, key, pattern, step, b * bar_beats, vel)
    def roll(self, ch, key, at, dur, v0, v1, step=.125):
        n = int(dur / step)
        for i in range(n): self.note(ch, at + i * step, key, step, v0 + (v1 - v0) * i / max(1, n - 1))
    def echo(self, names, delay, gains=(.5, .25)):
        """Eco: repite lo tocado por esos instrumentos, cada vez más flojo (para el santuario del Tamborilero)."""
        chs = {self.ch[n] for n in names}; extra = []
        for t, kind, ch, a, b in self.ev:
            if ch in chs and kind in (0, 1):
                for i, g in enumerate(gains): extra.append((t + delay * (i + 1) * self.beat, kind, ch, a, max(1, int(b * g)) if kind else 0))
        self.ev += extra
    def sing(self, ch, notes, vel, shift=0, at0=0, glide=False):
        """Melodía ligada: cada nota solapa un poco con la siguiente, crece hasta su centro y lleva vibrato si es larga."""
        prev = None
        for at, key, dur in notes:
            at += at0; secs = dur * self.beat
            slide = 0 if not glide or prev is None else max(-2, min(2, prev - key)) * 4096      # entra desde la nota anterior
            prev = key
            self.note(ch, at, key + shift, dur * 1.04, vel * (1.06 if at % 4 == 0 else 1.0))
            steps = max(2, int(secs / .04))
            for i in range(steps):
                x = i / (steps - 1)
                self._ev(at * self.beat + x * secs * .98, 2, ch, 11, int(84 + 43 * np.sin(np.pi * min(1, x * 1.25)) ** .8))
                bend = slide * max(0, 1 - x * secs / .09) if slide else 0
                if secs > .45 and x * secs > .22: bend += 450 * np.sin(2 * np.pi * 5.6 * x * secs)    # vibrato de ±11 cents
                if bend or slide: self._ev(at * self.beat + x * secs * .98, 3, ch, int(max(0, min(16383, 8192 + bend))), 0)
            self._ev((at + dur) * self.beat, 3, ch, 8192, 0)
    def breathe(self):
        for ch in self.pads:                                            # los colchones crecen hacia el centro de cada frase
            drift = self.rng.uniform(0, 6.28)
            for i in range(int(self.beats * 2)):
                at = i / 2; x = (at % 16) / 16
                self._ev(at * self.beat, 2, ch, 11, int(max(40, min(127, 90 + 32 * np.sin(np.pi * x) ** 1.5 + 5 * np.sin(at * .37 + drift)))))
    def render(self, name):
        self.breathe()
        s = tinysoundfont.Synth(samplerate=SR); sf = s.sfload(SF2)
        for nm, (prog, vol, pan) in self.inst.items():
            c = self.ch[nm]; s.program_select(c, sf, 0, prog); s.control_change(c, 7, vol); s.control_change(c, 10, pan)
        s.program_select(9, sf, 128, 0, True); s.control_change(9, 7, self.kitvol)
        s.program_select(self.ch["orch"], sf, 128, 48, True); s.control_change(self.ch["orch"], 7, self.orchvol)
        solo = [self.ch[x] for x in os.environ.get("SOLO", "").split(",") if x]      # para medir el balance de un grupo
        n = int(round(self.beats * self.beat * SR)); total = 2 * n + 4 * SR
        out = np.zeros((total, 2), np.float32); pos = 0
        for t0, kind, ch, a, b in sorted(self.ev, key=lambda e: (e[0], -e[1] if e[1] > 1 else e[1])):
            i = min(total, max(0, int(t0 * SR)))
            if i > pos: out[pos:i] = np.frombuffer(s.generate(i - pos), np.float32).reshape(-1, 2); pos = i
            if kind == 1 and solo and ch not in solo: continue
            if kind == 1: s.noteon(ch, a, b)
            elif kind == 0: s.noteoff(ch, a)
            elif kind == 2: s.control_change(ch, a, b)
            else: s.pitchbend(ch, a)
        if pos < total: out[pos:] = np.frombuffer(s.generate(total - pos), np.float32).reshape(-1, 2)
        rng = np.random.default_rng(3); m = int((self.tail + .4) * SR); b, a = butter(2, 3800 / (SR / 2)); bl, al = butter(2, 110 / (SR / 2))
        wet = np.zeros_like(out)
        for c in (0, 1):                                                # sala grande: 2,6 s de cola con 30 ms de retardo inicial
            ir = lfilter(b, a, rng.standard_normal(m)) * np.exp(-np.arange(m) / SR * 6 / self.tail); ir[:int(.03 * SR)] = 0
            wet[:, c] = fftconvolve(out[:, c], ir / np.sqrt((ir ** 2).sum()))[:total]
        x = out + self.wet * wet
        bh, ah = butter(2, 38 / (SR / 2), "high")
        for c in (0, 1): x[:, c] = lfilter(bh, ah, x[:, c] + .12 * lfilter(bl, al, x[:, c]))   # algo de peso, sin subgraves que fuercen el altavoz
        x = x[n:2 * n]
        if solo: np.save(f"/tmp/solo_{name}.npy", x); return
        if os.environ.get("RAW"): np.save(f"/tmp/raw_{name}.npy", x)
        x = np.tanh(x * .95 / max(1e-9, np.percentile(np.abs(x), 99.9))) * .72   # limitador: más lleno y más fuerte
        wav = f"/tmp/{name}.wav"
        with wave.open(wav, "wb") as w:
            w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes((x * 32767).astype("<i2").tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "2", os.path.join(OUT, name + ".ogg")], check=True)
        os.remove(wav); print(name, round(n / SR, 1), "s")

# =====================================================================================================
# SIERPE DE MAGMA — rápida y agresiva. Re frigio dominante (Re Mib Fa# Sol La Sib Do), 4/4 a 168.
# Tema A (trompas) · A' (trompetas y coro, una octava arriba) · B (oboe sinuoso, casi sin percusión) · A'' (tutti)
# =====================================================================================================
def serpent(lvl):
    inst = {"str": (48, 127, 40), "bass": (43, 127, 88), "trem": (44, 100, 52), "horn": (60, 127, 44), "tpt": (56, 127, 72),
            "tbn": (57, 127, 84), "tuba": (58, 120, 80), "brass": (61, 112, 76), "choir": (52, 118, 64), "shanai": (111, 76, 58), "bell": (14, 104, 70),
            "harp": (46, 100, 36), "taiko": (116, 62, 64), "timp": (47, 80, 80)}
    S = Score(60 / 168 * (1 if lvl < 3 else .93), 128, inst, pads=("trem",), kit=70, orch=58)
    D, Eb, Cm, Gm = (38, 4), (39, 4), (36, 3), (43, 3)
    prog = [D, D, Eb, D, D, D, Cm, Eb,  D, D, Eb, D, D, D, Gm, Eb,  Gm, Gm, D, D, Gm, Gm, Eb, Eb,  D, D, Eb, D, Cm, Eb, D, D]
    A = [(0, 62, 2), (2, 66, 1), (3, 67, 1), (4, 69, 3), (7, 70, .5), (7.5, 69, .5), (8, 67, 2), (10, 70, 1), (11, 67, 1), (12, 66, 1.5), (13.5, 63, .5), (14, 62, 2),
         (16, 62, 2), (18, 66, 1), (19, 69, 1), (20, 72, 3), (23, 70, .5), (23.5, 69, .5)]
    A1 = A + [(24, 67, 2), (26, 63, 1), (27, 67, 1), (28, 70, 1), (29, 69, 1), (30, 67, 1), (31, 66, .5), (31.5, 63, .5)]
    A2 = A + [(24, 70, 2), (26, 74, 2), (28, 75, 1.5), (29.5, 74, .5), (30, 72, 1), (31, 70, 1)]
    Bm = [(0, 67, .5), (.5, 69, .5), (1, 70, 1), (2, 69, .5), (2.5, 67, .5), (3, 66, 1), (4, 67, 1.5), (5.5, 70, .5), (6, 74, 2),
          (8, 75, .5), (8.5, 74, .5), (9, 72, .5), (9.5, 70, .5), (10, 69, 1), (11, 66, 1), (12, 69, 4),
          (16, 70, .5), (16.5, 72, .5), (17, 74, 1), (18, 72, .5), (18.5, 70, .5), (19, 69, 1), (20, 70, 1.5), (21.5, 74, .5), (22, 79, 2),
          (24, 79, 1), (25, 75, 1), (26, 70, 1), (27, 67, 1), (28, 63, .5), (28.5, 67, .5), (29, 70, .5), (29.5, 75, .5), (30, 79, .5), (30.5, 82, .5), (31, 86, 1)]
    A3 = A[:12] + [(16, 72, 2), (18, 75, 2), (20, 79, 2), (22, 82, 1), (23, 81, 1), (24, 81, 1), (25, 78, 1), (26, 74, 2), (28, 74, 4)]
    S.sing("shanai", A1, 112, 0, 0, glide=True); S.sing("horn", A1, 104); S.sing("tbn", A1, 92, -12)
    S.sing("tpt", A2, 104, 12, 32); S.sing("horn", A2, 108, 0, 32); S.sing("choir", A2, 92, 12, 32)
    S.sing("shanai", Bm, 122, 0, 64, glide=True)                       # el encantador, solo, deslizándose entre notas
    S.sing("shanai", A3, 104, 12, 96, glide=True); S.sing("tpt", A3, 110, 12, 96); S.sing("horn", A3, 114, 0, 96); S.sing("tbn", A3, 108, -12, 96); S.sing("choir", A3, 98, 12, 96)
    for b, (r, third) in enumerate(prog):
        sec, at = b // 8, b * 4; tri = [r + 12, r + 12 + third, r + 19]
        if sec == 2:                                                    # B: cuerdas tenidas, arpa y bajo en pizzicato
            S.chord("choir", at, tri, 4, 62); S.note("bass", at, r - 12, 1.5, 66); S.note("bass", at + 2, r - 5, 1.5, 54)
            for i, k in enumerate([0, third, 7, 12, 12 + third, 12, 7, third]): S.note("harp", at + i * .5, r + 12 + k, .6, 58)
            S.pat("kit", BONGO_H, "x..x..x.x..x.x..", .25, at, 70)
            S.roll("kit", 69, at + 3, 1, 30, 95, .0625)                 # cascabel de serpiente al final de cada compás
            continue
        figure = [0, 0, 1 if third == 4 else 2, 0, 0, 0, third, 0, 0, 0, 7, 0, 0, third, 7, 12]      # ostinato de semicorcheas
        for i, k in enumerate(figure): S.note("str", at + i * .25, r + 12 + k, .2, (98 if i % 4 == 0 else 72) * (.8 if sec == 0 else 1))
        for i in range(8): S.note("bass", at + i * .5, r - 12 if i % 2 == 0 else r, .4, 100 if i % 4 == 0 else 74)
        S.chord("trem", at, tri, 4, 55 if sec == 0 else 68)
        S.pat("orch", C_SD, "X.xxX.xxX.xxXxxx", .25, at, 78 if sec == 0 else 92); S.pat("orch", C_BD, "X.......x.......", .25, at, 118)
        S.pat("taiko", 45, "X..x..x.X..x..x.", .25, at, 112); S.pat("kit", 69, "xoxoxoxoxoxoxoxo", .25, at, 70)      # cascabel
        if b % 2 == 1: S.roll("kit", SHAKER, at + 3, 1, 35, 100, .0625)
        for hit in (0, 1.5, 3): S.note("bell", at + hit, 86 if hit else 74, .3, 96 if sec else 70)                 # martillo sobre el yunque
        for hit in (0, 1.5, 3):                                         # acentos 3+3+2
            S.note("timp", at + hit, r if r >= 38 else r + 12, .5, 108 if hit == 0 else 88)
            if sec in (1, 3): S.chord("brass", at + hit, tri, .42, 104); S.note("tuba", at + hit, r - 12, .42, 106)
        if sec == 0: S.note("tuba", at, r - 12, 3.5, 82)
    for b in (0, 8, 24): S.note("orch", b * 4, C_CYM, 4, 118)
    S.roll("timp", 38, 124, 4, 45, 120); S.roll("orch", C_SD, 126, 2, 40, 115)          # el final de B crece hasta el tutti
    for b in (7, 15, 31): S.pat("taiko", 50, "........x.x.XXXX", .25, b * 4, 112, cresc=(.6, 1.1))
    if lvl >= 2:
        for b in [x for x in range(32) if x // 8 != 2]:
            S.pat("kit", BONGO_H, "xoxxxoxxxoxxxoxx", .25, b * 4, 88); S.pat("kit", CONGA_H, "..x...x...x..x.x", .25, b * 4, 88)
    if lvl >= 3:
        for b in [x for x in range(32) if x // 8 != 2]: S.pat("taiko", 48, "xxxxXxxxxxxxXxXx", .25, b * 4, 96)
        for b in (4, 12, 28): S.note("orch", b * 4, C_CYM, 4, 108)
    S.render(f"magma_serpent_{lvl}")

# =====================================================================================================
# GRAN BESTIA DE CENIZA — lenta y aplastante. Do menor, 4/4 a 84. Pisotones de taiko y bombo.
# Tema A (trombones y trompas) · A' (más agudo, con trompetas y coro) · B (pizzicatos que rebotan como una bola) · A'' (tutti)
# =====================================================================================================
def beast(lvl):
    inst = {"bass": (43, 124, 88), "trem": (44, 98, 50), "cello": (48, 116, 78), "horn": (60, 127, 44), "tbn": (57, 127, 84), "tuba": (58, 122, 80),
            "tpt": (56, 127, 72), "choir": (52, 120, 64), "bsn": (70, 108, 60), "pizz": (12, 127, 42), "glock": (13, 118, 70), "bell": (14, 100, 64),
            "taiko": (116, 74, 64), "timp": (47, 86, 80)}
    S = Score(60 / 84 * (1 if lvl < 3 else .91), 64, inst, pads=("trem",), kit=78, orch=66)
    Cm, Ab, Fm, G, Bb = (36, 3), (32, 4), (29, 3), (31, 4), (34, 4)
    prog = [Cm, Ab, Fm, G,  Cm, Ab, Fm, G,  Cm, Bb, Ab, G,  Cm, Ab, Fm, G]
    T1 = [(0, 60, 1.5), (1.5, 55, .5), (2, 60, 1), (3, 63, 1), (4, 63, 2), (6, 60, 1), (7, 56, 1), (8, 65, 1.5), (9.5, 63, .5), (10, 60, 1), (11, 56, 1), (12, 55, 2), (14, 59, 1), (15, 62, 1)]
    T2 = [(0, 63, 1.5), (1.5, 60, .5), (2, 63, 1), (3, 67, 1), (4, 68, 2), (6, 67, 1), (7, 63, 1), (8, 65, 1.5), (9.5, 67, .5), (10, 68, 1), (11, 65, 1), (12, 67, 2), (14, 65, 1), (15, 62, 1)]
    T3 = T1[:11] + [(12, 55, 3), (15, 55, 1)]
    S.sing("tbn", T1, 114); S.sing("horn", T1, 108); S.sing("bsn", T1, 100, -12)
    S.sing("horn", T2, 114, 0, 16); S.sing("tpt", T2, 104, 12, 16); S.sing("choir", T2, 96, 12, 16); S.sing("tbn", T2, 104, -12, 16)
    S.sing("tpt", T3, 112, 12, 48); S.sing("horn", T3, 118, 0, 48); S.sing("tbn", T3, 114, -12, 48); S.sing("choir", T3, 104, 12, 48)
    for b, (r, third) in enumerate(prog):
        sec, at = b // 4, b * 4; tri = [r + 24, r + 24 + third, r + 31]
        if sec == 2:                                                    # B: la bola rebota cada vez más rápido y más bajo
            times = [0, 1.0, 1.8, 2.4, 2.85, 3.2, 3.45, 3.63, 3.76]
            keys = [24 + 12, 19 + 12, 12 + third + 12, 12 + 12, 7 + 12, third + 12, 12, 7, third]
            for i, (t, k) in enumerate(zip(times, keys)):
                S.note("pizz", at + t, r + 24 + k - 12, .4, 127 - i * 5); S.note("glock", at + t, r + 36 + k, .5, 112 - i * 5)
            S.note("bass", at, r, 1.8, 104); S.note("bass", at + 2, r + 7, 1.8, 92); S.chord("trem", at, tri, 4, 76)
            S.chord("cello", at, [r + 12, r + 19], 4, 78); S.chord("choir", at, [r + 24, r + 24 + third], 4, 66)
            S.pat("kit", WOOD_L, "x.......x.......", .25, at, 70); S.pat("kit", TRI, "....x.......x...", .25, at, 60)
            continue
        for t, d, v in ((0, 1.3, 118), (1.5, .45, 96), (2, 1.4, 112), (3.5, .45, 90)):     # el paso de la Bestia
            k = r - 12 + (7 if t == 3.5 else 0)
            S.note("tuba", at + t, k, d, v); S.note("bass", at + t, k, d, v - 6); S.note("bsn", at + t, k + 12, d, v - 14)
        S.pat("taiko", 41, "X.....x.X.......", .25, at, 127); S.pat("orch", C_BD, "X.....x.X.......", .25, at, 122)
        S.note("timp", at, r + 12 if r < 36 else r, 1, 112); S.note("timp", at + 2, r + 12 if r < 36 else r, 1, 96)
        S.note("bell", at + 3, 60 if sec != 3 else 72, 1, 88)                        # yunque en el tiempo 4
        S.pat("kit", WOOD_L, "..x...x...x.....", .25, at, 92); S.pat("kit", 75, "....x.......x...", .25, at, 84)     # chasquidos de piedra
        if b % 4 == 3:                                                  # al final de cada frase la bola rebota contra la pared
            for i, (t, k) in enumerate(zip([2, 2.6, 3.05, 3.38, 3.62, 3.8, 3.92], [19, 12, 7, third, 0, -5, -12])):
                S.note("glock", at + t, r + 48 + k, .3, 118 - i * 6); S.note("pizz", at + t, r + 36 + k, .3, 110 - i * 6)
            S.roll("timp", r + 12 if r < 36 else r, at + 2, 2, 50, 118)                  # su rodar
        S.pat("kit", CONGA_L, "..........x...x.", .25, at, 84)
        S.chord("trem", at, tri, 4, 58 if sec == 0 else 72)
        if sec >= 1:
            S.pat("cello", r + 12, "x.x.x.x.x.x.x.x.", .25, at, 86); S.pat("cello", r + 19, "..x...x...x...x.", .25, at, 74)
            S.chord("choir", at, [r + 12, r + 19], 4, 70)
        if sec == 3: S.pat("orch", C_SD, "....X..x....X.xx", .25, at, 100)
    for b in (0, 4, 12): S.note("orch", b * 4, C_CYM, 4, 120)
    S.roll("timp", 43, 46, 2, 40, 122); S.roll("orch", C_SD, 47, 1, 50, 118)
    for b in (3, 7, 15): S.pat("taiko", 48, "........x.x.XXXX", .25, b * 4, 116, cresc=(.6, 1.1))
    if lvl >= 2:
        for b in [x for x in range(16) if x // 4 != 2]:
            S.pat("kit", BONGO_H, "x.xxx.xxx.xxxxxx", .25, b * 4, 90); S.pat("kit", CONGA_H, "..x..x....x..x.x", .25, b * 4, 90)
            S.pat("taiko", 46, "....x..x....x.xx", .25, b * 4, 104)
    if lvl >= 3:
        for b in [x for x in range(16) if x // 4 != 2]: S.pat("taiko", 44, "X.xxX.xxX.xxXxXx", .25, b * 4, 112); S.pat("timp", 36, "...x..x....x.xxx", .25, b * 4, 100)
        for b in (2, 6, 14): S.note("orch", b * 4, C_CYM, 4, 106)
    S.render(f"ash_beast_{lvl}")

# =====================================================================================================
# EL TAMBORILERO — tribal, casi todo percusión. Re menor pentatónico, 12/8 a 104.
# A (ritmo y llamada de trompas con respuesta) · B (solo de tambores que se contestan) · C (el coro canta la llamada) · D (golpes al unísono)
# =====================================================================================================
def drummer(lvl):
    inst = {"bass": (43, 122, 88), "men": (53, 127, 64), "horn": (60, 127, 44), "tbn": (57, 127, 84), "tpt": (56, 118, 72), "tuba": (58, 118, 80),
            "trem": (44, 90, 50), "taiko": (116, 84, 64), "timp": (47, 90, 80), "tom": (117, 92, 64), "bell": (14, 96, 64),
            "handl": (117, 100, 6), "handr": (116, 94, 122), "glass": (92, 84, 64)}        # las dos manos, una a cada lado
    S = Score(60 / 86 * (1 if lvl < 3 else .9), 96, inst, pads=("trem", "glass"), kit=84, orch=70, wet=.6, tail=4.2)
    T, H = 1 / 3, 1 / 6
    # Re frigio con tritono (Re Mib Fa Sol Lab): la llamada baja y vuelve siempre al Re, como un lamento
    call = [(0, 50, 2 / 3), (2 / 3, 51, 4 / 3), (2, 50, 2 / 3), (8 / 3, 48, 1 / 3), (3, 50, 1)]
    resp = [(0, 56, 1), (1, 55, 2 / 3), (5 / 3, 53, 1 / 3), (2, 51, 2 / 3), (8 / 3, 50, 1 / 3), (3, 50, 1)]
    call2 = [(0, 50, 2 / 3), (2 / 3, 51, 4 / 3), (2, 53, 2 / 3), (8 / 3, 51, 1 / 3), (3, 56, 1)]
    resp2 = [(0, 57, 1), (1, 56, 2 / 3), (5 / 3, 53, 1 / 3), (2, 51, 2 / 3), (8 / 3, 48, 1 / 3), (3, 50, 1)]
    S.sing("horn", call, 112, 0, 0); S.sing("horn", resp, 108, 0, 4)
    S.sing("horn", call2, 114, 0, 16); S.sing("horn", resp2, 110, 0, 20); S.sing("tbn", call2, 104, -12, 16); S.sing("tbn", resp2, 100, -12, 20)
    slow = lambda notes: [(a * 2, k, d * 2) for a, k, d in notes]          # la llamada, al doble de lenta, para el coro
    S.sing("men", slow(call), 118, 0, 48); S.sing("tbn", slow(call), 106, -12, 48); S.sing("men", slow(resp), 118, 0, 56); S.sing("tbn", slow(resp), 106, -12, 56)
    for ch, sh, v in (("men", 0, 122), ("tbn", -12, 110), ("horn", 0, 108)):
        S.sing(ch, slow(call2), v, sh, 64); S.sing(ch, slow(resp2), v, sh, 72)
    roots = {12: 38, 13: 38, 14: 39, 15: 39, 16: 38, 17: 38, 18: 44, 19: 45}        # Re · Mib · Re · Lab-La
    for b in range(24):
        at = b * 4; sec = "A" if b < 8 else "B" if b < 12 else "C" if b < 20 else "D"
        r = roots.get(b, 38)
        if sec != "D": S.chord("glass", at, [74, 75], 4, 44 if sec != "B" else 58)       # disonancia fría y aguda del sculk
        if sec != "D":
            S.pat("kit", SHAKER, "x.....o.....", T, at, 44); S.note("bass", at, r - 12, 4, 78 if sec != "C" else 96)
            S.chord("trem", at, [r + 12, r + 13, r + 18], 4, 44 if sec != "C" else 60)        # segunda menor y tritono: inquietud
        if sec in "AC":
            S.pat("taiko", 45, "X.....x..x..", T, at, 124); S.pat("orch", C_BD, "Xx....Xx....", T, at, 118)     # latido doble
            S.pat("kit", WOOD_L, "x...x...x...", T, at, 70)                                      # huesos: 3 contra 4
            S.pat("kit", CONGA_L, "..xo.x..xo.x", T, at, 92); S.pat("tom", 38, "o....o.o...o", T, at, 96)
            if sec == "C" or b >= 4:
                S.pat("kit", CONGA_M, "x.ox.o.xo..o", T, at, 84); S.pat("tom", 43, "...x.....x..", T, at, 92)
            if sec == "A" and b % 4 >= 2:                                 # los tambores contestan a la llamada
                S.pat("handl", 50, "x.x..x......", T, at, 116); S.pat("handr", 45, "......x.xx.x", T, at, 116)     # una mano pregunta, la otra contesta
            if sec == "C":
                S.pat("timp", r, "X.....x..x..", T, at, 110); S.pat("taiko", 50, "..x..x.....x", T, at, 104)
                S.note("tuba", at, r - 12, 4, 96)
            else: S.note("timp", at, 38, 1, 100)
    # B: solo de tambores que se contestan unos a otros
    S.pat("kit", CONGA_L, "XxxXxxXxXxXx", H, 32, 104); S.pat("tom", 40, ".x..x..x.x.x", H, 32, 96)
    S.pat("kit", CONGA_M, "x.xx.X", T, 34, 100)
    S.pat("handl", 52, "X.xX.x......X.xX.x......", H, 32, 118); S.pat("handr", 43, "......X.xX.x......X.xXxx", H, 32, 118)
    S.pat("handl", 48, "Xx....Xx....", H, 40, 118); S.pat("handr", 41, "...Xx....XxX", H, 40, 118); S.pat("handl", 52, "XxX...XxX...", H, 42, 118); S.pat("handr", 45, "...XxX...XxX", H, 42, 118)
    S.pat("tom", 45, "XxxXxxXxXxXx", H, 36, 100); S.pat("kit", CONGA_L, "x..x..x.x.x.", H, 36, 100)
    S.pat("taiko", 45, "X..X.X", T, 38, 124); S.pat("tom", 43, ".x..x.", T, 38, 108)
    S.pat("tom", 47, "XxxXxx", H, 40, 104); S.pat("kit", CONGA_L, "XxxXxx", H, 41, 104); S.pat("tom", 40, "XxxXxx", H, 42, 104); S.pat("taiko", 43, "X.xX.x", H, 43, 122)
    for ch, key in (("kit", CONGA_L), ("tom", 38), ("tom", 45), ("taiko", 43)): S.pat(ch, key, "x" * 24, H, 44, 118, cresc=(.3, 1.1))
    S.note("orch", 48, C_CYM, 4, 100)
    for at in (0, 16, 32, 48, 64, 80): S.note("bell", at, 50, 4, 104); S.note("bell", at, 38, 4, 96)      # campana de difuntos
    # D: todos los tambores al unísono, cada compás más fuerte
    for i, b in enumerate(range(20, 24)):
        at, v = b * 4, .55 + i * .16
        patt = "X..X..X..X.." if i < 3 else "X..X..X.XXXX"
        for ch, key, vel in (("taiko", 43, 127), ("orch", C_BD, 122), ("timp", 38, 118), ("tom", 41, 112), ("kit", CONGA_L, 104), ("tom", 36, 100)):
            S.pat(ch, key, patt, T, at, vel * v)
        S.note("tuba", at, 26, 4, 70 + i * 14); S.note("bass", at, 26, 4, 70 + i * 14); S.chord("men", at, [38, 39, 44], 4, 70 + i * 14)
        S.roll("timp", 38, at, 4, 30 + i * 12, 50 + i * 16, T / 2)
    if lvl >= 2:
        for b in [x for x in range(24) if x < 8 or 12 <= x < 20]:
            S.pat("tom", 45, "x.xoxox.xoxox.xoxox.xoxo", H, b * 4, 88); S.pat("kit", CONGA_L, "..x...x.x...x.x...x.x.x.", H, b * 4, 88)
            S.pat("taiko", 50, "x..x.x..x.xx", T, b * 4, 106)
    if lvl >= 3:
        for b in [x for x in range(24) if x < 8 or 12 <= x < 20]:
            S.pat("taiko", 43, "X.xxX.xxX.xxX.xxX.xxXxXx", H, b * 4, 118); S.pat("tom", 40, "o.xo.xo.xo.xo.xo.xo.xoxx", H, b * 4, 92)
        for b in (3, 7, 15, 19): S.pat("tom", 45, "x.x.xxx.x.xxXxXxXxXXXXXX", H, b * 4, 116, cresc=(.6, 1.1))
    S.echo(("horn", "handl", "handr"), 1.0, (.5, .26, .12))             # todo vuelve, más flojo, desde el fondo del santuario
    S.render(f"echo_drummer_{lvl}")

PIECES = {"serpent": serpent, "beast": beast, "drummer": drummer}
for name, fn in PIECES.items():
    if len(sys.argv) > 3 and sys.argv[3] != name: continue
    for lvl in (1, 2, 3): fn(lvl)
