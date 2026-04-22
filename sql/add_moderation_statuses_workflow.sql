-- Статусы жизненного цикла заявки на объект (property_applications).
-- «На модерации» и др. уже есть; добавляем «В работе» и «Выполнена».

insert into public.moderation_statuses (name)
values ('В работе'), ('Выполнена')
on conflict (name) do nothing;
