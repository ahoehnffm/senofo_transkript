"""Konto-Dialog (optional): Anmelden, Registrieren, Passwort vergessen, Abmelden, Sync."""
import threading
from PySide6.QtCore import Signal, QObject
from PySide6.QtWidgets import QDialog, QVBoxLayout, QHBoxLayout, QLabel, QLineEdit, QPushButton, QApplication
from .dialogs import card
from .cloud import Cloud, CloudError

class _S(QObject):
    msg = Signal(str, bool)

class AccountDialog(QDialog):
    changed = Signal()
    def __init__(self, cfg, cloud, parent=None):
        super().__init__(parent); self.cfg, self.cloud = cfg, cloud
        self.setWindowTitle("Konto"); g = QApplication.primaryScreen().availableGeometry()
        self.resize(min(460, g.width() - 40), 340); self.s = _S(); self.s.msg.connect(self._show)
        l = QVBoxLayout(self); l.setContentsMargins(22, 20, 22, 18)
        h = QLabel("Konto"); h.setObjectName("h1"); l.addWidget(h)
        self.card, cl = card(None, "Optional. Ohne Konto zählt die App nur auf diesem Gerät. Mit Konto wird die Statistik (nur Zahlen, keine Texte) über alle Geräte zusammengeführt.")
        self.status = QLabel(""); self.status.setObjectName("h2"); cl.addWidget(self.status)
        self.email = QLineEdit(); self.email.setPlaceholderText("E-Mail")
        self.pw = QLineEdit(); self.pw.setPlaceholderText("Passwort"); self.pw.setEchoMode(QLineEdit.Password)
        cl.addWidget(self.email); cl.addWidget(self.pw)
        row = QHBoxLayout()
        self.bin = QPushButton("Anmelden"); self.bin.setObjectName("primary"); self.bin.clicked.connect(lambda: self._run("in"))
        self.bup = QPushButton("Registrieren"); self.bup.clicked.connect(lambda: self._run("up"))
        self.brs = QPushButton("Passwort vergessen"); self.brs.clicked.connect(lambda: self._run("reset"))
        self.bout = QPushButton("Abmelden"); self.bout.clicked.connect(self._out)
        self.bsync = QPushButton("Jetzt synchronisieren"); self.bsync.clicked.connect(lambda: self._run("sync"))
        for b in (self.bin, self.bup, self.brs, self.bsync, self.bout): row.addWidget(b)
        cl.addLayout(row); self.info = QLabel(""); self.info.setWordWrap(True); self.info.setObjectName("muted"); cl.addWidget(self.info)
        l.addWidget(self.card); l.addStretch(); self._refresh()

    def _refresh(self):
        on = self.cloud.logged_in()
        self.status.setText(f"Angemeldet als {self.cfg.account_email}" if on else "Nicht angemeldet")
        for w in (self.email, self.pw, self.bin, self.bup, self.brs): w.setVisible(not on)
        self.bout.setVisible(on); self.bsync.setVisible(on)

    def _show(self, m, ok):
        self.info.setText(("✓ " if ok else "✗ ") + m); self._refresh(); self.changed.emit()

    def _run(self, what):
        e, p = self.email.text().strip(), self.pw.text()
        if what in ("in", "up", "reset") and not e: return self.info.setText("Bitte E-Mail eintragen.")
        if what in ("in", "up") and not p: return self.info.setText("Bitte Passwort eintragen.")
        self.info.setText("Einen Moment …")
        def work():
            try:
                if what == "in": self.cloud.sign_in(e, p); self.cloud.sync(); m = "Angemeldet und synchronisiert."
                elif what == "up":
                    r = self.cloud.sign_up(e, p)
                    if r == "angemeldet": self.cloud.sync(); m = "Konto angelegt und angemeldet."
                    else: m = "Konto angelegt. Bitte die E-Mail bestätigen, dann anmelden."
                elif what == "reset": self.cloud.reset_password(e); m = "Mail zum Zurücksetzen gesendet."
                else:
                    u, d = self.cloud.sync(); m = f"Synchronisiert ({u} hochgeladen, {d} geprüft)."
                self.s.msg.emit(m, True)
            except CloudError as ex:
                self.s.msg.emit(str(ex), False)
            except Exception as ex:
                self.s.msg.emit(f"Fehler: {ex.__class__.__name__}", False)
        threading.Thread(target=work, daemon=True).start()

    def _out(self):
        self.cloud.sign_out(); self.pw.clear(); self._show("Abgemeldet.", True)
