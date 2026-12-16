"""Small non-commercial Transitous prototype. Only saved stop IDs go into a plan."""
from datetime import datetime, timezone
import requests

AGENT = "BenedictRoom/1.0 (https://github.com/maxarthurtrott-sys/Benedict.app)"
BASE = "https://api.transitous.org/api/v1/"


def fetch(endpoint, **params):
    response = requests.get(BASE + endpoint, params=params, headers={"User-Agent": AGENT}, timeout=10)
    response.raise_for_status()
    return response.json()


def stops(name):
    result = []
    for stop in fetch("geocode", text=name, type="STOP"):
        if stop.get("type") != "STOP" or not stop.get("id"):
            continue
        areas = [a["name"] for a in stop.get("areas", []) if a.get("adminLevel") in (4, 8)]
        label = ", ".join(dict.fromkeys([stop["name"], *areas, stop.get("country", "")])).strip(", ")
        result.append({"id": stop["id"], "name": stop["name"], "label": label})
    return result[:10]


def journeys(data, after):
    options = []
    seen = set()
    for item in data.get("itineraries", []):
        legs = [leg for leg in item["legs"] if leg["mode"] != "WALK"]
        if not legs or any(leg.get("cancelled") or leg["mode"] != "BUS" for leg in legs):
            continue
        first = legs[0]
        if datetime.fromisoformat(item["startTime"].replace("Z", "+00:00")) < after:
            continue
        key = (first.get("tripId"), first["startTime"])
        if key in seen:
            continue
        seen.add(key)
        options.append({
            "start": item["startTime"], "arrival": item["endTime"],
            "legs": [{"line": leg.get("routeShortName") or leg.get("displayName") or "bus",
                      "from": leg["from"]["name"], "to": leg["to"]["name"],
                      "headsign": leg.get("headsign", ""), "time": leg["startTime"],
                      "live": bool(leg.get("realTime"))} for leg in legs],
        })
    return sorted(options, key=lambda item: item["start"])[:5]


def buses(origin, destination, after):
    when = datetime.fromtimestamp(after / 1000, tz=timezone.utc)
    data = fetch("plan", fromPlace=origin, toPlace=destination, transitModes="BUS",
                 time=when.isoformat(timespec="seconds").replace("+00:00", "Z"), numItineraries=4)
    return journeys(data, when)
