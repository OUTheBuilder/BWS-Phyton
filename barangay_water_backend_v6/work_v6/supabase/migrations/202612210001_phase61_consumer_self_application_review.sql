-- Phase 61: tenant-scoped consumer self-applications and administrator review.
-- Applications are created by the trusted create-consumer-application Edge Function.
-- Applicants receive no Auth account and cannot write directly to this table.
insert into public.permissions(code,description) values
 ('consumer.application.review','Review consumer self-applications in an association')
on conflict(code) do nothing;

insert into public.role_permissions(role_id,permission_id)
select r.id,p.id
from public.roles r
join public.permissions p on p.code='consumer.application.review'
where r.scope='association' and r.name='Association Admin'
on conflict do nothing;

create table if not exists public.consumer_applications (
 id uuid primary key default gen_random_uuid(),
 association_id uuid not null references public.associations(id) on delete restrict,
 first_name text not null,
 middle_name text,
 last_name text not null,
 address text not null,
 sitio_purok text,
 contact_number text,
 messenger_account text,
 selfie_storage_path text not null,
 status text not null default 'pending'
   check(status in ('pending','approved','rejected')),
 submitted_at timestamptz not null default now(),
 reviewed_by_user_id uuid references public.user_profiles(id) on delete restrict,
 reviewed_at timestamptz,
 review_note text,
 consumer_id uuid,
 account_number text,
 constraint consumer_applications_review_state_check check (
   (status='pending' and reviewed_by_user_id is null and reviewed_at is null and consumer_id is null and account_number is null)
   or (status='rejected' and reviewed_by_user_id is not null and reviewed_at is not null and consumer_id is null and account_number is null)
   or (status='approved' and reviewed_by_user_id is not null and reviewed_at is not null and consumer_id is not null and account_number is not null)
 ),
 unique(association_id,id),
 foreign key(association_id,consumer_id)
   references public.consumers(association_id,id) on delete restrict
);
create index if not exists consumer_applications_pending_idx
 on public.consumer_applications(association_id,submitted_at)
 where status='pending';

alter table public.consumer_applications enable row level security;
drop policy if exists consumer_applications_review_read on public.consumer_applications;
create policy consumer_applications_review_read on public.consumer_applications
 for select to authenticated
 using (public.has_association_permission(association_id,'consumer.application.review'));
revoke all on public.consumer_applications from anon,authenticated;
grant select on public.consumer_applications to authenticated;

create or replace view public.association_pending_consumer_applications
with (security_invoker=true) as
select id,association_id,first_name,middle_name,last_name,address,sitio_purok,
 contact_number,messenger_account,selfie_storage_path,submitted_at
from public.consumer_applications
where status='pending'
 and public.has_association_permission(association_id,'consumer.application.review');
grant select on public.association_pending_consumer_applications to authenticated;

create or replace function public.review_consumer_application(
 p_association_id uuid,
 p_application_id uuid,
 p_decision text,
 p_account_number text default null,
 p_review_note text default null
) returns jsonb
language plpgsql security definer set search_path=public,auth as $$
declare
 v_actor uuid:=auth.uid();
 v_application public.consumer_applications%rowtype;
 v_consumer_id uuid;
 v_account text:=nullif(trim(coalesce(p_account_number,'')),'');
 v_note text:=left(trim(coalesce(p_review_note,'')),1000);
begin
 if v_actor is null then
  raise exception 'Authentication required' using errcode='28000';
 end if;
 if not public.has_association_permission(p_association_id,'consumer.application.review') then
  raise exception 'Not authorized to review applications for this association' using errcode='42501';
 end if;
 if p_decision not in ('approve','reject') then
  raise exception 'Decision must be approve or reject' using errcode='22023';
 end if;
 select * into v_application
 from public.consumer_applications
 where id=p_application_id and association_id=p_association_id
 for update;
 if not found then
  raise exception 'Application not found in this association' using errcode='P0002';
 end if;
 if v_application.status<>'pending' then
  raise exception 'Application has already been reviewed' using errcode='55000';
 end if;
 if p_decision='approve' then
  if v_account is null or length(v_account)>64 then
   raise exception 'A valid account number is required for approval' using errcode='22023';
  end if;
  if exists(select 1 from public.consumers c where c.association_id=p_association_id and c.account_number=v_account) then
   raise exception 'Account number is already used in this association' using errcode='23505';
  end if;
  v_consumer_id:=gen_random_uuid();
  insert into public.consumers(
   id,association_id,account_number,first_name,middle_name,last_name,address,
   sitio_purok,contact_number,messenger_account,status,selfie_storage_path,
   selfie_uploaded_by,selfie_uploaded_at
  ) values (
   v_consumer_id,p_association_id,v_account,v_application.first_name,
   v_application.middle_name,v_application.last_name,v_application.address,
   v_application.sitio_purok,v_application.contact_number,v_application.messenger_account,
   'active',v_application.selfie_storage_path,v_actor,now()
  );
  update public.consumer_applications set status='approved',
   reviewed_by_user_id=v_actor,reviewed_at=now(),review_note=nullif(v_note,''),
   consumer_id=v_consumer_id,account_number=v_account
  where id=p_application_id and association_id=p_association_id;
 else
  if length(v_note)<3 then
   raise exception 'A reason of at least 3 characters is required when rejecting' using errcode='22023';
  end if;
  update public.consumer_applications set status='rejected',
   reviewed_by_user_id=v_actor,reviewed_at=now(),review_note=v_note
  where id=p_application_id and association_id=p_association_id;
 end if;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,
  case when p_decision='approve' then 'consumer.application.approved' else 'consumer.application.rejected' end,
  'consumer_application',p_application_id::text,
  case when p_decision='approve'
   then format('Approved application and created consumer account %s',v_account)
   else 'Rejected consumer application: '||v_note end);
 return jsonb_build_object('application_id',p_application_id,'status',
  case when p_decision='approve' then 'approved' else 'rejected' end,
  'consumer_id',v_consumer_id,'account_number',v_account);
end $$;

revoke all on function public.review_consumer_application(uuid,uuid,text,text,text) from public,anon;
grant execute on function public.review_consumer_application(uuid,uuid,text,text,text) to authenticated;
