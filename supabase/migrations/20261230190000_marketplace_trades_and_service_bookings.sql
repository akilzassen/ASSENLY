create table if not exists public.trade_offers (
  id uuid primary key default gen_random_uuid(),
  listing_id uuid not null references public.listings(id) on delete cascade,
  proposer_id uuid not null references public.profiles(id) on delete cascade,
  owner_id uuid not null references public.profiles(id) on delete cascade,
  offered_listing_id uuid references public.listings(id) on delete set null,
  cash_adjustment_pence integer not null default 0 check (cash_adjustment_pence >= 0),
  message text not null default '' check (char_length(message) <= 2000),
  status text not null default 'pending' check (status in ('pending','accepted','declined','withdrawn','completed')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check (proposer_id <> owner_id)
);
create index if not exists trade_offers_owner_idx on public.trade_offers(owner_id,status,created_at desc);
create index if not exists trade_offers_proposer_idx on public.trade_offers(proposer_id,created_at desc);
alter table public.trade_offers enable row level security;
create policy "Trade participants read offers" on public.trade_offers for select using (auth.uid() = proposer_id or auth.uid() = owner_id);
create policy "Users propose trades on active swap listings" on public.trade_offers for insert
with check (auth.uid() = proposer_id and proposer_id <> owner_id and status = 'pending'
 and exists (select 1 from public.listings l where l.id = listing_id and l.seller_id = owner_id and l.listing_type = 'swap' and l.status = 'active')
 and (offered_listing_id is null or exists (select 1 from public.listings o where o.id = offered_listing_id and o.seller_id = proposer_id and o.status = 'active')));
create policy "Trade participants update offers" on public.trade_offers for update using (auth.uid() = proposer_id or auth.uid() = owner_id) with check (auth.uid() = proposer_id or auth.uid() = owner_id);

create table if not exists public.service_bookings (
  id uuid primary key default gen_random_uuid(),
  listing_id uuid not null references public.listings(id) on delete cascade,
  customer_id uuid not null references public.profiles(id) on delete cascade,
  provider_id uuid not null references public.profiles(id) on delete cascade,
  requested_for timestamptz,
  customer_message text not null default '' check (char_length(customer_message) <= 2000),
  agreed_price_pence integer check (agreed_price_pence is null or agreed_price_pence >= 0),
  status text not null default 'requested' check (status in ('requested','accepted','declined','cancelled','completed')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check (customer_id <> provider_id)
);
create index if not exists service_bookings_provider_idx on public.service_bookings(provider_id,status,created_at desc);
create index if not exists service_bookings_customer_idx on public.service_bookings(customer_id,created_at desc);
alter table public.service_bookings enable row level security;
create policy "Booking participants read bookings" on public.service_bookings for select using (auth.uid() = customer_id or auth.uid() = provider_id);
create policy "Customers request active services" on public.service_bookings for insert
with check (auth.uid() = customer_id and customer_id <> provider_id and status = 'requested'
 and exists (select 1 from public.listings l where l.id = listing_id and l.seller_id = provider_id and l.listing_type = 'service' and l.status = 'active'));
create policy "Booking participants update bookings" on public.service_bookings for update using (auth.uid() = customer_id or auth.uid() = provider_id) with check (auth.uid() = customer_id or auth.uid() = provider_id);
