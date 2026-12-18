-- A lancer UNE FOIS dans Supabase > SQL Editor (remplace effacer_messages.sql)

-- 0) Droits sur les tables (corrige "permission denied for table messages")
grant usage on schema public to authenticated;
grant select, insert, update, delete on public.messages to authenticated;
grant select, insert, delete on public.groupe_messages to authenticated;
grant usage, select on all sequences in schema public to authenticated;

-- 1) Effacer les discussions (limite 150 messages)
drop policy if exists "effacer ses discussions" on public.messages;
create policy "effacer ses discussions"
  on public.messages for delete to authenticated
  using (auth.uid()::text = de::text or auth.uid()::text = a::text);

drop policy if exists "effacer le groupe" on public.groupe_messages;
create policy "effacer le groupe"
  on public.groupe_messages for delete to authenticated
  using (true);

-- 2) Envoi de photos dans les discussions (bucket public "images")
insert into storage.buckets (id, name, public)
values ('images', 'images', true)
on conflict (id) do update set public = true;

drop policy if exists "images lecture" on storage.objects;
create policy "images lecture" on storage.objects
  for select using (bucket_id = 'images');

drop policy if exists "images envoi" on storage.objects;
create policy "images envoi" on storage.objects
  for insert to authenticated with check (bucket_id = 'images');

drop policy if exists "images effacer" on storage.objects;
create policy "images effacer" on storage.objects
  for delete to authenticated using (bucket_id = 'images');
