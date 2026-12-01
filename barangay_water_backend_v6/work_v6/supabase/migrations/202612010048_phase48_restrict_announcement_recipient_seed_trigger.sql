-- Phase 48: lock down announcement recipient seeding trigger function.
-- This routine is only invoked by the announcements table trigger; it is not an RPC.
-- Pin an empty search_path and qualify all referenced objects.
create or replace function public.seed_announcement_recipient_status()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
begin
 if new.status='published' then
  insert into public.announcement_recipient_status(announcement_id,association_id,recipient_user_id)
  select new.id,new.association_id,p.id
  from public.consumers c
  join public.user_profiles p on p.consumer_id=c.id and p.is_active
  where c.association_id=new.association_id and c.status='active'
  on conflict do nothing;
 end if;
 return new;
end
$function$;

revoke all on function public.seed_announcement_recipient_status()
 from public, anon, authenticated;
