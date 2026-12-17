"""Synthesises Road Rage's sound effects from scratch (no samples, nothing to licence).

Usage: python3 tools/sounds/make_sounds.py res/raw
Writes small 22.05 kHz mono 16-bit WAV files.
"""
import sys, wave
import numpy as np

RATE = 22050


def t(sec):
    return np.arange(int(RATE * sec)) / RATE


def env(n, attack=0.005, decay=0.25):
    x = np.arange(n) / RATE
    a = np.clip(x / attack, 0, 1)
    return a * np.exp(-x / decay)


def bell(freq, sec, decay=0.25, bright=0.35):
    x = t(sec)
    tone = np.sin(2 * np.pi * freq * x) + bright * np.sin(2 * np.pi * freq * 2.0 * x) + 0.12 * np.sin(2 * np.pi * freq * 3.01 * x)
    return tone * env(len(x), decay=decay)


def note(name):
    names = {'C': -9, 'D': -7, 'E': -5, 'F': -4, 'G': -2, 'A': 0, 'B': 2}
    semis = names[name[0]] + (int(name[-1]) - 4) * 12
    return 440.0 * 2 ** (semis / 12)


def seq(parts, total):
    out = np.zeros(int(RATE * total))
    for start, sig in parts:
        i = int(RATE * start)
        j = min(len(out), i + len(sig))
        out[i:j] += sig[:j - i]
    return out


def sparkle(sec, seed=1):
    rng = np.random.default_rng(seed)
    out = np.zeros(int(RATE * sec))
    for k in range(14):
        f = rng.uniform(2500, 5200)
        s = rng.uniform(0, sec * 0.7)
        sig = np.sin(2 * np.pi * f * t(0.12)) * env(int(RATE * 0.12), 0.002, 0.03) * 0.25
        i = int(RATE * s)
        out[i:i + len(sig)] += sig[:len(out) - i]
    return out


def sweep(f0, f1, sec, decay=0.1, shape='sine'):
    x = t(sec)
    f = f0 * (f1 / f0) ** (x / sec)
    ph = 2 * np.pi * np.cumsum(f) / RATE
    s = np.sin(ph) if shape == 'sine' else np.tanh(3 * np.sin(ph)) * 0.6
    return s * env(len(x), 0.004, decay)


def mix(*sigs):
    n = max(len(s) for s in sigs)
    out = np.zeros(n)
    for s in sigs:
        out[:len(s)] += s
    return out


def write(path, sig, gain=0.8):
    sig = sig / max(1e-9, np.max(np.abs(sig))) * gain
    # A short fade at the end so nothing clicks.
    n = min(len(sig), 220)
    sig[-n:] *= np.linspace(1, 0, n)
    data = (sig * 32767).astype('<i2').tobytes()
    with wave.open(path, 'wb') as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(data)


def main(out):
    write(f'{out}/sfx_catch.wav', mix(seq([(0, bell(note('E6'), 0.5, 0.18)), (0.08, bell(note('B6'), 0.6, 0.25))], 0.7), sparkle(0.6, 3)), 0.75)
    write(f'{out}/sfx_golden.wav', mix(seq([(i * 0.07, bell(note(n), 0.7, 0.3)) for i, n in enumerate(['C6', 'E6', 'G6', 'C7', 'E7'])], 1.1), 1.5 * sparkle(1.0, 7)), 0.8)
    write(f'{out}/sfx_badge.wav', seq([(0, bell(note('G5'), 0.4, 0.15)), (0.12, bell(note('C6'), 0.4, 0.15)),
                                       (0.24, bell(note('E6'), 0.4, 0.15)), (0.36, mix(bell(note('G6'), 0.9, 0.4), 0.6 * bell(note('C6'), 0.9, 0.4)))], 1.2), 0.75)
    write(f'{out}/sfx_miss.wav', sweep(520, 260, 0.14, 0.05), 0.45)
    write(f'{out}/sfx_wrong.wav', seq([(0, sweep(note('A4'), note('A4'), 0.14, 0.06, 'soft')), (0.14, sweep(note('F4'), note('E4'), 0.22, 0.09, 'soft'))], 0.38), 0.45)
    write(f'{out}/sfx_tick.wav', bell(1320, 0.09, 0.02, 0.1), 0.5)
    write(f'{out}/sfx_timeup.wav', seq([(0, bell(note('G5'), 0.3, 0.12)), (0.14, bell(note('E5'), 0.3, 0.12)), (0.28, bell(note('C5'), 0.6, 0.25))], 0.85), 0.6)
    write(f'{out}/sfx_tap.wav', bell(880, 0.07, 0.02, 0.2), 0.4)
    write(f'{out}/sfx_newtarget.wav', sweep(600, 1400, 0.18, 0.08), 0.35)


if __name__ == '__main__':
    main(sys.argv[1] if len(sys.argv) > 1 else 'res/raw')
