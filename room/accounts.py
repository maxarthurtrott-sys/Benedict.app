"""Optional account connections. Tokens never go into the web page or its backups."""
import argparse
from datetime import datetime, timedelta, timezone
import json
from pathlib import Path
import threading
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


def google_token(name):
    from google.oauth2.credentials import Credentials
    from google.auth.transport.requests import Request
    creds = Credentials.from_authorized_user_info(vault(name))
    if not creds.valid:
        creds.refresh(Request())
        vault(name, json.loads(creds.to_json()))
    return creds.token


def call(name, url, params=None, event=None):
    with LOCKS[name]:
        token = teams_token() if name == "teams" else google_token(name)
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
    args = parser.parse_args()
    name = args.name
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
