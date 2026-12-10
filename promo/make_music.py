# -*- coding: utf-8 -*-
"""Synthesize a soft ambient pad bed for the FlowRead promo (32s, 44.1k stereo)."""
import math
import struct
import wave

SR = 44100
DUR = 32.0
N = int(SR * DUR)

CHORDS = [
    (220.00, 261.63, 329.63),   # Am
    (174.61, 220.00, 261.63),   # F
    (261.63, 329.63, 392.00),   # C
    (196.00, 246.94, 293.66),   # G
]
BAR = 4.0

# precompute chord schedule
sched = []
t = 0.0
while t < DUR:
    ch = CHORDS[int(t // BAR) % 4]
    sched.append((t, ch))
    t += BAR


def env(x, a, r, length):
    """attack/release envelope at local time x"""
    if x < 0 or x > length:
        return 0.0
    at = min(1.0, x / a) if a > 0 else 1.0
    rt = min(1.0, (length - x) / r) if r > 0 else 1.0
    return at * rt


def pad_sample(f, x, phase):
    # two slightly detuned voices + gentle harmonics, slow vibrato
    vib = 1.0 + 0.0022 * math.sin(2 * math.pi * 0.17 * x + phase)
    s = 0.0
    s += math.sin(2 * math.pi * f * 0.9985 * vib * x + phase)
    s += math.sin(2 * math.pi * f * 1.0015 * vib * x + phase * 1.7)
    s += 0.42 * math.sin(2 * math.pi * 2 * f * x + phase * 0.5)
    s += 0.14 * math.sin(2 * math.pi * 3 * f * x + phase * 2.1)
    return s / 2.56


L = [0.0] * N
R = [0.0] * N

for ci, (start, ch) in enumerate(sched):
    length = min(BAR + 1.6, DUR - start)
    i0 = int(start * SR)
    i1 = min(N, int((start + length) * SR))
    for idx in range(i0, i1):
        x = idx / SR - start
        e = env(x, 0.9, 1.5, length)
        if e <= 0:
            continue
        l = 0.0
        r = 0.0
        for k, f in enumerate(ch):
            ph = k * 1.3 + ci * 0.7
            s = pad_sample(f, x, ph)
            pan = 0.5 + 0.22 * math.sin(k * 1.9 + ci)
            l += s * (1 - pan * 0.35)
            r += s * (0.65 + pan * 0.35)
        # sub root
        sub = 0.30 * math.sin(2 * math.pi * (ch[0] / 2) * x)
        l += sub
        r += sub
        # sparkle: high fifth fading quickly
        sp_f = ch[1] * 4
        se = math.exp(-x * 1.6) * (1 - math.exp(-x * 9))
        sp = 0.045 * se * math.sin(2 * math.pi * sp_f * x)
        l += sp * 0.8
        r += sp
        g = 0.30 * e
        L[idx] += l * g
        R[idx] += r * g

# global fades
for i in range(N):
    t = i / SR
    fade = 1.0
    if t < 1.2:
        fade = t / 1.2
    if t > DUR - 2.4:
        fade = min(fade, max(0.0, (DUR - t) / 2.4))
    L[i] *= fade
    R[i] *= fade

peak = max(max(abs(v) for v in L), max(abs(v) for v in R))
scale = (0.30 / peak) if peak > 0 else 0.0
with wave.open("promo/vo/music.wav", "wb") as w:
    w.setnchannels(2)
    w.setsampwidth(2)
    w.setframerate(SR)
    frames = bytearray()
    for i in range(N):
        frames += struct.pack("<hh", int(L[i] * scale * 32767), int(R[i] * scale * 32767))
    w.writeframes(bytes(frames))
print("music.wav written", DUR, "s peak", round(peak, 3))
