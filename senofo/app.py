"""Senofo Transkript – Tray-App (Linux/X11)."""
import sys, threading, signal
from PySide6.QtCore import QObject, Signal, QTimer, Qt
from PySide6.QtGui import QIcon, QPixmap, QPainter, QColor, QAction
from PySide6.QtWidgets import QApplication, QSystemTrayIcon, QMenu, QMessageBox
import logging
from . import updater, theme, history, sounds, paste, stats, cloud as cloudmod
from .config import CONF_DIR, CONF_FILE, get_key
from . import __version__
from .config import Config
from .audio import Recorder, is_silent
from .hotkey import HotkeyManager
from .overlay import Overlay
from .pipeline import Pipeline
from .providers import ProviderError
from .dialogs import SettingsDialog, HistoryDialog

def dot_icon(color):
    pm = QPixmap(64, 64); pm.fill(Qt.transparent)
    p = QPainter(pm); p.setRenderHint(QPainter.Antialiasing); p.setBrush(QColor(color)); p.setPen(Qt.NoPen)
    p.drawEllipse(8, 8, 48, 48); p.end()
    return QIcon(pm)

CONF_DIR.mkdir(parents=True, exist_ok=True)
logging.basicConfig(filename=CONF_DIR / 'senofo.log', level=logging.INFO, format='%(asctime)s %(message)s')
log = logging.getLogger('senofo')
ICONS = {"ready": "#6366f1", "recording": "#ef4444", "processing": "#f59e0b", "error": "#eab308", "paused": "#9ca3af"}

class Bridge(QObject):          # Thread -> UI
    upd = Signal(object, bool, str)   # neue Version | None, manuell, Fehlertext
    upd_done = Signal(bool, str)
    press = Signal(str); release = Signal(str); level = Signal(float)
    result = Signal(object, bool); fail = Signal(str); tones = Signal()

class App:
    def __init__(self, cfg=None):
        self.cfg = cfg or Config.load()
        self.qt = QApplication.instance() or QApplication(sys.argv)
        self.qt.setQuitOnLastWindowClosed(False); self.qt.setApplicationName("Senofo Transkript")
        theme.apply(self.qt, self.cfg)
        self.pipe = Pipeline(self.cfg); self.cloud = cloudmod.Cloud(self.cfg)
        log.info("Start v%s config=%s (existiert=%s) erkennung=%s politur=%s tonfall=%s keys: %s", __version__, CONF_FILE,
                 CONF_FILE.exists(), self.cfg.asr_provider, self.cfg.polish_provider, self.cfg.tone,
                 {p: bool(get_key(p)) for p in ("elevenlabs", "mistral", "claude")})
        self.overlay = Overlay(self.cfg.overlay_pos)
        self.settings = None; self.rec = None; self.state = "ready"; self.paused = False; self.raw_mode = False
        self.b = Bridge()
        self.b.press.connect(self.on_press); self.b.release.connect(self.on_release)
        self.b.level.connect(self.overlay.set_level)
        self.b.result.connect(self.on_result); self.b.fail.connect(self.on_fail)
        self.b.tones.connect(self._menu); self.cloud.on_tones_changed = self.b.tones.emit
        self.hk = HotkeyManager(lambda n: self.b.press.emit(n), lambda n: self.b.release.emit(n))
        self._bind()
        self.tray = QSystemTrayIcon(dot_icon(ICONS["ready"])); self.tray.setToolTip(f"Senofo Transkript v{__version__}"); self._menu(); self.tray.show()
        self.b.upd.connect(self.on_update_result); self.b.upd_done.connect(self.on_update_done)
        self.upd_busy = False
        self._upd_timer = QTimer(); self._upd_timer.timeout.connect(self.auto_update_check)
        self._upd_timer.start(6 * 3600 * 1000); QTimer.singleShot(45000, self.auto_update_check)
        QTimer.singleShot(5000, self._bg_sync)
        if self.cfg.first_run:
            QTimer.singleShot(300, self.open_settings)

    # --- Hotkeys
    def _bind(self):
        self.hk.set_bindings({"dictate": self.cfg.hotkey, "raw": self.cfg.hotkey_raw, "tone": self.cfg.hotkey_tone})

    def start(self):
        self.hk.start()

    def on_press(self, name):
        if name == "tone":
            return self.next_tone()
        if self.paused:
            return
        if self.cfg.hotkey_mode == "toggle" and self.state == "recording":
            return self.stop_recording()
        if self.state == "ready":
            self.raw_mode = (name == "raw"); self.start_recording()

    def on_release(self, name):
        if name != "tone" and self.cfg.hotkey_mode == "hold" and self.state == "recording":
            self.stop_recording()

    # --- Aufnahme
    def set_state(self, s, text="", hide=0):
        self.state = s
        self.tray.setIcon(dot_icon(ICONS.get(s, ICONS["ready"])))
        self.tray.setToolTip(f"Senofo Transkript – {text or s}")
        if self.cfg.overlay and s != "ready":
            self.overlay.pos_mode = self.cfg.overlay_pos
            self.overlay.show_state(s, text, hide)
        elif s == "ready":
            self.overlay.hide()

    def start_recording(self):
        sounds.play("start", self.cfg.sounds)      # vor der Aufnahme, landet nicht darin
        try:
            self.rec = Recorder(self.cfg.mic, lambda v: self.b.level.emit(v)); self.rec.start()
        except Exception as e:
            sounds.play("error", self.cfg.sounds)
            return self.on_fail(f"Mikrofon nicht verfügbar: {e}")
        self.set_state("recording", "Aufnahme")

    def stop_recording(self):
        audio = self.rec.stop(); self.rec = None
        sounds.play("end", self.cfg.sounds, blocking=False)
        if is_silent(audio):
            return self.on_fail("Nichts gehört – Mikrofon zu leise oder stumm?")
        self.set_state("processing", f"Verarbeite ({self.cfg.asr_provider} → {'lokal' if self.cfg.local_only else self.cfg.polish_provider})")
        raw_only = self.raw_mode
        def work():
            try:
                self.b.result.emit(self.pipe.run(audio, raw_only), raw_only)
            except Exception as e:
                self.b.fail.emit(str(e) or e.__class__.__name__)
        threading.Thread(target=work, daemon=True).start()

    def on_result(self, r, raw_only):
        if not r.final:
            return self.on_fail("Nichts erkannt")
        history.add(r.raw, r.final, "roh" if raw_only else self.cfg.tone)
        try:
            u = getattr(self.pipe, "used", {}) or {}
            stats.record(stats.count_words(r.final), r.audio_s, u.get("asr"), u.get("polish"), "roh" if raw_only else self.cfg.tone, "raw" if raw_only else "ai", uid=self.cfg.account_uid or None)
            self._bg_sync()
        except Exception:
            log.exception("Statistik konnte nicht gespeichert werden")
        try:
            paste.insert_text(r.final)
            logging.info("ok raw=%d final=%d %s", len(r.raw), len(r.final), r.note)
            if r.warn:
                self.set_state("error", r.note[:90], 5000)
                return QTimer.singleShot(5100, lambda: self.state == "error" and self.set_state("ready"))
            self.set_state("done", r.note or f"Eingefügt · {r.via}", 2000)
        except Exception as e:                   # F19: Ergebnis geht nie verloren
            try: paste.copy_only(r.final)
            except Exception: self.qt.clipboard().setText(r.final)
            self.set_state("error", f"In Zwischenablage ({e})", 3000)
        QTimer.singleShot(2100, lambda: self.state in ("done", "error", "processing") and self.set_state("ready"))

    def on_fail(self, msg):
        logging.error("fail %s", msg)
        sounds.play("error", self.cfg.sounds, blocking=False)
        self.set_state("error", msg[:80], 3500)
        QTimer.singleShot(3600, lambda: self.state == "error" and self.set_state("ready"))

    # --- Tray
    def next_tone(self):
        ks = list(self.cfg.tones)
        self.cfg.tone = ks[(ks.index(self.cfg.tone) + 1) % len(ks)] if self.cfg.tone in ks else ks[0]
        self.cfg.save(); self._menu()
        self.overlay.show_state("done", f"Tonfall: {self.cfg.tone}", 1200) if self.cfg.overlay else None

    def _menu(self):
        if not hasattr(self, "_m"):
            self._m = QMenu(); self.tray.setContextMenu(self._m)
        m = self._m; m.clear()
        t = m.addMenu(f"Tonfall: {self.cfg.tone}")
        for k in self.cfg.tones:
            a = QAction(k, m, checkable=True); a.setChecked(k == self.cfg.tone)
            a.triggered.connect(lambda _=0, k=k: self._set_tone(k)); t.addAction(a)
        m.addAction(f"Version {__version__}").setEnabled(False)
        m.addAction(f"Erkennung: {self.cfg.asr_provider} · Politur: {'lokal' if self.cfg.local_only else self.cfg.polish_provider}").setEnabled(False)
        m.addSeparator()
        m.addAction("Einstellungen …").triggered.connect(lambda *_: self.open_settings())
        m.addAction("Konto …").triggered.connect(lambda *_: self.open_account())
        m.addAction("Statistik …").triggered.connect(lambda *_: self.open_stats())
        m.addAction("Verlauf …").triggered.connect(lambda *_: self.open_history())
        m.addAction("Nach Updates suchen …").triggered.connect(lambda *_: self.check_updates(True))
        m.addAction("Pausiert" if self.paused else "Pausieren").triggered.connect(lambda *_: self.toggle_pause())
        m.addSeparator(); m.addAction("Beenden").triggered.connect(lambda *_: self.qt.quit())

    def _set_tone(self, k):
        self.cfg.tone = k; self.cfg.save(); self._menu()

    def toggle_pause(self):
        self.paused = not self.paused
        self.tray.setIcon(dot_icon(ICONS["paused" if self.paused else "ready"])); self._menu()

    def open_settings(self):
        d = self.settings
        if d is not None:
            try:
                if d.isVisible():
                    d.raise_(); d.activateWindow(); return
            except RuntimeError:
                pass
        d = self.settings = SettingsDialog(self.cfg)
        d.setAttribute(Qt.WA_DeleteOnClose, False)
        d.saved.connect(self.reload)
        d.show(); d.raise_(); d.activateWindow()

    def reload(self):
        log.info("Einstellungen gespeichert: config=%s erkennung=%s politur=%s", CONF_FILE, self.cfg.asr_provider, self.cfg.polish_provider)
        theme.apply(self.qt, self.cfg); self.pipe.reload(self.cfg); self._bind(); self._menu(); self._bg_sync()

    def _bg_sync(self):
        if not self.cloud.logged_in(): return
        def w():
            try: self.cloud.sync()
            except Exception as e: log.warning("Sync: %s", e)
        threading.Thread(target=w, daemon=True).start()

    # --- Updates
    def auto_update_check(self):
        if updater.due(self.cfg):
            self.check_updates(False)

    def check_updates(self, manual=True):
        if self.upd_busy: return
        self.upd_busy = True
        def w():
            try: self.b.upd.emit(updater.check(self.cfg), manual, "")
            except Exception as e: self.b.upd.emit(None, manual, str(e) or e.__class__.__name__)
        threading.Thread(target=w, daemon=True).start()

    def on_update_result(self, v, manual, err):
        self.upd_busy = False
        if err:
            log.warning("Update-Prüfung: %s", err)
            return QMessageBox.warning(None, "Update", f"Prüfung fehlgeschlagen:\n{err}") if manual else None
        if not v:
            return QMessageBox.information(None, "Update", f"Du hast die neueste Version ({__version__}).") if manual else None
        box = QMessageBox(QMessageBox.Question, "Update verfügbar", f"Neue Version {v} (installiert: {__version__}).\nJetzt installieren? Einstellungen und Keys bleiben erhalten, die App startet neu.")
        yes = box.addButton("Jetzt installieren", QMessageBox.AcceptRole); box.addButton("Später", QMessageBox.RejectRole)
        box.exec()
        if box.clickedButton() is yes:
            self.set_state("processing", "Update wird installiert …")
            self.upd_busy = True
            def w():
                try: self.b.upd_done.emit(*updater.install())
                except Exception as e: self.b.upd_done.emit(False, str(e))
            threading.Thread(target=w, daemon=True).start()

    def on_update_done(self, ok, msg):
        self.upd_busy = False; self.set_state("ready")
        if ok:
            log.info("Update installiert, Neustart"); updater.restart()
        else:
            log.error("Update fehlgeschlagen: %s", msg)
            QMessageBox.warning(None, "Update fehlgeschlagen", msg)

    def open_account(self):
        from .account import AccountDialog
        self.acc = AccountDialog(self.cfg, self.cloud); self.acc.show(); self.acc.raise_(); self.acc.activateWindow()

    def open_stats(self):
        from .statsview import StatsDialog
        self._bg_sync()
        self.stats_dlg = StatsDialog(self.cfg.accent, self.cfg.account_uid or None); self.stats_dlg.show(); self.stats_dlg.raise_(); self.stats_dlg.activateWindow()

    def open_history(self):
        self.hist = HistoryDialog(lambda t: QTimer.singleShot(400, lambda: paste.insert_text(t)))
        self.hist.show(); self.hist.raise_(); self.hist.activateWindow()

def diag():
    c = Config.load()
    print(f"Version {__version__}\nConfig: {CONF_FILE} (existiert: {CONF_FILE.exists()})")
    print(f"Erkennung: {c.asr_provider} (Ausweichen: {c.asr_fallback or '-'})  Politur: {c.polish_provider}  nur lokal: {c.local_only}  Tonfall: {c.tone}")
    print("Keys:", {p: bool(get_key(p)) for p in ("elevenlabs", "mistral", "claude")})

def main():
    if "--diag" in sys.argv:
        return diag()
    signal.signal(signal.SIGINT, signal.SIG_DFL)
    a = App(); a.start()
    sys.exit(a.qt.exec())

if __name__ == "__main__":
    main()
