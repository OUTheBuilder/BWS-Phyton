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

1. **Deploy and verify Supabase:** review and apply migrations in order; deploy required Edge Functions; configure Auth, Storage, scheduled jobs, roles, permissions, and the first Association Admin. The repository's deployment notes say the migrations/functions have not been applied/deployed to the live project.
2. **Run live role-based tests:** consumer, treasurer, Association Admin, and meter reader; include association-isolation and unauthorized-action tests.
3. **Validate critical workflows end to end:** offline reading sync and duplicate handling, correction approvals, bill generation, partial payments and allocation, payment verification and receipt attribution, private image access, disconnection approval/execution, and announcement acknowledgements.
4. **Test on physical Android devices:** Bluetooth printer compatibility, offline behavior, session expiry/recovery, and user-facing flows.
5. **Resolve remaining integration gaps:** some legacy screens still use the older FastAPI path; identify and either port or explicitly retire those paths. Complete security review, backup/restore validation, and release packaging.

## Build and deployment distinction

GitHub Actions workflow `.github/workflows/android-build.yml` builds a debug APK. A successful build is not a live deployment, migration validation, security audit, or production-readiness certification. Do not use this development build for real consumer data or money until the release gates above are completed and verified.
