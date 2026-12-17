#!/usr/bin/env bash
# Entfernt die App. Einstellungen (~/.config/senofo) und Keys bleiben; mit --purge werden sie auch gelöscht.
pkill -f "senofo/venv/bin/senofo" 2>/dev/null
if [ "$1" = "--purge" ]; then
  ~/.local/share/senofo/venv/bin/python -c "import keyring;[keyring.delete_password('senofo-transkript',p) for p in ('elevenlabs','mistral','claude')]" 2>/dev/null || true
  rm -rf ~/.config/senofo
fi
rm -rf ~/.local/share/senofo ~/.config/autostart/senofo.desktop ~/.local/share/applications/senofo.desktop
echo "Entfernt."
