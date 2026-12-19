# BWS deployment readiness and remaining work

**Status: development/testing only. Do not use the current build for real consumer records, official readings, or payments.**

This document reflects a read-only inspection of the linked Supabase project on 2026-12-19 and the repository state at that time. It does not apply migrations, deploy functions, change Auth settings, or modify production data.

## Current live Supabase snapshot

- Project status: `ACTIVE_HEALTHY`.
- The live migration ledger currently reaches Phase 52 (`phase52_latest_valid_reading_wins`). The repository's newer Phase 53, Phase 54, and Phase 55 migrations are **not yet applied** to the live database.
- All 35 listed public tables have Row Level Security enabled.
- Three private Storage buckets exist: `consumer-selfies`, `meter-reading-photos`, and `payment-proofs`.
- One scheduled job exists: `bws-announcement-reminders-twice-daily` (00:00 and 12:00 UTC).
- Only `provision-association` is currently deployed as an Edge Function. The repository also contains `provision-consumer`, `provision-staff`, `sync-meter-readings`, and `apply-overdue-penalties`; these still need deployment and live verification.
- Supabase security checks report leaked-password protection disabled and 27 `SECURITY DEFINER` functions executable by the authenticated role. The latter is a review finding, not proof that all 27 are unsafe: many are intended authenticated RPCs with caller/tenant checks. Review each function and its grants; do not blanket-revoke access needed by the app or RLS.
- The linked project contains initial organization/configuration rows, but no consumer records were present in the inspected consumer table. Live role-based and tenant-isolation tests have not been completed.

## Verified repository work

- Backend v0.6 CI workflow #313 passed before the latest review corrections.
- Phase 53 adds full-payload binding to Supabase offline-sync idempotency.
- Phase 54 protects a bill-linked reading from later sync replacement while preserving Phase 52's latest-valid-capture-wins rule before bill issuance.
- Phase 55 serializes offline sync with manual and automatic bill generation by locking the referenced billing-period rows in deterministic order.
- The Phase 54/55 SQL migrations and contract tests are committed in the repository. Contract tests are not a substitute for executing these migrations and concurrency scenarios on PostgreSQL.

## Remaining work, in priority order

1. Finish CI verification for the latest Phase 54/55 fixes.
2. Add PostgreSQL-backed execution and concurrency tests for sync racing manual/automatic bill generation, same-UUID changed-payload retries, and post-bill conflict retention.
3. Review all migration changes in order, then apply the approved Phase 53–55 migrations to the linked Supabase project only after the test and backup plan is approved.
4. Deploy and verify the four remaining Edge Functions: consumer provisioning, staff provisioning, meter-reading sync, and overdue-penalty processing.
5. Verify Supabase Auth configuration, including enabling leaked-password protection, session expiry/revocation, and account recovery.
6. Audit authenticated `SECURITY DEFINER` RPCs individually. Confirm every exposed business operation checks caller identity, association scope, and required permission; keep internal trigger/helper functions non-executable by client roles where appropriate.
7. Test RLS and Storage access using separate consumer, reader, treasurer, and Association Admin accounts across at least two associations. Verify cross-association reads and writes are denied.
8. Test the complete workflows against live Supabase: registration/provisioning, device enrollment, assignments, offline sync, corrections, billing, partial payments, GCash/Maya review, receipts, penalties, disconnection approval/execution, and announcements.
9. Finish Android integration review. The Android README records code for the major workspaces, but some legacy screens still use the older FastAPI path; identify, port, or explicitly retire those paths.
10. Complete physical-device tests: offline queue recovery, photo upload retries, Bluetooth printing, session expiry, account recovery, and the consumer statement/receipt flows.
11. Verify audit-log immutability, backup/restore, monitoring, and independent security review.
12. Configure stable Android release-signing secrets privately, then produce and test the signed update APK. Debug APK success is not release readiness.
13. Conduct controlled field testing before enabling real users, readings, or payments.

## Owner actions that will be needed

- Enable leaked-password protection in Supabase Auth settings before real account provisioning.
- Approve the reviewed Phase 53–55 migration deployment after PostgreSQL validation and backup confirmation.
- Provide separate test accounts for consumer, meter reader, treasurer, and Association Admin roles, ideally across two associations.
- Configure stable signing secrets in GitHub Actions when the release build is ready.

No service-role key, database password, or signing secret should be committed to the repository or sent in chat. The Android app may contain only the Supabase project URL and publishable/anon key; privileged operations must remain server-side.
