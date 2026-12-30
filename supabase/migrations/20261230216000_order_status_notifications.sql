create or replace function public.notify_order_status_change()
returns trigger
language plpgsql
security definer
set search_path = public, pg_temp
as $$
begin
  if new.status is distinct from old.status then
    insert into public.notifications(user_id, kind, title, body, data)
    values
      (new.buyer_id, 'order_update', 'Order ' || replace(new.status, '_', ' '), new.listing_title,
       jsonb_build_object('order_id', new.id, 'status', new.status)),
      (new.seller_id, 'order_update', 'Order ' || replace(new.status, '_', ' '), new.listing_title,
       jsonb_build_object('order_id', new.id, 'status', new.status));
  end if;
  return new;
end;
$$;

drop trigger if exists orders_notify_status_change on public.orders;
create trigger orders_notify_status_change after update of status on public.orders
for each row execute function public.notify_order_status_change();

revoke all on function public.notify_order_status_change() from public, anon, authenticated;