"""Update-Prüfung und -Installation über das GitHub-Repo.
Gesendet wird nur eine anonyme GET-Anfrage auf die Versionsdatei (kein Konto, keine Daten).
Privates Repo: optionaler Token (Schlüsselbund-Eintrag "github", nur Leserecht)."""
import re, subprocess, sys, tempfile, time
from pathlib import Path
import httpx
from . import __version__
from .config import get_key

REPO = "ahoehnffm/senofo_transkript"
BRANCH = "main"
INTERVALS = {"never": 0, "daily": 1, "weekly": 7, "monthly": 30}   # Tage

def _vt(v):
    return tuple(int(x) for x in re.findall(r"\d+", v)[:4])

def is_newer(remote, local=__version__):
    try:
        return _vt(remote) > _vt(local)
    except Exception:
        return False

def _headers(raw=False):
    h = {"User-Agent": "senofo-update"}
    t = get_key("github")
    if t:
        h["Authorization"] = f"Bearer {t}"
    if raw:
        h["Accept"] = "application/vnd.github.raw+json"
    return h

def latest_version(timeout=10):
    """Neueste Version aus senofo/__init__.py im Repo; None bei Fehler. Wirft bei 404 (privat, ohne Token)."""
    r = httpx.get(f"https://api.github.com/repos/{REPO}/contents/senofo/__init__.py",
                  params={"ref": BRANCH}, headers=_headers(True), timeout=timeout, follow_redirects=True)
    if r.status_code in (401, 403, 404):
        raise RuntimeError("Repo nicht erreichbar (privat? GitHub-Token fehlt/ungültig)")
    r.raise_for_status()
    m = re.search(r'__version__\s*=\s*"([^"]+)"', r.text)
    return m.group(1) if m else None

def due(cfg, now=None):
    days = INTERVALS.get(cfg.update_interval, 0)
    return days > 0 and (now or time.time()) - cfg.update_last_check >= days * 86400

def check(cfg, now=None):
    """Prüft, speichert Zeitpunkt. Gibt neue Version oder None zurück."""
    try:
        v = latest_version()
    finally:
        cfg.update_last_check = now or time.time(); cfg.save()
    return v if v and is_newer(v) else None

def install(timeout=600):
    """Lädt das Repo-Archiv und installiert es in die laufende venv. Config/Keys liegen
    außerhalb (~/.config/senofo, Schlüsselbund) und bleiben unberührt. Gibt (ok, log)."""
    with tempfile.TemporaryDirectory() as d:
        f = Path(d) / "src.tar.gz"
        with httpx.stream("GET", f"https://api.github.com/repos/{REPO}/tarball/{BRANCH}",
                          headers=_headers(), timeout=60, follow_redirects=True) as r:
            if r.status_code != 200:
                return False, f"Download fehlgeschlagen (HTTP {r.status_code})"
            f.write_bytes(b"".join(r.iter_bytes()))
        p = subprocess.run([sys.executable, "-m", "pip", "install", "--upgrade", str(f)],
                           capture_output=True, text=True, timeout=timeout)
        return p.returncode == 0, (p.stdout + p.stderr)[-800:]

def restart():
    import os
    os.execv(sys.executable, [sys.executable, "-m", "senofo.app"])
