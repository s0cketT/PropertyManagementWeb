-- Пересоздание триггера профиля после появления public.users.phone:
-- phone берётся из DEFAULT таблицы (без литерала в триггере).
-- Выполните в Supabase → SQL Editor.

drop trigger if exists on_auth_user_confirmed on auth.users;

drop function if exists public.handle_confirmed_user();

create function public.handle_confirmed_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
  v_name text;
  v_seller_type text;
  v_seller_type_id int;
begin
  if new.email_confirmed_at is not null then

    v_name := new.raw_user_meta_data->>'first_name';
    v_seller_type := new.raw_user_meta_data->>'seller_type';

    select id into v_seller_type_id
    from public.seller_types
    where name = v_seller_type
    limit 1;

    insert into public.users (
      id,
      name,
      email,
      phone,
      seller_type_id
    )
    values (
      new.id,
      v_name,
      new.email,
      default,
      v_seller_type_id
    )
    on conflict (id) do nothing;

  end if;

  return new;
end;
$$;

create trigger on_auth_user_confirmed
after update on auth.users
for each row
when (old.email_confirmed_at is null and new.email_confirmed_at is not null)
execute function public.handle_confirmed_user();
