-- Phase 30: association-scoped official receipt numbers for verified payments.
create table if not exists public.association_receipt_counters (
 association_id uuid not null references public.associations(id) on delete restrict,
 receipt_year integer not null,
 last_number bigint not null default 0 check(last_number>=0),
 primary key(association_id,receipt_year)
);

create table if not exists public.payment_receipts (
 id uuid primary key default gen_random_uuid(),
 association_id uuid not null,
 payment_id uuid not null,
 receipt_number text not null,
 issued_by_user_id uuid not null references public.user_profiles(id) on delete restrict,
 issued_at timestamptz not null default now(),
 foreign key(association_id,payment_id) references public.payments(association_id,id) on delete restrict,
 unique(payment_id),
 unique(association_id,receipt_number)
);
alter table public.payment_receipts enable row level security;
create policy payment_receipts_owner_read on public.payment_receipts for select to authenticated
 using(
  issued_by_user_id=auth.uid()
  or public.has_association_permission(association_id,'payment.read')
  or exists(select 1 from public.payments p join public.user_profiles up on up.consumer_id=p.consumer_id
    where p.association_id=payment_receipts.association_id and p.id=payment_receipts.payment_id
      and up.id=auth.uid() and up.is_active)
 );
grant select on public.payment_receipts to authenticated;

create or replace function public.issue_verified_payment_receipt()
returns trigger language plpgsql security definer set search_path=public,auth as $$
declare
 v_year integer:=extract(year from coalesce(new.verified_at,new.received_at,now()))::integer;
 v_number bigint;
 v_receipt text;
begin
 if new.status<>'verified' then return new; end if;
 if tg_op='UPDATE' then
  if old.status='verified' then return new; end if;
 end if;
 if exists(select 1 from public.payment_receipts where payment_id=new.id) then return new; end if;

 insert into public.association_receipt_counters(association_id,receipt_year,last_number)
 values(new.association_id,v_year,1)
 on conflict(association_id,receipt_year) do update
 set last_number=public.association_receipt_counters.last_number+1
 returning last_number into v_number;

 v_receipt:=format('BWS-%s-%s-%s',
  upper(substr(replace(new.association_id::text,'-',''),1,4)),v_year,lpad(v_number::text,6,'0'));
 insert into public.payment_receipts(association_id,payment_id,receipt_number,issued_by_user_id)
 values(new.association_id,new.id,v_receipt,coalesce(new.verified_by_user_id,new.recorded_by_user_id))
 on conflict(payment_id) do nothing;
 return new;
end $$;

drop trigger if exists payment_issue_official_receipt on public.payments;
create trigger payment_issue_official_receipt
after insert or update of status on public.payments
for each row execute function public.issue_verified_payment_receipt();
