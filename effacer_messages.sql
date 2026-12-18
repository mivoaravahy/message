-- A lancer une fois dans Supabase > SQL Editor
-- Autorise l'effacement des discussions (limite 150 messages) depuis l'application.

drop policy if exists "effacer ses discussions" on public.messages;
create policy "effacer ses discussions"
  on public.messages for delete to authenticated
  using (auth.uid()::text = de::text or auth.uid()::text = a::text);

drop policy if exists "effacer le groupe" on public.groupe_messages;
create policy "effacer le groupe"
  on public.groupe_messages for delete to authenticated
  using (true);
