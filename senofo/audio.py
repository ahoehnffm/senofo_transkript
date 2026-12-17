"""Aufnahme (16 kHz mono) mit Pegel (F3) und Stilleprüfung (F29)."""
import threading
import numpy as np
import sounddevice as sd
from .providers import SAMPLE_RATE

SILENCE_RMS = 0.003

def list_mics():
    try:
        return [d["name"] for d in sd.query_devices() if d["max_input_channels"] > 0]
    except Exception:
        return []

class Recorder:
    def __init__(self, device="", on_level=None):
        self.device = device or None
        self.on_level = on_level
        self._chunks = []; self._stream = None; self._lock = threading.Lock()

    def start(self):
        self._chunks = []
        self._stream = sd.InputStream(samplerate=SAMPLE_RATE, channels=1, dtype="float32",
                                      device=self.device, callback=self._cb, blocksize=800)
        self._stream.start()

    def _cb(self, data, frames, t, status):
        x = data[:, 0].copy()
        with self._lock:
            self._chunks.append(x)
        if self.on_level:
            self.on_level(float(np.sqrt(np.mean(x * x))))

    def stop(self):
        if self._stream:
            self._stream.stop(); self._stream.close(); self._stream = None
        with self._lock:
            a = np.concatenate(self._chunks) if self._chunks else np.zeros(0, "float32")
        return a

def is_silent(a):
    return len(a) < SAMPLE_RATE * 0.3 or float(np.sqrt(np.mean(a * a))) < SILENCE_RMS
