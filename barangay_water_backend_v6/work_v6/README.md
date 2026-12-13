# Barangay Water System Backend – v0.6

Development backend scaffold. **Not production-ready.** This release adds the Phase 3E server-side meter-reading, offline synchronization, correction approval, device authorization, and reading-request foundations on top of v0.5.

## Phase 3E features

- Association-scoped meter-reading APIs for outstanding and completed readings.
- Explicit consumer assignments for meter readers; assignment creation is restricted to association staff with `consumer.manage`.
- Per-user Android device enrollment. New devices start as `pending`; authorized association staff can activate or revoke them.
- Batch sync endpoint with stable client UUID idempotency keys, per-item results, server receive timestamps, and retained submission records.
- One accepted meter reading per consumer and billing period remains enforced by the existing unique database constraint.
- Competing submissions are preserved for review. A later valid device-captured submission may replace the accepted reading only while no bill has been issued; an earlier or equal timestamp does not replace it. Once a bill exists, competing submissions require manual review. Device time is evidence, not cryptographic proof. Device time is not cryptographic proof.
- Reading correction history with old/new values, reason, edit number, requester, approver, device-captured timestamp, and server timestamps.
- Offline edit history can be included with the initial reading submission; first three edits apply automatically unless the reader has already moved on, and later edits wait for approval.
- First three corrections may be applied without separate approval. Fourth and later corrections require `reading.correct.approve` permission.
- The server detects a later reading by the same meter reader and requires approval when a previous reading is corrected after the reader has moved on.
- Treasurer reading requests, visible to assigned readers when a specific consumer is targeted; consumer-specific requests close when the reading is accepted.
- Audit events for accepted readings, conflicts, correction requests/decisions, device authorization/revocation, assignments, and reading requests.

## New API routes

All routes are under `/api/v1` and require a Bearer access token.

| Method | Route | Permission | Purpose |
|---|---|---|---|
| POST | `/reading-devices/enroll` | `reading.record` | Enroll this user's device (pending approval) |
| GET | `/reading-devices` | `devices.manage` | List association devices |
| POST | `/reading-devices/{device_id}/authorize` | `devices.manage` | Authorize device |
| POST | `/reading-devices/{device_id}/revoke` | `devices.manage` | Revoke device |
| POST | `/meter-readers/{reader_user_id}/assignments?consumer_id=...` | `consumer.manage` | Assign a consumer to a reader |
| DELETE | `/meter-readers/{reader_user_id}/assignments/{consumer_id}` | `consumer.manage` | Remove a reader assignment |
| GET | `/meter-readings/outstanding?billing_period_id=...` | `reading.view` | List assigned consumers without a reading |
| GET | `/meter-readings/completed?billing_period_id=...` | `reading.view` | List assigned completed readings and reader identity |
| POST | `/meter-readings/sync` | `reading.record` | Submit batch of offline/online readings |
| GET | `/meter-readings/sync/status` | `reading.view` | View this reader's recent sync results |
| GET | `/meter-readings/conflicts` | `reading.view` | List duplicate/conflicting submissions for review |
| POST | `/reading-submissions/{submission_id}/resolve?decision=retain_existing` | `reading.correct.approve` | Retain accepted reading or accept an unbilled candidate |
| GET | `/meter-readings/{reading_id}` | `reading.view` | View one reading |
| POST | `/meter-readings/{reading_id}/corrections` | `reading.correct` | Correct or request correction |
| GET | `/reading-corrections/pending` | `reading.correct.approve` | List pending correction approvals |
| POST | `/reading-corrections/{correction_id}/decision?approve=true` | `reading.correct.approve` | Approve/reject correction |
| GET | `/meter-readings/{reading_id}/history` | `reading.view` | View reading correction history |
| POST | `/reading-requests` | `reading.request` | Treasurer/staff creates reading request |
| GET | `/reading-requests` | `reading.view` | View open requests relevant to assigned consumers |

The permission catalog now includes `reading.correct.approve`, `reading.request`, and `reading.access_all`. Association Admins must grant these permissions to the appropriate staff roles. `reading.access_all` is optional; without it, readers see and submit readings only for explicitly assigned consumers.

## Setup

Requires Python 3.12+, PostgreSQL, and dependencies from `requirements.txt`. For a local containerized run, Docker Compose is also supported:

```bash
cp .env.example .env
# Edit .env: set POSTGRES_PASSWORD and replace SECRET_KEY with a strong random secret.
docker compose up -d db
docker compose build api
docker compose run --rm api alembic upgrade head
docker compose up -d api
```

The Compose API port is bound to `127.0.0.1:8000` only. OpenAPI/Swagger UI is available at `http://127.0.0.1:8000/docs`. This local stack is for development/testing; production deployment still needs managed secrets, TLS/reverse proxy, backups, monitoring, and a reviewed migration/restore process. To run without containers, create a virtual environment, install `requirements.txt`, set `DATABASE_URL` and `SECRET_KEY`, run `alembic upgrade head`, then start `uvicorn app.main:app --reload`.

### Database migration note

The v0.5 archive did not include a versioned Alembic migration. The v0.6 migration uses SQLAlchemy metadata `create_all(checkfirst=True)` to create missing tables on a clean development database and add missing Phase 3E tables to a database that already has the v0.5 schema. Review this migration against a database backup before using it with existing data. Do not downgrade a production database without a separately reviewed backup/restore plan.

## Tests

```bash
pytest -q
```

Tests require the dependencies in both requirements files. PostgreSQL-specific behavior (including concurrency and tenant isolation under simultaneous requests) must also be integration-tested against PostgreSQL; SQLite is not a substitute for production database validation.

## Android offline integration

The Android project includes local Room storage and WorkManager synchronization scaffolding, including association/device-scoped queued submissions to the configured Supabase sync Edge Function. Live authentication, device approval, assignment enforcement, and field behavior still require controlled validation. Camera/photo retention, offline correction/conflict UI, and Bluetooth printing also remain incomplete. See `docs/PHASE_3E_ANDROID_OFFLINE_CONTRACT.md` for the server contract.

## Important limitations before production

- No live database or production credentials are included.
- Android sync is not live: the client currently saves test readings locally and has no configured server URL/login/device enrollment flow.
- Camera upload/storage service and Bluetooth printing are not implemented in the current Android test app.
- Photo fields currently store a reference string only; an authenticated upload/storage service is still required.
- Reading schedule configuration and automated bill generation are later phases.
- Device timestamp can be altered by a rooted/modified device; the server records both captured and received timestamps and flags conflicts, but does not cryptographically attest the phone clock.
- Device and assignment management should be integrated with the Android staff UI.
- Add PostgreSQL concurrency integration tests, login throttling, refresh-token revocation, database row-level security, immutable audit protections, TLS, secret management, backup/restore drills, and independent security review before deployment.
- The API currently assumes the role permissions have been provisioned in the database and granted by an Association Admin.

## Version history

- v0.5: Association-scoped consumer and water-meter foundation.
- v0.6: Phase 3E server-side reading sync, duplicate/conflict handling, corrections, device authorization, assignments, and Treasurer reading requests.


## Phase 46 — Retry automatic billing after correction review

- Adds a database trigger on reading-correction status changes.
- When a pending correction becomes approved or rejected, the trigger retries automatic bill generation for that correction's association and billing period. This closes the gap where the Phase 44 reading-update trigger ran before the correction stopped being pending.
- The retry uses the existing idempotent bill-generation function; already-issued bills are not duplicated.
- The trigger function is `SECURITY DEFINER` with an empty search path and is not executable as a client RPC.
- Contract tests cover the trigger event, status transition, association/period lookup, and function exposure restrictions. These are source-contract tests, not a live PostgreSQL integration test.
- Migration: `202612010046_phase46_retry_auto_billing_after_correction_review.sql`.

## Phases 35–43 — Announcement recipients, acknowledgements, and privacy

- Phase 35 creates explicit announcement-recipient status, acknowledgement timestamps, reminder tracking, and recipient seeding for published announcements.
- Phase 36 adds permission-checked targeted publishing to selected active consumers while keeping the all-consumer publishing RPC backward compatible.
- Phase 37 delivers twice-daily reminders into the in-app notification inbox using pg_cron (00:00 and 12:00 UTC, equivalent to 08:00 and 20:00 Philippines time). This is in-app delivery; device push delivery still requires a push-provider integration.
- Phases 38–40 add the authorized recipient directory, acknowledgement report, and Sitio/Purok recipient grouping.
- Phases 41–43 restrict consumer announcement, comment, and reply visibility to explicitly assigned recipients; staff/platform access is retained through the existing permission checks.

## Phase 47 — RLS auth context performance

- Rewrites nine authenticated SELECT policies to use `(select auth.uid())`, allowing PostgreSQL to evaluate the auth identity once per statement instead of per row.
- Preserves the existing tenant, consumer-recipient, staff-permission, and platform-role authorization conditions.
- Contract tests cover the policy set and authorization predicates.
- The Supabase performance linter no longer reports auth RLS initialization-plan warnings for these policies. One separate multiple-permissive-policy warning remains on the consumers SELECT policies; the policies are intentionally left separate until their combined access behavior is independently reviewed.
- Migration: `202612010047_phase47_rls_auth_uid_initplan_optimization.sql`.
- Live PostgreSQL transaction test: `tests/sql/test_announcement_reminder_delivery_integration.sql` verifies recipient seeding, in-app reminder delivery, reminder counters, acknowledgement suppression, and rollback. It is a manual database integration test, not part of the ordinary pytest workflow.
## Phase 48 — Announcement recipient seed trigger hardening

- Revokes direct `EXECUTE` from `PUBLIC`, `anon`, and `authenticated` on `seed_announcement_recipient_status()`; it remains available to its existing announcement trigger.
- Pins the trigger function's `search_path` to empty and schema-qualifies all table references.
- Live verification confirmed neither `anon` nor `authenticated` can execute the function directly, the existing trigger remains installed, and publishing an announcement still seeds the active consumer recipient row. The test transaction was rolled back.
- Migration: `202612010048_phase48_restrict_announcement_recipient_seed_trigger.sql`.
## Phase 49 — Electronic payment consumer identity hardening

- Self-service GCash/Maya submission now requires an active `consumer` profile linked to the submitted consumer account. A staff or platform profile cannot use the consumer self-service path merely because it has a `consumer_id`; authorized staff still use the explicit `payment.electronic.submit` permission.
- The `SECURITY DEFINER` function pins an empty search path and schema-qualifies database objects.
- Live PostgreSQL transaction test confirmed a staff profile linked to a consumer is denied and no payment row is created. Test fixtures were rolled back.
- Migration: `202612010049_phase49_require_consumer_profile_for_self_service_electronic_payment.sql`.
- Manual integration test: `tests/sql/test_electronic_payment_consumer_profile_security_integration.sql`.
## Phase 50 — Consumer read policy consolidation

- Replaces the two permissive authenticated SELECT policies on `public.consumers` with one policy containing the same OR access paths: active consumer self-read, active association membership, or platform role.
- This preserves the existing row-access semantics while eliminating the multiple-permissive-policy performance warning.
- Live Supabase verification confirms the single `consumers_read_access` policy is installed and the performance linter now reports zero warnings.
- Migration: `202612010050_phase50_combine_consumer_read_policies.sql`.
