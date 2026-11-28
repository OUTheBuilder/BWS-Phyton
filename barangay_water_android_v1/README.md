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
- WorkManager network-constrained retry scheduling scaffold.

## Not yet implemented / tested
Login and secure token storage, reader assignment download, device enrollment, actual outbox save flow, authenticated sync response handling, correction history, conflict resolution, photo capture/upload, Admin/Treasurer/Consumer panels, notifications, Bluetooth printing, and Android automated tests. The sync worker currently retries when outbox items exist; it does not yet send them. Do not use this starter for real meter readings.

Configure the backend base URL and authentication before integration. For emulator localhost, the host is typically `10.0.2.2`; physical devices need the computer's LAN address or a deployed HTTPS URL. Do not use cleartext HTTP in production.
