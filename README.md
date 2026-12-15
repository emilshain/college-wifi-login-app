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

## Testing on an emulator (sandbox)
Debug builds point the "are we online?" probe at `http://10.0.2.2:8090/generate_204` (the host machine from inside the emulator) and allow cleartext to `10.0.2.2`, so the whole login flow can be tested against a mock portal without touching the real college network.

1. Create an API 30 emulator (e.g. Pixel 3a, `system-images;android-30;google_apis;x86_64`) and start it.
2. On the host, run `python testing/mock_portal.py`. It answers the probe with 503 ("offline"), the portal page with 200, and `/login.xml` with `<status>LIVE</status>` if the form fields are valid. Requests are logged to `testing/mock_portal.log`.
3. Build and install the debug APK: `gradlew.bat installDebug`.
4. In the app, set Portal address to `http://10.0.2.2:8090`, enter any test username/password, Save, then Test login now.
5. Turn on Auto-login and toggle airplane mode (or reboot the emulator) to check the background re-login.

Release builds probe the real `connectivitycheck.gstatic.com` endpoint and only allow plain HTTP to `172.16.16.16`.

## Security
- The portal address `172.16.16.16` is not unique to your college. A malicious network could use it and capture the password. The app only logs in when the portal responds and normal internet is unavailable, but only enable it on networks you trust.
- The app has no analytics, ads, or internet access beyond the portal check and login.
- Password is encrypted at rest and the app's backup is disabled.
