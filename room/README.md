# Benedict Room

Run a bedroom voice assistant and the existing Benedict app on the same PC. You need a microphone, speakers, an external display if the PC's screen is broken, and a mouse for setup. Use a current Chrome or Edge browser. A Raspberry Pi, subscription and API keys are unnecessary for voice, tasks and bus lookup.

## First start

1. Extract the entire project ZIP. Install [64-bit Python 3.12](https://www.python.org/downloads/release/python-31210/) if needed. On Windows choose the Windows installer (64-bit) and include the Python launcher.
2. On **Windows**, double-click **Start Benedict.cmd** in the extracted folder. On **Linux**, open the project folder in a terminal and run `python3 room/start.py`. On Debian or Ubuntu, install `python3-venv` if Python reports that venv is missing.
3. The first run downloads the Python packages and about 100 MB of verified voice models. Leave the terminal open. If the browser does not open, visit [Benedict Room](http://127.0.0.1:8765/#room) on that PC. Use one Room tab.
4. Choose **Start listening**, grant microphone access, and say **“Hey Benedict, what time is it?”** You can also say just “Hey Benedict”, wait for the reply, then ask. Wait until Benedict has finished speaking before continuing. You have ten seconds for a follow-up. Later, use the wake phrase again.
5. Choose **Room settings** to set stops, the walk to the stop, and your morning and study times. Choose **Enable spoken alerts** to arm them for this session. Use **Read briefing** to hear a test. F11 toggles full screen on most PCs.

Leave the PC powered, awake, ventilated and on the Room screen. Browser sleep or a closed laptop lid can interrupt service. Room requests a screen wake lock where available. **Mute microphone** releases the mic. Timers, music and scheduled speech work with the mic muted. Turn off spoken alerts separately. **Open app** returns to the normal app, stops the microphone and audio, and ends timers and scheduled alerts. **Room** takes you back. Listening and scheduled speech start disabled every time you open Room. Press Ctrl+C in the terminal to shut down the service.

## Things to say

| Ask Benedict | What happens |
| --- | --- |
| “When is my next bus to school?” or “Next bus home” | Finds departures, walking time, transfers and arrival. Try “The next one” or “What about tomorrow?” |
| “Read my briefing” | Greeting, next event, existing briefing sources, school, packing suggestions, open tasks and an unread mail hint when available |
| “Add a maths test tomorrow” or “What's due tomorrow?” | Adds a confirmed item to School or reads matching items, including connected Teams assignments |
| “Remind me to pack tomorrow at seven A M” | Creates a planned task after confirmation. Time alerts run between 07:00 and 22:00. |
| “Add task buy milk” then “Mark buy milk done” | Asks you to confirm each change to Tasks |
| “Find 30 minutes free tomorrow” | Checks a connected calendar for a free slot |
| “Cinema showtimes” then “Add cinema tonight at seven thirty P M” | Shows a web search link. Choose a showing yourself. The second command reads back a two-hour calendar draft. |
| “Add football tomorrow at four P M” | Reads back a one-hour event and flags overlaps |
| “Set a timer for five minutes” | Starts a countdown while Room is open |
| “Play music”, “Pause”, “Resume”, “Stop music” | Plays [SomaFM Groove Salad](https://somafm.com/groovesalad/) or audio files selected in Room settings for this session. “Next track” skips local songs. |
| “Look up Saturn” | Reads a [Wikipedia](https://en.wikipedia.org/) extract and shows source and web search links |
| “Read my email” | Reads up to three recent unread Gmail subject lines after you connect Gmail |

Say **confirm** or **cancel**, or use the on-screen buttons. A proposal expires after 45 seconds. Google writes require a connected Calendar account. Otherwise events stay on the PC. The assistant understands English commands and dates like today, tonight and tomorrow. A microphone close to you and away from speakers helps. You can also type commands. Speech recognition sometimes mishears names, accents and times. Check the draft before confirming.

## Make it useful each morning

- **Bus.** Search for each public stop and town, then choose from the suggestions. Home → School is the default direction. Set the walk time including your preferred margin. On weekday mornings you can include the next school bus in the briefing and get a leave reminder. It uses the first reachable result within three hours. Asking for a later bus to school updates that reminder. “Tomorrow” searches from the configured morning time. Times use the PC's clock and time zone. You can use any two stops, including an alternate route. No background GPS tracking.
- **Calendar.** In **Open app → Calendar → Connect calendar**, use the direct calendar feed field for a Google Calendar secret iCal address ending in `basic.ics`. Clear the live-sync field if switching away from a relay. The PC fetches that feed directly from Google, without a public proxy. This is read-only. You can also use the existing Apps Script relay or an imported file. A file is a snapshot. Feeds can lag. For Google writes, see the optional connection below.
- **School.** A scheduled study nudge looks for the earliest upcoming school item due within two days. Calendar event alerts run ten minutes before a timed event between 07:00 and 22:00. Enable each session in **Room settings**. Clearing a routine time disables it. Keep the PC clock accurate. Timers and reminders are best effort.
- **Phone.** Your existing Benedict site stays available. To copy data once, export a private backup from Settings on the phone and import it in **Open app → Settings → Backup** on the PC. Import overwrites matching data. Treat backups as passwords and keep them off GitHub. Browser storage is separate on each device. A shared Google calendar can show updates on both. Tasks, school items and local events do not sync automatically between devices.

Room refreshes accounts and the existing briefing sources approximately every 15 minutes while open. Use **Refresh** for an immediate check. The local browser stores settings, events, stop choices and tasks. A backup includes the Room settings and local events. It excludes account tokens and audio.

## Optional sign-ins

Start with the instructions above. Only connect accounts you want Room to read. Run these commands from the extracted project folder. On Linux replace `py -3` with `python3`. Reopen Room or click **Refresh** after connecting. Keep downloaded credentials outside the project. Never send anyone your calendar URL, OAuth files, tokens or passwords.

### Google Calendar and Gmail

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

## Optional local conversation

For wider questions, install [Ollama](https://ollama.com/) if the PC has sufficient memory. Download a model locally with `ollama pull qwen2.5:1.5b`. Start Benedict with `py -3 room/start.py --ollama qwen2.5:1.5b` instead of double-clicking. This adds conversational replies to otherwise unmatched questions. It uses a short in-memory chat history and has no access to the action tools. The built-in voice commands work without Ollama.

## Data and software

The service listens only on `127.0.0.1:8765`. It serves an allowlist of app files and checks browser origins. Do not expose it on the network. Audio is processed in memory on the PC using [Vosk small English](https://alphacephei.com/vosk/models) and [Piper](https://github.com/OHF-Voice/piper1-gpl) with the [Northern English male model](https://huggingface.co/rhasspy/piper-voices/tree/main/en/en_GB/northern_english_male/medium) trained on [OpenSLR 83](https://www.openslr.org/83/) under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). The Room service does not record audio to disk or use cloud speech recognition. The separate phone app's browser dictation can use its own provider.

Internet features send the relevant query to their provider. Bus search sends stop names to geocoding and selected stop IDs and departure time to routing. [Transitous transport sources](https://transitous.org/sources/) include © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). Treat this as a light, noncommercial prototype under the [Transitous usage policy](https://transitous.org/api/). Review open-source licensing and resource requirements before wider distribution. Coverage varies. Live estimates depend on operator feeds. Check the operator for important connections. Wikipedia lookups send the topic to Wikipedia. Opening a web search link sends the query to Google. Radio requires an internet connection.

## Developer checks

From the repository root, run `node --test room/skills.test.mjs` with Node 24 and `room/.runtime/env/bin/python -m unittest discover -s room` after setup. Windows uses `room\.runtime\env\Scripts\python.exe`. The tests use fixtures for private accounts. They make no personal account changes.
