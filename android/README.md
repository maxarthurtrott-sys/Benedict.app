# Benedict Voice for Android

[Download the signed Android app](https://github.com/maxarthurtrott-sys/Benedict.app/raw/2f79d86b0f71f7fec8fa84fe6f765e0b808bcaee/Benedict-Voice.apk) · Version 1.1 · 46 MiB · Android 8 or later · ARM64 and ARMv7

Benedict Voice can turn a spare Android phone into a bedside speaker and clock. The PC and the Raspberry Pi can both be off. The PC version of Room and the web app are unchanged.

## Install on a Redmi

1. Open the download link in Chrome on the Redmi. Open **Downloads → Benedict-Voice.apk**. This installer is distributed outside Google Play. If Android asks, allow Chrome to install this app, then turn **Allow from this source** back off after installation. Keep Play Protect on.
2. Open **Benedict Voice**. Tap **Start listening**, grant microphone access and, if requested, notification access. Confirm the listening prompt. The offline voice model unpacks once on the phone.
3. Say **“Hey Benedict, what time is it?”** You can also say just “Hey Benedict”, wait for the reply, then ask a question. Wait for the answer to finish. You have ten seconds for a follow-up.
4. If the screen shows an answer without speaking, go to **Settings → Android speech settings** and install the English voice data in your preferred text-to-speech engine. Check the media volume and try again. The app looks for a local English voice.

## Connect a speaker

Open **Settings → Bluetooth settings** to pair your speaker. Turn on **Media audio**. Use **Test speaker** in Benedict to have it read the time. Select **Settings → Input** to choose the microphone.

- **Automatic** follows Android’s choice of microphone, which can change during a session.
- **Phone microphone** uses the handset for listening. The connected media speaker plays replies. This works with playback-only speakers.
- **Bluetooth hands-free** requires a speaker and phone that support calls over Bluetooth. Enable **Calls** for the paired speaker in Android. Grant Nearby devices permission when prompted. Hands-free mode can reduce sound quality and use more battery. Check the call volume.
- **Wired or USB microphone** requires a microphone recognized by Android.

Tap **Done → Start listening**. Check the active input under the clock. When you select a specific type of microphone, Benedict stops listening if that input becomes unavailable. Reconnect it or select another input and start listening again.

## Use as a bedside clock

**Settings → Keep screen on while charging** starts enabled. Leave Benedict open on the charger. Android's ordinary screen timeout returns when you unplug or switch apps. Use **Dim the bedside screen** at night. This changes brightness only in Benedict.

After you start listening, a foreground service and an ongoing notification let Benedict keep listening when you lock the screen, subject to your phone’s battery restrictions. **Stop listening**, or **Stop** in the notification, releases the mic. Restarting the phone requires starting the app and listening again. If MIUI closes Benedict, check the per-app Battery saver setting for Benedict Voice. The name varies by MIUI version. The phone must be powered on.

Keep an older phone on a ventilated hard surface away from bedding. Use a sound battery and compatible charger. Stop using it if the battery swells, the case separates or it gets unusually hot. An always-on screen uses more energy and can cause display wear.

## Commands to try

| Say | What happens |
| --- | --- |
| “Read my briefing” | A greeting, time, remaining calendar events, saved school items, open tasks and optional weekday bus |
| “What is on my calendar tomorrow?” | Reads visible events already synced to the Android calendar |
| “Bus departures” | Checks the next city services at Pardubice, Hlavní nádraží by default |
| “When is my next bus to school?” or “Bus home” | Finds routes between two saved stops, allowing for walking time |
| “What about the next one?” | Reads the next result from the last bus lookup within two minutes |
| “Add a maths test tomorrow” then “Confirm” | Saves a school item on this phone |
| “Remind me to pack tomorrow” | Asks you to confirm an untimed task |
| “Mark pack done” then “Confirm” | Completes the matching item on this phone |
| “Set a timer for five minutes” | Starts a countdown while the app or listening service is running |
| “Stop listening” | Turns off the microphone |

In **Settings** choose a morning time and enable the spoken briefing. Open the app or leave listening active. The briefing is best effort. Use a dedicated alarm if waking up on time is critical.

## Connect data

- **Calendar** uses the phone's built-in calendar provider after you grant read-only access. Sign in to your calendar on the phone and enable sync there. No developer API key or service-account file goes into the app. It cannot change your calendar.
- **School and tasks** can be imported from an existing Benedict backup through the system file picker. In the web app choose **Settings → Export backup**. Use **Import school & tasks** in Voice. This copies previously unseen open items and skips web credentials. Store the original backup privately. Changes stay on each device and do not sync automatically.
- **Pardubice** lets you select your departures, home and school stops. Set your walking time. Searches send public stop names or IDs and the departure time to [Transitous](https://transitous.org/sources/), which includes data from DPMP and [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). No GPS is used. Service and live estimates depend on coverage. Verify important trips with [DPMP](https://www.dpmp.cz/cestovani-mhd/panel-odjezdu.html). Intended for light personal prototype use under the [Transitous policy](https://transitous.org/api/).
- **Ollama** is optional. If your dad has already set up Ollama for trusted home-network devices, enter the Pi's private IPv4 address and an installed local model from `ollama list` in Settings. Use **Test and connect**. Only unmatched questions are eligible for this connection. The app sends their text to the configured device over unencrypted HTTP on port 11434. Do not expose the port to the internet. Use **Disconnect Ollama** to turn this off.

## Privacy and boundaries

Speech recognition uses a bundled English Vosk model. Audio stays in memory on the device. Spoken answers use the Android speech engine. Anyone in earshot may hear your information or give voice commands. This version does not identify individual speakers. The clock works without the microphone. Disable the morning briefing separately if you want silence. This is a standalone voice companion. Gmail, Teams, PC music and calendar writes remain in the PC version.

## Build and verification

The installer is signed under `app.benedict.voice`. Android requires the same signing key for updates. Never commit keystores or passwords.

- SHA-256 of APK `8deecd38cfb6308ef399e1a9a5e201a0279c09e69e4e19448b2bef5de86d5144`
- SHA-256 of signing certificate `463f6dcbf628d3d04ed2663b360f36f7dc1e498b07376401fa3bc87616ad55e7`

To build from source on Linux, use Java 21, Python 3, Android SDK Platform 35 and Build Tools 35.0.0. Set `ANDROID_HOME`, `BENEDICT_KEYSTORE` and `BENEDICT_KEYPASS` in the build environment. Use a private single-key PKCS12 keystore with matching key and store passwords. Run `python3 android/build.py` from the repository root. The script downloads and verifies the compiler, libraries and speech model and writes `android/build/Benedict-Voice.apk`. For an x86_64 emulator build set `BENEDICT_ABIS=x86_64`. A build using your own signing key requires a separate install.

After building, run these desktop checks from the repository root with the [JSON Java 20250517 jar](https://repo.maven.apache.org/maven2/org/json/json/20250517/json-20250517.jar) at `android/build/json.jar`.

```sh
cd android
CP="build/classes:build/json.jar:$ANDROID_HOME/platforms/android-35/android.jar"
java -jar build/downloads/ecj.jar -1.8 -proc:none -encoding UTF-8 -classpath "$CP" -d build/tests tests/VoiceChecks.java
java -ea -cp "build/tests:$CP" app.benedict.voice.VoiceChecks
```

Append `--online` to the last command to exercise the real Pardubice timetable. See [third-party credits](NOTICE.md).
