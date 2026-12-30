-- Keep precise coordinates private; public map pins are deliberately blurred.
create table if not exists public.listing_locations (
    listing_id uuid primary key references public.listings(id) on delete cascade,
    seller_id uuid not null references auth.users(id) on delete cascade,
    latitude double precision not null check (latitude between -90 and 90),
    longitude double precision not null check (longitude between -180 and 180),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

insert into public.listing_locations (listing_id, seller_id, latitude, longitude)
select id, seller_id, latitude, longitude
from public.listings
where latitude is not null and longitude is not null
on conflict (listing_id) do update
set seller_id = excluded.seller_id,
    latitude = excluded.latitude,
    longitude = excluded.longitude,
    updated_at = now();

alter table public.listing_locations enable row level security;
drop policy if exists "Sellers manage own listing locations" on public.listing_locations;
create policy "Sellers manage own listing locations"
on public.listing_locations
for all to authenticated
using (seller_id = auth.uid())
with check (
    seller_id = auth.uid()
    and exists (
        select 1 from public.listings l
        where l.id = listing_id and l.seller_id = auth.uid()
    )
);
revoke all on public.listing_locations from anon, authenticated;
grant select, insert, update, delete on public.listing_locations to authenticated;

create or replace function public.nearby_listing_map_pins(
    p_latitude double precision,
    p_longitude double precision,
    p_radius_meters double precision default 25000
)
returns table (
    listing_id uuid,
    map_latitude double precision,
    map_longitude double precision,
    approximate_distance_miles double precision
)
language sql
stable
security definer
set search_path = ''
as $$
    with candidates as (
        select
            l.id,
            loc.latitude,
            loc.longitude,
            6371000 * 2 * asin(sqrt(
                power(sin(radians(loc.latitude - p_latitude) / 2), 2)
                + cos(radians(p_latitude)) * cos(radians(loc.latitude))
                * power(sin(radians(loc.longitude - p_longitude) / 2), 2)
            )) as distance_m
        from public.listings l
        join public.listing_locations loc on loc.listing_id = l.id
        where l.status = 'active'
          and p_latitude between -90 and 90
          and p_longitude between -180 and 180
    ),
    blurred as (
        select
            c.*,
            (mod(abs(hashtextextended(c.id::text, 41)), 1000000) / 1000000.0) * 2 * pi() as angle,
            500 + (mod(abs(hashtextextended(c.id::text, 97)), 1000000) / 1000000.0) * 300 as offset_m
        from candidates c
        where c.distance_m <= greatest(1000, least(coalesce(p_radius_meters, 25000), 100000))
    )
    select
        b.id,
        b.latitude + (b.offset_m * cos(b.angle)) / 111320.0,
        b.longitude + (b.offset_m * sin(b.angle)) / (111320.0 * greatest(abs(cos(radians(b.latitude))), 0.15)),
        round((b.distance_m / 1609.344) * 2) / 2
    from blurred b
    where auth.uid() is not null;
$$;

revoke all on function public.nearby_listing_map_pins(double precision, double precision, double precision) from public, anon;
grant execute on function public.nearby_listing_map_pins(double precision, double precision, double precision) to authenticated;

alter table public.listings drop column if exists latitude;
alter table public.listings drop column if exists longitude;
