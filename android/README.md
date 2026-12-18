# Senofo Transkript – Android

Schwebendes Diktier-Icon: **gedrückt halten = aufnehmen, loslassen = Text erkennen, optional glätten und automatisch ins fokussierte Feld einfügen.**
Kotlin, nativ, ohne Compose und ohne Fremdbibliotheken (nur androidx core + security-crypto). Min-SDK 26.

## Installation / Update
APK laden: <https://github.com/ahoehnffm/senofo_transkript/releases/download/android-latest/senofo-transkript.apk> (wird bei jedem Build aktualisiert), installieren
(oder `adb install -r senofo-transkript.apk`). Updates lassen sich direkt über die vorhandene App installieren, Keys und Einstellungen bleiben erhalten.
Einrichtung in der App: 1 Mikrofon, 2 „Über anderen Apps einblenden“, 3 Bedienungshilfe (zum Einfügen), dann Keys eintragen und das Icon aktivieren.

## Funktionen
- Icon verschiebbar; Größe, Sichtbarkeit und Farben (bereit/Aufnahme/Verarbeitung/Erfolg) einstellbar; hell/dunkel nach System.
- Erkennung: ElevenLabs Scribe oder Mistral Voxtral. Politur: Mistral, Claude oder aus; Tonfall-Profile, Wörterbuch.
- Einfügen: ab Android 13 direkt über die Tastatur-Eingabeverbindung (Bedienungshilfe, auch in WebViews); sonst Direkteintrag, dann Zwischenablage + Einfügen.
- API-Keys verschlüsselt (Android Keystore). Sicherung/Wiederherstellung von Einstellungen + Keys als passwortverschlüsselte Datei.
- Konto (Supabase, dasselbe wie Desktop) und Statistik (nur Zahlen, nie Texte) über alle Geräte; Anzeige mit Balkendiagramm.
- Diagnose (Ablaufprotokoll, Abstürze) hinter einem Schalter, standardmäßig aus.

## Build
- **CI (empfohlen):** GitHub-Action „Android APK“ baut bei jedem Push auf `android/**` und aktualisiert das Release `android-latest`.
- **Lokal, ressourcenschonend:** `android/build.sh [install]` (1 Worker, 1 GB, ohne Android Studio; Android-SDK in `~/Android/Sdk`).

## Signatur
Ein fester Debug-Schlüssel (`android/senofo-debug.jks`) liegt bewusst im Repo, damit Updates ohne Deinstallation möglich sind. Er ist **kein Geheimnis**
und nur für selbst installierte Builds gedacht. Optional überschreibbar per Env `SIGNING_KEYSTORE` / `SIGNING_PASSWORD` (bzw. Secrets `SIGNING_KEYSTORE_B64` / `SIGNING_PASSWORD`).
Der Supabase-„Publishable“-Key im Code ist öffentlich vorgesehen (Zugriff regelt RLS).
