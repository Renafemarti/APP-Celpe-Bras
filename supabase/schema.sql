create table if not exists public.evaluations (
    id          bigint generated always as identity primary key,
    user_id     uuid    not null references auth.users (id) on delete cascade,
    created_ms  bigint  not null default (extract(epoch from now()) * 1000)::bigint,
    nota_final  numeric,
    report      jsonb   not null
);

create index if not exists evaluations_user_idx on public.evaluations (user_id, created_ms desc);

alter table public.evaluations enable row level security;

drop policy if exists "ler as proprias avaliacoes" on public.evaluations;
create policy "ler as proprias avaliacoes"
    on public.evaluations for select
    using (auth.uid() = user_id);