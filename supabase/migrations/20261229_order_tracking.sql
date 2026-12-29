-- SIDEHUSTLE UK: marketplace orders and parcel tracking
-- Apply after the main supabase/schema.sql in Supabase SQL Editor.
-- This stores buyer/seller order records and seller-supplied courier tracking.
-- Carrier API/webhook integrations can be added later for automatic status updates.

create table if not exists public.marketplace_orders (
  id uuid primary key default gen_random_uuid(),
  listing_id uuid not null references public.listings(id) on delete restrict,
  buyer_id uuid not null references public.profiles(id) on delete restrict,
  seller_id uuid not null references public.profiles(id) on delete restrict,
  amount_pence integer not null check (amount_pence >= 0),
  currency text not null default 'GBP' check (currency = 'GBP'),
  order_status text not null default 'awaiting_seller' check (
    order_status in ('awaiting_seller','accepted','awaiting_dispatch','dispatched','delivered','completed','cancelled','disputed')
  ),
  delivery_method text not null default 'courier' check (delivery_method in ('courier','collection','local_delivery')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check (buyer_id <> seller_id)
);

create index if not exists marketplace_orders_buyer_idx
  on public.marketplace_orders(buyer_id, created_at desc);
create index if not exists marketplace_orders_seller_idx
  on public.marketplace_orders(seller_id, created_at desc);

create table if not exists public.order_shipments (
  id uuid primary key default gen_random_uuid(),
  order_id uuid not null unique references public.marketplace_orders(id) on delete cascade,
  courier text not null check (courier in ('Royal Mail','Evri','UPS','DPD','Yodel','Parcelforce','Other')),
  tracking_number text not null check (char_length(trim(tracking_number)) between 3 and 120),
  tracking_url text,
  dispatch_note text not null default '',
  dispatched_at timestamptz not null default now(),
  last_status text not null default 'Tracking added',
  last_status_at timestamptz not null default now(),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.marketplace_orders enable row level security;
alter table public.order_shipments enable row level security;

create policy "Buyers and sellers can view their orders"
on public.marketplace_orders for select
using (auth.uid() = buyer_id or auth.uid() = seller_id);

create policy "Buyers can create orders for themselves"
on public.marketplace_orders for insert
with check (
  auth.uid() = buyer_id
  and exists (
    select 1 from public.listings l
    where l.id = listing_id
      and l.seller_id = seller_id
      and l.status = 'active'
  )
);

create policy "Buyers and sellers can update their orders"
on public.marketplace_orders for update
using (auth.uid() = buyer_id or auth.uid() = seller_id)
with check (auth.uid() = buyer_id or auth.uid() = seller_id);

create policy "Order participants can view shipment tracking"
on public.order_shipments for select
using (
  exists (
    select 1 from public.marketplace_orders o
    where o.id = order_id
      and (o.buyer_id = auth.uid() or o.seller_id = auth.uid())
  )
);

create policy "Seller can add tracking to own order"
on public.order_shipments for insert
with check (
  exists (
    select 1 from public.marketplace_orders o
    where o.id = order_id and o.seller_id = auth.uid()
  )
);

create policy "Seller can update tracking for own order"
on public.order_shipments for update
using (
  exists (
    select 1 from public.marketplace_orders o
    where o.id = order_id and o.seller_id = auth.uid()
  )
)
with check (
  exists (
    select 1 from public.marketplace_orders o
    where o.id = order_id and o.seller_id = auth.uid()
  )
);

-- Note: tracking_url is stored with the courier and tracking number.
-- The app should link to the courier's official tracking page. Automatic
-- parcel status updates require carrier APIs/webhooks and credentials.
