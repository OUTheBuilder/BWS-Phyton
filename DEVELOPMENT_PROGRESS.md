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
