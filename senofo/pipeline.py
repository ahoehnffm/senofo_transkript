"""Pipeline: Audio -> Rohtext -> (Politur) -> Text. Ohne UI, testbar."""
import time, logging
log = logging.getLogger('senofo')
from dataclasses import dataclass
from .providers import make_transcriber, make_polisher, ProviderError

@dataclass
class Result:
    raw: str = ""
    final: str = ""
    seconds: float = 0.0
    note: str = ""        # Hinweis, z. B. Fallback benutzt
    via: str = ""
    audio_s: float = 0.0
    warn: bool = False    # Hinweis ist ein Problem (im Overlay sichtbar)

class Pipeline:
    def __init__(self, cfg):
        self.cfg = cfg
        self._asr = {}

    def _get_asr(self, name):
        key = (name, self.cfg.whisper_model, self.cfg.whisper_compute)
        if key not in self._asr:
            self._asr[key] = make_transcriber(self.cfg, name)
        return self._asr[key]

    def reload(self, cfg):
        self.cfg = cfg

    def run(self, audio, raw_only=False):
        t0 = time.time(); c = self.cfg; note = ""; warn = False
        hint = ", ".join(c.dictionary)
        order = [c.asr_provider]
        if c.local_only:
            order = ["local"]
        elif c.asr_fallback and c.asr_fallback != c.asr_provider:
            order.append(c.asr_fallback)
        pol_name = "lokal" if c.local_only else c.polish_provider
        log.info("Lauf: erkennung=%s fallback=%s politur=%s tonfall=%s roh=%s", order, c.asr_fallback, pol_name, c.tone, raw_only)
        raw = None; last = None; used = None
        for i, name in enumerate(order):
            try:
                raw = self._get_asr(name).transcribe(audio, c.language, hint); used = name
                log.info("Erkennung %s ok (%d Zeichen)", name, len(raw))
                if i:
                    note = f"{order[0]} fehlgeschlagen ({last}) – Ausweichen auf {name}"; warn = True
                break
            except Exception as e:      # auch Modell-/Ladefehler sichtbar machen
                log.exception("Erkennung %s fehlgeschlagen", name)
                last = e if isinstance(e, ProviderError) else ProviderError(f"{name}: {e.__class__.__name__}: {e}")
        if raw is None:
            raise last or ProviderError("Erkennung fehlgeschlagen")
        self.used = {"asr": used, "polish": None}
        if not raw:
            return Result("", "", time.time() - t0, "Nichts erkannt")
        final = raw
        pol = None if raw_only else make_polisher(c)
        if pol:
            try:
                final = pol.polish(raw, c.tones.get(c.tone, ""), c.dictionary) or raw
                self.used["polish"] = pol.name
            except Exception as e:
                log.exception("Politur fehlgeschlagen")
                note = f"KI-Politur fehlgeschlagen: {e if isinstance(e, ProviderError) else e.__class__.__name__} – Rohtext eingefügt"; warn = True
        return Result(raw, final, time.time() - t0, note, warn=warn, audio_s=len(audio) / 16000, via=f"{used} → {self.used['polish'] or 'ohne KI'}")
