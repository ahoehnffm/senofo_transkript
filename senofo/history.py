"""Lokaler Verlauf (F12). Nur lokal, begrenzt, abschaltbar durch Löschen der Datei."""
import json, time
from .config import CONF_DIR
FILE = CONF_DIR / "history.json"
MAX = 50

def load():
    try:
        return json.loads(FILE.read_text("utf-8"))
    except Exception:
        return []

def add(raw, final, tone):
    h = load()
    h.insert(0, {"t": time.strftime("%d.%m. %H:%M"), "raw": raw, "final": final, "tone": tone})
    FILE.parent.mkdir(parents=True, exist_ok=True)
    FILE.write_text(json.dumps(h[:MAX], ensure_ascii=False), "utf-8")
    FILE.chmod(0o600)

def clear():
    FILE.unlink(missing_ok=True)
