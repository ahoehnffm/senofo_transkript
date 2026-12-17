"""Aufnahme-Overlay (F28/F29): always-on-top, ohne Fokus, klick-durchlässig, Pegel + Zeit."""
import math, time
from PySide6.QtCore import Qt, QTimer, QRectF
from PySide6.QtGui import QPainter, QColor, QFont, QPen
from PySide6.QtWidgets import QWidget, QApplication

class Overlay(QWidget):
    W, H = 260, 56
    def __init__(self, pos="bottom"):
        super().__init__(None, Qt.FramelessWindowHint | Qt.WindowStaysOnTopHint | Qt.Tool
                         | Qt.WindowDoesNotAcceptFocus | Qt.BypassWindowManagerHint)
        self.setAttribute(Qt.WA_TranslucentBackground)
        self.setAttribute(Qt.WA_ShowWithoutActivating)
        self.setAttribute(Qt.WA_TransparentForMouseEvents)
        self.setWindowFlag(Qt.WindowTransparentForInput, True)
        self.resize(self.W, self.H)
        self.pos_mode = pos
        self.state = "idle"; self.text = ""; self.level = 0.0; self.t0 = 0.0
        self.bars = [0.0] * 24
        self.timer = QTimer(self); self.timer.timeout.connect(self._tick); self.timer.setInterval(40)
        self.hide_timer = QTimer(self); self.hide_timer.setSingleShot(True); self.hide_timer.timeout.connect(self.hide)

    def set_level(self, v):
        self.level = min(1.0, v * 12)

    def show_state(self, state, text="", hide_after=0):
        self.state, self.text = state, text
        if state == "recording":
            self.t0 = time.time()
        self._place(); self.show(); self.raise_(); self.timer.start()
        self.hide_timer.stop()
        if hide_after:
            self.hide_timer.start(hide_after)

    def hideEvent(self, e):
        self.timer.stop()

    def _place(self):
        g = QApplication.primaryScreen().availableGeometry()
        if self.pos_mode == "top":
            self.move(g.center().x() - self.W // 2, g.top() + 40)
        elif self.pos_mode == "corner":
            self.move(g.right() - self.W - 24, g.bottom() - self.H - 24)
        else:
            self.move(g.center().x() - self.W // 2, g.bottom() - self.H - 60)

    def _tick(self):
        self.bars = self.bars[1:] + [self.level if self.state == "recording" else 0.0]
        self.level *= 0.8
        self.update()

    def paintEvent(self, _):
        p = QPainter(self); p.setRenderHint(QPainter.Antialiasing)
        p.setBrush(QColor(24, 26, 32, 235)); p.setPen(Qt.NoPen)
        p.drawRoundedRect(QRectF(0, 0, self.W, self.H), 28, 28)
        cx, cy = 30, self.H / 2
        s = self.state
        if s == "recording":
            r = 8 + 2 * math.sin(time.time() * 6)
            p.setBrush(QColor(239, 68, 68)); p.drawEllipse(QRectF(cx - r, cy - r, 2 * r, 2 * r))
            bw = 5
            for i, b in enumerate(self.bars):
                h = 4 + b * 30
                p.setBrush(QColor(255, 255, 255, 220))
                p.drawRoundedRect(QRectF(58 + i * 7, cy - h / 2, bw, h), 2, 2)
            p.setPen(QColor(230, 230, 230)); p.setFont(QFont("Sans", 9))
            p.drawText(QRectF(self.W - 50, 0, 44, self.H), Qt.AlignVCenter | Qt.AlignRight,
                       f"{int(time.time() - self.t0)}s")
        else:
            col = {"processing": QColor(129, 140, 248), "done": QColor(52, 211, 153),
                   "error": QColor(251, 191, 36)}.get(s, QColor(200, 200, 200))
            pen = QPen(col, 3); p.setPen(pen); p.setBrush(Qt.NoBrush)
            if s == "processing":
                a = int(time.time() * 400) % 360
                p.drawArc(QRectF(cx - 9, cy - 9, 18, 18), -a * 16, 270 * 16)
            elif s == "done":
                p.drawLine(int(cx - 8), int(cy), int(cx - 2), int(cy + 6)); p.drawLine(int(cx - 2), int(cy + 6), int(cx + 9), int(cy - 6))
            else:
                p.drawText(QRectF(cx - 10, 0, 20, self.H), Qt.AlignCenter, "!")
            p.setPen(QColor(235, 235, 235)); p.setFont(QFont("Sans", 10))
            p.drawText(QRectF(58, 0, self.W - 70, self.H), Qt.AlignVCenter | Qt.AlignLeft | Qt.TextWordWrap, self.text)
