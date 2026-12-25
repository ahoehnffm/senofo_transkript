# Änderungen

## Android 0.7.1 / Desktop 0.7.3
- Warnung, bevor ein geänderter Tonfall-Prompt gespeichert wird.
- Android: Prompt wird erst per "Änderung speichern" übernommen; "Auf Standard zurücksetzen" ist ein abgesetzter Textlink mit Rückfrage.

## Android 0.7.0 / Desktop 0.7.2
- Android: KI-Modell für Erkennung und Textpolitur wählbar (Tab Anbieter, Feld oder Liste).
- ElevenLabs: scribe_v1 (abgeschaltet) durch scribe_v2 ersetzt.

## Android 0.6.1 / Desktop 0.7.1
- Fix Wörterbuch-Sync: Ein beim Sync neu geladenes Wörterbuch wurde vom noch offenen (veralteten) Eingabefeld bzw. Einstellungsdialog überschrieben und löschte dadurch Wörter. Android zeigt gesyncte Wörter jetzt sofort an und schreibt nur bei echter Eingabe; Desktop speichert nur echte Änderungen.

## Android 0.6.0 / Desktop 0.7.0
- Wörterbuch wird mit dem Konto geräteübergreifend synchronisiert (Tabelle senofo_dict, ein Wort pro Zeile, Last-write-wins, Tombstones, offline-tauglich). Siehe DICT_SYNC.md.

## Android 0.5.0
- Einstellungen in Tabs gegliedert (Start, Icon, Anbieter, Tonfall, Konto, System); Tonfall-Buttons Neu/Duplizieren/Löschen immer sichtbar.

## Android 0.4.2
- Tonfall: Buttons "+ Neu", "Duplizieren", "Löschen" immer sichtbar direkt unter der Auswahl (Löschen nur für eigene; Standard-Tonfälle nur zurücksetzbar).

## Android 0.4.1
- Tonfall-Sync mit dem Konto (Tabelle senofo_tones, Last-write-wins, offline-tauglich, auch geänderte Standard-Tonfälle). Fix: Startabsturz durch fehlende Berechtigung ACCESS_NETWORK_STATE.

## Android 0.4.0
- Eigene Tonfälle anlegen, bearbeiten, duplizieren, löschen (Standard-Tonfälle bleiben, nur zurücksetzbar); Teil der Sicherung.

## Android 0.3.0
- Update-Funktion: "Nach Updates suchen", automatische Prüfung (nie/täglich/wöchentlich/monatlich), Installation per Button. Nur Versionsabfrage gegen das Release `android-latest`.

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
