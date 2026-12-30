create or replace function public.start_listing_conversation(p_listing_id uuid)
returns uuid
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_user_id uuid := auth.uid();
  v_seller_id uuid;
  v_conversation_id uuid;
begin
  if v_user_id is null then
    raise exception 'Sign in to message a seller.' using errcode = '28000';
  end if;

  select seller_id into v_seller_id
  from public.listings
  where id = p_listing_id and status = 'active';

  if v_seller_id is null then
    raise exception 'This listing is no longer available.' using errcode = 'P0002';
  end if;
  if v_seller_id = v_user_id then
    raise exception 'You cannot message yourself about your own listing.' using errcode = '22023';
  end if;

  select c.id into v_conversation_id
  from public.conversations c
  where c.listing_id = p_listing_id
    and exists (
      select 1 from public.conversation_members m
      where m.conversation_id = c.id and m.user_id = v_user_id
    )
    and exists (
      select 1 from public.conversation_members m
      where m.conversation_id = c.id and m.user_id = v_seller_id
    )
  order by c.updated_at desc
  limit 1;

  if v_conversation_id is not null then
    return v_conversation_id;
  end if;

  insert into public.conversations(created_by, listing_id)
  values (v_user_id, p_listing_id)
  returning id into v_conversation_id;

  insert into public.conversation_members(conversation_id, user_id)
  values (v_conversation_id, v_user_id), (v_conversation_id, v_seller_id)
  on conflict (conversation_id, user_id) do nothing;

  return v_conversation_id;
end;
$$;

revoke all on function public.start_listing_conversation(uuid) from public, anon;
grant execute on function public.start_listing_conversation(uuid) to authenticated;