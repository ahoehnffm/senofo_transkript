"""Globale Hotkeys (X11) via pynput; Halten (Push-to-talk) und Umschalten."""
from pynput import keyboard

_ALIASES = {"ctrl": "ctrl", "control": "ctrl", "alt": "alt", "shift": "shift",
            "super": "cmd", "cmd": "cmd", "win": "cmd"}

def parse(combo: str):
    """'<ctrl>+<alt>+space' -> frozenset aus Namen (normalisiert)."""
    parts = []
    for p in combo.lower().replace(" ", "").split("+"):
        p = p.strip("<>")
        if p:
            parts.append(_ALIASES.get(p, p))
    return frozenset(parts)

def key_name(k):
    if isinstance(k, keyboard.Key):
        n = k.name
        for base in ("ctrl", "alt", "shift", "cmd"):
            if n.startswith(base):
                return base
        if n == "alt_gr":
            return "alt"
        return n
    c = getattr(k, "char", None)
    if c:
        return c.lower()
    vk = getattr(k, "vk", None)
    return f"vk{vk}" if vk else ""

class HotkeyManager:
    """bindings: {name: (combo, mode)}; callbacks: on_press(name) / on_release(name)."""
    def __init__(self, on_press, on_release):
        self.on_press, self.on_release = on_press, on_release
        self.bindings = {}
        self.down = set(); self.active = set()
        self.listener = None

    def set_bindings(self, bindings):
        self.bindings = {n: parse(c) for n, c in bindings.items()}

    def start(self):
        self.listener = keyboard.Listener(on_press=self._p, on_release=self._r)
        self.listener.daemon = True; self.listener.start()

    def stop(self):
        if self.listener:
            self.listener.stop()

    def _p(self, k):
        self.down.add(key_name(k))
        for n, combo in self.bindings.items():
            if n not in self.active and combo and combo <= self.down:
                self.active.add(n); self.on_press(n)

    def _r(self, k):
        self.down.discard(key_name(k))
        for n in list(self.active):
            if not self.bindings[n] <= self.down:
                self.active.discard(n); self.on_release(n)
