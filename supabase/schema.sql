-- SIDEHUSTLE UK production backend foundation (Supabase / PostgreSQL)
-- Run in Supabase SQL Editor. All user-owned data is protected by RLS.

create extension if not exists pgcrypto;

create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  display_name text not null default '',
  avatar_url text,
  bio text not null default '',
  town text,
  postcode_area text,
  account_type text not null default 'personal' check (account_type in ('personal','business')),
  phone_verified boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.profile_private (
  id uuid primary key references public.profiles(id) on delete cascade,
  phone text,
  updated_at timestamptz not null default now()
);

create table if not exists public.listings (
  id uuid primary key default gen_random_uuid(),
  seller_id uuid not null references public.profiles(id) on delete cascade,
  title text not null check (char_length(title) between 3 and 120),
  description text not null default '',
  category text not null,
  listing_type text not null check (listing_type in ('item','service','swap','gig','business')),
  price_pence integer check (price_pence is null or price_pence >= 0),
  price_label text not null default '',
  location_name text not null,
  postcode_area text,
  latitude double precision,
  longitude double precision,
  status text not null default 'active' check (status in ('draft','active','reserved','sold','completed','removed')),
  condition text,
  offers_enabled boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists listings_active_created_idx on public.listings(status, created_at desc);
create index if not exists listings_seller_idx on public.listings(seller_id);
create index if not exists listings_category_idx on public.listings(category, listing_type);

create table if not exists public.listing_images (
  id uuid primary key default gen_random_uuid(),
  listing_id uuid not null references public.listings(id) on delete cascade,
  owner_id uuid not null references public.profiles(id) on delete cascade,
  storage_path text not null unique,
  sort_order smallint not null default 0,
  created_at timestamptz not null default now()
);

create table if not exists public.favourites (
  user_id uuid not null references public.profiles(id) on delete cascade,
  listing_id uuid not null references public.listings(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, listing_id)
);

create table if not exists public.conversations (
  id uuid primary key default gen_random_uuid(),
  created_by uuid not null references public.profiles(id) on delete cascade,
  listing_id uuid references public.listings(id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.conversation_members (
  conversation_id uuid not null references public.conversations(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  joined_at timestamptz not null default now(),
  primary key (conversation_id, user_id)
);

create table if not exists public.messages (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.conversations(id) on delete cascade,
  sender_id uuid not null references public.profiles(id) on delete cascade,
  body text not null check (char_length(body) between 1 and 5000),
  created_at timestamptz not null default now(),
  read_at timestamptz
);
create index if not exists messages_conversation_created_idx on public.messages(conversation_id, created_at);

create table if not exists public.reviews (
  id uuid primary key default gen_random_uuid(),
  reviewer_id uuid not null references public.profiles(id) on delete cascade,
  reviewee_id uuid not null references public.profiles(id) on delete cascade,
  listing_id uuid references public.listings(id) on delete set null,
  rating smallint not null check (rating between 1 and 5),
  comment text not null default '',
  created_at timestamptz not null default now(),
  check (reviewer_id <> reviewee_id),
  unique (reviewer_id, reviewee_id, listing_id)
);

create table if not exists public.reports (
  id uuid primary key default gen_random_uuid(),
  reporter_id uuid not null references public.profiles(id) on delete cascade,
  listing_id uuid references public.listings(id) on delete cascade,
  reported_user_id uuid references public.profiles(id) on delete cascade,
  reason text not null,
  details text not null default '',
  status text not null default 'open' check (status in ('open','reviewing','resolved','dismissed')),
  created_at timestamptz not null default now(),
  check (listing_id is not null or reported_user_id is not null)
);

create table if not exists public.user_blocks (
  blocker_id uuid not null references public.profiles(id) on delete cascade,
  blocked_id uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker_id, blocked_id),
  check (blocker_id <> blocked_id)
);

create table if not exists public.notifications (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles(id) on delete cascade,
  kind text not null,
  title text not null,
  body text not null default '',
  data jsonb not null default '{}'::jsonb,
  read_at timestamptz,
  created_at timestamptz not null default now()
);
create index if not exists notifications_user_created_idx on public.notifications(user_id, created_at desc);

-- Create a profile automatically when an account is created.
create or replace function public.handle_new_user()
returns trigger language plpgsql security definer set search_path = public
as $$
begin
  insert into public.profiles (id, display_name)
  values (new.id, coalesce(new.raw_user_meta_data->>'display_name',''))
  on conflict (id) do nothing;
  insert into public.profile_private (id, phone)
  values (new.id, new.phone)
  on conflict (id) do nothing;
  return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created after insert on auth.users
for each row execute procedure public.handle_new_user();

-- Row-level security
alter table public.profiles enable row level security;
alter table public.profile_private enable row level security;
alter table public.listings enable row level security;
alter table public.listing_images enable row level security;
alter table public.favourites enable row level security;
alter table public.conversations enable row level security;
alter table public.conversation_members enable row level security;
alter table public.messages enable row level security;
alter table public.reviews enable row level security;
alter table public.reports enable row level security;
alter table public.user_blocks enable row level security;
alter table public.notifications enable row level security;

create policy "Profiles are publicly readable" on public.profiles for select using (true);
create policy "Users create own profile" on public.profiles for insert with check (auth.uid() = id);
create policy "Users update own profile" on public.profiles for update using (auth.uid() = id) with check (auth.uid() = id);
create policy "Users read own private profile" on public.profile_private for select using (auth.uid() = id);
create policy "Users insert own private profile" on public.profile_private for insert with check (auth.uid() = id);
create policy "Users update own private profile" on public.profile_private for update using (auth.uid() = id) with check (auth.uid() = id);

create policy "Active listings are public; sellers see own" on public.listings for select
using (status = 'active' or seller_id = auth.uid());
create policy "Authenticated users create own listings" on public.listings for insert
with check (auth.uid() = seller_id);
create policy "Sellers update own listings" on public.listings for update
using (auth.uid() = seller_id) with check (auth.uid() = seller_id);
create policy "Sellers delete own listings" on public.listings for delete using (auth.uid() = seller_id);

create policy "Listing images visible with listing" on public.listing_images for select
using (exists (select 1 from public.listings l where l.id = listing_id and (l.status = 'active' or l.seller_id = auth.uid())));
create policy "Owners add listing images" on public.listing_images for insert
with check (auth.uid() = owner_id and exists (select 1 from public.listings l where l.id = listing_id and l.seller_id = auth.uid()));
create policy "Owners remove listing images" on public.listing_images for delete using (auth.uid() = owner_id);

create policy "Users manage own favourites" on public.favourites for all
using (auth.uid() = user_id) with check (auth.uid() = user_id);

create policy "Conversation members read conversations" on public.conversations for select
using (exists (select 1 from public.conversation_members m where m.conversation_id = id and m.user_id = auth.uid()));
create policy "Authenticated users start conversations" on public.conversations for insert
with check (auth.uid() = created_by);
create policy "Members read membership" on public.conversation_members for select using (user_id = auth.uid());
create policy "Conversation creator or listing seller can add themselves" on public.conversation_members for insert
with check (
  user_id = auth.uid() and exists (
    select 1 from public.conversations c
    left join public.listings l on l.id = c.listing_id
    where c.id = conversation_id and (c.created_by = auth.uid() or l.seller_id = auth.uid())
  )
);
create policy "Members read messages" on public.messages for select
using (exists (select 1 from public.conversation_members m where m.conversation_id = messages.conversation_id and m.user_id = auth.uid()));
create policy "Members send as themselves" on public.messages for insert
with check (sender_id = auth.uid() and exists (select 1 from public.conversation_members m where m.conversation_id = messages.conversation_id and m.user_id = auth.uid()));
create policy "Members update message read state" on public.messages for update
using (exists (select 1 from public.conversation_members m where m.conversation_id = messages.conversation_id and m.user_id = auth.uid()));

create policy "Reviews are public" on public.reviews for select using (true);
create policy "Users create own reviews" on public.reviews for insert with check (reviewer_id = auth.uid());
create policy "Reviewers edit own reviews" on public.reviews for update using (reviewer_id = auth.uid()) with check (reviewer_id = auth.uid());

create policy "Users create reports" on public.reports for insert with check (reporter_id = auth.uid());
create policy "Users view own reports" on public.reports for select using (reporter_id = auth.uid());

create policy "Users manage own blocks" on public.user_blocks for all
using (blocker_id = auth.uid()) with check (blocker_id = auth.uid());

create policy "Users read own notifications" on public.notifications for select using (user_id = auth.uid());
create policy "Users update own notifications" on public.notifications for update
using (user_id = auth.uid()) with check (user_id = auth.uid());

-- Private image bucket. Create this bucket in Storage with public access disabled.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('listing-photos', 'listing-photos', false, 10485760, array['image/jpeg','image/png','image/webp'])
on conflict (id) do nothing;

create policy "Users upload to own listing folder" on storage.objects for insert
with check (bucket_id = 'listing-photos' and auth.uid()::text = (storage.foldername(name))[1]);
create policy "Signed-in users read listing photos" on storage.objects for select
using (bucket_id = 'listing-photos' and auth.uid() is not null);
create policy "Users delete own listing photos" on storage.objects for delete
using (bucket_id = 'listing-photos' and auth.uid()::text = (storage.foldername(name))[1]);
