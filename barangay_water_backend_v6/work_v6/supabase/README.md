# Supabase migration workspace

This folder contains the Supabase-native migration work for the Barangay Water System.

## Phase 1: identity and tenant foundation

Migration: `migrations/202611300001_phase1_foundation.sql`

This creates:
- barangays and associations;
- user profiles linked to Supabase Auth identities (no passwords stored here);
- many-to-many association memberships;
- scoped roles, permissions, and role assignments;
- initial Row Level Security (RLS) read policies and security helper functions.

### Apply Phase 1

1. Open the Supabase project dashboard for the BWS project.
2. Open **SQL Editor** and create a new query.
3. Copy the complete contents of `migrations/202611300001_phase1_foundation.sql`.
4. Review the SQL, then run it.
5. Confirm the eight foundation tables exist in **Table Editor** and that RLS is enabled on each.
6. Do not put the Supabase service-role key or database password in GitHub or the Android app.

The migration file is committed to GitHub; it has **not** been executed against the live Supabase project. A GitHub commit is not a database deployment.

### Important security and integration notes

- Supabase Auth owns login credentials. `user_profiles.id` must equal `auth.users.id`.
- Trusted account-provisioning workflows must create Auth users and matching profile/membership rows. Phase 1 intentionally does not grant clients direct insert/update/delete access to identity, membership, or role tables.
- The service-role key is server-only and must never be shipped in the Android APK.
- Tenant data tables added in later phases must include an `association_id`, enable RLS, and use policies that check active membership and required permissions.
- The Android app must use the user's Supabase access token and must not rely on a client-supplied association ID as proof of authorization.
- Review policies with test users from two different associations before production. This initial foundation is not a complete production security audit.

## Phase 2: consumer and meter-reading domain

Migration: `migrations/202611300002_phase2_readings.sql`

This adds consumers, water meters, billing periods, reading devices, readings, offline submissions, correction history, sync events, reading requests, and reader assignments. Composite foreign keys prevent linking a consumer, meter, or period across associations. It stores image paths rather than image bytes; files will move to private Supabase Storage buckets in a later phase.

The Phase 2 policies currently grant tenant-scoped reads only. Writes are intentionally withheld until the validated RPC/Edge Function workflows are implemented and tested. Consumer self-read is restricted to the consumer linked to the authenticated profile.

Apply only after Phase 1 has been successfully applied. Use Supabase SQL Editor, review the complete migration, execute it, then verify each new table has RLS enabled. These SQL files are committed to GitHub but have not been run against the live Supabase database.

## Phase 3: billing, payments and audit

Migration: `migrations/202611300003_phase3_billing_payments.sql`

This adds association-specific rate plans, bills and bill items, GCash/Maya settings, billing penalty settings, cash/GCash/Maya payment records, partial-payment allocations, automatic/manual penalties, and audit logs. It uses association-aware foreign keys so a bill or payment cannot be linked across tenants. Payment and billing writes remain disabled for authenticated clients until the server-side workflows enforce staff permissions, electronic-payment verification, cash collection rules, and correct allocation balances.

Apply after Phase 2 and verify the new tables have RLS enabled. The SQL has been committed to GitHub but has not been executed against the live Supabase project.

## Next phases

## Phase 4: private file storage and staff provisioning

Storage migration: `migrations/202611300004_phase4_private_storage.sql`

Creates private buckets for consumer selfies, meter-reading photos, and payment proofs. Object names must begin with the association UUID, for example `<association_uuid>/<consumer_uuid>/selfie.jpg`. Upload/replace/delete policies require the matching association permission; reads are tenant-scoped. The migration also seeds permission codes used by these workflows.

Edge Function: `functions/provision-staff/index.ts`

This function provisions a Supabase Auth user, profile, association membership, and role assignment. It checks the caller's `staff.account.create` permission using the caller's JWT, validates that the selected role belongs to the requested association, rolls back partially created records on failure, and records an audit event. The temporary password is never returned by the function. The association administrator must securely provide it to the staff member using the printed-slip process.

### Deploying the Edge Function

From the Supabase CLI in this folder's project root, configure the project link and server secrets, then deploy `provision-staff`. Required server secrets are `SUPABASE_URL`, `SUPABASE_ANON_KEY`, and `SUPABASE_SERVICE_ROLE_KEY`. Keep the service-role key only in Edge Function secrets; never put it in GitHub or the APK. Before calling the function, create the relevant association role and grant it the `staff.account.create` permission.

These Phase 4 files are committed to GitHub but have not been executed or deployed to the live Supabase project. Test with two separate association users before real account provisioning.


### Phase 4 security correction

The Phase 4 migration was re-reviewed and repaired. The earlier committed version contained malformed SQL and overly broad file access rules. The current version uses strict UUID folder validation and separates read access by file category: selfies are limited to authorized consumer-record staff or the linked consumer; meter photos are limited to authorized reading staff or the linked consumer when photo visibility is enabled; payment proofs are limited to authorized payment staff or the linked consumer. Upload/update/delete rules require the corresponding association permission. Use the latest migration file from GitHub, not an earlier downloaded copy. This repair is committed but remains unexecuted and requires review in Supabase SQL Editor before deployment.

## Phase 5: offline meter-reading synchronization

Migration: `migrations/202611300005_phase5_reading_sync.sql`

This adds the authenticated `sync_meter_reading_submissions(jsonb)` database RPC and tenant-safe submission links. It accepts batches of 1–100 queued readings, verifies the signed-in reader's association permission, authorized device ownership, consumer assignment (or broader reading permission), active billing period, and active consumer. Each local submission ID is idempotent: retrying the same submission returns its stored result instead of creating another reading.

For competing offline devices, the latest valid device-captured timestamp is kept as the accepted reading, matching the current product rule that the latest valid input is final. Earlier submissions are retained and flagged as duplicates. If a later-captured valid reading arrives after an earlier one, the accepted reading is updated and the former accepted submission is marked duplicate. Equal timestamps do not replace the existing accepted reading. Sync events preserve the actor and result. Phase 52 (20261202105200_phase52_latest_valid_reading_wins.sql) changes the Phase 5 conflict comparison and status descriptions to enforce this rule; apply Phase 52 after Phase 5.

Edge Function: `functions/sync-meter-readings/index.ts`

The Android client sends its queued submissions to this function with the user's Supabase access token. The function forwards the caller JWT to the database RPC; it does not use or expose a service-role key.

### Required setup before testing

- Apply migrations 001 through 005 in order. Each migration is a one-time SQL migration; do not paste and rerun a migration that has already succeeded.
- Create the association's meter-reader role and grant `meter.reading.submit`. Grant `meter.reading.read` only where a reader is permitted to work beyond explicitly assigned consumers.
- Create a reading device row for the meter reader with `status='authorized'` and the matching `user_id` and `association_id`.
- Deploy the `sync-meter-readings` Edge Function.
- Test with two test associations, an assigned and unassigned consumer, a revoked device, a repeated client submission ID, and two devices syncing readings in both timestamp orders.

The Phase 5 SQL and Edge Function are committed to GitHub but have not been run or deployed in the live Supabase project. The database migration has not been validated against a live PostgreSQL instance. Do not use real consumer data until the migration and cross-association tests pass.


## Phase 6: reading correction workflow

Migration: `migrations/202611300006_phase6_reading_corrections.sql`

Adds two authenticated database RPCs:

- `request_meter_reading_correction`: records the old value, proposed value, reason, actor, edit number, and timestamps. The original meter reader can apply up to three corrections directly while they have not moved on to another consumer. Further corrections, or corrections after the reader has submitted a later reading in the same billing period, are held as `PENDING`.
- `review_meter_reading_correction`: only a user with `meter.reading.correct.approve` may approve or reject a pending request. A user cannot approve their own correction. Approval checks that the reading still has the expected old value to prevent overwriting a newer change.

The RPCs preserve the correction history in `reading_corrections` and add actor-attributed events to `reading_sync_events`. They are callable with the authenticated user's JWT; clients must not update reading rows directly.

Before testing, grant `meter.reading.correct` to meter-reader roles and `meter.reading.correct.approve` only to Association Admins or explicitly authorized approvers. The Phase 6 SQL is committed but has not been executed or validated against the live Supabase database.


## Phase 7: bill generation

Migration: `migrations/202611300007_phase7_bill_generation.sql`

The `generate_bills_for_period` RPC checks the caller's `billing.manage` permission, confirms the billing period belongs to the association, requires an active rate plan, and verifies that every active consumer has a synchronized reading with no pending correction. It then creates bills and itemized water/maintenance charges using a rate snapshot. The unique association/consumer/period key makes repeated runs safe: existing bills are not overwritten or duplicated.

Grant `billing.manage` only to authorized association staff. The RPC is committed but not yet run against the live database. Confirm the rate calculation and due-date policy with the association before production use.

## Phase 8: payments and partial allocations

Migration: `migrations/202611300008_phase8_payments.sql`

Adds:
- `record_cash_payment`: only staff with `payment.cash.record` can record cash collected in person. The logged-in staff account is stored as the recorder.
- `submit_electronic_payment`: consumers may submit their own GCash/Maya transaction reference and proof; authorized staff may submit on behalf of consumers if granted the permission. These payments remain pending.
- `review_electronic_payment`: only users with `payment.verify` can approve or reject pending GCash/Maya payments. The verifier and timestamp are recorded.
- `apply_payment_to_bill`: internal allocation helper supports partial payments and checks that the allocation does not exceed either the remaining payment amount or the outstanding bill balance, including recorded penalties.

Meter readers must receive `payment.cash.record` only if the association authorizes them to collect cash. They must not be granted electronic verification permission. GCash/Maya verification should be assigned to the treasurer or explicitly authorized verifier.

The payment migration is committed but has not been executed or tested against the live Supabase project. Before production, test partial payments, repeated client transaction IDs, overpayments, wrong-association bills, rejection, and verifier permissions. The app must show the association's treasurer-registered GCash/Maya destination separately; this workflow does not itself transfer money or verify a provider transaction automatically.


## Phase 9: overdue penalties and disconnection approvals

Migration: `migrations/202611300009_phase9_penalties_disconnection.sql`

Adds association-permission-checked workflows for:
- Applying one automatic penalty per overdue bill based on the association's flat or percentage rule and grace period.
- Adding a manually described penalty with the responsible staff member recorded.
- Requesting a consumer disconnection.
- Separate approval/rejection by an authorized approver; the requester cannot approve their own request.
- Recording the meter reader/staff member's physical disconnection result, date/time, and notes. Only an approved request can be executed.

The disconnection request queue is readable only by active association members and platform administrators. Actual physical disconnection is never triggered automatically by the database.

Grant `penalty.manage`, `disconnection.request`, `disconnection.approve`, and `disconnection.execute` only to the appropriate association roles. The Phase 9 migration is committed but has not been executed or validated against the live Supabase database.



## Phase 10: Android Supabase integration groundwork

The Android project now has:
- `SupabaseFunctionsApi.kt`: Retrofit contract for `POST /functions/v1/sync-meter-readings`, including the required `apikey` and user Bearer token headers.
- `SupabaseConfiguration.kt`: reads the project URL and public anon key from Android BuildConfig.
- `app/build.gradle.kts`: accepts Gradle properties `BWS_SUPABASE_URL` and `BWS_SUPABASE_ANON_KEY`.

Build with the Supabase project URL and public anon key as Gradle properties. The anon key is intended for client use; the service-role key and database password must never be included in the APK, source, or Gradle properties.

### Android integration gap identified

The existing Android `SyncWorker` still calls the old FastAPI route `api/v1/meter-readings/sync`. Its existing queued-reading model sends a device key, but the Supabase RPC requires the authorized database `device_id` UUID and `association_id` UUID. It also expects the exact Supabase payload field names and response statuses. Therefore the new Retrofit contract is groundwork only; the worker has deliberately not been switched over yet. Switching it before device enrollment and association context are implemented would cause failed or unsafe sync attempts.

Next Android tasks are to add association/device IDs to the encrypted session or local outbox, implement authenticated device enrollment/approval, upload meter photos to private Storage before submitting their paths, map the server's `ACCEPTED`/`DUPLICATE` results to local states, and only then switch WorkManager to this Supabase function. Preserve pending local outbox records during the transition.

To configure a local build, add these properties to the developer's local Gradle properties (not a committed file):
- `BWS_SUPABASE_URL=https://<project-ref>.supabase.co/`
- `BWS_SUPABASE_ANON_KEY=<public-anon-key>`

The Android interface and configuration files are committed, but the app has not yet been connected to a live Supabase project or built/tested with project credentials.



## Phase 11: announcements, comments and notification inbox

Migration: `migrations/202611300011_phase11_announcements_notifications.sql`

Creates association-scoped announcements, consumer comments, staff replies, comment view/reply event history, deletion requests, and per-user notifications. Key workflows:

- Only users with `announcement.manage` can publish association announcements. Publishing creates an in-app notification for active association members.
- An authenticated consumer profile can comment only on a published, unexpired announcement in their own association.
- Staff with `announcement.reply` can record that they first viewed a comment and reply. The first viewer, first replier, timestamps, and subsequent events are retained.
- Comment deletion is a request-and-review workflow. The requester cannot approve their own request; the comment is hidden while pending and either restored or deleted after review.
- Each user can read only their own notification inbox and mark their own notification as read.

Android contract: `barangay_water_android_v1/app/src/main/java/ph/barangaywatersystem/network/SupabaseCommunityApi.kt`. It includes feed, comments, replies, notification reads, and authenticated RPC methods. The Compose workspace now includes a community panel for publishing announcements, consumer comments, staff replies and notification reads. Comment deletion request/review RPC contracts are available but their moderation controls are not yet in the screen. This UI has not been field-tested.

Grant `announcement.manage` to publishers, `announcement.reply` to staff who handle comments, `announcement.comment.moderate` to staff who may request comment deletion, and `announcement.comment.delete.approve` only to Association Admins who approve/reject deletion requests. The Phase 11 migration and Android interface are committed but have not been executed/deployed or tested against the live Supabase project. The current consumer-comment policy expects consumer profiles to have active association membership as well as a linked consumer profile; ensure provisioning creates that membership.



## Phase 12: reading schedules, route assignment and reading requests

Migration: `migrations/202611300012_phase12_reading_schedules_routes.sql`

Adds:
- Association-configured monthly-day or interval reading schedules.
- Ordered reader routes, with each route assignment restricted to active consumers and an active association reader.
- Treasurer/authorized staff reading requests for a whole task or a specific consumer.
- In-app notifications to association members who have the `meter.reading.submit` permission.
- Completion recording by an authorized meter reader.

Grant `reading.schedule.manage`, `reading.assignment.manage`, and `reading.request` to the appropriate association roles. A route can be replaced by submitting its new ordered consumer list. The migration is committed but has not been executed or tested against the live Supabase project. Schedule storage is implemented; an external scheduler/notification delivery service is still required to create recurring tasks automatically. In-app notifications are stored in the notification inbox; push delivery is not configured yet.



## Phase 13: meter-reader device enrollment and approval

Migration: `migrations/202611300013_phase13_device_enrollment.sql`

Adds a two-step device process. A meter reader with the required enrollment and reading permissions registers a device, which remains `pending`. A separate user with `reading.device.approve` approves or revokes it; a reader cannot approve their own device. Approval/revocation records the actor and timestamp, writes an audit event, and sends an in-app notification to the reader. The Phase 5 reading-sync RPC already requires the device to be authorized and owned by the signed-in reader.

Android API contract: `barangay_water_android_v1/app/src/main/java/ph/barangaywatersystem/network/SupabaseDeviceEnrollmentApi.kt`. This is not yet wired to a device-registration screen or a persistent installation identifier. The app must generate and securely retain a stable per-installation device key; do not use an account password or Supabase secret as the device key.

The Phase 13 migration and Android API contract are committed but have not been executed or tested against the live project.



## Phase 14: initial password completion

Migration: `migrations/202611300014_phase14_password_completion.sql`

The app changes the password through Supabase Auth after re-authenticating with the current password. The migration adds a narrowly scoped RPC that clears `user_profiles.must_change_password` only for the authenticated user's own active profile.

## Android Supabase authentication and offline sync integration

The Android project now contains:
- `SupabaseAuthApi.kt` and `SupabaseSessionRepository.kt`: Supabase email/password sign-in, profile and active-association lookup, refresh-token restoration, initial password update, and reader-device enrollment.
- `SessionStore.kt`: encrypted access and refresh tokens using Android Keystore AES-GCM, plus user, association, and device context.
- `AppDatabase.kt` version 5 and `ReadingEntity.kt`: each new outbox row stores its association UUID and enrolled device UUID.
- `SyncWorker.kt`: Supabase Edge Function synchronization using the user's JWT; it uploads optional meter photographs to the private Storage bucket first and sends the resulting storage path, not image bytes, to the reading RPC.

The reader must first be provisioned in Supabase, have the correct association role/permissions and consumer route assignment, sign in with their Supabase email, request device enrollment, and wait for an administrator to approve the device. A reading saved before the new association/device context is available cannot be synchronized through the Supabase path.

Current integration status: the Android source now has Supabase-backed paths for authentication/session restore, association selection and effective permissions, initial password change, reader-device enrollment, offline reading sync and private meter-photo uploads, consumer records/provisioning, staff and role management, billing-period and outstanding-reading queries, reading-correction review, rate plans and bill generation, payment settings and payment operations, the consumer portal, disconnection workflows, reading schedules/routes, and the community announcement/comment/acknowledgement panel. The normal configured build selects these Supabase paths. Legacy FastAPI API contracts and fallback branches remain in the source for selected screens, so those paths must be either retired or kept deliberately supported; they are not a reason to deploy an unneeded FastAPI server if the Supabase path is used.

The current `SyncWorker` uses `SupabaseFunctionsApi` when Supabase is configured. It scopes queued readings by association and approved device, uploads an optional photo to private Storage, and then calls `sync-meter-readings` with the user's access token. This client-side implementation is present in the repository, but live synchronization still depends on deploying that Edge Function and applying the latest database migrations. A successful Android debug build proves compilation only, not live workflow readiness.



## Phase 15: reader query view

Migration: `migrations/202611300015_phase15_reader_query_views.sql`

Adds a security-invoker view for outstanding consumers in open/reading billing periods. It only returns consumers the signed-in reader is assigned to, or all association consumers when the reader has `meter.reading.read`. The Android reading panel now queries Supabase for billing periods and outstanding consumers when the project is configured. Outstanding consumers include the signed-in reader's assigned route order when available, with unassigned permitted accounts sorted after assigned route stops. The staff workspace also includes an association schedule configuration form for monthly day-of-month or recurring interval schedules.



## Phase 16: association GCash and Maya account settings

Migration: `migrations/202611300016_phase16_payment_settings.sql`

Adds a treasurer-controlled RPC for updating the association's GCash and/or Maya number. It checks `payment.settings.manage`, requires at least one valid number, and records the acting user in the audit log. The Android treasurer settings panel now reads and saves these values through Supabase when configured. Later Android integration phases now provide Supabase-backed cash collection, electronic-payment submission/review, and allocation flows when Supabase is configured. These paths are implemented in source but still require live testing; official receipt numbering and physical printer validation remain incomplete.



## Phase 17: treasurer payment read models

Migration: `migrations/202611300017_phase17_payment_operation_views.sql`

Adds security-invoker views for outstanding bills (including allocations and penalties) and pending GCash/Maya submissions. The views restrict staff to users with the relevant payment permission and consumers to their own bills. The Android treasurer panel now loads these lists from Supabase.

## Phase 18: payment verification and selected-bill allocation

Migration: `migrations/202611300018_phase18_payment_review_allocation.sql`

Adds a treasurer RPC that verifies a pending electronic payment and allocates it to the bill selected in the review panel, checking that the bill belongs to the same consumer and association. The Android treasurer panel now uses Supabase RPCs for cash collection and electronic-payment verification, and produces a digital receipt text with the payment ID and responsible user. A separate numbered/official receipt series is still not complete. The Android treasurer screen downloads payment screenshots from the private Supabase Storage bucket using the caller's authenticated session.



## Phase 19: consumer self-service portal

Migration: `migrations/202611300019_phase19_consumer_portal_views.sql`

Adds consumer-scoped views for the signed-in user's bills, meter readings, payment history, and association GCash/Maya destinations. Bills include allocated payments and penalties; meter-photo paths are returned only when the association's consumer photo visibility setting is enabled. The Android consumer portal now loads these records from Supabase, downloads visible meter photos through authenticated private Storage access, and submits GCash/Maya payments through the authenticated RPC. Optional proof images are uploaded to the private payment-proofs bucket before submission.



## Phase 20: consumer registration and printed login slip

Edge Function: `functions/provision-consumer/index.ts`

The consumer registration workflow requires an authorized caller with both `consumer.manage` and `consumer.selfie.upload`. The Android app creates a consumer UUID, uploads the required selfie into the private `consumer-selfies` bucket, then calls this function. The function verifies the upload exists, creates the consumer record, creates a confirmed Supabase Auth account with a generated login email and strong temporary password, creates the matching consumer profile and association membership, and records an audit event. Failed profile or membership creation triggers rollback of the Auth and consumer records.

The generated login email and temporary password are returned once to the authorized registrar and shown in the printed account slip. The password is not stored in the app database or returned by later queries. The consumer must change it on first login. The generated email is a login alias; no email is sent to the consumer.

Deploy with the Supabase CLI after setting the same server-only secrets used by `provision-staff`:
`supabase functions deploy provision-consumer`.
Never place the service-role key in the Android app. The Android consumer registration form now uploads the selfie and calls this Edge Function when Supabase is configured.

The Edge Function is committed but has not been deployed or tested against the live project. Before production, verify the Auth email policy, private Storage policy, duplicate account handling, password slip printing, and consumer first-login password change using test accounts.



## Phase 21: staff provisioning, association roles and permissions

Migration: `migrations/202611300021_phase21_staff_role_admin.sql`

Creates a standard Association Admin role for each association and grants its management permissions. Adds permission-checked RPCs to create association roles, replace a role's permission codes, and deactivate a staff member's membership in one association without deleting their global Auth account. Adds a scoped staff directory view that is visible only to callers with `staff.account.create`.

The Android staff-management panel now uses Supabase for association roles, permission catalogs, role permission updates, staff listing, and association-specific deactivation. New staff accounts are provisioned through the existing `provision-staff` Edge Function with a generated login email and temporary password; the app displays those credentials once on the printed staff slip.

Before using the panel, the first Association Admin must be securely provisioned and assigned to the association's seeded `Association Admin` role. The admin role must be reviewed, and permissions should be tested with separate test users. The migration and UI are committed but not applied or tested against the live project.



## First Association Admin bootstrap

Template: `FIRST_ADMIN_BOOTSTRAP_TEMPLATE.sql`

After all committed migrations (001–026 and 028–030) have succeeded in numerical order:
1. Create and confirm the first project Auth user in Supabase Dashboard → Authentication → Users.
2. Copy the template into SQL Editor and replace every `REPLACE_WITH_...` value with the real barangay, municipality, province, association name, Auth email, and admin first/last name.
3. Run it once for the first association. Repeat with the same Auth email and another association name if the same admin is responsible for more than one association.
4. Sign into the Android app using that Auth email and password.

This bootstrap must be run by the Supabase project owner in SQL Editor. Do not expose a public function that lets an arbitrary first user claim Association Admin. Review the generated association IDs and assigned role in Table Editor after execution.



## Phase 23: daily scheduled overdue processing

Migration: `migrations/202611300023_phase23_cron_overdue_schedule.sql`

Installs the Supabase PostgreSQL `pg_cron` extension and schedules one daily database-owner job. The job loops through active associations and calls the permission-guarded overdue penalty processor. The schedule is at 01:15 UTC (09:15 Philippines time). The overdue views calculate current overdue status from due dates and configured grace periods.

This is only active after the migration has been successfully executed in the Supabase project. Confirm the extension is available, then verify the named job in the Supabase Cron dashboard and inspect its run history. Penalties are currently one automatic penalty per bill, not a recurring daily charge.

## Phase 24: billing configuration and Android administration panel

Migration: `migrations/202611300024_phase24_billing_configuration.sql`

Adds permission-checked RPCs to create a new versioned association rate plan and save grace-period/penalty settings. The Android staff workspace now includes a billing administration panel to view periods and rate plans, save new rate versions, configure overdue rules, generate bills for a selected period, and inspect overdue accounts.

Grant `billing.rate.manage` and `billing.settings.manage` only to authorized association staff. Bill generation still requires all active consumers to have synced readings and no pending corrections. The UI and SQL are committed but not yet run against the live Supabase database.


## Phase 25: reader device approval queue

Migration: `migrations/202611300025_phase25_device_admin_view.sql`

Adds a security-invoker view exposing enrolled reader device names, owner, status and approval timestamps only to users with `reading.device.approve`. The Android staff workspace now includes a queue to approve pending devices and revoke authorized devices. The database prevents a reader from approving their own device. Device keys are never exposed by the view.



## Phase 26: disconnection approval and field execution queue

Migration: `migrations/202611300026_phase26_disconnection_queue_view.sql`

Adds a permission-scoped view for disconnection requests. The Android staff workspace now lets authorized staff approve or reject requests, and lets authorized meter readers record the physical result for approved requests. The database RPCs preserve reviewer, executor, and timestamps and prevent the original requester from approving their own request.



## Phase 28: pending meter-reading correction review

Migration: `migrations/202611300028_phase28_correction_approval_queue.sql`

Adds a permission-scoped view for pending corrections and an Android staff panel to inspect the original/proposed reading, consumer, period, reader, edit number, reason and request time. Authorized reviewers can approve or reject through the existing audited RPC; the original reader cannot approve their own correction.



## Phase 29: comment deletion moderation UI

Migration: `migrations/202611300029_phase29_comment_deletion_queue.sql`

Adds an Association Admin-only pending deletion queue. The Android community panel now lets authorized moderators request deletion with a reason and lets a separate authorized Association Admin approve or reject the request. Approved comments are marked deleted; rejected comments are restored. The requester cannot approve their own request.



## Phase 30: official numbered payment receipts

Migration: `migrations/202611300030_phase30_official_receipts.sql`

A database trigger issues an association-specific, year-based receipt number when a cash payment is recorded as verified or an electronic payment is approved. Receipt numbers are unique within the association and year, and the receipt row records the issuing staff member and timestamp. Consumers, the issuing staff member, and staff with `payment.read` can read the receipt number under RLS. The Android cash and verified electronic-payment receipt text now includes the official number and continues to use the existing Bluetooth print workflow when a compatible printer is paired.


## Remaining work

The Supabase connection is still a partial integration, not a production deployment. The next tasks are:

1. Bootstrap the first barangay, associations, and Association Admin account safely; the Android selector for staff/consumer users with multiple active association memberships is implemented, but platform-admin association selection remains.
2. Test staff schedule and custom-order reader route assignment with separate staff/reader accounts; test offline corrections and duplicate submissions across multiple devices.
3. Complete billing: configure rate plans, generate bills automatically after the final reading, deliver consumer notifications, and provide bill printing.
4. Test official receipt numbering for cash and electronic payments, Bluetooth printer output, and full reconciliation/partial-payment scenarios.
5. Verify disconnection permissions and field execution with separate test accounts; verify daily overdue cron execution after Phase 23 is applied.
6. Complete staff and consumer account recovery, association settings, push delivery, and audit-history screens.
7. Execute all reviewed migrations in Supabase, deploy the Edge Functions, and run cross-association RLS/security tests with separate test users before real data is entered.

**Deployment status:** migrations 001–026 and 028–030 are committed to GitHub only. They have not been executed against the live Supabase database. Edge Functions have not been deployed. The Android project has passed selected GitHub Actions debug builds, but no APK has been configured with the project's public anon key or tested against live Supabase. Do not use it for real billing, consumer records, or payments yet.


## Phase 44: automatic bill issuance after the final valid reading

Migration: `migrations/202612010044_phase44_automatic_bill_generation_after_final_reading.sql`

An accepted synced meter reading now triggers a database check for the billing period. When every active consumer has a synced reading and there are no pending reading corrections, the database issues any missing bills using the association's active rate plan, creates the bill items, and inserts an in-app notification for each consumer. A unique bill constraint makes retries safe. The migration adds `bill_due_days_after_issue` to association billing settings, defaulting to 14 days and constrained to 1–90 days. If no rate plan exists, bills are not issued; the association must configure one first.

This is a database-triggered workflow, so it also runs when an accepted reading is inserted or corrected through a path that updates the meter-reading row. It does not itself deliver push notifications to devices. Apply the migration after migrations 001–043, then test using a dedicated test association with multiple consumers: verify no bill is issued before the last reading, bills appear immediately after the final valid reading, a pending correction delays issuance, retries do not duplicate bills, and each consumer sees only their own bill notification.

The migration and contract test are committed but have **not** been executed against the live Supabase project. Do not treat automatic billing as live until the migration is applied and the end-to-end test passes.


## Phase 45: configurable automatic bill due date

Migration: `migrations/202612010045_phase45_automatic_bill_due_date_settings.sql`

Association staff with `billing.settings.manage` can set `bill_due_days_after_issue` to a value from 1 through 90 using `save_bill_due_days_after_issue(association_id, due_days)`. The setting is recorded in the association billing settings row and audited. Automatic bill generation (Phase 44) reads this setting when issuing bills; the default remains 14 days. The Android billing administration panel exposes the setting.

Apply migrations 044 and 045 in order before using this setting. The setting and Android integration have passed or are undergoing repository CI checks, but have not yet been validated against a live Supabase project.
