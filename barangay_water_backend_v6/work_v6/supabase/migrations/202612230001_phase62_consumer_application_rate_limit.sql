-- Phase 62: atomic rate limiting for unauthenticated consumer applications.
-- The service-role-only RPC maintains a rolling fixed window per association and
-- pseudonymous network bucket. Raw IP addresses are never stored.
create table if not exists public.consumer_application_rate_limits (
 association_id uuid not null references public.associations(id) on delete cascade,
 network_bucket_hash text not null check (network_bucket_hash ~ '^[0-9a-f]{64}$'),
 window_started_at timestamptz not null,
 request_count integer not null check (request_count > 0),
 updated_at timestamptz not null default now(),
 primary key (association_id, network_bucket_hash)
);
alter table public.consumer_application_rate_limits enable row level security;
revoke all on public.consumer_application_rate_limits from public,anon,authenticated,service_role;

create or replace function public.consume_consumer_application_rate_limit(
 p_association_id uuid,
 p_network_bucket_hash text,
 p_limit integer default 10,
 p_window_seconds integer default 3600
) returns boolean
language plpgsql security definer set search_path=public,pg_temp as $$
declare
 v_now timestamptz:=clock_timestamp();
 v_allowed boolean;
begin
 if p_association_id is null or p_network_bucket_hash !~ '^[0-9a-f]{64}$'
   or p_limit<1 or p_limit>100 or p_window_seconds<60 or p_window_seconds>86400 then
  raise exception 'Invalid rate-limit parameters' using errcode='22023';
 end if;
 insert into public.consumer_application_rate_limits(
  association_id,network_bucket_hash,window_started_at,request_count,updated_at
 ) values(p_association_id,p_network_bucket_hash,v_now,1,v_now)
 on conflict(association_id,network_bucket_hash) do update
 set window_started_at=case
       when public.consumer_application_rate_limits.window_started_at <= v_now - make_interval(secs=>p_window_seconds)
       then v_now else public.consumer_application_rate_limits.window_started_at end,
     request_count=case
       when public.consumer_application_rate_limits.window_started_at <= v_now - make_interval(secs=>p_window_seconds)
       then 1 else public.consumer_application_rate_limits.request_count+1 end,
     updated_at=v_now;
 select request_count<=p_limit into v_allowed
 from public.consumer_application_rate_limits
 where association_id=p_association_id and network_bucket_hash=p_network_bucket_hash;
 return coalesce(v_allowed,false);
end $$;
revoke all on function public.consume_consumer_application_rate_limit(uuid,text,integer,integer) from public,anon,authenticated;
grant execute on function public.consume_consumer_application_rate_limit(uuid,text,integer,integer) to service_role;
