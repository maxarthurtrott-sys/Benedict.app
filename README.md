# Benedict

Run [Benedict Room](room/README.md) on Windows or Linux for a compact voice app, Pardubice departures and proactive reminders. It supports a shared Google calendar and optional Ollama on a Raspberry Pi. On Windows, extract the full project and double-click **Start Benedict.cmd** with Python 3.12 installed.

Open Benedict over HTTPS so the installable app can cache its files. The planner and Ask Benedict run in the browser. Calendar, weather, stocks, news, and Olven each use the credentials or feed you enter in Settings or Olven.

## Planning and reminders

- **Plan my day** suggests preparation for visits and trips, times for open tasks, and packing for Vinted orders due soon. A calendar event named “Going to grandparents” can get a 20-minute morning packing slot before the event. Saving a time updates Benedict's task list.
- **Ask Benedict** supports “What’s next?”, “Find 30 minutes free tomorrow”, and “Remind me to pack tomorrow”. Review the task text, due date, and duration before saving.
- **Reminders** downloads a calendar event with an alert, which can run while Benedict is closed. Import it into your calendar and check that its alert is enabled. Import a new event when you change the time and remove the old one in your calendar. Benedict's exported reminders appear as calendar events if you import them into the same feed Benedict reads.

Use a direct calendar feed when your provider supports it. The optional public CORS proxy receives the full feed URL. Treat private calendar URLs and exported Settings backups as credentials.

## Olven and Gmail

The existing [Benedict update download](benedict-update.zip) includes `olven-apps-script.gs`. Extract that script and paste it into a new, dedicated project at [Google Apps Script](https://script.google.com/). Use the current repo for the app. The other app files in that ZIP are from an older release.

1. Set the project time zone in Project Settings.
2. Run `setup` in the editor. Google prompts you to review and grant Gmail access for the script through your own account. The script uses Apps Script's built-in Gmail service. A separate Gmail API key or custom OAuth client is unnecessary for this setup.
3. Copy the generated key from the execution log. Deploy as a web app that executes as you, with access set to **Anyone** if your Google account allows it. The script uses the generated key to check requests.
4. In Benedict's **Olven** tab, enter the deployment URL and generated key. Keep the key and any backup containing it private.
5. The Today screen will offer a shipping reminder when a synced order is due within 24 hours. If you want server-triggered shipping nudges, the existing Apps Script also supports an optional `NTFY_TOPIC`. Configure a private topic you control and subscribe to it on your phone. The script sends item titles to the configured notification service.

The calendar parser uses the bundled ICAL.js 2.2.1 library under the [Mozilla Public License](vendor/ical.LICENSE). Its [source is available upstream](https://github.com/kewisch/ical.js/tree/v2.2.1).

## News, stocks, and app updates

- The News tab uses Hacker News through its free Algolia API. It focuses on technology and science. Leave topics blank for the front page or enter up to six topics for recent results.
- In **Stocks → Edit stock settings**, add your Finnhub key and enter one position per line, such as `AAPL, 2.5, 180`. Use shares and average cost per share in USD. The portfolio and briefing use available quotes to estimate unrealized gain or loss. Positions with unavailable quotes are excluded from totals.
- After an update is deployed, reopen Benedict online. If a new version activates while Benedict is open, use **Reload app** when you're ready. Updates keep your saved data as long as you use the same site address. When publishing a new release, bump the cache version in `service-worker.js` so installed apps detect the release.

## Google Calendar live sync

A Google Calendar secret iCal link can download successfully in the browser while cross-origin requests from Benedict fail. For automatic updates, you can run a small relay in your own Google account. It reads a single calendar feed URL that you configure.

1. Open [Google Apps Script](https://script.google.com/) and create a project. Copy in [the Google Calendar relay](integrations/google-calendar.gs).
2. In **Project Settings → Script properties**, add `GOOGLE_ICS_URL` using your **Secret address in iCal format** from Google Calendar. Keep it out of the repository.
3. Run **createBenedictKey** once. In Script properties, copy the resulting `BENEDICT_KEY`.
4. Deploy as a **Web app**, choose **Execute as me**, and allow access to **Anyone** if your account permits it. Authorize the requested connection to Google Calendar. The endpoint returns calendar data only when given your generated key.
5. In **Benedict → Calendar → Connect calendar**, paste the deployment's `/exec` URL with `?key=YOUR_GENERATED_KEY` appended into **Google Calendar live-sync link** and save. Treat the whole link and Benedict backups as private.

Benedict refreshes the feed when opened and when brought to the foreground after five minutes. The relay uses the calendar data Google publishes in the feed, so Google's feed itself can lag. An optional .ics file is used as a fallback and is labeled as an imported copy. Disable the relay or change its key in Script properties to revoke access.
