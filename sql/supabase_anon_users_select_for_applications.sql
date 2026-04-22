-- Чтение профилей владельца и заявителя при запросах с anon-ключом (Spring / PostgREST).
-- ВАЖНО: нельзя писать EXISTS (select ... properties ...) прямо в USING политики на users —
-- получается рекурсия RLS (users ↔ properties ↔ …) и PostgREST отвечает HTTP 500.
-- Обход: функция SECURITY DEFINER читает связанные таблицы без повторного входа в политику на users.
--
-- Выполнить в Supabase → SQL Editor целиком.

drop policy if exists "anon read users linked to properties and applications" on public.users;

drop function if exists public.user_is_visible_to_anon(uuid);

create or replace function public.user_is_visible_to_anon(p_user_id uuid)
returns boolean
language sql
security definer
set search_path = public
stable
as $$
  select exists (
    select 1 from public.properties p where p.owner_id = p_user_id
  )
  or exists (
    select 1 from public.property_applications pa where pa.applicant_id = p_user_id
  );
$$;

comment on function public.user_is_visible_to_anon(uuid) is
  'Для RLS: anon может читать строку users, если пользователь — владелец объекта или участник заявки.';

grant execute on function public.user_is_visible_to_anon(uuid) to anon;

alter table public.users enable row level security;

create policy "anon read users linked to properties and applications"
  on public.users
  for select
  to anon
  using (public.user_is_visible_to_anon(id));
