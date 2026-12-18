-- Bereits angewendet im Supabase-Projekt "Voicler Mobile" (Migration senofo_usage_events).
-- Nur Zähler/Metadaten, keine Texte oder Audio. RLS: jeder Nutzer sieht nur eigene Zeilen.
create table if not exists public.senofo_usage_events (
  id uuid primary key,
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  ts timestamptz not null, words integer not null check (words >= 0), seconds real not null check (seconds >= 0),
  asr text, polish text, tone text, mode text, device text, created_at timestamptz not null default now());
alter table public.senofo_usage_events enable row level security;
-- Policies: select/insert/delete nur für user_id = auth.uid()

-- Tonfall-Sync (Migration senofo_tones, bereits angewendet). Ein Konto = eine Menge Tonfälle.
-- Mitgelieferte Tonfälle: Zeile = Override; deleted=true = zurück auf Standard. Eigene: deleted=true = gelöscht (Tombstone).
create table if not exists public.senofo_tones (
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  name text not null check (char_length(name) between 1 and 80),
  prompt text not null default '' check (char_length(prompt) <= 4000),
  deleted boolean not null default false,
  updated_at timestamptz not null default now(),
  primary key (user_id, name));
alter table public.senofo_tones enable row level security;
-- Policies select/insert/update/delete: nur user_id = auth.uid() (Rolle authenticated).
-- Trigger senofo_tones_lww: Update mit updated_at <= bestehendem Wert wird still ignoriert (last-write-wins).

-- Wörterbuch-Sync (Migration senofo_dict, bereits angewendet). Eine Zeile je Wort; deleted=true = gelöscht (Tombstone).
create table if not exists public.senofo_dict (
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  word text not null check (char_length(word) between 1 and 100),
  deleted boolean not null default false,
  updated_at timestamptz not null default now(),
  primary key (user_id, word));
alter table public.senofo_dict enable row level security;
-- Policies select/insert/update/delete: nur user_id = auth.uid() (Rolle authenticated).
-- Trigger senofo_dict_lww: Update mit updated_at <= bestehendem Wert wird still ignoriert (last-write-wins).
