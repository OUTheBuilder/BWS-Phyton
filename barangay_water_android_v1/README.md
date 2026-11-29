# Barangay Water System Android – starter v0.1

Android Studio source scaffold; **not a finished app, not field-ready, and no APK is included**. Kotlin, Jetpack Compose, Room, Retrofit, and WorkManager foundations are set up.

## Open
1. Install Android Studio with Android SDK 35.
2. Open this folder as a project and allow Gradle sync.
3. Run on an Android device or emulator.

## Included
- Basic app entry screen.
- Room database and local reading outbox model/DAO.
- Retrofit sync request/result models matching the Backend v0.6 response envelope.
- Backend v0.6 login/profile/device-enrollment API contracts.
- A basic staff sign-in UI that calls login and `/auth/me`, then stores the token in the encrypted session store.
- An authenticated device-enrollment request using a stable per-install device key; the app displays the backend's returned enrollment status. The key survives staff sign-out.
- HTTPS-only Retrofit client and Android Keystore AES-GCM token storage.
- WorkManager sync worker that sends pending rows with the staff token and only updates rows after matching server results.
- Server `SYNCED`/`ALREADY_SYNCED` outcomes mark a row synced; `DUPLICATE_REVIEW` and `REJECTED` are retained as review states; a device-authorization rejection is held as `WAITING_DEVICE_APPROVAL` and can be retried after the device is approved. Unknown or missing outcomes remain retryable.
- Reading list displays each row's sync status and any server-provided reason. Saving while signed in queues a sync attempt; saving while signed out remains local.

## Not yet implemented / tested
Password-change-required accounts are blocked only by warning text, not a server-enforced password-change flow. Reader assignment download, device approval management, sync conflict resolution UI, correction history, photo capture/upload, Admin/Treasurer/Consumer panels, notifications, Bluetooth printing, and Android automated tests remain unimplemented. The sync worker has not been built or tested against a deployed backend. Do not use this starter for real meter readings.

Configure the backend URL at build time with `-PBWS_API_BASE_URL=https://your-backend-host/` (include the trailing slash). The API client rejects non-HTTPS URLs. No production backend URL is set in this repository. The app has no production backend URL configured by default.
