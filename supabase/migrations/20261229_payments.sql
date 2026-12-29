-- SIDEHUSTLE UK: secure payment ledger foundation
-- Apply after 20261229_order_tracking.sql.
-- Payment creation, confirmation, refunds and webhook handling MUST run server-side
-- (e.g. Supabase Edge Functions using service-role secrets). Never trust app callbacks.

alter table public.marketplace_orders
  add column if not exists payment_status text not null default 'unpaid'
    check (payment_status in ('unpaid','pending','paid','failed','refunded','partially_refunded')),
  add column if not exists paid_at timestamptz;

create table if not exists public.payment_transactions (
  id uuid primary key default gen_random_uuid(),
  order_id uuid not null references public.marketplace_orders(id) on delete restrict,
  buyer_id uuid not null references public.profiles(id) on delete restrict,
  provider text not null check (provider in ('paypal','stripe','bitcoin')),
  status text not null default 'pending'
    check (status in ('pending','processing','succeeded','failed','cancelled','expired','refunded','partially_refunded')),
  amount_pence integer not null check (amount_pence > 0),
  currency text not null default 'GBP' check (currency = 'GBP'),
  provider_checkout_id text,
  provider_payment_id text,
  checkout_url text,
  expires_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (provider, provider_payment_id)
);

create index if not exists payment_transactions_order_idx
  on public.payment_transactions(order_id, created_at desc);
create index if not exists payment_transactions_buyer_idx
  on public.payment_transactions(buyer_id, created_at desc);

alter table public.payment_transactions enable row level security;

-- Buyers and sellers may see payment status for their own orders.
-- There are intentionally NO client insert/update/delete policies.
-- Only trusted server-side functions using the service role may write payment records.
create policy "Order participants can view payment transactions"
on public.payment_transactions for select
using (
  buyer_id = auth.uid()
  or exists (
    select 1 from public.marketplace_orders o
    where o.id = order_id and o.seller_id = auth.uid()
  )
);

-- Prevent mobile clients from marking orders as paid. The payment_status and paid_at
-- columns should only be changed by trusted server-side webhook/verification code.
-- PostgreSQL column privileges are not changed here because Supabase grants are
-- managed at project level; do not expose a client update path for these columns.
