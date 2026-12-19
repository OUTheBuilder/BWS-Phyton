# BWS deployment readiness and remaining work

**Status: backend deployment advanced; application remains in controlled testing. Do not use for real consumer records or payments until the remaining account, role, and physical-device tests are complete.**

Last live verification: 2026-12-19. Project: `BWS Python Build` (`caidigwhqtiiedqixgcb`).

## Live Supabase status

- Project status: `ACTIVE_HEALTHY`, PostgreSQL 17.
- Applied the missing feature migrations needed by the current Android workspaces: Phase 12 (reading schedules/routes), Phases 15–19 (reader, payment, and consumer portal views/settings), Phase 21–22 (staff administration and overdue-bill read model), Phases 24–30 (billing configuration, device/disconnection/correction/comment queues, and official receipt series), Phases 31–33 (role delegation/audit and staff deactivation guards), and the effective-permissions RPC.
- Applied Phases 53–60: full-payload offline-sync idempotency, issued-bill reading lock, shared billing-period serialization, trusted overdue-penalty scheduler, daily penalty cron, anonymous RPC execution revocation, recurring reading-task generation, and a service-role-only session-revocation helper.
- Verified the required views and RPCs now exist, including consumer bill/reading/payment portal views, outstanding readings/bills, pending electronic payments, overdue bills, staff directory, reading-device directory, disconnection queue, correction queue, comment-deletion queue, official payment receipts, and effective-permission lookup.
- Verified the Phase 53/54/55 sync-function guards are present in the live database.
- Verified all four previously missing Edge Functions are active: `provision-consumer`, `provision-staff`, `sync-meter-readings`, and `apply-overdue-penalties`. `provision-association` remains active.
- Verified the daily overdue-penalty job `bws-overdue-penalties-daily` is active at 00:00 Philippines time (16:00 UTC), and the recurring reading-task job `bws-reading-schedule-task-generation` is active at 00:05 Philippines time (16:05 UTC). The existing announcement reminder job remains active at 00:00 and 12:00 UTC.
- Executed the recurring reading-task scheduler once in a no-schedule test state; it returned zero created tasks as expected. No real reading tasks or consumer data were created.
- Created an exact rollback snapshot of the pre-Phase53 offline sync function in the repository under `supabase/rollback/`.
- All 35 public tables inspected earlier had RLS enabled; three private Storage buckets exist: `consumer-selfies`, `meter-reading-photos`, and `payment-proofs`.

## Security findings and actions

- Phase 58 explicitly removed anonymous execution from the newly restored privileged RPCs. Live checks confirm the affected RPCs are executable by authenticated users where intended, but not by `anon`; the payment-receipt trigger function is not client-executable.
- The staff directory view was changed to `security_invoker=true` so it also obeys the querying user's base-table RLS policies.
- Supabase's remaining security warnings include 39 authenticated-executable SECURITY DEFINER RPCs. These are application RPCs and helper functions; they still need a function-by-function authorization review and role-based tests. Their presence alone does not prove a vulnerability.
- Leaked-password protection remains disabled in Supabase Auth. This must be enabled in the Supabase Dashboard before real users are onboarded.
- No service-role key or database password is stored in the Android app or committed to the repository.

## Android work and remaining gaps

- Individual consumer PDF statement generation and save-to-device are in the app source.
- Bulk long-bond statement PDF generation now supports 9 or 12 statements per 8.5 x 13 inch sheet. The app queries the selected association and billing period. Latest debug build #316 passed; the later penalty-inclusive total adjustment still needs its own build verification.
- Official receipt numbering/series now exists in the live database through Phase 30. The receipt trigger creates a unique association/year sequence when an electronic payment becomes verified. Full Android receipt display/printing still needs live validation.
- Consumer self-application and admin approval queue are not implemented.
- In-app OTP account recovery is not implemented. Admin-assisted password reset source code and a service-role-only session-revocation helper are in the repository, but the `admin-reset-account-password` Edge Function has not been deployed or connected to Android; it is not available to users yet.
- Device push delivery is not integrated; the existing twice-daily reminder job creates in-app notifications, not FCM push alerts.
- Automatic recurring reading-task creation from saved schedules is not implemented. Schedule configuration and reader routes exist.
- Bluetooth ESC/POS receipt printing code exists but requires physical printer validation.
- Some legacy Android screens still contain FastAPI paths. Confirm each is either fully superseded by the Supabase path or intentionally retained before removing the legacy backend.
- Consumption analytics, maintenance/repair management, and infrastructure mapping remain later enhancements, not core-release blockers.

## Required release validation

1. Enable leaked-password protection in Supabase Auth.
2. Run authenticated tests with separate Association Admin, treasurer, meter-reader, and consumer accounts across at least two associations. Verify cross-association reads/writes are denied.
3. Test live registration/provisioning, staff role changes, offline reading sync, photo uploads, corrections, billing, partial payments, GCash/Maya verification, official receipt creation, penalties, disconnection approval/execution, and announcements.
4. Verify both scheduled jobs through their first scheduled runs and inspect cron/job logs.
5. Test both PDF layouts with real association bills and print on a physical long-bond printer at 100% scale. Validate penalty and payment totals against the ledger.
6. Test Bluetooth printer pairing, offline queue recovery, session expiry, and account recovery on actual Android phones.
7. Complete consumer self-application/approval, in-app OTP recovery, and push delivery if they remain mandatory for initial barangay use. Recurring reading-task generation is now implemented in the database scheduler.
8. Verify backup/restore and audit-log immutability; complete an independent security review.
9. Configure stable release signing privately in GitHub Actions, produce a signed release APK, and verify it updates an existing installation.
10. Run controlled field testing before opening the system for real collections and official records.

## Owner actions still required

- Enable leaked-password protection in Supabase Auth settings.
- Provide separate test accounts for the four main roles, preferably across two associations, or create them through the authorized association administrator workflow.
- Provide/confirm the private Android release-signing secrets in GitHub Actions when the release build is ready. Never send signing passwords or service-role keys in chat.
- Validate printed statements and Bluetooth receipts on the actual phones and printers to be used by the barangay.

The project is not yet certified production-ready. Passing CI, applying database migrations, and deploying Edge Functions are necessary steps, but live authorization, accounting, and field tests are still required.
