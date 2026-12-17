# Benedict Room

Run a bedroom voice assistant and the existing Benedict app on the same PC. You need a microphone, speakers, an external display if the PC's screen is broken, and a mouse for setup. Use a current Chrome or Edge browser. A Raspberry Pi, subscription and API keys are unnecessary for voice, tasks and bus lookup.

## First start

1. Extract the entire project ZIP. Install [64-bit Python 3.12](https://www.python.org/downloads/release/python-31210/) if needed. On Windows choose the Windows installer (64-bit) and include the Python launcher.
2. On **Windows**, double-click **Start Benedict.cmd** in the extracted folder. On **Linux**, open the project folder in a terminal and run `python3 room/start.py`. On Debian or Ubuntu, install `python3-venv` if Python reports that venv is missing.
3. The first run downloads the Python packages and about 100 MB of verified voice models. Leave the terminal open. Benedict looks for Chrome, Chromium or Edge and opens in a small app window. If none is available, it uses your usual browser. If the browser does not open, visit [Benedict Room](http://127.0.0.1:8765/#room) on that PC. Use one Room tab.
4. Choose **Start listening**, grant microphone access, and say **“Hey Benedict, what time is it?”** You can also say just “Hey Benedict”, wait for the reply, then ask. Wait until Benedict has finished speaking before continuing. You have ten seconds for a follow-up. Later, use the wake phrase again.
5. Choose **Settings** to set stops, the walk to the stop, and your morning and study times. Choose **Enable spoken alerts** to arm them for this session. Use **Read briefing** to hear a test. Turn **Compact voice window** off to use the full dashboard. The compact view is the default.

## Power and performance

Leave the PC plugged in and ventilated with the lid open. **Settings → Prevent idle sleep** starts enabled. It requests a Windows system power hold or a Linux systemd idle inhibitor while Room is open. The app releases it when the last Room window disconnects. Check the message in Settings. Desktop power policies can override the request. The app cannot prevent a manual shutdown, a closed-lid sleep action, power failure, overheating or update restarts. On Windows, check the plugged-in sleep and lid options if it still sleeps. On Linux, check desktop power management. Test it once past your usual idle timeout.

**Keep the display on too** is separate and off by default. You can turn the monitor off and keep the microphone and speakers connected. An HDMI monitor may also turn off its speakers. Allow the local site to stay active in the browser's performance settings if tabs get suspended.

The speech models load on demand. Quiet audio is skipped after a short buffer. When the browser offers an offline English voice, Benedict uses it to save memory. Turn off **Use a built-in offline English voice** to prefer Piper. On Windows you can put a shortcut to **Start Benedict.cmd** on the desktop. Chrome can also install the local page in a standalone window, which still needs the Python service running.

**Mute microphone** releases the mic. Timers, music and scheduled speech work with the mic muted. Turn off spoken alerts separately. **Open app** returns to the normal app, stops the microphone and audio, and ends timers and scheduled alerts. **Room** takes you back. Listening and scheduled speech start disabled every time you open Room. Press Ctrl+C in the terminal to shut down the service.

## Things to say

| Ask Benedict | What happens |
| --- | --- |
| “Hey Benedict, bus departures” | Reads the next three DPMP departures. Select **Pardubice departures** to see up to six. |
| “When is my next bus to school?” or “Next bus home” | Finds departures, walking time, transfers and arrival. Try “The next one” or “What about tomorrow?” |
| “Read my briefing” | Greeting, next event, existing briefing sources, school, packing suggestions, open tasks and an unread mail hint when available |
| “Add a maths test tomorrow” or “What's due tomorrow?” | Adds a confirmed item to School or reads matching items, including connected Teams assignments |
| “Remind me to pack tomorrow at seven A M” | Creates a planned task after confirmation. Time alerts run between 07:00 and 22:00. |
| “Add task buy milk” then “Mark buy milk done” | Asks you to confirm each change to Tasks |
| “Find 30 minutes free tomorrow” | Checks a connected calendar for a free slot |
| “Cinema showtimes” then “Add cinema tonight at seven thirty P M” | Shows a web search link. Choose a showing yourself. The second command reads back a two-hour calendar draft. |
| “Add football tomorrow at four P M” | Reads back a one-hour event and flags overlaps |
| “Set a timer for five minutes” | Starts a countdown while Room is open |
| “Play music”, “Pause”, “Resume”, “Stop music” | Plays [SomaFM Groove Salad](https://somafm.com/groovesalad/) or audio files selected in Settings for this session. “Next track” skips local songs. |
| “Look up Saturn” | Reads a [Wikipedia](https://en.wikipedia.org/) extract and shows source and web search links |
| “Read my email” | Reads up to three recent unread Gmail subject lines after you connect Gmail |

Say **confirm** or **cancel**, or use the on-screen buttons. A proposal expires after 45 seconds. Google writes require a connected Calendar account with write access. Otherwise events stay on the PC. The assistant understands English commands and dates like today, tonight and tomorrow. A microphone close to you and away from speakers helps. You can also type commands. Speech recognition sometimes mishears names, accents and times. Check the draft before confirming.

## Make it useful each morning

- **Pardubice departures.** The default stop is Hlavní nádraží. In Settings under Bus route enter another stop in the first field, choose **Find departures**, and select the correct suggestion. The board covers city buses and trolleybuses run by Dopravní podnik města Pardubic (DPMP). It uses Prague time and labels scheduled times separately from live estimates. Recheck before leaving. The board expires after one minute. [Official DPMP departures](https://www.dpmp.cz/cestovani-mhd/panel-odjezdu.html)
- **Journeys.** Enter your Home and School stop names and select each result. Pardubice is filled in for searches, so you can type just “Masarykovo nám.”. To search other towns, untick **Search Home and School within Pardubice**. Home → School is the default direction. Set the walk time including your preferred margin. On weekday mornings you can include the next school bus in the briefing and get a leave reminder. It uses the first reachable result within three hours. Asking for a later bus to school updates that reminder. “Tomorrow” searches from the configured morning time. Times use the PC's clock and time zone. You can use any two stops, including an alternate route. No background GPS tracking.
- **Calendar.** In **Open app → Calendar → Connect calendar**, use the direct calendar feed field for a Google Calendar secret iCal address ending in `basic.ics`. Clear the live-sync field if switching away from a relay. The PC fetches that feed directly from Google, without a public proxy. This is read-only. You can also use the existing Apps Script relay or an imported file. A file is a snapshot. Feeds can lag. For Google writes, see the optional connection below.
- **School.** A scheduled study nudge looks for the earliest upcoming school item due within two days. Calendar event alerts run ten minutes before a timed event between 07:00 and 22:00. Enable each session in **Settings**. Clearing a routine time disables it. Keep the PC clock accurate. Timers and reminders are best effort.
- **Phone.** Your existing Benedict site stays available. To copy data once, export a private backup from Settings on the phone and import it in **Open app → Settings → Backup** on the PC. Import overwrites matching data. Treat backups as passwords and keep them off GitHub. Browser storage is separate on each device. A shared Google calendar can show updates on both. Tasks, school items and local events do not sync automatically between devices.

Room refreshes accounts and the existing briefing sources approximately every 15 minutes while open. Use **Refresh** on the full dashboard for an immediate check. The local browser stores settings, events, stop choices and tasks. A backup includes the Settings and local events. It excludes account tokens and audio.

## Optional sign-ins

Start with the instructions above. Only connect accounts you want Room to read. Run these commands from the extracted project folder. On Linux replace `py -3` with `python3`. Reopen Room or click **Refresh** after connecting. Keep downloaded credentials outside the project. Never send anyone your calendar URL, OAuth files, tokens or passwords.

### Shared Google Calendar with a service account

Your dad can set this up without signing your personal Google account into the PC. A service account uses the Google Calendar API with its own credentials. You need no separate API key or monthly subscription. If you only need read access and want to skip Google Cloud setup, use the secret iCal feed above.

1. In your own Google Cloud project, [enable Google Calendar API](https://console.cloud.google.com/apis/library/calendar-json.googleapis.com). Create a [service account](https://console.cloud.google.com/iam-admin/serviceaccounts). No project-wide roles or domain-wide delegation are needed. Under **Keys**, create a JSON key if your organization permits it. Store it privately outside the project. Anyone with that file could use the service account.
2. On [Google Calendar](https://calendar.google.com/) on a computer, open the settings for the specific calendar. Under **Share with specific people or groups** add the service account's email from the JSON file (`client_email`). Give it **See all event details**. Under **Integrate calendar** copy the **Calendar ID**. This may be your email address. Use the ID shown for the shared calendar.
3. Run this from the extracted project folder. Substitute your private file path and calendar ID. The command checks access before replacing any existing PC Calendar connection.

```text
py -3 room/start.py --connect calendar "C:\private\service.json" --shared "CALENDAR_ID"
```

4. Reopen Room. Under **Settings → Connections** look for “Calendar access is read-only”. Read-only mode saves new events on this PC. To let Benedict add events to this calendar, grant **Make changes to events** in Google Calendar and run the same command with `--write` at the end. Room asks for confirmation before adding an event. Say “Add cinema tomorrow at seven P M” to test a draft and “Cancel” to discard it.

The saved copy of the JSON key is encrypted locally with the same system keyring used by the personal sign-in. Keep the original file safe. Remove sharing or revoke the key in Google Cloud to cut off access. A school may block sharing outside its domain. This connection covers one calendar only and grants no Gmail access.

### Personal Google Calendar and Gmail

1. Create your own project in [Google Cloud Console](https://console.cloud.google.com/). Under APIs & Services enable the [Calendar API](https://console.cloud.google.com/apis/library/calendar-json.googleapis.com) or [Gmail API](https://console.cloud.google.com/apis/library/gmail.googleapis.com) as needed.
2. Configure Google Auth Platform, add yourself to the test users if in testing mode, and create a **Desktop app** OAuth client under [Clients](https://console.cloud.google.com/auth/clients). Download the JSON privately. Google's testing mode may require regular reauthorization.
3. Run only the commands you want, replacing the example path. Review the browser consent screen.

```text
py -3 room/start.py --connect calendar "C:\private\google.json"
py -3 room/start.py --connect gmail "C:\private\google.json"
```

Calendar requests `calendar.events.owned`. Room reads up to 250 events for the next 30 days from the primary calendar and can insert confirmed events there. If you also use a feed, matching titles and start times are combined. Gmail requests `gmail.metadata` and fetches subject headers for up to three unread inbox messages. Room cannot send email. These connections are separate from Olven.

### Microsoft Teams for school

If your school permits it, register a public desktop client in [Microsoft Entra](https://entra.microsoft.com/) with a **Mobile and desktop applications** redirect of `http://localhost` and delegated Microsoft Graph permission `EduAssignments.ReadBasic`. Your school may need to supply the client ID or grant consent. No client secret is needed.

```text
py -3 room/start.py --connect teams YOUR_APPLICATION_CLIENT_ID
```

This reads up to 30 upcoming [education assignments](https://learn.microsoft.com/graph/api/educationuser-list-assignments?view=graph-rest-1.0). It cannot determine whether you have submitted each one. It does not read chats or Bakaláři substitutions.

### Disconnect

Use `py -3 room/start.py --connect gmail forget`, substituting `calendar` or `teams` as needed. Revoke the grant in your provider account too. Room stores encrypted authorization data under `room/.runtime` with keys kept in the signed-in user's system keyring. Linux requires a working desktop keyring for sign-ins. Keep the PC account private. Anyone within earshot can hear answers and anyone near an enabled mic can give commands.

## Ollama on a Raspberry Pi

The Pi is optional. The PC runs the microphone, speech and routine commands. Ollama can answer unmatched questions using the Pi's CPU and memory. Speed depends on the Pi model and available RAM. Start with a small downloaded model, such as `qwen2.5:0.5b`. Ask the person managing the Pi to run `ollama list` to see which models are installed.

1. If your dad already allows access from the PC on a trusted private network, enter the Pi's private IPv4 address under **Settings → Ollama on your home network**. For example, enter `192.168.1.50` without a URL prefix or port. The app connects to port 11434. Normal LAN traffic is unencrypted and Ollama may have no authentication. Keep the port private and restrict access to trusted devices.
2. If Ollama listens only on the Pi's loopback address, use SSH forwarding from the PC with your dad's permission. Run `ssh -N -L 127.0.0.1:11434:127.0.0.1:11434 USER@PI_ADDRESS` with the correct account and address. Keep that session open. In Room enter `127.0.0.1`. This also works for an existing Ollama server on the PC without a tunnel.
3. Enter the exact downloaded model name and choose **Test and connect**. Benedict checks the installed model list before saving. Choose **Disconnect** to stop using it. The connection is saved under `room/.runtime` outside browser backups. The older `--ollama MODEL` launch option overrides these settings for the current process.

Chat sends the text of unmatched questions and a short chat history to that device. It cannot run commands or read connected accounts. Use a locally downloaded model and keep sensitive information out of chat. The microphone audio stays on the PC.

## Data and software

The Room service listens only on `127.0.0.1:8765`. It serves an allowlist of app files and checks browser origins. Do not expose it on the network. Audio is processed in memory on the PC using [Vosk small English](https://alphacephei.com/vosk/models) and [Piper](https://github.com/OHF-Voice/piper1-gpl) with the [Northern English male model](https://huggingface.co/rhasspy/piper-voices/tree/main/en/en_GB/northern_english_male/medium) trained on [OpenSLR 83](https://www.openslr.org/83/) under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). The Room service does not record audio to disk or use cloud speech recognition. The separate phone app's browser dictation can use its own provider.

Internet features send the relevant query to their provider. Bus search sends stop names to geocoding and selected stop IDs and departure time to routing. [Transitous transport sources](https://transitous.org/sources/) include © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). Treat this as a light, noncommercial prototype under the [Transitous usage policy](https://transitous.org/api/). Review open-source licensing and resource requirements before wider distribution. Coverage varies. Live estimates depend on operator feeds. Check the operator for important connections. Wikipedia lookups send the topic to Wikipedia. Opening a web search link sends the query to Google. Radio requires an internet connection.

## Developer checks

From the repository root, run `node --test room/skills.test.mjs` with Node 24 and `room/.runtime/env/bin/python -m unittest discover -s room` after setup. Windows uses `room\.runtime\env\Scripts\python.exe`. The tests use fixtures for private accounts. They make no personal account changes.
