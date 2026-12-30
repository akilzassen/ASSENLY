create or replace function public.guard_trade_offer_update()
returns trigger
language plpgsql
security invoker
set search_path = public, pg_temp
as $$
declare v_uid uuid := auth.uid();
begin
  if new.listing_id is distinct from old.listing_id
     or new.proposer_id is distinct from old.proposer_id
     or new.owner_id is distinct from old.owner_id
     or new.offered_listing_id is distinct from old.offered_listing_id
     or new.cash_adjustment_pence is distinct from old.cash_adjustment_pence
     or new.message is distinct from old.message
     or new.created_at is distinct from old.created_at then
    raise exception 'Trade offer details cannot be changed after submission.';
  end if;

  if v_uid = old.owner_id and old.status = 'pending' and new.status in ('accepted','declined') then
    new.updated_at := now();
    return new;
  elsif v_uid = old.proposer_id and old.status = 'pending' and new.status = 'withdrawn' then
    new.updated_at := now();
    return new;
  else
    raise exception 'You cannot make that change to this trade offer.';
  end if;
end;
$$;

create or replace function public.guard_service_booking_update()
returns trigger
language plpgsql
security invoker
set search_path = public, pg_temp
as $$
declare v_uid uuid := auth.uid();
begin
  if new.listing_id is distinct from old.listing_id
     or new.customer_id is distinct from old.customer_id
     or new.provider_id is distinct from old.provider_id
     or new.requested_for is distinct from old.requested_for
     or new.customer_message is distinct from old.customer_message
     or new.created_at is distinct from old.created_at then
    raise exception 'Booking request details cannot be changed after submission.';
  end if;

  if v_uid = old.provider_id and old.status = 'requested' and new.status in ('accepted','declined') then
    new.updated_at := now();
    return new;
  elsif v_uid = old.customer_id and old.status in ('requested','accepted') and new.status = 'cancelled' then
    if new.agreed_price_pence is distinct from old.agreed_price_pence then
      raise exception 'Only the provider can set the agreed price.';
    end if;
    new.updated_at := now();
    return new;
  elsif v_uid = old.provider_id and old.status = 'accepted' and new.status = 'completed' then
    new.updated_at := now();
    return new;
  else
    raise exception 'You cannot make that change to this booking.';
  end if;
end;
$$;

drop trigger if exists trade_offer_update_guard on public.trade_offers;
create trigger trade_offer_update_guard before update on public.trade_offers
for each row execute function public.guard_trade_offer_update();

drop trigger if exists service_booking_update_guard on public.service_bookings;
create trigger service_booking_update_guard before update on public.service_bookings
for each row execute function public.guard_service_booking_update();

revoke all on function public.guard_trade_offer_update() from public, anon, authenticated;
revoke all on function public.guard_service_booking_update() from public, anon, authenticated;