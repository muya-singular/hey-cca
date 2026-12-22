# Hey P

**Your personal AI phone assistant.** A native Android app (Kotlin, Jetpack Compose) that opens apps, makes calls, controls the phone and restarts it by voice, without root.

| Home, ready | Shizuku stopped | Settings |
|---|---|---|
| <img src="docs/screenshots/ready.png" width="230" alt="Home screen with phone restart ready"> | <img src="docs/screenshots/shizuku-stopped.png" width="230" alt="Hey P explaining that Shizuku is not running"> | <img src="docs/screenshots/settings.png" width="230" alt="Settings screen"> |

Built for the Xiaomi Redmi Note 13 Pro 4G on Android 16 / HyperOS 3. Works on arm64 phones with Android 10 or later. Package name: `ke.co.converters.heycca`.

## Install on the Redmi

1. Open the newest successful **Build Hey P APK** run under **Actions** and download **HeyP-debug-apk**. Unzip it to get `app-debug.apk`.
2. **Uninstall the old Hey CCA app first.** It was signed with a different key, so Android refuses to update it. Hey P itself can be updated in place.
3. Open `app-debug.apk` on the phone and allow installing from that app if asked.
4. Start Shizuku. In Hey P, tap **Phone restart**, then **Allow all the time**. It should say **Ready**.
5. Tap the microphone, allow access, and say "open WhatsApp".
6. Turn on **"Hi Peter"** on the home screen for hands-free use.
7. Tap **Listen again after a restart** and choose Hey P as the digital assistant app.

For hands-free use on HyperOS, also open **Settings** in Hey P and turn on everything under **Access**. Then, in the phone's App info for Hey P, turn on **Background autostart**, set **Battery saver** to **No restrictions**, and under **Other permissions** allow **opening new windows while running in the background**.

## Using it

Say the wake phrase, wait for P to answer **"Yes?"** and beep, then give the command. Saying both in one breath cuts off the start of the command.

| Say | What happens |
|---|---|
| "Restart my phone" | Restarts at once through Shizuku, with no menu or second question |
| "Open WhatsApp", "Launch Facebook" | Opens any installed app |
| "Call Dad" | Calls a contact. If several match, P asks for the full name |
| "Message John saying good morning" | Prepares the WhatsApp message; you tap Send |
| "Read my WhatsApp messages", "Read my emails" | Opens WhatsApp or Gmail. P cannot read them aloud yet |
| "Search for Converters Computer Academy" | Searches the web with OpenAI, reads an organized answer and shows the sources. Without a key it opens Google |
| "Google …", "Open Chrome and search for …" | Opens the results in Chrome |
| "Take me to Thika", "Find a petrol station near me" | Opens Google Maps |
| "Open my WhatsApp Business chat with John" | Opens that chat. "Message John saying …" prepares a message |
| "Play some music", "Play Sura Yako on Spotify", "Next song", "Pause" | Plays in Spotify, YouTube Music or another music app |
| "My name is Peter", "My favourite song is …", "Remember that …" | Remembers it. "Play my favourite songs" picks one. "Forget everything" clears it |
| "Sing me a song about Nairobi" | Writes an original song and performs it in a sing-song voice |
| "What's my M-Pesa balance" | Opens your messages app. P cannot read SMS |
| "Turn on the flashlight", "Set volume to 40 percent" | Phone controls |
| "What's my battery level", "What time is it", "Am I online" | Phone status |

These all work without an OpenAI key. With a key, added in **Settings**, P also answers open questions and understands looser wording. The key is encrypted with Android Keystore and never leaves the phone except to OpenAI.

"How do I restart my phone?" and "Don't restart my phone" do not restart it. The AI cannot cause a restart unless your own words asked for one.

## Wake phrase

Detection runs on the phone with [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) and its open-vocabulary English keyword model. No licence key or custom training is needed: a phrase is a line of model tokens in `app/src/main/assets/wakeword/`.

Scores from synthetic voices at the default sensitivity (40 voices, 120 clips per phrase):

| Phrase | Heard, clean | Heard, noisy | False triggers on lookalikes | On ordinary speech |
|---|---|---|---|---|
| **Hi Peter** (default) | 95% | 93% | 18 / 460 | 0 / 150 |
| Hey Peter | 97% | 96% | 35 / 300 | 0 / 150 |
| Hello Peter | 98% | 89% | 0 / 300 | 0 / 150 |
| Hey Peter Muya | 95% | 86% | 0 / 300 | 0 / 150 |
| Hey P | 62% | 52% | 27 / 300 | 0 / 150 |

"Hey Peter" is mostly triggered by "Hey Pete" and "Hey, pay the meter". Strict sensitivity brings that to 13 of 300 and still hears 94% of clean clips.

"Hey P" is still selectable, but it is too short for this model to be dependable. "Hey Pete" lost to "Hey Peter" in an earlier side-by-side test, 84% to 92%. "Hey, pizza…" can sound like "Hey Peter" to the model. Someone greeting you with "Hey Peter" will also wake P; it beeps, listens and goes quiet if no command follows. If that happens a lot, choose "Hey Peter Muya".

**These are not real-microphone results.** Repeat the measurement with `scripts/evaluate_wake_word.py`. For a dependable short phrase like "Hey P", train a dedicated model with a few hundred real recordings plus lookalikes, or create one in Picovoice Porcupine (needs an account and access key), then replace `WakeWordDetector`.

## Shizuku and restarts

Hey P has one fixed privileged operation, a restart, which Shizuku runs directly. A Shizuku UserService is the backup, because it does not start on some HyperOS phones. It cannot run other shell commands, and it reports the actual reason if a restart fails.

**After every restart, Shizuku has to start again.** Without root, only Shizuku can regain its ADB connection; Hey P cannot do it, and does not toggle debugging settings. Shizuku 13.6.0 can start itself on Android 13 or later when the phone is on trusted Wi-Fi, but users report this is unreliable on Android 16.

| Problem | Try |
|---|---|
| Shizuku isn't running after a restart | Connect to your usual Wi-Fi and unlock the phone. Open Shizuku and tap Start. If that fails, turn Wireless debugging off and on once |
| It never starts by itself | Turn on Shizuku's start on boot (it may be labelled for rooted devices). When turning on Wireless debugging, tick **Always allow on this network**. In Developer options, turn on **Disable adb authorization timeout**. Allow Background autostart for Shizuku |
| Hey P says access was denied | In Shizuku, open authorized applications and turn on Hey P |
| Commands fail with a permission error | On Xiaomi phones, turn on **USB debugging (Security settings)** in Developer options |
| Background listening is off after a restart | Unlock the phone once. Check that Hey P is still the default assistant, or tap the "Turn P back on" notification |
| Background listening stops by itself | Recheck the battery and autostart settings above |

## Always listening, and restarting without Shizuku

**Listening after a restart.** Android only lets the default digital assistant reopen the microphone by itself. With Hey P chosen under **Settings, Access, Default assistant**, it starts listening after a restart once the phone has been unlocked for the first time. This replaces Google Assistant or Gemini as the assistant gesture.

**While locked.** P listens and can restart the phone. To open an app it wakes the screen and shows Android's unlock prompt; no app can bypass a PIN or fingerprint.

**Restarting without Shizuku.** Hey P can connect to the phone's own Wireless debugging (Android 11 or later):

1. On your usual Wi-Fi, open **Settings** in Hey P and tap **Start setup**.
2. In **Wireless debugging**, tap **Pair device with pairing code** and leave the code window open.
3. Pull down the notifications, tap **Enter code** under Hey P and type the 6 digits.

P connects only when asked for a restart. It switches Wireless debugging on if needed, off and on once if it does not answer, and back off after the restart if P was the one that switched it on. It connects only to this phone, and can send only two requests: the restart, and the permission for that switch. It needs Wi-Fi you have allowed. Turn on **Disable adb authorization timeout** in Developer options, or Android forgets the pairing after a week without use.

**Conversation.** P keeps listening after each answer until you say "that's all", "goodbye" or "thank you", or stay quiet twice. Turn this off under **Wake phrase** in Settings.

**Device owner (on hold).** The normal APK leaves this out, because device administration may make Google Play Protect block the install. It is built only with `-PdeviceOwner`. It makes Hey P the phone's *device owner*. Android refuses it while any account, cloned app, second space or other user exists.

1. Back up the phone, including WhatsApp, and make sure you know every account password.
2. Remove every account under **Settings, Accounts**, and any dual apps or Second Space.
3. With Shizuku running, run this once in aShell You: `dpm set-device-owner ke.co.converters.heycca/.device.OwnerReceiver`
4. Hey P should show **Ready without Shizuku**. Add your accounts back.

The phone may say it is managed, and some banking or work apps may object. To undo it, open **Settings** in Hey P and tap **Stop being device owner**. Do this before uninstalling.

## Build

Every pull request and every push to `main` builds the APK in GitHub Actions. No Android Studio is needed. To build locally: `scripts/prepare_wake_model.sh && ./gradlew assembleDebug`.

**Updating without uninstalling** needs a permanent signing key. Create one and add these repository secrets, then run **Build signed Hey P release**:

```
keytool -genkeypair -keystore heyp.keystore -alias heyp -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 heyp.keystore
```

`HEYP_KEYSTORE_BASE64`, `HEYP_KEYSTORE_PASSWORD`, `HEYP_KEY_ALIAS`, `HEYP_KEY_PASSWORD`. Keep the keystore file safe and never commit it.

## Not included yet

- Reading messages or emails aloud. Notification access would allow it, but Google Play Protect blocks downloaded apps that ask for it in several countries, including Kenya. Email can be added properly with the Gmail API and Google sign-in.
- Sending WhatsApp messages without your tap. WhatsApp offers no supported way for a personal app to do this.

## Licences

Project code: MIT. sherpa-onnx and its model: Apache 2.0. Shizuku API: see [Shizuku-API](https://github.com/RikkaApps/Shizuku-API).
