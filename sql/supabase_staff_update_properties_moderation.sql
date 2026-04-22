-- RLS: менеджеры и администраторы могут обновлять объекты (в т.ч. moderation_status_id) с JWT из Spring-панели.
-- Выполните в Supabase SQL Editor после входа через Auth (роль authenticated).

drop policy if exists "Staff can update properties for moderation" on public.properties;

create policy "Staff can update properties for moderation"
  on public.properties
  for update
  to authenticated
  using (
    exists (
      select 1
      from public.users u
      join public.roles r on r.id = u.role_id
      where u.id = auth.uid()
        and r.name in ('Администратор', 'Менеджер')
    )
  )
  with check (
    exists (
      select 1
      from public.users u
      join public.roles r on r.id = u.role_id
      where u.id = auth.uid()
        and r.name in ('Администратор', 'Менеджер')
    )
  );

comment on policy "Staff can update properties for moderation" on public.properties is
  'Панель: PATCH moderation_status_id с JWT пользователя (без service_role).';
