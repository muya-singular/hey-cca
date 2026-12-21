# Hey CCA — Android voice assistant (0.3.0)

Native Android starter app for the Xiaomi Redmi Note 13 Pro 4G / Android 16 target.

## Included
- Kotlin + Jetpack Compose app shell.
- Tap-to-speak English speech recognition using Android `SpeechRecognizer`.
- Spoken responses using Android TextToSpeech.
- Shizuku API integration using the documented UserService mechanism and permission request.
- Voice command: **"restart my phone"** / **"reboot my phone"**. When Shizuku is running and Hey CCA has been authorized, the app executes `reboot` immediately without opening the power menu or asking for a second confirmation.
- Voice commands to open WhatsApp, Facebook, YouTube, Instagram, Gmail, Chrome, Settings and Camera (subject to the apps being installed and package availability).
- Shizuku connection status display.
- GitHub Actions workflow to build the APK in the cloud.

## Not included yet
- Always-on "Hey CCA" wake-word detection.
- AI / OpenAI conversational intent parsing.
- Gmail API/OAuth, reading messages, or WhatsApp message sending.
- Automatic recovery/restart of Shizuku after a phone reboot.
- Background always-listening service.

## Important reboot requirement
The reboot command is only available while the Shizuku server is running and the user has granted Hey CCA Shizuku permission. Shizuku's official API documentation explains that on non-rooted devices the Shizuku server normally must be started again after each device boot. This build does not bypass that Android restriction. If Shizuku is unavailable, Hey CCA reports that it cannot reboot instead of pretending it succeeded.

The app does not request root, Device Owner, Accessibility Service, or factory reset. The first time, open Hey CCA and press **CONNECT SHIZUKU**, then approve its request in Shizuku. Keep Shizuku running. After authorization, the spoken reboot command invokes the shell command directly.

## Build APK without Android Studio
This project includes `.github/workflows/build-apk.yml`. The workflow runs unit tests, builds the debug APK, verifies its application ID, and uploads the APK as `HeyCCA-debug-apk`.

1. Create a GitHub repository (for example, `hey-cca-android`).
2. Upload the contents of this project to the repository's `main` branch. The easiest method is GitHub's web interface: **Add file → Upload files**. Upload the project files and folders, including `.github/workflows/build-apk.yml`.
3. Open the repository's **Actions** tab and select **Build Hey CCA APK** (or let the push-triggered build start automatically).
4. Run the workflow using **Run workflow** (or wait for the first push build).
5. When it finishes successfully, open the workflow run and download the **HeyCCA-debug-apk** artifact.
6. Extract the artifact ZIP; it contains `app-debug.apk`.
7. Transfer `app-debug.apk` to your Redmi and install it. Android may ask you to allow installation from that browser/file manager.

The GitHub Actions workflow uses JDK 17, Gradle 8.13 and Android Gradle Plugin 8.13.2. It compiles against Android SDK 36 and targets Android 16 (API 36).

## First-run test on the Redmi
1. Ensure Shizuku is running.
2. Open Hey CCA.
3. Tap **CONNECT SHIZUKU** and approve the permission request in Shizuku.
4. Confirm the app displays **Connected and authorized**.
5. Tap **TAP TO SPEAK** and say: `open WhatsApp`.
6. Test restart only when you are ready to reboot: say `restart my phone`. It executes immediately if Shizuku remains available and permission is granted.

## Technical details
- Application ID: `ke.co.converters.heycca`
- Minimum Android: 10 (API 29)
- Compile SDK: 36
- Target SDK: 36
- Shizuku API: `dev.rikka.shizuku:api:13.1.5` and provider 13.1.5. Privileged reboot is dispatched by a fixed-operation UserService; the app does not invoke Shizuku's private `newProcess` API.
- License for this project code: MIT. Shizuku API remains under its own license; see https://github.com/RikkaApps/Shizuku-API.

## Limitations and safety
- Speech recognition depends on the recognition service installed on the phone; it may use network connectivity.
- The current version is tap-to-speak, not a background hotword assistant.
- Reboot is intentionally immediate after recognizing the explicit reboot command. There is no second confirmation screen. Be aware that unsaved work can be lost.
- Shizuku shell privileges are powerful. Only authorize applications you trust.
- The source must pass the GitHub Actions build before an APK is available. A successful cloud build does not replace physical-device validation on the Redmi, including Shizuku authorization and actual reboot behavior.
