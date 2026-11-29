# Barangay Water System Android – starter v0.1

Android Studio source scaffold; **not a finished app, not field-ready, and no APK is included**. Kotlin, Jetpack Compose, Room, Retrofit, and WorkManager foundations are set up.

## Open
1. Install Android Studio with Android SDK 35.
2. Open this folder as a project and allow Gradle sync.
3. Run on an Android device or emulator.

## Included
- Basic app entry screen.
- Room database and local reading outbox model/DAO.
- Retrofit sync request/result models matching the Backend v0.6 contract.
- Backend v0.6 login/profile/device-enrollment API contracts.
- A basic staff sign-in UI that calls login and `/auth/me`, then stores the token in the encrypted session store.
- An authenticated device-enrollment request using a stable per-install device key; the app displays the backend's returned enrollment status. The key survives staff sign-out.
- HTTPS-only Retrofit client and Android Keystore AES-GCM token storage (not yet wired into the screen).
- WorkManager network-constrained retry scheduling scaffold.

## Not yet implemented / tested
Password-change-required accounts are blocked only by warning text, not a server-enforced password-change flow. Reader assignment download, approval-state enforcement for device enrollment, actual authenticated outbox sync and response handling, correction history, conflict resolution, photo capture/upload, Admin/Treasurer/Consumer panels, notifications, Bluetooth printing, and Android automated tests remain unimplemented. The sync worker does not yet send readings. Do not use this starter for real meter readings.

Configure the backend URL at build time with `-PBWS_API_BASE_URL=https://your-backend-host/` (include the trailing slash). The API client rejects non-HTTPS URLs. No production backend URL is set in this repository. The auth/session pieces are not connected to the UI or sync worker yet.
