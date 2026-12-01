-- Phase 35: targeted announcement recipients, acknowledgements, and twice-daily reminders.
-- Existing publish RPC remains backward compatible; its recipient set is narrowed to active consumers.
create table if not exists public.announcement_recipient_status (
 announcement_id uuid not null references public.announcements(id) on delete restrict,
 association_id uuid not null references public.associations(id) on delete restrict,
 recipient_user_id uuid not null references public.user_profiles(id) on delete restrict,
 acknowledged_at timestamptz,
 last_reminded_at timestamptz,
 reminder_count integer not null default 0 check(reminder_count>=0),
 created_at timestamptz not null default now(),
 primary key(announcement_id,recipient_user_id),
 foreign key(association_id,announcement_id) references public.announcements(association_id,id) on delete restrict
);

create index if not exists announcement_recipient_pending_idx
 on public.announcement_recipient_status(association_id,acknowledged_at,last_reminded_at);

alter table public.announcement_recipient_status enable row level security;
create policy announcement_recipient_own_read on public.announcement_recipient_status
 for select to authenticated using(recipient_user_id=auth.uid() or
  public.has_association_permission(association_id,'announcement.manage'));
grant select on public.announcement_recipient_status to authenticated;

-- Backfill recipients for previously published announcements, only for active consumer accounts.
insert into public.announcement_recipient_status(announcement_id,association_id,recipient_user_id)
select a.id,a.association_id,p.id
from public.announcements a
join public.consumers c on c.association_id=a.association_id and c.status='active'
join public.user_profiles p on p.consumer_id=c.id and p.is_active
where a.status='published'
on conflict do nothing;

create or replace function public.acknowledge_association_announcement(p_announcement_id uuid)
returns timestamptz language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_ack timestamptz;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 update public.announcement_recipient_status
 set acknowledged_at=coalesce(acknowledged_at,now())
 where announcement_id=p_announcement_id and recipient_user_id=v_actor
 returning acknowledged_at into v_ack;
 if not found then raise exception 'Announcement is not assigned to this recipient' using errcode='42501'; end if;
 return v_ack;
end $$;

-- Scheduler-only: returns pending recipients due for a reminder and advances their reminder timestamps.
-- A push-delivery integration can consume the returned rows; no client can invoke this routine.
create or replace function public.prepare_announcement_reminders()
returns table(announcement_id uuid,association_id uuid,recipient_user_id uuid,title text,body text)
language plpgsql security definer set search_path=public,auth as $$
begin
 if current_user not in ('postgres','supabase_admin') then
  raise exception 'Database scheduler context required' using errcode='42501';
 end if;
 return query
 with due as (
  select r.announcement_id,r.association_id,r.recipient_user_id,a.title,a.body
  from public.announcement_recipient_status r
  join public.announcements a on a.id=r.announcement_id and a.status='published'
  where r.acknowledged_at is null
   and (r.last_reminded_at is null or r.last_reminded_at<=now()-interval '12 hours')
   and (a.expires_at is null or a.expires_at>now())
  for update of r skip locked
 ), touched as (
  update public.announcement_recipient_status r
  set last_reminded_at=now(),reminder_count=r.reminder_count+1
  from due d
  where r.announcement_id=d.announcement_id and r.recipient_user_id=d.recipient_user_id
  returning r.announcement_id,r.association_id,r.recipient_user_id
 )
 select d.announcement_id,d.association_id,d.recipient_user_id,d.title,d.body
 from due d join touched t using(announcement_id,association_id,recipient_user_id);
end $$;

revoke all on function public.acknowledge_association_announcement(uuid) from public,anon;
grant execute on function public.acknowledge_association_announcement(uuid) to authenticated;
revoke all on function public.prepare_announcement_reminders() from public,anon,authenticated;
grant execute on function public.prepare_announcement_reminders() to postgres;

-- Ensure every new published announcement has explicit active-consumer acknowledgement rows.
create or replace function public.seed_announcement_recipient_status()
returns trigger language plpgsql security definer set search_path=public,auth as $$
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
end $$;

drop trigger if exists announcement_recipient_status_seed on public.announcements;
create trigger announcement_recipient_status_seed
 after insert or update of status on public.announcements
 for each row execute function public.seed_announcement_recipient_status();
