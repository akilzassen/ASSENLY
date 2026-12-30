-- SideHustle marketplace performance hardening.
-- Preserve existing RLS semantics while evaluating auth.uid() once per statement.
do $$
declare
  p record;
  role_list text;
  using_clause text;
  check_clause text;
  permissive_clause text;
begin
  for p in
    select schemaname, tablename, policyname, permissive, roles, cmd, qual, with_check
    from pg_policies
    where schemaname = 'public'
      and (coalesce(qual, '') like '%auth.uid()%' or coalesce(with_check, '') like '%auth.uid()%')
  loop
    role_list := array_to_string(p.roles, ', ');
    permissive_clause := case when p.permissive = 'PERMISSIVE' then 'PERMISSIVE' else 'RESTRICTIVE' end;
    using_clause := case when p.qual is null then '' else ' USING (' || replace(p.qual, 'auth.uid()', '(select auth.uid())') || ')' end;
    check_clause := case when p.with_check is null then '' else ' WITH CHECK (' || replace(p.with_check, 'auth.uid()', '(select auth.uid())') || ')' end;
    execute format('drop policy %I on %I.%I', p.policyname, p.schemaname, p.tablename);
    execute format('create policy %I on %I.%I as %s for %s to %s%s%s', p.policyname, p.schemaname, p.tablename, permissive_clause, p.cmd, role_list, using_clause, check_clause);
  end loop;
end $$;

-- Cover foreign keys and common marketplace feed/inbox queries.
create index if not exists conversation_members_user_id_idx on public.conversation_members(user_id);
create index if not exists conversations_created_by_idx on public.conversations(created_by);
create index if not exists conversations_listing_id_idx on public.conversations(listing_id);
create index if not exists favourites_listing_id_idx on public.favourites(listing_id);
create index if not exists listing_images_listing_id_idx on public.listing_images(listing_id);
create index if not exists listing_images_owner_id_idx on public.listing_images(owner_id);
create index if not exists listing_locations_seller_id_idx on public.listing_locations(seller_id);
create index if not exists messages_sender_id_idx on public.messages(sender_id);
create index if not exists reports_listing_id_idx on public.reports(listing_id);
create index if not exists reports_reported_user_id_idx on public.reports(reported_user_id);
create index if not exists reports_reporter_id_idx on public.reports(reporter_id);
create index if not exists reviews_listing_id_idx on public.reviews(listing_id);
create index if not exists reviews_reviewer_id_idx on public.reviews(reviewer_id);
create index if not exists reviews_reviewee_id_idx on public.reviews(reviewee_id);
create index if not exists user_blocks_blocked_id_idx on public.user_blocks(blocked_id);
create index if not exists notifications_user_created_idx on public.notifications(user_id, created_at desc);
create index if not exists listings_active_feed_idx on public.listings(created_at desc) where status = 'active';
create index if not exists listings_category_feed_idx on public.listings(category, created_at desc) where status = 'active';
create index if not exists messages_conversation_created_idx on public.messages(conversation_id, created_at desc);
