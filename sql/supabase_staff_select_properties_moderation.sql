-- RLS: администратор и менеджер видят все строки public.properties (в т.ч. «На модерации») при запросе с JWT.
-- Без этого очередь модерации в Spring (apikey anon + Bearer access_token) пустая: гости видят только «Одобрено».
-- Выполните в Supabase → SQL Editor после sql/supabase_staff_update_properties_moderation.sql.

drop policy if exists "Staff can read all properties for moderation" on public.properties;

create policy "Staff can read all properties for moderation"
  on public.properties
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

comment on policy "Staff can read all properties for moderation" on public.properties is
  'Панель: список объектов на модерации (SELECT с JWT).';
