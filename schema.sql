-- Ampiasao ao amin'ny Supabase > SQL Editor (Run)

create table public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  tel text not null unique check (tel ~ '^03[23478][0-9]{7}$'),
  nom text not null check (char_length(nom) between 1 and 20),
  created_at timestamptz not null default now()
);

create table public.messages (
  id bigint generated always as identity primary key,
  de uuid not null default auth.uid() references public.profiles(id) on delete cascade,
  a uuid not null references public.profiles(id) on delete cascade,
  texte text not null check (char_length(texte) between 1 and 2000),
  created_at timestamptz not null default now()
);
create index messages_de_a_idx on public.messages (de, a, created_at);
create index messages_a_idx on public.messages (a, created_at);

alter table public.profiles enable row level security;
alter table public.messages enable row level security;

-- Ny mpikambana miditra ihany no mahita ny lisitry ny mpikambana
create policy "profiles_select" on public.profiles for select to authenticated using (true);
create policy "profiles_insert_own" on public.profiles for insert to authenticated with check (id = auth.uid());
create policy "profiles_update_own" on public.profiles for update to authenticated using (id = auth.uid()) with check (id = auth.uid());

-- Ny hafatra dia hita ihany 'zay mandefa sy 'zay mahazo azy
create policy "messages_select_mine" on public.messages for select to authenticated using (auth.uid() in (de, a));
create policy "messages_insert_from_me" on public.messages for insert to authenticated with check (de = auth.uid());

-- Hafatra eo no ho eo (realtime)
alter publication supabase_realtime add table public.messages;
