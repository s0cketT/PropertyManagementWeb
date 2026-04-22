-- RLS: менеджер/администратор могут обновлять заявки (назначение, статус, комментарий).
-- Выполните в Supabase после sql/supabase_staff_select_property_applications.sql.

drop policy if exists "Staff can update property applications" on public.property_applications;

create policy "Staff can update property applications"
  on public.property_applications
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

comment on policy "Staff can update property applications" on public.property_applications is
  'Панель: PATCH assigned_manager_id, moderation_status_id, manager_comment (JWT staff).';
