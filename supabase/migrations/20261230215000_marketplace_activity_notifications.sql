create or replace function public.notify_message_participants()
returns trigger
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare member record;
begin
  for member in
    select user_id from public.conversation_members
    where conversation_id = new.conversation_id and user_id <> new.sender_id
  loop
    insert into public.notifications(user_id, kind, title, body, data)
    values (
      member.user_id,
      'message',
      'New marketplace message',
      left(new.body, 180),
      jsonb_build_object('conversation_id', new.conversation_id, 'message_id', new.id)
    );
  end loop;
  return new;
end;
$$;

create or replace function public.notify_trade_offer_participants()
returns trigger
language plpgsql
security definer
set search_path = public, pg_temp
as $$
begin
  if tg_op = 'INSERT' then
    insert into public.notifications(user_id, kind, title, body, data)
    values (new.owner_id, 'trade_offer', 'New trade offer', left(new.message, 180),
      jsonb_build_object('offer_id', new.id, 'listing_id', new.listing_id));
  elsif new.status is distinct from old.status then
    insert into public.notifications(user_id, kind, title, body, data)
    values (new.proposer_id, 'trade_offer_update', 'Trade offer ' || new.status, '',
      jsonb_build_object('offer_id', new.id, 'listing_id', new.listing_id, 'status', new.status));
  end if;
  return new;
end;
$$;

create or replace function public.notify_service_booking_participants()
returns trigger
language plpgsql
security definer
set search_path = public, pg_temp
as $$
begin
  if tg_op = 'INSERT' then
    insert into public.notifications(user_id, kind, title, body, data)
    values (new.provider_id, 'service_booking', 'New service request', left(new.customer_message, 180),
      jsonb_build_object('booking_id', new.id, 'listing_id', new.listing_id));
  elsif new.status is distinct from old.status then
    insert into public.notifications(user_id, kind, title, body, data)
    values (new.customer_id, 'service_booking_update', 'Service request ' || new.status, '',
      jsonb_build_object('booking_id', new.id, 'listing_id', new.listing_id, 'status', new.status));
  end if;
  return new;
end;
$$;

drop trigger if exists messages_notify_participants on public.messages;
create trigger messages_notify_participants after insert on public.messages
for each row execute function public.notify_message_participants();

drop trigger if exists trade_offers_notify_participants on public.trade_offers;
create trigger trade_offers_notify_participants after insert or update on public.trade_offers
for each row execute function public.notify_trade_offer_participants();

drop trigger if exists service_bookings_notify_participants on public.service_bookings;
create trigger service_bookings_notify_participants after insert or update on public.service_bookings
for each row execute function public.notify_service_booking_participants();

revoke all on function public.notify_message_participants() from public, anon, authenticated;
revoke all on function public.notify_trade_offer_participants() from public, anon, authenticated;
revoke all on function public.notify_service_booking_participants() from public, anon, authenticated;