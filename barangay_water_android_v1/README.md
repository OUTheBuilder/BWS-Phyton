# Barangay Water System Android — development status

**Status: development build; not yet field-ready or approved for real consumer records, official readings, or payments.** Recent Android builds and backend checks have passed, but those checks do not prove live Supabase deployment or end-to-end behavior.

## Supabase configuration

For a local build, place these values in the developer's local Gradle properties file (do not commit it):

```properties
BWS_SUPABASE_URL=https://YOUR_PROJECT_REF.supabase.co/
BWS_SUPABASE_ANON_KEY=YOUR_PUBLIC_ANON_KEY
```

Use only the public anon/publishable key in the Android app. Never put a database password, service-role key, or other privileged secret in the APK, source repository, or chat. The URL must end with a slash.

## Current Android code inventory

The repository includes Supabase-connected code for:
- Authentication/session handling, association selection, consumer portal and consumer account provisioning.
- Meter-reading workspace, local outbox/offline sync, schedules, reader routes/assignments, correction review, and device enrollment/administration.
- Billing administration, penalty settings, bill generation, payment settings, cash recording, GCash/Maya submission review, proof-image viewing, official receipt retrieval, and Bluetooth receipt printing.
- Community announcements, comments/replies, notifications, and comment-deletion review.
- Disconnection approval/rejection and recording of field execution.

These are **code-presence findings**, not confirmation that every path works against the live project. Recent build checks have verified compilation for recent changes; backend checks have also passed. Live behavior remains unverified.

## Remaining release gates

1. **Deploy and verify Supabase:** review and apply migrations in order; deploy required Edge Functions; configure Auth, Storage, scheduled jobs, roles, permissions, and the first Association Admin. Phases 12, 15–19, 21–22, 24–30, 31–33, 53–58 and the effective-permissions RPC have now been applied. All five required Edge Functions are active. Live role-based and tenant-isolation testing remains pending.
2. **Run live role-based tests:** consumer, treasurer, Association Admin, and meter reader; include association-isolation and unauthorized-action tests.
3. **Validate critical workflows end to end:** offline reading sync and duplicate handling, correction approvals, bill generation, partial payments and allocation, payment verification and receipt attribution, private image access, disconnection approval/execution, and announcement acknowledgements.
4. **Test on physical Android devices:** Bluetooth printer compatibility, offline behavior, session expiry/recovery, and user-facing flows.
5. **Resolve remaining integration gaps:** some legacy screens still use the older FastAPI path; identify and either port or explicitly retire those paths. Complete security review, backup/restore validation, and release packaging.

## Feature-level items still outstanding

The following are release gaps, not claims that the existing screens are absent:

### Not yet implemented or not found in the current Android source
- Consumer self-application followed by an Association Admin approval queue. The current consumer workflow is admin-provisioned.
- Password recovery by in-app OTP and an admin-assisted reset flow. Initial password change is implemented; account recovery is a separate feature.
- Individual consumer PDF statement rendering and save-to-device are implemented in source.
- Bulk long-bond statement export now supports 9 or 12 accounts per 8.5 × 13 inch sheet. It queries bills scoped to the selected association and billing period. Android debug build #316 passed before the later penalty-total adjustment; rebuild and verify the adjusted totals before field use.
- Backend official receipt numbering/series is now installed in Supabase (Phase 30), with a unique association/year sequence on verified payments. End-to-end receipt retrieval, display, printing, and audit verification still need live testing.
- Device push delivery. The app has an in-app notification inbox and the database has twice-daily announcement reminders, but Firebase/FCM or another push provider is not integrated.
- Automatic recurring reading-task generation from saved schedules. Schedule configuration and reader routes exist; recurring task creation still needs a scheduler/workflow.
- The optional future additions of consumption analytics, maintenance/repair management, and water-infrastructure mapping. These remain later enhancements and must not delay the core water-system release.

### Implemented in source but not yet live- or field-verified
- Bluetooth ESC/POS receipt printing exists in `BluetoothReceiptPrinter.kt`; actual printer pairing, cash receipt output, and field reliability still need physical-device testing. This does not implement the missing PDF/bulk statement printing.
- Supabase-backed authentication, consumer/staff provisioning calls, billing, payments, correction review, disconnection, announcements, and offline sync have code paths in the app. They still depend on the missing Edge Function deployments and the latest unapplied migrations noted in the backend deployment-readiness document.
- Multi-association isolation, role permissions, and consumer privacy must be tested using separate live accounts across at least two associations.
- Final app-wide visual review, scrolling/navigation checks, and end-to-end phone testing remain release gates.

### Release packaging
- The latest recorded Android debug workflow #308 succeeded: https://github.com/OUTheBuilder/BWS-Phyton/actions/runs/48334701985
- That is a debug build, not a signed release APK. Stable release-signing secrets still need to be configured privately in GitHub Actions, followed by signed APK installation/update testing.

## Build and deployment distinction

GitHub Actions workflow `.github/workflows/android-build.yml` builds a debug APK. A successful build is not a live deployment, migration validation, security audit, or production-readiness certification. Do not use this development build for real consumer data or money until the release gates above are completed and verified.
