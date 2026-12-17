-- Bereits angewendet im Supabase-Projekt "Voicler Mobile" (Migration senofo_usage_events).
-- Nur Zähler/Metadaten, keine Texte oder Audio. RLS: jeder Nutzer sieht nur eigene Zeilen.
create table if not exists public.senofo_usage_events (
  id uuid primary key,
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  ts timestamptz not null, words integer not null check (words >= 0), seconds real not null check (seconds >= 0),
  asr text, polish text, tone text, mode text, device text, created_at timestamptz not null default now());
alter table public.senofo_usage_events enable row level security;
-- Policies: select/insert/delete nur für user_id = auth.uid()
