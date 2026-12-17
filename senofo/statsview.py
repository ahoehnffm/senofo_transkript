"""Statistik-Ansicht: Wörter pro Tag/Woche/Monat + Balkendiagramm."""
from PySide6.QtCore import Qt, QRectF
from PySide6.QtGui import QPainter, QColor, QFont
from PySide6.QtWidgets import QDialog, QVBoxLayout, QHBoxLayout, QLabel, QWidget, QPushButton, QFrame, QApplication
from . import stats

class Bars(QWidget):
    def __init__(self, accent):
        super().__init__(); self.data = []; self.accent = QColor(accent); self.setMinimumHeight(180)
    def set_data(self, d): self.data = d; self.update()
    def paintEvent(self, _):
        p = QPainter(self); p.setRenderHint(QPainter.Antialiasing)
        fg = self.palette().text().color(); mx = max([v for _, v in self.data] + [1])
        n = max(len(self.data), 1); w = self.width() / n; h = self.height() - 34
        p.setFont(QFont("Sans", 8))
        for i, (lab, v) in enumerate(self.data):
            bh = max(2, h * v / mx) if v else 2
            x = i * w + w * .18
            p.setPen(Qt.NoPen); p.setBrush(self.accent if v else QColor(128, 128, 128, 80))
            p.drawRoundedRect(QRectF(x, 16 + h - bh, w * .64, bh), 4, 4)
            p.setPen(fg)
            p.drawText(QRectF(i * w, self.height() - 16, w, 16), Qt.AlignCenter, lab)
            if v: p.drawText(QRectF(i * w, 16 + h - bh - 16, w, 14), Qt.AlignCenter, str(v))

class StatsDialog(QDialog):
    def __init__(self, accent="#4f46e5", uid=None, parent=None):
        super().__init__(parent); self.uid = uid; self.setWindowTitle("Statistik")
        g = QApplication.primaryScreen().availableGeometry()
        self.resize(min(640, g.width() - 40), min(520, g.height() - 80)); self.setMinimumSize(380, 340)
        l = QVBoxLayout(self); l.setContentsMargins(22, 20, 22, 18); l.setSpacing(12)
        h = QLabel("Statistik"); h.setObjectName("h1"); l.addWidget(h)
        self.cards = QHBoxLayout(); l.addLayout(self.cards)
        self.labels = {}
        for k, t in (("day", "Heute"), ("week", "Diese Woche"), ("month", "Dieser Monat"), ("all", "Gesamt")):
            f = QFrame(); f.setObjectName("card"); v = QVBoxLayout(f)
            a = QLabel(t); a.setObjectName("muted"); n = QLabel("0"); n.setObjectName("h1"); s = QLabel(""); s.setObjectName("muted")
            for x in (a, n, s): v.addWidget(x)
            self.labels[k] = (n, s); self.cards.addWidget(f)
        row = QHBoxLayout(); self.btns = {}
        for k, t in (("day", "Tage"), ("week", "Wochen"), ("month", "Monate")):
            b = QPushButton(t); b.setCheckable(True); b.clicked.connect(lambda _=0, k=k: self.show_period(k)); row.addWidget(b); self.btns[k] = b
        row.addStretch(); self.info = QLabel(""); self.info.setObjectName("muted"); row.addWidget(self.info); l.addLayout(row)
        self.bars = Bars(accent); l.addWidget(self.bars, 1)
        self.refresh(); self.show_period("day")

    def refresh(self):
        t = stats.totals(uid=self.uid)
        for k, (n, s) in self.labels.items():
            n.setText(f"{t[k]['words']:,}".replace(",", ".")); s.setText(f"Wörter · {t[k]['count']} Diktate · {t[k]['minutes']} min")

    def show_period(self, k):
        for kk, b in self.btns.items(): b.setChecked(kk == k)
        self.bars.set_data(stats.series(k, {"day": 14, "week": 12, "month": 12}[k], uid=self.uid))
        self.info.setText(("alle Geräte · " if self.uid else "dieses Gerät · ") + {"day": "letzte 14 Tage", "week": "letzte 12 Wochen", "month": "letzte 12 Monate"}[k])
