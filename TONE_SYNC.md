# Tonfall-Sync (Schnittstelle)

Supabase-Projekt "Voicler Mobile". Gleiche Anmeldung wie Statistik (`Authorization: Bearer <access_token>`, `apikey: <publishable key>`). Tabelle `public.senofo_tones`, RLS: nur eigene Zeilen.

| Spalte | Typ | Bedeutung |
|---|---|---|
| user_id | uuid | Default `auth.uid()`, nicht mitsenden nötig |
| name | text (1-80) | Name des Tonfalls, Schlüssel zusammen mit user_id |
| prompt | text (≤4000) | Prompt-Text (bei `deleted=true` leer) |
| deleted | bool | Eigener Tonfall: gelöscht (Tombstone). Mitgelieferter (neutral, formell, freundlich, knapp, locker, marketing): **zurück auf Standard** |
| updated_at | timestamptz | Zeitstempel der Änderung, vom Client gesetzt (UTC, ms) |

Mitgelieferte Tonfälle stehen nur dann in der Tabelle, wenn der Nutzer sie geändert oder zurückgesetzt hat (Override). Umbenennen = alter Name `deleted=true` + neuer Name neue Zeile.

## Regeln (Client)
1. Nur bei angemeldetem Konto syncen. Offline: lokal weiterarbeiten, Änderungen als "dirty" merken, später hochladen.
2. Lokal pro Tonfall `t` (ms der letzten Änderung), `deleted`, `dirty` speichern.
3. Sync = erst **Pull** (alle Zeilen), dann einmischen: Remote gewinnt nur, wenn `remote.updated_at > lokal.t`. Sonst lokal behalten (und hochladen, falls dirty).
4. Danach alle dirty-Einträge per **Upsert** hochladen, dann dirty=false (nur wenn `t` sich zwischenzeitlich nicht geändert hat).
5. Der Server ignoriert Updates mit `updated_at <=` bestehendem Wert (Trigger `senofo_tones_lww`), ältere Geräte können neuere Daten nie überschreiben.
6. Beim ersten Sync (oder Kontowechsel) vorhandene eigene/geänderte Tonfälle mit `t=0` als dirty markieren: Remote-Stand gewinnt, Unbekanntes wird hochgeladen.
7. Tombstones nie löschen. Remote-Tombstone auf Standard-Tonfall: Standardtext einsetzen.
8. Aktiver Tonfall wird nicht synchronisiert (geräteabhängig). Fehlt der aktive Tonfall nach dem Merge → "neutral".

## REST-Beispiele
```
BASE=https://wnulalmkpvrusromhesv.supabase.co

# Pull
GET  $BASE/rest/v1/senofo_tones?select=name,prompt,deleted,updated_at
     apikey: <publishable key>   Authorization: Bearer <access_token>

# Upsert (mehrere Zeilen möglich)
POST $BASE/rest/v1/senofo_tones?on_conflict=user_id,name
     Prefer: resolution=merge-duplicates,return=minimal
     Content-Type: application/json
     [{"name":"Mein Ton","prompt":"Kurz und trocken.","deleted":false,"updated_at":"2026-12-18T10:40:00.123Z"},
      {"name":"formell","prompt":"","deleted":true,"updated_at":"2026-12-18T10:41:00.000Z"}]
```
Antwort 201 (auch wenn der Server eine ältere Zeile ignoriert hat). Referenz-Implementierung: `senofo/tonesync.py`.
