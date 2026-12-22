"""Konfiguration (JSON, ohne Keys) und Key-Verwaltung (Schlüsselbund)."""
import json, os
from dataclasses import dataclass, field, asdict
from pathlib import Path

CONF_DIR = Path(os.environ.get("XDG_CONFIG_HOME", Path.home() / ".config")) / "senofo"
CONF_FILE = CONF_DIR / "config.json"
SERVICE = "senofo-transkript"
PROVIDERS = ("elevenlabs", "mistral", "claude")

DEFAULT_TONES = {
    "neutral": "Neutral und sachlich, natürlicher Satzbau.",
    "formell": "Formell und höflich, Sie-Form wenn passend, geschäftlicher Ton.",
    "freundlich": "Freundlich, warm und zugewandt, aber nicht übertrieben.",
    "knapp": "Möglichst knapp und präzise, nur das Wesentliche.",
    "locker": "Locker und umgangssprachlich, wie unter Kollegen.",
    "marketing": "Werblich, lebendig und überzeugend, aber ohne neue Fakten.",
}

@dataclass
class Config:
    hotkey: str = "<ctrl>+<alt>+space"        # E7: halten (Push-to-talk)
    hotkey_mode: str = "hold"                  # hold | toggle
    hotkey_raw: str = "<ctrl>+<alt>+r"         # F8: Rohtext ohne KI
    hotkey_tone: str = "<ctrl>+<alt>+t"        # nächster Tonfall
    mic: str = ""                              # leer = Systemstandard
    asr_provider: str = "local"                # local | elevenlabs | mistral
    asr_fallback: str = "local"                # F23 ("" = aus)
    whisper_model: str = "base"
    whisper_compute: str = "int8"
    language: str = "de"
    model_idle_s: int = 120                    # N2: Modell nach Leerlauf freigeben
    polish_provider: str = "mistral"           # mistral | claude | none
    polish_models: dict = field(default_factory=lambda: {
        "mistral": "mistral-small-latest", "claude": "claude-haiku-5-5"})
    asr_models: dict = field(default_factory=lambda: {
        "elevenlabs": "scribe_v2", "mistral": "voxtral-mini-latest"})
    tone: str = "neutral"
    tones: dict = field(default_factory=lambda: dict(DEFAULT_TONES))
    tones_meta: dict = field(default_factory=dict)   # Sync-Zustand je Tonfall (siehe tonesync.py)
    tones_uid: str = ""
    local_only: bool = False                   # F20
    dictionary: list = field(default_factory=list)  # F10
    dict_meta: dict = field(default_factory=dict)   # Sync-Zustand je Wort (siehe dictsync.py)
    dict_uid: str = ""
    overlay: bool = True
    overlay_pos: str = "bottom"                # bottom | top | corner
    sounds: bool = True
    theme: str = "system"                      # system | light | dark
    accent: str = "#4f46e5"
    first_run: bool = True
    update_interval: str = "weekly"            # never | daily | weekly | monthly
    update_last_check: float = 0.0
    supabase_url: str = "https://wnulalmkpvrusromhesv.supabase.co"
    supabase_key: str = "sb_publishable_ahpZQ--jp7k5h2W50JIgrw_LfasN7VB"   # öffentlicher Publishable-Key, kein Geheimnis
    account_email: str = ""
    account_uid: str = ""

    @classmethod
    def load(cls, path=None):
        path = Path(path or CONF_FILE)
        c = cls()
        if path.exists():
            try:
                for k, v in json.loads(path.read_text("utf-8")).items():
                    if hasattr(c, k):
                        setattr(c, k, v)
            except (OSError, ValueError):
                pass
        c.tones = {**{k: v for k, v in DEFAULT_TONES.items() if k not in c.tones}, **c.tones}  # Standard-Tonfälle bleiben erhalten
        if c.tone not in c.tones:
            c.tone = "neutral"
        return c

    def save(self, path=None):
        path = Path(path or CONF_FILE)
        path.parent.mkdir(parents=True, exist_ok=True)
        tmp = path.with_suffix(".tmp")
        tmp.write_text(json.dumps(asdict(self), indent=2, ensure_ascii=False), "utf-8")
        tmp.replace(path)

ENV = {"elevenlabs": "ELEVENLABS_API_KEY", "mistral": "MISTRAL_API_KEY", "claude": "ANTHROPIC_API_KEY", "github": "SENOFO_GITHUB_TOKEN"}

KEYFILE = CONF_DIR / "keys.json"   # nur Ausweich, wenn kein Schlüsselbund läuft (0600)

def _file_keys():
    try:
        return json.loads(KEYFILE.read_text("utf-8"))
    except Exception:
        return {}

def get_key(provider):
    """Schlüsselbund (Secret Service), sonst Ausweichdatei (0600), sonst Umgebungsvariable."""
    try:
        import keyring
        k = keyring.get_password(SERVICE, provider)
        if k:
            return k
    except Exception:
        pass
    return _file_keys().get(provider) or os.environ.get(ENV.get(provider, ""), "")

def set_key(provider, key):
    """Gibt 'keyring' oder 'file' zurück, damit die UI den Speicherort melden kann."""
    try:
        import keyring
        keyring.set_password(SERVICE, provider, key)
        if keyring.get_password(SERVICE, provider) == key:
            return "keyring"
    except Exception:
        pass
    d = _file_keys(); d[provider] = key
    CONF_DIR.mkdir(parents=True, exist_ok=True)
    KEYFILE.write_text(json.dumps(d), "utf-8"); KEYFILE.chmod(0o600)
    return "file"

def delete_key(provider):
    try:
        import keyring
        keyring.delete_password(SERVICE, provider)
    except Exception:
        pass
    d = _file_keys()
    if d.pop(provider, None) is not None:
        KEYFILE.write_text(json.dumps(d), "utf-8")
