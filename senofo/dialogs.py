"""Einstellungen (F13), Verlauf (F12), Tonfall-Profile (F7). Karten-Layout, Deutsch."""
import threading
from PySide6.QtCore import Qt, Signal, QObject
from PySide6.QtWidgets import (QDialog, QVBoxLayout, QHBoxLayout, QTabWidget, QWidget, QFrame, QLabel,
    QLineEdit, QComboBox, QCheckBox, QPushButton, QScrollArea, QPlainTextEdit, QListWidget, QFormLayout, QSpinBox, QApplication, QMessageBox)
from . import config as C, history, providers
from .audio import list_mics

def card(title=None, hint=None):
    f = QFrame(); f.setObjectName("card")
    l = QVBoxLayout(f); l.setContentsMargins(18, 16, 18, 16); l.setSpacing(10)
    if title:
        t = QLabel(title); t.setObjectName("h2"); l.addWidget(t)
    if hint:
        h = QLabel(hint); h.setObjectName("muted"); h.setWordWrap(True); l.addWidget(h)
    return f, l

class _Sig(QObject):
    done = Signal(str, bool)

class SettingsDialog(QDialog):
    saved = Signal()
    def __init__(self, cfg, parent=None):
        super().__init__(parent)
        self.cfg = cfg
        self.setWindowTitle("Senofo Transkript – Einstellungen")
        g = QApplication.primaryScreen().availableGeometry()
        self.resize(min(640, g.width() - 40), min(640, g.height() - 80)); self.setMinimumSize(420, 360)
        self.sig = _Sig(); self.sig.done.connect(self._test_done)
        root = QVBoxLayout(self); root.setContentsMargins(22, 20, 22, 18)
        h = QLabel("Einstellungen"); h.setObjectName("h1"); root.addWidget(h)
        tabs = QTabWidget(); root.addWidget(tabs, 1)
        tabs.addTab(self._general(), "Allgemein")
        tabs.addTab(self._providers(), "Anbieter")
        tabs.addTab(self._tones(), "Tonfall")
        tabs.addTab(self._dict(), "Wörterbuch")
        b = QHBoxLayout(); b.addStretch()
        c = QPushButton("Abbrechen"); c.clicked.connect(self.reject)
        s = QPushButton("Speichern"); s.setObjectName("primary"); s.clicked.connect(self._save)
        b.addWidget(c); b.addWidget(s); root.addLayout(b)

    def _wrap(self, *cards):
        w = QWidget(); l = QVBoxLayout(w); l.setContentsMargins(0, 12, 0, 0); l.setSpacing(12)
        for c in cards: l.addWidget(c)
        l.addStretch()
        sa = QScrollArea(); sa.setWidgetResizable(True); sa.setFrameShape(QFrame.NoFrame)
        sa.setWidget(w); w.setObjectName("root"); return sa

    def _combo(self, items, cur):
        c = QComboBox()
        for label, val in items: c.addItem(label, val)
        i = c.findData(cur); c.setCurrentIndex(max(i, 0)); return c

    def _general(self):
        c1, l1 = card("Hotkeys", "Format z. B. <ctrl>+<alt>+space. Halten = sprechen solange gedrückt.")
        f = QFormLayout(); f.setSpacing(8)
        self.hk = QLineEdit(self.cfg.hotkey); self.hk_raw = QLineEdit(self.cfg.hotkey_raw); self.hk_tone = QLineEdit(self.cfg.hotkey_tone)
        self.mode = self._combo([("Halten (Push-to-talk)", "hold"), ("Umschalten (Toggle)", "toggle")], self.cfg.hotkey_mode)
        f.addRow("Diktat", self.hk); f.addRow("Modus", self.mode)
        f.addRow("Rohtext ohne KI", self.hk_raw); f.addRow("Tonfall wechseln", self.hk_tone); l1.addLayout(f)
        c2, l2 = card("Audio")
        f2 = QFormLayout()
        self.mic = self._combo([("Systemstandard", "")] + [(m, m) for m in list_mics()], self.cfg.mic)
        self.sounds = QCheckBox("Töne bei Start/Ende/Fehler"); self.sounds.setChecked(self.cfg.sounds)
        self.overlay = QCheckBox("Aufnahme-Overlay anzeigen"); self.overlay.setChecked(self.cfg.overlay)
        self.opos = self._combo([("Unten Mitte", "bottom"), ("Oben Mitte", "top"), ("Ecke unten rechts", "corner")], self.cfg.overlay_pos)
        f2.addRow("Mikrofon", self.mic); f2.addRow("Overlay-Position", self.opos)
        l2.addLayout(f2); l2.addWidget(self.sounds); l2.addWidget(self.overlay)
        c3, l3 = card("Aussehen")
        f3 = QFormLayout()
        self.theme = self._combo([("System", "system"), ("Hell", "light"), ("Dunkel", "dark")], self.cfg.theme)
        self.accent = QLineEdit(self.cfg.accent)
        f3.addRow("Design", self.theme); f3.addRow("Akzentfarbe (#rrggbb)", self.accent); l3.addLayout(f3)
        c4, l4 = card("Updates", "Prüft nur die Versionsnummer im GitHub-Repo, sendet sonst nichts. Token nur nötig, falls das Repo privat bleibt (Leserecht).")
        f4 = QFormLayout()
        self.upd = self._combo([("Nie", "never"), ("Täglich", "daily"), ("Wöchentlich", "weekly"), ("Monatlich", "monthly")], self.cfg.update_interval)
        self.gh = QLineEdit(); self.gh.setEchoMode(QLineEdit.Password)
        self.gh.setPlaceholderText("gespeichert" if C.get_key("github") else "optional: GitHub-Token")
        f4.addRow("Automatisch prüfen", self.upd); f4.addRow("GitHub-Token", self.gh); l4.addLayout(f4)
        return self._wrap(c1, c2, c3, c4)

    def _wwarn_update(self):
        self.wwarn.setVisible(self.wmodel.currentData() in ("small", "medium"))

    def _providers(self):
        c1, l1 = card("Spracherkennung", "Lokal (faster-whisper) braucht kein Internet und keinen Key.")
        f = QFormLayout()
        self.asr = self._combo([("Lokal (faster-whisper)", "local"), ("ElevenLabs Scribe", "elevenlabs"), ("Mistral Voxtral", "mistral")], self.cfg.asr_provider)
        self.asr_fb = self._combo([("Kein Ausweichanbieter", ""), ("Lokal", "local")], self.cfg.asr_fallback)
        self.wmodel = self._combo([(m, m) for m in ("tiny", "base", "small", "medium")], self.cfg.whisper_model)
        self.lang = QLineEdit(self.cfg.language)
        self.wwarn = QLabel("Hinweis: „small“ und größer können auf schwachen Rechnern zu langsam sein. „base“ ist der empfohlene Standard.")
        self.wwarn.setWordWrap(True); self.wwarn.setStyleSheet("color:#b45309;")
        self.wmodel.currentIndexChanged.connect(self._wwarn_update); self._wwarn_update()
        f.addRow("Anbieter", self.asr); f.addRow("Ausweichen bei Fehler", self.asr_fb)
        f.addRow("Whisper-Modell", self.wmodel); f.addRow("", self.wwarn); f.addRow("Sprache", self.lang); l1.addLayout(f)
        c2, l2 = card("Textpolitur (KI)")
        f2 = QFormLayout()
        self.pol = self._combo([("Mistral", "mistral"), ("Claude", "claude"), ("Aus (nur Rohtext)", "none")], self.cfg.polish_provider)
        self.pmodel_m = QLineEdit(self.cfg.polish_models.get("mistral", "")); self.pmodel_c = QLineEdit(self.cfg.polish_models.get("claude", ""))
        self.local_only = QCheckBox("Nur lokal – keine Cloud (Datenschutz)"); self.local_only.setChecked(self.cfg.local_only)
        f2.addRow("Anbieter", self.pol); f2.addRow("Mistral-Modell", self.pmodel_m); f2.addRow("Claude-Modell", self.pmodel_c)
        l2.addLayout(f2); l2.addWidget(self.local_only)
        c3, l3 = card("API-Keys", "Liegen im Schlüsselbund des Systems, nie in der Konfig-Datei.")
        self.key_edits = {}; self.key_status = {}
        for p, name in (("elevenlabs", "ElevenLabs"), ("mistral", "Mistral"), ("claude", "Anthropic (Claude)")):
            row = QHBoxLayout()
            e = QLineEdit(); e.setEchoMode(QLineEdit.Password)
            e.setPlaceholderText("gespeichert ✓" if C.get_key(p) else "Key eintragen")
            self.key_edits[p] = e
            t = QPushButton("Testen"); t.clicked.connect(lambda _=0, p=p: self._test(p))
            d = QPushButton("Löschen"); d.clicked.connect(lambda _=0, p=p: self._del(p))
            st = QLabel(""); st.setObjectName("muted"); self.key_status[p] = st
            row.addWidget(QLabel(name), 1); row.addWidget(e, 3); row.addWidget(t); row.addWidget(d)
            l3.addLayout(row); l3.addWidget(st)
        return self._wrap(c1, c2, c3)

    def _tones(self):
        c, l = card("Tonfälle", "Wähle den aktiven Tonfall oder lege eigene an. Mitgelieferte Tonfälle lassen sich anpassen und zurücksetzen, eigene umbenennen und löschen.")
        self._tones_work = dict(self.cfg.tones); self._tones_orig = dict(self.cfg.tones); self._tone_src = {n: n for n in self._tones_orig}; self._shown = self.cfg.tone if self.cfg.tone in self._tones_work else next(iter(self._tones_work), "")
        self.tone_cur = QComboBox(); self._fill_tones()
        self.tone_cur.currentIndexChanged.connect(self._tone_switch)
        self.tone_name = QLineEdit(self._shown)
        self.tone_text = QPlainTextEdit(self._tones_work.get(self._shown, "")); self.tone_text.setVisible(False)
        self.tone_btn_new = QPushButton("Neu"); self.tone_btn_new.clicked.connect(self._tone_new)
        self.tone_btn_del = QPushButton(); self.tone_btn_del.clicked.connect(self._tone_del)
        self.tone_btn_edit = QPushButton("Prompt bearbeiten ▸"); self.tone_btn_edit.setCheckable(True)
        self.tone_btn_edit.toggled.connect(self._tone_toggle)
        row = QHBoxLayout(); row.addWidget(self.tone_cur, 1); row.addWidget(self.tone_btn_new); row.addWidget(self.tone_btn_del)
        l.addWidget(QLabel("Aktiver Tonfall")); l.addLayout(row)
        self.tone_name_lbl = QLabel("Name"); l.addWidget(self.tone_name_lbl); l.addWidget(self.tone_name)
        l.addWidget(self.tone_btn_edit); l.addWidget(self.tone_text)
        self._tone_refresh()
        return self._wrap(c)

    def _fill_tones(self):
        self.tone_cur.blockSignals(True); self.tone_cur.clear()
        for k in self._tones_work:
            self.tone_cur.addItem(k if k not in C.DEFAULT_TONES else k + "  (Standard)", k)
        self.tone_cur.setCurrentIndex(max(self.tone_cur.findData(self._shown), 0)); self.tone_cur.blockSignals(False)

    def _tone_refresh(self):
        k = self._shown; default = k in C.DEFAULT_TONES
        self.tone_name.setText(k); self.tone_name.setVisible(not default); self.tone_name_lbl.setVisible(not default)
        self.tone_text.setPlainText(self._tones_work.get(k, ""))
        self.tone_btn_del.setText("Zurücksetzen" if default else "Löschen")
        self.tone_btn_del.setEnabled(bool(k) and (not default or self._tones_work.get(k) != C.DEFAULT_TONES[k]))

    def _tone_toggle(self, on):
        self.tone_text.setVisible(on); self.tone_btn_edit.setText("Prompt bearbeiten " + ("▾" if on else "▸"))

    def _tone_commit(self):
        """Übernimmt Name und Prompt des angezeigten Tonfalls in die Arbeitskopie."""
        k = self._shown
        if k not in self._tones_work:
            return
        new = self.tone_name.text().strip() if k not in C.DEFAULT_TONES else k
        text = self.tone_text.toPlainText()
        if new and new != k and new not in self._tones_work:
            self._tones_work = {(new if n == k else n): (text if n == k else v) for n, v in self._tones_work.items()}
            if k in self._tone_src:
                self._tone_src[new] = self._tone_src.pop(k)
            self._shown = new
        else:
            self._tones_work[k] = text

    def _tone_switch(self):
        self._tone_commit()
        self._shown = self.tone_cur.currentData() or self._shown
        self._fill_tones(); self._tone_refresh()

    def _tone_new(self):
        self._tone_commit()
        n, i = "Neuer Tonfall", 2
        while n in self._tones_work:
            n = f"Neuer Tonfall {i}"; i += 1
        self._tones_work[n] = ""; self._shown = n
        self._fill_tones(); self._tone_refresh(); self.tone_btn_edit.setChecked(True)
        self.tone_name.setFocus(); self.tone_name.selectAll()

    def _tone_del(self):
        k = self._shown
        if k in C.DEFAULT_TONES:
            self._tones_work[k] = C.DEFAULT_TONES[k]
        else:
            self._tones_work.pop(k, None); self._tone_src.pop(k, None)
            self._shown = next(iter(self._tones_work), "neutral")
        self._fill_tones(); self._tone_refresh()

    def _confirm_prompts(self):
        """Warnt, bevor geänderte Tonfall-Prompts gespeichert werden."""
        changed = [n for n, p in self._tones_work.items()
                   if self._tone_src.get(n) in self._tones_orig and self._tones_orig[self._tone_src[n]] != p]
        if not changed:
            return True
        box = QMessageBox(QMessageBox.Warning, "Prompt geändert",
                          "Du hast den Prompt für folgende Tonfälle geändert: " + ", ".join(changed) +
                          "\n\nDas verändert, wie die KI deine Texte formuliert. Wirklich speichern?", parent=self)
        yes = box.addButton("Änderung speichern", QMessageBox.AcceptRole)
        no = box.addButton("Abbrechen", QMessageBox.RejectRole)
        box.setDefaultButton(no); box.exec()
        return box.clickedButton() is yes

    def _dict(self):
        c, l = card("Eigenes Wörterbuch", "Ein Begriff pro Zeile (Namen, Fachwörter). Hilft Erkennung und KI. Mit Konto auf allen Geräten gleich.")
        self._dict_orig = "\n".join(self.cfg.dictionary); self.dict_edit = QPlainTextEdit(self._dict_orig); l.addWidget(self.dict_edit)
        return self._wrap(c)

    def _store_key(self, p):
        v = self.key_edits[p].text().strip()
        if v:
            where = C.set_key(p, v); self.key_edits[p].clear(); self.key_edits[p].setPlaceholderText("gespeichert ✓")
            self.key_status[p].setText("Gespeichert im Schlüsselbund" if where == "keyring"
                                       else "Kein Schlüsselbund gefunden – Key in ~/.config/senofo/keys.json (nur für dich lesbar)")

    def _test(self, p):
        self._store_key(p)
        if not C.get_key(p):
            self.key_status[p].setText("✗ Kein Key eingetragen"); return
        self.key_status[p].setText("Teste …")
        model = {"mistral": self.pmodel_m.text().strip(), "claude": self.pmodel_c.text().strip()}.get(p) or None
        def run():
            try:
                providers.test_connection(p, model); self.sig.done.emit(f"{p}|Verbindung OK", True)
            except Exception as e:
                self.sig.done.emit(f"{p}|{e}", False)
        threading.Thread(target=run, daemon=True).start()

    def _test_done(self, msg, ok):
        p, m = msg.split("|", 1); self.key_status[p].setText(("✓ " if ok else "✗ ") + m)

    def _del(self, p):
        C.delete_key(p); self.key_edits[p].setPlaceholderText("Key eintragen"); self.key_status[p].setText("Gelöscht")

    def _save(self):
        self._tone_commit()
        if not self._confirm_prompts():
            return
        c = self.cfg
        c.hotkey, c.hotkey_raw, c.hotkey_tone = self.hk.text().strip(), self.hk_raw.text().strip(), self.hk_tone.text().strip()
        c.hotkey_mode = self.mode.currentData(); c.mic = self.mic.currentData()
        c.sounds = self.sounds.isChecked(); c.overlay = self.overlay.isChecked(); c.overlay_pos = self.opos.currentData()
        c.theme = self.theme.currentData(); c.accent = self.accent.text().strip() or c.accent
        c.asr_provider = self.asr.currentData(); c.asr_fallback = self.asr_fb.currentData()
        c.whisper_model = self.wmodel.currentData(); c.language = self.lang.text().strip() or "de"
        c.polish_provider = self.pol.currentData(); c.local_only = self.local_only.isChecked()
        c.polish_models = {"mistral": self.pmodel_m.text().strip() or "mistral-small-latest",
                           "claude": self.pmodel_c.text().strip() or "claude-haiku-5-5"}
        from . import tonesync
        tonesync.apply_edit(c, self._tones_orig, self._tones_work or dict(C.DEFAULT_TONES))
        c.tone = self._shown if self._shown in c.tones else next(iter(c.tones))
        from . import dictsync
        if self.dict_edit.toPlainText() != self._dict_orig:     # nur echte Änderungen (zwischenzeitlich gesyncte Wörter nicht löschen)
            old = set(self._dict_orig.splitlines()); new = [x for x in self.dict_edit.toPlainText().splitlines() if x.strip()]
            dictsync.apply_edit(c, [w for w in c.dictionary if w not in old] + new)
        for p in self.key_edits:
            self._store_key(p)
        c.update_interval = self.upd.currentData()
        if self.gh.text().strip():
            C.set_key("github", self.gh.text().strip())
        c.first_run = False
        c.save(); self.saved.emit(); self.accept()

class HistoryDialog(QDialog):
    def __init__(self, on_paste, parent=None):
        super().__init__(parent); self.setWindowTitle("Verlauf"); self.resize(560, 480)
        self.on_paste = on_paste; self.items = history.load()
        l = QVBoxLayout(self); l.setContentsMargins(22, 20, 22, 18)
        h = QLabel("Verlauf"); h.setObjectName("h1"); l.addWidget(h)
        self.lst = QListWidget(); l.addWidget(self.lst, 1)
        for i in self.items:
            self.lst.addItem(f"{i['t']} · {i['tone']} · {i['final'][:70]}")
        self.raw = QLabel(""); self.raw.setObjectName("muted"); self.raw.setWordWrap(True); l.addWidget(self.raw)
        self.lst.currentRowChanged.connect(lambda r: self.raw.setText("Rohtext: " + self.items[r]["raw"] if r >= 0 else ""))
        b = QHBoxLayout()
        cp = QPushButton("In Zwischenablage"); cp.clicked.connect(self._copy)
        ins = QPushButton("Erneut einfügen"); ins.setObjectName("primary"); ins.clicked.connect(self._ins)
        cl = QPushButton("Verlauf löschen"); cl.clicked.connect(lambda: (history.clear(), self.lst.clear(), setattr(self, "items", [])))
        b.addWidget(cl); b.addStretch(); b.addWidget(cp); b.addWidget(ins); l.addLayout(b)

    def _cur(self):
        r = self.lst.currentRow(); return self.items[r]["final"] if r >= 0 else None
    def _copy(self):
        t = self._cur()
        if t: QApplication.clipboard().setText(t)
    def _ins(self):
        t = self._cur()
        if t: self.close(); self.on_paste(t)
