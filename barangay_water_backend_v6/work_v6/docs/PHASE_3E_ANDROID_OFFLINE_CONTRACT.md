# Phase 3E – Android Offline Meter Reading Contract

This repository is the **FastAPI backend**. It now defines the server API and data rules for an Android offline-first client. It does not contain a compiled Android application or Bluetooth printer implementation. The Android project implements local Room persistence and WorkManager synchronization scaffolding; the contract below describes required behavior and remaining validation before field release.

## Local SQLite requirements

Keep these records locally until the server confirms them:

- `consumer_cache`: association ID, consumer ID, account number, name, address, current meter ID, last known reading.
- `billing_period_cache`: association ID, period ID, period code, start/end, status.
- `reading_outbox`: local UUID submission ID (primary key), association ID, consumer ID, period ID, previous/current reading, captured timestamp with timezone, device key, photo path, comment, status, attempt count, last error, created/updated timestamps.
- `reading_edit_history`: local edit UUID, submission ID, old/new values, reason, edit number, captured timestamp, pending approval flag.
- `sync_receipts`: client submission ID, server reading ID, server status, server received timestamp.

Use a UUID created once when the user confirms a reading. **Never generate a new submission UUID for a retry.** Store the reading and its outbox row in one SQLite transaction. Keep the photo file until the server confirms the submission or an administrator resolves the conflict.

## Sync workflow

1. Download only consumers assigned to the logged-in meter reader and the relevant open billing period while online.
2. Permit readings to be entered offline from cached data.
3. Add a confirmed reading to `reading_outbox` with status `PENDING_SYNC`.
4. Enqueue unique WorkManager work (network connected constraint) and also trigger sync when the app returns to foreground.
5. Send batches of up to 100 records to `POST /api/v1/meter-readings/sync`.
6. Match each response to the same `client_submission_id`.
7. On `SYNCED` or `ALREADY_SYNCED`, save the server reading ID and mark the outbox row complete.
8. On `DUPLICATE_REVIEW`, retain the local values and show a conflict/review indicator; do not delete or replace them.
9. On `REJECTED`, keep the row and display the reason so staff can resolve it.
10. On `RETRY` or network failure, keep the same UUID and retry with exponential backoff.

## Device enrollment

- Generate a random stable device key on first app setup and keep it in app-private storage.
- Call `POST /api/v1/reading-devices/enroll` while online.
- An Association Admin/authorized staff member reviews the device and calls `POST /api/v1/reading-devices/{device_id}/authorize`.
- Sync is rejected until the device is `active`.
- Revoked devices are blocked by the server; local unsynced rows must remain on the phone for manual recovery.

## Corrections

Keep every edit in `reading_edit_history`; do not replace the earlier value in local history. The backend permits the first three corrections without separate approval. The fourth and later corrections require approval. The backend also detects a later server-received reading by the same meter reader and requires approval when an earlier consumer is corrected after moving on. Client-provided flags are not trusted for this rule.

## Important timestamps and conflicts

Send `device_captured_at` as an ISO-8601 timestamp including a timezone offset. The server also records `received_at`. Device clocks can be inaccurate or changed, so a client timestamp is retained as evidence but is not cryptographic proof. The approved rule is latest valid device-captured timestamp wins only before a bill is issued. A later valid capture may replace the accepted reading while unbilled, with the former submission retained and marked superseded. Earlier or equal timestamps remain in conflict review. After bill issuance, no competing submission silently changes the billed reading; authorized manual review is required, with history and audit events preserved.

## API request example

```json
{
  "submissions": [
    {
      "client_submission_id": "b6a1d32c-11e7-4b55-b3c2-bb2e7d78f6f1",
      "consumer_id": "00000000-0000-0000-0000-000000000001",
      "billing_period_id": "00000000-0000-0000-0000-000000000002",
      "previous_reading": "120.000",
      "current_reading": "128.500",
      "device_captured_at": "2026-11-23T08:30:00+08:00",
      "device_key": "stable-random-device-key",
      "device_name": "Meter Reader Android",
      "photo_reference": null,
      "comment": null,
      "initial_current_reading": "128.000",
      "local_edits": [
        {
          "client_correction_id": "7d1b0f9d-1f3c-4eab-8c7f-6a22c9a6f101",
          "new_value": "128.500",
          "reason": "Rechecked meter dial",
          "device_captured_at": "2026-11-23T08:31:00+08:00"
        }
      ]
    }
  ]
}
```

Endpoint: `POST /api/v1/meter-readings/sync` (Bearer token required). The same batch may include a `corrections` array for edits to previously synchronized readings. Each correction carries its own stable `client_correction_id`, `reading_id`, new value, reason, and device-captured timestamp. Retry with the same IDs.

When local edits are included with a first submission, provide the starting value as `initial_current_reading` and every edit in order. The final edit must equal `current_reading`. The server preserves all edits and applies only the first three automatically; later edits or edits to a previous consumer after moving on remain pending for approval. If a duplicate conflict is resolved by an Association Admin, the admin's explicit candidate-acceptance decision is recorded and the local edit history is preserved.

## Remaining Android work before field testing

Remaining Android validation includes Room outbox transaction tests, background retry tests, camera/photo retention, assignment download and enforcement, offline correction and conflict review UI, staff login/device enrollment, and physical-device testing. This backend ZIP alone can be tested through its API, but it cannot yet demonstrate offline operation on an Android phone.
