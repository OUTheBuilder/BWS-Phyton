# Barangay Water System development progress

Last verified backend repository state: `main` at `4cf29f870c27ae7b46b75a6f7842edbea7babaa1` (Backend v0.6 checks passed). Android changes are still under active development; see the latest workflow links below.

- Latest backend checks succeeded: https://github.com/OUTheBuilder/BWS-Phyton/actions/runs/46772402668
- Previous Android debug build workflow run #46935159929 completed successfully: https://github.com/OUTheBuilder/BWS-Phyton/actions/runs/46935159929
- Disconnection queue actions keep the busy state through queue reload after approval, rejection, and field execution.
- Offline reading correction preserves the original submitted meter value.
- The Android app remains a development scaffold and is not field-ready. A successful APK build is not evidence of live backend integration or production security.

## 2026-12-04 — offline sync compile repair

- Android workflow #47001230380 failed on commit `0a8b96d747fe1570d23e82d477d4350da6bacb0d`. The compiler reported an unresolved `pending` reference and an invalid suspend call in `SyncWorker.kt`: the missing-association/device branch tried to iterate the pending batch before it was declared.
- Corrected the branch to fail safely without modifying queued rows when there is no active association or enrolled device. The worker now obtains the association/device-scoped batch only after both context values are validated.
- Repair commit: `9e7e714f847321992dacebdb657f80ec68e2b257`. Its Android build must complete successfully before this repair or the scoped sync change is considered build-verified.

## Next unfinished milestones

1. Verify Android build for repair commit `9e7e714f847321992dacebdb657f80ec68e2b257`; fix any remaining CI errors before feature work.
2. Complete live Supabase deployment and role/isolation/offline conflict tests with provisioned test accounts and approved devices.
3. Finish physical-device validation, including Bluetooth printing, session expiry, and end-to-end billing/payment/disconnection/announcement workflows.
4. Review and validate migrations and security policies before production use.

## Blockers / constraints

Live-project and field validation require the project owner's Supabase configuration, provisioned test users/devices, and a controlled test environment. Release signing also requires the owner to configure stable signing secrets. Never commit service-role keys or other server secrets. Preserve the approved app icon and existing audit, isolation, permission, and synchronization rules.


## 2026-12-05 — retry-safe offline meter photo uploads

- Verified Android repair commit `9e7e714f847321992dacebdb657f80ec68e2b257` with successful workflow #47234495104; debug APK assembled and artifact uploaded.
- Found a retry hazard in the offline outbox: meter photos use deterministic object paths based on association, consumer, and client submission ID, but Storage uploads explicitly disabled upsert. If a photo upload succeeded and the subsequent reading submission failed, a retry could fail on the already-existing object and never submit the reading.
- Changed the authenticated Storage upload to `x-upsert: true`. Retries now replace the object at the same deterministic path rather than getting stuck on an existing object. The object remains in the private meter-reading bucket and still uses the user's access token and existing RLS policies.
- Code commit: pending workflow verification (see the commit created for this entry).
- Next: verify the Android build; then add focused tests for outbox association/device scoping and upload retry behavior. Live Supabase validation still requires provisioned test accounts/devices and a controlled project environment.


## 2026-12-06 — association-scoped local duplicate guard

- Verified the latest prior Android workflow #47452831332 completed successfully, including debug APK assembly and artifact upload. No workflow was active before this change.
- Found that the local duplicate-reading check queried only consumer ID and billing period. Although consumer IDs are expected to be globally unique, this omitted an explicit association boundary and could block a valid local reading if identifiers are reused across associations.
- Updated the Room DAO duplicate query to include association ID and updated the meter-reading save flow to pass the active row association. No database schema change is required.
- Code commits: DAO 1b128ec4c578175ef69de22442e1e38a57431c5f; UI caller 8e002125abf4c27d7a5a690c5b334faffebee786.
- Android workflow #47587778931 was queued after the DAO commit; the UI caller commit is part of the same branch head. Do not treat this change as build-verified until the workflow completes.

## Next unfinished milestones

1. Verify Android workflow #47587778931 after the association-scoped duplicate guard change; repair any failure before feature work.
2. Add automated tests for offline outbox association/device isolation, duplicate prevention, and retry behavior.
3. Complete live Supabase deployment and role/isolation/offline conflict tests with provisioned test accounts and approved devices.
4. Complete physical-device validation, including Bluetooth printing, session expiry, and end-to-end billing/payment/disconnection/announcement workflows.
5. Review migrations and security policies, then complete backup/restore and release-signing validation.


## 2026-12-08 — sync worker scope guard verification

- Verified commit `8af21c99f2973475b61c7f72d58d06991a3a94d7`: Android workflow #305 (run 47925727806) completed successfully. The Android debug APK build and artifact upload steps both passed.
- The sync worker now calls the same `ReadingSyncScope.contains` guard exercised by the unit tests before preparing each submission. The run produced the `barangay-water-debug-apk` artifact (about 10.2 MB); signed release upload was skipped because release-signing secrets are not configured.
- Added two further negative tests for blank active association and device IDs in commit `287235073acb715f5b3347f8b33d5a88908e8caf`. These tests are pending their own CI run and must not yet be described as passing.
- Remaining priority: verify the new tests, then expand coverage from the pure scope helper into DAO/outbox duplicate behavior and backend authorization. The app remains a development scaffold; no live Supabase tenant-isolation test, production security audit, or physical-device validation has been completed.


## 2026-12-09 — latest-valid offline reading rule documentation alignment

- Inspected current main branch and latest Android workflow before changes. Android workflow #306 (run 47957360841) completed successfully; debug APK assembly and artifact upload passed. The two added blank-context unit tests are included in tested commit 287235073acb715f5b3347f8b33d5a88908e8caf.
- Reviewed the Phase 5 sync RPC and Phase 52 migration. Phase 52 intentionally changes conflict resolution to the latest valid device-captured timestamp, matching the approved product rule that the latest valid input is final. The Supabase README and Edge Function header still described the superseded earliest-timestamp rule.
- Corrected both descriptions in commits ea9d2b5b8f7e1bce52f1824afe84c52b64bbc07f and 7a32352bee2a0d64be326f3981d082e484457e33. No SQL behavior or live database state was changed.
- Next: run backend contract tests and add stronger database-level integration tests for latest-wins ordering, idempotent retries, and cross-association denial. Live validation still requires the owner to apply reviewed migrations and provide test accounts/devices in a controlled Supabase project.


## 2026-12-11 — legacy FastAPI offline conflict rule aligned

- Corrected a confirmed inconsistency in the legacy FastAPI sync path: it previously promoted an earlier device-captured submission before bill issuance, contrary to the approved latest-valid-reading-wins rule.
- The resolution helper now promotes a later captured candidate only while no bill has been issued; older/equal candidates and all post-bill conflicts remain in manual review.
- Updated the API comparison, helper documentation, and unit contract test.
- Commits: helper `16722a98e9f9321ae531daaf500414889ceb8d30`; test `112940e2e8a6b8a950120f146ccc913659ec580e`; API `9393508b5fcca114b988de879894c09d292df9a4`.
- Verification pending: backend CI must run against the resulting main branch before this correction is considered verified. Live PostgreSQL concurrency and tenant-isolation tests remain required.

## 2026-12-12 — legacy FastAPI sync CI repair

- Inspected backend workflow #291 (run 48681481938). It failed in the backend test step: 5 failed, 162 passed. The failures exposed a stale variable name from the old earliest-capture implementation (promote_earlier_capture) and an outdated test expectation that a later capture should be held for duplicate review.
- Fixed the sync endpoint to use the current promote_later_capture decision consistently, link offline correction history to the resolved reading in both create/promote branches, and remove the undefined earlier-capture note variable. Updated audit action wording to latest-capture promotion.
- Updated integration coverage: a newer capture is promoted while the bill is unissued; an older capture remains in duplicate review without replacing it; equal-time submissions remain explicitly reviewable by an authorized conflict decision.
- Commits: API repair 213037bf6b59fc61280526456d740c2d8aea6c1b; integration tests b7c69aca395582a8b6bd10857e787b99060d8d2a.
- Verification: backend workflow run has not yet been returned for the test commit by the GitHub Actions lookup. Do not consider this fix verified until the backend test job, Compose validation, and image build pass.
- Next: verify backend CI. If passing, add issued-bill conflict coverage and database-level tenant isolation/concurrency tests. Live PostgreSQL/Supabase validation remains dependent on the owner's provisioned test environment and credentials.


## 2026-12-13 — backend CI verified and offline contract corrected

- Verified backend workflow #293 (run 48903083684) completed successfully: backend tests, Docker Compose validation, and backend image build all passed.
- Re-audited the backend README and Android offline contract against the Phase 52 migration, FastAPI sync endpoint, and Android Supabase sync worker.
- Corrected stale statements describing the superseded earliest-timestamp rule and stale claims that the Android client had no Supabase sync scaffolding. Documentation now distinguishes latest-valid-capture behavior before bill issue from manual review after bill issue, and avoids claiming live/field validation.
- No live Supabase database or production data was changed.
- Next: add PostgreSQL-backed integration coverage for competing offline submissions racing with bill issuance and cross-association denial. Current CI and SQL source-contract tests do not replace live PostgreSQL concurrency/RLS tests.


## 2026-12-14 — issued-bill offline conflict regression test

- Added an integration test that issues a bill against an accepted reading, then submits a later-captured offline candidate.
- The test asserts the bill-linked reading remains unchanged, the competing submission is retained as DUPLICATE_REVIEW, and the original accepted submission remains in history.
- Test commit: 373f9a53150df7dd3e8f628026610148f6006248. Backend workflow verification is pending; do not treat this scenario as verified until backend CI passes.
- Next: add PostgreSQL-backed race coverage for bill issuance versus offline sync and run cross-association RLS tests against a provisioned Supabase test project. SQLite integration tests and SQL source-contract checks do not prove PostgreSQL concurrency or live RLS behavior.

## 2026-12-16 — revoked reader-device sync regression coverage

- Backend workflow #297 failed because the cross-association test referenced AuditLog without importing it. The follow-up commit 0e03804313e002874d27d3206846638d499ac1b9 added the missing import.
- Verified backend workflow #298 (run 49432404918) passed all steps: pytest, Compose configuration validation, and backend image build.
- Added an integration regression test proving a revoked reader device cannot synchronize a reading and does not create a MeterReading, ReadingSubmission, or AuditLog row.
- Test commit: f225da0abc6203e75ff08ec20c300ff8765686ea. CI verification is pending for this new test.
- Next: verify the revoked-device test, then cover pending/unapproved devices and reader assignment revocation. PostgreSQL concurrency and live Supabase RLS tests remain separate requirements; no live database was changed.


## 2026-12-17 — pending reader-device rejection regression test

- Inspected latest main commit and related Actions runs before editing. Backend workflow #299 (run 49688410092) passed for revoked-device regression commit f225da0abc6203e75ff08ec20c300ff8765686ea.
- Added a companion integration test for a device whose enrollment status is still pending. It verifies sync returns REJECTED and creates no meter reading, reading submission, or audit row.
- Test commit: 3b52dc756d1e385b33acdae6fb21892e665a2b04. Verification is pending; do not count this new test as passing until its backend Actions run succeeds.
- Next: verify this test, then add reader-assignment revocation/withdrawal coverage and PostgreSQL concurrency tests for sync racing with bill issuance. Live Supabase RLS, physical-device workflows, backup/restore, and stable release signing remain unfinished and require owner-provisioned test credentials/devices or signing secrets.

## 2026-12-18 — reader-assignment removal sync regression coverage

- Verified backend workflow #300 (run 49940342040) passed for pending reader-device rejection commit 3b52dc756d1e385b33acdae6fb21892e665a2b04.
- Confirmed ReaderConsumerAssignment has no active/status field; assignment revocation in the current model is represented by removing the association row. Added a regression test that removes the reader-consumer assignment and then attempts offline sync.
- The test asserts the submission is rejected and creates no MeterReading, ReadingSubmission, or AuditLog record.
- Test commit: 0da6fe8b82801b08a7fffebeae201b32af4f2192. Its CI run is not yet verified.
- Next: verify the new test, then assess PostgreSQL race handling for offline sync versus bill issuance. Live Supabase RLS/concurrency, physical Android validation, Bluetooth printing, complete payment/disconnection workflows, backup/restore, and stable release signing remain outstanding.
## 2026-12-19 — offline submission idempotency scope hardening

- Verified backend workflow #301 (run 50190699906) passed for the reader-assignment-removal regression test commit `0da6fe8b82801b08a7fffebeae201b32af4f2192`.
- Found an idempotency-key scope gap in the legacy FastAPI sync endpoint: a repeated client submission UUID from the same association and reader could be reported as `ALREADY_SYNCED` even if the retry changed its consumer, billing period, or enrolled device.
- Updated the retry lookup to bind the client UUID to its original association, reader, consumer, billing period, and device key. Reusing the UUID outside that original scope is now rejected; exact-scope retries retain the existing idempotent response, including when a device has since been revoked.
- Code commit: `6900d60dd76ba32fedac013beff726ec73df554b`.
- Regression tests: `2b6599debe8cdc8b95e89595d531e85bf230389d` adds tests for UUID reuse with a different consumer and a different device. The Actions lookup has not yet returned a run for this commit; these tests and the change remain unverified until CI completes.
- Next: verify backend CI, then align the Supabase RPC's idempotency contract to reject same-scope UUID reuse with changed payload values and add PostgreSQL concurrency tests for bill issuance versus offline sync. Live Supabase RLS/concurrency, physical Android validation, Bluetooth printing, end-to-end billing/payment/disconnection workflows, backup/restore, and stable release signing remain outstanding.
## 2026-12-19 — Supabase offline idempotency payload binding

- Verified Backend v0.6 checks workflow #303 (run 50453455058) succeeded for test commit `2b6599debe8cdc8b95e89595d531e85bf230389d`: backend pytest, Compose validation, and backend image build all passed.
- Added Phase 53 migration `202612190001_phase53_idempotency_payload_binding.sql`. It hardens the Supabase sync RPC so reuse of a client submission UUID is accepted as an idempotent retry only when the original capture timestamp, previous/current/initial readings, local edit history, photo path, and comment match the stored submission. Existing association, consumer, billing-period, reader, and device scope checks remain in place.
- Migration commit: `74002776fc02a8794f2f3447edbff7381b1b3ac2`. Migration execution against PostgreSQL and its CI result are pending; do not treat the database behavior as verified yet.
- Next: add migration contract tests and PostgreSQL integration coverage for same-UUID changed-payload rejection, then concurrency tests for offline sync racing bill issuance. Live Supabase RLS/concurrency still requires an owner-provisioned test project and credentials.

## 2026-12-19 — Supabase offline sync idempotency contract test

- Backend workflow #304 passed for Phase 53 commit `74002776fc02a8794f2f3447edbff7381b1b3ac2`; dependency installation, backend tests, Compose validation, and backend image build all completed successfully.
- Added `test_offline_sync_idempotency_migration_contract.py` to assert that the Phase 53 migration fails closed if its expected RPC guard is absent and compares the complete immutable reading payload before accepting a duplicate retry.
- This is a source-contract test, not proof that the SQL migration has been applied or executed against a live PostgreSQL/Supabase database. Database-level execution and concurrency tests remain required.


## 2026-12-19 — protect issued bills from later offline reading sync

- Backend workflow #305 passed for the Phase 53 migration contract test (run 50453824860).
- Added Phase 54 migration `202612190002_phase54_lock_billed_readings_during_sync.sql`. It adds a bill-existence guard to the Supabase latest-capture-wins upsert, so a later offline submission cannot replace the reading referenced by an issued bill. The new submission remains preserved as a duplicate, with a more accurate resolution note.
- Added `test_billed_reading_sync_lock_contract.py` to check tenant-scoped bill-to-reading protection and the expected migration patch point.
- Phase 54 is committed but requires the next backend CI run and live PostgreSQL integration before it can be considered database-verified. This does not replace the required concurrency test for simultaneous sync and bill generation.


## 2026-12-19 — Phase 54/55 consistency, live Supabase audit, and consumer PDF statement

- Corrected Phase 54 so its bill-existence guard preserves the approved Phase 52 latest-valid-capture-wins comparison (`>`) instead of reversing it. Strengthened the contract test to assert the exact replacement clause.
- Added Phase 55 to lock every referenced `billing_periods` row in deterministic association/period order before offline submissions are processed. Manual and automatic bill generation already lock the same period row.
- Corrected the Phase 55 JSONB set-returning-function alias and tightened its contract test to check the replacement function body rather than the migration template's old function text.
- Backend workflow #318 passed after the serialization contract test correction. Backend workflows #319 and #320 passed for deployment-readiness and Supabase integration documentation updates. Backend workflow #321 passed for the consumer PDF statement contract test.
- Read-only inspection of the linked Supabase project confirmed the live migration ledger currently reaches Phase 52; repository Phases 53–55 remain unapplied. All 35 listed public tables have RLS enabled; three private Storage buckets and the twice-daily announcement reminder cron job exist. Only `provision-association` is deployed; consumer/staff provisioning, reading sync, and overdue-penalty Edge Functions remain undeployed.
- Read-only inspection confirmed the exact Phase 52 sync-function text required by the Phase 54 and Phase 55 migrations is present in the live database. No live database changes were made.
- Security review snapshot: leaked-password protection is disabled in Supabase Auth, and the linter flags 27 authenticated-executable SECURITY DEFINER functions. These require function-by-function review; do not blanket-revoke RPC access that the app or RLS policies intentionally need.
- Added an individual consumer bill PDF renderer and a save-to-device action in the Android consumer portal. The latest Android debug build workflow for this change is still pending; do not treat the PDF feature as build-verified until it completes.
- Remaining Android feature gaps include consumer self-application/approval, in-app OTP and admin-assisted password recovery, bulk 9/12-account long-bond statements, official receipt numbering, device push delivery, and automatic recurring reading-task generation. Bluetooth receipt printing code exists but needs physical-device validation.
- The app remains development-only. Live migrations, Edge Function deployment, role/isolation testing, full phone testing, backup/restore, security review, stable release signing, and field validation remain release gates.


## 2026-12-19 — Coordinated deployment work: live schema, Edge Functions, scheduled tasks, statements

- Live Supabase audit found that several Android-required views/RPCs were absent despite the base tables existing. Applied the missing Phase 12, 15–19, 21–22, 24–30, 31–33, and effective-permissions migrations. Verified the required consumer portal, outstanding reading/bill, payment, overdue, staff, device, disconnection, correction, comment-deletion, and official receipt objects now exist.
- Applied Phase 53–55 offline-reading protections and verified all three guards in the live sync function.
- Deployed and verified active Supabase Edge Functions: `provision-consumer`, `provision-staff`, `sync-meter-readings`, and `apply-overdue-penalties`; `provision-association` remains active.
- Applied Phase 56 trusted scheduler handling and Phase 57 daily overdue-penalty processing. Verified the daily job runs at 00:00 Asia/Manila (16:00 UTC).
- Applied Phase 58 to explicitly revoke anonymous execution from newly restored privileged RPCs and make the staff directory view security-invoker. Verified the affected functions are not executable by `anon`; authenticated access remains for intended app RPCs. Supabase critical-issue scan returned no critical findings. Remaining warnings: leaked-password protection disabled and authenticated-executable SECURITY DEFINER RPCs requiring continued per-function authorization review.
- Added Phase 59 recurring reading-task generation with an idempotent per-schedule/per-day run ledger and notifications to assigned reader-role members. Verified the cron job at 00:05 Asia/Manila (16:05 UTC) and executed the scheduler in a no-schedule test state; it created zero tasks as expected.
- Added Phase 60 service-role-only session revocation helper for future admin-assisted account recovery. Added source for `admin-reset-account-password`, but the Edge Function deployment was blocked and it is not live or connected to Android. Do not claim this feature is available.
- Added 9-up and 12-up long-bond bulk statement PDF export. Android debug build #317 passed after correcting totals to include penalties and payment allocations.
- Backend CI #329 passed for anonymous RPC revocation; #331–333 passed for recurring reading-task scheduler and notification behavior. The password-reset contract test initially failed due an incorrect assertion and was corrected in commit `0ec33dc658040b70281fd269b3e33292101830d0`; workflow #338 is running.
- Remaining mandatory go-live gates: enable leaked-password protection, implement consumer self-application/approval and in-app OTP recovery, complete account-reset deployment safely, live role/tenant tests with separate users, physical printer and phone testing, backup/restore validation, stable release signing, and controlled field testing.
- Live project currently has zero consumer records, bills, payments, and active reading schedules. No real operating records were seeded or fabricated during this work.


## 2026-12-20 — Actions state rechecked and release gates reprioritized

- Re-read the current `main` branch and the latest eight Actions runs before making changes. No workflow was running at inspection time.
- Android debug build #319 (run `50456995737`, commit `9cf355c68532b82bb423b9db9632f0c575fe0cd9`) completed successfully.
- Backend v0.6 checks #339 (run `50456937210`, commit `d5bc31529ff09035ad31e0973e1dada3b482be64`) completed successfully. Backend #338 (run `50456905754`) also passed after the preceding #337/#336 failures; no currently active run was found.
- The prior progress entry's statement that backend #338 was still running is superseded by the completed run result above. Android #319 is also now verified.
- The next mandatory application milestone remains consumer self-application with association-admin review/approval, followed by consumer in-app OTP recovery and a safely deployable admin-assisted reset. The app currently lacks the consumer self-application/approval flow; the admin reset Edge Function is source-only and was not deployed.
- Release blockers remain: live tenant/role tests with separate provisioned users, Android phone and Bluetooth printer validation, backup/restore evidence, enabling leaked-password protection, review of authenticated SECURITY DEFINER RPC grants, and stable release signing. Do not mark production readiness based on CI alone.
- No production database, credentials, secrets, user records, or live configuration were changed in this verification pass.
- Next implementation target: consumer self-application and admin approval, with tenant-scoped persistence, audit events, and negative authorization tests. Preserve the approved app icon and all existing association/device/offline-sync boundaries.


## 2026-12-21 — consumer self-application submission endpoint

- Verified prior consumer application review backend workflows #340 and #341 passed (runs 50650984516 and 50650988256).
- Added `create-consumer-application` Supabase Edge Function. It validates an active association, required identity/address fields, and a JPEG/PNG/WebP selfie up to 5 MB; stores the selfie in the existing private bucket under an association/application-scoped path; and creates only a pending application. It deliberately does not create an Auth identity or active consumer account.
- Added source-contract tests for association validation, file constraints, private storage path/rollback, and the no-account-before-approval rule.
- Commits: function `e82ac13360e12eccafa57247a5c41b714efecabb`; tests `78eea9e1ce54200d0de4db209c99c9b9723a65f1`.
- Backend workflow verification is pending. The function is source-only and is not deployed or connected to Android. Public endpoint abuse/rate limiting and applicant UI integration remain unfinished. Live testing requires the owner-controlled Supabase project and test associations; no production data was changed.
- Next: verify backend CI, then implement Android submission and association-admin review UI, followed by deploy-time endpoint protection/rate limiting and live tenant-isolation tests.


## 2026-12-23 — consumer application abuse throttling

- Inspected the current main branch and GitHub Actions before feature work. Android workflows #320 and #321 passed; backend workflows #340–#343 passed. No workflow was active at inspection time.
- Added Phase 62 migration 202612230001_phase62_consumer_application_rate_limit.sql: an atomic, association-scoped fixed-window counter with a service-role-only RPC. It stores a SHA-256 network bucket hash rather than raw IP addresses and allows up to 10 application attempts per network bucket per association per hour.
- Updated the public create-consumer-application Edge Function to enforce the limit before selfie upload, fail closed if the network bucket or limiter is unavailable, and return HTTP 429 when the limit is exceeded.
- Added backend source-contract coverage for rate-limit ordering, thresholds, RPC privileges, and private state.
- Commits: migration ef680b1011a6b1741cdf39a32c1aa850a5790e73; endpoint 02a4dddc711f71343efff9e50633bb806eea3568; tests 22ed4b9511eed0f23522834b56f6acc0cdf32294.
- Verification is pending. The migration has not been applied to the live Supabase project and the Edge Function has not been deployed. Android public application submission UI is still unfinished; the current Android app includes the staff-side review interface only.
- Next: verify backend CI; if successful, add the public application submission screen and safe association discovery path. Then provision consumer login only after approval. Live validation still requires owner-controlled Supabase test environment, valid association fixtures, and test accounts. Preserve tenant isolation, existing permissions/audit history, offline sync, and the approved app icon.


## 2026-12-24 — consumer application rate-limit CI assertion repair

- Inspected current main and all recent Actions runs before changes. Backend #344 and #345 passed; backend #346 failed in pytest (190 passed, one failed). Android #320 and #321 passed.
- Failure was a brittle source-contract assertion expecting the literal text `status: 429`; the Edge Function correctly passes the status as the second argument to its shared JSON response helper (`json(body, 429)`). The endpoint's rate limit still executes before selfie upload and fails closed on missing rate-limit service/network identity.
- Updated the test to assert the actual helper-call contract rather than a nonexistent Response initializer property. No runtime behavior or database schema was changed.
- Fix commit: d858973f1b86a2900962f703ae19ade5ff555384. Backend CI verification is pending.
- Next: verify the new backend workflow. If it passes, continue the Android public application form and submission integration; keep live Supabase migration/deployment, OTP recovery, physical-device/printer tests, backup/restore, and stable release signing as outstanding gates.


## 2026-12-25 — public Android consumer application entry

- Inspected current main branch and Actions before changes. Backend workflow #347 (run 51474558232) passed after the rate-limit contract repair; no relevant workflow was running at the start of this work.
- Added a minimal public read-only association directory Edge Function. It returns only active association IDs/names and barangay names, not contact details, account records, or consumer data.
- Added an Android public application API and Compose application screen reachable before staff sign-in. Applicants select an active association, enter required identity/address fields, select a JPEG/PNG/WebP selfie (maximum 5 MB), and submit to the existing rate-limited Edge Function. The UI states clearly that submission creates no login and waits for administrator review.
- Added backend source-contract tests for the public directory's data minimization and the existing application endpoint's server-side protections.
- Commits: directory 30d29e87e5d32c82fa9ed251ee80a2d0a87352ef; backend tests c11b8e29e431b7116ebf4bcc12da1c6ee3cc9a79; Android API eeb3f5a9ee794948a53d0c658e0016ecbfd7cb7c; Android form 6aaac46008bbe726e2b7b661b3e2aa571b2933d5; sign-in entry integration 0e920e56f9d5a59519e20626445a984cd6506612.
- Verification: backend and Android workflows were triggered by these commits and must complete successfully before this milestone is considered build-verified. The Edge Functions have not been deployed to the live Supabase project; the public directory and submission flow are not yet live-device verified.
- Next: inspect both workflows and repair any CI failures. Then complete camera-based selfie capture (rather than gallery-only selection), public submission error parsing including HTTP 429 messaging, consumer account provisioning after approval, and in-app OTP recovery. Live Supabase testing, RLS/tenant isolation, physical Bluetooth printer validation, backup/restore, and stable release signing remain outstanding.


## 2026-12-26 — repair public application CI failures

- Inspected latest main and recent GitHub Actions before editing; no workflows were active. Backend #349 failed one brittle directory source test because it rejected the word "consumer" even in a descriptive comment (192 other tests passed). Android #323 and #324 failed compilation at PublicConsumerApplicationScreen.kt:91 because Kotlin cannot smart-cast a delegated nullable property inside the coroutine.
- Corrected the backend contract to reject consumer/account data field names rather than harmless descriptive comments.
- Captured the nullable API in a stable local value inside LaunchedEffect before checking and invoking it, resolving the delegated-property smart-cast error without changing request behavior.
- Fix commits: Android f9c11e5185316c409765fafec92dec15644ffb24; backend test a50e3d00852ad0d7caf9fa7e1beb4e87ddc6ab4d. Verification workflows triggered by these commits are pending and must pass before this screen is build-verified.
- Next: inspect the new CI results, then add camera capture and improve structured HTTP error handling (especially rate-limit responses). Consumer login provisioning after approval and in-app OTP recovery remain unfinished. Live Edge Function deployment, Supabase RLS/tenant isolation, physical-device/printer tests, backup/restore, and stable release signing remain production gates.


## 2026-12-27 — consumer application camera capture

- Inspected current main and recent Actions before editing. Backend #350 and Android #325 both completed successfully; the latest main progress commit had no active workflow runs.
- Added an Android camera capture option to the public consumer application using the system camera activity result contract. Captures are compressed to JPEG, checked for a non-empty payload and 5 MB maximum, and submitted through the existing private-selfie upload endpoint. The gallery selection remains available.
- Implementation commit: 613fb23fced5348c2f07e8684d6b0963a5e2d866. Android build verification is pending.
- Important limitation: TakePicturePreview returns a preview-sized bitmap, not a full-resolution original. The UI must be tested on physical devices; a full-resolution FileProvider camera capture may be preferable if the reviewer requires higher image detail.
- Next: verify Android CI; then improve structured HTTP error handling (especially 429), complete approved-consumer Auth provisioning with rollback/audit, and OTP recovery. Live Supabase deployment, RLS/tenant tests, field printing, backup/restore, and release signing remain outstanding.


## 2026-12-28 — approved consumer login provisioning

- Inspected main and recent Actions before changes. Latest Android debug build #326 (run 52029651134) succeeded for camera capture commit; latest backend checks #350 (run 51869651673) succeeded. No relevant workflow was active at inspection.
- Added a separate `provision-approved-consumer` Edge Function. It requires a valid authenticated registrar, association-scoped `consumer.manage` permission, an application in the same association with status `approved`, and a matching active consumer/account number. It rejects duplicate consumer logins, creates an Auth user/profile/membership, writes an audit event, and rolls back created records if profile, membership, or audit insertion fails. The generated temporary password is returned once and the profile requires a password change.
- Added source-contract tests for association scoping, approved-state checks, duplicate prevention, rollback, audit, and one-time credential response.
- Commits: function `ea80ec08409778e3cb8a7c9053972d96823ccb46`; tests `e52cecb9fe28eeb8933d083b9b53ee53b9380d9f`. Backend CI triggered by these commits must pass before this implementation is considered verified.
- Important remaining integration: Android administrator review UI must call this new endpoint after approval and deliver the one-time credential through the approved printed account-slip flow. Do not expose the temporary password in logs, persistent application state, or ordinary list/detail responses.
- Live deployment, Supabase RLS/tenant-isolation testing, physical printer testing, OTP recovery, backup/restore, and stable release signing remain outstanding. No live project or production database was changed.


## 2026-12-29 — Android approved-consumer provisioning API contract

- Inspected current main and latest Actions before editing. Main was at progress commit 82c43a40357725f6b15a14a13d6c3ad6a79d5b8f. Backend #351 and #352 passed; Android #326 passed. No active workflows were listed.
- Added a dedicated Retrofit API interface for `provision-approved-consumer`, with a minimal request containing only association_id and application_id. The response models the one-time login email/password and mandatory first-login password change.
- Kept the existing `provision-consumer` API intact because it supports the separate staff-admin-created consumer workflow; changing its route/request would break that existing path.
- Added source-contract tests asserting the Android endpoint path and minimal request, plus the server-side approved-state, association scope, permission, and audit guards.
- Commits: Android API `e40177bc969f1fc4075e51d00f80ade73575cad9`; tests `3ded62d7e8b9168a854696a337408eddd7de5de6`.
- Verification pending: backend and Android workflows for these commits must complete successfully. This is API-layer integration only; the administrator review UI still needs a safe, retryable provision-and-print flow. Avoid placing temporary credentials in logs or long-lived UI state.
- Next: inspect CI; if successful, wire a retryable provisioning action into the approved-application review flow and show the temporary credentials only in a controlled printable account-slip confirmation. OTP recovery, live Supabase deployment/RLS tests, physical printer/device validation, backup/restore, and signed release remain unfinished.


## 2026-12-31 — Android build repair and consumer account-slip printing

- Inspected repository metadata, latest main commits, progress record, and 30 recent GitHub Actions runs before making changes. Repository main was at `63b2b3cd31c1bcb31da8a2b5e8fa3e14b15fb8b5`; Android #329 (run 52645446344) passed and Android #328 (run 52645432147) failed. No relevant workflows were active.
- Inspected Android #328 job logs. The failure was a missing symbol `ApprovedConsumerProvisioningPanel` in MainActivity at line 1171. The subsequent commit #329 added the referenced panel and its build passed, so no source rollback or speculative fix was needed.
- Implemented a controlled Bluetooth account-slip print path in `ApprovedConsumerProvisioningPanel.kt`: request Android 12+ BLUETOOTH_CONNECT permission at point of use, enumerate paired printers, require explicit printer selection, print account number/login/one-time temporary password with first-login-change and privacy instructions, and keep credentials in transient panel state until the operator clears it. Existing receipt printer transport is reused; no backend or tenant authorization behavior was changed.
- Commit: `1554837416d2e141e4cd06a25ffe871a7c9a75cf`. Android CI triggered by this commit is pending; physical printer output and device permission behavior are not yet field-verified.
- Next: verify Android build; then improve public application HTTP error handling and implement in-app OTP recovery. Release gates still include live Edge Function deployment, Supabase RLS/tenant tests, device and Bluetooth printer validation, backup/restore, password security settings, review of privileged RPC grants, and stable release signing. Preserve the approved icon, tenant boundaries, role permissions, audit history, and offline sync.


## 2027-01-01 — consumer application HTTP error handling

- Re-inspected the main branch, latest commits, progress record, and workflow runs before editing. Android #330 (run 52868617543) completed successfully for the Bluetooth account-slip implementation; Android #329 passed and #328's earlier missing-panel failure was superseded by #329. No active run was reported for the account-slip commit.
- Improved the public consumer application submission screen's error handling: HTTP 429 now gives explicit rate-limit wait guidance; 413 explains the selfie size limit; 400/422 can display a safe validation message from the API; authorization, missing endpoint, server errors, and network failures receive distinct user-facing messages. Unexpected server payloads are not shown wholesale.
- Implementation commit: 2f7ba7a22586f8f6548c1716dacaa944ef648aa2. Android CI verification is pending and must pass before this change is considered build-verified.
- Next: inspect the Android workflow for this commit and repair any failure. Then implement consumer in-app OTP recovery only after confirming the deployed server-side OTP contract and configured delivery channel. Existing project policy requires in-app/push OTP (no SMS) plus admin-assisted reset; do not invent a delivery mechanism. Live Supabase deployment/RLS validation, physical printer/device tests, backup/restore, security review, and stable release signing remain release gates.


## 2027-01-02 — current CI recheck and OTP recovery blocker

- Re-read the current `main` head, recent commits, development progress record, and latest Actions runs before considering further changes. Main is at `38a5ae3136c552afffb2c4a5d87640adbf38dd81`; Android debug build #331 (run `53061019093`) completed successfully for consumer application HTTP error handling. The latest returned Actions runs are completed; no relevant workflow is currently running.
- Confirmed the existing `admin-reset-account-password` Edge Function is source-only and has not been deployed. It returns a one-time temporary password to an authorized association administrator; it is not consumer self-service OTP recovery.
- Searched the current repository tree for OTP, push, FCM, Firebase, recovery, and device-token implementation. No OTP service, push-token registration, or configured in-app/push delivery implementation is present. The existing notification migration covers application announcements/notifications but does not establish a secure password-recovery delivery channel.
- Do not implement a guessed OTP flow or silently substitute SMS/email. The agreed requirement is in-app/push OTP (no SMS), and a secure delivery channel plus owner-controlled Supabase deployment/configuration is required before the server can issue and deliver recovery codes. No secrets or production configuration were changed.
- Next unblocker: owner must provide/configure an approved push/in-app delivery provider and credentials/configuration in Supabase secrets, then authorize deployment to the controlled Supabase project. After that, implement short-lived hashed OTP challenges, single-use verification, attempt/rate limits, audit events, and Android recovery UI; retain administrator-assisted reset as a separate flow.
- Other release gates remain: live multi-association RLS/role tests with separate test users, offline conflict tests against PostgreSQL, physical Android/Bluetooth printer testing, backup/restore validation, leaked-password protection, privileged RPC review, and stable release signing. Preserve the approved icon and existing tenant, permission, audit, and offline-sync boundaries.
