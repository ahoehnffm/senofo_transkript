"""Wörterbuch-Sync (Supabase-Tabelle senofo_dict). Ein Eintrag = ein Wort. Last-write-wins über updated_at, Löschung per Tombstone.
Lokal: cfg.dictionary (Liste) und cfg.dict_meta (Wort -> {t: ms, deleted, dirty})."""
import threading, time
from datetime import datetime, timezone

LOCK = threading.RLock()
_last = 0.0

def due(cfg):
    return (time.time() - _last > 60 or cfg.dict_uid != cfg.account_uid
            or any(m.get("dirty") for m in cfg.dict_meta.values()))

def _now(): return int(time.time() * 1000)
def _iso(ms): return datetime.fromtimestamp(ms / 1000, timezone.utc).isoformat(timespec="milliseconds")
def _ms(s): return int(datetime.fromisoformat(s.replace("Z", "+00:00")).timestamp() * 1000)

def apply_edit(cfg, new_words):
    """Neue Wortliste (Einstellungsdialog) übernehmen; Änderungen für den Sync vormerken."""
    with LOCK:
        new = list(dict.fromkeys(w.strip()[:100] for w in new_words if w.strip()))
        old = set(cfg.dictionary); t = _now()
        for w in set(new) - old: cfg.dict_meta[w] = {"t": t, "deleted": False, "dirty": True}
        for w in old - set(new): cfg.dict_meta[w] = {"t": t, "deleted": True, "dirty": True}
        cfg.dictionary = new

def _prepare(cfg):
    if cfg.dict_uid != cfg.account_uid:
        cfg.dict_meta = {}; cfg.dict_uid = cfg.account_uid
    for w in cfg.dictionary:
        if w not in cfg.dict_meta: cfg.dict_meta[w] = {"t": 0, "deleted": False, "dirty": True}

def merge(cfg, rows):
    changed = False
    for r in rows:
        w, t = r["word"], _ms(r["updated_at"]); m = cfg.dict_meta.get(w)
        if m and m["t"] >= t: continue
        if r["deleted"]:
            if w in cfg.dictionary: cfg.dictionary.remove(w); changed = True
        elif w not in cfg.dictionary:
            cfg.dictionary.append(w); changed = True
        cfg.dict_meta[w] = {"t": t, "deleted": bool(r["deleted"]), "dirty": False}
    return changed

def sync(cloud):
    """Pull, einmischen, dirty hochladen. True, wenn die lokale Liste geändert wurde."""
    global _last
    cfg = cloud.cfg
    cloud._ensure()
    with LOCK: _prepare(cfg)
    rows = cloud._req("GET", "/rest/v1/senofo_dict?select=word,deleted,updated_at&limit=5000", headers=cloud._h()).json()
    with LOCK:
        changed = merge(cfg, rows)
        push = [{"word": w, "deleted": m["deleted"], "updated_at": _iso(m["t"])} for w, m in cfg.dict_meta.items() if m.get("dirty")]
        sent = {p["word"]: cfg.dict_meta[p["word"]]["t"] for p in push}
    if push:
        h = cloud._h(); h["Prefer"] = "resolution=merge-duplicates,return=minimal"
        cloud._req("POST", "/rest/v1/senofo_dict?on_conflict=user_id,word", headers=h, json=push)
    with LOCK:
        for w, t in sent.items():
            m = cfg.dict_meta.get(w)
            if m and m["t"] == t: m["dirty"] = False
        cfg.save()
    _last = time.time()
    return changed
