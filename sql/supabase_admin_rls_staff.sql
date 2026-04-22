-- RLS: администратор (роль «Администратор» в public.users) может читать всех пользователей и менять role_id
-- через PostgREST с JWT (Spring: apikey anon + Authorization: Bearer <access_token>).
-- Выполните в Supabase → SQL Editor.
--
-- Без рекурсии RLS: проверка роли вынесена в SECURITY DEFINER.

create or replace function public.is_admin(p_uid uuid)
returns boolean
language sql
security definer
set search_path = public
stable
as $$
  select exists (
    select 1
    from public.users u
    join public.roles r on r.id = u.role_id
    where u.id = p_uid and r.name = 'Администратор'
  );
$$;

comment on function public.is_admin(uuid) is
  'RLS: проверка администратора без рекурсии по public.users.';

grant execute on function public.is_admin(uuid) to authenticated;

drop policy if exists "Admins can read all users" on public.users;
create policy "Admins can read all users"
  on public.users
  for select
  to authenticated
  using (public.is_admin(auth.uid()));

drop policy if exists "Admins can update user roles for staff" on public.users;
create policy "Admins can update user roles for staff"
  on public.users
  for update
  to authenticated
  using (public.is_admin(auth.uid()))
  with check (public.is_admin(auth.uid()));
