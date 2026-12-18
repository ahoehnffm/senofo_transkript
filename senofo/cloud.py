"""Konto (Supabase Auth, E-Mail/Passwort) und Statistik-Sync. Nur Zähler, keine Inhalte.
Passwort wird nie gespeichert; nur das Refresh-Token (Schlüsselbund bzw. 0600-Datei)."""
import time, json
from datetime import datetime, timezone
import httpx
from . import config as C, stats, tonesync, dictsync

class CloudError(Exception):
    pass

def _msg(r):
    try:
        j = r.json(); m = j.get("msg") or j.get("error_description") or j.get("message") or j.get("error") or r.text
    except Exception:
        m = r.text
    low = str(m).lower()
    if "invalid login" in low: return "E-Mail oder Passwort falsch."
    if "not confirmed" in low: return "E-Mail noch nicht bestätigt – bitte Link in der Mail klicken."
    if "already" in low and "regist" in low: return "Diese E-Mail ist schon registriert."
    if "password" in low and "6" in low: return "Passwort zu kurz (mind. 6 Zeichen)."
    return str(m)[:160]

class Cloud:
    def __init__(self, cfg):
        self.cfg = cfg; self.token = None; self.exp = 0; self.on_tones_changed = None

    @property
    def base(self): return self.cfg.supabase_url.rstrip("/")
    def _h(self, auth=True):
        h = {"apikey": self.cfg.supabase_key, "Content-Type": "application/json"}
        if auth and self.token: h["Authorization"] = f"Bearer {self.token}"
        return h

    def _req(self, method, path, **kw):
        try:
            r = httpx.request(method, self.base + path, timeout=30, **kw)
        except httpx.HTTPError as e:
            raise CloudError(f"Kein Netz ({e.__class__.__name__})") from e
        if r.status_code >= 400:
            raise CloudError(_msg(r))
        return r

    def _session(self, j):
        self.token = j["access_token"]; self.exp = time.time() + j.get("expires_in", 3600) - 60
        C.set_key("supabase_refresh", j["refresh_token"])
        self.cfg.account_uid = j["user"]["id"]; self.cfg.account_email = j["user"].get("email", self.cfg.account_email)
        self.cfg.save()

    def sign_up(self, email, pw):
        r = self._req("POST", "/auth/v1/signup", headers=self._h(False), json={"email": email, "password": pw}).json()
        if r.get("access_token"):
            self._session(r); return "angemeldet"
        return "bestätigen"      # E-Mail-Bestätigung nötig

    def sign_in(self, email, pw):
        j = self._req("POST", "/auth/v1/token?grant_type=password", headers=self._h(False), json={"email": email, "password": pw}).json()
        self._session(j)
        stats.claim_anonymous(self.cfg.account_uid)

    def reset_password(self, email):
        self._req("POST", "/auth/v1/recover", headers=self._h(False), json={"email": email})

    def sign_out(self):
        try:
            if self.token: self._req("POST", "/auth/v1/logout", headers=self._h())
        except CloudError:
            pass
        C.delete_key("supabase_refresh"); self.token = None
        self.cfg.account_uid = ""; self.cfg.account_email = ""; self.cfg.save()

    def logged_in(self): return bool(self.cfg.account_uid)

    def _ensure(self):
        if self.token and time.time() < self.exp: return
        rt = C.get_key("supabase_refresh")
        if not rt: raise CloudError("Nicht angemeldet.")
        j = self._req("POST", "/auth/v1/token?grant_type=refresh_token", headers=self._h(False), json={"refresh_token": rt}).json()
        self._session(j)

    def sync_tones(self):
        """Tonfälle abgleichen; True, wenn lokal etwas geändert wurde."""
        return tonesync.sync(self)

    def sync(self, path=None):
        """Hochladen (ausstehende) und Herunterladen (andere Geräte). Gibt (hoch, runter) zurück."""
        self._ensure(); uid = self.cfg.account_uid; up = 0
        try:
            if tonesync.due(self.cfg) and self.sync_tones() and self.on_tones_changed: self.on_tones_changed()
        except CloudError:
            pass      # offline o. Ä.: Tonfälle bleiben lokal "dirty" und gehen beim nächsten Sync hoch
        try:
            if dictsync.due(self.cfg) and dictsync.sync(self) and self.on_tones_changed: self.on_tones_changed()
        except CloudError:
            pass
        while True:
            rows = stats.unsynced(path, 200, uid)
            if not rows: break
            body = [{"id": i, "ts": datetime.fromtimestamp(ts, timezone.utc).isoformat(), "words": w, "seconds": s,
                     "asr": a, "polish": p, "tone": t, "mode": m, "device": d} for i, ts, w, s, a, p, t, m, d in rows]
            h = self._h(); h["Prefer"] = "resolution=ignore-duplicates,return=minimal"
            self._req("POST", "/rest/v1/senofo_usage_events?on_conflict=id", headers=h, json=body)
            stats.mark_synced([r[0] for r in rows], path); up += len(rows)
        down = 0; start = 0
        while True:
            h = self._h(); h["Range"] = f"{start}-{start + 999}"
            r = self._req("GET", "/rest/v1/senofo_usage_events?select=id,ts,words,seconds,asr,polish,tone,mode,device&order=ts.asc", headers=h).json()
            rem = [dict(x, ts=int(datetime.fromisoformat(x["ts"].replace("Z", "+00:00")).timestamp())) for x in r]
            stats.import_remote(rem, uid, path); down += len(rem)
            if len(r) < 1000: break
            start += 1000
        return up, down
