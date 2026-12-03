# Barangay Water System development progress

Last verified backend repository state: `main` at `4cf29f870c27ae7b46b75a6f7842edbea7babaa1` (Backend v0.6 checks passed). Latest Android change: `1f74b67571f196ab0fb71b653bae11ba32df7db2`; Android build status has not yet appeared, so it is not build-verified.

- Latest backend checks succeeded: https://github.com/OUTheBuilder/BWS-Phyton/actions/runs/46772402668
- Previous Android debug build workflow run #253 completed successfully: https://github.com/OUTheBuilder/BWS-Phyton/actions/runs/46547049817
- Disconnection queue actions now keep the busy state through queue reload after approval, rejection, and field execution; pending Android build verification.
- The offline reading correction now preserves the original submitted meter value; this change is compile/build verified.
- The Android app remains a development scaffold and is not field-ready. A successful APK build is not evidence of live backend integration or production security.

## Next unfinished milestones

1. Build-verify the latest disconnection queue busy-state fix, then continue closing remaining Android staff workflow gaps.
2. Run integrated tests against a configured Supabase project, including multi-association isolation, role permissions, audit history, and offline sync/conflict handling.
3. Apply and validate reviewed migrations and run field/end-to-end tests before any production use.

## Blockers / constraints

Live-project and field validation require the project owner's Supabase configuration, provisioned test users/devices, and a controlled test environment. Never commit service-role keys or other server secrets. Preserve the approved app icon and existing audit, isolation, permission, and synchronization rules.


## 2026-12-03 — association-scoped offline sync

- Latest Android debug workflow #46935159929 passed for main commit `9b6a62661a6812572eece5ba6e1246edffc32d2b`; debug APK artifact uploaded. Optional signed release APK was skipped because release signing secrets are not configured in GitHub Actions.
- Fixed an outbox isolation defect: Supabase sync now selects only readings matching the currently selected association and enrolled device. Queued rows from another association/device are left untouched for their proper context instead of poisoning the active batch and being marked rejected.
- This change preserves the existing server-side association/device checks; live Supabase behavior still requires integration tests with provisioned test accounts and devices.

## Next unfinished milestones

1. Verify this association/device-scoped outbox change in Android CI.
2. Complete live Supabase deployment and role/isolation/offline conflict tests.
3. Finish physical-device validation, including Bluetooth printing, session expiry, and end-to-end billing/payment/disconnection/announcement workflows.
