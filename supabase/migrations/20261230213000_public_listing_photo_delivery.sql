-- Listing photos are intentionally public marketplace content.
-- Keep writes protected by existing storage.objects RLS policies; only downloads are public.
update storage.buckets
set public = true
where id = 'listing-photos';