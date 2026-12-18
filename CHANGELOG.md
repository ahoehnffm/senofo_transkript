# Änderungen

## Linux 0.6.0
- Tonfälle (eigene, geänderte, gelöschte) werden pro Konto geräteübergreifend synchronisiert (Tabelle senofo_tones, last-write-wins, offline-tauglich). Schnittstelle: TONE_SYNC.md.

## Linux 0.5.0
- Eigene Tonfälle anlegen, umbenennen, bearbeiten und löschen (Einstellungen > Tonfall). Prompt eingeklappt. Mitgelieferte Tonfälle bleiben erhalten und sind zurücksetzbar.

## Android 0.2.1
- Tonfall-Prompt einsehen und ändern (eingeklappt), pro Tonfall speicherbar, Zurücksetzen auf Standard.

## Android 0.2.0
- Schwebendes Diktier-Icon, Aufnahme beim Halten, Einfügen per Bedienungshilfe/Eingabeverbindung (auch WebViews).
- Anbieter ElevenLabs/Mistral (Erkennung), Mistral/Claude (Politur), Verbindungstest mit Klartext-Fehlern.
- Konto + gemeinsame Statistik mit der Desktop-App; Statistik-Ansicht.
- Modernes Design (Karten, hell/dunkel), frei wählbare Icon-Farben, verschlüsselte Sicherung, fester Signing-Key, CI-Build + Release `android-latest`.

## Linux 0.4.0
- Update-Funktion (Tray, automatische Prüfung).

## Linux 0.3.x
- Konto, Statistik, Whisper-Standard `base`.
