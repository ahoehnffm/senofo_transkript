#!/usr/bin/env bash
# Installation für Linux Mint (X11)
set -e
pkill -f "senofo/venv/bin/senofo" 2>/dev/null || true   # laufende Instanz beenden
sudo apt install -y python3-venv libportaudio2 xclip xdotool libxcb-cursor0 gnome-keyring
python3 -m venv ~/.local/share/senofo/venv
~/.local/share/senofo/venv/bin/pip install -U pip
SRC="$(cd "$(dirname "$0")" && pwd)"
~/.local/share/senofo/venv/bin/pip install "$SRC"
~/.local/share/senofo/venv/bin/pip install --force-reinstall --no-deps "$SRC"   # Update überschreibt die App
mkdir -p ~/.config/autostart ~/.local/share/applications
cat > ~/.config/autostart/senofo.desktop <<D
[Desktop Entry]
Type=Application
Name=Senofo Transkript
Exec=$HOME/.local/share/senofo/venv/bin/senofo
X-GNOME-Autostart-enabled=true
D
cp ~/.config/autostart/senofo.desktop ~/.local/share/applications/
echo "Fertig. Start: ~/.local/share/senofo/venv/bin/senofo (oder nach Neuanmeldung automatisch)"
