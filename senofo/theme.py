"""Einheitliches modernes Design (F26/F27) per Qt-Stylesheet."""
from PySide6.QtGui import QPalette
from PySide6.QtWidgets import QApplication

def is_dark(app, mode):
    if mode == "dark": return True
    if mode == "light": return False
    return app.palette().color(QPalette.Window).lightness() < 128

def stylesheet(dark, accent):
    bg, card, fg, mut, bd = (("#14161a", "#1d2026", "#e8eaed", "#9aa0a6", "#2c3038") if dark
                             else ("#f4f5f7", "#ffffff", "#1c1e21", "#6b7280", "#e3e5e9"))
    return f"""
* {{ font-family: 'Inter','Noto Sans','Ubuntu',sans-serif; font-size: 13px; color: {fg}; }}
QDialog, QWidget#root {{ background: {bg}; }}
QFrame#card {{ background: {card}; border: 1px solid {bd}; border-radius: 14px; }}
QLabel#h1 {{ font-size: 20px; font-weight: 600; }}
QLabel#h2 {{ font-size: 14px; font-weight: 600; }}
QLabel#muted {{ color: {mut}; }}
QLineEdit, QComboBox, QSpinBox, QPlainTextEdit, QKeySequenceEdit {{
  background: {bg}; border: 1px solid {bd}; border-radius: 9px; padding: 6px 10px; }}
QLineEdit:focus, QComboBox:focus, QPlainTextEdit:focus {{ border: 1px solid {accent}; }}
QComboBox QAbstractItemView {{ background: {card}; border: 1px solid {bd}; selection-background-color: {accent}; }}
QPushButton {{ background: {card}; border: 1px solid {bd}; border-radius: 9px; padding: 7px 16px; }}
QPushButton:hover {{ border-color: {accent}; }}
QPushButton#primary {{ background: {accent}; border: none; color: white; font-weight: 600; }}
QPushButton#primary:hover {{ background: {accent}; opacity: .9; }}
QPushButton#primary {{ color: #ffffff; }}
QTabWidget::pane {{ border: none; }}
QTabBar::tab {{ padding: 8px 16px; margin-right: 4px; border-radius: 9px; color: {mut}; }}
QTabBar::tab:selected {{ background: {card}; color: {fg}; font-weight: 600; border: 1px solid {bd}; }}
QCheckBox::indicator {{ width: 18px; height: 18px; border-radius: 5px; border: 1px solid {bd}; background: {bg}; }}
QCheckBox::indicator:checked {{ background: {accent}; border-color: {accent}; }}
QListWidget {{ background: {card}; border: 1px solid {bd}; border-radius: 10px; }}
QListWidget::item:selected {{ background: {accent}; color: white; border-radius: 6px; }}
"""

def apply(app, cfg):
    app.setStyle("Fusion")
    app.setStyleSheet(stylesheet(is_dark(app, cfg.theme), cfg.accent))
