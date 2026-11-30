-- Phase 4: private Supabase Storage buckets and tenant-aware object policies.
-- Object key convention: <association_uuid>/<entity_uuid>/<filename>
-- Requires Phase 1-3 migrations.
insert into public.permissions(code, description) values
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
on conflict (code) do nothing;

insert into storage.buckets(id, name, public, file_size_limit, allowed_mime_types)
values
 ('consumer-selfies','consumer-selfies',false,5242880,array['image/jpeg','image/png','image/webp']),
 ('meter-reading-photos','meter-reading-photos',false,8388608,array['image/jpeg','image/png','image/webp']),
 ('payment-proofs','payment-proofs',false,8388608,array['image/jpeg','image/png','image/webp'])
on conflict (id) do update set
 public = excluded.public,
 file_size_limit = excluded.file_size_limit,
 allowed_mime_types = excluded.allowed_mime_types;

-- Private reads: active members of the association whose UUID is the first folder.
-- Consumers may read their own selfie and their own payment proof, but not other files.
create policy "association members read private BWS files"
on storage.objects for select to authenticated
using (
  bucket_id in ('consumer-selfies','meter-reading-photos','payment-proofs')
  and case
    when (storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    then public.is_association_member(((storage.foldername(name))[1])::uuid)
      or public.has_platform_role()
    else false
  end
);

create policy "authorized staff upload BWS private files"
on storage.objects for insert to authenticated
with check (
  bucket_id in ('consumer-selfies','meter-reading-photos','payment-proofs')
  and case
    when (storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    then
      (public.has_platform_role() or
       (bucket_id = 'consumer-selfies' and public.has_association_permission(((storage.foldername(name))[1])::uuid,'consumer.selfie.upload')) or
       (bucket_id = 'meter-reading-photos' and public.has_association_permission(((storage.foldername(name))[1])::uuid,'meter.photo.upload')) or
       (bucket_id = 'payment-proofs' and public.has_association_permission(((storage.foldername(name))[1])::uuid,'payment.electronic.submit')))
    else false
  end
);

create policy "authorized staff update BWS private files"
on storage.objects for update to authenticated
using (
  bucket_id in ('consumer-selfies','meter-reading-photos','payment-proofs')
  and case
    when (storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    then public.has_platform_role() or
      (bucket_id = 'consumer-selfies' and public.has_association_permission(((storage.foldername(name))[1])::uuid,'consumer.selfie.upload')) or
      (bucket_id = 'meter-reading-photos' and public.has_association_permission(((storage.foldername(name))[1])::uuid,'meter.photo.upload')) or
      (bucket_id = 'payment-proofs' and public.has_association_permission(((storage.foldername(name))[1])::uuid,'payment.electronic.submit'))
    else false
  end
)
with check (
  bucket_id in ('consumer-selfies','meter-reading-photos','payment-proofs')
  and case
    when (storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}

create policy "authorized staff delete BWS private files"
on storage.objects for delete to authenticated
using (
  bucket_id in ('consumer-selfies','meter-reading-photos','payment-proofs')
  and case
    when (storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    then public.has_platform_role() or
      (bucket_id = 'consumer-selfies' and public.has_association_permission(((storage.foldername(name))[1])::uuid,'consumer.selfie.upload')) or
      (bucket_id = 'meter-reading-photos' and public.has_association_permission(((storage.foldername(name))[1])::uuid,'meter.photo.upload')) or
      (bucket_id = 'payment-proofs' and public.has_association_permission(((storage.foldername(name))[1])::uuid,'payment.electronic.submit'))
    else false
  end
);

    then public.has_platform_role() or
      (bucket_id = 'consumer-selfies' and public.has_association_permission(((storage.foldername(name))[1])::uuid,'consumer.selfie.upload')) or
      (bucket_id = 'meter-reading-photos' and public.has_association_permission(((storage.foldername(name))[1])::uuid,'meter.photo.upload')) or
      (bucket_id = 'payment-proofs' and public.has_association_permission(((storage.foldername(name))[1])::uuid,'payment.electronic.submit'))
    else false
  end
);

create policy "authorized staff delete BWS private files"
on storage.objects for delete to authenticated
using (
  bucket_id in ('consumer-selfies','meter-reading-photos','payment-proofs')
  and case
    when (storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    then public.has_platform_role() or public.is_association_member(((storage.foldername(name))[1])::uuid)
    else false
  end
);
