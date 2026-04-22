-- Назначение менеджера на заявку и отслеживание обновления.
-- Выполните в Supabase после базовой таблицы property_applications.

alter table public.property_applications
  add column if not exists assigned_manager_id uuid null
    references public.users (id) on delete set null;

create index if not exists idx_property_applications_assigned_manager
  on public.property_applications using btree (assigned_manager_id);

alter table public.property_applications
  add column if not exists updated_at timestamp with time zone not null default now();

create or replace function public.property_applications_touch_updated_at()
returns trigger
language plpgsql
as $fn$
begin
  new.updated_at := now();
  return new;
end;
$fn$;

drop trigger if exists tr_property_applications_updated on public.property_applications;
create trigger tr_property_applications_updated
  before update on public.property_applications
  for each row
  execute procedure public.property_applications_touch_updated_at();

comment on column public.property_applications.assigned_manager_id is
  'Менеджер, взявший заявку в работу (после «Взять в работу»).';
comment on column public.property_applications.updated_at is
  'Время последнего обновления строки (триггер).';
