"""Tonfall-Sync (Supabase-Tabelle senofo_tones). Last-write-wins über updated_at, Löschung per Tombstone.
Lokal: cfg.tones (Name -> Prompt) und cfg.tones_meta (Name -> {t: ms, deleted, dirty}).
Mitgelieferte Tonfälle: Zeile = Override; deleted=true = zurück auf Standard."""
import threading, time
from datetime import datetime, timezone
from . import config as C

LOCK = threading.RLock()

_last = 0.0

def due(cfg):
    """Pull höchstens alle 60 s, außer es liegen lokale Änderungen vor oder die erste Anmeldung steht aus."""
    return (time.time() - _last > 60 or cfg.tones_uid != cfg.account_uid
            or any(m.get("dirty") for m in cfg.tones_meta.values()))

def _now(): return int(time.time() * 1000)

def _iso(ms): return datetime.fromtimestamp(ms / 1000, timezone.utc).isoformat(timespec="milliseconds")

def _ms(s): return int(datetime.fromisoformat(s.replace("Z", "+00:00")).timestamp() * 1000)

def apply_edit(cfg, orig, work):
    """Wendet die Änderung orig -> work (Einstellungsdialog) auf cfg.tones an und markiert sie für den Sync."""
    with LOCK:
        t = _now(); meta = cfg.tones_meta
        for n in set(orig) | set(work):
            a, b = orig.get(n), work.get(n)
            if a == b: continue
            if b is None:                      # gelöscht
                cfg.tones.pop(n, None); meta[n] = {"t": t, "deleted": True, "dirty": True}
            else:
                cfg.tones[n] = b
                if n in C.DEFAULT_TONES and b == C.DEFAULT_TONES[n]:
                    meta[n] = {"t": t, "deleted": True, "dirty": True}   # Zurücksetzen
                else:
                    meta[n] = {"t": t, "deleted": False, "dirty": True}
        for n, d in C.DEFAULT_TONES.items():
            cfg.tones.setdefault(n, d)
        if cfg.tone not in cfg.tones: cfg.tone = "neutral"

def _prepare(cfg):
    """Erste Anmeldung bzw. Kontowechsel: vorhandene eigene Tonfälle zum Hochladen vormerken (t=0, Remote gewinnt bei Konflikt)."""
    if cfg.tones_uid != cfg.account_uid:
        cfg.tones_meta = {}; cfg.tones_uid = cfg.account_uid
    for n, p in cfg.tones.items():
        if n not in cfg.tones_meta and (n not in C.DEFAULT_TONES or p != C.DEFAULT_TONES[n]):
            cfg.tones_meta[n] = {"t": 0, "deleted": False, "dirty": True}

def merge(cfg, rows):
    """Remote-Zeilen einmischen. Gibt True zurück, wenn sich lokal etwas geändert hat."""
    changed = False
    for r in rows:
        n, t = r["name"], _ms(r["updated_at"]); m = cfg.tones_meta.get(n)
        if m and m["t"] >= t: continue         # lokal neuer (oder gleich) -> bleibt, ggf. hochladen
        if r["deleted"]:
            if n in C.DEFAULT_TONES: new = C.DEFAULT_TONES[n]
            else: new = None
        else:
            new = r["prompt"]
        if new is None:
            changed |= cfg.tones.pop(n, None) is not None
        else:
            changed |= cfg.tones.get(n) != new; cfg.tones[n] = new
        cfg.tones_meta[n] = {"t": t, "deleted": bool(r["deleted"]), "dirty": False}
    if cfg.tone not in cfg.tones: cfg.tone = "neutral"; changed = True
    return changed

def sync(cloud):
    """Pull, einmischen, dirty hochladen. Gibt True zurück, wenn lokale Tonfälle geändert wurden."""
    global _last
    cfg = cloud.cfg
    cloud._ensure()
    with LOCK: _prepare(cfg)
    rows = cloud._req("GET", "/rest/v1/senofo_tones?select=name,prompt,deleted,updated_at", headers=cloud._h()).json()
    with LOCK:
        changed = merge(cfg, rows)
        push = [{"name": n, "prompt": "" if m["deleted"] else cfg.tones.get(n, ""), "deleted": m["deleted"], "updated_at": _iso(m["t"])}
                for n, m in cfg.tones_meta.items() if m.get("dirty")]
        sent = {p["name"]: cfg.tones_meta[p["name"]]["t"] for p in push}
    if push:
        h = cloud._h(); h["Prefer"] = "resolution=merge-duplicates,return=minimal"
        cloud._req("POST", "/rest/v1/senofo_tones?on_conflict=user_id,name", headers=h, json=push)
    with LOCK:
        for n, t in sent.items():
            m = cfg.tones_meta.get(n)
            if m and m["t"] == t: m["dirty"] = False
        cfg.save()
    _last = time.time()
    return changed
