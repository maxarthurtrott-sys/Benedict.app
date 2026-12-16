"""Run with the installed environment from the repository root."""
from datetime import datetime, timezone
from unittest import TestCase
from unittest.mock import patch
from aiohttp.test_utils import AioHTTPTestCase
from aiohttp import web
import accounts
import server
import transit


class StubSpeech:
    async def speak(self, request):
        return web.Response()

    async def listen(self, request):
        return web.Response()


class LocalServer(AioHTTPTestCase):
    async def get_application(self):
        return server.make_app(StubSpeech())

    async def test_only_local_page_can_call_api(self):
        headers = {"Host": server.HOST, "Origin": server.ORIGIN}
        self.assertEqual((await self.client.post("/api/status", headers=headers, json={})).status, 200)
        for override in [{"Host": "example.org"}, {"Origin": "https://example.org"}, {"Origin": "null"}]:
            response = await self.client.post("/api/status", headers={**headers, **override}, json={})
            self.assertEqual(response.status, 403)
        self.assertEqual((await self.client.get("/api/listen", headers={"Host": server.HOST})).status, 403)
        for path in ["/room/.runtime/calendar.bin", "/room/server.py", "/.git/config", "/README.md"]:
            self.assertEqual((await self.client.get(path, headers=headers)).status, 404)
        for name in server.FILES:
            self.assertTrue((server.ROOT / name).is_file(), name)

    async def test_no_calendar_writes_without_connection(self):
        with patch.object(accounts, "connected", return_value=[]), patch.object(accounts, "create_event") as save:
            with self.assertRaises(ValueError):
                server.dispatch("event", {}, None)
            save.assert_not_called()


class Sources(TestCase):
    def test_calendar_rejects_non_feed_urls(self):
        with patch("requests.get") as fetch:
            for url in ["http://localhost", "https://calendar.google.com@elsewhere.org/calendar/ical/a/public/basic.ics",
                        "https://calendar.google.com/calendar/ical/a/public/basic.ics?x=1"]:
                with self.assertRaises(ValueError):
                    server.google_feed(url)
            fetch.assert_not_called()

    def test_account_data_mapping(self):
        with patch.object(accounts, "call", return_value={"value": [
            {"status": "published", "displayName": "Book report", "dueDateTime": "2027-01-15T10:00:00Z"},
            {"status": "draft", "displayName": "Hidden", "dueDateTime": "2027-01-15T10:00:00Z"}]}):
            self.assertEqual([x["title"] for x in accounts.read("teams")], ["Book report"])
        with patch.object(accounts, "call", side_effect=[{"messages": [{"id": "test"}]}, {
                "payload": {"headers": [{"name": "Subject", "value": "School trip"}]}}]) as call:
            self.assertEqual(accounts.read("gmail"), ["School trip"])
            self.assertEqual(call.call_args.args[2]["format"], "metadata")
        with patch.object(accounts, "call", return_value={"items": [
            {"start": {"date": "2027-01-15"}, "end": {"date": "2027-01-16"}, "summary": "Holiday"}]}):
            self.assertTrue(accounts.read("calendar")[0]["allDay"])

    def test_ignore_cancelled_past_and_duplicate_buses(self):
        start = "2026-12-10T12:00:00Z"
        leg = {"mode": "BUS", "from": {"name": "A"}, "to": {"name": "B"}, "tripId": "id",
               "startTime": start, "routeShortName": "10", "realTime": True}
        trip = {"legs": [leg], "startTime": start, "endTime": "2026-12-10T13:00:00Z"}
        timetable = {"itineraries": [trip, trip, {**trip, "legs": [{**leg, "cancelled": True, "tripId": "2"}]}]}
        result = transit.journeys(timetable, datetime(2026, 12, 10, 11, tzinfo=timezone.utc))
        self.assertEqual(len(result), 1)
        self.assertTrue(result[0]["legs"][0]["live"])
        self.assertEqual(transit.journeys(timetable, datetime(2026, 12, 10, 13, tzinfo=timezone.utc)), [])
