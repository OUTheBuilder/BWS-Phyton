-- Phase 4: private storage buckets and association/consumer-aware access.
-- Required object path: <association_uuid>/<consumer_uuid>/<file-name>
-- Apply after migrations 001-003. Keep all buckets private.

insert into public.permissions(code,description) values
 ('staff.account.create','Create staff accounts in an association'),
 ('consumer.read','View consumer records'),
 ('consumer.manage','Create and update consumer records'),
 ('consumer.selfie.upload','Upload consumer selfie images'),
 ('meter.reading.read','View meter readings'),
 ('meter.reading.submit','Submit meter readings'),
 ('meter.reading.correct','Correct meter readings'),
 ('meter.photo.upload','Upload meter photographs'),
 ('payment.read','View payment records'),
 ('payment.cash.record','Record cash collections'),
 ('payment.electronic.submit','Submit electronic payment proof'),
 ('payment.verify','Verify or reject electronic payments'),
 ('billing.manage','Manage billing and penalties'),
 ('association.settings.manage','Manage association settings'),
 ('audit.read','View audit history')
on conflict(code) do nothing;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values
 ('consumer-selfies','consumer-selfies',false,5242880,array['image/jpeg','image/png','image/webp']),
 ('meter-reading-photos','meter-reading-photos',false,8388608,array['image/jpeg','image/png','image/webp']),
 ('payment-proofs','payment-proofs',false,8388608,array['image/jpeg','image/png','image/webp'])
on conflict(id) do update set public=false,file_size_limit=excluded.file_size_limit,
 allowed_mime_types=excluded.allowed_mime_types;

-- Read rules are deliberately different for each sensitive bucket.
create policy "BWS selfie read authorized staff or subject"
on storage.objects for select to authenticated
using (
 bucket_id='consumer-selfies' and
 case when (storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
   and (storage.foldername(name))[2] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
 then
   public.has_platform_role() or
   (public.has_association_permission(((storage.foldername(name))[1])::uuid,'consumer.read')) or
   exists(select 1 from public.user_profiles p
     where p.id=auth.uid() and p.consumer_id=((storage.foldername(name))[2])::uuid and p.is_active)
 else false end
);

create policy "BWS meter photo read authorized staff or visible subject"
on storage.objects for select to authenticated
using (
 bucket_id='meter-reading-photos' and
 case when (storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
   and (storage.foldername(name))[2] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
 then
   public.has_platform_role() or
   public.has_association_permission(((storage.foldername(name))[1])::uuid,'meter.reading.read') or
   exists(select 1 from public.user_profiles p join public.consumers c on c.id=p.consumer_id
     where p.id=auth.uid() and p.is_active and c.id=((storage.foldername(name))[2])::uuid
       and c.association_id=((storage.foldername(name))[1])::uuid and c.show_meter_photo)
 else false end
);

create policy "BWS payment proof read authorized staff or payer"
on storage.objects for select to authenticated
using (
 bucket_id='payment-proofs' and
 case when (storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
   and (storage.foldername(name))[2] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
 then
   public.has_platform_role() or
   public.has_association_permission(((storage.foldername(name))[1])::uuid,'payment.read') or
   exists(select 1 from public.user_profiles p
     where p.id=auth.uid() and p.consumer_id=((storage.foldername(name))[2])::uuid and p.is_active)
 else false end
);

create policy "BWS private uploads with scoped permissions"
on storage.objects for insert to authenticated
with check (
 case
 when bucket_id='consumer-selfies'
  and (storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
  and (storage.foldername(name))[2] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
 then public.has_platform_role() or public.has_association_permission(((storage.foldername(name))[1])::uuid,'consumer.selfie.upload')
 when bucket_id='meter-reading-photos'
  and (storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
  and (storage.foldername(name))[2] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
 then public.has_platform_role() or public.has_association_permission(((storage.foldername(name))[1])::uuid,'meter.photo.upload')
 when bucket_id='payment-proofs'
  and (storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
  and (storage.foldername(name))[2] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
 then public.has_platform_role() or
   public.has_association_permission(((storage.foldername(name))[1])::uuid,'payment.electronic.submit') or
   exists(select 1 from public.user_profiles p
     where p.id=auth.uid() and p.consumer_id=((storage.foldername(name))[2])::uuid and p.is_active)
 else false end
);

create policy "BWS private file updates require staff permission"
on storage.objects for update to authenticated
using (
 case
 when bucket_id='consumer-selfies' then public.has_platform_role() or
   ((storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' and
    public.has_association_permission(((storage.foldername(name))[1])::uuid,'consumer.selfie.upload'))
 when bucket_id='meter-reading-photos' then public.has_platform_role() or
   ((storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' and
    public.has_association_permission(((storage.foldername(name))[1])::uuid,'meter.photo.upload'))
 when bucket_id='payment-proofs' then public.has_platform_role() or
   ((storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' and
    public.has_association_permission(((storage.foldername(name))[1])::uuid,'payment.electronic.submit'))
 else false end
)
with check (
 case
 when bucket_id='consumer-selfies' then public.has_platform_role() or
   ((storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' and
    public.has_association_permission(((storage.foldername(name))[1])::uuid,'consumer.selfie.upload'))
 when bucket_id='meter-reading-photos' then public.has_platform_role() or
   ((storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' and
    public.has_association_permission(((storage.foldername(name))[1])::uuid,'meter.photo.upload'))
 when bucket_id='payment-proofs' then public.has_platform_role() or
   ((storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' and
    public.has_association_permission(((storage.foldername(name))[1])::uuid,'payment.electronic.submit'))
 else false end
);

create policy "BWS private file deletion requires staff permission"
on storage.objects for delete to authenticated
using (
 case
 when bucket_id='consumer-selfies' then public.has_platform_role() or
   ((storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' and
    public.has_association_permission(((storage.foldername(name))[1])::uuid,'consumer.selfie.upload'))
 when bucket_id='meter-reading-photos' then public.has_platform_role() or
   ((storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' and
    public.has_association_permission(((storage.foldername(name))[1])::uuid,'meter.photo.upload'))
 when bucket_id='payment-proofs' then public.has_platform_role() or
   ((storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' and
    public.has_association_permission(((storage.foldername(name))[1])::uuid,'payment.electronic.submit'))
 else false end
);
