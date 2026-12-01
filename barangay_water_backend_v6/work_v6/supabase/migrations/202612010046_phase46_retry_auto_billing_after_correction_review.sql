-- Phase 46: retry automatic bill generation after a pending reading correction is reviewed.
-- The reading UPDATE during approval fires the Phase 44 trigger while the correction
-- is still PENDING. Retry after the correction status commits to APPROVED or REJECTED.
create or replace function public.retry_auto_billing_after_correction_review()
returns trigger
language plpgsql
security definer
set search_path=''
as $$
declare
 v_billing_period_id uuid;
begin
 if old.status='PENDING' and new.status in ('APPROVED','REJECTED') then
  select mr.billing_period_id
   into v_billing_period_id
  from public.meter_readings mr
  where mr.id=new.reading_id
    and mr.association_id=new.association_id;

  if v_billing_period_id is not null then
   perform public.try_auto_generate_bills_for_period(
    new.association_id,v_billing_period_id
   );
  end if;
 end if;

 return new;
end;
$$;

revoke all on function public.retry_auto_billing_after_correction_review()
 from public,anon,authenticated;

drop trigger if exists reading_corrections_retry_auto_billing
 on public.reading_corrections;

create trigger reading_corrections_retry_auto_billing
 after update of status on public.reading_corrections
 for each row
 execute function public.retry_auto_billing_after_correction_review();
