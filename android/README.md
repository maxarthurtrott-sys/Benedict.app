# Benedict Voice for Android

[Download the signed Android app](https://github.com/maxarthurtrott-sys/Benedict.app/raw/f1f1b3430a2e98511e63f2bdad82d22a3e031732/Benedict-Voice.apk) · Version 1.2 · 46 MiB · Android 8 or later · ARM64 and ARMv7

Benedict Voice can turn a spare Android phone into a bedside speaker and clock. The PC and the Raspberry Pi can both be off. The Home sync feature pairs it with the Benedict web app on your main phone.

## Install on a Redmi

1. Open the download link in Chrome on the Redmi. Open **Downloads → Benedict-Voice.apk**. This installer is distributed outside Google Play. If Android asks, allow Chrome to install this app, then turn **Allow from this source** back off after installation. Keep Play Protect on.
2. Open **Benedict Voice**. Tap **Start listening**, grant microphone access and, if requested, notification access. Confirm the listening prompt. The offline voice model unpacks once on the phone.
3. Say **“Hey Benedict, what time is it?”** You can also say just “Hey Benedict”, wait for the reply, then ask a question. Wait for the answer to finish. You have ten seconds for a follow-up, or thirty seconds during a flashcard session.
4. If the screen shows an answer without speaking, go to **Settings → Android speech settings** and install the English voice data in your preferred text-to-speech engine. Check the media volume and try again. Open **Settings → Choose English voice** to preview an installed voice. The default chooses an offline voice. You can also change the speech speed or explicitly choose a network voice from your Android speech provider.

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
| “Read my briefing” | A greeting, calendar, school items, tasks and weather. Weekdays can include the school bus, weekends can include BBC headlines, and evenings preview tomorrow. |
| “Add calendar event cinema tomorrow at seven p.m.” then “Confirm” | Saves a one-hour event to your chosen Android calendar. Say “for 90 minutes” to set the duration. |
| “Quiz me on biology” | Makes questions from notes for a matching school item. Say “show answer” and “next card”. |
| “What are my Teams assignments?” | Reads recently synced assignments when Teams is connected. |
| “How far is it to Brno?” | Driving distance and estimated time from your saved town. |
| “Is my ski resort open?” | Checks a saved official ski conditions page. Open the source to verify the report date and coverage. |
| “Search the web for …” | Opens a web search or reads a source snippet when you configure a Brave Search key. |
| “Send link to my phone” | Sends the last source link to the main app’s inbox when Home sync is paired. |
| “What is on my calendar tomorrow?” | Reads visible events already synced to the Android calendar |
| “Bus departures” | Checks the next city services at Pardubice, Hlavní nádraží by default |
| “When is my next bus to school?” or “Bus home” | Finds routes between two saved stops, allowing for walking time |
| “What about the next one?” | Reads the next result from the last bus lookup within two minutes |
| “Add a maths test tomorrow” then “Confirm” | Saves a school item on this phone |
| “Remind me to pack tomorrow” | Asks you to confirm an untimed task |
| “Mark pack done” then “Confirm” | Completes the matching item on this phone |
| “Set a timer for five minutes” | Starts a countdown while the app or listening service is running |
| “Stop listening” | Turns off the microphone |

In **Settings → Spoken routines**, choose separate morning times for weekdays and weekends. Turn on the optional afternoon reminder for schoolwork due within two days or the evening preview of tomorrow. Keep the app open or listening at the scheduled time. Routines are best effort and use the Xiaomi’s local date and time.

## Connect your main phone

The main Benedict web app publishes your school items, attached study text and tasks when you save or reopen it. Benedict Voice checks roughly every 90 seconds while open or listening, and “Sync now” requests an immediate check. Main phone edits are the source for shared school items and tasks. Lists created by voice on the Xiaomi stay there. Your main phone shows sent links in **Links from Benedict Voice** when open. Expect a short delay, and reload Benedict if needed to get the web update.

1. In [Google Apps Script](https://script.google.com/), create a standalone project and paste [the Home sync script](../integrations/home-sync.gs). Use a separate project from any calendar relay.
2. Run `createHomeKey`. Find `HOME_KEY` in **Project Settings → Script properties**. Keep it private.
3. Deploy as a **Web app**, choose **Execute as me**, and choose **Anyone** if your account permits it. Authorize the script to save a private data file in your Drive. Requests require the Home key. Keep the file private and allow the script to write it. The script creates it on the first successful upload.
4. Enter the deployment’s `/exec` URL and key in **Settings → Benedict Voice sync** on the main phone. Enter the same values in **Settings → Benedict phone sync** on the Xiaomi. Use the connect button on both. The backup export excludes these pairing credentials.
5. On the main phone, try adding a test with a due date. On the Xiaomi, ask “Sync now” and then “What tests are coming up?”

To add material, edit a school item and paste notes or select a PDF with selectable text. PDF extraction happens in the browser using PDF.js and takes up to 30 pages and 20,000 characters. Review the extracted text before saving. For example, notes such as “Mitosis: Cell division that produces two genetically identical cells” work with the built-in flashcard generator. When you choose to use Ollama, the app sends the selected notes to your configured Pi to make more varied cards. Check generated answers against your material.

If you disconnect, the private Drive snapshot remains in your Google account until you delete it. To revoke access to the snapshot, disable the Apps Script deployment or remove its `HOME_KEY` property and generate a new key. The old manual import is still available for copying items without a bridge.

## Calendar

Sign in to the same calendar account on both phones and enable Calendar sync in Android. In Benedict Voice choose **Settings → Choose calendar for new events**, grant Calendar access and select a writable calendar. The app writes to Android’s calendar after you confirm the event details. Your account sync sends it to your other phone. No Google API key or service account is needed for this Android flow. The web app’s existing calendar connection is configured separately if you want to view those events inside the web app.

## Microsoft Teams for school

You need a Microsoft Entra public-client app registration for school accounts. If you have registration access, add the Microsoft Graph **delegated** permission **EduAssignments.ReadBasic**, and enable **Allow public client flows** in Authentication. The app may need school administrator consent, and your school may disable device-code sign-in. Enter the application client ID under **Microsoft Teams for school**, select **Sign in to Teams**, and follow the Microsoft sign-in prompt. No client secret is needed.

Benedict reads assignment titles, due dates and instructions from Microsoft Graph. It refreshes while open or listening and uses the latest successfully downloaded list. To make flashcards from worksheets or files, attach study text or a PDF to a school item on the main phone. Disconnecting Teams removes the locally stored connection and downloaded list.

## Weather, web and transport

Choose the town under **Weather, web & routes** for [Open-Meteo](https://open-meteo.com/) forecasts and driving routes via [OSM routing](https://routing.openstreetmap.de/). BBC News supplies the weekend headlines. For a ski resort, paste its official status or lift-report page in Settings. Benedict can quote status text from the saved page and show the source. Sites that render their lift report with JavaScript may need to be opened in the browser. For other lookups, you can optionally supply a [Brave Search API key](https://brave.com/search/api/). With the key, Benedict reads a short source snippet and provides a link. Without it, you can open the web results from the reply card.

For Pardubice transport, choose your departures, home and school stops and walking time. The app reads [Transitous](https://transitous.org/sources/), including data from DPMP and [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). Service and live estimates depend on coverage.

## Voice and privacy

The English Vosk recognizer listens on the phone. The installed Android speech engine voices replies. If you choose a network voice, reply text can reach that provider. Anyone nearby can ask a question or hear a reply. Switch off the microphone and the spoken routines when you want silence. The Pi integration is optional. Its local connection is unencrypted and intended for a trusted home network.

## Build and verification

The installer is signed under `app.benedict.voice`. Android requires the same signing key for updates. Never commit keystores or passwords.

- SHA-256 of APK `e71682db552329d81b3f5ae3c39233146569f704a2571a5f3c7a1bc33087b56f`
- SHA-256 of signing certificate `463f6dcbf628d3d04ed2663b360f36f7dc1e498b07376401fa3bc87616ad55e7`

To build from source on Linux, use Java 21, Python 3, Android SDK Platform 35 and Build Tools 35.0.0. Set `ANDROID_HOME`, `BENEDICT_KEYSTORE` and `BENEDICT_KEYPASS` in the build environment. Use a private single-key PKCS12 keystore with matching key and store passwords. Run `python3 android/build.py` from the repository root. The script downloads and verifies the compiler, libraries and speech model and writes `android/build/Benedict-Voice.apk`. For an x86_64 emulator build set `BENEDICT_ABIS=x86_64`. A build using your own signing key requires a separate install.

After building, run these desktop checks from the repository root with the [JSON Java 20250517 jar](https://repo.maven.apache.org/maven2/org/json/json/20250517/json-20250517.jar) at `android/build/json.jar`.

```sh
cd android
CP="build/classes:build/json.jar:$ANDROID_HOME/platforms/android-35/android.jar"
java -jar build/downloads/ecj.jar -1.8 -proc:none -encoding UTF-8 -classpath "$CP" -d build/tests tests/VoiceChecks.java tests/HomeChecks.java
java -ea -cp "build/tests:$CP" app.benedict.voice.VoiceChecks
java -ea -cp "build/tests:$CP" app.benedict.voice.HomeChecks
```

Append `--online` to exercise the public endpoints for Pardubice transit, weather, RSS headlines or road routing. See [third-party credits](NOTICE.md).
