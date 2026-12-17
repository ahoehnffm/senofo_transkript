"""Einfügen an der Cursorposition (F9): Zwischenablage + Strg+V, alter Inhalt wird wiederhergestellt."""
import shutil, subprocess, time

def _xclip_get():
    try:
        return subprocess.run(["xclip", "-selection", "clipboard", "-o"], capture_output=True, timeout=2).stdout
    except Exception:
        return None

def _xclip_set(data: bytes):
    p = subprocess.Popen(["xclip", "-selection", "clipboard", "-i"], stdin=subprocess.PIPE,
                         stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    p.stdin.write(data); p.stdin.close()

def _send_paste(terminal=False):
    combo = "ctrl+shift+v" if terminal else "ctrl+v"
    if shutil.which("xdotool"):
        subprocess.run(["xdotool", "key", "--clearmodifiers", combo], timeout=3)
    else:
        from pynput.keyboard import Controller, Key
        c = Controller()
        with c.pressed(Key.ctrl):
            c.press("v"); c.release("v")

def active_window_class():
    if not shutil.which("xdotool"):
        return ""
    try:
        wid = subprocess.run(["xdotool", "getactivewindow"], capture_output=True, text=True, timeout=2).stdout.strip()
        return subprocess.run(["xprop", "-id", wid, "WM_CLASS"], capture_output=True, text=True, timeout=2).stdout.lower()
    except Exception:
        return ""

TERMINALS = ("terminal", "xterm", "kitty", "alacritty", "tilix", "konsole", "urxvt", "wezterm")

def insert_text(text: str):
    """True bei Erfolg. Bei Fehler bleibt der Text in der Zwischenablage (F19)."""
    if not text:
        return False
    if not shutil.which("xclip"):
        raise RuntimeError("xclip fehlt (sudo apt install xclip xdotool)")
    old = _xclip_get()
    _xclip_set(text.encode("utf-8"))
    time.sleep(0.05)
    term = any(t in active_window_class() for t in TERMINALS)
    _send_paste(term)
    time.sleep(0.25)
    if old is not None:
        _xclip_set(old)
    return True

def copy_only(text: str):
    _xclip_set(text.encode("utf-8"))
