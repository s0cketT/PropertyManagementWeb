-- Миграция: убрать staff_users, назначение менеджера — на public.users (тот же UUID, что auth.users).
-- Выполните в Supabase SQL Editor, если ранее создавали staff_users.

alter table public.property_applications
  drop constraint if exists property_applications_assigned_manager_id_fkey;

drop table if exists public.staff_users cascade;

alter table public.property_applications
  add constraint property_applications_assigned_manager_id_fkey
  foreign key (assigned_manager_id) references public.users (id) on delete set null;
