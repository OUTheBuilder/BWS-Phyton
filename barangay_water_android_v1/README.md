# Barangay Water System Android – development starter

This is a development scaffold, **not a finished app or field-ready system**. The current APK opens the staff workspace / meter-reader local screen. It does not yet provide the complete role-based app agreed for barangay use.

## Open
1. Install Android Studio with Android SDK 35.
2. Open this folder as a project and allow Gradle sync.
3. Run on an Android device or emulator.

## Included foundations
- Kotlin, Jetpack Compose, Room, Retrofit, and WorkManager.
- Local meter-reading outbox and sync request/result models.
- Backend v0.6 login/profile/device-enrollment API contracts.
- HTTPS-only Retrofit client and Android Keystore AES-GCM token storage.
- WorkManager sync worker that submits pending rows and retains server conflict/rejection states.
- Reading list with local sync status.
- Backend URL entry saved on-device from the staff sign-in screen. Leave it blank to use local sample mode; enter the hosted HTTPS API base URL, including the trailing slash, when a backend is deployed.

## Not yet complete or verified
- The backend is not deployed and no production API URL is configured.
- The current app is not a complete set of Consumer, Treasurer, Association Admin, and Meter Reader panels. The current main screen is the staff/meter-reader workspace.
- Role-based navigation and complete workflows, reader assignment download, device approval management, conflict resolution and correction history, photo capture/upload, consumer/admin/treasurer screens, notifications, Bluetooth printing, and Android automated tests remain incomplete.
- The sync worker has not been tested against a deployed backend.
- Password-change-required accounts do not yet have a server-enforced password-change flow.

**Do not use this development build for real consumer records, meter readings, or payments.** A successful APK build only confirms that the Android project compiles; it does not confirm production readiness or a working live backend.
