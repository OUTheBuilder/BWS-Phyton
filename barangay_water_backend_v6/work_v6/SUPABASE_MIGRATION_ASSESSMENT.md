# Supabase Backend Migration Assessment

Status: assessment and implementation plan only. This document does not deploy anything, connect to the Supabase project, run migrations, or change the Android application.

## Decision

The target architecture is Supabase-first and does not require a running FastAPI server:

- Supabase PostgreSQL is the system of record.
- Supabase Auth replaces the scaffold's custom username/password and locally signed JWT login.
- Supabase Storage holds consumer selfies, meter-reading photos, and payment proof images; private buckets and authorization policies are required.
- Supabase Row Level Security (RLS) enforces barangay, association, consumer, and staff access boundaries.
- PostgreSQL functions (RPC) handle transactional operations and invariants.
- Supabase Edge Functions handle trusted workflows that need request validation, privileged Auth administration, orchestration, or external integrations.
- The Android client uses the Supabase client/API with the user's authenticated session. Offline reading sync remains a server-validated transactional operation.

Supabase does not execute the existing Python FastAPI application. Its routes must be ported; Edge Functions are TypeScript/Deno functions, not a Python FastAPI runtime.

## Repository reviewed

Current backend: `barangay_water_backend_v6/work_v6`, scaffold version 0.6.

FastAPI route modules and route groups found:

| Existing module | Current responsibilities | Supabase migration target |
|---|---|---|
| `auth.py` | username/password login, current-user profile | Supabase Auth; profile and tenant membership tables; session/JWT validation |
| `staff.py` | staff creation/listing, password change, deactivation | Edge Functions for admin-created users/deactivation; Auth password update; RLS-protected staff profiles |
| `organizations.py` | barangays, associations, admins, roles, permissions | PostgreSQL tables/RPC; Edge Functions for privileged Auth account creation |
| `consumers.py` | consumer CRUD, consumer account creation, meter install/replacement, selfie upload/view | RLS-protected tables; Storage; RPC/Edge Functions |
| `readings.py` | device enrollment/authorization, assignments, outstanding/completed readings, offline batch sync, conflicts, corrections, requests, periods, photos | Transactional PostgreSQL RPC for sync/corrections/conflict handling; RLS; Storage; Edge Functions where orchestration is needed |
| `payments.py` | GCash/Maya settings, cash payments, online submissions, treasurer verification, proofs, receipts | RPC for atomic payment/allocation/verification; private Storage; RLS |
| `billing.py` | penalty settings, overdue assessment, manual penalties, penalty listing | SQL/RPC with decimal-safe calculations, idempotency and audit records; scheduled assessment must be designed |
| `consumer_portal.py` | consumer profile, bills, readings, payment accounts, online payment submissions | RLS-protected reads and RPC/Edge Functions for payment submission; private Storage |
| `health.py` | health endpoint | Supabase project health/monitoring; optional lightweight Edge Function |

The database models include barangays, associations, users, roles, permissions, consumers, water meters, billing periods, readings, bills, payment settings, and operational/audit records. The existing code uses association IDs on operational records and includes unique constraints for consumer account numbers and readings/bills per billing period.

## Migration principles

1. Preserve existing business rules and API contracts where possible; do not silently simplify workflows.
2. Use Supabase Auth user UUIDs as the identity key. Migrate the existing `users` table into a profile/membership model linked to `auth.users`; do not copy password hashes into a client-readable table.
3. Do not trust a client-supplied `association_id`, `barangay_id`, role, permission, actor ID, payment status, or approval decision. Derive identity from the verified Auth JWT and database membership.
4. Enable RLS on every tenant or personal-data table before exposing it through the Supabase Data API. Policies must enforce association/barangay membership and consumer self-access. Use private Storage buckets with matching policies.
5. Keep audit history append-only for ordinary application roles. Record the authenticated actor and server timestamp inside trusted database functions.
6. Use database transactions, row locks where necessary, unique constraints, and idempotency keys for offline reading sync and payment posting.
7. Use numeric/decimal database types for money; never use floating-point calculations for bills or penalties.
8. Keep GCash/Maya payment submission separate from confirmation. Consumer submissions remain pending until a treasurer or specifically authorized user verifies them. Meter readers record cash only when permitted.
9. Disconnection remains an approval workflow; overdue status alone must never physically disconnect an account.
10. Never put the Supabase service-role key, database password, or other privileged secret in the Android app, GitHub source, or a public configuration file.

## Recommended implementation phases

### Phase 1 — Schema and identity design
- Map every SQLAlchemy model and Alembic migration to a Supabase SQL migration.
- Design profiles, barangay memberships, association memberships, roles, permissions, and user-role assignments linked to Supabase Auth.
- Decide how a user can have more than one authorized association membership without weakening tenant isolation.
- Add/verify foreign keys and composite tenant constraints.
- Define RLS policies and test cross-association and cross-barangay denial cases.
- Create private Storage buckets and policies for selfies, meter photos, and payment proofs.

### Phase 2 — Core administration and consumer records
- Implement barangay/association setup, staff provisioning, role/permission assignment, consumer registration and account linking.
- Implement meter installation/replacement and protected selfie upload.
- Test that an admin cannot administer another association unless explicitly granted a valid higher-level scope.

### Phase 3 — Meter-reading operations
- Port device enrollment/authorization and consumer assignments.
- Port outstanding/completed reading lists and billing-period access.
- Implement batch sync as a single transactional database operation with stable client transaction UUIDs, duplicate/conflict retention, captured and received timestamps, and idempotent retries.
- Port the three-edit correction rule, moved-on approval rule, approval decisions, full history, and reading requests.
- Test simultaneous duplicate submissions and offline retries against PostgreSQL.

### Phase 4 — Billing and payments
- Port rate plans, bill generation, penalty settings, overdue assessment, manual penalties, partial payments, and balance calculation.
- Make overdue assessment idempotent and schedule it using a supported Supabase scheduling mechanism only after the rules are tested.
- Port cash collection and GCash/Maya submission/verification with immutable actor attribution.
- Generate receipt data and protect proof images.

### Phase 5 — Consumer portal and Android integration
- Port consumer profile, bills, readings, payment accounts, payment submission, and meter-photo visibility.
- Replace the Android test/local-only backend flow with Supabase Auth, secure data access, Storage uploads, and offline sync.
- Keep Bluetooth printing on-device; store digital receipt records regardless of printer availability.

### Phase 6 — Validation and go-live
- Add automated SQL/RLS tests for every role and tenant boundary.
- Add concurrency/idempotency tests for readings, corrections, billing and payments.
- Verify account recovery, session expiry, password change, audit immutability, private image access, backups and restore.
- Perform a security review before using real consumer records or money.

## Known gaps in the current scaffold

The repository README states that the backend is not production-ready and that Android live authentication/sync is not integrated. It also lists photo storage, Bluetooth printing, reading schedules, automated bill generation, PostgreSQL concurrency/tenant isolation tests, login throttling, token revocation, RLS, audit protections, backups and security review as incomplete or required before production.

The current Python routes are useful as a behavioral specification, but they are not automatically executable on Supabase. The port must be implemented and tested in phases. This assessment intentionally does not delete or replace the FastAPI scaffold.

## Connection and secrets

The Supabase project connection details must be configured only in secure project/hosting settings when required. Do not commit database passwords or service-role keys. The Android application may contain only the project URL and publishable/anon key; all privileged operations must be enforced by Auth, RLS, SQL functions, and Edge Functions.
