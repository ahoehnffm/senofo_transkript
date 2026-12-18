# Wörterbuch-Sync (Schnittstelle)

Wie `TONE_SYNC.md` (gleiche Anmeldung, gleiche Regeln: nur mit Konto, Pull → Merge nach `updated_at` → Upsert der dirty-Einträge, Tombstones bleiben, Server-Trigger `senofo_dict_lww`). Tabelle `public.senofo_dict`, RLS: nur eigene Zeilen.

| Spalte | Typ | Bedeutung |
|---|---|---|
| user_id | uuid | Default `auth.uid()` |
| word | text (1-100) | Ein Wörterbucheintrag (Groß-/Kleinschreibung zählt), Schlüssel mit user_id |
| deleted | bool | Tombstone: Wort wurde gelöscht |
| updated_at | timestamptz | Änderungszeit, vom Client gesetzt (UTC, ms) |

Lokal je Wort `{t, deleted, dirty}`. Erster Sync/Kontowechsel: vorhandene Wörter mit `t=0` dirty (Remote gewinnt, Unbekanntes wird hochgeladen).

```
GET  $BASE/rest/v1/senofo_dict?select=word,deleted,updated_at&limit=5000
POST $BASE/rest/v1/senofo_dict?on_conflict=user_id,word   Prefer: resolution=merge-duplicates,return=minimal
     [{"word":"Senofo","deleted":false,"updated_at":"2026-12-18T10:40:00.123Z"}]
```
Referenz: `senofo/dictsync.py` (Desktop), `Cloud.syncDict()` (Android).
