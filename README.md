# College WiFi Login

A small open-source (MIT) Android app that automatically logs in to the college captive portal at `http://172.16.16.16:8090`, so you don't have to tap through the portal every time you connect.

This is a standalone app, an alternative to MacroDroid/Tasker. It's generic: point it at any Sophos/Cyberoam-style portal with the same login form.

## Features
- Foreground service listens for Wi-Fi connections.
- Checks whether you're offline and whether the portal is reachable before doing anything.
- Sends `POST /login.xml` with `mode=191`, `username`, `password`, `a` (ms timestamp), `producttype=0`.
- Credentials stored with Android EncryptedSharedPreferences (AES-256).
- Backup periodic check every 15 minutes (WorkManager) in case the service is killed.
- Starts again after reboot if enabled.
- Manual "Test login now" button and last status shown in the app.

## Build
Requirements: Android Studio (or Android SDK + JDK 17).
1. Open the `college-wifi-login-app` folder in Android Studio.
2. Let Gradle sync.
3. Build > Build APK(s), or run on a connected device.

Without Android Studio:
```powershell
.\gradlew.bat assembleDebug
```
The APK is written to `app\build\outputs\apk\debug\app-debug.apk`.

## Use
1. Install the APK on your Android phone.
2. Open the app and enter your username and password. The portal address defaults to `http://172.16.16.16:8090`.
3. Tap **Save**, then turn on **Auto-login**.
4. Allow notifications (needed for the ongoing status notification) and disable battery optimization for the app if your phone offers that option for it.
5. Connect to the college Wi-Fi. The app checks the portal and logs you in within a few seconds. You can tap **Test login now** to check immediately.

## Security
- The portal address `172.16.16.16` is not unique to your college. A malicious network could use it and capture the password. The app only logs in when the portal responds and normal internet is unavailable, but only enable it on networks you trust.
- The app has no analytics, ads, or internet access beyond the portal check and login.
- Password is encrypted at rest and the app's backup is disabled.
