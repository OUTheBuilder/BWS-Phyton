-- Phase 57: run automatic overdue-penalty processing once daily at midnight Philippines time.
-- Supabase cron uses UTC; 16:00 UTC is 00:00 Asia/Manila.
do $schedule$
declare
  v_job_id bigint;
begin
  select jobid into v_job_id
  from cron.job
  where jobname = 'bws-overdue-penalties-daily';

  if v_job_id is not null then
    perform cron.unschedule(v_job_id);
  end if;

  perform cron.schedule(
    'bws-overdue-penalties-daily',
    '0 16 * * *',
    $command$
      select public.apply_overdue_penalties(a.id)
      from public.associations a
      where a.is_active;
    $command$
  );
end
$schedule$;
