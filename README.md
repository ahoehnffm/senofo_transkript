# Senofo Transkript – Linux (X11)

Hotkey halten, sprechen, loslassen: Text steht am Cursor (Strg+Alt+Leertaste, konfigurierbar).

## Installation
`./install.sh` (Linux Mint, X11). Danach `senofo` starten; beim ersten Start öffnen sich die Einstellungen.
Erste Erkennung lädt das Whisper-Modell (base, ~140 MB; "small" ist auf schwachen Rechnern zu langsam) einmalig.

## Funktionen (Pflichtenheft Phase 1, Linux)
F1–F3, F4 lokal faster-whisper (base, int8, de, VAD), F5/F21/F23 ElevenLabs Scribe / Mistral Voxtral wählbar mit lokalem Ausweichen,
F6/F7 Politur per Mistral oder Claude mit Tonfällen (eigene anlegen, bearbeiten, löschen; Standard-Tonfälle zurücksetzbar), F8 Rohtext-Hotkey, F9 Einfügen via Zwischenablage + Strg+V
(Terminals: Strg+Umschalt+V, alter Inhalt wird wiederhergestellt), F10 Wörterbuch, F12 lokaler Verlauf, F13/F22 Einstellungen + Key-Test,
F19 Ergebnis landet bei Fehler in der Zwischenablage, F20 „Nur lokal“, F26–F31 modernes Design (hell/dunkel), Overlay mit Pegel und Zeit, Tray mit Menü, Töne.

## Entscheidungen (Empfehlungen des Pflichtenhefts)
E1 nur X11 · E2 eigene API-Keys (Schlüsselbund, ersatzweise Umgebungsvariablen ELEVENLABS_API_KEY / MISTRAL_API_KEY / ANTHROPIC_API_KEY) ·
E3 Python + Qt (PySide6) · E7 Halten · E9 kein Audio gespeichert · E5/E6 Phase 0 (Vergleich, Budget) offen.
Standardmodelle: mistral-small-latest, claude-haiku-5-5 (in Einstellungen änderbar).

## Offen / nicht in dieser Version
F11 Sprachbefehle, F24 Anbieter je Profil, F32 Assistent (stattdessen Einstellungen beim ersten Start), ElevenLabs als Politur-Anbieter
(keine einfache LLM-API), Konto/Statistik (Phase 3). Hotkey-Eingabe ist Text (Format `<ctrl>+<alt>+space`).
Nicht getestet im Livebetrieb: echtes Mikrofon, Hotkey unter echtem X11, Einfügen (hier kein Desktop); Tests: `pytest` (10 grün).

## Konto + Statistik (v0.3)
Tray → „Konto …“ (optional: Registrieren/Anmelden/Passwort vergessen) und „Statistik …“ (Wörter heute/Woche/Monat/gesamt, Diagramm).
Ohne Konto zählt nur dieses Gerät, offline. Beim Anmelden werden bisher anonyme Zähler dem Konto zugeordnet und mit Supabase synchronisiert
(Tabelle `senofo_usage_events`, RLS, nur Zahlen). Statistik zeigt mit Konto alle Geräte. Passwort wird nie gespeichert, nur das Refresh-Token.

## Updates
Tray → „Nach Updates suchen …“ oder automatisch (Einstellungen → Updates: nie/täglich/wöchentlich/monatlich, Standard wöchentlich). Es wird nur die Versionsnummer im GitHub-Repo abgefragt. Bei privatem Repo in den Einstellungen einen GitHub-Token (nur Leserecht) eintragen. Installation per pip in die App-venv; Einstellungen und Keys bleiben erhalten.

## Android
Eigene App im Ordner [`android/`](android/README.md) (APK: Release `android-latest`). Änderungen: [CHANGELOG.md](CHANGELOG.md).
