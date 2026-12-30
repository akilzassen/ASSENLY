create index if not exists service_bookings_listing_id_idx on public.service_bookings(listing_id);
create index if not exists trade_offers_listing_id_idx on public.trade_offers(listing_id);
create index if not exists trade_offers_offered_listing_id_idx on public.trade_offers(offered_listing_id);