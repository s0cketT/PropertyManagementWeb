-- RLS: администратор и менеджер видят все строки public.property_applications (список «Все» на /manager/applications).
-- Без этого при JWT срабатывает только «свой applicant» — чужие заявки не видны.
-- Выполните в Supabase SQL Editor после базовых политик на property_applications (INSERT/SELECT own).

drop policy if exists "Staff can read all property applications" on public.property_applications;

create policy "Staff can read all property applications"
  on public.property_applications
  for select
  to authenticated
  using (
    exists (
      select 1
      from public.users u
      join public.roles r on r.id = u.role_id
      where u.id = auth.uid()
        and r.name in ('Администратор', 'Менеджер')
    )
  );

comment on policy "Staff can read all property applications" on public.property_applications is
  'Панель: GET /property_applications с JWT (все заявки для сотрудников).';
