-- Alarme Aqui — base compartilhada de perigos (Supabase)
-- Passo único: criar um projeto novo no Supabase (ex.: "alarme-aqui"),
-- abrir SQL Editor, colar este arquivo inteiro e rodar.
-- Depois, em Project Settings > API, copiar a URL do projeto e a
-- chave pública "anon" e colar no app em Perigos > Base compartilhada
-- (ou gravar como secrets SUPABASE_URL / SUPABASE_ANON_KEY no GitHub
-- para já vir embutido nas próximas versões).
-- A chave de serviço (service_role) NUNCA vai no app nem no repositório.

create extension if not exists pgcrypto;

create table if not exists public.shared_dangers (
    id uuid primary key default gen_random_uuid(),
    category text not null check (category in
        ('TRECHO_RUIM','BURACO','ALAGAMENTO','ACIDENTE','ASSALTO_RISCO','OUTRO')),
    name text not null default '' check (char_length(name) <= 80),
    note text not null default '' check (char_length(note) <= 120),
    latitude double precision not null check (latitude between -90 and 90),
    longitude double precision not null check (longitude between -180 and 180),
    radius_meters double precision not null default 1000
        check (radius_meters between 100 and 10000),
    -- Hash aleatório do aparelho: só para limite diário. Não identifica
    -- a pessoa e nunca é devolvido nas leituras do app.
    device_hash text not null check (char_length(device_hash) between 16 and 128),
    confirmations integer not null default 0,
    reports integer not null default 0,
    created_at timestamptz not null default now(),
    last_confirmed_at timestamptz not null default now()
);

create index if not exists shared_dangers_lat_lng_idx
    on public.shared_dangers (latitude, longitude);
create index if not exists shared_dangers_device_day_idx
    on public.shared_dangers (device_hash, created_at);

-- Um voto por aparelho por perigo.
create table if not exists public.danger_votes (
    danger_id uuid not null references public.shared_dangers(id) on delete cascade,
    device_hash text not null,
    vote text not null check (vote in ('confirm','report')),
    created_at timestamptz not null default now(),
    primary key (danger_id, device_hash)
);

-- device_hash nunca é legível pela chave pública: só as colunas do mapa.
revoke all on public.shared_dangers from anon, authenticated;
grant select (id, category, name, note, latitude, longitude,
              radius_meters, confirmations, reports,
              created_at, last_confirmed_at)
    on public.shared_dangers to anon, authenticated;
grant insert (category, name, note, latitude, longitude,
              radius_meters, device_hash)
    on public.shared_dangers to anon, authenticated;
revoke all on public.danger_votes from anon, authenticated;

alter table public.shared_dangers enable row level security;
alter table public.danger_votes enable row level security;

-- Leitura pública dos perigos (sem device_hash nas colunas pedidas pelo app).
drop policy if exists "leitura publica" on public.shared_dangers;
create policy "leitura publica" on public.shared_dangers
    for select to anon, authenticated using (true);

-- Inserção anônima controlada: limite de 10 marcações/dia por aparelho.
drop policy if exists "inserir perigo" on public.shared_dangers;
create policy "inserir perigo" on public.shared_dangers
    for insert to anon, authenticated
    with check (
        (select count(*) from public.shared_dangers d
         where d.device_hash = shared_dangers.device_hash
           and d.created_at >= date_trunc('day', now())) < 10
    );

-- Ninguém apaga nem edita perigo dos outros (sem policy de update/delete).
-- Votos só entram pelas funções abaixo; a tabela de votos não é legível.
drop policy if exists "votos fechados" on public.danger_votes;
-- (nenhuma policy = anon não lê nem escreve direto)

create or replace function public.confirm_danger(p_danger_id uuid, p_device_hash text)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    insert into public.danger_votes (danger_id, device_hash, vote)
    values (p_danger_id, p_device_hash, 'confirm')
    on conflict (danger_id, device_hash) do nothing;
    if found then
        update public.shared_dangers
           set confirmations = confirmations + 1,
               last_confirmed_at = now()
         where id = p_danger_id;
    end if;
end;
$$;

create or replace function public.report_danger(p_danger_id uuid, p_device_hash text)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    insert into public.danger_votes (danger_id, device_hash, vote)
    values (p_danger_id, p_device_hash, 'report')
    on conflict (danger_id, device_hash) do nothing;
    if found then
        update public.shared_dangers
           set reports = reports + 1
         where id = p_danger_id;
    end if;
end;
$$;

revoke all on function public.confirm_danger(uuid, text) from public;
revoke all on function public.report_danger(uuid, text) from public;
grant execute on function public.confirm_danger(uuid, text) to anon, authenticated;
grant execute on function public.report_danger(uuid, text) to anon, authenticated;

-- Expiração é aplicada no app (acidente 12 h, alagamento 3 dias,
-- demais 30 dias sem confirmação). Limpeza opcional no servidor:
-- delete from public.shared_dangers
--  where last_confirmed_at < now() - interval '45 days';
