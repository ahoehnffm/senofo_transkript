"""Lokale Statistik (SQLite). Nur Kennzahlen, nie Texte oder Audio. Basis für späteren Sync."""
import sqlite3, time, uuid, socket, threading
from datetime import datetime, timedelta
from .config import CONF_DIR

DB = CONF_DIR / "stats.db"
_lock = threading.Lock()

def _con(path=None):
    p = path or DB
    p.parent.mkdir(parents=True, exist_ok=True)
    c = sqlite3.connect(p)
    c.execute("""CREATE TABLE IF NOT EXISTS events(
        id TEXT PRIMARY KEY, ts INTEGER NOT NULL, words INTEGER NOT NULL, seconds REAL NOT NULL,
        asr TEXT, polish TEXT, tone TEXT, mode TEXT, device TEXT, synced INTEGER NOT NULL DEFAULT 0, uid TEXT)""")
    cols = [r[1] for r in c.execute("PRAGMA table_info(events)")]
    if "uid" not in cols:
        c.execute("ALTER TABLE events ADD COLUMN uid TEXT")
    c.execute("CREATE INDEX IF NOT EXISTS ev_ts ON events(ts)")
    return c

def count_words(text):
    return len(text.split())

def record(words, seconds, asr, polish, tone, mode="ai", path=None, ts=None, uid=None):
    with _lock:
        c = _con(path)
        c.execute("INSERT INTO events(id,ts,words,seconds,asr,polish,tone,mode,device,uid) VALUES(?,?,?,?,?,?,?,?,?,?)",
                  (str(uuid.uuid4()), int(ts or time.time()), words, seconds, asr, polish, tone, mode, socket.gethostname(), uid))
        c.commit(); c.close()

def _start_of(period, now):
    d = now.replace(hour=0, minute=0, second=0, microsecond=0)
    if period == "week":
        d -= timedelta(days=d.weekday())
    elif period == "month":
        d = d.replace(day=1)
    return int(d.timestamp())

def _f(uid):
    return ("uid=?", (uid,)) if uid else ("uid IS NULL", ())

def totals(path=None, now=None, uid=None):
    """Wörter/Diktate/Minuten für heute, diese Woche (ab Mo), diesen Monat, gesamt."""
    now = now or datetime.now(); out = {}
    with _lock:
        c = _con(path); w, wa = _f(uid)
        for k in ("day", "week", "month"):
            r = c.execute(f"SELECT COALESCE(SUM(words),0),COUNT(*),COALESCE(SUM(seconds),0) FROM events WHERE {w} AND ts>=?", (*wa, _start_of(k, now))).fetchone()
            out[k] = {"words": r[0], "count": r[1], "minutes": round(r[2] / 60, 1)}
        r = c.execute(f"SELECT COALESCE(SUM(words),0),COUNT(*),COALESCE(SUM(seconds),0) FROM events WHERE {w}", wa).fetchone()
        out["all"] = {"words": r[0], "count": r[1], "minutes": round(r[2] / 60, 1)}
        c.close()
    return out

def series(period="day", n=14, path=None, now=None, uid=None):
    """Liste [(Label, Wörter)] der letzten n Tage/Wochen/Monate, älteste zuerst."""
    now = now or datetime.now(); buckets = []
    d = now.replace(hour=0, minute=0, second=0, microsecond=0)
    for i in range(n - 1, -1, -1):
        if period == "day":
            s = d - timedelta(days=i); e = s + timedelta(days=1); lab = s.strftime("%d.%m.")
        elif period == "week":
            s0 = d - timedelta(days=d.weekday()); s = s0 - timedelta(weeks=i); e = s + timedelta(weeks=1); lab = "KW" + s.strftime("%V")
        else:
            y, m = d.year, d.month - i
            while m <= 0: m += 12; y -= 1
            s = d.replace(year=y, month=m, day=1)
            e = s.replace(year=s.year + (s.month == 12), month=1 if s.month == 12 else s.month + 1); lab = s.strftime("%m/%y")
        buckets.append((lab, int(s.timestamp()), int(e.timestamp())))
    with _lock:
        c = _con(path); w, wa = _f(uid)
        res = [(lab, c.execute(f"SELECT COALESCE(SUM(words),0) FROM events WHERE {w} AND ts>=? AND ts<?", (*wa, a, b)).fetchone()[0]) for lab, a, b in buckets]
        c.close()
    return res

def unsynced(path=None, limit=500, uid=None):
    with _lock:
        c = _con(path)
        rows = c.execute("SELECT id,ts,words,seconds,asr,polish,tone,mode,device FROM events WHERE synced=0 AND uid=? ORDER BY ts LIMIT ?", (uid, limit)).fetchall()
        c.close()
    return rows

def mark_synced(ids, path=None):
    with _lock:
        c = _con(path)
        c.executemany("UPDATE events SET synced=1 WHERE id=?", [(i,) for i in ids]); c.commit(); c.close()

def claim_anonymous(uid, path=None):
    """Beim ersten Login: bisher anonym gezählte Diktate gehören jetzt diesem Konto."""
    with _lock:
        c = _con(path); c.execute("UPDATE events SET uid=?, synced=0 WHERE uid IS NULL", (uid,)); c.commit(); c.close()

def import_remote(rows, uid, path=None):
    """Geräteübergreifend: Zeilen aus der Cloud lokal ablegen (ignoriert bekannte IDs)."""
    with _lock:
        c = _con(path)
        c.executemany("INSERT OR IGNORE INTO events(id,ts,words,seconds,asr,polish,tone,mode,device,synced,uid) VALUES(?,?,?,?,?,?,?,?,?,1,?)",
                      [(r["id"], r["ts"], r["words"], r["seconds"], r.get("asr"), r.get("polish"), r.get("tone"), r.get("mode"), r.get("device"), uid) for r in rows])
        c.commit(); c.close()
