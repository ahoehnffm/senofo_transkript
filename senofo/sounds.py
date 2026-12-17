"""Optionale Töne (F30). Werden VOR dem Start / NACH dem Stopp der Aufnahme gespielt."""
import numpy as np
import sounddevice as sd

def _tone(freqs, dur=0.09, vol=0.2, sr=44100):
    out = []
    for f in freqs:
        t = np.arange(int(sr * dur)) / sr
        out.append((np.sin(2 * np.pi * f * t) * np.hanning(len(t)) * vol).astype("float32"))
    return np.concatenate(out), sr

KINDS = {"start": [660, 880], "end": [880, 660], "error": [300, 220]}

def play(kind, enabled=True, blocking=True):
    if not enabled:
        return
    try:
        a, sr = _tone(KINDS[kind])
        sd.play(a, sr)
        if blocking:
            sd.wait()
    except Exception:
        pass
