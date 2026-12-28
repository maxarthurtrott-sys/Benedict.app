# Benedict Voice for Android

[Download the signed Android app](https://maxarthurtrott-sys.github.io/Benedict.app/home-benedict.html) · Version 1.9.1 · 46 MiB · Android 8 or later · ARM64 and ARMv7

Benedict Voice can turn a spare Android phone into a bedside speaker and clock. The PC and the Raspberry Pi can both be off. The Home sync feature pairs it with the Benedict web app on your main phone.

## Install on a Redmi

1. Open the download link in Chrome on the Redmi. Open **Downloads → Benedict-Voice.apk**. This installer is distributed outside Google Play. If Android asks, allow Chrome to install this app, then turn **Allow from this source** back off after installation. Keep Play Protect on.
2. Open **Benedict Voice**. Tap **Start listening**, grant microphone access and, if requested, notification access. Confirm the listening prompt. The offline voice model unpacks once on the phone.
3. Say **“Hey Benedict, what time is it?”** You can also say just “Hey Benedict”, wait for the reply, then ask a question. Say “stop” or “wait” to interrupt a spoken reply. After a reply or interruption, you have thirty seconds to ask a follow-up, or forty-five seconds during a flashcard session.
4. If the screen shows an answer without speaking, go to **Settings → Android speech settings** and install the English voice data in your preferred text-to-speech engine. Check the media volume and try again. Open **Settings → Choose English voice** to preview an installed voice. The default chooses an offline voice. You can also change the speech speed or explicitly choose a network voice from your Android speech provider.

If you see **Action not allowed** when opening the downloaded file on your own phone, look for **Install unknown apps** in Android Settings. Choose the app you used to open the APK, such as Chrome or File Manager, and enable its install permission if available. Reopen **Benedict-Voice.apk** from Downloads. If a parent, administrator or device policy controls this permission, ask them to approve the install. Existing versions can be updated with the signed installer without removing the app first.

## Check for updates

Go to **Settings → App updates → Check for app updates**. While Home Benedict is running, it checks periodically and can show an update notification. Both paths link to the signed APK on GitHub. Open the download on the Xiaomi and approve the Android update. Start listening again after installation.

## Connect a speaker

Open **Settings → Bluetooth settings** to pair your speaker. Turn on **Media audio**. Use **Test speaker** in Benedict to have it read the time. Select **Settings → Input** to choose the microphone.

- **Automatic** follows Android’s choice of microphone, which can change during a session.
- **Phone microphone** uses the handset for listening. The connected media speaker plays replies. This works with playback-only speakers.
- **Bluetooth hands-free** requires a speaker and phone that support calls over Bluetooth. Enable **Calls** for the paired speaker in Android. Grant Nearby devices permission when prompted. Hands-free mode can reduce sound quality and use more battery. Check the call volume.
- **Wired or USB microphone** requires a microphone recognized by Android.

Tap **Done → Start listening**. Check the active input under the clock. When you select a specific type of microphone, Benedict stops listening if that input becomes unavailable. Reconnect it or select another input and start listening again.

## Use as a bedside clock

**Settings → Keep screen on while charging** starts enabled. Leave Benedict open on the charger. Android's ordinary screen timeout returns when you unplug or switch apps. Use **Dim the bedside screen** at night. This changes brightness only in Benedict.

After you start listening, a foreground service and an ongoing notification let Benedict keep listening when you lock the screen, subject to your phone’s battery restrictions. **Stop listening**, or **Stop** in the notification, releases the mic. After a reboot, Benedict can show a notification to reopen the app if listening was active and Android delivers its boot notification. Open Benedict and tap **Start listening** to resume. If MIUI closes Benedict while the screen is locked, look for **Battery saver → No restrictions** in the Xiaomi settings for Benedict Voice. Menu names vary by MIUI version. The phone must be powered on.

Keep an older phone on a ventilated hard surface away from bedding. Use a sound battery and compatible charger. Stop using it if the battery swells, the case separates or it gets unusually hot. An always-on screen uses more energy and can cause display wear.

## Commands to try

| Say | What happens |
| --- | --- |
| “Read my briefing” | A greeting, calendar, school items, tasks and weather. Weekdays can include the school bus, weekends can include BBC headlines, and evenings preview tomorrow. |
| “Could you put cinema on my calendar for tomorrow at seven p.m.?” then “Okay” | Saves a one-hour event to your chosen Android calendar. Say “for 90 minutes” to set the duration. |
| “Quiz me on biology” | Makes questions from notes for a matching school item. Say “show answer” and “next card”. |
| “What are my Teams assignments?” | Reads recently synced assignments when Teams is connected. |
| “How far is it to Brno?” | Driving distance and estimated time from your saved town. |
| “Is my ski resort open?” | Checks a saved official ski conditions page. Open the source to verify the report date and coverage. |
| “Search the web for …” | Opens a web search or reads a source snippet when you configure a Brave Search key. |
| “Send link to my phone” | Sends the last source link to the main app’s inbox when Home sync is paired. |
| “What am I doing on the 29th?” | Asks which month, then reads events for that date |
| “Add grandparents visiting tomorrow” | Asks the starting time or whether it is all day, then confirms before saving to the chosen calendar |
| “Bus departures” | Checks the next city services at Pardubice, Hlavní nádraží by default |
| “What time can I be in town?” | Gives an arrival time at Palackého, including the line and departure time |
| “What time is the next bus to town?” | Looks up trips to Palackého from your Home stop, or your Departures stop if Home is unset |
| “What are your top book recommendations?” or “What is a good family movie for Christmas?” | Reads a few picks from a built-in list. Say “another one” for another pick. |
| “Set an alarm for seven a.m. tomorrow” | Reads the day and time back before scheduling a one-time alarm. Say “confirm” or “cancel”. |
| “Turn on my morning alarm” | Asks you to confirm enabling the alarm at your weekday and weekend morning times |
| “When is my next bus to school?” or “Bus home” | Finds routes between two saved stops, allowing for walking time |
| “What about the next one?” | Reads the next result from the last bus lookup within two minutes |
| “Add a maths test Friday” then “Confirm” | Saves the test and syncs it to the paired main phone |
| “Add task pack tomorrow” then “Confirm” | Saves a task and syncs it to the paired main phone |
| “Remind me to pack tomorrow at eight a.m.” then “Confirm” | Saves a timed spoken reminder on the Xiaomi |
| “Set my weekend briefing to ten” | Moves the weekend briefing to 10 a.m. and enables morning briefings |
| “Turn off the study reminder” | Changes the routine immediately and shares the setting with the paired phone |
| “Remind me to pack tomorrow” | Asks you to confirm an untimed task |
| “Mark pack done” then “Confirm” | Completes the matching item and syncs the change for shared items |
| “Set a timer for half a minute” or “Start a timer for 2 hours and 15 minutes” | Starts a countdown using the duration you give. Say “Cancel the timer” to stop it. |
| “Good morning, Benedict” or “Hey Benedict, goodbye” | Greets you by name or ends the follow-up conversation |
| “Stop listening” | Turns off the microphone |

In **Settings → Spoken routines**, choose separate morning times for weekdays and weekends. Turn on the optional afternoon reminder for schoolwork due within two days or the evening preview of tomorrow. Keep the app open or listening at the scheduled time. Routines are best effort and use the Xiaomi’s local date and time.

## Use the wake alarm

In **Settings → Morning alarm**, allow exact alarms and notifications if Android asks. Enable the recurring alarm or ask for a one-time alarm. Check **Show next alarm** after scheduling. Use **Test alarm sound** with your Bluetooth speaker connected. The test uses Android’s alarm volume and audio routing, which can differ from spoken replies.

If Benedict asks whether a time is a.m. or p.m., you can say **“p.m.”**, **“in the morning”**, or **“in the evening.”** It keeps the date and clock time and reads back the result. If Benedict already read the time back, say **“Actually, in the morning”** before confirming to correct the alarm.

Leave the Xiaomi on. With **Start listening** already active, say any word in a gap between beeps, or tap **Stop alarm** in the notification. After you dismiss a wake alarm, Benedict starts your briefing if the app is open or listening. Switch off **Read briefing after dismissing an alarm** in **Settings → Morning alarm** for a quiet dismissal. The test sound and unattended timeouts do not start a briefing.

## Connect your main phone

With Home sync paired, school items and tasks flow between the main Benedict web app and Home Benedict. Add or complete items by voice on the Xiaomi. The main app applies those changes when open. If the Xiaomi temporarily loses Wi-Fi, newly added items wait on it and sync once the bridge is reachable. Imported backups and items saved before pairing continue to be local.

If you set up the Home bridge with version 1.2, paste the latest [Home sync script](../integrations/home-sync.gs) into that same project. In **Deploy → Manage deployments**, edit your existing deployment, select **New version**, and deploy. This keeps the same URL, key, and Drive data. Keep the existing Apps Script project and its script properties. Skip steps 1–3 below for an existing bridge.

1. In [Google Apps Script](https://script.google.com/), create a standalone project and paste [the Home sync script](../integrations/home-sync.gs). Use a separate project from any calendar relay.
2. Run `createHomeKey`. Find `HOME_KEY` in **Project Settings → Script properties**. Keep it private.
3. Deploy as a **Web app**, choose **Execute as me**, and choose **Anyone** if your account permits it. Authorize the script to save a private data file in your Drive. Requests require the Home key. Keep the file private and allow the script to write it. The script creates it on the first successful upload.
4. Enter the deployment’s `/exec` URL and key in **Settings → Benedict Voice sync** on the main phone. Enter the same values in **Settings → Benedict phone sync** on the Xiaomi. Use the connect button on both. The backup export excludes these pairing credentials.
5. Set up Android’s microphone, speaker, and calendar access on the Xiaomi, then tap **Start listening**. You can lock its screen. On the main phone, open **Settings → Benedict Voice sync → Control Home Benedict** to see its last check-in, manage briefing times, pick an installed voice, and update the weather town and Pardubice bus stops. The Xiaomi checks roughly once a minute while open or listening.
6. Try “Hey Benedict, add a maths test Friday” and say “Confirm.” Open Benedict on your main phone to see it in School. For a reminder that speaks at a specific time, say “Remind me to pack tomorrow at eight a.m.” and confirm. The Xiaomi needs to be open or listening at that time. The app can catch up on a recently missed reminder after reopening.

To add material, edit a school item and paste notes or select a PDF with selectable text. PDF extraction happens in the browser using PDF.js and takes up to 30 pages and 20,000 characters. Review the extracted text before saving. For example, notes such as “Mitosis: Cell division that produces two genetically identical cells” work with the built-in flashcard generator. When you choose to use Ollama, the app sends the selected notes to your configured Pi to make more varied cards. Check generated answers against your material.

Existing shared items, voice changes waiting for the main phone, settings and a recent device check-in are stored in the same private Drive file. The voice list lists available Android voices. Android permissions, Bluetooth pairing, and optional account or API credentials are managed on the Xiaomi. If you disconnect, the private Drive snapshot remains in your Google account until you delete it. To revoke access to the snapshot, disable the Apps Script deployment or remove its `HOME_KEY` property and generate a new key. The old manual import is still available for copying items without a bridge.

### Test the two phones

On the Xiaomi, use **Settings → Benedict phone sync → Check connection and voice** to check the bridge, microphone state and speaking voice. Tap **Start listening**, lock the Xiaomi’s screen, and say “Hey Benedict, what time is it?” Check that it answers aloud. On your main phone, open **Control Home Benedict** to check for a recent **Listening** status, then add a test task and ask the Xiaomi for your tasks to confirm they sync. Try asking the Xiaomi to add another task and confirm it appears on the main phone.

## Calendar

Sign in to the same calendar account on both phones and enable Calendar sync in Android. In Benedict Voice choose **Settings → Choose calendar for new events**, grant Calendar access and select a writable calendar. The app writes to Android’s calendar after you confirm the event details. Your account sync sends it to your other phone. No Google API key or service account is needed for this Android flow. The web app’s existing calendar connection is configured separately if you want to view those events inside the web app.

## Microsoft Teams for school

You need a Microsoft Entra public-client app registration for school accounts. If you have registration access, add the Microsoft Graph **delegated** permission **EduAssignments.ReadBasic**, and enable **Allow public client flows** in Authentication. The app may need school administrator consent, and your school may disable device-code sign-in. Enter the application client ID under **Microsoft Teams for school**, select **Sign in to Teams**, and follow the Microsoft sign-in prompt. No client secret is needed.

Benedict reads assignment titles, due dates and instructions from Microsoft Graph. It refreshes while open or listening and uses the latest successfully downloaded list. To make flashcards from worksheets or files, attach study text or a PDF to a school item on the main phone. Disconnecting Teams removes the locally stored connection and downloaded list.

## Weather, web and transport

Choose the town under **Weather, web & routes** for [Open-Meteo](https://open-meteo.com/) forecasts and driving routes via [OSM routing](https://routing.openstreetmap.de/). BBC News supplies the weekend headlines. For a ski resort, paste its official status or lift-report page in Settings. Benedict can quote status text from the saved page and show the source. Sites that render their lift report with JavaScript may need to be opened in the browser. For other lookups, you can optionally supply a [Brave Search API key](https://brave.com/search/api/). With the key, Benedict reads a short source snippet and provides a link. Without it, you can open the web results from the reply card.

For Pardubice transport, choose your departures, home and school stops and walking time. “Town” means Palackého by default. Change it in the Xiaomi’s Pardubice settings or ask for a different named Pardubice stop. The app reads [Transitous](https://transitous.org/sources/), including data from DPMP and [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). Service and live estimates depend on coverage.

## Confirm in conversation

When Benedict asks you to review a proposed calendar event, alarm, task or school item, say **“okay,” “yes,” “sounds good,”** or **“confirm.”** To discard it, say **“cancel.”** If a detail is missing, Benedict asks for that detail before it can save the item. For a calendar event awaiting confirmation, you can say **“Actually, make that half past seven p.m.”** to revise it and hear the new time first.

## Connect Ollama on a Raspberry Pi

Ollama’s local API uses no API key by default. Ask the person managing the Pi for its private IPv4 address and the exact installed local model name shown by `ollama list`. The Pi and the Xiaomi need to be on the same trusted home network. Ollama’s default listener is local to the Pi. Its administrator can bind `OLLAMA_HOST` to the Pi’s LAN address on port 11434 and allow access only from the required home devices. Keep that port off the public internet.

On the Xiaomi, open **Settings → Raspberry Pi**, enter the address and model, and tap **Test and connect**. Try “Pencil my driving lesson into the diary for tomorrow at four p.m.” Home Benedict’s on-device recognizer turns your speech into words. For requests it sends to Ollama, the Pi receives the recognized text and the current date and time. Home Benedict uses the model’s structured interpretation to propose calendar events, calendar lookups, timers, or wake alarms. The app still handles permissions, asks for details and waits for your confirmation before carrying out model-proposed changes. Direct commands continue to work if Ollama is offline.

[Local API authentication](https://docs.ollama.com/api/authentication) · [Ollama configuration guide](https://docs.ollama.com/faq)

## Voice and privacy

The English Vosk recognizer listens on the phone. The installed Android speech engine voices replies. If you choose a network voice, reply text can reach that provider. Anyone nearby can ask a question or hear a reply. Switch off the microphone and the spoken routines when you want silence. The Pi integration is optional. Its local connection is unencrypted and intended for a trusted home network.

## Build and verification

The installer is signed under `app.benedict.voice`. Android requires the same signing key for updates. Never commit keystores or passwords.

- SHA-256 of APK `bf3e33bdc83245482a58b0b2012a2d57c68e754e158f396b18dd0a758b278ad6`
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
