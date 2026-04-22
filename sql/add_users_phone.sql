-- Телефон в public.users: NOT NULL. Временно для всех: +375297977666 (и default для новых строк).
-- Выполните в Supabase → SQL Editor.

alter table public.users
  add column if not exists phone character varying(32) null;

update public.users set phone = '+375297977666';

alter table public.users
  alter column phone set default '+375297977666',
  alter column phone set not null;

comment on column public.users.phone is 'Телефон (контакт). Временно default +375297977666; заменить при необходимости.';
