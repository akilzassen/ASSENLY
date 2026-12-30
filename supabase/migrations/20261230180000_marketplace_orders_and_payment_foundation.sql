-- Marketplace order and payment foundation.
-- Payment writes are intentionally restricted to trusted backend functions (service role).
create table if not exists public.orders (
  id uuid primary key default gen_random_uuid(),
  listing_id uuid not null references public.listings(id) on delete restrict,
  buyer_id uuid not null references auth.users(id) on delete restrict,
  seller_id uuid not null references auth.users(id) on delete restrict,
  listing_title text not null,
  amount_pence integer not null check (amount_pence > 0),
  platform_fee_pence integer not null default 0 check (platform_fee_pence >= 0 and platform_fee_pence <= amount_pence),
  seller_amount_pence integer not null check (seller_amount_pence >= 0),
  currency text not null default 'GBP' check (currency = 'GBP'),
  status text not null default 'pending_payment' check (status in ('pending_payment','awaiting_seller','paid','processing','dispatched','completed','cancelled','refunded','payment_failed','disputed')),
  delivery_status text not null default 'not_applicable' check (delivery_status in ('not_applicable','awaiting_dispatch','dispatched','in_transit','delivered','delivery_issue','returned')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint orders_not_self_purchase check (buyer_id <> seller_id),
  constraint orders_amounts_balance check (amount_pence = platform_fee_pence + seller_amount_pence)
);
create index if not exists orders_buyer_created_idx on public.orders (buyer_id, created_at desc);
create index if not exists orders_seller_created_idx on public.orders (seller_id, created_at desc);
create index if not exists orders_listing_idx on public.orders (listing_id);
create table if not exists public.payment_transactions (
  id uuid primary key default gen_random_uuid(),
  order_id uuid not null references public.orders(id) on delete restrict,
  provider text not null check (provider in ('paypal','stripe','bitcoin')),
  provider_order_id text,
  provider_capture_id text,
  status text not null default 'created' check (status in ('created','approval_pending','authorised','captured','failed','cancelled','refunded','partially_refunded','disputed')),
  amount_pence integer not null check (amount_pence > 0),
  currency text not null default 'GBP' check (currency = 'GBP'),
  provider_fee_pence integer check (provider_fee_pence is null or provider_fee_pence >= 0),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (provider, provider_order_id)
);
create index if not exists payment_transactions_order_idx on public.payment_transactions (order_id, created_at desc);
create table if not exists public.seller_payment_accounts (
  id uuid primary key default gen_random_uuid(),
  seller_id uuid not null references auth.users(id) on delete cascade,
  provider text not null check (provider in ('paypal','stripe','bitcoin')),
  provider_merchant_id text,
  onboarding_status text not null default 'not_started' check (onboarding_status in ('not_started','pending','restricted','active','rejected')),
  charges_enabled boolean not null default false,
  payouts_enabled boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (seller_id, provider)
);
alter table public.orders enable row level security;
alter table public.payment_transactions enable row level security;
alter table public.seller_payment_accounts enable row level security;
drop policy if exists "Buyers and sellers can view their orders" on public.orders;
create policy "Buyers and sellers can view their orders" on public.orders for select to authenticated
using (auth.uid() = buyer_id or auth.uid() = seller_id);
drop policy if exists "Order parties can view payment transactions" on public.payment_transactions;
create policy "Order parties can view payment transactions" on public.payment_transactions for select to authenticated
using (exists (select 1 from public.orders o where o.id = payment_transactions.order_id and (o.buyer_id = auth.uid() or o.seller_id = auth.uid())));
drop policy if exists "Sellers can view their payment account status" on public.seller_payment_accounts;
create policy "Sellers can view their payment account status" on public.seller_payment_accounts for select to authenticated
using (auth.uid() = seller_id);
