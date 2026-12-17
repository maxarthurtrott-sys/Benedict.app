"""Small non-commercial Transitous prototype. Only saved stop IDs go into a plan."""
from datetime import datetime, timezone
from functools import lru_cache
import requests

AGENT = "BenedictRoom/1.0 (https://github.com/maxarthurtrott-sys/Benedict.app)"
BASE = "https://api.transitous.org/api/v1/"


def fetch(endpoint, **params):
    response = requests.get(BASE + endpoint, params=params, headers={"User-Agent": AGENT}, timeout=10)
    response.raise_for_status()
    return response.json()


def stops(name, pardubice=False):
    result = []
    if pardubice and "pardubice" not in name.lower():
        name = "Pardubice, " + name
    for stop in fetch("geocode", text=name, type="STOP"):
        if stop.get("type") != "STOP" or not stop.get("id"):
            continue
        if pardubice and ("BUS" not in stop.get("modes", []) or not stop["name"].startswith("Pardubice,")):
            continue
        areas = [a["name"] for a in stop.get("areas", []) if a.get("adminLevel") in (4, 8)]
        label = ", ".join(dict.fromkeys([stop["name"], *areas, stop.get("country", "")])).strip(", ")
        if pardubice:
            label = stop["name"].replace(",", ", ")
        result.append({"id": stop["id"], "name": stop["name"], "label": label})
    return result[:10]


@lru_cache(maxsize=1)
def main_station():
    # Resolve by name so a regenerated timetable cannot silently change the stop.
    for stop in stops("Hlavní nádraží", pardubice=True):
        if stop["name"] == "Pardubice,Hlavní nádraží":
            return stop["id"]
    raise RuntimeError("Pardubice station unavailable")


def departures(stop_id, after):
    stop_id = stop_id or main_station()
    when = datetime.fromtimestamp(after / 1000, tz=timezone.utc)
    data = fetch("stoptimes", stopId=stop_id, n=36, time=when.isoformat(timespec="seconds").replace("+00:00", "Z"))
    rows = []
    seen = set()
    for item in data.get("stopTimes", []):
        place = item["place"]
        stamp = place.get("departure")
        if (not stamp or place.get("cancelled") or item.get("cancelled") or item.get("tripCancelled")
                or place.get("pickupType") == "NOT_ALLOWED" or item.get("pickupDropoffType") == "NOT_ALLOWED"):
            continue
        if "Dopravní podnik města Pardubic" not in item.get("agencyName", ""):
            continue
        departure = datetime.fromisoformat(stamp.replace("Z", "+00:00"))
        key = (item.get("tripId"), stamp)
        if departure < when or key in seen:
            continue
        seen.add(key)
        rows.append({"time": stamp, "line": item.get("routeShortName") or item.get("displayName"),
                     "to": item["headsign"].removeprefix("Pardubice,").replace(",", ", "),
                     "live": bool(item.get("realTime"))})
    return sorted(rows, key=lambda row: row["time"])[:6]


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
