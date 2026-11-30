# Barangay Water System Android – development build

This is still a development scaffold, **not a finished or field-ready barangay system**. The app has a local meter-reading workspace and a partial Supabase integration. It is not yet a complete Consumer, Treasurer, Association Admin, and Meter Reader application.

## Configure Supabase for a local build

Create or edit the user's local Gradle properties file (do not commit it) and add:

```properties
BWS_SUPABASE_URL=https://YOUR_PROJECT_REF.supabase.co/
BWS_SUPABASE_ANON_KEY=YOUR_PUBLIC_ANON_KEY
```

Use the project's public anon/publishable key only. Never place the database password, service-role key, or any other server secret in the APK or GitHub repository. The URL must end with a slash.

The Supabase project must have the reviewed SQL migrations applied in numerical order, the Edge Function `sync-meter-readings` deployed, and the Auth users, profiles, association memberships, roles, and permissions provisioned before real sign-in can work.

## Implemented Android foundations

- Kotlin, Jetpack Compose, Room, Retrofit, and WorkManager.
- Supabase email/password sign-in, active profile and association lookup, refresh-token session restore, and initial password update.
- Access and refresh tokens encrypted using Android Keystore AES-GCM.
- Reader-device enrollment request through an authenticated Supabase RPC.
- Room outbox version 5 stores association and approved-device IDs for each reading.
- WorkManager submits pending readings through the authenticated Supabase Edge Function.
- Optional meter photos are uploaded to the private Storage bucket before the reading submission.
- Billing periods and outstanding consumer lists are queried from Supabase for the meter-reader workspace; assigned consumers are ordered by the reader's saved route order when available.
- Association staff can configure a monthly or interval-based meter-reading schedule and assign active consumers to individual meter readers in a custom order.
- A Supabase community panel supports announcement publishing, consumer comments, staff replies, notification inbox reads, moderator deletion requests, and Association Admin approval/rejection of comment deletion.
- A Supabase billing administration panel supports rate-plan versioning, grace-period/penalty configuration, bill generation for a selected period, and overdue-account review.
- A staff payment panel supports association GCash/Maya settings, cash payment recording, and pending electronic-payment verification/rejection.
- Association Admins can review pending meter-reader device enrollments and approve or revoke devices through a permission-checked Supabase queue.
- Authorized staff can approve/reject consumer disconnection requests, and authorized meter readers can record the physical field result for approved requests.
- Authorized association reviewers can inspect and approve/reject pending meter-reading corrections with the original and proposed values, reader, edit count, and reason.
- The treasurer's GCash/Maya association account settings panel reads and saves through an authenticated Supabase RPC.
- The treasurer panel loads outstanding bills and pending electronic payments from Supabase, securely views optional proof screenshots from private Storage, records authorized cash collections, and verifies GCash/Maya payments against a selected bill through authenticated RPCs. It generates a digital receipt text with an association/year-scoped official receipt number and responsible user; the existing Bluetooth receipt print path can print it when a compatible printer is paired.
- The consumer portal loads the signed-in consumer's bills, meter readings, payment history, and association payment destinations from Supabase; it displays meter photos only when visible and submits GCash/Maya payment references with optional private proof-image uploads.
- Consumer registration uploads the required selfie to private Storage and calls the server-side provisioning function to create the consumer record and Auth login; the generated login email and temporary password are shown once on a printable account slip.
- Association staff management now reads roles, staff, and permissions from Supabase; creates association roles, updates role permissions, deactivates association membership, and provisions staff with generated credentials through the server-side Edge Function.
- Existing local reading outbox, local corrections, and sync status display remain available.
- GitHub Actions automatically attempts a debug APK build on Android project changes.

## Still incomplete

- Some legacy Compose screens still call the old FastAPI API. The main Supabase reader, community, billing administration, treasurer payment, consumer portal, consumer provisioning, and staff-management paths have been connected, but they still need integrated live-project testing.
- A selector is now available when a user belongs to multiple active associations. The first Association Admin still needs to be bootstrapped and assigned the seeded Association Admin role; platform-admin association selection is not yet implemented.
- Reader device approval management screen, reading assignment download/route management, correction approval UI, comment deletion moderation controls, secure payment-proof image viewing, official receipt numbering, approved disconnection queue and physical execution screens, and Bluetooth receipt printing still need integration and testing. Payment review and cash collection UI are connected but need live end-to-end verification. The daily overdue cron schedule is committed but will not run until its migration is applied and verified in Supabase.
- No live Supabase migration has been applied or validated against the project, and no real user/device workflow has been field-tested.

## Build and testing

The GitHub Actions workflow is `.github/workflows/android-build.yml`. A successful workflow creates a debug APK artifact; it does not mean the app is production-ready or that it can connect to a configured Supabase project. Check the workflow run and artifact before installing.

**Do not use this development build for real consumer records, meter readings, or payments until the remaining screens, backend policies, migrations, and end-to-end tests are completed.**
