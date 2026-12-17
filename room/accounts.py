"""Optional account connections. Tokens never go into the web page or its backups."""
import argparse
from datetime import datetime, timedelta, timezone
import json
from pathlib import Path
import threading
from urllib.parse import quote
import requests

from start import RUNTIME

SCOPES = {
    "calendar": ["https://www.googleapis.com/auth/calendar.events.owned"],
    "gmail": ["https://www.googleapis.com/auth/gmail.metadata"],
    "teams": ["EduAssignments.ReadBasic"],
}
LOCKS = {name: threading.Lock() for name in SCOPES}
CALENDAR = "https://www.googleapis.com/calendar/v3/calendars/primary/events"
GMAIL = "https://gmail.googleapis.com/gmail/v1/users/me/"
TEAMS = "https://graph.microsoft.com/v1.0/education/me/assignments"


def vault(name, data=None):
    import keyring
    from cryptography.fernet import Fernet
    key = keyring.get_password("Benedict Room", name)
    if not key:
        if data is None:
            raise RuntimeError("Reconnect this account")
        key = Fernet.generate_key().decode()
        keyring.set_password("Benedict Room", name, key)
    cipher = Fernet(key.encode())
    path = RUNTIME / (name + ".bin")
    if data is None:
        return json.loads(cipher.decrypt(path.read_bytes()))
    tmp = path.with_suffix(".tmp")
    tmp.write_bytes(cipher.encrypt(json.dumps(data).encode()))
    tmp.replace(path)


def connected():
    return [name for name in SCOPES if (RUNTIME / (name + ".bin")).is_file()]


def teams_token(client_id=None):
    import msal
    cache = msal.SerializableTokenCache()
    if not client_id:
        saved = vault("teams")
        cache.deserialize(saved["cache"])
    app = msal.PublicClientApplication(
        client_id or saved["client"], authority="https://login.microsoftonline.com/organizations",
        token_cache=cache, timeout=12)
    if client_id:
        result = app.acquire_token_interactive(scopes=SCOPES["teams"], port=0)
    else:
        result = app.acquire_token_silent(SCOPES["teams"], account=app.get_accounts()[0])
    if not result or "access_token" not in result:
        raise RuntimeError("School sign-in failed. Check delegated access with your school.")
    if cache.has_state_changed:
        vault("teams", {"client": app.client_id, "cache": cache.serialize()})
    return result["access_token"]


def google_token(name, saved):
    from google.oauth2.credentials import Credentials
    from google.auth.transport.requests import Request
    creds = Credentials.from_authorized_user_info(saved)
    if not creds.valid:
        creds.refresh(Request())
        vault(name, json.loads(creds.to_json()))
    return creds.token


def calendar_mode():
    if "calendar" not in connected():
        return "local"
    try:
        saved = vault("calendar")
        if "service" in saved:
            return "shared" if saved["write"] else "read-only"
        return "primary"
    except Exception:
        return "locked"


def shared_access(saved, writing=False):
    if writing and not saved["write"]:
        raise PermissionError("Calendar is read-only")
    from google.oauth2.service_account import Credentials
    from google.auth.transport.requests import Request
    scope = "https://www.googleapis.com/auth/calendar.events"
    if not saved["write"]:
        scope += ".readonly"
    credentials = Credentials.from_service_account_info(saved["service"], scopes=[scope])
    credentials.refresh(Request())
    return credentials.token, CALENDAR.replace("/primary/", "/" + quote(saved["id"], safe="") + "/")


def call(name, url, params=None, event=None):
    with LOCKS[name]:
        if name == "teams":
            token = teams_token()
        else:
            saved = vault(name)
            if name == "calendar" and "service" in saved:
                token, url = shared_access(saved, bool(event))
            else:
                token = google_token(name, saved)
    response = requests.request("POST" if event else "GET", url, params=params, json=event,
                                headers={"Authorization": "Bearer " + token},
                                allow_redirects=False, timeout=12)
    response.raise_for_status()
    return response.json()


def read(name):
    now = datetime.now(timezone.utc)
    if name == "calendar":
        data = call(name, CALENDAR, {"timeMin": now.isoformat(),
                    "timeMax": (now + timedelta(days=30)).isoformat(),
                    "singleEvents": "true", "orderBy": "startTime", "maxResults": 250,
                    "fields": "items(summary,start,end,location)"})
        return [{"title": item.get("summary", "Event"), "location": item.get("location", ""),
                 "allDay": "date" in item["start"],
                 **{k: item[k].get("dateTime") or item[k]["date"] for k in ("start", "end")}}
                for item in data.get("items", [])]
    if name == "gmail":
        data = call(name, GMAIL + "messages", {"labelIds": ["INBOX", "UNREAD"], "maxResults": 3})
        subjects = []
        for message in data.get("messages", []):
            details = call(name, GMAIL + "messages/" + message["id"],
                           {"format": "metadata", "metadataHeaders": "Subject", "fields": "payload/headers"})
            headers = details.get("payload", {}).get("headers", [])
            subjects.append(next((h["value"][:120] for h in headers
                                  if h["name"].lower() == "subject"), "No subject"))
        return subjects
    if name == "teams":
        data = call(name, TEAMS, {"$filter": "dueDateTime ge " + now.strftime("%Y-%m-%dT%H:%M:%SZ"),
                                  "$orderby": "dueDateTime", "$top": 30})
        return [{"title": item["displayName"], "due": item["dueDateTime"]}
                for item in data.get("value", []) if item.get("dueDateTime")
                and item.get("status") in ("assigned", "published")]
    raise ValueError("Unknown source")


def create_event(title, start, end, event_id):
    return call("calendar", CALENDAR, event={"id": event_id, "summary": title,
                "start": {"dateTime": start}, "end": {"dateTime": end}})["id"]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("name", choices=SCOPES)
    parser.add_argument("client", help="Desktop client JSON file, Microsoft application ID or 'forget'")
    parser.add_argument("--shared", metavar="CALENDAR_ID", help="Access a calendar shared with a Google service account")
    parser.add_argument("--write", action="store_true", help="Allow confirmed events on the shared calendar")
    args = parser.parse_args()
    name = args.name
    if args.write and not args.shared:
        parser.error("--write requires --shared")
    if args.shared:
        if name != "calendar" or "@" not in args.shared:
            parser.error("Use --connect calendar with the calendar ID, usually an email address")
        key = json.loads(Path(args.client).expanduser().read_text(encoding="utf-8-sig"))
        if (key.get("type") != "service_account" or
                key.get("token_uri") != "https://oauth2.googleapis.com/token"):
            parser.error("Use a Google service account JSON key downloaded from Google Cloud")
        saved = {"service": key, "id": args.shared.strip(), "write": args.write}
        try:
            token, url = shared_access(saved)
            check = requests.get(url, params={"maxResults": 1, "fields": "accessRole"},
                                 headers={"Authorization": "Bearer " + token},
                                 timeout=12, allow_redirects=False)
            check.raise_for_status()
            role = check.json()["accessRole"]
        except Exception:
            parser.error("Check the key, Calendar API, calendar ID and calendar sharing permissions")
        if role not in (("writer", "owner") if args.write else ("reader", "writer", "owner")):
            parser.error("Share event details with the service account, or allow changes if using --write")
        vault(name, saved)
        print("Shared calendar connected.", "Confirmed writes enabled." if args.write else "Read-only.")
        return
    if args.client == "forget":
        import keyring
        (RUNTIME / (name + ".bin")).unlink(missing_ok=True)
        if keyring.get_password("Benedict Room", name):
            keyring.delete_password("Benedict Room", name)
        print("Disconnected. You can also revoke access in your provider's account settings.")
        return
    if name == "teams":
        teams_token(args.client)
    else:
        from google_auth_oauthlib.flow import InstalledAppFlow
        flow = InstalledAppFlow.from_client_secrets_file(str(Path(args.client).expanduser()), SCOPES[name])
        creds = flow.run_local_server(host="127.0.0.1", port=0, prompt="consent")
        vault(name, json.loads(creds.to_json()))
    print("Connected", name, "to Benedict Room. Reopen Room to refresh.")


if __name__ == "__main__":
    main()
